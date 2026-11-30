package com.syedtechdevelopers.imageenhancerpro.ai

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths used by the enhancer (no Android classes, so it is unit tested on the JVM). */
object ImageMath {
    /** Final image size: long side 4096 px ("4K"), same shape as the user's photo. */
    const val TARGET_LONG = 4096

    /** Biggest input of one AI pass (x2 → 2048, then smoothly resized to 4096). */
    const val WORK_LONG = 1024

    /** Real-ESRGAN x2plus doubles the size each pass. */
    const val SCALE = 2

    const val TILE = 192
    const val PAD = 16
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
     * Input size of each x2 pass (even sizes; the model needs them). Each pass takes at most 1024 px;
     * small photos get more passes (240 → 480 → 960 → 1920), big ones one pass (→ 2048).
     */
    fun passPlan(w: Int, h: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var cw = w; var ch = h
        while (true) {
            val (sw, sh) = if (max(cw, ch) > WORK_LONG) scaledSize(cw, ch, WORK_LONG) else cw to ch
            val iw = even(sw); val ih = even(sh)
            out += iw to ih
            cw = iw * SCALE; ch = ih * SCALE
            if (max(cw, ch) >= 1536 || out.size >= 4) break
        }
        return out
    }

    data class Tile(val x: Int, val y: Int, val w: Int, val h: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /** Tiles with [PAD] px of context on each side, so tile seams don't show. */
    fun tiles(w: Int, h: Int): List<Tile> {
        val out = ArrayList<Tile>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val tw = min(TILE, w - x)
                val th = min(TILE, h - y)
                out += Tile(x, y, tw, th, max(x - PAD, 0), max(y - PAD, 0), min(x + tw + PAD, w), min(y + th + PAD, h))
                x += TILE
            }
            y += TILE
        }
        return out
    }

    /** Total tiles over all passes (for the progress bar). */
    fun totalTiles(w: Int, h: Int): Int = passPlan(w, h).sumOf { (iw, ih) -> tiles(iw, ih).size }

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

    // ---------- "HD look": tone + local contrast + sharpening for the whole photo ----------

    /** Colour/contrast settings worked out once from the user's photo. */
    class Tone(val lut: IntArray, val vibrance: Float)

    /**
     * Auto levels: the darkest 0.5 % of the photo becomes black and the brightest 0.5 % white
     * (never stretched more than needed, so good photos stay natural), plus a gentle vibrance boost.
     */
    fun tone(px: IntArray, vibrance: Float = 0.25f): Tone {
        val hist = IntArray(256)
        for (p in px) hist[(((p shr 16) and 255) + ((p shr 8) and 255) + (p and 255)) / 3]++
        val n = px.size.coerceAtLeast(1)
        var acc = 0; var lo = 0
        while (lo < 255 && acc + hist[lo] <= n * 0.005) { acc += hist[lo]; lo++ }
        acc = 0; var hi = 255
        while (hi > 0 && acc + hist[hi] <= n * 0.005) { acc += hist[hi]; hi-- }
        lo = min(lo, 40); hi = max(hi, 215)
        val lut = IntArray(256) { v -> ((v - lo) * 255f / (hi - lo) + 0.5f).toInt().coerceIn(0, 255) }
        return Tone(lut, vibrance)
    }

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

    private fun clamp(v: Float): Int = (v + 0.5f).toInt().coerceIn(0, 255)

    /** Rows of context each strip needs above and below, so strips join without seams. */
    const val POST_OVERLAP = 40
    private const val CLARITY_R = 11
    private const val SHARP_R = 1

    /**
     * Tone, then clarity (local contrast, makes clothes/hair/background "pop"), then sharpening.
     * Works on a strip of rows [px] (w×h); rows closer than [POST_OVERLAP] to the strip's cut edges
     * are only context. Returns the processed strip.
     */
    fun hdLook(px: IntArray, w: Int, h: Int, t: Tone, clarity: Float = 0.25f, sharpen: Float = 0.8f): IntArray {
        val n = w * h
        val ch = Array(3) { FloatArray(n) }
        for (i in 0 until n) {
            val p = applyTone(px[i], t)
            ch[0][i] = ((p shr 16) and 255).toFloat(); ch[1][i] = ((p shr 8) and 255).toFloat(); ch[2][i] = (p and 255).toFloat()
        }
        val tmp = FloatArray(n); val bl = FloatArray(n)
        for (c in ch) {
            gauss(c, bl, tmp, w, h, CLARITY_R)
            for (i in 0 until n) c[i] += clarity * (c[i] - bl[i])
            gauss(c, bl, tmp, w, h, SHARP_R)
            for (i in 0 until n) {
                val d = c[i] - bl[i]
                c[i] += sharpen * (if (d > 2f || d < -2f) d else 0f) // small differences = noise, left alone
            }
        }
        return IntArray(n) { i -> (px[i] and -0x1000000) or (clamp(ch[0][i]) shl 16) or (clamp(ch[1][i]) shl 8) or clamp(ch[2][i]) }
    }

    /** Gaussian-like blur: three box blurs of radius [r] each way. */
    private fun gauss(src: FloatArray, dst: FloatArray, tmp: FloatArray, w: Int, h: Int, r: Int) {
        System.arraycopy(src, 0, dst, 0, src.size)
        repeat(3) { boxH(dst, tmp, w, h, r); boxV(tmp, dst, w, h, r) }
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
