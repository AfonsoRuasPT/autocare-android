package com.autocare.ui.shop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.autocare.R
import com.autocare.common.*
import com.autocare.databinding.FragmentShopProfileBinding
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import java.io.ByteArrayOutputStream
import java.io.File

class ShopProfileFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentShopProfileBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ShopViewModel by activityViewModels()

    private var googleMap: GoogleMap? = null
    private var locationMarker: Marker? = null

    private var selectedLat: Double = 38.7223 // Default Lisbon
    private var selectedLng: Double = -9.1393

    private var tempCameraUri: Uri? = null

    // Gallery picker for banner
    private val selectBannerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { processBannerImage(it) }
    }

    // Camera capture for banner
    private val captureBannerLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) tempCameraUri?.let { processBannerImage(it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbarMenu(binding.menuBtn)

        // Banner photo picker
        binding.btnChangeBanner.setOnClickListener { showBannerPickerDialog() }

        // Initialize MapView
        binding.shopMapView.onCreate(savedInstanceState)
        binding.shopMapView.getMapAsync(this)

        binding.addMechanicBtn.setOnClickListener {
            val name = binding.mechanicNameEdit.text.toString().trim()
            if (name.isNotEmpty()) {
                viewModel.addMechanic(name) { success ->
                    if (success) {
                        Utility.showToast(requireContext(), "Mechanic added!")
                        binding.mechanicNameEdit.text?.clear()
                    }
                }
            }
        }

        binding.saveProfileBtn.setOnClickListener {
            val name = binding.shopNameEdit.text.toString().trim()
            val contact = binding.contactEdit.text.toString().trim()

            if (name.isEmpty() || contact.isEmpty()) {
                Utility.showToast(requireContext(), "All profile details are required")
                return@setOnClickListener
            }

            // Collect mechanic rates from dynamically added views
            val rates = collectMechanicRates()

            // Collect description + selected specializations
            val description = binding.etDescription.text.toString().trim()
            val specs = collectSelectedSpecs()

            viewModel.saveShopProfile(name, contact, selectedLat, selectedLng, description, specs) { success ->
                if (success) {
                    // Save rates alongside profile
                    viewModel.saveMechanicRates(rates) { _ -> }
                    Utility.showToast(requireContext(), "Shop profile updated successfully!")
                } else {
                    Utility.showToast(requireContext(), "Failed to update profile.")
                }
            }
        }

        viewModel.shopProfile.observe(viewLifecycleOwner) { profile ->
            profile?.let {
                binding.shopNameEdit.setText(it.shopName)
                binding.contactEdit.setText(it.contact)

                it.latitude?.let { lat -> selectedLat = lat }
                it.longitude?.let { lng -> selectedLng = lng }

                binding.latLngText.text = String.format("Location: %.4f, %.4f", selectedLat, selectedLng)
                updateMapMarkerPosition()

                // Load banner photo if saved
                loadBannerIntoView(it.bannerURL)

                // Description
                binding.etDescription.setText(it.description)

                // Restore selected specializations chips
                val chipGroup = binding.chipGroupSpecs
                for (i in 0 until chipGroup.childCount) {
                    val chip = chipGroup.getChildAt(i) as? com.google.android.material.chip.Chip
                    chip?.isChecked = it.specializations.contains(chip?.text?.toString())
                }

                // Render mechanics list dynamically
                populateMechanicsList(it.mechanicsList)
            }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }
    }

    private fun showBannerPickerDialog() {
        val options = arrayOf("Tirar Foto", "Escolher da Galeria", "Cancelar")
        android.app.AlertDialog.Builder(requireContext())
            .setTitle("Foto da Oficina")
            .setItems(options) { dialog, item ->
                when (options[item]) {
                    "Tirar Foto" -> {
                        val file = File(requireContext().cacheDir, "temp_banner.jpg")
                        tempCameraUri = FileProvider.getUriForFile(
                            requireContext(),
                            "${requireContext().packageName}.fileprovider",
                            file
                        )
                        tempCameraUri?.let { captureBannerLauncher.launch(it) }
                    }
                    "Escolher da Galeria" -> selectBannerLauncher.launch("image/*")
                    else -> dialog.dismiss()
                }
            }.show()
    }

    private fun processBannerImage(uri: Uri) {
        try {
            val inputStream = requireContext().contentResolver.openInputStream(uri) ?: return
            val original = BitmapFactory.decodeStream(inputStream)

            // Scale to banner proportions (max width 1200px)
            val maxW = 1200
            val scaled = if (original.width > maxW) {
                val ratio = maxW.toFloat() / original.width
                Bitmap.createScaledBitmap(original, maxW, (original.height * ratio).toInt(), true)
            } else original

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            val base64 = "data:image/jpeg;base64," +
                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

            // Show immediately
            binding.imgBanner.setImageBitmap(scaled)

            // Save to Firestore
            viewModel.saveBannerImage(base64) { success ->
                if (!success) Utility.showToast(requireContext(), "Erro ao guardar foto")
            }
        } catch (e: Exception) {
            Utility.showToast(requireContext(), "Erro ao carregar imagem")
        }
    }

    private fun loadBannerIntoView(bannerURL: String) {
        if (bannerURL.startsWith("data:image/jpeg;base64,")) {
            try {
                val bytes = Base64.decode(
                    bannerURL.removePrefix("data:image/jpeg;base64,"),
                    Base64.NO_WRAP
                )
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                binding.imgBanner.setImageBitmap(bitmap)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap?.uiSettings?.isZoomControlsEnabled = true

        updateMapMarkerPosition()

        // Handle Map Clicks to update shop location coordinates
        googleMap?.setOnMapClickListener { latLng ->
            selectedLat = latLng.latitude
            selectedLng = latLng.longitude
            binding.latLngText.text = String.format("Location: %.4f, %.4f", selectedLat, selectedLng)
            updateMapMarkerPosition()
        }
    }

    private fun updateMapMarkerPosition() {
        googleMap?.let { map ->
            val position = LatLng(selectedLat, selectedLng)
            locationMarker?.remove()
            locationMarker = map.addMarker(
                MarkerOptions()
                    .position(position)
                    .title("Shop Location")
                    .draggable(true)
            )
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(position, 14f))
        }
    }

    private fun populateMechanicsList(mechanics: List<String>) {
        val currentRates = viewModel.shopProfile.value?.mechanicRates ?: emptyMap()
        binding.mechanicsListContainer.removeAllViews()

        mechanics.forEach { mechanic ->
            // Row: name label + rate EditText
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.bottomMargin = (8 * resources.displayMetrics.density).toInt()
                layoutParams = params
            }

            val nameView = TextView(requireContext()).apply {
                text = "• $mechanic"
                textSize = 13f
                setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val rateEdit = EditText(requireContext()).apply {
                tag = "rate_$mechanic"
                hint = "€/h"
                textSize = 13f
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.text_primary))
                setHintTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.text_hint))
                background = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.bg_input)
                val pad = (8 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, pad / 2)
                val w = (70 * resources.displayMetrics.density).toInt()
                layoutParams = LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT)
                // Pre-fill with existing rate if any
                val existing = currentRates[mechanic]
                if (existing != null && existing > 0) setText(String.format("%.2f", existing))
            }

            row.addView(nameView)
            row.addView(rateEdit)
            binding.mechanicsListContainer.addView(row)
        }
    }

    private fun collectSelectedSpecs(): List<String> {
        val selected = mutableListOf<String>()
        val chipGroup = binding.chipGroupSpecs
        for (i in 0 until chipGroup.childCount) {
            val chip = chipGroup.getChildAt(i) as? com.google.android.material.chip.Chip
            if (chip?.isChecked == true) chip.text?.toString()?.let { selected.add(it) }
        }
        return selected
    }

    private fun collectMechanicRates(): Map<String, Double> {
        val rates = mutableMapOf<String, Double>()
        val mechanics = viewModel.shopProfile.value?.mechanicsList ?: emptyList()
        mechanics.forEach { mechanic ->
            val rateView = binding.mechanicsListContainer.findViewWithTag<EditText>("rate_$mechanic")
            val rate = rateView?.text?.toString()?.toDoubleOrNull()
            if (rate != null && rate > 0) rates[mechanic] = rate
        }
        return rates
    }

    // --- Google Map View Lifecycle Management ---
    override fun onResume() {
        super.onResume()
        binding.shopMapView.onResume()
        viewModel.loadShopProfile()
    }

    override fun onPause() {
        super.onPause()
        binding.shopMapView.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.shopMapView.onDestroy()
        _binding = null
    }

    override fun onLowMemory() {
        super.onLowMemory()
        binding.shopMapView.onLowMemory()
    }
}
