package com.autocare.ui.shop

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.R
import com.autocare.common.setupToolbarMenu
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentShopFinancialsBinding
import com.autocare.databinding.ItemFinancialsRepairBinding
import com.google.firebase.firestore.DocumentSnapshot

class ShopFinancialsFragment : Fragment() {

    private var _binding: FragmentShopFinancialsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ShopViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopFinancialsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbarMenu(binding.menuBtn)

        binding.financialsRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        viewModel.shopProfile.observe(viewLifecycleOwner) { profile ->
            profile?.shopName?.let { binding.tvShopSubtitle.text = it }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }

        viewModel.allRepairs.observe(viewLifecycleOwner) { repairs ->
            if (repairs.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.financialsRecyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.financialsRecyclerView.visibility = View.VISIBLE
                binding.financialsRecyclerView.adapter = FinancialsAdapter(repairs)
                updateSummaryTiles(repairs)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadAllRepairs()
        viewModel.loadShopProfile()
    }

    private fun updateSummaryTiles(repairs: List<DocumentSnapshot>) {
        var totalRevenue = 0.0
        var totalCost    = 0.0

        repairs.forEach { doc ->
            val charged = doc.getDouble("chargedAmount") ?: return@forEach
            @Suppress("UNCHECKED_CAST")
            val partsList = doc.get("parts") as? List<Map<*, *>> ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val laborList = doc.get("laborEntries") as? List<Map<*, *>> ?: emptyList()

            val partsCost = partsList.sumOf {
                val qty  = (it["quantity"] as? Long)?.toDouble() ?: 1.0
                val unit = (it["unitCost"] as? Double) ?: ((it["unitCost"] as? Long)?.toDouble() ?: 0.0)
                qty * unit
            }
            val laborCost = laborList.sumOf {
                val hrs  = (it["hours"] as? Double)    ?: ((it["hours"] as? Long)?.toDouble()    ?: 0.0)
                val rate = (it["hourlyRate"] as? Double) ?: ((it["hourlyRate"] as? Long)?.toDouble() ?: 0.0)
                hrs * rate
            }
            totalRevenue += charged
            totalCost    += partsCost + laborCost
        }

        val totalProfit = totalRevenue - totalCost
        binding.tvTotalRevenue.text = "€${String.format("%.0f", totalRevenue)}"
        binding.tvTotalCost.text    = "€${String.format("%.0f", totalCost)}"
        binding.tvTotalProfit.text  = "${if (totalProfit >= 0) "+" else ""}€${String.format("%.0f", totalProfit)}"
        binding.tvTotalProfit.setTextColor(
            ContextCompat.getColor(requireContext(), if (totalProfit >= 0) R.color.green else R.color.status_triage)
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ────────────────────────────────────────────────
    // Adapter
    // ────────────────────────────────────────────────

    private inner class FinancialsAdapter(private val repairs: List<DocumentSnapshot>) :
        RecyclerView.Adapter<FinancialsAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemFinancialsRepairBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(repairs[position])
        override fun getItemCount() = repairs.size

        inner class VH(private val b: ItemFinancialsRepairBinding) : RecyclerView.ViewHolder(b.root) {

            fun bind(doc: DocumentSnapshot) {
                val repairId   = doc.id
                val clientId   = doc.getString("clientId")   ?: ""
                val clientName = doc.getString("clientName") ?: "Client"
                val carModel   = doc.getString("carModel")   ?: "Vehicle"
                val problem    = doc.getString("problem")    ?: "Repair"

                b.finClientName.text = clientName
                b.finCarModel.text   = carModel
                b.finProblem.text    = problem

                if (clientId.isNotEmpty()) {
                    FirebaseRepository.getUserDetails(clientId) { user ->
                        user?.let { b.finClientName.text = it.name }
                    }
                }

                @Suppress("UNCHECKED_CAST")
                val partsList = doc.get("parts") as? List<Map<*, *>> ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                val laborList = doc.get("laborEntries") as? List<Map<*, *>> ?: emptyList()
                val charged   = doc.getDouble("chargedAmount")

                if (charged != null) {
                    val partsCost = partsList.sumOf {
                        val qty  = (it["quantity"] as? Long)?.toDouble() ?: 1.0
                        val unit = (it["unitCost"] as? Double) ?: ((it["unitCost"] as? Long)?.toDouble() ?: 0.0)
                        qty * unit
                    }
                    val laborCost = laborList.sumOf {
                        val hrs  = (it["hours"] as? Double)    ?: ((it["hours"] as? Long)?.toDouble()    ?: 0.0)
                        val rate = (it["hourlyRate"] as? Double) ?: ((it["hourlyRate"] as? Long)?.toDouble() ?: 0.0)
                        hrs * rate
                    }
                    val profit = charged - partsCost - laborCost

                    b.finCharged.text = "Charged: €${String.format("%.2f", charged)}"
                    b.finCost.text    = "Cost: €${String.format("%.2f", partsCost + laborCost)}"
                    b.finCostRow.visibility = View.VISIBLE

                    val sign = if (profit >= 0) "+" else ""
                    b.finProfitBadge.text = "$sign€${String.format("%.2f", profit)}"

                    val (bgRes, txtRes) = when {
                        profit > 0  -> Pair(R.color.status_ready_bg,     R.color.status_ready)
                        profit < 0  -> Pair(R.color.status_triage_bg,    R.color.status_triage)
                        else        -> Pair(R.color.status_picked_up_bg, R.color.status_picked_up)
                    }
                    val bg = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 999f
                        setColor(ContextCompat.getColor(requireContext(), bgRes))
                    }
                    b.finProfitBadge.background = bg
                    b.finProfitBadge.setTextColor(ContextCompat.getColor(requireContext(), txtRes))
                } else {
                    b.finProfitBadge.text = "Not set"
                    b.finProfitBadge.background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_badge_gray)
                    b.finProfitBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
                    b.finCostRow.visibility = View.GONE
                }

                b.finBtnEdit.setOnClickListener {
                    val resolvedName = b.finClientName.text.toString()
                    val action = ShopFinancialsFragmentDirections
                        .actionShopFinancialsFragmentToRepairFinancialsFragment(
                            repairId = repairId,
                            clientName = resolvedName,
                            carModel = carModel
                        )
                    findNavController().navigate(action)
                }
            }
        }
    }
}
