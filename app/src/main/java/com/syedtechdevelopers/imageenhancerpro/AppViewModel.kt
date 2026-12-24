package com.syedtechdevelopers.imageenhancerpro

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.syedtechdevelopers.imageenhancerpro.ai.Enhancer
import com.syedtechdevelopers.imageenhancerpro.ai.ImageIO
import com.syedtechdevelopers.imageenhancerpro.ai.MissingModelsException
import com.syedtechdevelopers.imageenhancerpro.ai.Stage
import com.syedtechdevelopers.imageenhancerpro.data.AdSchedule
import com.syedtechdevelopers.imageenhancerpro.data.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

enum class Screen { Home, Working, Result }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val adSchedule = AdSchedule(app)
    val net = Net(app)
    private val enhancer by lazy { Enhancer(app) }

    var screen by mutableStateOf(Screen.Home)

    /** Photo as loaded (max 2048 px) and its on-screen preview. */
    var source: Bitmap? = null; private set
    var sourcePreview by mutableStateOf<ImageBitmap?>(null); private set
    var loadingPhoto by mutableStateOf(false); private set

    var result: Bitmap? = null; private set
    var resultPreview by mutableStateOf<ImageBitmap?>(null); private set
    var resultSize by mutableStateOf("")

    var progress by mutableFloatStateOf(0f)
    var stage by mutableStateOf(Stage.Preparing)

    var showInfo by mutableStateOf(false)
    var showStop by mutableStateOf(false)
    var showOffline by mutableStateOf(false)
    var waitingForAd by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false); private set
    var saved by mutableStateOf(false); private set

    /** When the running enhance started (elapsedRealtime), for the "time left" text. */
    var startedAt = 0L; private set

    private var job: Job? = null

    fun pick(uri: Uri) {
        loadingPhoto = true
        viewModelScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { ImageIO.decode(getApplication(), uri) }
                setSource(bmp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "Could not open this photo. Please try another one."
            } finally {
                loadingPhoto = false
            }
        }
    }

    /** Also used by screenshot tests. */
    fun setSource(bmp: Bitmap) {
        // Old bitmaps are left to the garbage collector: a running save or a fading screen may still use them.
        source = bmp
        sourcePreview = bmp.asImageBitmap()
        clearResult()
        screen = Screen.Home
    }

    fun clearPhoto() {
        source = null; sourcePreview = null
        clearResult()
        screen = Screen.Home
    }

    private fun clearResult() {
        result = null; resultPreview = null; saved = false
    }

    /** Runs after the Enhance ad was watched (or no ad was available). */
    fun startEnhance() {
        val src = source ?: return
        if (job?.isActive == true) return
        if (!enhancer.modelsPresent()) {
            message = "AI files are missing. Please install the app from Google Play."
            return
        }
        adSchedule.counted()
        startedAt = SystemClock.elapsedRealtime()
        progress = 0f
        stage = Stage.Preparing
        screen = Screen.Working
        val before = job
        job = viewModelScope.launch {
            before?.cancelAndJoin() // a cancelled run finishes its last step first
            val me = coroutineContext[Job]
            try {
                val out = enhancer.enhance(src) { p, s ->
                    viewModelScope.launch(Dispatchers.Main) {
                        if (job === me && screen == Screen.Working) {
                            if (p > progress) progress = p
                            stage = s
                        }
                    }
                }
                showStop = false
                setResult(out)
                progress = 1f
                if (enhancer.reduced) message = "Your phone was low on memory, so a lighter mode was used. Close other apps for the best quality."
            } catch (e: CancellationException) {
                throw e // cancel() already went back to Home
            } catch (e: MissingModelsException) {
                message = "AI files are missing. Please install the app from Google Play."
                screen = Screen.Home
            } catch (e: OutOfMemoryError) {
                message = "Not enough memory on this phone. Close other apps and try again."
                screen = Screen.Home
            } catch (e: Throwable) {
                message = "Something went wrong. Please try again."
                screen = Screen.Home
            }
        }
    }

    fun setResult(out: Bitmap) {
        clearResult()
        result = out
        resultPreview = ImageIO.scaledCopy(out, PREVIEW).asImageBitmap()
        resultSize = "${out.width} × ${out.height}"
        screen = Screen.Result
    }

    fun cancel() {
        showStop = false
        job?.cancel()
        screen = Screen.Home
    }

    fun save(long: Int) {
        val img = result ?: return
        saving = true
        viewModelScope.launch {
            message = try {
                withContext(Dispatchers.IO) { ImageIO.saveToGallery(getApplication(), img, long) }
                if (result === img) saved = true
                if (long >= 4096) "Saved in 4K to Gallery › Pictures › Image Enhancer Pro" else "Saved in HD to Gallery › Pictures › Image Enhancer Pro"
            } catch (e: Throwable) {
                "Could not save the photo. Please try again."
            }
            saving = false
        }
    }

    override fun onCleared() {
        net.close()
    }

    companion object {
        /** Big enough to show real detail when the user zooms in. */
        const val PREVIEW = 2560
    }
}
