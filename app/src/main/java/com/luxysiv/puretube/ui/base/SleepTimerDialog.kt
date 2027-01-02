package com.luxysiv.puretube.ui.base

import android.app.Activity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.luxysiv.puretube.R

/** Hộp thoại hẹn giờ dùng chung cho màn hình cài đặt và trình phát. */
internal fun Activity.showSleepTimerDialog(
    currentMinutes: Int,
    onSelect: (Int) -> Unit
) {
    val options = listOf(
        0 to getString(R.string.settings_off),
        15 to getString(R.string.player_minutes, 15),
        30 to getString(R.string.player_minutes, 30),
        45 to getString(R.string.player_minutes, 45),
        60 to getString(R.string.player_minutes, 60)
    )
    val selected = options.indexOfFirst { it.first == currentMinutes }.coerceAtLeast(0)
    MaterialAlertDialogBuilder(this)
        .setTitle(R.string.settings_sleep_title)
        .setSingleChoiceItems(options.map { it.second }.toTypedArray(), selected) { dialog, which ->
            onSelect(options[which].first)
            dialog.dismiss()
        }
        .setNegativeButton(R.string.settings_close, null)
        .show()
}
