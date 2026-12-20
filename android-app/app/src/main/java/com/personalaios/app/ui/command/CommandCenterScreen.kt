package com.personalaios.app.ui.command

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.QuotaDto
import com.personalaios.app.data.schedule.ScheduleEngine
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.Pill
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.components.lockColor
import com.personalaios.app.ui.components.lockLabel
import com.personalaios.app.ui.components.rememberPktNow
import com.personalaios.app.ui.openUrl
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.Pkt
import java.time.LocalDateTime

@Composable
fun CommandCenterScreen(vm: OsViewModel, onSubmitProof: () -> Unit) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val demo by vm.demo.collectAsStateWithLifecycle()
    val stale by vm.stale.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val now = rememberPktNow()
    val context = LocalContext.current
    val d = dashboard

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Command Center", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${now.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} · ${Pkt.format(now.toLocalTime())} PKT" +
                        (d?.dayType?.takeIf { it.isNotBlank() }?.let { " · ${it.replace('_', ' ')}" } ?: ""),
                    color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                )
            }
            if (demo) Pill("DEMO", OsColors.Warn)
            if (stale && !demo) Pill("OFFLINE", OsColors.Bad)
            IconButton(onClick = { vm.refresh(announce = true) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = OsColors.TextDim)
            }
        }

        StatusBanner(vm.engine, now, d?.powerState?.alert, d?.alignmentScore)

        if (d == null) {
            OsCard {
                Text(if (stale) "No data yet" else "Loading today…", style = MaterialTheme.typography.titleMedium)
                if (stale) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "n8n is not reachable and nothing is cached. Turn on Demo Mode in Settings, or check the connection.",
                        color = OsColors.TextDim,
                    )
                }
            }
        } else {

        SectionLabel("Today's mandatory quotas")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuotaCard("Snap Lenses", d.quotas.snapLenses, Modifier.weight(1f))
            QuotaCard(
                "Auto Emails", d.quotas.emailOutreach, Modifier.weight(1f),
                actionLabel = if (busy == "outreach") "Starting…" else "1-Tap Launch",
                actionEnabled = busy == null && d.quotas.emailOutreach.done < d.quotas.emailOutreach.target,
                onAction = vm::launchOutreach,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuotaCard("Personalized DMs", d.quotas.dmOutreach, Modifier.weight(1f))
            QuotaCard("Branding Posts", d.quotas.brandingPosts, Modifier.weight(1f))
        }

        SectionLabel("Active mission")
        MissionCard(d.activeBlock, now, busy, onSubmitProof, onReplan = vm::replan)

        SectionLabel("Prayer-anchored roadmap")
        OsCard {
            if (d.roadmap.isEmpty()) Text("No roadmap for today yet.", color = OsColors.TextDim)
            d.roadmap.forEachIndexed { i, block ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = OsColors.Outline)
                RoadmapRow(block, now, isActive = block.id == d.activeBlock?.id)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { context.openUrl(d.sourceLinks.notionUrl) },
                enabled = d.sourceLinks.notionUrl.isNotBlank(), modifier = Modifier.weight(1f),
            ) { Text("Open Notion") }
            OutlinedButton(
                onClick = { context.openUrl(d.sourceLinks.sheetUrl) },
                enabled = d.sourceLinks.sheetUrl.isNotBlank(), modifier = Modifier.weight(1f),
            ) { Text("Open Sheet") }
        }
        Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StatusBanner(engine: ScheduleEngine, now: LocalDateTime, serverAlert: String?, alignment: Int?) {
    // Computed on the phone from the profile so it is live and correct with no network.
    val power = engine.powerState(now)
    val on = power.status == ScheduleEngine.POWER_ON
    val next = Pkt.parse(power.nextChangePkt)
    val alert = power.alert ?: serverAlert
    OsCard(accent = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel("Prayer anchor")
                Text(engine.anchorLabel(now), style = MaterialTheme.typography.titleMedium)
            }
            if (alignment != null) {
                Column(horizontalAlignment = Alignment.End) {
                    SectionLabel("Alignment")
                    Text("$alignment", style = MaterialTheme.typography.headlineSmall, color = OsColors.VioletSoft)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(if (on) "POWER ON" else "LOAD-SHEDDING · BATTERY MODE", if (on) OsColors.Good else OsColors.Warn)
            Spacer(Modifier.width(10.dp))
            if (next != null) {
                Text(
                    "${if (on) "Blackout" else "Power back"} in ${Pkt.countdown(Pkt.minutesUntil(next, now.toLocalTime()))} · ${power.nextChangePkt}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (!alert.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(alert, color = OsColors.Warn, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun QuotaCard(
    title: String,
    quota: QuotaDto,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: () -> Unit = {},
) {
    val done = quota.target > 0 && quota.done >= quota.target
    OsCard(modifier) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = OsColors.TextDim)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${quota.done}", style = MaterialTheme.typography.headlineMedium,
                color = if (done) OsColors.Good else OsColors.Text,
            )
            Text("/${quota.target}", style = MaterialTheme.typography.titleMedium, color = OsColors.TextDim, modifier = Modifier.padding(bottom = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { if (quota.target > 0) (quota.done.toFloat() / quota.target).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = if (done) OsColors.Good else OsColors.Violet,
            trackColor = OsColors.Outline,
        )
        if (actionLabel != null) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onAction, enabled = actionEnabled, modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) { Text(actionLabel, maxLines = 1) }
        }
    }
}

private fun timing(block: BlockDto, now: LocalDateTime): String {
    val w = block.window() ?: return ""
    val t = now.toLocalTime()
    return when {
        w.contains(t) -> "${Pkt.countdown(Pkt.minutesUntil(w.end, t))} left"
        t.isBefore(w.start) -> "starts in ${Pkt.countdown(Pkt.minutesUntil(w.start, t))}"
        else -> "ended"
    }
}

@Composable
private fun MissionCard(block: BlockDto?, now: LocalDateTime, busy: String?, onSubmitProof: () -> Unit, onReplan: (String) -> Unit) {
    OsCard(accent = true) {
        if (block == null) {
            Text("Nothing scheduled right now", style = MaterialTheme.typography.titleMedium)
            Text("Rest, or pull tomorrow forward.", color = OsColors.TextDim)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(lockLabel(block.lockMode), lockColor(block.lockMode))
                Spacer(Modifier.width(8.dp))
                Text("${block.startPkt}–${block.endPkt} · ${timing(block, now)}", color = OsColors.VioletSoft, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(10.dp))
            Text(block.title, style = MaterialTheme.typography.titleLarge)
            if (block.nextAction.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(block.nextAction, style = MaterialTheme.typography.bodyLarge)
            }
            if (block.proofRequired.isNotBlank() && !block.proofRequired.equals("none", ignoreCase = true)) {
                Spacer(Modifier.height(8.dp))
                Text("Proof: ${block.proofRequired}", color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = onSubmitProof, modifier = Modifier.fillMaxWidth()) { Text("Submit Proof", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onReplan("power_low") }, enabled = busy == null, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text(if (busy == "replan_power_low") "Replanning…" else "No Light / Swap", maxLines = 1) }
            OutlinedButton(
                onClick = { onReplan("uni_free_gap") }, enabled = busy == null, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text(if (busy == "replan_uni_free_gap") "Replanning…" else "1-Hr Free Gap", maxLines = 1) }
        }
    }
}

@Composable
private fun RoadmapRow(block: BlockDto, now: LocalDateTime, isActive: Boolean) {
    val past = block.window()?.end?.let { !it.isAfter(now.toLocalTime()) } == true
    val color = when {
        isActive -> OsColors.Text
        past -> OsColors.TextDim.copy(alpha = 0.6f)
        else -> OsColors.Text
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(64.dp)) {
            Text(block.startPkt, color = if (isActive) OsColors.VioletSoft else color, fontWeight = FontWeight.SemiBold)
            Text(block.endPkt, color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.weight(1f)) {
            Text(block.title, color = color, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal)
            if (block.anchor.isNotBlank()) Text(block.anchor, color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
        }
        if (block.isHard || block.isSoft) Pill(if (block.isHard) "HARD" else "SOFT", lockColor(block.lockMode))
    }
}
