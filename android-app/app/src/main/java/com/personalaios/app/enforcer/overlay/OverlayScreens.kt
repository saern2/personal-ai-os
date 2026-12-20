package com.personalaios.app.enforcer.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalaios.app.OsApplication
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.QuotaKeys
import com.personalaios.app.data.remote.QuotasDto
import com.personalaios.app.enforcer.OverlayController
import com.personalaios.app.enforcer.OverlayMode
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.Pill
import com.personalaios.app.ui.components.rememberPktNow
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.delay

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
            is OverlayMode.Hard -> HardLockScreen(
                mode = mode,
                onStay = controller::goHome,
                onProof = controller::openProof,
                onEmergency = controller::openGate,
            )
            is OverlayMode.Soft -> SoftFrictionScreen(
                mode = mode,
                onContinue = controller::grantSoftPass,
                onLeave = controller::goHome,
            )
            is OverlayMode.Gate -> UnlockGateScreen(mode.controller)
        }
    }
}

@Composable
private fun rememberQuotas(): QuotasDto? {
    val app = LocalContext.current.applicationContext as OsApplication
    val dashboard by app.container.store.dashboard.collectAsState()
    return dashboard?.quotas
}

private fun openQuotaLines(q: QuotasDto?): List<String> = q?.let { quotas ->
    QuotaKeys.all.mapNotNull { k ->
        val v = quotas.byKey(k) ?: return@mapNotNull null
        if (v.done < v.target) "${QuotaKeys.label(k)}  ${v.done}/${v.target}" else null
    }
}.orEmpty()

private fun timeLeft(block: BlockDto?, now: java.time.LocalDateTime): String? {
    val end = block?.window()?.end ?: return null
    return "${Pkt.countdown(Pkt.minutesUntil(end, now.toLocalTime()))} left · ends ${Pkt.format(end)}"
}

@Composable
private fun HardLockScreen(mode: OverlayMode.Hard, onStay: () -> Unit, onProof: () -> Unit, onEmergency: () -> Unit) {
    val now = rememberPktNow(5_000)
    val open = openQuotaLines(rememberQuotas())
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = OsColors.Violet, modifier = Modifier.size(56.dp))
        Pill("HARD LOCK", OsColors.Bad)
        Text("${mode.label} is locked", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        OsCard(accent = true) {
            Text(mode.block?.title ?: "Execution block", style = MaterialTheme.typography.titleLarge)
            timeLeft(mode.block, now)?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = OsColors.VioletSoft, style = MaterialTheme.typography.titleMedium)
            }
            mode.block?.nextAction?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = OsColors.TextDim)
            }
        }
        if (open.isNotEmpty()) {
            OsCard {
                Text("STILL OPEN TODAY", style = MaterialTheme.typography.labelSmall, color = OsColors.TextDim)
                Spacer(Modifier.height(6.dp))
                open.forEach { Text(it) }
            }
        }
        Button(onClick = onStay, modifier = Modifier.fillMaxWidth().height(58.dp)) {
            Text("Stay Locked & Win", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = onProof, modifier = Modifier.fillMaxWidth()) { Text("Submit Proof") }
        TextButton(onClick = onEmergency) { Text("Emergency Unlock (5 questions)", color = OsColors.TextDim) }
    }
}

@Composable
private fun SoftFrictionScreen(mode: OverlayMode.Soft, onContinue: () -> Unit, onLeave: () -> Unit) {
    var left by remember(mode.pkg) { mutableIntStateOf(SOFT_PAUSE_SECONDS) }
    LaunchedEffect(mode.pkg) {
        while (left > 0) {
            delay(1000)
            left -= 1
        }
    }
    val open = openQuotaLines(rememberQuotas())
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = OsColors.Warn, modifier = Modifier.size(48.dp))
        Pill("CHECK-IN", OsColors.Warn)
        Text("You opened ${mode.label}", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text("Is this on today's roadmap, or is it the scroll?", color = OsColors.TextDim, textAlign = TextAlign.Center)
        if (mode.block != null) {
            OsCard {
                Text("RIGHT NOW", style = MaterialTheme.typography.labelSmall, color = OsColors.TextDim)
                Spacer(Modifier.height(6.dp))
                Text(mode.block.title, style = MaterialTheme.typography.titleMedium)
                if (mode.block.nextAction.isNotBlank()) Text(mode.block.nextAction, color = OsColors.TextDim)
            }
        }
        if (open.isNotEmpty()) {
            OsCard {
                Text("STILL OPEN TODAY", style = MaterialTheme.typography.labelSmall, color = OsColors.TextDim)
                Spacer(Modifier.height(6.dp))
                open.forEach { Text(it) }
            }
        }
        Button(onClick = onLeave, modifier = Modifier.fillMaxWidth().height(58.dp)) {
            Text("Leave & get back to work", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = onContinue, enabled = left <= 0, modifier = Modifier.fillMaxWidth()) {
            Text(if (left > 0) "Continue in ${left}s" else "Continue for ${OverlayController.SOFT_PASS_MINUTES} minutes")
        }
    }
}

private const val SOFT_PAUSE_SECONDS = 10
