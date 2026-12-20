package com.personalaios.app.data.prefs

import com.personalaios.app.data.remote.AiKey
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Non-secret preferences. Model IDs are user-editable so they are never hardcoded in logic. */
class AppPrefs(context: Context) {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("os_prefs", Context.MODE_PRIVATE)

    private val _demoMode = MutableStateFlow(sp.getBoolean(DEMO, true))
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()

    private val _onboardingDone = MutableStateFlow(sp.getBoolean(ONBOARDED, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _maskedKey = MutableStateFlow(sp.getString(MASKED_KEY, "") ?: "")
    val maskedKey: StateFlow<String> = _maskedKey.asStateFlow()

    /** Master switch for blocking (the Focus Shield toggle). */
    private val _shieldEnabled = MutableStateFlow(sp.getBoolean(SHIELD, true))
    val shieldEnabled: StateFlow<Boolean> = _shieldEnabled.asStateFlow()

    fun setShieldEnabled(on: Boolean) {
        sp.edit().putBoolean(SHIELD, on).apply()
        _shieldEnabled.value = on
    }

    fun setDemoMode(on: Boolean) {
        sp.edit().putBoolean(DEMO, on).apply()
        _demoMode.value = on
    }

    fun setOnboardingDone() {
        sp.edit().putBoolean(ONBOARDED, true).apply()
        _onboardingDone.value = true
    }

    fun setMaskedKey(value: String) {
        sp.edit().putString(MASKED_KEY, value).apply()
        _maskedKey.value = value
    }

    var fastModelId: String
        get() = sp.getString(FAST, DEFAULT_FAST) ?: DEFAULT_FAST
        set(v) = sp.edit().putString(FAST, v.trim()).apply()

    var strategicModelId: String
        get() = sp.getString(STRATEGIC, DEFAULT_STRATEGIC) ?: DEFAULT_STRATEGIC
        set(v) = sp.edit().putString(STRATEGIC, v.trim()).apply()

    var lastTelemetryMillis: Long
        get() = sp.getLong(LAST_TELEMETRY, 0L)
        set(v) = sp.edit().putLong(LAST_TELEMETRY, v).apply()

    // Demo-mode quota counters, keyed by date so they reset daily.
    fun demoCount(date: String, key: String): Int = sp.getInt("demo_${date}_$key", 0)
    fun setDemoCount(date: String, key: String, value: Int) = sp.edit().putInt("demo_${date}_$key", value).apply()

    private companion object {
        const val DEMO = "demo_mode"
        const val SHIELD = "shield_enabled"
        const val ONBOARDED = "onboarding_done"
        const val MASKED_KEY = "masked_key"
        const val FAST = "fast_model_id"
        const val STRATEGIC = "strategic_model_id"
        const val LAST_TELEMETRY = "last_telemetry"
        // Editable defaults only; the values in use live in n8n config.
        const val DEFAULT_FAST = AiKey.ANTHROPIC_FAST
        const val DEFAULT_STRATEGIC = AiKey.ANTHROPIC_STRATEGIC
    }
}
