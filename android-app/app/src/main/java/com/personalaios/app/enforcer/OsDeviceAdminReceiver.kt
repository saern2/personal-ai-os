package com.personalaios.app.enforcer

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * While this admin is active Android refuses to uninstall the app. Deactivation is always possible
 * from Settings outside a Hard Lock block; during one, the watcher covers that screen.
 */
class OsDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Turning this off lets Focus OS be uninstalled. If you are inside a focus block, this is the impulse talking."
}
