package com.autocare.ui.client

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.common.Utility
import com.autocare.data.models.MaintenanceRecord
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentMaintenanceLogBinding
import com.autocare.databinding.ItemMaintenanceBinding
import java.io.File

class MaintenanceLogFragment : Fragment() {

    private var _binding: FragmentMaintenanceLogBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()
    private val args: MaintenanceLogFragmentArgs by navArgs()

    private var tempCameraUri: Uri? = null

    // Register Gallery Intent Picker
    private val selectReceiptLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            processReceipt(it)
        }
    }

    // Register Camera Intent Capture
    private val captureReceiptLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) {
            tempCameraUri?.let {
                processReceipt(it)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMaintenanceLogBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val carId = args.carId
        binding.maintenanceRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        binding.backBtn.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.scanBtn.setOnClickListener {
            showReceiptPickerOptions()
        }

        viewModel.logs.observe(viewLifecycleOwner) { logList ->
            if (logList.isEmpty()) {
                binding.emptyText.visibility = View.VISIBLE
                binding.maintenanceRecyclerView.visibility = View.GONE
            } else {
                binding.emptyText.visibility = View.GONE
                binding.maintenanceRecyclerView.visibility = View.VISIBLE
                binding.maintenanceRecyclerView.adapter = MaintenanceAdapter(logList)
            }
            // Update stats dynamically
            val totalSpent = logList.filter { !it.problem.startsWith("AI Scan Failed") }
                .sumOf { it.cost }
            val recordCount = logList.filter { !it.problem.startsWith("AI Scan Failed") }.size
            binding.tvTotalSpent.text = "€${String.format("%.0f", totalSpent)}"
            binding.tvRecordCount.text = recordCount.toString()
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.aiScanOverlay.visibility = if (isLoading) View.VISIBLE else View.GONE
        }

        viewModel.loadLogs(carId)
    }

    private fun showReceiptPickerOptions() {
        val options = arrayOf("Capture Receipt Photo", "Choose Receipt from Gallery", "Cancel")
        val builder = android.app.AlertDialog.Builder(requireContext())
        builder.setTitle("Upload Repair Invoice")
        builder.setItems(options) { dialog, item ->
            when {
                options[item] == "Capture Receipt Photo" -> {
                    val cameraFile = File(requireContext().cacheDir, "temp_receipt_image.jpg")
                    tempCameraUri = FileProvider.getUriForFile(
                        requireContext(),
                        "${requireContext().packageName}.fileprovider",
                        cameraFile
                    )
                    captureReceiptLauncher.launch(tempCameraUri!!)
                }
                options[item] == "Choose Receipt from Gallery" -> {
                    selectReceiptLauncher.launch("image/*")
                }
                else -> dialog.dismiss()
            }
        }
        builder.show()
    }

    private fun processReceipt(uri: Uri) {
        val carId = args.carId
        viewModel.scanReceiptAndAddLog(requireContext(), carId, uri) { _, message ->
            Utility.showToast(requireContext(), message)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // --- Recycler View Adapter & ViewHolder for Maintenance Log ---

    private inner class MaintenanceAdapter(private val logsList: List<MaintenanceRecord>) :
        RecyclerView.Adapter<MaintenanceAdapter.MaintenanceViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MaintenanceViewHolder {
            val binding = ItemMaintenanceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return MaintenanceViewHolder(binding)
        }

        override fun onBindViewHolder(holder: MaintenanceViewHolder, position: Int) {
            val record = logsList[position]
            holder.bind(record)
        }

        override fun getItemCount(): Int = logsList.size

        inner class MaintenanceViewHolder(private val itemBinding: ItemMaintenanceBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(record: MaintenanceRecord) {
                itemBinding.problemTitle.text = record.problem
                itemBinding.shopName.text = "Shop: ${record.shopName}"
                itemBinding.recordDate.text = "Date: " + Utility.formatDate(record.date)
                itemBinding.costText.text = String.format("€%.2f", record.cost)

                // Show delete button only for failed AI scan entries
                val isFailed = record.problem.startsWith("AI Scan Failed")
                itemBinding.btnDeleteLog.visibility = if (isFailed) View.VISIBLE else View.GONE
                itemBinding.btnDeleteLog.setOnClickListener {
                    FirebaseRepository.deleteMaintenanceRecord(record.id)
                        .addOnSuccessListener {
                            viewModel.loadLogs(args.carId)
                        }
                        .addOnFailureListener {
                            Utility.showToast(requireContext(), "Erro ao apagar registo")
                        }
                }
            }
        }
    }
}
