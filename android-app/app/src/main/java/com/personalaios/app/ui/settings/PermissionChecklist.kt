package com.personalaios.app.ui.settings

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personalaios.app.enforcer.AppWatcherService
import com.personalaios.app.enforcer.Permissions
import com.personalaios.app.ui.theme.OsColors

private data class PermissionState(
    val usage: Boolean, val overlay: Boolean, val admin: Boolean, val battery: Boolean, val notifications: Boolean,
) {
    val granted: Int get() = listOf(usage, overlay, admin, battery, notifications).count { it }
}

private fun read(context: Context) = PermissionState(
    usage = Permissions.hasUsageAccess(context),
    overlay = Permissions.hasOverlay(context),
    admin = Permissions.isDeviceAdmin(context),
    battery = Permissions.ignoresBatteryOptimizations(context),
    notifications = Permissions.notificationsEnabled(context),
)

private fun Context.launch(intent: Intent, fallback: Intent? = null) {
    val ok = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (!ok && fallback != null) runCatching { startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun Context.appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

/** Android Permission Health Checklist: live status + one tap to the right system screen. */
@Composable
fun PermissionChecklist(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(read(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state = read(context)
                AppWatcherService.start(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        state = read(context)
    }
    val pkgUri = Uri.parse("package:${context.packageName}")

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("${state.granted} of 5 granted", color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
        PermissionRow("Usage access", "Sees which app is in front and how long. Needed for blocking and telemetry.", state.usage) {
            context.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        PermissionRow("Display over other apps", "Draws the Hard Lock and the 5-Question Gate over blocked apps.", state.overlay) {
            context.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
        PermissionRow("Device admin", "Stops impulsive uninstalls. You can turn it off outside a Hard Lock block.", state.admin) {
            context.launch(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, Permissions.adminComponent(context))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Prevents uninstalling Focus OS during focus blocks."),
            )
        }
        PermissionRow("Ignore battery optimizations", "Keeps the watcher and the 15:45 charge alert alive.", state.battery) {
            context.launch(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
        }
        PermissionRow("Notifications", "Power alerts and drift nudges.", state.notifications) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                context.launch(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
        if (!state.usage || !state.overlay) {
            Text(
                "If a switch is greyed out with \"Restricted setting\": open App info, tap the ⋮ menu, choose \"Allow restricted settings\", then come back.",
                color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { context.launch(context.appDetails()) }) { Text("Open App info") }
        }
    }
}

@Composable
private fun PermissionRow(title: String, why: String, granted: Boolean, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = if (granted) "Granted" else "Missing",
            tint = if (granted) OsColors.Good else OsColors.Warn,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(why, color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
        }
        if (!granted) {
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onFix, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Grant") }
        }
    }
}
