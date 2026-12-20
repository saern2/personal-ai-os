package com.personalaios.app.ui.command

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.QuotaDto
import com.personalaios.app.data.schedule.ScheduleEngine
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.QuietChip
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.components.rememberPktNow
import com.personalaios.app.ui.openUrl
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.Pkt
import java.time.LocalDateTime

/** The Today tab: one status line, what to do right now, four goals, and a collapsed schedule. */
@Composable
fun CommandCenterScreen(vm: OsViewModel, onSubmitProof: () -> Unit) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val demo by vm.demo.collectAsStateWithLifecycle()
    val stale by vm.stale.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val now = rememberPktNow()
    val d = dashboard

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        StatusPill(
            text = statusLine(vm.engine, now),
            tag = when {
                demo -> "Practice"
                stale -> "Offline"
                else -> null
            },
            onClick = { vm.refresh(announce = true) },
        )

        if (d == null) {
            OsCard {
                Text(if (stale) "Nothing to show yet" else "Loading your day…", style = MaterialTheme.typography.titleMedium)
                if (stale) {
                    Spacer(Modifier.height(6.dp))
                    Text("Your server cannot be reached. Turn on Practice Mode in Settings, or check your connection.", color = OsColors.TextDim)
                }
            }
        } else {
            RightNowCard(d.activeBlock, now, busy, onSubmitProof, onReplan = vm::replan)

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GoalCard("Snap", d.quotas.snapLenses, Modifier.weight(1f))
                    GoalCard(
                        "Emails", d.quotas.emailOutreach, Modifier.weight(1f),
                        chip = if (d.quotas.emailOutreach.done < d.quotas.emailOutreach.target) {
                            if (busy == "outreach") "Starting…" else "Start"
                        } else {
                            null
                        },
                        chipEnabled = busy == null,
                        onChip = vm::launchOutreach,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GoalCard("DMs", d.quotas.dmOutreach, Modifier.weight(1f))
                    GoalCard("Posts", d.quotas.brandingPosts, Modifier.weight(1f))
                }
            }

            ScheduleSection(
                blocks = d.roadmap,
                activeId = ScheduleEngine.activeAt(d.roadmap, now.toLocalTime())?.id,
                now = now,
                notesUrl = d.sourceLinks.notionUrl.ifBlank { d.sourceLinks.sheetUrl },
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** e.g. "After Isha · Power off until 11:45 PM". Computed on the phone, so it is right with no network. */
private fun statusLine(engine: ScheduleEngine, now: LocalDateTime): String {
    val power = engine.powerState(now)
    val on = power.status == ScheduleEngine.POWER_ON
    val until = power.nextChangePkt.takeIf { it.isNotBlank() }?.let { " until ${Pkt.format12(it)}" }.orEmpty()
    return "${engine.anchorShort(now)} · Power ${if (on) "on" else "off"}$until"
}

@Composable
private fun StatusPill(text: String, tag: String?, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(50))
                .background(OsColors.Panel)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(OsColors.Violet))
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (tag != null) {
            Spacer(Modifier.width(10.dp))
            Text(tag, color = OsColors.TextDim, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun RightNowCard(block: BlockDto?, now: LocalDateTime, busy: String?, onSubmitProof: () -> Unit, onReplan: (String) -> Unit) {
    val window = block?.window()
    val time = now.toLocalTime()
    val running = window?.contains(time) == true
    OsCard(accent = true) {
        SectionLabel(if (block == null || running) "Right now" else "Up next")
        Spacer(Modifier.height(12.dp))
        Text(block?.title ?: "Nothing scheduled", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                window == null -> "Rest, or get ahead on tomorrow."
                running -> "${Pkt.countdown(Pkt.minutesUntil(window.end, time))} left"
                time.isBefore(window.start) -> "Starts in ${Pkt.countdown(Pkt.minutesUntil(window.start, time))}"
                else -> "Finished"
            },
            color = OsColors.VioletSoft, style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onSubmitProof, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Add Proof", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietChip(if (busy == "replan_power_low") "Updating…" else "No Light", onClick = { onReplan("power_low") }, enabled = busy == null)
            QuietChip(if (busy == "replan_uni_free_gap") "Updating…" else "Free Hour", onClick = { onReplan("uni_free_gap") }, enabled = busy == null)
        }
    }
}

@Composable
private fun GoalCard(
    label: String,
    quota: QuotaDto,
    modifier: Modifier = Modifier,
    chip: String? = null,
    chipEnabled: Boolean = true,
    onChip: () -> Unit = {},
) {
    val done = quota.target > 0 && quota.done >= quota.target
    OsCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 34.dp)) {
            Text(label, color = OsColors.TextDim, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (chip != null) QuietChip(chip, onClick = onChip, enabled = chipEnabled)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "${quota.done}/${quota.target}",
            style = MaterialTheme.typography.headlineSmall,
            color = if (done) OsColors.Good else OsColors.Text,
        )
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { if (quota.target > 0) (quota.done.toFloat() / quota.target).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = if (done) OsColors.Good else OsColors.Violet,
            trackColor = OsColors.Outline,
        )
    }
}

@Composable
private fun ScheduleSection(blocks: List<BlockDto>, activeId: String?, now: LocalDateTime, notesUrl: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    OsCard {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Today's Schedule", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (open) "Hide schedule" else "Show schedule",
                tint = OsColors.TextDim,
            )
        }
        AnimatedVisibility(visible = open) {
            Column {
                Spacer(Modifier.height(12.dp))
                if (blocks.isEmpty()) Text("No schedule for today yet.", color = OsColors.TextDim)
                blocks.forEach { block ->
                    val past = block.window()?.end?.let { !it.isAfter(now.toLocalTime()) } == true
                    val active = block.id == activeId
                    Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Pkt.format12(block.startPkt),
                            modifier = Modifier.width(84.dp),
                            color = if (active) OsColors.VioletSoft else OsColors.TextDim,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            block.title,
                            modifier = Modifier.weight(1f),
                            color = if (past && !active) OsColors.TextDim else OsColors.Text,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (notesUrl.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { context.openUrl(notesUrl) }, contentPadding = PaddingValues(0.dp)) { Text("Open Full Notes") }
                }
            }
        }
    }
}
