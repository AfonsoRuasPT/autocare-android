package com.autocare.ui.client

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.autocare.R
import com.autocare.common.Utility
import com.autocare.data.models.Car
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentCarProfileBinding
import java.io.File

class CarProfileFragment : Fragment() {

    private var _binding: FragmentCarProfileBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()
    private val args: CarProfileFragmentArgs by navArgs()

    private var selectedImageUri: Uri? = null
    private var tempCameraUri: Uri? = null
    private var existingImageURL: String = ""

    // Register Gallery Intent Picker
    private val selectImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            selectedImageUri = it
            binding.carImageView.setImageURI(it)
        }
    }

    // Register Camera Intent Capture
    private val captureImageLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) {
            tempCameraUri?.let {
                selectedImageUri = it
                binding.carImageView.setImageURI(it)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCarProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val carId = args.carId
        if (carId.isNotEmpty()) {
            binding.profileTitle.text = "Edit Car Profile"
            loadCarDetails(carId)
        } else {
            binding.profileTitle.text = "Add New Car"
            binding.tireAlertCard.visibility = View.GONE
            binding.revisionAlertCard.visibility = View.GONE
        }

        binding.backBtn.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.changeImageBtn.setOnClickListener {
            showImagePickerDialog()
        }

        binding.carImageView.setOnClickListener {
            showImagePickerDialog()
        }

        binding.saveBtn.setOnClickListener {
            saveCarProfile(carId)
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
            binding.saveBtn.visibility = if (isLoading) View.GONE else View.VISIBLE
        }
    }

    private fun loadCarDetails(carId: String) {
        FirebaseRepository.getCar(carId) { car ->
            car?.let {
                binding.makeEdit.setText(it.make)
                binding.modelEdit.setText(it.model)
                binding.yearEdit.setText(it.year.toString())
                binding.mileageEdit.setText(it.mileage.toString())
                binding.tireEdit.setText(it.lastTireChangeMileage.toString())
                binding.revisionEdit.setText(it.lastRevisionMileage.toString())

                // Remember existing image URL so it's preserved on save
                existingImageURL = it.imageURL
                loadImageIntoView(it.imageURL)

                // Evaluate warnings
                val tiresAlert = viewModel.checkTireAlert(it)
                val revisionAlert = viewModel.checkRevisionAlert(it)

                binding.tireAlertCard.visibility = if (tiresAlert) View.VISIBLE else View.GONE
                binding.revisionAlertCard.visibility = if (revisionAlert) View.VISIBLE else View.GONE
            }
        }
    }

    private fun loadImageIntoView(imageURL: String) {
        if (imageURL.startsWith("data:image/jpeg;base64,")) {
            try {
                val base64 = imageURL.removePrefix("data:image/jpeg;base64,")
                val bytes = Base64.decode(base64, Base64.NO_WRAP)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                binding.carImageView.setImageBitmap(bitmap)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showImagePickerDialog() {
        val options = arrayOf("Take Photo from Camera", "Choose from Gallery", "Cancel")
        val builder = android.app.AlertDialog.Builder(requireContext())
        builder.setTitle("Upload Vehicle Photo")
        builder.setItems(options) { dialog, item ->
            when {
                options[item] == "Take Photo from Camera" -> {
                    val cameraFile = File(requireContext().cacheDir, "temp_car_image.jpg")
                    tempCameraUri = FileProvider.getUriForFile(
                        requireContext(),
                        "${requireContext().packageName}.fileprovider",
                        cameraFile
                    )
                    tempCameraUri?.let { captureImageLauncher.launch(it) }
                }
                options[item] == "Choose from Gallery" -> {
                    selectImageLauncher.launch("image/*")
                }
                else -> dialog.dismiss()
            }
        }
        builder.show()
    }

    private fun saveCarProfile(carId: String) {
        val make = binding.makeEdit.text.toString().trim()
        val model = binding.modelEdit.text.toString().trim()
        val yearString = binding.yearEdit.text.toString().trim()
        val mileageString = binding.mileageEdit.text.toString().trim()
        val tiresString = binding.tireEdit.text.toString().trim()
        val revisionString = binding.revisionEdit.text.toString().trim()

        if (make.isEmpty() || model.isEmpty() || yearString.isEmpty() || mileageString.isEmpty()) {
            Utility.showToast(requireContext(), "Make, Model, Year and Mileage are required")
            return
        }

        val year = yearString.toIntOrNull() ?: 0
        val mileage = mileageString.toIntOrNull() ?: 0
        val tireMileage = tiresString.toIntOrNull() ?: mileage
        val revisionMileage = revisionString.toIntOrNull() ?: mileage

        val car = Car(
            id = carId,
            ownerId = FirebaseRepository.currentUser?.uid ?: "",
            make = make,
            model = model,
            year = year,
            mileage = mileage,
            imageURL = existingImageURL, // preserve existing image if no new one selected
            lastTireChangeMileage = tireMileage,
            lastTireChangeDate = if (carId.isEmpty()) System.currentTimeMillis() else 0L,
            lastRevisionMileage = revisionMileage,
            lastRevisionDate = if (carId.isEmpty()) System.currentTimeMillis() else 0L
        )

        viewModel.saveCarProfile(requireContext(), car, selectedImageUri) { success ->
            if (success) {
                Utility.showToast(requireContext(), "Vehicle profile saved!")
                findNavController().navigateUp()
            } else {
                Utility.showToast(requireContext(), "Failed to save profile. Check connection.")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
