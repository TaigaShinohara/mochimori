package com.taigashinohara.mochimori

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

object ProfileManager {
    const val SAVER_BRIGHTNESS = 77
    const val SAVER_TIMEOUT_MS = 15_000
    const val THRESHOLD_PERCENT = 30

    enum class Status { INACTIVE, ACTIVE, USER_CHANGED, RESTORE_PENDING }

    @Synchronized
    fun status(context: Context): Status = session(context).status()

    @Synchronized
    fun apply(context: Context): Boolean = session(context).apply()

    @Synchronized
    fun restore(context: Context): Boolean = session(context).restore()

    fun reconcile(context: Context, snap: BatterySnapshot) {
        val enabled = UserRules.read(context).getBoolean("auto_saving", true)
        when {
            !enabled || snap.charging || (snap.levelKnown && snap.levelPercent > THRESHOLD_PERCENT) ->
                restore(context)
            snap.levelKnown -> apply(context)
            status(context) == Status.RESTORE_PENDING -> restore(context)
        }
    }

    private fun session(context: Context): Session {
        val settings = SystemSettings(context)
        val journal = context.getSharedPreferences("profile_state", Context.MODE_PRIVATE)
        val legacy = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
        return Session(journal, settings).also { it.migrate(legacy) }
    }

    internal interface SettingsAccess {
        fun canWrite(): Boolean
        fun read(key: String): Int?
        fun write(key: String, value: Int): Boolean
    }

    internal class SystemSettings(private val context: Context) : SettingsAccess {
        override fun canWrite(): Boolean = Settings.System.canWrite(context)

        override fun read(key: String): Int? = try {
            Settings.System.getInt(context.contentResolver, key)
        } catch (_: Settings.SettingNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        }

        override fun write(key: String, value: Int): Boolean = try {
            Settings.System.putInt(context.contentResolver, key, value) && read(key) == value
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    internal class Session(
        private val journal: SharedPreferences,
        private val settings: SettingsAccess,
    ) {
        private enum class Phase { APPLYING, ACTIVE, RESTORING }

        private enum class Setting(val key: String, val target: Int, val legacyKey: String) {
            MODE(
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                "orig_brightness_mode",
            ),
            BRIGHTNESS(Settings.System.SCREEN_BRIGHTNESS, SAVER_BRIGHTNESS, "orig_brightness"),
            TIMEOUT(Settings.System.SCREEN_OFF_TIMEOUT, SAVER_TIMEOUT_MS, "orig_timeout"),
        }

        private fun phase() = journal.getString("phase", null)?.let(Phase::valueOf)

        private fun originals() = Setting.entries.mapNotNull { setting ->
            if (journal.contains(setting.key)) setting to journal.getInt(setting.key, 0) else null
        }

        private fun record(phase: Phase, originals: List<Pair<Setting, Int>>): Boolean {
            val edit = journal.edit().clear().putString("phase", phase.name)
            originals.forEach { (setting, value) -> edit.putInt(setting.key, value) }
            return edit.commit()
        }

        fun migrate(legacy: SharedPreferences) {
            val applied = legacy.getBoolean("profile_applied", false)
            if (!legacy.contains("profile_applied") && Setting.entries.none { legacy.contains(it.legacyKey) }) return
            if (applied && phase() == null) {
                val prior = Setting.entries.mapNotNull { setting ->
                    val original = legacy.getInt(setting.legacyKey, -1)
                    val valid = when (setting) {
                        Setting.MODE -> original in 0..1
                        Setting.BRIGHTNESS -> original in 1..255
                        Setting.TIMEOUT -> original > 0
                    }
                    if (valid && original != setting.target) setting to original else null
                }
                if (!record(Phase.ACTIVE, prior)) return
            }
            // The old app could leave originals behind even after normal restoration.
            // Only an active legacy record proves this app still owns those values.
            val edit = legacy.edit().remove("profile_applied")
            Setting.entries.forEach { edit.remove(it.legacyKey) }
            edit.apply()
        }

        fun status(): Status = when (phase()) {
            null -> Status.INACTIVE
            Phase.APPLYING, Phase.RESTORING -> Status.RESTORE_PENDING
            Phase.ACTIVE -> if (originals().any { (setting, _) -> settings.read(setting.key) != setting.target }) {
                Status.USER_CHANGED
            } else {
                Status.ACTIVE
            }
        }

        fun apply(): Boolean {
            when (phase()) {
                Phase.ACTIVE -> return status() == Status.ACTIVE
                Phase.APPLYING, Phase.RESTORING -> if (!restore()) return false
                null -> Unit
            }
            if (!settings.canWrite()) return false
            val changes = buildList {
                val mode = settings.read(Setting.MODE.key)
                val brightness = settings.read(Setting.BRIGHTNESS.key)
                if (brightness != null && brightness > SAVER_BRIGHTNESS && mode != null && mode in 0..1) {
                    if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) add(Setting.MODE to mode)
                    add(Setting.BRIGHTNESS to brightness)
                }
                val timeout = settings.read(Setting.TIMEOUT.key)
                if (timeout != null && timeout > SAVER_TIMEOUT_MS) add(Setting.TIMEOUT to timeout)
            }

            // Persist the original values before any system write so an interrupted
            // apply can be restored at the next launch, alarm, or boot.
            if (!record(Phase.APPLYING, changes)) return false
            if (changes.all { (setting, _) -> settings.write(setting.key, setting.target) } &&
                journal.edit().putString("phase", Phase.ACTIVE.name).commit()
            ) return true
            restore()
            return false
        }

        fun restore(): Boolean {
            val phase = phase() ?: return true
            val originals = originals().toMap()
            if (phase != Phase.RESTORING) {
                val brightness = settings.read(Setting.BRIGHTNESS.key)
                val mode = settings.read(Setting.MODE.key)
                val userAdjustedBrightness = phase == Phase.ACTIVE && listOf(
                    Setting.BRIGHTNESS to brightness, Setting.MODE to mode,
                ).any { (setting, value) ->
                    setting in originals && value != null && value != setting.target
                }
                val owned = originals.filterKeys { setting ->
                    !userAdjustedBrightness || setting == Setting.TIMEOUT
                }
                if (!record(Phase.RESTORING, owned.toList())) return false
            }

            // Restore brightness before re-enabling adaptive brightness. Retain
            // entries that cannot be verified and retry when the permission returns.
            val outstanding = originals().sortedBy { (setting, _) -> setting == Setting.MODE }
                .filter { (setting, original) ->
                    val current = settings.read(setting.key)
                    current == null || (current == setting.target &&
                        (!settings.canWrite() || !settings.write(setting.key, original)))
                }
            return if (outstanding.isEmpty()) journal.edit().clear().commit()
            else {
                record(Phase.RESTORING, outstanding)
                false
            }
        }
    }
}
