package com.zodiacguard.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "work_prefs")

class WorkDataStore(private val context: Context) {

    companion object {
        val KEY_ENTRIES = stringPreferencesKey("work_entries")
        val KEY_NOTES = stringPreferencesKey("daily_notes")
        val KEY_NOTES_INCLUDED_IN_PDF = stringPreferencesKey("daily_notes_in_pdf")
        val KEY_PRODUCTION_DAYS = stringPreferencesKey("production_days")
        val KEY_LOCATIONS = stringPreferencesKey("work_locations")
        val KEY_SPECIAL_DAY_MODES = stringPreferencesKey("special_day_modes")
    }

    suspend fun addEntry(entry: WorkEntry) {
        saveEntryForDate(entry)
    }

    suspend fun saveAllEntries(entries: List<WorkEntry>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ENTRIES] = entries.joinToString("\n") { WorkEntry.toJson(it) }
        }
    }

    suspend fun replaceEntriesForDate(date: String, entries: List<WorkEntry>) {
        context.dataStore.edit { prefs ->
            val currentEntries = (prefs[KEY_ENTRIES] ?: "")
                .lineSequence()
                .mapNotNull(WorkEntry::fromJson)
                .filterNot { it.date == date }
            prefs[KEY_ENTRIES] = (currentEntries + entries)
                .sortedBy { it.timestamp }
                .joinToString("\n", transform = WorkEntry::toJson)
            val modes = readSpecialDayModes(prefs).toMutableMap()
            if (modes.remove(date) != null) {
                prefs[KEY_SPECIAL_DAY_MODES] = JSONObject().apply {
                    modes.forEach { (day, mode) -> put(day, mode) }
                }.toString()
            }
        }
    }

    suspend fun saveEntryForDate(entry: WorkEntry, replacing: WorkEntry? = null) {
        require(replacing == null || replacing.date == entry.date) {
            "La marcatura da sostituire deve appartenere alla stessa giornata"
        }
        context.dataStore.edit { prefs ->
            val currentEntries = (prefs[KEY_ENTRIES] ?: "")
                .lineSequence()
                .mapNotNull(WorkEntry::fromJson)
                .toList()
            val dayEntries = currentEntries.filter { it.date == entry.date }
            val rewrittenDay = dayEntries.map { it.withDate(entry.date) }.toMutableList()
            val savedLocation = readLocations(prefs)
                .firstOrNull { it.name == entry.location }
            val existingTravel = if (dayEntries.isEmpty()) {
                null
            } else {
                WorkTravel.forEntries(dayEntries)
            }
            val travel = existingTravel ?: savedLocation?.let {
                DailyTravel(it.travelMinutes, it.travelKm, it.isBase)
            } ?: DailyTravel(
                WorkTravel.legacyMinutes(entry.location),
                0.0,
                entry.location == "Modena"
            )
            val savedEntry = entry.copy(
                travelMinutes = entry.travelMinutes ?: travel.minutes,
                travelKm = entry.travelKm ?: travel.kilometers,
                isBaseLocation = entry.isBaseLocation ?: travel.isBase
            )

            if (replacing == null) {
                rewrittenDay.add(savedEntry)
            } else {
                val index = dayEntries.indexOf(replacing)
                check(index >= 0) { "La marcatura da sostituire non è più presente" }
                rewrittenDay[index] = savedEntry
            }

            prefs[KEY_ENTRIES] = (
                currentEntries.filterNot { it.date == entry.date } + rewrittenDay
                )
                .sortedBy { it.timestamp }
                .joinToString("\n", transform = WorkEntry::toJson)
            val modes = readSpecialDayModes(prefs).toMutableMap()
            if (modes.remove(entry.date) != null) {
                prefs[KEY_SPECIAL_DAY_MODES] = JSONObject().apply {
                    modes.forEach { (day, mode) -> put(day, mode) }
                }.toString()
            }
        }
    }

    val locationsFlow: Flow<List<WorkLocation>> = context.dataStore.data.map { prefs ->
        readLocations(prefs)
    }

    suspend fun saveLocations(locations: List<WorkLocation>) {
        val normalized = locations.map { it.copy(name = it.name.trim()) }
        normalized.forEach(WorkLocation::validate)
        require(normalized.map { it.name.lowercase(Locale.ROOT) }.distinct().size == normalized.size) {
            "Esiste già un luogo con questo nome"
        }
        require(normalized.count { it.isBase && !it.isArchived } == 1) {
            "Seleziona un solo luogo base attivo"
        }
        context.dataStore.edit { prefs ->
            prefs[KEY_LOCATIONS] = locationsToJson(normalized)
        }
    }

    suspend fun mergeLocations(imported: List<WorkLocation>) {
        val current = locationsFlow.first()
        val hasSavedLocations = context.dataStore.data.first()[KEY_LOCATIONS] != null
        val finalLocations = if (!hasSavedLocations && imported.isNotEmpty()) {
            val importedByName = imported.associateBy { it.name.lowercase(Locale.ROOT) }
            val merged = current.map { importedByName[it.name.lowercase(Locale.ROOT)] ?: it } +
                imported.filter { item ->
                    current.none { it.name.equals(item.name, ignoreCase = true) }
                }
            val importedBase = imported.firstOrNull { it.isBase && !it.isArchived }
            if (importedBase != null) {
                merged.map { it.copy(isBase = it.name == importedBase.name) }
            } else {
                merged
            }
        } else {
            val currentNames = current.map { it.name.lowercase(Locale.ROOT) }.toSet()
            val hasCurrentBase = current.any { it.isBase && !it.isArchived }
            current + imported
                .filter { it.name.lowercase(Locale.ROOT) !in currentNames }
                .map { if (hasCurrentBase) it.copy(isBase = false) else it }
        }
        saveLocations(finalLocations)
    }

    suspend fun archiveLocation(name: String) {
        val locations = locationsFlow.first()
        val location = locations.firstOrNull { it.name == name }
            ?: throw IllegalArgumentException("Luogo non trovato")
        require(!location.isBase) { "Imposta prima un altro luogo base" }
        saveLocations(locations.map {
            if (it.name == name) it.copy(isArchived = true) else it
        })
    }

    suspend fun updateAllEntriesLocation(
        date: String,
        newLocation: String,
        travelMinutes: Int,
        travelKm: Double,
        isBase: Boolean
    ) {
        context.dataStore.edit { prefs ->
            val currentList = (prefs[KEY_ENTRIES] ?: "")
                .lineSequence()
                .mapNotNull(WorkEntry::fromJson)
                .toList()
            prefs[KEY_ENTRIES] = currentList.map { entry ->
                if (entry.date == date) {
                    entry.copy(
                        location = newLocation,
                        travelMinutes = travelMinutes,
                        travelKm = travelKm,
                        isBaseLocation = isBase
                    )
                } else entry
            }.sortedBy { it.timestamp }.joinToString("\n", transform = WorkEntry::toJson)
        }
    }

    suspend fun saveSpecialDayMode(date: String, mode: String?) {
        require(mode == null || mode in setOf("Sciopero", "Riposo")) {
            "Modalità giornata non valida"
        }
        context.dataStore.edit { prefs ->
            val modes = readSpecialDayModes(prefs).toMutableMap()
            if (mode == null) modes.remove(date) else modes[date] = mode
            prefs[KEY_SPECIAL_DAY_MODES] = JSONObject().apply {
                modes.forEach { (day, dayMode) -> put(day, dayMode) }
            }.toString()
        }
    }

    suspend fun saveAllSpecialDayModes(modes: Map<String, String>) {
        require(modes.values.all { it in setOf("Sciopero", "Riposo") }) {
            "Elenco modalità giornata non valido"
        }
        context.dataStore.edit { prefs ->
            prefs[KEY_SPECIAL_DAY_MODES] = JSONObject().apply {
                modes.forEach { (date, mode) -> put(date, mode) }
            }.toString()
        }
    }

    suspend fun deleteEntry(entry: WorkEntry) {
        val currentList = entriesFlow.first()
        val newList = currentList.filter { it.timestamp != entry.timestamp }
        saveAllEntries(newList)
    }

    suspend fun saveNote(date: String, note: String) {
        context.dataStore.edit { prefs ->
            val currentNotes = prefs[KEY_NOTES] ?: ""
            val entries = currentNotes.split("|").filter { it.isNotEmpty() }.toMutableList()
            entries.removeAll { it.startsWith("$date:") }
            if (note.isNotEmpty()) entries.add("$date:$note")
            prefs[KEY_NOTES] = entries.joinToString("|")
        }
    }

    suspend fun setNoteIncludedInPdf(date: String, included: Boolean) {
        context.dataStore.edit { prefs ->
            val dates = (prefs[KEY_NOTES_INCLUDED_IN_PDF] ?: "")
                .split(",")
                .filter { it.isNotEmpty() }
                .toMutableSet()
            if (included) dates.add(date) else dates.remove(date)
            prefs[KEY_NOTES_INCLUDED_IN_PDF] = dates.joinToString(",")
        }
    }

    suspend fun saveProductionMode(date: String, isProduction: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_PRODUCTION_DAYS] ?: ""
            val dates = current.split(",").filter { it.isNotEmpty() }.toMutableSet()
            if (isProduction) dates.add(date) else dates.remove(date)
            prefs[KEY_PRODUCTION_DAYS] = dates.joinToString(",")
        }
    }

    suspend fun saveAllProductionDays(dates: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_PRODUCTION_DAYS] = dates.joinToString(",")
        }
    }

    suspend fun saveAllNotes(notes: Map<String, String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_NOTES] = notes.entries
                .filter { it.value.isNotEmpty() }
                .joinToString("|") { "${it.key}:${it.value}" }
        }
    }

    val entriesFlow: Flow<List<WorkEntry>> = context.dataStore.data.map { prefs ->
        val entriesString = prefs[KEY_ENTRIES] ?: ""
        if (entriesString.isEmpty()) emptyList()
        else entriesString.split("\n").mapNotNull { WorkEntry.fromJson(it) }
    }

    fun getEntriesForDate(date: String): Flow<List<WorkEntry>> = entriesFlow.map { entries ->
        entries.filter { it.date == date }
    }

    fun getNoteForDate(date: String): Flow<String> = context.dataStore.data.map { prefs ->
        val notesString = prefs[KEY_NOTES] ?: ""
        if (notesString.isEmpty()) ""
        else notesString.split("|").firstOrNull { it.startsWith("$date:") }?.substringAfter("$date:") ?: ""
    }

    val notesFlow: Flow<Map<String, String>> = context.dataStore.data.map { prefs ->
        (prefs[KEY_NOTES] ?: "")
            .split("|")
            .filter { it.isNotEmpty() && it.contains(":") }
            .associate { note ->
                val date = note.substringBefore(":")
                date to note.substringAfter(":")
            }
    }

    fun isNoteIncludedInPdf(date: String): Flow<Boolean> =
        context.dataStore.data.map { prefs ->
            (prefs[KEY_NOTES_INCLUDED_IN_PDF] ?: "")
                .split(",")
                .contains(date)
        }

    val notesIncludedInPdfFlow: Flow<Set<String>> =
        context.dataStore.data.map { prefs ->
            (prefs[KEY_NOTES_INCLUDED_IN_PDF] ?: "")
                .split(",")
                .filter { it.isNotEmpty() }
                .toSet()
        }

    fun getProductionModeForDate(date: String): Flow<Boolean> = context.dataStore.data.map { prefs ->
        val current = prefs[KEY_PRODUCTION_DAYS] ?: ""
        current.split(",").contains(date)
    }

    // NUOVO: Restituisce tutti i giorni di produzione
    val productionDaysFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        val current = prefs[KEY_PRODUCTION_DAYS] ?: ""
        current.split(",").filter { it.isNotEmpty() }.toSet()
    }

    val specialDayModesFlow: Flow<Map<String, String>> =
        context.dataStore.data.map(::readSpecialDayModes)

    fun getSpecialDayModeForDate(date: String): Flow<String?> =
        specialDayModesFlow.map { it[date] }

    suspend fun updateAllEntriesActivity(date: String, newActivity: String) {
        val currentList = entriesFlow.first()
        val updatedList = currentList.map { entry ->
            if (entry.date == date) {
                entry.copy(activity = newActivity)
            } else entry
        }
        saveAllEntries(updatedList)
    }

    private fun readLocations(prefs: Preferences): List<WorkLocation> {
        val json = prefs[KEY_LOCATIONS] ?: return WorkLocation.defaults
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            WorkLocation(
                name = item.getString("name"),
                travelMinutes = item.getInt("travelMinutes"),
                travelKm = item.optDouble("travelKm", 0.0),
                isBase = item.getBoolean("isBase"),
                isArchived = item.optBoolean("isArchived", false)
            )
        }
    }

    private fun locationsToJson(locations: List<WorkLocation>): String =
        JSONArray().apply {
            locations.forEach { location ->
                put(
                    JSONObject()
                        .put("name", location.name)
                        .put("travelMinutes", location.travelMinutes)
                        .put("travelKm", location.travelKm)
                        .put("isBase", location.isBase)
                        .put("isArchived", location.isArchived)
                )
            }
        }.toString()

    private fun readSpecialDayModes(prefs: Preferences): Map<String, String> {
        val json = prefs[KEY_SPECIAL_DAY_MODES] ?: return emptyMap()
        val modes = JSONObject(json)
        return modes.keys().asSequence().associateWith(modes::getString)
    }
}
