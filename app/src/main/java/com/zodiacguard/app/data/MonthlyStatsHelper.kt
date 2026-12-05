package com.zodiacguard.app.data

import java.text.SimpleDateFormat
import java.util.*

object MonthlyStatsHelper {

    data class MonthlyStats(
        val totalOrdinaryMinutes: Int,
        val totalOvertimeMinutes: Int,
        val totalBankMinutes: Int,
        val totalTravelMinutes: Int,
        val totalWorkedMinutes: Int,
        val totalContractMinutes: Int,
        val balanceMinutes: Int,
        val teatriniCount: Map<String, Int>,
        val teatriniDays: List<String>,
        val locationsCount: Map<String, Int>,
        val outOfTownDays: Int,
        val mealTickets: Int,
        val dailyStats: List<DailySummary>,
        val workingDaysInMonth: Int,
        val totalTravelKm: Double = 0.0
    )

    data class DailySummary(
        val date: String,
        val totalMinutes: Int,
        val travelMinutes: Int,
        val isProduction: Boolean,
        val location: String,
        val activity: String,
        val hasMealTicket: Boolean,
        val isTeatrino: Boolean,
        val entries: List<WorkEntry> = emptyList(),
        val mealTickets: Int = 0,
        val overtimeMinutes: Int = 0,
        val note: String = "",
        val includeNoteInPdf: Boolean = false,
        val travelKm: Double = 0.0,
        val isBaseLocation: Boolean = true
    )

    fun sortDailyStatsNearestFirst(
        dailyStats: List<DailySummary>,
        referenceDate: String
    ): List<DailySummary> {
        val (todayAndFuture, past) = dailyStats.partition { it.date >= referenceDate }
        return todayAndFuture.sortedBy { it.date } + past.sortedByDescending { it.date }
    }

    fun getMonthlyChartDistribution(stats: MonthlyStats): StatsHelper.ChartDistribution =
        StatsHelper.calculateChartDistribution(
            stats.dailyStats.map { day ->
                StatsHelper.DailyTimeInput(
                    day.totalMinutes,
                    day.travelMinutes,
                    day.isProduction
                )
            }
        )

    fun getDatesInMonth(year: Int, month: Int): List<String> {
        val calendar = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, 1)
        }
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        return (1..calendar.getActualMaximum(Calendar.DAY_OF_MONTH)).map { day ->
            calendar.set(Calendar.DAY_OF_MONTH, day)
            dateFormat.format(calendar.time)
        }
    }

    fun countWorkingDaysInMonth(year: Int, month: Int): Int {
        val cal = Calendar.getInstance()
        cal.set(year, month - 1, 1)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        var workingDays = 0
        for (day in 1..daysInMonth) {
            cal.set(Calendar.DAY_OF_MONTH, day)
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            if (dayOfWeek != Calendar.SUNDAY) {
                workingDays++
            }
        }
        return workingDays
    }

    fun calculateMonthlyStats(
        allEntries: List<WorkEntry>,
        productionDays: Set<String>,
        year: Int,
        month: Int,
        weeklyHours: Int,
        workDays: Int,
        weeklyMinutes: Int = 0,
        dailyNotes: Map<String, String> = emptyMap(),
        notesIncludedInPdf: Set<String> = emptySet(),
        specialDayModes: Map<String, String> = emptyMap()
    ): MonthlyStats {
        val monthPrefix = String.format(Locale.ROOT, "%04d-%02d", year, month)
        val monthEntries = allEntries.filter { it.date.startsWith(monthPrefix) }

        val workingDaysInMonth = countWorkingDaysInMonth(year, month)
        val dailyContractMinutes = (weeklyHours * 60 + weeklyMinutes) / workDays
        val totalContractMinutes = dailyContractMinutes * workingDaysInMonth

        val includedNoteDates = notesIncludedInPdf.filter { date ->
            date.startsWith(monthPrefix) && !dailyNotes[date].isNullOrBlank()
        }.toSet()
        val includedSpecialDates = specialDayModes.keys
            .filter { it.startsWith(monthPrefix) }
            .toSet()
        if (monthEntries.isEmpty() && includedNoteDates.isEmpty() &&
            includedSpecialDates.isEmpty()
        ) {
            return MonthlyStats(0, 0, 0, 0, 0, totalContractMinutes, -totalContractMinutes, 
                emptyMap(), emptyList(), emptyMap(), 0, 0, emptyList(), workingDaysInMonth)
        }

        val entriesByDate = monthEntries.groupBy { it.date }.toMutableMap()
        includedNoteDates.forEach { date -> entriesByDate.putIfAbsent(date, emptyList()) }
        includedSpecialDates.forEach { date -> entriesByDate.putIfAbsent(date, emptyList()) }
        
        var totalOrdinary = 0
        var totalOvertime = 0
        var totalBank = 0
        var totalTravel = 0
        var totalTravelKm = 0.0
        var totalWorked = 0
        val teatriniCount = mutableMapOf<String, Int>()
        val teatriniDaysList = mutableListOf<String>()
        val locationsCount = mutableMapOf<String, Int>()
        var outOfTownDays = 0
        var mealTickets = 0
        val dailySummaries = mutableListOf<DailySummary>()

        for ((date, entries) in entriesByDate) {
            val specialMode = specialDayModes[date]
            val sorted = if (specialMode != null) emptyList() else entries.sortedBy { it.timestamp }
            val isProduction = productionDays.contains(date)
            
            var workMinutes = 0
            var lastEntryTime: Long? = null
            for (entry in sorted) {
                if (entry.type == "ENTRATA") {
                    lastEntryTime = entry.timestamp
                } else if (entry.type == "USCITA" && lastEntryTime != null) {
                    workMinutes += ((entry.timestamp - lastEntryTime) / 60000).toInt()
                    lastEntryTime = null
                }
            }

            val location = if (specialMode != null) "" else sorted.firstOrNull()?.location.orEmpty()
            val travel = if (specialMode != null) {
                DailyTravel(0, 0.0, isBase = true)
            } else {
                WorkTravel.forEntries(sorted)
            }
            val travelMinutes = travel.minutes
            val travelKm = travel.kilometers

            val totalDayMinutes = workMinutes + travelMinutes
            val breakdown = StatsHelper.classifyDailyTime(
                totalDayMinutes,
                travelMinutes,
                isProduction
            )

            totalWorked += totalDayMinutes
            totalTravel += travelMinutes
            totalTravelKm += travelKm

            totalOvertime += breakdown.overtimeMinutes
            totalBank += breakdown.bankMinutes
            totalOrdinary += breakdown.ordinaryMinutes

            val activity = specialMode ?: sorted.firstOrNull()?.activity.orEmpty()
            val isTeatrino = activity.startsWith("Teatrino")
            
            if (isTeatrino) {
                teatriniCount[activity] = teatriniCount.getOrDefault(activity, 0) + 1
                teatriniDaysList.add(date)
            }

            if (location.isNotEmpty()) {
                locationsCount[location] = locationsCount.getOrDefault(location, 0) + 1
                if (!travel.isBase) outOfTownDays++
            }

            var hasMealTicket = false
            var dailyMealTickets = 0
            var lastExitTime: Long? = null
            for (entry in sorted) {
                if (entry.type == "USCITA") {
                    lastExitTime = entry.timestamp
                } else if (entry.type == "ENTRATA" && lastExitTime != null) {
                    val pauseMinutes = ((entry.timestamp - lastExitTime) / 60000).toInt()
                    if (pauseMinutes < 120 && pauseMinutes > 0) {
                        hasMealTicket = true
                        mealTickets += 2
                        dailyMealTickets += 2
                    }
                    lastExitTime = null
                }
            }

            dailySummaries.add(
                DailySummary(
                    date,
                    totalDayMinutes,
                    travelMinutes,
                    isProduction,
                    location,
                    activity,
                    hasMealTicket,
                    isTeatrino,
                    sorted,
                    mealTickets = dailyMealTickets,
                    overtimeMinutes = breakdown.overtimeMinutes,
                    note = dailyNotes[date].orEmpty(),
                    includeNoteInPdf = date in includedNoteDates,
                    travelKm = travelKm,
                    isBaseLocation = travel.isBase
                )
            )
        }
                val balance = totalWorked - totalContractMinutes

        // Ordina dailyStats per data
        val sortedDailyStats = dailySummaries.sortedBy { it.date }

        return MonthlyStats(

            totalOrdinary, totalOvertime, totalBank, totalTravel,
            totalWorked, totalContractMinutes, balance,
            teatriniCount, teatriniDaysList.sorted(), locationsCount, outOfTownDays, mealTickets,
                       sortedDailyStats, workingDaysInMonth, totalTravelKm
        )
    }

    fun minutesToText(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return "${h}h ${m}m"
    }
    
    fun formatDate(dateStr: String): String {
        val inputFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val outputFormat = SimpleDateFormat("dd MMM", Locale.getDefault())
        return try {
            val date = inputFormat.parse(dateStr)
            outputFormat.format(date!!)
        } catch (e: Exception) {
            dateStr
        }
    }

    // NUOVO: Genera report dettagliato con marcature giorno per giorno
    fun generateDetailedReport(stats: MonthlyStats, monthYear: String): String {
        val sb = StringBuilder()
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        
        sb.appendLine(" RIEPILOGO MENSILE DETTAGLIATO")
        sb.appendLine(monthYear)
        sb.appendLine("=" .repeat(50))
        sb.appendLine()
        
        sb.appendLine("⏰ RIEPILOGO ORE")
        sb.appendLine("Totale lavorate + viaggio: ${minutesToText(stats.totalWorkedMinutes)}")
        sb.appendLine("Contratto attese (${stats.workingDaysInMonth} gg): ${minutesToText(stats.totalContractMinutes)}")
        sb.appendLine("Ordinarie: ${minutesToText(stats.totalOrdinaryMinutes)}")
        sb.appendLine("Straordinari: ${minutesToText(stats.totalOvertimeMinutes)}")
        sb.appendLine("Banca ore: ${minutesToText(stats.totalBankMinutes)}")
        sb.appendLine("Viaggio: ${minutesToText(stats.totalTravelMinutes)}")
        sb.appendLine("Saldo: ${if (stats.balanceMinutes >= 0) "+" else ""}${minutesToText(stats.balanceMinutes)}")
        sb.appendLine()
        
        sb.appendLine("🎭 TEATRINI")
        if (stats.teatriniDays.isEmpty()) {
            sb.appendLine("Nessun teatrino")
        } else {
            sb.appendLine("Giorni: ${stats.teatriniDays.joinToString(", ") { formatDate(it) }}")
            stats.teatriniCount.forEach { (type, count) ->
                sb.appendLine("  - $type: $count")
            }
        }
        sb.appendLine()
        
        sb.appendLine("📍 PRESENZE PER SEDE")
        stats.locationsCount.forEach { (location, days) ->
            sb.appendLine("$location: $days giorni")
        }
        sb.appendLine()
        
        sb.appendLine("🚗 Giornate fuori sede: ${stats.outOfTownDays}")
        sb.appendLine("🍽️ Buoni pasto: ${stats.mealTickets}")
        sb.appendLine()
        sb.appendLine("=" .repeat(50))
        sb.appendLine()
        
        sb.appendLine("📅 DETTAGLIO GIORNALIERO")
        sb.appendLine("-" .repeat(50))
        
        stats.dailyStats.sortedBy { it.date }.forEach { day ->
            val dateFormatted = formatDate(day.date)
            val symbols = buildString {
                if (day.isTeatrino) append("🎭")
                if (!day.isBaseLocation) append("🚗")
                if (day.isProduction) append("⚙️")
                if (day.hasMealTicket) append("🍽️")
            }
            
            sb.appendLine()
            sb.appendLine("📆 $dateFormatted $symbols")
            sb.appendLine("   Attività: ${day.activity}")
            sb.appendLine("   Sede: ${day.location}")
            sb.appendLine("   Totale ore: ${minutesToText(day.totalMinutes)}")
            if (day.travelMinutes > 0) {
                sb.appendLine("   Viaggio: ${minutesToText(day.travelMinutes)}")
            }
            if (day.travelKm > 0) sb.appendLine("   Km viaggio: ${formatKm(day.travelKm)}")
            sb.appendLine("   Produzione: ${if (day.isProduction) "SÌ" else "NO"}")
            sb.appendLine("   Buoni pasto: ${if (day.hasMealTicket) "2" else "0"}")
            
            if (day.entries.isNotEmpty()) {
                sb.appendLine("   Marcature:")
                day.entries.forEach { entry ->
                    val time = timeFormat.format(Date(entry.timestamp))
                    sb.appendLine("     - $time ${entry.type}")
                }
            } else if (day.activity in setOf("Sciopero", "Riposo")) {
                sb.appendLine("   Marcature: ${day.activity}")
            }
        }
        
        return sb.toString()
    }

    fun formatKm(kilometers: Double): String =
        String.format(Locale.ITALY, "%.1f km", kilometers)

    // NUOVO: Esporta tutti i dati in formato JSON per backup
    fun exportAllData(
        allEntries: List<WorkEntry>,
        productionDays: Set<String>,
        notes: Map<String, String>,
        contractHours: Int,
        contractDays: Int
    ): String {
        val sb = StringBuilder()
        sb.appendLine("{")
        sb.appendLine("  \"version\": \"1.0\",")
        sb.appendLine("  \"exportDate\": \"${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}\",")
        sb.appendLine("  \"contract\": {")
        sb.appendLine("    \"weeklyHours\": $contractHours,")
        sb.appendLine("    \"workDays\": $contractDays")
        sb.appendLine("  },")
        
        sb.appendLine("  \"productionDays\": [")
        sb.appendLine(productionDays.joinToString(",\n    ") { "\"$it\"" })
        sb.appendLine("  ],")
        
        sb.appendLine("  \"notes\": {")
        sb.appendLine(notes.entries.joinToString(",\n    ") { "\"${it.key}\": \"${it.value.replace("\"", "\\\"")}\"" })
        sb.appendLine("  },")
        
        sb.appendLine("  \"entries\": [")
        sb.appendLine(allEntries.joinToString(",\n    ") { entry ->
            """
            {
              "timestamp": ${entry.timestamp},
              "type": "${entry.type}",
              "activity": "${entry.activity}",
              "location": "${entry.location}",
              "date": "${entry.date}"
            }
            """.trimIndent()
        })
        sb.appendLine("  ]")
        sb.appendLine("}")
        
        return sb.toString()
    }
}
