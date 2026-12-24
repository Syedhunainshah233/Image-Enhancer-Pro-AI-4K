package com.syedtechdevelopers.imageenhancerpro.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syedtechdevelopers.imageenhancerpro.AppViewModel
import com.syedtechdevelopers.imageenhancerpro.R
import com.syedtechdevelopers.imageenhancerpro.ads.NativeAdCard
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun TopBar(vm: AppViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(R.drawable.logo), null,
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Image Enhancer Pro", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = C.text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(RoundedCornerShape(6.dp)).background(C.gold2).padding(horizontal = 6.dp, vertical = 1.dp),
                ) { Text("AI 4K", fontSize = 11.sp, fontWeight = FontWeight.Black, color = C.bg) }
                Spacer(Modifier.width(6.dp))
                Text("Blur → Crystal clear", fontSize = 12.sp, color = C.muted)
            }
        }
        Icon(
            Icons.Filled.Info, "Info", tint = C.muted,
            modifier = Modifier.clip(CircleShape).clickable { vm.showInfo = true }.padding(8.dp),
        )
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, onPick: () -> Unit, onEnhance: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(vm)
        // One native ad on this screen (+ the banner under every screen)
        NativeAdCard(Modifier.padding(horizontal = 16.dp), slot = "home")
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            val preview = vm.sourcePreview
            if (preview == null) {
                UploadBox(vm.loadingPhoto, onPick)
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp))
                        .background(C.card)
                        .border(1.dp, C.line, RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(preview, "Your photo", Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                    Row(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(50))
                            .background(C.bg.copy(alpha = 0.75f))
                            .clickable(onClick = onPick)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Change", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Icon(
                        Icons.Filled.Close, "Remove", tint = C.text,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clip(CircleShape)
                            .background(C.bg.copy(alpha = 0.75f))
                            .clickable { vm.clearPhoto() }
                            .padding(6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!vm.net.online) OfflineStrip { vm.net.refresh() }
        GradientButton(
            if (vm.sourcePreview == null) "📷  Upload Photo" else "✨  Enhance",
            Modifier.padding(horizontal = 16.dp),
            onClick = { if (vm.sourcePreview == null) onPick() else onEnhance() },
        )
        Spacer(Modifier.height(12.dp))
    }
}

/** Empty state: a live before/after demo, so it is clear at once what the app does. Tap anywhere to pick. */
@Composable
private fun UploadBox(loading: Boolean, onPick: () -> Unit) {
    val before = ImageBitmap.imageResource(R.drawable.demo_before)
    val after = ImageBitmap.imageResource(R.drawable.demo_after)
    val move = rememberInfiniteTransition(label = "demo")
    val split by move.animateFloat(0.12f, 0.88f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "split")
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(C.card)
            .border(2.dp, C.grad, RoundedCornerShape(24.dp))
            .clickable(enabled = !loading, onClickLabel = "Upload photo", onClick = onPick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = max(size.width / after.width, size.height / after.height)
            val dst = IntSize((after.width * s).roundToInt(), (after.height * s).roundToInt())
            val at = IntOffset(((size.width - dst.width) / 2).roundToInt(), ((size.height - dst.height) / 2).roundToInt())
            val x = size.width * split
            drawImage(after, IntOffset.Zero, IntSize(after.width, after.height), at, dst)
            clipRect(right = x) { drawImage(before, IntOffset.Zero, IntSize(before.width, before.height), at, dst) }
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
            drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to C.bg.copy(alpha = 0.95f)))
        }
        Tag("BEFORE", C.text, Modifier.align(Alignment.TopStart).padding(12.dp))
        Tag("AFTER ✨", C.gold, Modifier.align(Alignment.TopEnd).padding(12.dp))
        if (loading) {
            Box(Modifier.fillMaxSize().background(C.bg.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = C.purple)
            }
        } else {
            Column(
                Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Make any photo sharp & clear", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text("Faces, clothes and background, in true 4K", color = C.muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Red strip above the Enhance button while there is no internet. */
@Composable
private fun OfflineStrip(onRefresh: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(C.red.copy(alpha = 0.14f))
            .border(1.dp, C.red.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("📡", fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("No internet connection", color = C.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("Connect to enhance photos", color = C.muted, fontSize = 12.sp)
        }
        Text(
            "Refresh", color = C.text, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(C.red.copy(alpha = 0.6f)).clickable(onClick = onRefresh)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}
