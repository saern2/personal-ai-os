package com.personalaios.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.personalaios.app.data.remote.AiKey
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.theme.OsColors

/** All technical settings: the n8n server connection, the AI key (OpenRouter or Claude) and the two model names. */
@Composable
fun ServerSetupScreen(vm: OsViewModel, onBack: () -> Unit) {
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("AI & Server Setup", style = MaterialTheme.typography.titleLarge)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Your server")
            OsCard {
                OutlinedTextField(
                    value = url, onValueChange = { url = it.trim() }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Server address") }, placeholder = { Text("https://n8n.example.com") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = token, onValueChange = { token = it.trim() }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Access key") },
                    placeholder = { Text(if (vm.hasToken) "Saved · leave empty to keep" else "Paste your access key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Spacer(Modifier.height(14.dp))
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
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("AI")
            OsCard {
                Text(
                    "Your key is sent securely to your server and kept there. It is never stored on this phone.",
                    color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it.trim()
                        // An OpenRouter key needs OpenRouter-style model names; only untouched defaults are swapped.
                        fastModel = AiKey.suggestModel(apiKey, fastModel, fast = true)
                        strategicModel = AiKey.suggestModel(apiKey, strategicModel, fast = false)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("AI API Key (OpenRouter or Claude)") },
                    placeholder = { Text(maskedKey.ifBlank { "sk-or-v1-... or sk-ant-..." }) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                if (maskedKey.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Saved: $maskedKey", color = OsColors.Good, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = fastModel, onValueChange = { fastModel = it.trim() }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Fast model") }, supportingText = { Text("Quick checks and nudges") }, singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = strategicModel, onValueChange = { strategicModel = it.trim() }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Strategic model") }, supportingText = { Text("Plans and reviews") }, singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { vm.saveApiKey(apiKey, fastModel, strategicModel) { apiKey = "" } },
                    enabled = busy == null && apiKey.isNotBlank(), modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy == "save_key") "Checking…" else "Check & Save") }
            }
        }

        Text("Focus OS ${BuildConfig.VERSION_NAME}", color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
    }
}
