package com.autocare.ui.shop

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
import com.autocare.common.*
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentShopDashboardBinding
import com.autocare.databinding.ItemShopRepairBinding
import com.google.firebase.firestore.DocumentSnapshot

class ShopDashboardFragment : Fragment() {

    private var _binding: FragmentShopDashboardBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ShopViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.repairsRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        setupToolbarMenu(binding.menuBtn)

        // ── Stats ──
        viewModel.statActive.observe(viewLifecycleOwner) { binding.tvStatActive.text = it.toString() }
        viewModel.statReady.observe(viewLifecycleOwner)  { binding.tvStatReady.text  = it.toString() }
        viewModel.statToday.observe(viewLifecycleOwner)  { binding.tvStatToday.text  = it.toString() }

        // ── Active repairs ──
        viewModel.activeRepairs.observe(viewLifecycleOwner) { repairsList ->
            if (repairsList.isEmpty()) {
                binding.emptyRepairsText.text = "Sem reparações ativas"
                binding.emptyRepairsText.visibility = View.VISIBLE
                binding.repairsRecyclerView.visibility = View.GONE
            } else {
                binding.emptyRepairsText.visibility = View.GONE
                binding.repairsRecyclerView.visibility = View.VISIBLE
                binding.repairsRecyclerView.adapter = ShopRepairAdapter(repairsList)
            }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }

        viewModel.shopProfile.observe(viewLifecycleOwner) { profile ->
            profile?.shopName?.let { binding.tvShopSubtitle.text = it }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadActiveRepairs()
        viewModel.loadShopProfile()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ────────────────────────────────────────────────
    // Adapter — Active Repairs
    // ────────────────────────────────────────────────

    private inner class ShopRepairAdapter(private val repairsList: List<DocumentSnapshot>) :
        RecyclerView.Adapter<ShopRepairAdapter.RepairViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RepairViewHolder {
            val binding = ItemShopRepairBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return RepairViewHolder(binding)
        }

        override fun onBindViewHolder(holder: RepairViewHolder, position: Int) {
            holder.bind(repairsList[position])
        }

        override fun getItemCount(): Int = repairsList.size

        inner class RepairViewHolder(private val itemBinding: ItemShopRepairBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(doc: DocumentSnapshot) {
                val carId      = doc.getString("carId")      ?: ""
                val clientId   = doc.getString("clientId")   ?: ""
                val clientName = doc.getString("clientName") ?: "Client"
                val carModel   = doc.getString("carModel")   ?: "Vehicle"
                val problem    = doc.getString("problem")    ?: "Repair Job"
                val status     = doc.getString("status")     ?: "TRIAGE"
                val repairType = doc.getString("repairType")
                val price      = doc.getDouble("price")

                itemBinding.clientName.text = clientName
                itemBinding.carInfo.text = carModel

                if (clientId.isNotEmpty()) {
                    FirebaseRepository.getUserDetails(clientId) { clientUser ->
                        clientUser?.let { itemBinding.clientName.text = it.name }
                    }
                }

                val displayJob = StringBuilder("Job: $problem")
                if (!repairType.isNullOrEmpty()) displayJob.append(" ($repairType)")
                if (price != null && price > 0) displayJob.append(" | €${String.format("%.2f", price)}")
                itemBinding.problemText.text = displayJob.toString()

                val (label, textColorRes, bgColorRes) = when (status.uppercase()) {
                    "TRIAGE"    -> Triple("Triage",    R.color.status_triage,    R.color.status_triage_bg)
                    "PARTS"     -> Triple("Parts",     R.color.status_parts,     R.color.status_parts_bg)
                    "REPAIR"    -> Triple("In Repair", R.color.status_repair,    R.color.status_repair_bg)
                    "READY"     -> Triple("Ready",     R.color.status_ready,     R.color.status_ready_bg)
                    "PICKED_UP" -> Triple("Picked Up", R.color.status_picked_up, R.color.status_picked_up_bg)
                    else        -> Triple(status,      R.color.text_secondary,   R.color.status_picked_up_bg)
                }
                itemBinding.statusBadge.text = label
                itemBinding.statusBadge.setTextColor(ContextCompat.getColor(requireContext(), textColorRes))
                val pill = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 999f
                    setColor(ContextCompat.getColor(requireContext(), bgColorRes))
                }
                itemBinding.statusBadge.background = pill

                itemBinding.btnUpdate.setOnClickListener {
                    val resolvedName = itemBinding.clientName.text.toString()
                    val action = ShopDashboardFragmentDirections
                        .actionShopDashboardFragmentToShopRepairUpdaterFragment(
                            carId = carId,
                            clientName = resolvedName,
                            carModel = carModel
                        )
                    findNavController().navigate(action)
                }

                itemBinding.btnChat.setOnClickListener {
                    val shopId = FirebaseRepository.currentUser?.uid ?: ""
                    FirebaseRepository.getOrCreateChat(listOf(shopId, clientId)) { chatId ->
                        val resolvedName = itemBinding.clientName.text.toString()
                        val action = ShopDashboardFragmentDirections
                            .actionShopDashboardFragmentToShopChatFragment(
                                chatId = chatId,
                                otherUserId = clientId,
                                otherUserName = resolvedName
                            )
                        findNavController().navigate(action)
                    }
                }
            }
        }
    }
}
