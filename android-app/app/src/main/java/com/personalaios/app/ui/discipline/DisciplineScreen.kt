package com.personalaios.app.ui.discipline

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.data.schedule.ScheduleEngine
import com.personalaios.app.enforcer.AppWatcherService
import com.personalaios.app.enforcer.Permissions
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.Pill
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.components.lockColor
import com.personalaios.app.ui.components.rememberPktNow
import com.personalaios.app.ui.theme.OsColors

@Composable
fun DisciplineScreen(vm: OsViewModel, onSubmitProof: () -> Unit) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val blockedApps by vm.blockedApps.collectAsStateWithLifecycle()
    val logs by vm.unlockLogs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberPktNow()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }

    // `now` ticks every 10 s, which also re-reads the permission state.
    val canEnforce = remember(now) { Permissions.canEnforce(context) }
    val roadmap = dashboard?.roadmap?.takeIf { it.isNotEmpty() } ?: remember(now.toLocalDate()) { vm.engine.blocks(now.toLocalDate()) }
    val schedule = roadmap.filter { it.isHard || it.isSoft }
    val active = ScheduleEngine.activeAt(roadmap, now.toLocalTime())

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Discipline & Locks", style = MaterialTheme.typography.headlineSmall)

        OsCard(accent = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (canEnforce) "Enforcer is armed" else "Enforcer is off", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            !canEnforce -> "Grant Usage access and Display over other apps in Settings."
                            blockedApps.isEmpty() -> "Pick the apps to block below."
                            active?.isHard == true -> "Hard Lock now: ${active.title}"
                            else -> "Soft friction on ${blockedApps.size} apps. Hard Lock starts with the next execution block."
                        },
                        color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                    )
                }
                Pill(if (canEnforce) "ON" else "OFF", if (canEnforce) OsColors.Good else OsColors.Bad)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onSubmitProof, modifier = Modifier.weight(1f)) { Text("Submit Proof") }
                OutlinedButton(
                    onClick = {
                        hint = if (AppWatcherService.start(context, AppWatcherService.ACTION_TEST_GATE)) null
                        else "Grant Usage access and Display over other apps first."
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Test the Gate") }
            }
            hint?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = OsColors.Warn, style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionLabel("Blocked apps")
        OsCard {
            if (blockedApps.isEmpty()) {
                Text("No apps blocked yet.", color = OsColors.TextDim)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    blockedApps.forEach { Pill(it.label, OsColors.VioletSoft) }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) { Text("Choose blocked apps") }
        }

        SectionLabel("Today's lock schedule")
        OsCard {
            Text(
                "Soft friction: a 10-second check-in on blocked apps, all day. Hard Lock: blocked apps are covered until the block ends or proof is in.",
                color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
            )
            schedule.forEach { block ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = OsColors.Outline)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${block.startPkt}–${block.endPkt}", modifier = Modifier.width(104.dp), color = OsColors.VioletSoft)
                    Text(block.title, modifier = Modifier.weight(1f))
                    Pill(if (block.isHard) "HARD" else "SOFT", lockColor(block.lockMode))
                }
            }
        }

        SectionLabel("Recent emergency unlocks")
        OsCard {
            if (logs.isEmpty()) Text("None. Keep it that way.", color = OsColors.TextDim)
            logs.forEachIndexed { i, log ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = OsColors.Outline)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(log.appName)
                        Text(
                            log.atPkt + if (log.approvedMinutes > 0) " · ${log.approvedMinutes} min" else "",
                            color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Pill(
                        log.decision.replace('_', ' '),
                        when (log.decision) {
                            "APPROVE" -> OsColors.Good
                            "STAYED_LOCKED" -> OsColors.Good
                            "BREACH" -> OsColors.Bad
                            else -> OsColors.Warn
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showPicker) {
        AppPickerDialog(
            blocked = blockedApps.map { it.packageName }.toSet(),
            onToggle = { app, on -> vm.setBlocked(app.packageName, app.label, on) },
            onDismiss = { showPicker = false },
        )
    }
}
