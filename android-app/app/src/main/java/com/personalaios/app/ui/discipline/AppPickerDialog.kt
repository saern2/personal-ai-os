package com.personalaios.app.ui.discipline

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.personalaios.app.enforcer.Exempt
import com.personalaios.app.ui.theme.OsColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(val packageName: String, val label: String)

private suspend fun loadApps(context: Context): List<InstalledApp> = withContext(Dispatchers.Default) {
    val pm = context.packageManager
    val exempt = Exempt.packages(context)
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(launcher, 0)
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg in exempt) null else InstalledApp(pkg, info.loadLabel(pm).toString())
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

@Composable
private fun rememberIcon(pkg: String): ImageBitmap? {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, pkg) {
        value = withContext(Dispatchers.Default) {
            runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }
    return icon
}

/** Blocked App Picker. Phone, launcher, Settings and this app are never listed. */
@Composable
fun AppPickerDialog(blocked: Set<String>, onToggle: (InstalledApp, Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<InstalledApp>?>(initialValue = null) { value = loadApps(context) }
    var query by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = OsColors.Black) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Blocked apps", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    Button(onClick = onDismiss) { Text("Done") }
                }
                Spacer(Modifier.height(4.dp))
                Text("${blocked.size} selected", color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search apps") }, singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                val list = apps
                if (list == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val shown = remember(list, query) {
                        if (query.isBlank()) list else list.filter { it.label.contains(query.trim(), ignoreCase = true) }
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(shown, key = { it.packageName }) { app ->
                            val checked = app.packageName in blocked
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggle(app, !checked) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val icon = rememberIcon(app.packageName)
                                if (icon != null) {
                                    Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                                } else {
                                    Spacer(Modifier.size(36.dp))
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(app.label, modifier = Modifier.weight(1f), maxLines = 1)
                                Checkbox(checked = checked, onCheckedChange = { onToggle(app, it) })
                            }
                        }
                    }
                }
            }
        }
    }
}
