package com.autocare.ui.client

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.autocare.R
import com.autocare.databinding.FragmentRepairTrackingBinding
import com.autocare.common.*
import com.autocare.data.repository.FirebaseRepository
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.firebase.firestore.DocumentSnapshot

class RepairTrackingFragment : Fragment() {

    private var _binding: FragmentRepairTrackingBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()
    private val args: RepairTrackingFragmentArgs by navArgs()

    private var currentShopId: String = ""
    private var currentShopName: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRepairTrackingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbarMenu(binding.menuBtn)

        // Initialise all indicators to pending state on first render
        initTimeline()

        val currentUid = FirebaseRepository.currentUser?.uid ?: ""
        if (currentUid.isNotEmpty()) {
            viewModel.loadAllActiveRepairTrackingForClient(currentUid)
        } else {
            showEmptyState()
        }

        viewModel.activeRepairsList.observe(viewLifecycleOwner) { repairsList ->
            if (repairsList.isEmpty()) {
                binding.vehicleSelectorLayout.visibility = View.GONE
                showEmptyState()
            } else {
                binding.emptyText.visibility = View.GONE
                binding.trackingContent.visibility = View.VISIBLE

                if (repairsList.size > 1) {
                    binding.vehicleSelectorLayout.visibility = View.VISIBLE
                    val carNames = repairsList.map { doc ->
                        val car = doc.getString("carModel") ?: "Vehicle"
                        val prob = doc.getString("problem")?.take(30) ?: ""
                        if (prob.isNotEmpty()) "$car — $prob" else car
                    }
                    val spinnerAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, carNames)
                    spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    binding.vehicleSpinner.adapter = spinnerAdapter

                    val targetCarId = if (args.carId.isNotEmpty()) args.carId else viewModel.selectedCarIdForTracking
                    val selectedIndex = repairsList.indexOfFirst { (it.getString("carId") ?: "") == targetCarId }

                    if (selectedIndex >= 0) {
                        binding.vehicleSpinner.setSelection(selectedIndex)
                        displayRepairDetails(repairsList[selectedIndex])
                    } else {
                        binding.vehicleSpinner.setSelection(0)
                        displayRepairDetails(repairsList[0])
                    }

                    binding.vehicleSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                            if (position >= 0 && position < repairsList.size) {
                                val selectedDoc = repairsList[position]
                                viewModel.selectedCarIdForTracking = selectedDoc.getString("carId") ?: ""
                                displayRepairDetails(selectedDoc)
                            }
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) {}
                    }
                } else {
                    binding.vehicleSelectorLayout.visibility = View.GONE
                    val selectedDoc = repairsList[0]
                    viewModel.selectedCarIdForTracking = selectedDoc.getString("carId") ?: ""
                    displayRepairDetails(selectedDoc)
                }
            }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }
    }

    private fun showEmptyState() {
        binding.emptyText.visibility = View.VISIBLE
        binding.trackingContent.visibility = View.GONE
    }

    private fun displayRepairDetails(doc: DocumentSnapshot) {
        val shopName  = doc.getString("shopName") ?: "Shop"
        val carModel  = doc.getString("carModel") ?: "Vehicle"
        val problem   = doc.getString("problem")  ?: "General Repair"
        val status    = doc.getString("status")   ?: "TRIAGE"
        val price     = doc.getDouble("price")

        currentShopId   = doc.getString("shopId") ?: ""
        currentShopName = shopName

        // Chat button
        binding.btnChatMechanic.setOnClickListener {
            if (currentShopId.isEmpty()) return@setOnClickListener
            val clientId = FirebaseRepository.currentUser?.uid ?: return@setOnClickListener
            binding.progressBar.visibility = View.VISIBLE
            FirebaseRepository.getOrCreateChat(listOf(clientId, currentShopId)) { chatId ->
                binding.progressBar.visibility = View.GONE
                val bundle = android.os.Bundle().apply {
                    putString("chatId", chatId)
                    putString("otherUserId", currentShopId)
                    putString("otherUserName", currentShopName)
                }
                findNavController().navigate(
                    R.id.action_repairTrackingFragment_to_chatMessageFragment,
                    bundle
                )
            }
        }

        // Car info card
        binding.carInfoText.text  = carModel
        binding.shopInfoText.text = shopName
        binding.problemInfoText.text = problem

        // Load car photo
        val carId = doc.getString("carId") ?: ""
        if (carId.isNotEmpty()) {
            FirebaseRepository.getCar(carId) { car ->
                if (!isAdded) return@getCar
                val imageURL = car?.imageURL ?: ""
                if (imageURL.startsWith("data:image/jpeg;base64,")) {
                    try {
                        val bytes = Base64.decode(
                            imageURL.removePrefix("data:image/jpeg;base64,"), Base64.NO_WRAP
                        )
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        binding.imgCar.setImageBitmap(bmp)
                    } catch (e: Exception) {
                        e.printStackTrace()
                        binding.imgCar.setImageResource(R.drawable.app_logo_icon)
                    }
                } else {
                    binding.imgCar.setImageResource(R.drawable.app_logo_icon)
                }
            }
        }

        // Proposal card vs timeline
        if (status.uppercase() == "PROPOSAL_PENDING") {
            binding.proposalCard.visibility = View.VISIBLE
            binding.tvProposalDesc.text   = problem
            binding.tvProposalAmount.text = if (price != null && price > 0)
                "€${String.format("%.0f", price)}" else "—"

            val repairId = doc.id
            val shopId   = doc.getString("shopId") ?: ""

            binding.btnAcceptProposal.setOnClickListener {
                binding.progressBar.visibility = View.VISIBLE
                FirebaseRepository.updateRepairStatus(repairId, "TRIAGE")
                    .addOnCompleteListener { task ->
                        binding.progressBar.visibility = View.GONE
                        if (task.isSuccessful) {
                            Utility.showToast(requireContext(), "Proposal accepted! Tracking started.")
                            FirebaseRepository.getOrCreateChat(listOf(FirebaseRepository.currentUser?.uid ?: "", shopId)) { chatRoomId ->
                                val msg = com.autocare.data.models.Message(
                                    senderId  = FirebaseRepository.currentUser?.uid ?: "",
                                    text      = "✅ I've accepted the repair proposal for my $carModel ($problem)!",
                                    timestamp = System.currentTimeMillis()
                                )
                                FirebaseRepository.sendMessage(chatRoomId, msg)
                            }
                            viewModel.loadAllActiveRepairTrackingForClient(FirebaseRepository.currentUser?.uid ?: "")
                        } else {
                            Utility.showToast(requireContext(), "Failed to accept proposal.")
                        }
                    }
            }

            binding.btnDeclineProposal.setOnClickListener {
                binding.progressBar.visibility = View.VISIBLE
                FirebaseRepository.deleteRepair(repairId)
                    .addOnCompleteListener { task ->
                        binding.progressBar.visibility = View.GONE
                        if (task.isSuccessful) {
                            Utility.showToast(requireContext(), "Proposal declined.")
                            FirebaseRepository.getOrCreateChat(listOf(FirebaseRepository.currentUser?.uid ?: "", shopId)) { chatRoomId ->
                                val msg = com.autocare.data.models.Message(
                                    senderId  = FirebaseRepository.currentUser?.uid ?: "",
                                    text      = "❌ I've declined the repair proposal for my $carModel ($problem).",
                                    timestamp = System.currentTimeMillis()
                                )
                                FirebaseRepository.sendMessage(chatRoomId, msg)
                            }
                            viewModel.loadAllActiveRepairTrackingForClient(FirebaseRepository.currentUser?.uid ?: "")
                        } else {
                            Utility.showToast(requireContext(), "Failed to decline proposal.")
                        }
                    }
            }
        } else {
            binding.proposalCard.visibility = View.GONE
            updateTimelineProgress(status)
        }
    }

    // ── Timeline helpers ──────────────────────────────────────────────────────

    /** Paint all steps grey on first render so there's no flicker. */
    private fun initTimeline() {
        val grey = ContextCompat.getColor(requireContext(), R.color.divider)
        listOf(binding.indicatorTriage, binding.indicatorParts,
               binding.indicatorRepair, binding.indicatorReady).forEach { setStepPending(it) }
        listOf(binding.lineTriage, binding.lineParts, binding.lineRepair).forEach { it.setBackgroundColor(grey) }
    }

    private fun updateTimelineProgress(status: String) {
        val ctx         = requireContext()
        val green       = ContextCompat.getColor(ctx, R.color.status_ready)
        val amber       = ContextCompat.getColor(ctx, R.color.status_triage)
        val blue        = ContextCompat.getColor(ctx, R.color.status_parts)
        val purple      = ContextCompat.getColor(ctx, R.color.status_repair)
        val grey        = ContextCompat.getColor(ctx, R.color.divider)
        val textGrey    = ContextCompat.getColor(ctx, R.color.text_secondary)
        val textPrimary = ContextCompat.getColor(ctx, R.color.text_primary)

        // Reset title colours
        binding.titleTriage.setTextColor(textPrimary)
        binding.titleParts.setTextColor(textPrimary)
        binding.titleRepair.setTextColor(textPrimary)
        binding.titleReady.setTextColor(textPrimary)

        // Reset subtitles
        binding.stepStatus1.text = getString(R.string.label_pending); binding.stepStatus1.setTextColor(textGrey)
        binding.stepStatus2.text = getString(R.string.label_pending); binding.stepStatus2.setTextColor(textGrey)
        binding.stepStatus3.text = getString(R.string.label_pending); binding.stepStatus3.setTextColor(textGrey)
        binding.stepStatus4.text = getString(R.string.label_pending); binding.stepStatus4.setTextColor(textGrey)

        // Reset all indicators to pending, lines to grey
        setStepPending(binding.indicatorTriage)
        setStepPending(binding.indicatorParts)
        setStepPending(binding.indicatorRepair)
        setStepPending(binding.indicatorReady)
        binding.lineTriage.setBackgroundColor(grey)
        binding.lineParts.setBackgroundColor(grey)
        binding.lineRepair.setBackgroundColor(grey)

        when (status.uppercase()) {
            "TRIAGE" -> {
                setStepActive(binding.indicatorTriage, amber)
                binding.titleTriage.setTextColor(amber)
                binding.stepStatus1.text = "Em diagnóstico..."
                binding.stepStatus1.setTextColor(amber)
            }
            "PARTS" -> {
                setStepDone(binding.indicatorTriage); binding.lineTriage.setBackgroundColor(green)
                binding.stepStatus1.text = getString(R.string.label_completed); binding.stepStatus1.setTextColor(green)

                setStepActive(binding.indicatorParts, blue)
                binding.titleParts.setTextColor(blue)
                binding.stepStatus2.text = "A aguardar peças..."
                binding.stepStatus2.setTextColor(blue)
            }
            "REPAIR" -> {
                setStepDone(binding.indicatorTriage); binding.lineTriage.setBackgroundColor(green)
                binding.stepStatus1.text = getString(R.string.label_completed); binding.stepStatus1.setTextColor(green)

                setStepDone(binding.indicatorParts); binding.lineParts.setBackgroundColor(green)
                binding.stepStatus2.text = getString(R.string.label_completed); binding.stepStatus2.setTextColor(green)

                setStepActive(binding.indicatorRepair, purple)
                binding.titleRepair.setTextColor(purple)
                binding.stepStatus3.text = "Em reparação..."
                binding.stepStatus3.setTextColor(purple)
            }
            "READY" -> {
                setStepDone(binding.indicatorTriage); binding.lineTriage.setBackgroundColor(green)
                binding.stepStatus1.text = getString(R.string.label_completed); binding.stepStatus1.setTextColor(green)

                setStepDone(binding.indicatorParts); binding.lineParts.setBackgroundColor(green)
                binding.stepStatus2.text = getString(R.string.label_completed); binding.stepStatus2.setTextColor(green)

                setStepDone(binding.indicatorRepair); binding.lineRepair.setBackgroundColor(green)
                binding.stepStatus3.text = getString(R.string.label_completed); binding.stepStatus3.setTextColor(green)

                setStepActive(binding.indicatorReady, green)
                binding.titleReady.setTextColor(green)
                binding.stepStatus4.text = "Pronto para levantamento!"
                binding.stepStatus4.setTextColor(green)
            }
        }
    }

    /** Solid coloured circle + white checkmark (completed step). */
    private fun setStepDone(indicator: ImageView) {
        val green = ContextCompat.getColor(requireContext(), R.color.status_ready)
        indicator.background = solidCircle(green)
        indicator.setImageResource(R.drawable.ic_check)
        indicator.imageTintList = ColorStateList.valueOf(Color.WHITE)
    }

    /** Solid coloured circle + white ring icon (active/current step). */
    private fun setStepActive(indicator: ImageView, color: Int) {
        indicator.background = solidCircle(color)
        indicator.setImageResource(R.drawable.ic_progress_ring)
        indicator.imageTintList = ColorStateList.valueOf(Color.WHITE)
    }

    /** Grey outline-only circle (pending step). */
    private fun setStepPending(indicator: ImageView) {
        val grey = ContextCompat.getColor(requireContext(), R.color.divider)
        indicator.background = outlineCircle(grey)
        indicator.setImageDrawable(null)
    }

    private fun solidCircle(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }

    private fun outlineCircle(strokeColor: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(dpToPx(2), strokeColor)
        }

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
