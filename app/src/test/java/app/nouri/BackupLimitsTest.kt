package app.nouri

import org.junit.Assert.assertThrows
import org.junit.Test

class BackupLimitsTest {
    @Test fun individualFileBoundaries() {
        val limits = BackupLimits()
        limits.add(BackupLimits.ENTRY_BYTES - 1)
        limits.add(BackupLimits.ENTRY_BYTES)
        assertThrows(UserIssue::class.java) { limits.add(BackupLimits.ENTRY_BYTES + 1) }
        assertThrows(UserIssue::class.java) { limits.add(-1) }
    }

    @Test fun totalBoundaries() {
        val limits = BackupLimits()
        repeat(21) { limits.add(24L * 1024 * 1024) }
        limits.add(8L * 1024 * 1024 - 1)
        limits.add(1)
        assertThrows(UserIssue::class.java) { limits.add(1) }
    }

    @Test fun manifestCountsAsOneFile() {
        val limits = BackupLimits()
        repeat(9999) { limits.add(10) }
        limits.add(1)
        assertThrows(UserIssue::class.java) { limits.add(0) }
    }
}
