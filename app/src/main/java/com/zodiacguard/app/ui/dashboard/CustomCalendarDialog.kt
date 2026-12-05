package com.zodiacguard.app.ui.dashboard

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.core.content.ContextCompat
import com.zodiacguard.app.R
import java.text.SimpleDateFormat
import java.util.*

class CustomCalendarDialog(
    private val selectedDate: String,
    private val datesWithData: Set<String>,
    private val onDateSelected: (String) -> Unit
) : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.dialog_custom_calendar, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tvMonthYear = view.findViewById<TextView>(R.id.tvMonthYear)
        val gridCalendar = view.findViewById<GridLayout>(R.id.gridCalendar)
        val btnClose = view.findViewById<Button>(R.id.btnClose)
        val displayedMonth = Calendar.getInstance().apply {
            time = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(selectedDate) ?: Date()
            set(Calendar.DAY_OF_MONTH, 1)
        }

        view.findViewById<Button>(R.id.btnPrevMonth).setOnClickListener {
            displayedMonth.add(Calendar.MONTH, -1)
            renderMonth(displayedMonth, tvMonthYear, gridCalendar)
        }
        view.findViewById<Button>(R.id.btnNextMonth).setOnClickListener {
            displayedMonth.add(Calendar.MONTH, 1)
            renderMonth(displayedMonth, tvMonthYear, gridCalendar)
        }
        renderMonth(displayedMonth, tvMonthYear, gridCalendar)

        btnClose.setOnClickListener {
            dismiss()
        }
    }

    private fun renderMonth(
        month: Calendar,
        title: TextView,
        grid: GridLayout
    ) {
        val calendar = month.clone() as Calendar
        val year = calendar.get(Calendar.YEAR)
        val monthIndex = calendar.get(Calendar.MONTH)
        val monthFormatter = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        title.text = monthFormatter.format(calendar.time).replaceFirstChar { it.uppercase() }

        grid.removeAllViews()
        grid.columnCount = 7
        arrayOf("L", "M", "M", "G", "V", "S", "D").forEach { day ->
            grid.addView(TextView(requireContext()).apply {
                text = day
                setTextColor(ContextCompat.getColor(requireContext(), R.color.zodiac_gold))
                textSize = 14f
                setPadding(8, 8, 8, 8)
                gravity = android.view.Gravity.CENTER
            })
        }

        calendar.set(Calendar.DAY_OF_MONTH, 1)
        val firstDayOfWeek = calendar.get(Calendar.DAY_OF_WEEK) - 1
        val adjustedFirstDay = if (firstDayOfWeek == 0) 6 else firstDayOfWeek - 1
        repeat(adjustedFirstDay) {
            grid.addView(TextView(requireContext()))
        }

        val dateFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        for (day in 1..daysInMonth) {
            val date = Calendar.getInstance().apply {
                clear()
                set(year, monthIndex, day)
            }
            val dateString = dateFormatter.format(date.time)
            grid.addView(TextView(requireContext()).apply {
                text = day.toString()
                textSize = 16f
                setPadding(12, 12, 12, 12)
                gravity = android.view.Gravity.CENTER
                if (dateString in datesWithData) {
                    setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.stat_bank))
                    setTextColor(
                        ContextCompat.getColor(requireContext(), R.color.calendar_data_text)
                    )
                } else {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.app_text))
                }
                if (dateString == selectedDate) {
                    setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.zodiac_gold))
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.zodiac_navy))
                }
                setOnClickListener {
                    onDateSelected(dateString)
                    dismiss()
                }
            })
        }
    }
}
