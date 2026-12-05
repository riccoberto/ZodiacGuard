package com.zodiacguard.app.data

import java.util.Calendar
import java.util.Locale
import java.text.SimpleDateFormat

object WeeklyStatsHelper {

    data class WeeklyStats(
        val totalOrdinaryMinutes: Int,
        val totalOvertimeMinutes: Int,
        val totalBankMinutes: Int,
        val totalTravelMinutes: Int,
        val chartDistribution: StatsHelper.ChartDistribution,
        val totalWorkedMinutes: Int,
        val totalContractMinutes: Int,
        val balanceMinutes: Int,
        val teatriniCount: Map<String, Int>,
        val locationsCount: Map<String, Int>,
        val outOfTownDays: Int,
        val mealTickets: Int,
        val weekStartDate: String, // NUOVO
        val weekEndDate: String,    // NUOVO
        val holidayDates: List<String> = emptyList(),
        val sickDates: List<String> = emptyList(),
        val strikeDates: List<String> = emptyList(),
        val restDates: List<String> = emptyList(),
        val totalTravelKm: Double = 0.0
    )

    fun calculateWeeklyStats(
        allEntries: List<WorkEntry>,
        productionDays: Set<String>,
        year: Int,
        weekOfYear: Int,
        weeklyHours: Int,
        weeklyMinutes: Int = 0,
        specialDayModes: Map<String, String> = emptyMap()
    ): WeeklyStats {
        val weekCalendar = Calendar.getInstance(Locale.ITALY).apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            clear()
            setWeekDate(year, weekOfYear, Calendar.MONDAY)
        }
        val startDateIso = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
            .format(weekCalendar.time)
        val startDate = SimpleDateFormat("dd/MM", Locale.ITALY).format(weekCalendar.time)
        weekCalendar.add(Calendar.DAY_OF_YEAR, 6)
        val endDateIso = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
            .format(weekCalendar.time)
        val endDate = SimpleDateFormat("dd/MM", Locale.ITALY).format(weekCalendar.time)

        val weekEntries = allEntries.filter { entry ->
            entry.date in startDateIso..endDateIso
        }
        val weekSpecialModes = specialDayModes.filterKeys { it in startDateIso..endDateIso }
        val totalContractMinutes = weeklyHours * 60 + weeklyMinutes

        if (weekEntries.isEmpty() && weekSpecialModes.isEmpty()) {
            return WeeklyStats(
                0, 0, 0, 0, StatsHelper.ChartDistribution(),
                0, totalContractMinutes, -totalContractMinutes,
                emptyMap(), emptyMap(), 0, 0, startDate, endDate
            )
        }

        val entriesByDate = weekEntries.groupBy { it.date }
            .toMutableMap()
            .apply { weekSpecialModes.keys.forEach { putIfAbsent(it, emptyList()) } }
        
        var totalOrdinary = 0
        var totalOvertime = 0
        var totalBank = 0
        var totalTravel = 0
        var totalWorked = 0
        val dailyTimeInputs = mutableListOf<StatsHelper.DailyTimeInput>()
        val teatriniCount = mutableMapOf<String, Int>()
        val locationsCount = mutableMapOf<String, Int>()
        var outOfTownDays = 0
        var mealTickets = 0
        val holidayDates = mutableListOf<String>()
        val sickDates = mutableListOf<String>()
        val strikeDates = mutableListOf<String>()
        val restDates = mutableListOf<String>()
        var totalTravelKm = 0.0

        for ((date, entries) in entriesByDate) {
            val specialMode = weekSpecialModes[date]
            val sorted = if (specialMode != null) emptyList() else entries.sortedBy { it.timestamp }
            val activity = specialMode ?: sorted.firstOrNull()?.activity.orEmpty()
            if (activity == "Ferie") holidayDates.add(date)
            if (activity == "Malattia") sickDates.add(date)
            if (activity == "Sciopero") strikeDates.add(date)
            if (activity == "Riposo") restDates.add(date)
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

            val location = sorted.firstOrNull()?.location.orEmpty()
            val travel = if (specialMode != null) {
                DailyTravel(0, 0.0, isBase = true)
            } else {
                WorkTravel.forEntries(sorted)
            }
            val travelMinutes = travel.minutes
            totalTravelKm += travel.kilometers

            val totalDayMinutes = workMinutes + travelMinutes
            val breakdown = StatsHelper.classifyDailyTime(
                totalDayMinutes,
                travelMinutes,
                isProduction
            )

            totalWorked += totalDayMinutes
            totalTravel += travelMinutes
            dailyTimeInputs.add(
                StatsHelper.DailyTimeInput(totalDayMinutes, travelMinutes, isProduction)
            )

            totalOvertime += breakdown.overtimeMinutes
            totalBank += breakdown.bankMinutes
            totalOrdinary += breakdown.ordinaryMinutes

            if (activity.startsWith("Teatrino")) {
                teatriniCount[activity] = teatriniCount.getOrDefault(activity, 0) + 1
            }

            if (location.isNotEmpty()) {
                locationsCount[location] = locationsCount.getOrDefault(location, 0) + 1
            }
            if (location.isNotEmpty() && !travel.isBase) outOfTownDays++

            var lastExitTime: Long? = null
            for (entry in sorted) {
                if (entry.type == "USCITA") {
                    lastExitTime = entry.timestamp
                } else if (entry.type == "ENTRATA" && lastExitTime != null) {
                    val pauseMinutes = ((entry.timestamp - lastExitTime) / 60000).toInt()
                    if (pauseMinutes < 120 && pauseMinutes > 0) {
                        mealTickets += 2
                    }
                    lastExitTime = null
                }
            }
        }

        val balance = totalWorked - totalContractMinutes

        return WeeklyStats(
            totalOrdinary, totalOvertime, totalBank, totalTravel,
            StatsHelper.calculateChartDistribution(dailyTimeInputs),
            totalWorked, totalContractMinutes, balance,
            teatriniCount, locationsCount, outOfTownDays, mealTickets,
            startDate, endDate, holidayDates.sorted(), sickDates.sorted(),
            strikeDates.sorted(), restDates.sorted(), totalTravelKm
        )
    }
}
