package com.taigashinohara.mochimori

/** User-facing battery state, shared by the home screen and widget. */
object BatteryJudge {
    const val HOT_TEMP_C = 40.0f
    const val BRIGHTNESS_NEAR_MAX = 230
    const val EMERGENCY_PERCENT = 15
    const val CHARGE_GOOD_PERCENT = 80

    enum class State { SAVING, NOT_SAVING, EMERGENCY, CHARGING, UNKNOWN }
    enum class FixKind { NONE, BRIGHTNESS, HEAT, AUTO_OFF, APPLY_NOW, NEED_PERMISSION, RESTORE, EMERGENCY_SAVER, CHARGING_FULL }

    data class Input(
        val levelPercent: Int,
        val tempC: Float,
        val brightness: Int, // 0..255, -1 when unknown
        val autoSavingEnabled: Boolean,
        val saverThresholdPercent: Int = 30,
        val charging: Boolean = false,
        /** True when WRITE_SETTINGS has been granted. */
        val canWriteSettings: Boolean = true,
        /** False when the battery level could not be read. */
        val levelKnown: Boolean = true,
        val profileStatus: ProfileManager.Status = ProfileManager.Status.INACTIVE,
        /** True in automatic brightness mode. The stored manual value
         *  means nothing while the system adjusts brightness itself,
         *  so the near-max verdict must not fire — the checklist's
         *  brightness row has always judged automatic mode as OK
         *  (「できてる（自動）」), and DESIGN §12 requires the face
         *  and the list to share criteria (audit M-1). */
        val brightnessAuto: Boolean = false,
    )

    data class Result(
        val state: State,
        val reason: String,
        val fixKind: FixKind,
        val profileActive: Boolean = false,
    ) {
        val saving: Boolean get() = state == State.SAVING || state == State.CHARGING
        val title: String get() = when (state) {
            State.SAVING -> if (profileActive) "自動節電中" else "見守り中"
            State.CHARGING -> "充電中"
            State.EMERGENCY -> "残量わずか"
            State.UNKNOWN -> "確認中"
            State.NOT_SAVING -> when (fixKind) {
                FixKind.RESTORE -> "復元待ち"
                FixKind.HEAT -> "発熱"
                else -> "見直し"
            }
        }
    }

    fun judge(input: Input): Result {
        return when {
            !input.levelKnown -> Result(
                State.UNKNOWN,
                "電池の状態を確認中です",
                FixKind.NONE,
            )
            input.charging -> if (input.levelPercent >= CHARGE_GOOD_PERCENT) {
                Result(
                    State.CHARGING,
                    // v0.3.24 (noise audit): the level is not repeated
                    // here — the home standing line already shows it.
                    "ここで抜くと電池の劣化を抑えられます",
                    FixKind.CHARGING_FULL,
                )
            } else {
                Result(
                    State.CHARGING,
                    // v0.3.24: same de-duplication; the difference this
                    // line adds is the 80% guidance instead.
                    "80%を充電の目安にできます",
                    FixKind.NONE,
                )
            }
            input.levelPercent <= EMERGENCY_PERCENT -> Result(
                State.EMERGENCY,
                "",
                FixKind.EMERGENCY_SAVER,
            )
            input.profileStatus == ProfileManager.Status.RESTORE_PENDING -> Result(
                State.NOT_SAVING,
                "元の画面設定への復元が必要です",
                FixKind.RESTORE,
            )
            input.tempC >= HOT_TEMP_C -> Result(
                State.NOT_SAVING,
                "電池が熱い（${formatTemp(input.tempC)}℃）",
                FixKind.HEAT,
            )
            // Automatic brightness is judged like the checklist does:
            // the mode itself is the saving behaviour, whatever value
            // happens to be stored for manual mode (audit M-1). The
            // fix offered for this verdict also switches the mode to
            // manual, so firing it in auto mode would "fix" a state
            // the checklist calls done.
            input.brightness >= BRIGHTNESS_NEAR_MAX && !input.brightnessAuto -> Result(
                State.NOT_SAVING,
                "明るさが最大付近のまま",
                FixKind.BRIGHTNESS,
            )
            input.levelPercent <= input.saverThresholdPercent && !input.autoSavingEnabled ->
                Result(
                    State.NOT_SAVING,
                    "残量が少ないのに自動節電がOFF",
                    FixKind.AUTO_OFF,
                )
            input.levelPercent <= input.saverThresholdPercent && input.autoSavingEnabled ->
                when {
                    input.profileStatus == ProfileManager.Status.ACTIVE -> Result(
                        State.SAVING, "自動節電の設定を適用済み", FixKind.NONE, profileActive = true,
                    )
                    input.profileStatus == ProfileManager.Status.ALREADY_SET -> Result(
                        // The profile changed nothing — the values were
                        // already at saver levels (audit M-3). Say
                        // exactly that instead of claiming an
                        // application that never happened.
                        State.SAVING, "画面設定はすでに節電の値です", FixKind.NONE,
                    )
                    input.profileStatus == ProfileManager.Status.USER_CHANGED -> Result(
                        State.SAVING, "手動で変更した画面設定を使用中", FixKind.NONE,
                    )
                    !input.canWriteSettings -> Result(
                        State.NOT_SAVING,
                        "節電の出番です（許可が必要です）",
                        FixKind.NEED_PERMISSION,
                    )
                    else -> Result(
                        State.NOT_SAVING,
                        "節電の出番です（まだ適用されていません）",
                        FixKind.APPLY_NOW,
                    )
                }
            else -> Result(State.SAVING, "", FixKind.NONE)
        }
    }

    private fun formatTemp(t: Float): String =
        if (t % 1f == 0f) t.toInt().toString() else String.format("%.1f", t)
}
