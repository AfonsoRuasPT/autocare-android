package com.autocare.ui.shop

import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.widget.ArrayAdapter
import com.autocare.R
import com.autocare.common.Utility
import com.autocare.data.models.LaborEntry
import com.autocare.data.models.RepairPart
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentRepairFinancialsBinding
import com.autocare.databinding.ItemLaborEntryBinding
import com.autocare.databinding.ItemRepairPartBinding

class RepairFinancialsFragment : Fragment() {

    private var _binding: FragmentRepairFinancialsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ShopViewModel by activityViewModels()
    private val args: RepairFinancialsFragmentArgs by navArgs()

    private val parts = mutableListOf<RepairPart>()
    private val labor = mutableListOf<LaborEntry>()
    private var mechanicNames: List<String> = emptyList()

    private lateinit var partsAdapter: PartsAdapter
    private lateinit var laborAdapter: LaborAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRepairFinancialsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvHeaderSubtitle.text = "${args.clientName} · ${args.carModel}"

        partsAdapter = PartsAdapter()
        laborAdapter = LaborAdapter()

        binding.rvParts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvParts.adapter = partsAdapter
        binding.rvParts.isNestedScrollingEnabled = false

        binding.rvLabor.layoutManager = LinearLayoutManager(requireContext())
        binding.rvLabor.adapter = laborAdapter
        binding.rvLabor.isNestedScrollingEnabled = false

        binding.backBtn.setOnClickListener { findNavController().popBackStack() }

        binding.btnAddPart.setOnClickListener {
            parts.add(RepairPart())
            partsAdapter.notifyItemInserted(parts.size - 1)
            updateEmptyStates()
            updateSummary()
        }

        binding.btnAddLabor.setOnClickListener {
            labor.add(LaborEntry())
            laborAdapter.notifyItemInserted(labor.size - 1)
            updateEmptyStates()
            updateSummary()
        }

        binding.etChargedAmount.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { updateSummary() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        binding.btnSave.setOnClickListener { saveFinancials() }

        viewModel.shopProfile.observe(viewLifecycleOwner) { profile ->
            // Only show mechanics that have an hourly rate defined in the shop profile
            mechanicNames = profile?.mechanicRates?.keys?.sorted() ?: emptyList()
            laborAdapter.notifyDataSetChanged()
        }

        loadExistingFinancials()
        updateEmptyStates()
        updateSummary()
    }

    private fun loadExistingFinancials() {
        FirebaseRepository.getRepair(args.repairId) { doc ->
            if (doc == null || !doc.exists()) return@getRepair

            @Suppress("UNCHECKED_CAST")
            val partsMaps = doc.get("parts") as? List<Map<*, *>> ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val laborMaps = doc.get("laborEntries") as? List<Map<*, *>> ?: emptyList()
            val charged   = doc.getDouble("chargedAmount")

            parts.clear()
            parts.addAll(partsMaps.map { RepairPart.fromMap(it) })
            labor.clear()
            labor.addAll(laborMaps.map { LaborEntry.fromMap(it) })

            if (charged != null) {
                binding.etChargedAmount.setText(String.format("%.2f", charged))
            }

            partsAdapter.notifyDataSetChanged()
            laborAdapter.notifyDataSetChanged()
            updateEmptyStates()
            updateSummary()
        }
    }

    private fun updateEmptyStates() {
        binding.tvPartsEmpty.visibility = if (parts.isEmpty()) View.VISIBLE else View.GONE
        binding.tvLaborEmpty.visibility = if (labor.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun updateSummary() {
        val partsCost = parts.sumOf { it.totalCost }
        val laborCost = labor.sumOf { it.totalCost }
        val totalCost = partsCost + laborCost
        val charged   = binding.etChargedAmount.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
        val profit    = charged - totalCost

        binding.tvPartsTotal.text       = "€${String.format("%.2f", partsCost)}"
        binding.tvLaborTotal.text       = "€${String.format("%.2f", laborCost)}"
        binding.tvSummaryParts.text     = "€${String.format("%.2f", partsCost)}"
        binding.tvSummaryLabor.text     = "€${String.format("%.2f", laborCost)}"
        binding.tvSummaryTotalCost.text = "€${String.format("%.2f", totalCost)}"

        val sign = if (profit >= 0) "+" else ""
        binding.tvProfit.text = "$sign€${String.format("%.2f", profit)}"
        binding.tvProfit.setTextColor(
            ContextCompat.getColor(requireContext(), if (profit >= 0) R.color.green else R.color.status_triage)
        )
    }

    private fun saveFinancials() {
        // chargedAmount is optional here — only required when setting status to READY
        // Replace comma with period to handle Portuguese locale decimal separator
        val charged = binding.etChargedAmount.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0

        binding.progressBar.visibility = View.VISIBLE
        binding.btnSave.isEnabled = false

        viewModel.saveRepairFinancials(args.repairId, parts, labor, charged) { success ->
            binding.progressBar.visibility = View.GONE
            binding.btnSave.isEnabled = true
            if (success) {
                Utility.showToast(requireContext(), "Financials saved!")
                findNavController().popBackStack()
            } else {
                Utility.showToast(requireContext(), "Failed to save. Please try again.")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ────────────────────────────────────────────────
    // Adapter — Parts
    // ────────────────────────────────────────────────

    private inner class PartsAdapter : RecyclerView.Adapter<PartsAdapter.PartVH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PartVH {
            val b = ItemRepairPartBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return PartVH(b)
        }

        override fun onBindViewHolder(holder: PartVH, position: Int) = holder.bind(parts[position])
        override fun getItemCount(): Int = parts.size

        inner class PartVH(private val b: ItemRepairPartBinding) : RecyclerView.ViewHolder(b.root) {

            // currentPart holds reference to the bound item — watchers close over it directly
            // so no bindingAdapterPosition is needed inside anonymous TextWatcher objects
            private var currentPart: RepairPart? = null

            private val nameWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    currentPart?.name = s.toString()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }

            private val qtyWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    currentPart?.quantity = s.toString().toIntOrNull() ?: 1
                    updateSummary()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }

            private val costWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    currentPart?.unitCost = s.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                    updateSummary()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }

            fun bind(part: RepairPart) {
                currentPart = part

                b.etPartName.removeTextChangedListener(nameWatcher)
                b.etPartQty.removeTextChangedListener(qtyWatcher)
                b.etPartCost.removeTextChangedListener(costWatcher)

                if (b.etPartName.text.toString() != part.name) b.etPartName.setText(part.name)
                val qtyStr = if (part.quantity > 0) part.quantity.toString() else ""
                if (b.etPartQty.text.toString() != qtyStr) b.etPartQty.setText(qtyStr)
                val costStr = if (part.unitCost > 0) String.format("%.2f", part.unitCost) else ""
                if (b.etPartCost.text.toString() != costStr) b.etPartCost.setText(costStr)

                b.etPartName.addTextChangedListener(nameWatcher)
                b.etPartQty.addTextChangedListener(qtyWatcher)
                b.etPartCost.addTextChangedListener(costWatcher)

                b.btnDeletePart.setOnClickListener {
                    // Use indexOf on the item reference — safe even after reordering
                    val idx = parts.indexOf(part)
                    if (idx != -1) {
                        parts.removeAt(idx)
                        notifyItemRemoved(idx)
                        notifyItemRangeChanged(idx, parts.size)
                        updateEmptyStates()
                        updateSummary()
                    }
                }
            }
        }
    }

    // ────────────────────────────────────────────────
    // Adapter — Labor Entries
    // ────────────────────────────────────────────────

    private inner class LaborAdapter : RecyclerView.Adapter<LaborAdapter.LaborVH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LaborVH {
            val b = ItemLaborEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return LaborVH(b)
        }

        override fun onBindViewHolder(holder: LaborVH, position: Int) = holder.bind(labor[position])
        override fun getItemCount(): Int = labor.size

        inner class LaborVH(private val b: ItemLaborEntryBinding) : RecyclerView.ViewHolder(b.root) {

            private var currentEntry: LaborEntry? = null

            private val mechanicWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val entry = currentEntry ?: return
                    val name = s.toString()
                    entry.mechanicName = name
                    // Auto-fill rate from profile if not already set
                    val rate = viewModel.shopProfile.value?.mechanicRates?.get(name)
                    if (rate != null && entry.hourlyRate == 0.0) {
                        entry.hourlyRate = rate
                        b.etLaborRate.setText(String.format("%.2f", rate))
                        updateSummary()
                    }
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }

            private val hoursWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    currentEntry?.hours = s.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                    updateSummary()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }

            private val rateWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    currentEntry?.hourlyRate = s.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                    updateSummary()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }

            fun bind(entry: LaborEntry) {
                currentEntry = entry

                b.etMechanicName.removeTextChangedListener(mechanicWatcher)
                b.etLaborHours.removeTextChangedListener(hoursWatcher)
                b.etLaborRate.removeTextChangedListener(rateWatcher)

                // ── Mechanic dropdown ───────────────────────────
                if (mechanicNames.isEmpty()) {
                    // No mechanics with rates in shop profile → disable and show clear hint
                    b.etMechanicName.isEnabled = false
                    b.etMechanicName.alpha = 0.5f
                    b.etMechanicName.setText("")
                    b.etMechanicName.hint = "No mechanics defined in shop profile"
                    b.etMechanicName.setOnClickListener(null)
                    b.etMechanicName.onFocusChangeListener = null
                    b.etMechanicName.setOnItemClickListener(null)
                } else {
                    b.etMechanicName.isEnabled = true
                    b.etMechanicName.alpha = 1f
                    b.etMechanicName.hint = "Select mechanic"

                    val dropdownAdapter = ArrayAdapter(
                        requireContext(),
                        android.R.layout.simple_dropdown_item_1line,
                        mechanicNames
                    )
                    b.etMechanicName.setAdapter(dropdownAdapter)
                    // completionThreshold=999 already in XML → no filtering by typing

                    // Tap anywhere on the field → open full list immediately
                    b.etMechanicName.setOnClickListener { b.etMechanicName.showDropDown() }
                    b.etMechanicName.setOnFocusChangeListener { _, hasFocus ->
                        if (hasFocus) b.etMechanicName.showDropDown()
                    }

                    // When item picked → update entry and auto-fill rate
                    b.etMechanicName.setOnItemClickListener { _, _, _, _ ->
                        val name = b.etMechanicName.text.toString()
                        entry.mechanicName = name
                        val rate = viewModel.shopProfile.value?.mechanicRates?.get(name)
                        if (rate != null) {
                            entry.hourlyRate = rate
                            b.etLaborRate.setText(String.format("%.2f", rate))
                            updateSummary()
                        }
                    }
                }

                // Populate values (after enabling/disabling the field)
                if (mechanicNames.isNotEmpty() && b.etMechanicName.text.toString() != entry.mechanicName)
                    b.etMechanicName.setText(entry.mechanicName)
                val hoursStr = if (entry.hours > 0) String.format("%.1f", entry.hours) else ""
                if (b.etLaborHours.text.toString() != hoursStr) b.etLaborHours.setText(hoursStr)
                val rateStr = if (entry.hourlyRate > 0) String.format("%.2f", entry.hourlyRate) else ""
                if (b.etLaborRate.text.toString() != rateStr) b.etLaborRate.setText(rateStr)

                b.etMechanicName.addTextChangedListener(mechanicWatcher)
                b.etLaborHours.addTextChangedListener(hoursWatcher)
                b.etLaborRate.addTextChangedListener(rateWatcher)

                b.btnDeleteLabor.setOnClickListener {
                    val idx = labor.indexOf(entry)
                    if (idx != -1) {
                        labor.removeAt(idx)
                        notifyItemRemoved(idx)
                        notifyItemRangeChanged(idx, labor.size)
                        updateEmptyStates()
                        updateSummary()
                    }
                }
            }
        }
    }
}
