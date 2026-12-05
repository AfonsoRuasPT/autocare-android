package com.autocare.ui.client

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.R
import com.autocare.common.*
import com.autocare.databinding.FragmentRecommendationsBinding
import com.autocare.databinding.ItemRecommendationBinding
import com.autocare.data.repository.FirebaseRepository
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions

class RecommendationsFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentRecommendationsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()

    private var googleMap: GoogleMap? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRecommendationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbarMenu(binding.menuBtn)

        // Initialize MapView
        binding.mapView.onCreate(savedInstanceState)
        binding.mapView.getMapAsync(this)

        binding.recommendationsRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        // Load car models to fill spinner; auto-load nearby shops on first open
        var nearbyLoaded = false
        viewModel.cars.observe(viewLifecycleOwner) { carsList ->
            val models = carsList.map { "${it.make} ${it.model}" }.distinct()
            if (models.isNotEmpty()) {
                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, models)
                binding.carModelSpinner.setAdapter(adapter)

                // Check for pending badge navigation (from tapping an alert in Garage)
                val pendingCar = viewModel.pendingSearchCar
                val pendingIssue = viewModel.pendingSearchIssue
                if (pendingCar.isNotEmpty()) {
                    // Pre-select the matching car (or fall back to first)
                    val match = models.firstOrNull { it.contains(pendingCar, ignoreCase = true) }
                        ?: models.first()
                    binding.carModelSpinner.setText(match, false)
                    if (pendingIssue.isNotEmpty()) {
                        binding.problemEditText.setText(pendingIssue)
                    }
                    // Auto-search and clear the pending state
                    viewModel.pendingSearchCar = ""
                    viewModel.pendingSearchIssue = ""
                    viewModel.searchRecommendations(match, pendingIssue)
                } else {
                    binding.carModelSpinner.setText(models.first(), false)
                }
            }
            if (!nearbyLoaded) {
                nearbyLoaded = true
                viewModel.loadNearbyShops()
            }
        }

        // Open dropdown when tapping the car selector field
        binding.carModelSpinner.setOnClickListener {
            binding.carModelSpinner.showDropDown()
        }

        binding.searchBtn.setOnClickListener {
            val selectedModel = binding.carModelSpinner.text.toString()
            val problem = binding.problemEditText.text.toString().trim()

            if (problem.isEmpty()) {
                Utility.showToast(requireContext(), "Please enter the problem description")
                return@setOnClickListener
            }

            viewModel.searchRecommendations(selectedModel, problem)
        }

        viewModel.recommendations.observe(viewLifecycleOwner) { recommendations ->
            val isDefaultLoad = recommendations.firstOrNull()?.matchedProblem == "Nearby"
            binding.resultsCountText.text = if (isDefaultLoad)
                "${recommendations.size} shops nearby sorted by distance:"
            else
                "Found ${recommendations.size} recommendations sorted by cheapest:"
            binding.resultsCountText.visibility = if (recommendations.isEmpty()) View.GONE else View.VISIBLE
            val carModel = binding.carModelSpinner.text.toString()
            val problem  = binding.problemEditText.text.toString().trim()
            binding.recommendationsRecyclerView.adapter = RecommendationAdapter(recommendations, carModel, problem)
            updateMapMarkers(recommendations)
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap?.uiSettings?.isZoomControlsEnabled = true

        // Center on Client's current location
        val clientLocation = LatLng(viewModel.clientLatitude, viewModel.clientLongitude)
        googleMap?.addMarker(
            MarkerOptions()
                .position(clientLocation)
                .title("Your Location")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
        )
        googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(clientLocation, 12f))

        // Pre-load all nearby shops on the map right away
        FirebaseRepository.getAllShops { shops ->
            shops.forEach { shop ->
                val lat = shop.latitude ?: 38.7223
                val lng = shop.longitude ?: -9.1393
                val shopLoc = LatLng(lat, lng)
                googleMap?.addMarker(
                    MarkerOptions()
                        .position(shopLoc)
                        .title(shop.shopName ?: shop.name)
                        .snippet(if (shop.contact.isNotEmpty()) "Contact: ${shop.contact}" else "Mechanic Shop")
                )
            }
        }
    }

    private fun updateMapMarkers(shops: List<ClientViewModel.ShopRecommendation>) {
        googleMap?.clear()

        // Re-add client location
        val clientLocation = LatLng(viewModel.clientLatitude, viewModel.clientLongitude)
        googleMap?.addMarker(
            MarkerOptions()
                .position(clientLocation)
                .title("Your Location")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
        )

        // Add recommended shops
        shops.forEach { shop ->
            val shopLoc = LatLng(shop.latitude, shop.longitude)
            googleMap?.addMarker(
                MarkerOptions()
                    .position(shopLoc)
                    .title(shop.shopName)
                    .snippet("${shop.matchedProblem} - €${shop.cost}")
            )
        }
    }

    // --- Google Map View Lifecycle Methods ---
    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
        viewModel.loadCars() // Refresh car list
    }

    override fun onPause() {
        super.onPause()
        binding.mapView.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.mapView.onDestroy()
        _binding = null
    }

    override fun onLowMemory() {
        super.onLowMemory()
        binding.mapView.onLowMemory()
    }

    // --- RecyclerView Adapter & ViewHolder for Shop Recommendations ---

    private inner class RecommendationAdapter(
        private val list: List<ClientViewModel.ShopRecommendation>,
        private val carModel: String,
        private val problem: String
    ) : RecyclerView.Adapter<RecommendationAdapter.RecommendationViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecommendationViewHolder {
            val binding = ItemRecommendationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return RecommendationViewHolder(binding)
        }

        override fun onBindViewHolder(holder: RecommendationViewHolder, position: Int) {
            holder.bind(list[position])
        }

        override fun getItemCount(): Int = list.size

        inner class RecommendationViewHolder(private val itemBinding: ItemRecommendationBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(rec: ClientViewModel.ShopRecommendation) {
                itemBinding.shopName.text = rec.shopName
                itemBinding.distanceText.text = String.format("%.1f km away", rec.distance)

                // Show as estimate, not a firm price
                if (rec.cost > 0) {
                    itemBinding.costText.text = "Est. €${String.format("%.0f", rec.cost)}"
                    itemBinding.costText.visibility = View.VISIBLE
                } else {
                    itemBinding.costText.text = "Preço a definir"
                }

                // Display badge priority matches
                val matchLabel = when (rec.priorityLevel) {
                    1 -> "Mais barato para ${rec.matchedModel} com este problema"
                    2 -> "Mais barato para este problema"
                    else -> "Mais barato em geral"
                }
                itemBinding.matchBadge.text = matchLabel

                // Tap card (not Book button) → open public shop profile
                itemBinding.root.setOnClickListener {
                    val action = RecommendationsFragmentDirections
                        .actionRecommendationsFragmentToShopPublicProfileFragment(
                            shopId = rec.shopId,
                            distance = rec.distance.toFloat(),
                            estimatedCost = rec.cost.toFloat(),
                            problem = binding.problemEditText.text.toString().trim(),
                            carModel = binding.carModelSpinner.text.toString(),
                            matchLabel = matchLabel
                        )
                    findNavController().navigate(action)
                }

                itemBinding.btnChat.setOnClickListener {
                    val car = if (carModel.isNotEmpty()) carModel else "o meu carro"
                    val prob = if (problem.isNotEmpty()) problem else rec.matchedProblem
                    val estimateStr = if (rec.cost > 0) " (estimativa de referência: €${String.format("%.0f", rec.cost)})" else ""

                    val autoMessage = buildString {
                        appendLine("Olá! Gostaria de marcar uma reparação.")
                        appendLine()
                        appendLine("🚗 Veículo: $car")
                        appendLine("🔧 Problema: $prob")
                        if (estimateStr.isNotEmpty()) appendLine("💶 Estimativa$estimateStr")
                        appendLine()
                        append("Podem confirmar disponibilidade e dar-me mais informações?")
                    }

                    viewModel.startChatWithShop(rec.shopId, rec.shopName) { chatId ->
                        // Send auto-message first, then navigate
                        viewModel.sendMessage(chatId, autoMessage)
                        val action = RecommendationsFragmentDirections
                            .actionRecommendationsFragmentToChatMessageFragment(
                                chatId = chatId,
                                otherUserId = rec.shopId,
                                otherUserName = rec.shopName
                            )
                        findNavController().navigate(action)
                    }
                }
            }
        }
    }
}
