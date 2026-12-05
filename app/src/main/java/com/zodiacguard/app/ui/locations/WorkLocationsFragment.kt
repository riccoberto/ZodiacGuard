package com.zodiacguard.app.ui.locations

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.switchmaterial.SwitchMaterial
import com.zodiacguard.app.R
import com.zodiacguard.app.data.MonthlyStatsHelper
import com.zodiacguard.app.data.WorkDataStore
import com.zodiacguard.app.data.WorkLocation
import com.zodiacguard.app.databinding.FragmentWorkLocationsBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class WorkLocationsFragment : Fragment() {

    private var _binding: FragmentWorkLocationsBinding? = null
    private val binding get() = _binding!!
    private lateinit var workDataStore: WorkDataStore
    private var currentLocations: List<WorkLocation> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWorkLocationsBinding.inflate(inflater, container, false)
        workDataStore = WorkDataStore(requireContext())
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnAddLocation.setOnClickListener { showLocationEditor(null) }
        binding.btnBack.setOnClickListener { findNavController().popBackStack() }
        viewLifecycleOwner.lifecycleScope.launch {
            workDataStore.locationsFlow.collectLatest { locations ->
                currentLocations = locations
                renderLocations()
            }
        }
    }

    private fun renderLocations() {
        val base = currentLocations.firstOrNull { it.isBase && !it.isArchived }
        binding.tvBaseLocation.text = "Punto base attuale: ${base?.name ?: "non impostato"}"
        binding.locationsContainer.removeAllViews()
        currentLocations.forEach { location ->
            val row = layoutInflater.inflate(
                R.layout.item_work_location,
                binding.locationsContainer,
                false
            )
            row.findViewById<android.widget.TextView>(R.id.tvName).text = buildString {
                append(location.name)
                if (location.isBase) append(" · PUNTO BASE")
                if (location.isArchived) append(" · ARCHIVIATO")
            }
            row.findViewById<android.widget.TextView>(R.id.tvDetails).text =
                "Viaggio: ${MonthlyStatsHelper.minutesToText(location.travelMinutes)} · " +
                    MonthlyStatsHelper.formatKm(location.travelKm)
            row.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnEdit)
                .apply {
                    if (location.isArchived) {
                        text = "RIPRISTINA"
                        setOnClickListener { restoreLocation(location) }
                    } else {
                        text = "MODIFICA"
                        setOnClickListener { showLocationEditor(location) }
                    }
                }
            row.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnArchive)
                .apply {
                    visibility = if (location.isArchived) View.GONE else View.VISIBLE
                    setOnClickListener { archiveLocation(location) }
                }
            binding.locationsContainer.addView(row)
        }
    }

    private fun showLocationEditor(existing: WorkLocation?) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_work_location, null)
        val nameInput = dialogView.findViewById<TextInputEditText>(R.id.etLocationName)
        val minutesInput = dialogView.findViewById<TextInputEditText>(R.id.etTravelMinutes)
        val kilometersInput = dialogView.findViewById<TextInputEditText>(R.id.etTravelKm)
        val baseSwitch = dialogView.findViewById<SwitchMaterial>(R.id.switchBaseLocation)

        nameInput.setText(existing?.name.orEmpty())
        minutesInput.setText(existing?.travelMinutes?.toString() ?: "0")
        kilometersInput.setText(existing?.travelKm?.let(::formatInputKm) ?: "0")
        baseSwitch.isChecked = existing?.isBase == true
        minutesInput.isEnabled = !baseSwitch.isChecked
        kilometersInput.isEnabled = !baseSwitch.isChecked
        baseSwitch.setOnCheckedChangeListener { _, checked ->
            minutesInput.isEnabled = !checked
            kilometersInput.isEnabled = !checked
            if (checked) {
                minutesInput.setText("0")
                kilometersInput.setText("0")
            }
        }

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(if (existing == null) "Nuovo luogo" else "Modifica luogo")
            .setView(dialogView)
            .setNegativeButton("ANNULLA", null)
            .setPositiveButton("SALVA", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text?.toString()?.trim().orEmpty()
                val minutes = minutesInput.text?.toString()?.toIntOrNull()
                val kilometers = kilometersInput.text?.toString()
                    ?.replace(',', '.')?.toDoubleOrNull()
                if (name.isBlank() || minutes == null || kilometers == null ||
                    minutes < 0 || !kilometers.isFinite() || kilometers < 0
                ) {
                    Toast.makeText(
                        requireContext(),
                        "Inserisci nome, minuti e chilometri validi.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val locations = workDataStore.locationsFlow.first()
                        if (locations.any {
                                !it.name.equals(existing?.name, ignoreCase = true) &&
                                    it.name.equals(name, ignoreCase = true)
                            }
                        ) {
                            Toast.makeText(
                                requireContext(),
                                "Esiste già un luogo con questo nome.",
                                Toast.LENGTH_LONG
                            ).show()
                            return@launch
                        }
                        val makeBase = baseSwitch.isChecked
                        val updated = locations
                            .filterNot { it.name == existing?.name }
                            .map { if (makeBase) it.copy(isBase = false) else it }
                            .toMutableList()
                        updated.add(
                            WorkLocation(
                                name = name,
                                travelMinutes = if (makeBase) 0 else minutes,
                                travelKm = if (makeBase) 0.0 else kilometers,
                                isBase = makeBase
                            )
                        )
                        workDataStore.saveLocations(updated)
                        dialog.dismiss()
                    } catch (exception: IllegalArgumentException) {
                        Toast.makeText(
                            requireContext(),
                            exception.message ?: "Dati del luogo non validi.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun restoreLocation(location: WorkLocation) {
        viewLifecycleOwner.lifecycleScope.launch {
            val locations = workDataStore.locationsFlow.first()
            workDataStore.saveLocations(
                locations.map {
                    if (it.name == location.name) it.copy(isArchived = false) else it
                }
            )
        }
    }

    private fun archiveLocation(location: WorkLocation) {
        if (location.isBase) {
            Toast.makeText(
                requireContext(),
                "Scegli prima un altro luogo come punto base.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Archiviare ${location.name}?")
            .setMessage(
                "Il luogo non sarà più disponibile per le nuove timbrature. " +
                    "I dati e i riepiloghi passati resteranno conservati."
            )
            .setNegativeButton("ANNULLA", null)
            .setPositiveButton("ARCHIVIA") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    workDataStore.archiveLocation(location.name)
                }
            }
            .show()
    }

    private fun formatInputKm(value: Double): String =
        String.format(Locale.ROOT, "%.1f", value)

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
