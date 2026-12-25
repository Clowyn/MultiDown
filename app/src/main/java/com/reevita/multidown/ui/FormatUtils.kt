package com.reevita.multidown.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatDurationSeconds(seconds: Double?): String? {
        if (seconds == null || seconds <= 0.0) return null
        val total = seconds.roundToInt()
        val hours = total / 3600
        val mins = (total % 3600) / 60
        val secs = total % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatDurationMillis(millis: Long): String? {
        if (millis <= 0L) return null
        val total = millis / 1000L
        val hours = total / 3600L
        val mins = (total % 3600L) / 60L
        val secs = total % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatEtaSeconds(seconds: Long): String? {
        if (seconds <= 0L) return null
        return when {
            seconds >= 3600L -> {
                val h = seconds / 3600L
                val m = (seconds % 3600L) / 60L
                "$h sa $m dk"
            }
            seconds >= 60L -> {
                val m = seconds / 60L
                val s = seconds % 60L
                "$m dk $s sn"
            }
            else -> "$seconds sn"
        }
    }

    fun formatDateSeconds(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return ""
        val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("tr", "TR"))
        return formatter.format(Date(epochSeconds * 1000L))
    }
}
