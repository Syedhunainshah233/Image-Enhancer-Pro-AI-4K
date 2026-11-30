package com.syedtechdevelopers.imageenhancerpro

import com.syedtechdevelopers.imageenhancerpro.ai.ImageMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageMathTest {
    @Test
    fun passPlanUsesEvenSizesAndEndsNear2k() {
        assertEquals(listOf(240 to 240, 480 to 480, 960 to 960), ImageMath.passPlan(240, 240))
        assertEquals(listOf(1024 to 768), ImageMath.passPlan(2048, 1536))
        assertEquals(listOf(600 to 400, 1024 to 682), ImageMath.passPlan(600, 400))
        assertEquals(listOf(1024 to 76), ImageMath.passPlan(2048, 151))
        for ((w, h) in listOf(7 to 5, 333 to 1999, 1001 to 3, 2048 to 2048)) {
            val plan = ImageMath.passPlan(w, h)
            assertTrue(plan.all { (a, b) -> a % 2 == 0 && b % 2 == 0 && maxOf(a, b) <= 1024 })
            assertTrue(plan.size <= 4)
        }
        assertEquals(4096 to 3072, ImageMath.scaledSize(2048, 1536, 4096))
    }

    @Test
    fun tilesCoverImageExactlyOnce() {
        val w = 1000; val h = 731
        val hit = IntArray(w * h)
        for (t in ImageMath.tiles(w, h)) {
            assertTrue(t.x0 <= t.x && t.y0 <= t.y && t.x1 >= t.x + t.w && t.y1 >= t.y + t.h)
            for (y in t.y until t.y + t.h) for (x in t.x until t.x + t.w) hit[y * w + x]++
        }
        assertTrue(hit.all { it == 1 })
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
        assertTrue("dark gets darker: $dark", dark < 50)
        assertTrue("light gets lighter: $light", light > 180)
        val good = IntArray(256) { rgb(it, it, it) }
        val g = ImageMath.tone(good)
        for (v in listOf(0, 128, 255)) assertEquals(v.toFloat(), (ImageMath.applyTone(rgb(v, v, v), g) and 255).toFloat(), 3f)
    }

    @Test
    fun hdLookInStripsMatchesWholeImage() {
        val w = 120; val h = 300
        val rnd = java.util.Random(1)
        val px = IntArray(w * h) { i -> val v = ((i % w) * 2 + (i / w) + rnd.nextInt(30)).coerceIn(0, 255); rgb(v, 255 - v, v / 2) }
        val t = ImageMath.tone(px)
        val whole = ImageMath.hdLook(px, w, h, t)
        val ov = ImageMath.POST_OVERLAP
        var y = 0
        while (y < h) {
            val y1 = minOf(h, y + 64); val a = maxOf(0, y - ov); val b = minOf(h, y1 + ov)
            val part = ImageMath.hdLook(px.copyOfRange(a * w, b * w), w, b - a, t)
            for (yy in y until y1) for (x in 0 until w) for (s in intArrayOf(0, 8, 16)) {
                val d = Math.abs(((part[(yy - a) * w + x] shr s) and 255) - ((whole[yy * w + x] shr s) and 255))
                assertTrue("seam at $x,$yy: $d", d <= 2)
            }
            y = y1
        }
    }

    @Test
    fun hdLookSharpensEdges() {
        val w = 60; val h = 60
        val px = IntArray(w * h) { i -> if (i % w < 30) rgb(100, 100, 100) else rgb(150, 150, 150) }
        val t = ImageMath.Tone(IntArray(256) { it }, 0f)
        val out = ImageMath.hdLook(px, w, h, t)
        val row = 30 * w
        assertTrue("dark side of edge darker", (out[row + 29] and 255) < 100)
        assertTrue("light side of edge lighter", (out[row + 30] and 255) > 150)
    }
}
