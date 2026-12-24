package com.syedtechdevelopers.imageenhancerpro

import com.syedtechdevelopers.imageenhancerpro.ai.FaceGuard
import com.syedtechdevelopers.imageenhancerpro.ai.ImageMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageMathTest {
    @Test
    fun planFitsThePhoto() {
        // blurry phone photo: strong AI at 512, then a true 4096
        val blur = ImageMath.plan(2048, 1536, 0.1f)
        assertEquals(listOf(512 to 384), blur.strong)
        assertEquals(1024 to 768, blur.work)
        assertEquals(0f, blur.keep, 0f)
        // a little soft: more of the photo kept
        val soft = ImageMath.plan(2048, 1536, 0.25f)
        assertEquals(listOf(704 to 528), soft.strong)
        assertTrue(soft.keep > 0f)
        // clear: fast way, own detail kept
        val clear = ImageMath.plan(2048, 1536, 0.4f)
        assertTrue(clear.strong.isEmpty())
        assertEquals(1024 to 768, clear.work)
        assertTrue(clear.keep > soft.keep)
        // small photos are doubled until there is enough to work with
        assertEquals(listOf(240 to 240, 480 to 480), ImageMath.plan(240, 240, 0f).strong)
        assertEquals(640 to 480, ImageMath.plan(320, 240, 0f).work)
    }

    @Test
    fun planWorksForAnyShape() {
        for ((w, h) in listOf(1 to 1, 7 to 5, 333 to 1999, 1001 to 3, 2048 to 2048, 2048 to 151)) for (d in listOf(0f, 0.25f, 0.6f)) {
            val p = ImageMath.plan(w, h, d)
            assertTrue(p.strong.all { (a, b) -> a % 2 == 0 && b % 2 == 0 && a > 0 && b > 0 && maxOf(a, b) <= 704 })
            assertTrue(p.strong.size <= 3)
            assertTrue(p.work.first in 1..1024 && p.work.second in 1..1024)
        }
        assertEquals(4096 to 3072, ImageMath.scaledSize(2048, 1536, 4096))
    }

    /** A sharp picture must score clearly higher than the same picture blurred, also with noise on top. */
    @Test
    fun detailSeesBlurNotNoise() {
        val w = 1024; val h = 700
        val rnd = java.util.Random(3)
        val sharp = FloatArray(w * h)
        repeat(900) {
            val x0 = rnd.nextInt(w - 30); val y0 = rnd.nextInt(h - 30); val v = rnd.nextInt(256).toFloat()
            for (y in y0 until y0 + 6 + rnd.nextInt(24)) for (x in x0 until x0 + 6 + rnd.nextInt(24)) sharp[y * w + x] = v
        }
        val blurred = ImageMath.blur(sharp, w, h, 4)
        val noisy = FloatArray(w * h) { (blurred[it] + rnd.nextGaussian() * 2).toFloat() }
        val a = ImageMath.detail(sharp, w, h); val b = ImageMath.detail(blurred, w, h); val c = ImageMath.detail(noisy, w, h)
        assertTrue("sharp $a", a > 0.32f)
        assertTrue("blurred $b", b < 0.2f)
        assertTrue("noisy blur $c", c < 0.25f)
        assertEquals(0f, ImageMath.detail(FloatArray(300 * 200), 300, 200), 0f)
    }

    @Test
    fun tilesCoverImageExactlyOnce() {
        val w = 1000; val h = 731
        for ((size, pad) in listOf(ImageMath.STRONG_TILE to ImageMath.STRONG_PAD, ImageMath.FINAL_TILE to ImageMath.FINAL_PAD)) {
            val hit = IntArray(w * h)
            for (t in ImageMath.tiles(w, h, size, pad)) {
                assertTrue(t.x0 <= t.x && t.y0 <= t.y && t.x1 >= t.x + t.w && t.y1 >= t.y + t.h)
                for (y in t.y until t.y + t.h) for (x in t.x until t.x + t.w) hit[y * w + x]++
            }
            assertTrue(hit.all { it == 1 })
        }
    }

    @Test
    fun similarityRecoversRotationScaleShift() {
        val a = 0.8f; val b = 0.3f; val tx = 12f; val ty = -7f
        val src = floatArrayOf(10f, 20f, 50f, 22f, 30f, 40f, 15f, 60f, 45f, 61f)
        val dst = FloatArray(10)
        for (i in 0 until 5) {
            val x = src[2 * i]; val y = src[2 * i + 1]
            dst[2 * i] = a * x - b * y + tx; dst[2 * i + 1] = b * x + a * y + ty
        }
        val r = ImageMath.similarity(src, dst)
        assertEquals(a, r[0], 1e-4f); assertEquals(b, r[1], 1e-4f)
        assertEquals(tx, r[2], 1e-3f); assertEquals(ty, r[3], 1e-3f)
    }

    /** Aligning any labelling of the 5 points must give an upright face (positive scale, small rotation). */
    @Test
    fun facePointsAlwaysGiveUprightCrop() {
        val t = ImageMath.TEMPLATE
        for (angle in listOf(0.0, 25.0, -40.0, 90.0, 180.0)) for (mirror in listOf(false, true)) for (swap in listOf(false, true)) {
            val r = Math.toRadians(angle); val c = Math.cos(r).toFloat(); val s = Math.sin(r).toFloat()
            // A face in the picture = template turned by angle (mirrored photos keep an upright-looking face).
            val pts = FloatArray(10)
            for (i in 0 until 5) {
                val x = t[2 * i] - 256f; val y = t[2 * i + 1] - 256f
                pts[2 * i] = 600f + 2f * (c * x - s * y); pts[2 * i + 1] = 500f + 2f * (s * x + c * y)
            }
            fun sw(a: Int, b: Int) { for (k in 0..1) { val v = pts[2 * a + k]; pts[2 * a + k] = pts[2 * b + k]; pts[2 * b + k] = v } }
            if (mirror) for (i in 0 until 5) pts[2 * i] = 1200f - pts[2 * i]
            if (swap) { sw(0, 1); sw(3, 4) } // labels the other way round
            val o = ImageMath.orderFacePoints(pts)!!
            val m = ImageMath.similarity(o, t)
            val scale = Math.hypot(m[0].toDouble(), m[1].toDouble())
            val rot = Math.toDegrees(Math.atan2(m[1].toDouble(), m[0].toDouble()))
            assertEquals("scale a=$angle m=$mirror s=$swap", 0.5, scale, 0.05)
            val expected = if (mirror) angle else -angle
            val diff = ((rot - expected + 540) % 360) - 180
            assertTrue("rotation $rot vs $expected (a=$angle m=$mirror s=$swap)", Math.abs(diff) < 5)
        }
    }

    @Test
    fun maskIsSoftAtEdgesAndSolidInside() {
        val m = ImageMath.faceMask()
        assertEquals(0f, m[0], 0f)
        assertEquals(1f, m[256 * 512 + 256], 0f)
    }

    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun toneStretchesDullPhotoButKeepsGoodOne() {
        val dull = IntArray(1000) { i -> val v = 70 + (i % 100); rgb(v, v, v) } // 70..169: flat, grey
        val t = ImageMath.tone(dull)
        val dark = ImageMath.applyTone(rgb(70, 70, 70), t) and 255
        val light = ImageMath.applyTone(rgb(169, 169, 169), t) and 255
        assertTrue("dark gets darker: $dark", dark < 60)
        assertTrue("light gets lighter: $light", light > 180)
        val good = IntArray(256) { rgb(it, it, it) }
        val g = ImageMath.tone(good)
        for (v in listOf(0, 128, 255)) assertEquals(v.toFloat(), (ImageMath.applyTone(rgb(v, v, v), g) and 255).toFloat(), 3f)
    }

    @Test
    fun finishAddsLocalContrastWithoutHalos() {
        val t = ImageMath.Tone(IntArray(256) { it }, 0f)
        assertEquals(120, ImageMath.finish(rgb(120, 120, 120), 120f, t) and 255)
        assertTrue((ImageMath.finish(rgb(150, 150, 150), 120f, t) and 255) in 151..164)
        assertTrue((ImageMath.finish(rgb(90, 90, 90), 120f, t) and 255) in 76..89)
        assertEquals(214, ImageMath.finish(rgb(200, 200, 200), 0f, t) and 255) // limited
    }

    @Test
    fun mixKeepsOpaqueAndEndsAreExact() {
        val a = rgb(10, 200, 30); val b = rgb(110, 100, 230)
        assertEquals(a, ImageMath.mix(a, b, 0))
        assertEquals(b, ImageMath.mix(a, b, 256))
        assertEquals(rgb(60, 150, 130), ImageMath.mix(a, b, 128))
    }

    @Test
    fun faceModelIsSkippedWhenMemoryIsLow() {
        val gb = 1_000_000_000L
        assertTrue(FaceGuard.decide(8 * gb, 3 * gb, low = false, closedLastTime = false))
        assertTrue(FaceGuard.decide(4 * gb, gb, low = false, closedLastTime = false))
        assertTrue(!FaceGuard.decide(3 * gb, gb, low = false, closedLastTime = false))
        assertTrue(!FaceGuard.decide(8 * gb, 3 * gb, low = true, closedLastTime = false))
        assertTrue(!FaceGuard.decide(8 * gb, 3 * gb, low = false, closedLastTime = true))
    }
}
