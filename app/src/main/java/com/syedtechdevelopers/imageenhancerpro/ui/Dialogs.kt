package com.syedtechdevelopers.imageenhancerpro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.syedtechdevelopers.imageenhancerpro.AppViewModel

@Composable
private fun DialogCard(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(C.card)
                .border(1.dp, C.line, RoundedCornerShape(26.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Text(
        text, color = C.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
fun InfoDialog(vm: AppViewModel, version: String, showPrivacyOptions: Boolean, onPrivacy: () -> Unit, onPrivacyOptions: () -> Unit, onRate: () -> Unit) {
    DialogCard({ vm.showInfo = false }) {
        Text("Image Enhancer Pro – AI 4K", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text("Version $version • by SyedTechdevelopers", color = C.muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "Your photos are enhanced 100% on your phone. They are never uploaded to any server.",
            color = C.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        OutlineButton("⭐  Rate the app", Modifier.fillMaxWidth(), onClick = onRate)
        Spacer(Modifier.height(10.dp))
        OutlineButton("Privacy Policy", Modifier.fillMaxWidth(), onClick = onPrivacy)
        if (showPrivacyOptions) {
            Spacer(Modifier.height(10.dp))
            OutlineButton("Ad privacy options", Modifier.fillMaxWidth(), onClick = onPrivacyOptions)
        }
        Spacer(Modifier.height(4.dp))
        TextLink("Close") { vm.showInfo = false }
    }
}

/** Dim overlay while the Enhance ad loads. */
@Composable
fun AdLoadingOverlay() {
    Box(
        Modifier
            .fillMaxSize()
            .background(C.bg.copy(alpha = 0.8f))
            .clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = C.purple)
            Spacer(Modifier.height(14.dp))
            Text("Loading…", fontWeight = FontWeight.Bold)
            Text("Watch the full ad to start enhancing", color = C.muted, fontSize = 13.sp)
        }
    }
}

/** Back or Cancel while enhancing: ask first, so the work is not lost by mistake. */
@Composable
fun StopDialog(vm: AppViewModel) {
    DialogCard({ vm.showStop = false }) {
        Text("⚠️", fontSize = 40.sp)
        Text("Stop enhancing?", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(6.dp))
        Text("Your photo is almost ready. If you stop now, this enhance is lost.", color = C.muted, textAlign = TextAlign.Center, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        GradientButton("Keep enhancing", onClick = { vm.showStop = false })
        Spacer(Modifier.height(4.dp))
        TextLink("Stop") { vm.cancel() }
    }
}

/** No internet: enhancing waits until the phone is online. Refresh checks again. */
@Composable
fun OfflineDialog(vm: AppViewModel) {
    var checking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(vm.net.online) {
        if (vm.net.online) {
            vm.showOffline = false
            vm.message = "Connected! Tap Enhance to continue."
        }
    }
    androidx.compose.runtime.LaunchedEffect(checking) {
        if (checking) {
            kotlinx.coroutines.delay(900)
            if (!vm.net.refresh()) vm.message = "Still offline. Turn on Wi-Fi or mobile data."
            checking = false
        }
    }
    DialogCard({ vm.showOffline = false }) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(C.red.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) { Text("📡", fontSize = 40.sp) }
        Spacer(Modifier.height(12.dp))
        Text("You're offline", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Connect to the internet to enhance your photo. Turn on Wi-Fi or mobile data, then tap Refresh.",
            color = C.muted, textAlign = TextAlign.Center, fontSize = 14.sp,
        )
        Spacer(Modifier.height(18.dp))
        GradientButton(if (checking) "Checking…" else "↻  Refresh", enabled = !checking, onClick = { checking = true })
        Spacer(Modifier.height(4.dp))
        TextLink("Close") { vm.showOffline = false }
    }
}
