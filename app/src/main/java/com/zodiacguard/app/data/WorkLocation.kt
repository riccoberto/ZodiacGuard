package com.zodiacguard.app.data

data class WorkLocation(
    val name: String,
    val travelMinutes: Int,
    val travelKm: Double,
    val isBase: Boolean,
    val isArchived: Boolean = false
) {
    fun validate() {
        require(name.isNotBlank()) { "Inserisci il nome del luogo" }
        require(name.none { it == '|' || it == '\n' || it == '\r' }) {
            "Il nome del luogo non può contenere | o andare a capo"
        }
        require(travelMinutes >= 0) { "I minuti di viaggio non possono essere negativi" }
        require(travelKm.isFinite() && travelKm >= 0.0) {
            "I chilometri devono essere un numero valido e non negativo"
        }
        require(!isBase || (travelMinutes == 0 && travelKm == 0.0)) {
            "Il luogo base deve avere viaggio pari a zero"
        }
    }

    companion object {
        val defaults = listOf(
            WorkLocation("Modena", 0, 0.0, isBase = true),
            WorkLocation("Vignola", 90, 0.0, isBase = false),
            WorkLocation("Castelfranco", 90, 0.0, isBase = false),
            WorkLocation("Bologna", 120, 0.0, isBase = false)
        )
    }
}

data class DailyTravel(
    val minutes: Int,
    val kilometers: Double,
    val isBase: Boolean
)

object WorkTravel {
    fun forEntries(entries: List<WorkEntry>): DailyTravel {
        val entry = entries.minByOrNull { it.timestamp }
            ?: return DailyTravel(0, 0.0, isBase = true)
        return DailyTravel(
            minutes = entry.travelMinutes ?: legacyMinutes(entry.location),
            kilometers = entry.travelKm ?: 0.0,
            isBase = entry.isBaseLocation ?: (entry.location == "Modena")
        )
    }

    fun legacyMinutes(location: String): Int = when (location) {
        "Vignola", "Castelfranco" -> 90
        "Bologna" -> 120
        else -> 0
    }
}
