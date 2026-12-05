package com.zodiacguard.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkEntryTest {

    @Test
    fun oldPipeRecordsRemainReadableWithoutTravelSnapshots() {
        val entry = WorkEntry.fromJson("1000|ENTRATA|Servizio|Vignola|2026-10-05")

        assertEquals("Vignola", entry?.location)
        assertNull(entry?.travelMinutes)
        assertNull(entry?.travelKm)
        assertNull(entry?.isBaseLocation)
    }

    @Test
    fun newPipeRecordsRoundTripTravelSnapshots() {
        val original = WorkEntry(
            timestamp = 1000,
            type = "ENTRATA",
            activity = "Servizio",
            location = "Bologna",
            date = "2026-10-05",
            travelMinutes = 75,
            travelKm = 64.5,
            isBaseLocation = false
        )

        assertEquals(original, WorkEntry.fromJson(WorkEntry.toJson(original)))
    }
}
