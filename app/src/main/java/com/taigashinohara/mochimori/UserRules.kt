package com.taigashinohara.mochimori

import android.content.Context
import android.content.SharedPreferences

/** Transferable choices. The legacy store stays device-local for alert and profile state. */
internal object UserRules {
    private const val MIGRATED = "migrated_from_rules"
    private val booleanKeys = listOf(
        "onboarding_done", "note_interval_shown", "auto_saving", "notify_80", "notify_heat",
        "haptics", "limit_mode",
    )

    @Synchronized
    fun read(context: Context): SharedPreferences {
        val rules = context.getSharedPreferences("user_rules", Context.MODE_PRIVATE)
        if (!rules.getBoolean(MIGRATED, false)) {
            val legacy = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
            val edit = rules.edit().putBoolean(MIGRATED, true)
            for (key in booleanKeys) {
                if (legacy.contains(key) && !rules.contains(key)) {
                    edit.putBoolean(key, legacy.getBoolean(key, false))
                }
            }
            val thresholds = BatteryCheckReceiver.PREF_LEVEL_ALERT_VALUES
            if (!rules.contains(thresholds)) {
                legacy.getStringSet(thresholds, null)?.let { edit.putStringSet(thresholds, it) }
            }
            edit.apply()
        }
        return rules
    }
}
