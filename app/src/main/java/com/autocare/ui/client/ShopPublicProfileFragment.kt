package com.autocare.ui.client

import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.autocare.common.Utility
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentShopPublicProfileBinding
import com.google.android.material.chip.Chip
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions

class ShopPublicProfileFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentShopPublicProfileBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()
    private val args: ShopPublicProfileFragmentArgs by navArgs()

    private var googleMap: GoogleMap? = null
    private var shopLat: Double = 38.7223
    private var shopLng: Double = -9.1393

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopPublicProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }

        // Lite map (no interaction needed — just shows pin)
        binding.mapView.onCreate(savedInstanceState)
        binding.mapView.getMapAsync(this)

        // Load shop public data
        FirebaseRepository.getUserDetails(args.shopId) { user ->
            if (!isAdded || user == null) return@getUserDetails

            requireActivity().runOnUiThread {
                binding.tvShopName.text = user.shopName ?: user.name
                binding.tvContact.text = if (user.contact.isNotEmpty()) user.contact else "—"

                // Distance passed via args
                val dist = args.distance
                binding.tvDistance.text = if (dist >= 0) String.format("%.1f km", dist) else "—"

                // Address: use lat/lng as fallback (shop may not have street address field)
                user.latitude?.let { lat -> shopLat = lat }
                user.longitude?.let { lng -> shopLng = lng }
                binding.tvAddress.text = String.format("%.4f, %.4f", shopLat, shopLng)
                updateMapPin()

                // Description
                if (user.description.isNotEmpty()) {
                    binding.llDescription.visibility = View.VISIBLE
                    binding.tvDescription.text = user.description
                }

                // Specializations chips (read-only)
                if (user.specializations.isNotEmpty()) {
                    binding.llSpecs.visibility = View.VISIBLE
                    user.specializations.forEach { spec ->
                        val chip = Chip(requireContext()).apply {
                            text = spec
                            isCheckable = false
                            isClickable = false
                        }
                        binding.chipGroupSpecs.addView(chip)
                    }
                }

                // Banner photo
                if (user.bannerURL.startsWith("data:image/jpeg;base64,")) {
                    try {
                        val bytes = Base64.decode(
                            user.bannerURL.removePrefix("data:image/jpeg;base64,"),
                            Base64.NO_WRAP
                        )
                        binding.imgBanner.setImageBitmap(
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        )
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                // Estimate (passed via args)
                val cost = args.estimatedCost
                if (cost > 0) {
                    binding.cardEstimate.visibility = View.VISIBLE
                    binding.tvEstimate.text = "Est. €${String.format("%.0f", cost)}"
                    binding.tvMatchLabel.text = args.matchLabel
                }
            }
        }

        // Book button — same flow as in RecommendationsFragment
        binding.btnBook.setOnClickListener {
            val problem = args.problem
            val shopName = binding.tvShopName.text.toString()
            val carModel = args.carModel

            val autoMessage = buildString {
                appendLine("Olá! Gostaria de marcar uma reparação.")
                appendLine()
                appendLine("🚗 Veículo: $carModel")
                appendLine("🔧 Problema: $problem")
                appendLine()
                append("Podem confirmar disponibilidade e dar-me mais informações?")
            }

            viewModel.startChatWithShop(args.shopId, shopName) { chatId ->
                viewModel.sendMessage(chatId, autoMessage)
                val action = ShopPublicProfileFragmentDirections
                    .actionShopPublicProfileFragmentToChatMessageFragment(
                        chatId = chatId,
                        otherUserId = args.shopId,
                        otherUserName = shopName
                    )
                findNavController().navigate(action)
            }
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap?.uiSettings?.isScrollGesturesEnabled = false
        googleMap?.uiSettings?.isZoomGesturesEnabled = false
        updateMapPin()
    }

    private fun updateMapPin() {
        googleMap?.let { map ->
            map.clear()
            val pos = LatLng(shopLat, shopLng)
            map.addMarker(MarkerOptions().position(pos).title(binding.tvShopName.text.toString()))
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(pos, 15f))
        }
    }

    override fun onResume() { super.onResume(); binding.mapView.onResume() }
    override fun onPause() { super.onPause(); binding.mapView.onPause() }
    override fun onDestroyView() {
        super.onDestroyView()
        binding.mapView.onDestroy()
        _binding = null
    }
    override fun onLowMemory() { super.onLowMemory(); binding.mapView.onLowMemory() }
}
