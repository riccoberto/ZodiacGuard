package com.zodiacguard.app.ui.monthly

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.zodiacguard.app.data.MonthlyStatsHelper
import com.zodiacguard.app.data.WorkEntry
import com.zodiacguard.app.databinding.ItemDailyAgendaBinding

class DailyAgendaAdapter(
    dailyStats: List<MonthlyStatsHelper.DailySummary>,
    private val onDayClick: (MonthlyStatsHelper.DailySummary) -> Unit
) : RecyclerView.Adapter<DailyAgendaAdapter.ViewHolder>() {

    private var dailyStats =
        MonthlyStatsHelper.sortDailyStatsNearestFirst(dailyStats, WorkEntry.getCurrentDate())
    private var showAllDays = false
    private val initialVisibleDays = 7

    class ViewHolder(val binding: ItemDailyAgendaBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemDailyAgendaBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val day = visibleDailyStats()[position]
        
        holder.binding.tvDate.text = MonthlyStatsHelper.formatDate(day.date)
        holder.binding.tvActivityLocation.text = listOf(
            day.activity.takeIf { it.isNotBlank() },
            day.location.takeIf { it.isNotBlank() },
            if (day.travelMinutes > 0 || day.travelKm > 0) {
                "Viaggio ${MonthlyStatsHelper.minutesToText(day.travelMinutes)} · " +
                    MonthlyStatsHelper.formatKm(day.travelKm)
            } else {
                null
            }
        ).filterNotNull().joinToString(" · ")
        holder.binding.tvHours.text = MonthlyStatsHelper.minutesToText(day.totalMinutes)
        
        // Simbolo teatrino
        holder.binding.tvTeatrinoBadge.visibility = if (day.isTeatrino) View.VISIBLE else View.GONE
        
        holder.binding.tvTravelBadge.visibility =
            if (!day.isBaseLocation) View.VISIBLE else View.GONE
        
        // Simbolo produzione
        holder.binding.tvProductionBadge.visibility = if (day.isProduction) View.VISIBLE else View.GONE
        
        // NUOVO: Simbolo buono pasto
        holder.binding.tvMealBadge.visibility = if (day.hasMealTicket) View.VISIBLE else View.GONE
        
        // Click sulla riga
        holder.binding.root.setOnClickListener {
            onDayClick(day)
        }
    }

    override fun getItemCount() = visibleDailyStats().size

    fun updateData(newStats: List<MonthlyStatsHelper.DailySummary>) {
        dailyStats =
            MonthlyStatsHelper.sortDailyStatsNearestFirst(newStats, WorkEntry.getCurrentDate())
        notifyDataSetChanged()
    }

    fun hasMoreThanInitialDays(): Boolean = dailyStats.size > initialVisibleDays

    fun toggleExpanded(): Boolean {
        showAllDays = !showAllDays
        notifyDataSetChanged()
        return showAllDays
    }

    private fun visibleDailyStats(): List<MonthlyStatsHelper.DailySummary> =
        if (showAllDays) dailyStats else dailyStats.take(initialVisibleDays)
}
