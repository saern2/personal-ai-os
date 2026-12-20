package com.personalaios.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.BuildConfig
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.theme.OsColors

@Composable
fun SettingsScreen(vm: OsViewModel) {
    val demo by vm.demo.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val maskedKey by vm.maskedKey.collectAsStateWithLifecycle()

    var url by rememberSaveable { mutableStateOf(vm.savedBaseUrl) }
    // Secrets are deliberately not saveable: they live only in this composition until saved.
    var token by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var fastModel by rememberSaveable { mutableStateOf(vm.fastModelId) }
    var strategicModel by rememberSaveable { mutableStateOf(vm.strategicModelId) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Brain & Settings", style = MaterialTheme.typography.headlineSmall)

        SectionLabel("Mode")
        OsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Local Demo / Seed Mode", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (demo) "On: everything runs on the phone from operating_profile.json." else "Off: the dashboard, gate grading and proof go to n8n.",
                        color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = demo, onCheckedChange = vm::setDemo)
            }
        }

        SectionLabel("n8n connection")
        OsCard {
            OutlinedTextField(
                value = url, onValueChange = { url = it.trim() }, modifier = Modifier.fillMaxWidth(),
                label = { Text("n8n base webhook URL") }, placeholder = { Text("https://n8n.example.com") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token, onValueChange = { token = it.trim() }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Bearer token") },
                placeholder = { Text(if (vm.hasToken) "Saved · leave empty to keep" else "Paste your app token") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        vm.saveConnection(url, token)
                        token = ""
                    },
                    enabled = busy == null, modifier = Modifier.weight(1f),
                ) { Text("Save") }
                OutlinedButton(onClick = vm::testConnection, enabled = busy == null, modifier = Modifier.weight(1f)) {
                    Text(if (busy == "test_connection") "Testing…" else "Test Connection")
                }
            }
        }

        SectionLabel("Claude API key (BYOK)")
        OsCard {
            Text(
                "The key is sent over HTTPS to your n8n and stored there. It is never kept on this phone and the app never calls Anthropic directly.",
                color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = apiKey, onValueChange = { apiKey = it.trim() }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Claude API key") },
                placeholder = { Text(maskedKey.ifBlank { "sk-ant-..." }) },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            if (maskedKey.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("On n8n now: $maskedKey", color = OsColors.Good, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = fastModel, onValueChange = { fastModel = it.trim() }, modifier = Modifier.fillMaxWidth(),
                label = { Text("fast_model_id") }, supportingText = { Text("Unlock grading, proof checks, nudges") }, singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = strategicModel, onValueChange = { strategicModel = it.trim() }, modifier = Modifier.fillMaxWidth(),
                label = { Text("strategic_model_id") }, supportingText = { Text("Morning roadmap, replanning, audits") }, singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { vm.saveApiKey(apiKey, fastModel, strategicModel) { apiKey = "" } },
                enabled = busy == null && apiKey.isNotBlank(), modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy == "save_key") "Validating…" else "Validate & save on n8n") }
        }

        SectionLabel("Android permission health")
        OsCard { PermissionChecklist() }

        Text(
            "Focus OS ${BuildConfig.VERSION_NAME} · ${vm.profile.userProfile.location}",
            color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
    }
}
