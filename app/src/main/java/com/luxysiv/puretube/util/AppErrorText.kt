package com.luxysiv.puretube.util

import android.content.Context
import androidx.annotation.StringRes
import com.luxysiv.puretube.R
import com.luxysiv.puretube.error.AppError

/** Tiêu đề ngắn của lỗi, dùng cho overlay/empty state. */
@get:StringRes
val AppError.titleRes: Int
    get() = when (this) {
        is AppError.Offline -> R.string.error_offline_title
        is AppError.Network -> R.string.error_network_title
        is AppError.Timeout -> R.string.error_timeout_title
        is AppError.Unavailable -> R.string.error_unavailable_title
        is AppError.InvalidData -> R.string.error_invalid_data_title
        is AppError.Storage -> R.string.error_storage_title
        is AppError.InvalidBackup -> R.string.error_invalid_backup_title
        is AppError.Playback -> R.string.error_playback_title
        is AppError.Unknown -> R.string.error_unknown_title
    }

/** Nội dung hướng dẫn người dùng xử lý lỗi. */
@get:StringRes
val AppError.messageRes: Int
    get() = when (this) {
        is AppError.Offline -> R.string.error_offline_message
        is AppError.Network -> R.string.error_network_message
        is AppError.Timeout -> R.string.error_timeout_message
        is AppError.Unavailable -> R.string.error_unavailable_message
        is AppError.InvalidData -> R.string.error_invalid_data_message
        is AppError.Storage -> R.string.error_storage_message
        is AppError.InvalidBackup -> R.string.error_invalid_backup_message
        is AppError.Playback -> R.string.error_playback_message
        is AppError.Unknown -> R.string.error_unknown_message
    }

fun AppError.userTitle(context: Context): String = context.getString(titleRes)

fun AppError.userMessage(context: Context): String = context.getString(messageRes)
