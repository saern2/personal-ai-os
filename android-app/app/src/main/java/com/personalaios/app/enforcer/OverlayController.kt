package com.personalaios.app.enforcer

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.personalaios.app.MainActivity
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.di.AppContainer
import com.personalaios.app.enforcer.overlay.OverlayRoot
import com.personalaios.app.ui.theme.OsTheme
import kotlinx.coroutines.CoroutineScope

sealed interface OverlayMode {
    val pkg: String
    val label: String

    data class Soft(override val pkg: String, override val label: String, val block: BlockDto?) : OverlayMode
    data class Hard(override val pkg: String, override val label: String, val block: BlockDto?, val isTest: Boolean = false) : OverlayMode
    data class Gate(override val pkg: String, override val label: String, val controller: GateController) : OverlayMode
}

/** Owns the full-screen SYSTEM_ALERT_WINDOW overlay. All calls must be on the main thread. */
class OverlayController(
    private val context: Context,
    private val c: AppContainer,
    private val scope: CoroutineScope,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: ComposeView? = null
    private var owner: OverlayLifecycleOwner? = null
    private var params: WindowManager.LayoutParams? = null

    var mode by mutableStateOf<OverlayMode?>(null)
        private set

    /** True while the practice block screen (from the Block tab) is showing. */
    val isTest: Boolean
        get() = when (val m = mode) {
            is OverlayMode.Hard -> m.isTest
            is OverlayMode.Gate -> m.controller.isTest
            else -> false
        }

    fun showSoft(pkg: String, label: String, block: BlockDto?) {
        val m = mode
        if (m is OverlayMode.Soft && m.pkg == pkg) return
        switchTo(OverlayMode.Soft(pkg, label, block))
    }

    fun showHard(pkg: String, label: String, block: BlockDto?) {
        val m = mode
        // Keep an open gate or lock for the same app; do not reset the user's typing.
        if (m != null && m.pkg == pkg && (m is OverlayMode.Hard || m is OverlayMode.Gate)) return
        switchTo(OverlayMode.Hard(pkg, label, block))
    }

    fun openGate() {
        val m = mode as? OverlayMode.Hard ?: return
        switchTo(OverlayMode.Gate(m.pkg, m.label, newGate(m.pkg, m.label, m.block, isTest = m.isTest)))
    }

    /** Dry run from the Block tab: the real screens, but no pass is granted and nothing is logged. */
    fun showTest() {
        switchTo(OverlayMode.Hard(context.packageName, "A blocked app", c.store.activeBlockNow(), isTest = true))
    }

    private fun newGate(pkg: String, label: String, block: BlockDto?, isTest: Boolean) = GateController(
        c = c, parent = scope, appPackage = pkg, appName = label, block = block, isTest = isTest,
        onGrantPass = { minutes ->
            if (!isTest) c.passes.grantHard(pkg, minutes)
            hide()
        },
        onStayLocked = {
            if (isTest) hide() else goHome()
        },
    )

    fun grantSoftPass() {
        val m = mode as? OverlayMode.Soft ?: return
        c.passes.grantSoft(m.pkg, SOFT_PASS_MINUTES)
        hide()
    }

    fun goHome() {
        val test = isTest
        hide()
        if (test) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openProof() {
        val test = isTest
        hide()
        if (test) return
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_OPEN_PROOF, true),
            )
        }
    }

    fun hide() {
        (mode as? OverlayMode.Gate)?.controller?.close()
        mode = null
        detach()
    }

    private fun switchTo(newMode: OverlayMode) {
        val old = mode
        if (old is OverlayMode.Gate && old.controller !== (newMode as? OverlayMode.Gate)?.controller) old.controller.close()
        mode = newMode
        attach()
        setFocusable(newMode is OverlayMode.Gate)
    }

    private fun attach() {
        if (view != null || !Settings.canDrawOverlays(context)) return
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        val o = OverlayLifecycleOwner()
        val v = ComposeView(context)
        o.attachTo(v)
        v.setContent { OsTheme { OverlayRoot(this) } }
        try {
            wm.addView(v, lp)
            view = v
            owner = o
            params = lp
        } catch (_: Exception) {
            o.destroy()
        }
    }

    /** The gate needs the keyboard, so FLAG_NOT_FOCUSABLE is removed only while it is open. */
    private fun setFocusable(focusable: Boolean) {
        val v = view ?: return
        val lp = params ?: return
        val flags = if (focusable) BASE_FLAGS else BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (lp.flags == flags) return
        lp.flags = flags
        runCatching { wm.updateViewLayout(v, lp) }
    }

    private fun detach() {
        val v = view ?: return
        runCatching { wm.removeViewImmediate(v) }
        owner?.destroy()
        view = null
        owner = null
        params = null
    }

    companion object {
        const val SOFT_PASS_MINUTES = 10
        private const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    }
}
