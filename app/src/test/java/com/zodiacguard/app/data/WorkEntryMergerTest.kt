package com.zodiacguard.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WorkEntryMergerTest {
    @Test
    fun timestampForUsesSelectedPastDateAndTime() {
        val timestamp = WorkEntry.timestampFor("2024-10-06", 8, 35)
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)

        assertEquals("2024-10-06 08:35", formatter.format(Date(timestamp)))
    }

    @Test
    fun withDateRepairsTimestampDateAndPreservesLocalTime() {
        val timestamp = WorkEntry.timestampFor("2026-12-05", 16, 20, 33, 125)
        val entry = entry(timestamp, "USCITA")

        val repaired = entry.withDate(entry.date)
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)

        assertEquals("2026-10-06 16:20:33.125", formatter.format(Date(repaired.timestamp)))
        assertEquals(entry.date, repaired.date)
    }

    @Test
    fun preservesDistinctEntriesWithTheSameTimestamp() {
        val timestamp = 1_797_000_000_000L
        val incoming = listOf(
            entry(timestamp, "ENTRATA"),
            entry(timestamp, "USCITA")
        )

        val result = WorkEntryMerger.merge(emptyList(), incoming)

        assertEquals(incoming, result.entries)
        assertEquals(2, result.addedCount)
    }

    @Test
    fun preservesRepeatedIdenticalEntriesOnFirstImport() {
        val duplicate = entry(1_797_000_000_000L, "ENTRATA")

        val result = WorkEntryMerger.merge(emptyList(), listOf(duplicate, duplicate))

        assertEquals(listOf(duplicate, duplicate), result.entries)
        assertEquals(2, result.addedCount)
    }

    @Test
    fun repeatedImportDoesNotAddEntriesAgain() {
        val duplicate = entry(1_797_000_000_000L, "ENTRATA")
        val backup = listOf(duplicate, duplicate)
        val firstImport = WorkEntryMerger.merge(emptyList(), backup)

        val secondImport = WorkEntryMerger.merge(firstImport.entries, backup)

        assertEquals(backup, secondImport.entries)
        assertEquals(0, secondImport.addedCount)
    }

    private fun entry(timestamp: Long, type: String) = WorkEntry(
        timestamp = timestamp,
        type = type,
        activity = "Servizio",
        location = "Modena",
        date = "2026-10-06"
    )
}
