package com.vortex.cleaner.core.util

import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object ByteFormatter {
    private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB")
    private val DECIMAL_FORMAT = DecimalFormat("#,##0.##")

    fun format(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, UNITS.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return "${DECIMAL_FORMAT.format(value)} ${UNITS[digitGroups]}"
    }
}

object DateFormatter {
    private val LOCALE_ID = Locale("id", "ID")
    private val DATE_FORMATTER = DateTimeFormatter.ofPattern("dd MMM yyyy", LOCALE_ID)
    private val DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", LOCALE_ID)
    private val MONTH_NAMES = arrayOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )

    fun formatDate(epochMs: Long): String {
        if (epochMs <= 0L) return "-"
        return runCatching {
            Instant.ofEpochMilli(epochMs)
                .atZone(ZoneId.systemDefault())
                .format(DATE_FORMATTER)
        }.getOrDefault("-")
    }

    fun formatDateTime(epochMs: Long): String {
        if (epochMs <= 0L) return "-"
        return runCatching {
            Instant.ofEpochMilli(epochMs)
                .atZone(ZoneId.systemDefault())
                .format(DATE_TIME_FORMATTER)
        }.getOrDefault("-")
    }

    fun formatYearMonth(year: Int, month: Int): String {
        val monthName = MONTH_NAMES.getOrNull(month - 1) ?: month.toString()
        return "$monthName $year"
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs < 1000L) return "${durationMs} md"
        val totalSeconds = durationMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (minutes > 0L) {
            "${minutes}m ${seconds}d"
        } else {
            "${seconds} detik"
        }
    }
}

object PathFormatter {
    private const val PRIMARY_STORAGE_PREFIX = "/storage/emulated/0"

    fun compactPath(fullPath: String): String {
        val stripped = fullPath
            .removePrefix(PRIMARY_STORAGE_PREFIX)
            .removePrefix("/sdcard")
            .ifEmpty { "/" }
        return if (stripped.length > 48) {
            "…" + stripped.takeLast(47)
        } else {
            stripped
        }
    }
}
