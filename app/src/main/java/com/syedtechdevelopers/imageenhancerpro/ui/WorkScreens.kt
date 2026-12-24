package com.syedtechdevelopers.imageenhancerpro.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syedtechdevelopers.imageenhancerpro.AppViewModel
import com.syedtechdevelopers.imageenhancerpro.ads.NativeAdCard
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.syedtechdevelopers.imageenhancerpro.ai.Stage
import kotlin.math.min
import kotlin.math.roundToInt

private fun Stage.label() = when (this) {
    Stage.Preparing -> "Starting AI engine…"
    Stage.Faces -> "Finding faces…"
    Stage.Upscale -> "Removing blur, building 4K…"
    Stage.Restore -> "Restoring faces & details…"
    Stage.Finishing -> "Finishing touches…"
}

@Composable
fun WorkingScreen(vm: AppViewModel) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        view.keepScreenOn = true // screen stays awake until the photo is ready
        onDispose { view.keepScreenOn = false }
    }
    val p by animateFloatAsState(vm.progress, tween(400), label = "progress")
    val move = rememberInfiniteTransition(label = "scan")
    val scan by move.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "line")
    // "Time left" from the real speed of this phone, refreshed with the progress.
    var left by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm.startedAt) {
        while (true) {
            left = timeLeft(vm.progress, SystemClock.elapsedRealtime() - vm.startedAt)
            delay(1500)
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        // One native ad while waiting (+ the banner under every screen)
        Spacer(Modifier.height(6.dp))
        NativeAdCard(Modifier.padding(horizontal = 16.dp), slot = "work")
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val photoHeight = (maxHeight - 270.dp).coerceIn(150.dp, 380.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // The user's photo with a scan line moving over it
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(photoHeight)
                        .clip(RoundedCornerShape(24.dp))
                        .background(C.card)
                        .border(2.dp, C.grad, RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    vm.sourcePreview?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(C.bg.copy(alpha = 0.38f))
                        val y = size.height * scan
                        val g = 60.dp.toPx()
                        drawRect(
                            Brush.verticalGradient(listOf(Color.Transparent, C.purple.copy(alpha = 0.55f), Color.Transparent), startY = y - g, endY = y + g),
                            topLeft = Offset(0f, y - g), size = Size(size.width, 2 * g),
                        )
                        drawLine(Color.White, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                    }
                    Text("${(p * 100).roundToInt()}%", fontSize = 54.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.height(14.dp))
                Text(vm.stage.label(), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).background(C.card2)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0.02f, 1f)).clip(RoundedCornerShape(50)).background(C.grad))
                }
                Spacer(Modifier.height(8.dp))
                Text(left ?: "Calculating time…", fontSize = 14.sp, color = C.muted)
                Spacer(Modifier.height(12.dp))
                // Warning: leaving the screen can stop the AI.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(C.gold.copy(alpha = 0.12f))
                        .border(1.dp, C.gold.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("⚠️  Do not close the app", color = C.gold, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("🔒 100% on your phone • private", color = C.text, fontSize = 13.sp, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Cancel", color = C.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.showStop = true }.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** "About 20 sec left", rounded up so it never promises too little; null until there is enough to go on. */
internal fun timeLeft(progress: Float, elapsedMs: Long): String? {
    if (progress >= 0.97f) return "Almost done…"
    if (progress < 0.1f || elapsedMs < 1500) return null
    val sec = (elapsedMs / 1000.0 * (1 - progress) / progress).toInt() + 1
    return if (sec < 60) "About ${(sec + 4) / 5 * 5} sec left" else "About ${(sec + 59) / 60} min left"
}

@Composable
fun ResultScreen(vm: AppViewModel, onSave: () -> Unit, onShare: () -> Unit, onNew: () -> Unit) {
    val before = vm.sourcePreview
    val after = vm.resultPreview
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("✨ Enhanced!", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text("${vm.resultSize} • drag to compare, zoom to see detail", fontSize = 12.sp, color = C.muted)
            }
            Pill("AI 4K", C.gold)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            if (before != null && after != null) BeforeAfter(before, after)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GradientButton(
                if (vm.saving) "Saving…" else if (vm.saved) "✓  Saved" else "⬇  Save 4K",
                Modifier.weight(1.4f), enabled = !vm.saving && !vm.saved, onClick = onSave,
            )
            OutlineButton("Share", Modifier.weight(1f).height(58.dp), onClick = onShare)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "＋  Enhance another photo", color = C.purple, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onNew)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Compare the original and the enhanced photo: drag to move the line, pinch or double-tap to zoom in,
 * and when zoomed drag the photo itself (the line still moves when grabbed at the line).
 */
@Composable
fun BeforeAfter(before: ImageBitmap, after: ImageBitmap) {
    val split = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(after) { // opening sweep: shows the whole difference once
        split.animateTo(0.12f, tween(1100))
        split.animateTo(0.5f, tween(600))
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(C.card),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(after) {
                    fun clamp(o: Offset): Offset {
                        val s = min(size.width.toFloat() / after.width, size.height.toFloat() / after.height) * zoom
                        val mx = max(0f, (after.width * s - size.width) / 2)
                        val my = max(0f, (after.height * s - size.height) / 2)
                        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
                    }
                    fun zoomTo(z: Float, at: Offset) {
                        val c = at - Offset(size.width / 2f, size.height / 2f)
                        val n = z.coerceIn(1f, 6f)
                        off = c + (off - c) * (n / zoom)
                        zoom = n
                        off = clamp(off)
                    }
                    var lastTap = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val line = zoom <= 1.01f || abs(down.position.x - split.value * size.width) < 36.dp.toPx()
                        var moved = false
                        var pinched = false
                        while (true) {
                            val e = awaitPointerEvent()
                            val on = e.changes.count { it.pressed }
                            if (on == 0) break
                            if (on >= 2) {
                                pinched = true
                                zoomTo(zoom * e.calculateZoom(), e.calculateCentroid())
                                off = clamp(off + e.calculatePan())
                            } else if (!pinched) {
                                val ch = e.changes.first { it.pressed }
                                if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                if (moved) {
                                    if (line) {
                                        val x = (ch.position.x / size.width).coerceIn(0f, 1f)
                                        scope.launch { split.snapTo(x) }
                                    } else {
                                        off = clamp(off + e.calculatePan())
                                    }
                                }
                            }
                            e.changes.forEach { it.consume() }
                        }
                        if (!moved && !pinched) {
                            if (down.uptimeMillis - lastTap < 350) {
                                if (zoom > 1.01f) { zoom = 1f; off = Offset.Zero } else zoomTo(3f, down.position)
                                lastTap = 0L
                            } else {
                                lastTap = down.uptimeMillis
                            }
                        }
                    }
                },
        ) {
            val s = min(size.width / after.width, size.height / after.height) * zoom
            val dw = after.width * s
            val dh = after.height * s
            val dst = IntOffset(((size.width - dw) / 2 + off.x).roundToInt(), ((size.height - dh) / 2 + off.y).roundToInt())
            val dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
            val x = size.width * split.value
            clipRect(left = x) {
                drawImage(after, IntOffset.Zero, IntSize(after.width, after.height), dst, dstSize, filterQuality = FilterQuality.High)
            }
            clipRect(right = x) {
                drawImage(before, IntOffset.Zero, IntSize(before.width, before.height), dst, dstSize, filterQuality = FilterQuality.Low)
            }
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
            drawCircle(Color.White, 22.dp.toPx(), Offset(x, size.height / 2))
            drawCircle(C.purple, 18.dp.toPx(), Offset(x, size.height / 2))
            val a = 6.dp.toPx()
            val cy = size.height / 2
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(x - 4.dp.toPx(), cy - a); lineTo(x - 4.dp.toPx() - a, cy); lineTo(x - 4.dp.toPx(), cy + a); close()
                moveTo(x + 4.dp.toPx(), cy - a); lineTo(x + 4.dp.toPx() + a, cy); lineTo(x + 4.dp.toPx(), cy + a); close()
            }
            drawPath(path, Color.White)
        }
        Tag("BEFORE", Color.White, Modifier.align(Alignment.TopStart).padding(10.dp))
        Tag("AFTER ✨", C.gold, Modifier.align(Alignment.TopEnd).padding(10.dp))
        Text(
            if (zoom > 1.01f) "↺  Fit" else "🔍  Zoom",
            color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(50))
                .background(C.bg.copy(alpha = 0.78f))
                .clickable { if (zoom > 1.01f) { zoom = 1f; off = Offset.Zero } else zoom = 3f }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}
