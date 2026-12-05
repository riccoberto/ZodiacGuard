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

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "work_prefs")

class WorkDataStore(private val context: Context) {

    companion object {
        val KEY_ENTRIES = stringPreferencesKey("work_entries")
        val KEY_NOTES = stringPreferencesKey("daily_notes")
        val KEY_NOTES_INCLUDED_IN_PDF = stringPreferencesKey("daily_notes_in_pdf")
        val KEY_PRODUCTION_DAYS = stringPreferencesKey("production_days")
    }

    suspend fun addEntry(entry: WorkEntry) {
        context.dataStore.edit { prefs ->
            val currentEntries = prefs[KEY_ENTRIES] ?: ""
            val newEntry = WorkEntry.toJson(entry)
            prefs[KEY_ENTRIES] = if (currentEntries.isEmpty()) newEntry else "$currentEntries\n$newEntry"
        }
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

            if (replacing == null) {
                rewrittenDay.add(entry)
            } else {
                val index = dayEntries.indexOf(replacing)
                check(index >= 0) { "La marcatura da sostituire non è più presente" }
                rewrittenDay[index] = entry
            }

            prefs[KEY_ENTRIES] = (
                currentEntries.filterNot { it.date == entry.date } + rewrittenDay
                )
                .sortedBy { it.timestamp }
                .joinToString("\n", transform = WorkEntry::toJson)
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

    suspend fun updateAllEntriesLocation(date: String, newLocation: String) {
        val currentList = entriesFlow.first()
        val updatedList = currentList.map { entry ->
            if (entry.date == date) {
                WorkEntry(entry.timestamp, entry.type, entry.activity, newLocation, entry.date)
            } else entry
        }
        saveAllEntries(updatedList)
    }

    suspend fun updateAllEntriesActivity(date: String, newActivity: String) {
        val currentList = entriesFlow.first()
        val updatedList = currentList.map { entry ->
            if (entry.date == date) {
                WorkEntry(entry.timestamp, entry.type, newActivity, entry.location, entry.date)
            } else entry
        }
        saveAllEntries(updatedList)
    }
}
