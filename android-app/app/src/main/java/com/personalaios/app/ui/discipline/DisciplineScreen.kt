package com.personalaios.app.ui.discipline

import androidx.compose.foundation.clickable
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
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.components.rememberPktNow
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.Pkt

/** The Block tab: the Focus Shield switch, the blocked apps, and when blocking is strict. */
@Composable
fun DisciplineScreen(vm: OsViewModel, onOpenSettings: () -> Unit) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val blockedApps by vm.blockedApps.collectAsStateWithLifecycle()
    val shieldPref by vm.shieldEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberPktNow()
    var showPicker by rememberSaveable { mutableStateOf(false) }

    // `now` ticks every 10 s, which also re-reads the permission state.
    val ready = remember(now) { Permissions.canEnforce(context) }
    val roadmap = dashboard?.roadmap?.takeIf { it.isNotEmpty() } ?: remember(now.toLocalDate()) { vm.engine.blocks(now.toLocalDate()) }
    val focusHours = roadmap.filter { it.isHard }
    val active = ScheduleEngine.activeAt(roadmap, now.toLocalTime())
    val focusNow = active?.isHard == true && vm.engine.masjidWindow(now) == null
    val shieldOn = shieldPref && ready

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        OsCard(accent = shieldOn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Focus Shield", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            !ready -> "Finish Setup Permissions to turn this on."
                            !shieldPref -> "Off. Blocked apps open normally."
                            blockedApps.isEmpty() -> "On. Choose the apps to block."
                            focusNow -> "Focus hours now: ${active?.title.orEmpty()}"
                            else -> "On. Blocked apps pause before they open."
                        },
                        color = OsColors.TextDim, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = shieldOn,
                    onCheckedChange = { on ->
                        if (on && !ready) onOpenSettings()
                        vm.setShield(on, focusNow = focusNow, ready = ready)
                    },
                )
            }
        }

        OsCard(Modifier.clickable { showPicker = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Blocked Apps (${blockedApps.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("›", color = OsColors.TextDim, style = MaterialTheme.typography.headlineSmall)
            }
            if (blockedApps.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    blockedApps.take(4).joinToString(", ") { it.label } + if (blockedApps.size > 4) " and ${blockedApps.size - 4} more" else "",
                    color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Focus Hours")
            OsCard {
                if (focusHours.isEmpty()) Text("No focus hours today.", color = OsColors.TextDim)
                focusHours.forEachIndexed { i, block ->
                    if (i > 0) Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${Pkt.format12(block.startPkt)} – ${Pkt.format12(block.endPkt)}",
                            modifier = Modifier.width(150.dp),
                            color = if (block.id == active?.id) OsColors.VioletSoft else OsColors.TextDim,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(block.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(
                "During focus hours blocked apps stay closed. Prayer times are always left open.",
                color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
            )
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(
                onClick = {
                    if (!AppWatcherService.start(context, AppWatcherService.ACTION_TEST_GATE)) {
                        vm.notify("Finish Setup Permissions in Settings first.")
                    }
                },
            ) { Text("Test Block Screen", color = OsColors.TextDim) }
        }
    }

    if (showPicker) {
        AppPickerDialog(
            blocked = blockedApps.map { it.packageName }.toSet(),
            onToggle = { app, on -> vm.setBlocked(app.packageName, app.label, on) },
            onDismiss = { showPicker = false },
        )
    }
}
