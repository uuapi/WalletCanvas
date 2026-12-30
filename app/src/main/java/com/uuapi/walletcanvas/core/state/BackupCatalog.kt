package com.uuapi.walletcanvas.core.state

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One automatic backup file saved under Downloads/WalletCanvas/backups. */
data class BackupEntry(
    val uri: String,
    val name: String,
    val timestamp: Long,
    val sizeBytes: Long,
)

/** Parses the millisecond timestamp in `walletcanvas-backup-<ts>.json`; null for any other name. */
internal fun backupTimestamp(name: String): Long? {
    val prefix = "walletcanvas-backup-"
    val suffix = ".json"
    if (!name.startsWith(prefix) || !name.endsWith(suffix)) return null
    val digits = name.substring(prefix.length, name.length - suffix.length)
    if (digits.isEmpty() || digits.length > 19 || digits.any { !it.isDigit() }) return null
    return digits.toLongOrNull()
}

/** Local-time label such as "2026-12-30 14:05". */
internal fun backupTimeLabel(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

/** Human-readable size: "812 B", "45 KB", "1.2 MB". */
internal fun backupSizeLabel(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
