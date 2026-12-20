package com.personalaios.app.enforcer.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.enforcer.OverlayController
import com.personalaios.app.enforcer.OverlayMode
import com.personalaios.app.ui.components.rememberPktNow
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun OverlayRoot(controller: OverlayController) {
    val mode = controller.mode ?: return
    Box(
        Modifier
            .fillMaxSize()
            .background(OsColors.Black)
            .safeDrawingPadding()
            .padding(top = 12.dp),
    ) {
        when (mode) {
            is OverlayMode.Hard -> BlockScreen(
                mode = mode,
                onGoBack = controller::goHome,
                onProof = controller::openProof,
                onNeedApp = controller::openGate,
            )
            is OverlayMode.Soft -> PauseScreen(
                mode = mode,
                onContinue = controller::grantSoftPass,
                onGoBack = controller::goHome,
            )
            is OverlayMode.Gate -> UnlockGateScreen(mode.controller)
        }
    }
}

private fun timeLeft(block: BlockDto?, now: LocalDateTime): String? {
    val end = block?.window()?.end ?: return null
    return "${Pkt.countdown(Pkt.minutesUntil(end, now.toLocalTime()))} left"
}

/** Shared calm layout: a violet dot, one headline, one supporting line, then the actions. */
@Composable
private fun CalmScreen(
    eyebrow: String,
    headline: String,
    supporting: String?,
    actions: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(10.dp).clip(CircleShape).background(OsColors.Violet))
        Spacer(Modifier.height(28.dp))
        Text(eyebrow, color = OsColors.TextDim, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(headline, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        if (supporting != null) {
            Spacer(Modifier.height(10.dp))
            Text(supporting, color = OsColors.VioletSoft, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.weight(1f))
        actions()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun BlockScreen(mode: OverlayMode.Hard, onGoBack: () -> Unit, onProof: () -> Unit, onNeedApp: () -> Unit) {
    val now = rememberPktNow(5_000)
    CalmScreen(
        eyebrow = "${mode.label} is resting",
        headline = mode.block?.title ?: "Focus time",
        supporting = timeLeft(mode.block, now),
    ) {
        Button(onClick = onGoBack, modifier = Modifier.fillMaxWidth().height(60.dp)) {
            Text("Go Back", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onProof) { Text("Add Proof", color = OsColors.TextDim) }
        TextButton(onClick = onNeedApp) { Text("I really need this app", color = OsColors.TextDim) }
    }
}

@Composable
private fun PauseScreen(mode: OverlayMode.Soft, onContinue: () -> Unit, onGoBack: () -> Unit) {
    var left by remember(mode.pkg) { mutableIntStateOf(PAUSE_SECONDS) }
    LaunchedEffect(mode.pkg) {
        while (left > 0) {
            delay(1000)
            left -= 1
        }
    }
    CalmScreen(
        eyebrow = "You opened ${mode.label}",
        headline = "Is this what you meant to do?",
        supporting = mode.block?.title?.let { "Right now: $it" },
    ) {
        Button(onClick = onGoBack, modifier = Modifier.fillMaxWidth().height(60.dp)) {
            Text("Go Back", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onContinue, enabled = left <= 0) {
            Text(
                if (left > 0) "Continue in ${left}s" else "Continue for ${OverlayController.SOFT_PASS_MINUTES} minutes",
                color = OsColors.TextDim,
            )
        }
    }
}

private const val PAUSE_SECONDS = 10
