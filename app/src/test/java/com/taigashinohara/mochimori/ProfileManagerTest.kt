package com.taigashinohara.mochimori

import android.content.Context
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProfileManagerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val journal = context.getSharedPreferences("profile-test", Context.MODE_PRIVATE)
    private val rules = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
    private val mode = Settings.System.SCREEN_BRIGHTNESS_MODE
    private val brightness = Settings.System.SCREEN_BRIGHTNESS
    private val timeout = Settings.System.SCREEN_OFF_TIMEOUT

    private val settings = FakeSettings(
        mutableMapOf(mode to 0, brightness to 180, timeout to 120_000),
    )

    private fun session() = ProfileManager.Session(journal, settings)

    @Test fun revokedPermissionKeepsOriginalsUntilRestored() {
        assertTrue(session().apply())
        settings.allowed = false
        assertFalse(session().restore())
        assertEquals(ProfileManager.Status.RESTORE_PENDING, session().status())
        assertEquals(15_000, settings.values[timeout])
        assertEquals(120_000, journal.getInt(timeout, -1))
        settings.allowed = true
        assertTrue(session().restore())
        assertEquals(180, settings.values[brightness])
        assertEquals(120_000, settings.values[timeout])
        assertEquals(ProfileManager.Status.INACTIVE, session().status())
    }

    @Test fun existingDimBrightnessAndShortTimeoutAreKept() {
        settings.values[brightness] = 20
        settings.values[mode] = 1
        settings.values[timeout] = 10_000
        assertTrue(session().apply())
        assertTrue(settings.writes.isEmpty())
        // Audit M-3: nothing was changed, so the session must not
        // report ACTIVE (which the face renders as 「適用済み」).
        assertEquals(ProfileManager.Status.ALREADY_SET, session().status())
        assertTrue(session().restore())
        assertEquals(ProfileManager.Status.INACTIVE, session().status())
        assertEquals(mapOf(mode to 1, brightness to 20, timeout to 10_000), settings.values)
    }

    @Test fun alreadySetSessionStartsRealSessionWhenUserRaisesValue() {
        settings.values[brightness] = 20
        settings.values[mode] = 0
        settings.values[timeout] = 10_000
        assertTrue(session().apply())
        assertEquals(ProfileManager.Status.ALREADY_SET, session().status())
        // The user raises the brightness afterwards: the next apply
        // must notice and start a real session (audit M-3).
        settings.values[brightness] = 200
        assertTrue(session().apply())
        assertEquals(ProfileManager.Status.ACTIVE, session().status())
        assertEquals(77, settings.values[brightness])
        assertEquals(200, journal.getInt(brightness, -1))
    }

    @Test fun restoreWritesBackKeyThatBecameUnreadable() {
        assertTrue(session().apply())
        // The brightness key stops being readable, but writes still
        // verify: restore writes the original back (audit M-4).
        settings.values.remove(brightness)
        assertTrue(session().restore())
        assertEquals(180, settings.values[brightness])
        assertEquals(ProfileManager.Status.INACTIVE, session().status())
    }

    @Test fun restoreGivesUpOnKeyThatStaysUnreadable() {
        assertTrue(session().apply())
        // Brightness can neither be read nor written any more; the
        // restore must eventually give up on that key instead of
        // wedging in RESTORE_PENDING forever (audit M-4).
        settings.values.remove(brightness)
        settings.fail = { key, _ -> key == brightness }
        repeat(4) { assertFalse(session().restore()) }
        assertEquals(ProfileManager.Status.RESTORE_PENDING, session().status())
        assertTrue(session().restore())
        assertEquals(ProfileManager.Status.INACTIVE, session().status())
        // The timeout was restored normally on the first pass.
        assertEquals(120_000, settings.values[timeout])
    }

    @Test fun manualChangesDuringSavingAreKept() {
        settings.values[mode] = 1
        assertTrue(session().apply())
        settings.values[brightness] = 155
        settings.values[timeout] = 30_000
        val writesAfterApply = settings.writes.toList()
        assertFalse(session().apply())
        assertEquals(writesAfterApply, settings.writes)
        assertEquals(ProfileManager.Status.USER_CHANGED, session().status())
        assertTrue(session().restore())
        assertEquals(mapOf(mode to 0, brightness to 155, timeout to 30_000), settings.values)
    }

    @Test fun failedApplyRollsBackSuccessfulChanges() {
        settings.values[mode] = 1
        settings.fail = { key, value -> key == timeout && value == 15_000 }
        assertFalse(session().apply())
        assertEquals(mapOf(mode to 1, brightness to 180, timeout to 120_000), settings.values)
        assertEquals(ProfileManager.Status.INACTIVE, session().status())
    }

    @Test fun partialRestoreRetriesOnlyUnresolvedValues() {
        assertTrue(session().apply())
        settings.fail = { key, value -> key == timeout && value == 120_000 }
        assertFalse(session().restore())
        assertEquals(180, settings.values[brightness])
        assertEquals(15_000, settings.values[timeout])
        assertEquals(setOf("phase", timeout), journal.all.keys)
        settings.values[brightness] = 210
        settings.fail = { _, _ -> false }
        assertTrue(session().restore())
        assertEquals(210, settings.values[brightness])
        assertEquals(120_000, settings.values[timeout])
    }

    @Test fun interruptedApplyIsRecoveredUsingItsJournal() {
        journal.edit().putString("phase", "APPLYING")
            .putInt(mode, 1).putInt(brightness, 180).putInt(timeout, 120_000).commit()
        settings.values[brightness] = 77
        assertTrue(session().restore())
        assertEquals(mapOf(mode to 1, brightness to 180, timeout to 120_000), settings.values)
    }

    @Test fun activeLegacyProfileCanBeRestoredAfterUpgrade() {
        rules.edit().putBoolean("profile_applied", true).putInt("orig_brightness", 180)
            .putInt("orig_brightness_mode", 1).putInt("orig_timeout", 120_000).commit()
        settings.values[brightness] = 77
        settings.values[timeout] = 15_000
        session().migrate(rules)
        assertFalse(rules.contains("profile_applied"))
        assertTrue(session().restore())
        assertEquals(mapOf(mode to 1, brightness to 180, timeout to 120_000), settings.values)
    }

    @Test fun inactiveLegacyValuesDoNotOverwriteCurrentSettings() {
        rules.edit().putBoolean("profile_applied", false).putInt("orig_timeout", 120_000).commit()
        settings.values[timeout] = 15_000
        session().migrate(rules)
        assertTrue(session().restore())
        assertEquals(15_000, settings.values[timeout])
        assertTrue(settings.writes.isEmpty())
    }

    @Test fun userRulesMigrationExcludesDeviceState() {
        rules.edit().putBoolean("auto_saving", false).putBoolean("onboarding_done", true)
            .putStringSet(BatteryCheckReceiver.PREF_LEVEL_ALERT_VALUES, setOf("25"))
            .putInt("orig_timeout", 120_000).putLong("last_heat_notify_ms", 1L).commit()
        val migrated = UserRules.read(context)
        assertFalse(migrated.getBoolean("auto_saving", true))
        assertTrue(migrated.getBoolean("onboarding_done", false))
        assertEquals(setOf("25"), migrated.getStringSet(BatteryCheckReceiver.PREF_LEVEL_ALERT_VALUES, emptySet()))
        assertFalse(migrated.contains("orig_timeout"))
        assertFalse(migrated.contains("last_heat_notify_ms"))
        migrated.edit().putBoolean("auto_saving", true).commit()
        assertTrue(UserRules.read(context).getBoolean("auto_saving", false))
    }

    private class FakeSettings(val values: MutableMap<String, Int>) : ProfileManager.SettingsAccess {
        var allowed = true
        var fail: (String, Int) -> Boolean = { _, _ -> false }
        val writes = mutableListOf<Pair<String, Int>>()

        override fun canWrite() = allowed
        override fun read(key: String) = values[key]
        override fun write(key: String, value: Int): Boolean {
            if (!allowed || fail(key, value)) return false
            writes.add(key to value)
            values[key] = value
            return true
        }
    }
}
