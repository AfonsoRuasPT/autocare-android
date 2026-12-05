package com.autocare.ui.shop

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.R
import com.autocare.common.setupToolbarMenu
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentShopHistoryBinding
import com.autocare.databinding.ItemShopHistoryBinding
import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ShopHistoryFragment : Fragment() {

    private var _binding: FragmentShopHistoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ShopViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbarMenu(binding.menuBtn)

        binding.historyRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        viewModel.shopProfile.observe(viewLifecycleOwner) { profile ->
            profile?.shopName?.let { binding.tvShopSubtitle.text = it }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }

        viewModel.repairHistory.observe(viewLifecycleOwner) { historyList ->
            if (historyList.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.historyRecyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.historyRecyclerView.visibility = View.VISIBLE
                binding.historyRecyclerView.adapter = HistoryAdapter(historyList)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadRepairHistory()
        viewModel.loadShopProfile()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ────────────────────────────────────────────────
    // Adapter
    // ────────────────────────────────────────────────

    private inner class HistoryAdapter(private val historyList: List<DocumentSnapshot>) :
        RecyclerView.Adapter<HistoryAdapter.HistoryVH>() {

        private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryVH {
            val b = ItemShopHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return HistoryVH(b)
        }

        override fun onBindViewHolder(holder: HistoryVH, position: Int) =
            holder.bind(historyList[position])

        override fun getItemCount() = historyList.size

        inner class HistoryVH(private val b: ItemShopHistoryBinding) :
            RecyclerView.ViewHolder(b.root) {

            fun bind(doc: DocumentSnapshot) {
                val clientId   = doc.getString("clientId")   ?: ""
                val clientName = doc.getString("clientName") ?: "Client"
                val carModel   = doc.getString("carModel")   ?: "Vehicle"
                val problem    = doc.getString("problem")    ?: "Repair"
                val entryTs    = doc.getLong("timestamp")    ?: 0L
                val pickupTs   = doc.getLong("pickedUpAt")   ?: doc.getLong("updatedAt") ?: 0L

                b.historyClientName.text = clientName
                b.historyCarInfo.text    = carModel
                b.historyProblem.text    = problem
                b.historyEntryDate.text  = if (entryTs > 0) dateFormat.format(Date(entryTs)) else "—"
                b.historyPickupDate.text = if (pickupTs > 0) dateFormat.format(Date(pickupTs)) else "—"

                if (clientId.isNotEmpty()) {
                    FirebaseRepository.getUserDetails(clientId) { user ->
                        user?.let { b.historyClientName.text = it.name }
                    }
                }

                // ── Parts ─────────────────────────────────────────
                @Suppress("UNCHECKED_CAST")
                val partsList = doc.get("parts") as? List<Map<*, *>> ?: emptyList()
                if (partsList.isNotEmpty()) {
                    b.partsSection.visibility = View.VISIBLE
                    b.partsContainer.removeAllViews()
                    var partsTotal = 0.0
                    partsList.forEach { part ->
                        val name  = part["name"]     as? String ?: "Part"
                        val qty   = (part["quantity"] as? Long)?.toInt() ?: 1
                        val unit  = (part["unitCost"] as? Double) ?: ((part["unitCost"] as? Long)?.toDouble() ?: 0.0)
                        val total = qty * unit
                        partsTotal += total
                        b.partsContainer.addView(makeDetailRow("• $name × $qty", "€${String.format("%.2f", total)}"))
                    }
                    b.partsSubtotal.text = "€${String.format("%.2f", partsTotal)}"
                } else {
                    b.partsSection.visibility = View.GONE
                }

                // ── Labor ─────────────────────────────────────────
                @Suppress("UNCHECKED_CAST")
                val laborList = doc.get("laborEntries") as? List<Map<*, *>> ?: emptyList()
                if (laborList.isNotEmpty()) {
                    b.laborSection.visibility = View.VISIBLE
                    b.laborContainer.removeAllViews()
                    var laborTotal = 0.0
                    laborList.forEach { entry ->
                        val mechanic = entry["mechanicName"] as? String ?: "Mechanic"
                        val hours    = (entry["hours"]      as? Double) ?: ((entry["hours"]      as? Long)?.toDouble() ?: 0.0)
                        val rate     = (entry["hourlyRate"] as? Double) ?: ((entry["hourlyRate"] as? Long)?.toDouble() ?: 0.0)
                        val total    = hours * rate
                        laborTotal  += total
                        b.laborContainer.addView(
                            makeDetailRow(
                                "• $mechanic  ${String.format("%.1f", hours)}h @ €${String.format("%.2f", rate)}/h",
                                "€${String.format("%.2f", total)}"
                            )
                        )
                    }
                    b.laborSubtotal.text = "€${String.format("%.2f", laborTotal)}"
                } else {
                    b.laborSection.visibility = View.GONE
                }

                // ── Total charged ──────────────────────────────────
                val charged = doc.getDouble("chargedAmount")
                if (charged != null && charged > 0) {
                    b.totalSection.visibility = View.VISIBLE
                    b.historyTotalCharged.text = "€${String.format("%.2f", charged)}"
                } else {
                    b.totalSection.visibility = View.GONE
                }

                // ── Chat button ────────────────────────────────────
                b.historyBtnChat.setOnClickListener {
                    val shopId = FirebaseRepository.currentUser?.uid ?: ""
                    FirebaseRepository.getOrCreateChat(listOf(shopId, clientId)) { chatId ->
                        val resolvedName = b.historyClientName.text.toString()
                        val action = ShopHistoryFragmentDirections
                            .actionShopHistoryFragmentToShopChatFragment(
                                chatId       = chatId,
                                otherUserId  = clientId,
                                otherUserName = resolvedName
                            )
                        findNavController().navigate(action)
                    }
                }
            }

            /** Creates a horizontal row: label on left, value on right */
            private fun makeDetailRow(label: String, value: String): LinearLayout {
                val ctx = requireContext()
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.bottomMargin = (3 * ctx.resources.displayMetrics.density).toInt()
                    layoutParams = lp
                }

                val tvLabel = TextView(ctx).apply {
                    text = label
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val tvValue = TextView(ctx).apply {
                    text = value
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }

                row.addView(tvLabel)
                row.addView(tvValue)
                return row
            }
        }
    }
}
