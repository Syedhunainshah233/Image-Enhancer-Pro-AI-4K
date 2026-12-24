package com.syedtechdevelopers.imageenhancerpro.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class Stage { Preparing, Faces, Upscale, Restore, Finishing }

class MissingModelsException : Exception("AI files are missing")

/**
 * On-device enhancer:
 *  1. ML Kit finds faces (5 points each) and the photo's real detail is measured ([ImageMath.plan]).
 *  2. Blurry photos: Real-ESRGAN x2plus rebuilds the whole photo (body, clothes, background).
 *     Clear photos skip this step, so they are done much faster and stay natural.
 *  3. GFPGAN v1.4 rebuilds every face at 512×512. Big faces go in before step 4, small ones after it,
 *     so a face is always as sharp as the rest of the photo.
 *  4. realesr-general-x4v3 makes the true 4096 px image; in the same pass colours, local contrast and
 *     (for clear photos) the photo's own detail are applied.
 * If a step fails (for example low memory) the photo is still finished without it.
 * Everything runs on the phone; the photo never leaves the device.
 */
class Enhancer(private val context: Context) {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()

    private fun options() = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        // Same speed, but about a third less memory (the face model needed 1.5 GB with the arena).
        setCPUArenaAllocator(false)
        setMemoryPatternOptimization(false)
    }

    /** Opens a model from the install-time asset pack: mapped in place if stored uncompressed, else copied once. */
    private fun openSession(name: String): OrtSession {
        try {
            context.assets.openFd(name).use { fd ->
                FileInputStream(fd.fileDescriptor).use { stream ->
                    val buf = stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                    return env.createSession(buf, options())
                }
            }
        } catch (_: IOException) {
            // Compressed asset (or missing): fall back to a one-time copy below.
        }
        val dir = File(context.noBackupFilesDir, "models").apply { mkdirs() }
        val file = File(dir, name)
        if (!file.exists()) {
            val tmp = File(dir, "$name.tmp")
            try {
                context.assets.open(name).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
            } catch (e: IOException) {
                tmp.delete()
                throw MissingModelsException()
            }
            tmp.renameTo(file)
        }
        return env.createSession(file.absolutePath, options())
    }

    /** True when the AI files were installed with the app (Play Store install or full APK). */
    fun modelsPresent(): Boolean = runCatching {
        context.assets.list("")?.toSet()?.containsAll(listOf(STRONG, FINAL, GFPGAN)) == true ||
            File(context.noBackupFilesDir, "models/$GFPGAN").exists()
    }.getOrDefault(false)

    /** True when the last photo had to be finished without one of the AI steps (low memory). */
    @Volatile var reduced = false; private set

    suspend fun enhance(src: Bitmap, progress: (Float, Stage) -> Unit): Bitmap = withContext(Dispatchers.Default) {
        reduced = false
        progress(0.01f, Stage.Preparing)
        val faces = optional { detectFaces(src) } ?: emptyList()
        val plan = ImageMath.plan(src.width, src.height, detailOf(src))
        val tone = toneOf(src)

        // Progress follows the real cost of each step, so the bar moves evenly.
        val strongCost = plan.strong.sumOf { (w, h) -> w.toDouble() * h } * 3.8
        val faceCost = min(faces.size, MAX_FACES) * 230_000.0
        val finalCost = plan.work.first.toDouble() * plan.work.second * 1.25
        val total = strongCost + faceCost + finalCost
        fun at(done: Double) = (0.04 + 0.93 * done / total).toFloat()

        // Blurry photo: the strong AI rebuilds everything.
        progress(at(0.0), Stage.Upscale)
        val mid: Bitmap? = if (plan.strong.isEmpty()) null else
            optional { strongPasses(src, plan) { f -> progress(at(strongCost * f), Stage.Upscale) } }.also { if (it == null) reduced = true }
        val fitted = resized(mid ?: src, plan.work.first, plan.work.second)
        if (mid != null && fitted !== mid) mid.recycle()
        val work = if (fitted === src || !fitted.isMutable) fitted.copy(Bitmap.Config.ARGB_8888, true) else fitted
        if (work !== fitted && fitted !== src) fitted.recycle()

        // Faces
        val k = work.width.toFloat() / src.width
        var late: List<Face> = emptyList()
        if (faces.isNotEmpty()) {
            progress(at(strongCost), Stage.Restore)
            val done = optional { restoreFaces(src, faces, if (plan.keep > 0.3f) 0.8f else 1f) { f -> progress(at(strongCost + faceCost * f), Stage.Restore) } }
            if (done == null) reduced = true
            val (big, small) = (done ?: emptyList()).partition { it.width * k >= 360f }
            big.forEach { paste(work, it, k, null) }
            late = small
        }

        // True 4K
        progress(at(strongCost + faceCost), Stage.Upscale)
        val onFinal = { f: Double -> progress(at(strongCost + faceCost + finalCost * f), Stage.Upscale) }
        val big4k: Bitmap = optional { finalPass(src, work, plan.keep, tone, ImageMath.FINAL_TILE, onFinal) }
            ?: optional { System.gc(); finalPass(src, work, plan.keep, tone, ImageMath.FINAL_TILE / 2, onFinal) }
            ?: simplePass(work, tone).also { reduced = true }
        work.recycle()

        progress(0.97f, Stage.Finishing)
        val (fw, fh) = ImageMath.scaledSize(src.width, src.height, ImageMath.TARGET_LONG)
        var result = big4k
        if (big4k.width != fw || big4k.height != fh) {
            val exact = optional { Bitmap.createScaledBitmap(big4k, fw, fh, true) }
            if (exact != null && exact !== big4k) { big4k.recycle(); result = exact }
        }
        if (late.isNotEmpty()) {
            if (!result.isMutable) result = result.copy(Bitmap.Config.ARGB_8888, true)
            late.forEach { paste(result, it, result.width.toFloat() / src.width, tone) }
        }
        result
    }

    /** Runs one step; a failure (memory, driver) returns null so the photo can be finished without it. */
    private suspend fun <T : Any> optional(step: suspend () -> T): T? = try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (e: MissingModelsException) {
        throw e
    } catch (e: Throwable) {
        android.util.Log.w("Enhancer", "step skipped: $e")
        null
    }

    private suspend fun strongPasses(src: Bitmap, plan: ImageMath.Plan, onDone: (Double) -> Unit): Bitmap {
        val all = plan.strong.sumOf { (w, h) -> w.toDouble() * h }
        var done = 0.0
        var cur = src
        openSession(STRONG).use { session ->
            for ((iw, ih) in plan.strong) {
                val input = resized(cur, iw, ih)
                val out = Bitmap.createBitmap(iw * ImageMath.STRONG, ih * ImageMath.STRONG, Bitmap.Config.ARGB_8888)
                for (t in ImageMath.tiles(iw, ih, ImageMath.STRONG_TILE, ImageMath.STRONG_PAD)) {
                    coroutineContext.ensureActive()
                    val px = runTile(session, input, t, ImageMath.STRONG)
                    out.setPixels(px, 0, t.w * ImageMath.STRONG, t.x * ImageMath.STRONG, t.y * ImageMath.STRONG, t.w * ImageMath.STRONG, t.h * ImageMath.STRONG)
                    done += t.w.toDouble() * t.h
                    onDone(done / all)
                }
                if (input !== cur) input.recycle()
                if (cur !== src) cur.recycle()
                cur = out
            }
        }
        return cur
    }

    /** x4 pass. Every tile is written once, finished: the photo's own detail, tone and clarity included. */
    private suspend fun finalPass(src: Bitmap, work: Bitmap, keep: Float, tone: ImageMath.Tone, tile: Int, onDone: (Double) -> Unit): Bitmap {
        val s = ImageMath.FINAL
        val out = Bitmap.createBitmap(work.width * s, work.height * s, Bitmap.Config.ARGB_8888)
        val around = aroundMap(work)
        val tiles = ImageMath.tiles(work.width, work.height, tile, ImageMath.FINAL_PAD)
        openSession(FINAL).use { session ->
            tiles.forEachIndexed { i, t ->
                coroutineContext.ensureActive()
                val w = t.w * s; val h = t.h * s
                val px = runTile(session, work, t, s)
                val own = if (keep > 0f) sourceTile(src, out.width, out.height, t.x * s, t.y * s, w, h) else null
                finishRows(px, own, keep, t.x * s, t.y * s, w, h, around, work.width, work.height, s, tone)
                out.setPixels(px, 0, w, t.x * s, t.y * s, w, h)
                onDone((i + 1.0) / tiles.size)
            }
        }
        return out
    }

    /** Without the AI (last resort, very low memory): smooth 2K resize + the same colours and contrast. */
    private suspend fun simplePass(work: Bitmap, tone: ImageMath.Tone): Bitmap {
        val (w, h) = ImageMath.scaledSize(work.width, work.height, max(2048, max(work.width, work.height)))
        val out = Bitmap.createScaledBitmap(work, w, h, true).let { if (it === work || !it.isMutable) it.copy(Bitmap.Config.ARGB_8888, true) else it }
        val around = aroundMap(work)
        var y = 0
        while (y < h) {
            val n = min(256, h - y)
            val px = IntArray(w * n)
            out.getPixels(px, 0, w, 0, y, w, n)
            finishRows(px, null, 0f, 0, y, w, n, around, work.width, work.height, w.toFloat() / work.width, tone)
            out.setPixels(px, 0, w, 0, y, w, n)
            y += n
        }
        return out
    }

    /** Brightness around every pixel of [b], for the clarity step. */
    private fun aroundMap(b: Bitmap): FloatArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return ImageMath.blur(FloatArray(px.size) { ImageMath.luma(px[it]) }, b.width, b.height, 6)
    }

    private suspend fun finishRows(
        px: IntArray, own: IntArray?, keep: Float, x0: Int, y0: Int, w: Int, h: Int,
        around: FloatArray, aw: Int, ah: Int, scale: Number, tone: ImageMath.Tone,
    ) = coroutineScope {
        val s = scale.toFloat()
        val k = (keep * 256).toInt()
        val parts = 4
        repeat(parts) { part ->
            launch(Dispatchers.Default) {
                for (y in h * part / parts until h * (part + 1) / parts) {
                    val v = ((y0 + y + 0.5f) / s - 0.5f).coerceIn(0f, ah - 1f)
                    val r0 = v.toInt(); val r1 = min(r0 + 1, ah - 1); val ty = v - r0
                    for (x in 0 until w) {
                        val u = ((x0 + x + 0.5f) / s - 0.5f).coerceIn(0f, aw - 1f)
                        val c0 = u.toInt(); val c1 = min(c0 + 1, aw - 1); val tx = u - c0
                        val a = around[r0 * aw + c0] * (1 - tx) + around[r0 * aw + c1] * tx
                        val b = around[r1 * aw + c0] * (1 - tx) + around[r1 * aw + c1] * tx
                        val i = y * w + x
                        val p = if (own != null) ImageMath.mix(px[i], own[i], k) else px[i]
                        px[i] = ImageMath.finish(p, a * (1 - ty) + b * ty, tone)
                    }
                }
            }
        }
    }

    /** The part of the user's photo that belongs to one tile of the 4K image. */
    private fun sourceTile(src: Bitmap, fullW: Int, fullH: Int, x: Int, y: Int, w: Int, h: Int): IntArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val m = Matrix().apply { setScale(fullW.toFloat() / src.width, fullH.toFloat() / src.height); postTranslate(-x.toFloat(), -y.toFloat()) }
        Canvas(b).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        b.recycle()
        return px
    }

    /** One model run on a tile (with its context); returns only the tile itself, [s] times bigger. */
    private fun runTile(session: OrtSession, input: Bitmap, t: ImageMath.Tile, s: Int): IntArray {
        // The strong model needs even sizes: an odd side is extended by one repeated pixel.
        val rw = t.x1 - t.x0; val rh = t.y1 - t.y0
        val tw = rw + rw % 2; val th = rh + rh % 2
        val plane = tw * th
        val px = IntArray(rw * rh)
        input.getPixels(px, 0, rw, t.x0, t.y0, rw, rh)
        val data = FloatArray(3 * plane)
        for (y in 0 until th) for (x in 0 until tw) {
            val p = px[min(y, rh - 1) * rw + min(x, rw - 1)]
            val i = y * tw + x
            data[i] = ((p shr 16) and 255) / 255f
            data[plane + i] = ((p shr 8) and 255) / 255f
            data[2 * plane + i] = (p and 255) / 255f
        }
        return infer(session, data, tw, th) { o, op ->
            val ow = tw * s
            val w = t.w * s; val h = t.h * s
            val outPx = IntArray(w * h)
            for (y in 0 until h) {
                var i = ((t.y - t.y0) * s + y) * ow + (t.x - t.x0) * s
                for (x in 0 until w) { outPx[y * w + x] = argb(o[i], o[op + i], o[2 * op + i], 255); i++ }
            }
            outPx
        }
    }

    /** Runs a model on RGB planes; [use] gets the output planes and the size of one plane. */
    private inline fun <R> infer(session: OrtSession, data: FloatArray, w: Int, h: Int, use: (FloatArray, Int) -> R): R {
        val fb = ByteBuffer.allocateDirect(4 * data.size).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(data); fb.rewind()
        OnnxTensor.createTensor(env, fb, longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
            session.run(mapOf("input" to tensor)).use { res ->
                val o = (res.get(0) as OnnxTensor).floatBuffer
                val arr = if (o.hasArray() && o.arrayOffset() == 0) o.array() else FloatArray(o.remaining()).also { o.get(it) }
                return use(arr, arr.size / 3)
            }
        }
    }

    /** Resizes in halves first, so fine lines do not flicker (plain bilinear skips pixels). */
    private fun resized(b: Bitmap, w: Int, h: Int): Bitmap {
        var cur = b
        while (cur.width >= 2 * w && cur.height >= 2 * h && cur.width > 2 && cur.height > 2) {
            val n = Bitmap.createScaledBitmap(cur, max(w, cur.width / 2), max(h, cur.height / 2), true)
            if (n === cur) break
            if (cur !== b) cur.recycle()
            cur = n
        }
        if (cur.width == w && cur.height == h) return cur
        val n = Bitmap.createScaledBitmap(cur, w, h, true)
        if (cur !== b && n !== cur) cur.recycle()
        return n
    }

    internal fun detailOf(src: Bitmap): Float {
        val (w, h) = ImageMath.scaledSize(src.width, src.height, min(1024, max(src.width, src.height)))
        val b = resized(src, w, h)
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        if (b !== src) b.recycle()
        return ImageMath.detail(FloatArray(px.size) { ImageMath.luma(px[it]) }, w, h)
    }

    internal suspend fun detectFaces(src: Bitmap): List<FloatArray> {
        val long = max(src.width, src.height)
        val s = if (long > 1280) 1280f / long else 1f
        val det = if (s < 1f) Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true) else src
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setMinFaceSize(0.04f)
                .build(),
        )
        val types = intArrayOf(
            FaceLandmark.LEFT_EYE, FaceLandmark.RIGHT_EYE, FaceLandmark.NOSE_BASE,
            FaceLandmark.MOUTH_LEFT, FaceLandmark.MOUTH_RIGHT,
        )
        try {
            // Upright first; sideways photos are retried turned 90° each way.
            for (rot in intArrayOf(0, 90, 270)) {
                val img = if (rot == 0) det else Bitmap.createBitmap(det, 0, 0, det.width, det.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
                val found = detector.process(InputImage.fromBitmap(img, 0)).await()
                if (img !== det) img.recycle()
                val faces = found
                    .sortedByDescending { it.boundingBox.width() * it.boundingBox.height() }
                    .mapNotNull { face ->
                        val raw = FloatArray(10)
                        for ((i, type) in types.withIndex()) {
                            val p = face.getLandmark(type)?.position ?: return@mapNotNull null
                            // back to upright-photo coordinates, then to the full-size photo
                            val (x, y) = when (rot) {
                                90 -> p.y to (det.height - 1 - p.x)
                                270 -> (det.width - 1 - p.y) to p.x
                                else -> p.x to p.y
                            }
                            raw[2 * i] = x / s
                            raw[2 * i + 1] = y / s
                        }
                        ImageMath.orderFacePoints(raw)
                    }
                    .take(MAX_FACES)
                if (faces.isNotEmpty()) return faces
            }
            return emptyList()
        } finally {
            detector.close()
            if (det !== src) det.recycle()
        }
    }

    /** Tone settings from a small copy of the photo. */
    private fun toneOf(src: Bitmap): ImageMath.Tone {
        val s = 256f / max(src.width, src.height)
        val small = if (s < 1f) Bitmap.createScaledBitmap(src, max(1, (src.width * s).toInt()), max(1, (src.height * s).toInt()), true) else src
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        if (small !== src) small.recycle()
        return ImageMath.tone(px)
    }

    /** A rebuilt face and where it belongs in the user's photo. */
    private class Face(val image: Bitmap, val toPhoto: Matrix, val width: Float)

    private suspend fun restoreFaces(src: Bitmap, faces: List<FloatArray>, strength: Float, onDone: (Double) -> Unit): List<Face> {
        if (!FaceGuard.allowed(context)) throw IllegalStateException("not enough memory for the face model")
        val size = ImageMath.FACE
        val mask = ImageMath.faceMask()
        val out = ArrayList<Face>()
        FaceGuard.begin(context)
        try {
            openSession(GFPGAN).use { gfp ->
                faces.forEachIndexed { i, lm ->
                    coroutineContext.ensureActive()
                    val (a, b, tx, ty) = ImageMath.similarity(lm, ImageMath.TEMPLATE).toList()
                    val m = Matrix().apply { setValues(floatArrayOf(a, -b, tx, b, a, ty, 0f, 0f, 1f)) }
                    val inv = Matrix()
                    if (m.invert(inv)) {
                        val scale = hypot(a, b)
                        val crop = cropFace(src, m, scale)
                        val face = runFace(gfp, crop, mask, strength)
                        crop.recycle()
                        out += Face(face, inv, size / scale)
                    }
                    onDone((i + 1.0) / faces.size)
                }
            }
        } finally {
            FaceGuard.end(context)
        }
        return out
    }

    /** Upright 512×512 cut of one face. Big faces are taken from a smaller copy, so they stay smooth. */
    private fun cropFace(src: Bitmap, m: Matrix, scale: Float): Bitmap {
        val size = ImageMath.FACE
        var from = src
        val local = Matrix(m)
        if (scale < 0.6f) {
            from = resized(src, max(1, (src.width * scale).toInt()), max(1, (src.height * scale).toInt()))
            local.preScale(src.width.toFloat() / from.width, src.height.toFloat() / from.height)
        }
        val crop = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(crop).drawRect(
            0f, 0f, size.toFloat(), size.toFloat(),
            Paint(Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(from, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(local) }
            },
        )
        if (from !== src) from.recycle()
        return crop
    }

    private fun runFace(session: OrtSession, crop: Bitmap, mask: FloatArray, strength: Float): Bitmap {
        val size = ImageMath.FACE
        val plane = size * size
        val px = IntArray(plane)
        crop.getPixels(px, 0, size, 0, 0, size, size)
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = px[i]
            data[i] = ((p shr 16) and 255) / 255f
            data[plane + i] = ((p shr 8) and 255) / 255f
            data[2 * plane + i] = (p and 255) / 255f
        }
        return infer(session, data, size, size) { o, op ->
            val out = IntArray(plane) { i -> argb(o[i], o[op + i], o[2 * op + i], (mask[i] * strength * 255f + 0.5f).toInt()) }
            Bitmap.createBitmap(out, size, size, Bitmap.Config.ARGB_8888)
        }
    }

    /** Blends a face into [dst] ([k] = size of dst compared to the photo). [tone] when dst is already finished. */
    private fun paste(dst: Bitmap, face: Face, k: Float, tone: ImageMath.Tone?) {
        var img = face.image
        if (tone != null) {
            val n = img.width
            val px = IntArray(n * n)
            img.getPixels(px, 0, n, 0, 0, n, n)
            for (i in px.indices) px[i] = ImageMath.applyTone(px[i], tone)
            img = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
            face.image.recycle()
        }
        val shrink = face.width * k / img.width
        val m = Matrix(face.toPhoto).apply { postScale(k, k) }
        if (shrink < 0.6f) {
            val s = max(1, (img.width * shrink).toInt())
            val small = resized(img, s, s)
            m.preScale(img.width.toFloat() / s, img.height.toFloat() / s)
            img.recycle(); img = small
        }
        Canvas(dst).drawBitmap(img, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        img.recycle()
    }

    companion object {
        const val STRONG = "esrgan_x2plus.onnx"
        const val FINAL = "esrgan_x4v3.onnx"
        const val GFPGAN = "gfpgan_v14.onnx"
        const val MAX_FACES = 8

        private fun c(v: Float): Int = (v * 255f + 0.5f).toInt().coerceIn(0, 255)
        private fun argb(r: Float, g: Float, b: Float, a: Int): Int =
            (a.coerceIn(0, 255) shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }
}
