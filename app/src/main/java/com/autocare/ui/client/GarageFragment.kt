package com.autocare.ui.client

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.R
import com.autocare.common.*
import com.autocare.data.models.Car
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentGarageBinding
import com.autocare.databinding.ItemCarBinding
import com.autocare.ui.RoleSelectionActivity

class GarageFragment : Fragment() {

    private var _binding: FragmentGarageBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGarageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.carsRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        
        binding.addCarFab.setOnClickListener {
            val action = GarageFragmentDirections.actionGarageFragmentToCarProfileFragment("")
            findNavController().navigate(action)
        }

        setupToolbarMenu(binding.menuBtn)

        viewModel.cars.observe(viewLifecycleOwner) { carList ->
            // Update stats from real data
            val alertCount = carList.count { viewModel.checkTireAlert(it) || viewModel.checkRevisionAlert(it) }
            binding.tvStatCars.text     = carList.size.toString()
            binding.tvStatAlerts.text   = alertCount.toString()

            if (carList.isEmpty()) {
                binding.emptyText.visibility = View.VISIBLE
                binding.carsRecyclerView.visibility = View.GONE
                binding.tvStatServices.text = "0"
            } else {
                binding.emptyText.visibility = View.GONE
                binding.carsRecyclerView.visibility = View.VISIBLE
                binding.carsRecyclerView.adapter = CarAdapter(carList)
                // Services = total maintenance records across all cars (loaded async per car)
                var totalServices = 0
                var pending = carList.size
                carList.forEach { car ->
                    com.autocare.data.repository.FirebaseRepository.getMaintenanceRecords(car.id) { records ->
                        totalServices += records.size
                        pending--
                        if (pending == 0) {
                            binding.tvStatServices.text = totalServices.toString()
                        }
                    }
                }
            }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadCars()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // --- RecyclerView Adapter & ViewHolder for Cars ---

    private inner class CarAdapter(private val carsList: List<Car>) :
        RecyclerView.Adapter<CarAdapter.CarViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CarViewHolder {
            val binding = ItemCarBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return CarViewHolder(binding)
        }

        override fun onBindViewHolder(holder: CarViewHolder, position: Int) {
            val car = carsList[position]
            holder.bind(car)
        }

        override fun getItemCount(): Int = carsList.size

        inner class CarViewHolder(private val itemBinding: ItemCarBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(car: Car) {
                itemBinding.carName.text = "${car.make} ${car.model}".trim()
                itemBinding.carYearMileage.text = "${car.year} • ${car.mileage} km"

                // Fetch warning alerts from ViewModel logic
                val tiresAlert = viewModel.checkTireAlert(car)
                val revisionAlert = viewModel.checkRevisionAlert(car)

                itemBinding.badgeTires.visibility = if (tiresAlert) View.VISIBLE else View.GONE
                itemBinding.badgeRevision.visibility = if (revisionAlert) View.VISIBLE else View.GONE

                // Tap badge → go to Find Shops with car + issue pre-filled
                itemBinding.badgeTires.setOnClickListener {
                    viewModel.pendingSearchCar = "${car.make} ${car.model}"
                    viewModel.pendingSearchIssue = "Troca de pneus"
                    val bottomNav = activity?.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottom_nav_client)
                    bottomNav?.selectedItemId = R.id.recommendationsFragment
                }
                itemBinding.badgeRevision.setOnClickListener {
                    viewModel.pendingSearchCar = "${car.make} ${car.model}"
                    viewModel.pendingSearchIssue = "Revisão geral"
                    val bottomNav = activity?.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottom_nav_client)
                    bottomNav?.selectedItemId = R.id.recommendationsFragment
                }

                // Load car image (stored as Base64 in Firestore)
                if (car.imageURL.startsWith("data:image/jpeg;base64,")) {
                    try {
                        val base64 = car.imageURL.removePrefix("data:image/jpeg;base64,")
                        val bytes = Base64.decode(base64, Base64.NO_WRAP)
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        itemBinding.carImage.setImageBitmap(bitmap)
                    } catch (e: Exception) {
                        e.printStackTrace()
                        itemBinding.carImage.setImageResource(R.drawable.app_logo_icon)
                    }
                } else {
                    itemBinding.carImage.setImageResource(R.drawable.app_logo_icon)
                }

                itemBinding.btnEdit.setOnClickListener {
                    val action = GarageFragmentDirections.actionGarageFragmentToCarProfileFragment(car.id)
                    findNavController().navigate(action)
                }

                itemBinding.btnLogs.setOnClickListener {
                    val action = GarageFragmentDirections.actionGarageFragmentToMaintenanceLogFragment(car.id)
                    findNavController().navigate(action)
                }

                itemBinding.btnTrack.setOnClickListener {
                    viewModel.selectedCarIdForTracking = car.id
                    val bottomNav = activity?.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottom_nav_client)
                    bottomNav?.selectedItemId = R.id.repairTrackingFragment
                }

                itemBinding.btnAi.setOnClickListener {
                    val action = GarageFragmentDirections.actionGarageFragmentToCarAiChatFragment(car.id)
                    findNavController().navigate(action)
                }

                itemBinding.btnDeleteCar.setOnClickListener {
                    val carLabel = "${car.make} ${car.model}"
                    androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("Apagar Carro")
                        .setMessage("Tens a certeza que queres apagar $carLabel?\n\nEsta ação não pode ser desfeita.")
                        .setPositiveButton("Apagar") { _, _ ->
                            viewModel.deleteCar(car.id) { success ->
                                if (!success) {
                                    com.autocare.common.Utility.showToast(requireContext(), "Erro ao apagar o carro.")
                                }
                            }
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                }
            }
        }
    }
}
