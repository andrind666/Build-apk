package com.fast.music.util

import java.util.Locale

/**
 * Formats playback durations cleanly into mm:ss or h:mm:ss using Western digits consistently
 * for compact tabular player timestamps across locales.
 */
object TimeFormatter {
    fun formatSeconds(totalSeconds: Long): String {
        if (totalSeconds < 0) return "--:--"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatMillis(totalMillis: Long): String {
        if (totalMillis <= 0L) return "0:00"
        return formatSeconds(totalMillis / 1000L)
    }
}
