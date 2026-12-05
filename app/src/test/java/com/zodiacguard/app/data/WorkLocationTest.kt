package com.zodiacguard.app.data

import org.junit.Assert.assertThrows
import org.junit.Test

class WorkLocationTest {

    @Test
    fun baseLocationMustHaveZeroTravel() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkLocation("Modena", 10, 2.0, isBase = true).validate()
        }
    }

    @Test
    fun namesCannotBreakStoredWorkEntryFormat() {
        assertThrows(IllegalArgumentException::class.java) {
            WorkLocation("Luogo|speciale", 0, 0.0, isBase = false).validate()
        }
    }
}
