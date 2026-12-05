package com.autocare.ui.shop

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.appcompat.app.AlertDialog
import com.autocare.R
import com.autocare.common.Utility
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentShopRepairUpdaterBinding

class ShopRepairUpdaterFragment : Fragment() {

    private var _binding: FragmentShopRepairUpdaterBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ShopViewModel by activityViewModels()
    private val args: ShopRepairUpdaterFragmentArgs by navArgs()

    private var activeRepairId: String = ""
    private var currentRepairStatus: String = ""
    private var resolvedClientName: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopRepairUpdaterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val carId = args.carId
        resolvedClientName = args.clientName
        val carModel = args.carModel

        binding.clientNameText.text = resolvedClientName
        binding.carInfoText.text = carModel
        
        binding.backBtn.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.updateBtn.setOnClickListener {
            performStatusUpdate(carId, resolvedClientName, carModel)
        }

        // Fetch current active repair status if it exists in Firestore
        binding.progressBar.visibility = View.VISIBLE
        FirebaseRepository.getRepairTrackingForCar(carId) { doc ->
            binding.progressBar.visibility = View.GONE
            if (doc != null && doc.exists()) {
                activeRepairId = doc.id
                currentRepairStatus = doc.getString("status")?.uppercase() ?: "TRIAGE"
                val problem = doc.getString("problem") ?: ""
                // Combine car model + problem into subtitle
                binding.carInfoText.text = if (problem.isNotEmpty()) "$carModel · $problem" else carModel
                preselectStatusRadioButton(currentRepairStatus)

                // Show Picked Up option only when car is already READY
                binding.radioPickedUp.visibility =
                    if (currentRepairStatus == "READY") View.VISIBLE else View.GONE

                val clientId = doc.getString("clientId") ?: ""
                if (clientId.isNotEmpty()) {
                    FirebaseRepository.getUserDetails(clientId) { clientUser ->
                        clientUser?.let {
                            resolvedClientName = it.name
                            binding.clientNameText.text = it.name
                        }
                    }
                }
            } else {
                binding.problemText.text = "Problem: Logged via Receipt"
                preselectStatusRadioButton("TRIAGE")

                // Look up ownerId from Car since no repair exists yet
                FirebaseRepository.getCar(carId) { car ->
                    car?.ownerId?.let { clientId ->
                        FirebaseRepository.getUserDetails(clientId) { clientUser ->
                            clientUser?.let {
                                resolvedClientName = it.name
                                binding.clientNameText.text = "Client: $resolvedClientName"
                            }
                        }
                    }
                }
            }
        }
    }

    private fun preselectStatusRadioButton(status: String) {
        val checkedId = when (status.uppercase()) {
            "TRIAGE" -> R.id.radio_triage
            "PARTS" -> R.id.radio_parts
            "REPAIR" -> R.id.radio_repair
            "READY" -> R.id.radio_ready
            "PICKED_UP" -> R.id.radio_picked_up
            else -> R.id.radio_triage
        }
        binding.statusRadioGroup.check(checkedId)
    }

    private fun performStatusUpdate(carId: String, clientName: String, carModel: String) {
        val selectedStatus = when (binding.statusRadioGroup.checkedRadioButtonId) {
            R.id.radio_triage -> "TRIAGE"
            R.id.radio_parts -> "PARTS"
            R.id.radio_repair -> "REPAIR"
            R.id.radio_ready -> "READY"
            R.id.radio_picked_up -> "PICKED_UP"
            else -> "TRIAGE"
        }

        if (activeRepairId.isNotEmpty()) {
            // PICKED_UP só é permitido se o estado actual for READY
            if (selectedStatus == "PICKED_UP" && currentRepairStatus != "READY") {
                AlertDialog.Builder(requireContext())
                    .setTitle("Ação não permitida")
                    .setMessage("O carro só pode ser marcado como Levantado depois de estar no estado Pronto para Levantamento.")
                    .setPositiveButton("OK", null)
                    .show()
                return
            }

            if (selectedStatus == "READY") {
                // Fetch fresh from server to get the latest chargedAmount
                binding.progressBar.visibility = View.VISIBLE
                FirebaseRepository.getRepair(activeRepairId) { doc ->
                    binding.progressBar.visibility = View.GONE
                    val charged = doc?.getDouble("chargedAmount") ?: 0.0
                    if (charged <= 0.0) {
                        AlertDialog.Builder(requireContext())
                            .setTitle("⚠️ Preço Final em Falta")
                            .setMessage(
                                "Tens de definir o preço final cobrado ao cliente antes de marcar como Pronto para Levantamento.\n\n" +
                                "Vai ao separador Financials e define o valor total cobrado."
                            )
                            .setPositiveButton("OK", null)
                            .show()
                    } else {
                        AlertDialog.Builder(requireContext())
                            .setTitle("Confirmar: Pronto para Levantamento")
                            .setMessage(
                                "Será enviado um recibo ao cliente com o total de €${String.format("%.2f", charged)}.\n\nTens a certeza?"
                            )
                            .setPositiveButton("Confirmar") { _, _ ->
                                doUpdateStatus(selectedStatus)
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
            } else {
                doUpdateStatus(selectedStatus)
            }
        } else {
            // No active repair yet — create one
            val shopId = FirebaseRepository.currentUser?.uid ?: ""
            val shopName = viewModel.shopProfile.value?.shopName ?: "Mechanic Shop"
            
            // Resolve client ID from car details
            FirebaseRepository.getCar(carId) { car ->
                val clientId = car?.ownerId ?: ""
                val repairData = mapOf(
                    "carId" to carId,
                    "clientId" to clientId,
                    "clientName" to clientName,
                    "carModel" to carModel,
                    "problem" to "Mechanical Scan Diagnostics",
                    "status" to selectedStatus,
                    "shopId" to shopId,
                    "shopName" to shopName,
                    "timestamp" to System.currentTimeMillis()
                )

                binding.progressBar.visibility = View.VISIBLE
                FirebaseRepository.createActiveRepair(repairData).addOnCompleteListener { task ->
                    binding.progressBar.visibility = View.GONE
                    if (task.isSuccessful) {
                        Utility.showToast(requireContext(), "Active repair initialized!")
                        findNavController().navigateUp()
                    } else {
                        Utility.showToast(requireContext(), "Failed to initialize tracking.")
                    }
                }
            }
        }
    }

    private fun doUpdateStatus(selectedStatus: String) {
        viewModel.updateRepairStatus(
            repairId = activeRepairId,
            newStatus = selectedStatus,
            onComplete = { success ->
                if (success) {
                    Utility.showToast(requireContext(), "Estado atualizado com sucesso!")
                    findNavController().navigateUp()
                } else {
                    Utility.showToast(requireContext(), "Erro ao atualizar estado.")
                }
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
