package com.syedtechdevelopers.imageenhancerpro.ai

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths used by the enhancer (no Android classes, so it is unit tested on the JVM). */
object ImageMath {
    /** Final image size: long side 4096 px ("4K"), same shape as the user's photo. */
    const val TARGET_LONG = 4096

    /** Biggest input of the final x4 pass (1024 → a true 4096, nothing is stretched). */
    const val WORK_LONG = 1024

    /** Scale of the strong model (Real-ESRGAN x2plus) and of the final one (realesr-general-x4v3). */
    const val STRONG = 2
    const val FINAL = 4

    const val STRONG_TILE = 224
    const val STRONG_PAD = 16
    const val FINAL_TILE = 256
    const val FINAL_PAD = 12
    const val FACE = 512

    /** GFPGAN's 512×512 face template (FFHQ): eyes, nose tip, mouth corners as seen in the image. */
    val TEMPLATE = floatArrayOf(
        192.98138f, 239.94708f, 318.90277f, 240.1936f, 256.63416f, 314.01935f,
        201.26117f, 371.41043f, 313.08905f, 371.15118f,
    )

    fun scaledSize(w: Int, h: Int, long: Int): Pair<Int, Int> {
        val s = long.toFloat() / max(w, h)
        return max(1, (w * s).roundToInt()) to max(1, (h * s).roundToInt())
    }

    private fun even(v: Int) = max(2, v - v % 2)

    /**
     * How one photo is enhanced, chosen from its size and how much real detail it has.
     * [strong]: input sizes of the strong x2 passes (empty = the photo is already clear).
     * [work]: input size of the final x4 pass. [keep]: share of the photo's own detail mixed back in.
     */
    class Plan(val strong: List<Pair<Int, Int>>, val work: Pair<Int, Int>, val keep: Float)

    /**
     * - blurry or small photo: shrunk to its true detail (512 px), so the strong AI can really rebuild it
     * - slightly soft photo: strong AI at 704 px + a little of the original detail
     * - clear photo: only the fast final AI + more of the original detail (keeps cloth, skin and text real)
     */
    fun plan(w: Int, h: Int, detail: Float): Plan {
        val long = max(w, h)
        val clear = long >= 900 && detail >= 0.32f
        if (clear) return Plan(emptyList(), scaledSize(w, h, min(long, WORK_LONG)), 0.35f)
        val soft = long > 512 && detail >= 0.20f
        val strong = ArrayList<Pair<Int, Int>>()
        val (sw, sh) = scaledSize(w, h, min(long, if (soft) 704 else 512))
        strong += even(sw) to even(sh)
        // tiny photos: doubled again (or twice more), so the last pass has enough to work with
        while (max(strong.last().first, strong.last().second) * STRONG < 640 && strong.size < 3) {
            strong += strong.last().first * STRONG to strong.last().second * STRONG
        }
        val top = max(strong.last().first, strong.last().second) * STRONG
        return Plan(strong, scaledSize(w, h, min(top, WORK_LONG)), if (soft && long >= 900) 0.25f else 0f)
    }

    /**
     * How much fine detail the photo really has: ~0.1 blurry, ~0.2 a little soft, 0.35+ clear.
     * Compares what is lost at 512 px with what is lost at 128 px, on the strongest edges (so noise
     * in flat areas does not count as detail). [l] = brightness, long side at most 1024.
     */
    fun detail(l: FloatArray, w: Int, h: Int): Float {
        if (max(w, h) <= 512) return 0f
        return p98diff(l, lowPass(l, w, h, 512)) / (p98diff(l, lowPass(l, w, h, 128)) + 2f)
    }

    private fun p98diff(a: FloatArray, b: FloatArray): Float {
        val hist = IntArray(1024)
        for (i in a.indices) hist[(kotlin.math.abs(a[i] - b[i]) * 4f).toInt().coerceIn(0, 1023)]++
        var left = (a.size * 0.02f).toInt()
        for (v in 1023 downTo 0) { left -= hist[v]; if (left < 0) return v / 4f }
        return 0f
    }

    private fun lowPass(l: FloatArray, w: Int, h: Int, long: Int): FloatArray {
        val (sw, sh) = scaledSize(w, h, long)
        val small = areaRows(areaCols(l, w, h, sw), sw, h, sh)
        val out = FloatArray(w * h)
        val fx = sw.toFloat() / w; val fy = sh.toFloat() / h
        for (y in 0 until h) {
            val v = ((y + 0.5f) * fy - 0.5f).coerceIn(0f, sh - 1f)
            val y0 = v.toInt(); val y1 = min(y0 + 1, sh - 1); val ty = v - y0
            for (x in 0 until w) {
                val u = ((x + 0.5f) * fx - 0.5f).coerceIn(0f, sw - 1f)
                val x0 = u.toInt(); val x1 = min(x0 + 1, sw - 1); val tx = u - x0
                val a = small[y0 * sw + x0] * (1 - tx) + small[y0 * sw + x1] * tx
                val b = small[y1 * sw + x0] * (1 - tx) + small[y1 * sw + x1] * tx
                out[y * w + x] = a * (1 - ty) + b * ty
            }
        }
        return out
    }

    /** Exact area averaging, one direction at a time. */
    private fun areaCols(s: FloatArray, w: Int, h: Int, sw: Int): FloatArray {
        val d = FloatArray(sw * h); val f = w.toFloat() / sw
        for (x in 0 until sw) {
            val a = x * f; val b = min((x + 1) * f, w.toFloat())
            for (i in a.toInt() until min(w, kotlin.math.ceil(b).toInt())) {
                val k = (min(b, i + 1f) - max(a, i.toFloat())) / f
                for (y in 0 until h) d[y * sw + x] += s[y * w + i] * k
            }
        }
        return d
    }

    private fun areaRows(s: FloatArray, w: Int, h: Int, sh: Int): FloatArray {
        val d = FloatArray(w * sh); val f = h.toFloat() / sh
        for (y in 0 until sh) {
            val a = y * f; val b = min((y + 1) * f, h.toFloat())
            for (i in a.toInt() until min(h, kotlin.math.ceil(b).toInt())) {
                val k = (min(b, i + 1f) - max(a, i.toFloat())) / f
                for (x in 0 until w) d[y * w + x] += s[i * w + x] * k
            }
        }
        return d
    }

    data class Tile(val x: Int, val y: Int, val w: Int, val h: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /** Tiles with [pad] px of context on each side, so tile seams don't show. */
    fun tiles(w: Int, h: Int, size: Int, pad: Int): List<Tile> {
        val out = ArrayList<Tile>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val tw = min(size, w - x)
                val th = min(size, h - y)
                out += Tile(x, y, tw, th, max(x - pad, 0), max(y - pad, 0), min(x + tw + pad, w), min(y + th + pad, h))
                x += size
            }
            y += size
        }
        return out
    }

    /**
     * Least-squares similarity transform (rotation + uniform scale + shift) taking the 5 face points
     * [src] (x,y pairs) onto [dst]. Returns a, b, tx, ty with u = a·x − b·y + tx, v = b·x + a·y + ty.
     */
    fun similarity(src: FloatArray, dst: FloatArray): FloatArray {
        val n = src.size / 2
        var sx = 0.0; var sy = 0.0; var dx = 0.0; var dy = 0.0
        for (i in 0 until n) { sx += src[2 * i]; sy += src[2 * i + 1]; dx += dst[2 * i]; dy += dst[2 * i + 1] }
        sx /= n; sy /= n; dx /= n; dy /= n
        var num1 = 0.0; var num2 = 0.0; var den = 0.0
        for (i in 0 until n) {
            val x = src[2 * i] - sx; val y = src[2 * i + 1] - sy
            val u = dst[2 * i] - dx; val v = dst[2 * i + 1] - dy
            num1 += x * u + y * v
            num2 += x * v - y * u
            den += x * x + y * y
        }
        val a = num1 / den; val b = num2 / den
        val tx = dx - (a * sx - b * sy); val ty = dy - (b * sx + a * sy)
        return floatArrayOf(a.toFloat(), b.toFloat(), tx.toFloat(), ty.toFloat())
    }

    /**
     * Puts 5 face points (two eyes, nose, two mouth corners, any left/right labelling) into the
     * template order: picture-left eye, picture-right eye, nose, picture-left mouth, picture-right mouth,
     * as seen on an upright face. "Left" is worked out from the face itself (eyes → mouth = down),
     * so tilted, sideways or mirrored faces all line up. Returns null for unusable points.
     */
    fun orderFacePoints(p: FloatArray): FloatArray? {
        var e1x = p[0]; var e1y = p[1]; var e2x = p[2]; var e2y = p[3]
        val nx = p[4]; val ny = p[5]
        var m1x = p[6]; var m1y = p[7]; var m2x = p[8]; var m2y = p[9]
        val emx = (e1x + e2x) / 2; val emy = (e1y + e2y) / 2
        val dx = (m1x + m2x) / 2 - emx; val dy = (m1y + m2y) / 2 - emy // "down" along the face
        val dLen = kotlin.math.hypot(dx, dy)
        val eyeDist = kotlin.math.hypot(e2x - e1x, e2y - e1y)
        if (dLen < 4f || eyeDist < 8f) return null
        val lx = -dy; val ly = dx // picture-left of an upright face
        if ((e1x - emx) * lx + (e1y - emy) * ly < (e2x - emx) * lx + (e2y - emy) * ly) {
            e1x = e2x.also { e2x = e1x }; e1y = e2y.also { e2y = e1y }
        }
        val mmx = (m1x + m2x) / 2; val mmy = (m1y + m2y) / 2
        if ((m1x - mmx) * lx + (m1y - mmy) * ly < (m2x - mmx) * lx + (m2y - mmy) * ly) {
            m1x = m2x.also { m2x = m1x }; m1y = m2y.also { m2y = m1y }
        }
        // ML Kit gives the nose base; the template uses the nose tip a little higher.
        val tnx = nx + (emx - nx) * 0.15f; val tny = ny + (emy - ny) * 0.15f
        return floatArrayOf(e1x, e1y, e2x, e2y, tnx, tny, m1x, m1y, m2x, m2y)
    }

    /** Soft-edged square mask (0..1) for pasting the restored face back without a visible box. */
    fun faceMask(size: Int = FACE, edge: Float = 20f, feather: Float = 40f): FloatArray {
        val m = FloatArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            val d = min(min(x, y), min(size - 1 - x, size - 1 - y)).toFloat()
            val t = ((d - edge) / feather).coerceIn(0f, 1f)
            m[y * size + x] = t * t * (3 - 2 * t)
        }
        return m
    }

    // ---------- "HD look": tone + local contrast for the whole photo ----------

    /** Colour/contrast settings worked out once from the user's photo. */
    class Tone(val lut: IntArray, val vibrance: Float)

    /**
     * Auto levels: the darkest 0.5 % of the photo becomes black and the brightest 0.5 % white
     * (never stretched more than needed, so good photos stay natural), plus a gentle vibrance boost.
     */
    fun tone(px: IntArray, vibrance: Float = 0.2f): Tone {
        val hist = IntArray(256)
        for (p in px) hist[(((p shr 16) and 255) + ((p shr 8) and 255) + (p and 255)) / 3]++
        val n = px.size.coerceAtLeast(1)
        var acc = 0; var lo = 0
        while (lo < 255 && acc + hist[lo] <= n * 0.005) { acc += hist[lo]; lo++ }
        acc = 0; var hi = 255
        while (hi > 0 && acc + hist[hi] <= n * 0.005) { acc += hist[hi]; hi-- }
        lo = min(lo, 30); hi = max(hi, 215)
        val lut = IntArray(256) { v -> ((v - lo) * 255f / (hi - lo) + 0.5f).toInt().coerceIn(0, 255) }
        return Tone(lut, vibrance)
    }

    private fun clamp(v: Float): Int = (v + 0.5f).toInt().coerceIn(0, 255)

    /** Levels + vibrance on one pixel (no neighbours needed). */
    fun applyTone(p: Int, t: Tone): Int {
        val r = t.lut[(p shr 16) and 255].toFloat()
        val g = t.lut[(p shr 8) and 255].toFloat()
        val b = t.lut[p and 255].toFloat()
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val f = 1f + t.vibrance * (1f - (mx - mn) / 255f) // dull colours get more boost than vivid ones
        val l = (r + g + b) / 3f
        return (p and -0x1000000) or (clamp(l + (r - l) * f) shl 16) or (clamp(l + (g - l) * f) shl 8) or clamp(l + (b - l) * f)
    }

    /** Local contrast ("clarity"): how far a pixel is from its surroundings is raised by this share. */
    const val CLARITY = 0.22f

    /** [a] with [k]/256 of [b] mixed in. */
    fun mix(a: Int, b: Int, k: Int): Int {
        val r = ((a shr 16) and 255) * (256 - k) + ((b shr 16) and 255) * k
        val g = ((a shr 8) and 255) * (256 - k) + ((b shr 8) and 255) * k
        val bl = (a and 255) * (256 - k) + (b and 255) * k
        return -0x1000000 or ((r shr 8) shl 16) or ((g shr 8) shl 8) or (bl shr 8)
    }

    fun luma(p: Int): Float = 0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)

    /**
     * Finished pixel: tone + clarity. [around] = average brightness around the pixel (from [blur]).
     * Clarity is limited, so strong edges get no halo.
     */
    fun finish(p: Int, around: Float, t: Tone): Int {
        val q = applyTone(p, t)
        val d = ((luma(p) - around) * CLARITY).coerceIn(-14f, 14f)
        return (q and -0x1000000) or (clamp(((q shr 16) and 255) + d) shl 16) or
            (clamp(((q shr 8) and 255) + d) shl 8) or clamp((q and 255) + d)
    }

    /** Gaussian-like blur (three box blurs each way) of a brightness map. */
    fun blur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val dst = src.copyOf(); val tmp = FloatArray(src.size)
        repeat(3) { boxH(dst, tmp, w, h, r); boxV(tmp, dst, w, h, r) }
        return dst
    }

    private fun boxH(s: FloatArray, d: FloatArray, w: Int, h: Int, r: Int) {
        val k = 2 * r + 1
        for (y in 0 until h) {
            val o = y * w
            var sum = 0f
            for (i in -r..r) sum += s[o + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                d[o + x] = sum / k
                sum += s[o + (x + r + 1).coerceAtMost(w - 1)] - s[o + (x - r).coerceAtLeast(0)]
            }
        }
    }

    private fun boxV(s: FloatArray, d: FloatArray, w: Int, h: Int, r: Int) {
        val k = 2 * r + 1
        for (x in 0 until w) {
            var sum = 0f
            for (i in -r..r) sum += s[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                d[y * w + x] = sum / k
                sum += s[(y + r + 1).coerceAtMost(h - 1) * w + x] - s[(y - r).coerceAtLeast(0) * w + x]
            }
        }
    }
}
