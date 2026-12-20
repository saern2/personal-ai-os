package com.personalaios.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.theme.OsColors

/** The Settings tab: three plain sections. Everything technical lives on the sub-screen. */
@Composable
fun SettingsScreen(vm: OsViewModel) {
    var showServer by rememberSaveable { mutableStateOf(false) }
    if (showServer) {
        BackHandler { showServer = false }
        ServerSetupScreen(vm, onBack = { showServer = false })
        return
    }

    val demo by vm.demo.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Setup Permissions")
            OsCard { PermissionChecklist() }
        }

        OsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Practice Mode", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (demo) "On. Everything runs on this phone with sample data." else "Off. Your day comes from your server.",
                        color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = demo, onCheckedChange = vm::setDemo)
            }
        }

        OsCard(Modifier.clickable { showServer = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI & Server Setup", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("›", color = OsColors.TextDim, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}
