package com.uuapi.walletcanvas.core.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCatalogTest {
    @Test fun backup_timestamp_parses_only_auto_backup_names() {
        assertEquals(1767158400000L, backupTimestamp("walletcanvas-backup-1767158400000.json"))
        assertEquals(12L, backupTimestamp("walletcanvas-backup-12.json"))
        assertNull(backupTimestamp("walletcanvas-backup-.json"))
        assertNull(backupTimestamp("walletcanvas-backup-abc.json"))
        assertNull(backupTimestamp("walletcanvas-backup-12345678901234567890.json"))
        assertNull(backupTimestamp("other-backup-123.json"))
        assertNull(backupTimestamp("walletcanvas-backup-123.txt"))
        assertNull(backupTimestamp("walletcanvas-backup-123.json.bak"))
    }

    @Test fun backup_size_label_uses_readable_units() {
        assertEquals("0 B", backupSizeLabel(0))
        assertEquals("812 B", backupSizeLabel(812))
        assertEquals("1 KB", backupSizeLabel(1024))
        assertEquals("2 KB", backupSizeLabel(1536))
        assertEquals("1.0 MB", backupSizeLabel(1024L * 1024L))
        assertEquals("1.5 MB", backupSizeLabel(1024L * 1024L * 3L / 2L))
    }

    @Test fun backup_time_label_has_minute_precision() {
        val label = backupTimeLabel(1767158400000L)
        assertEquals(16, label.length)
        assertTrue(label.matches(Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}""")))
    }
}
