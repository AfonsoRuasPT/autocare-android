package com.autocare.ui.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.autocare.R
import com.autocare.data.models.User
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentAccountBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.ByteArrayOutputStream
import java.io.File

class AccountFragment : Fragment() {

    private var _binding: FragmentAccountBinding? = null
    private val binding get() = _binding!!

    private var currentUserData: User? = null
    private var selectedAvatarName: String = ""   // "avatar_1".."avatar_4" or "data:image/jpeg;base64,..."
    private var tempCameraUri: Uri? = null

    // ── Gallery picker ────────────────────────────────────────────────────────
    private val selectImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { applyRealPhoto(it) }
    }

    // ── Camera capture ────────────────────────────────────────────────────────
    private val captureImageLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) tempCameraUri?.let { applyRealPhoto(it) }
    }

    // ─────────────────────────────────────────────────────────────────────────

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAccountBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        loadUserData()

        // Camera / gallery button on top of the profile image
        binding.btnEditPhoto.setOnClickListener { showPhotoPickerDialog() }
        binding.profileImage.setOnClickListener  { showPhotoPickerDialog() }

        // Avatar grid options inside the layout
        binding.avatarOption1.setOnClickListener { selectAvatar("avatar_1") }
        binding.avatarOption2.setOnClickListener { selectAvatar("avatar_2") }
        binding.avatarOption3.setOnClickListener { selectAvatar("avatar_3") }
        binding.avatarOption4.setOnClickListener { selectAvatar("avatar_4") }

        binding.btnSaveAccount.setOnClickListener { saveUserData() }
        binding.backBtn.setOnClickListener { findNavController().navigateUp() }
    }

    // ── Image selection ───────────────────────────────────────────────────────

    private fun showPhotoPickerDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.profile_photo_title))
            .setItems(arrayOf(
                getString(R.string.photo_take),
                getString(R.string.photo_gallery)
            )) { _, which ->
                when (which) {
                    0 -> openCamera()
                    1 -> selectImageLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun openCamera() {
        val file = File(requireContext().cacheDir, "temp_profile_image.jpg")
        tempCameraUri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            file
        )
        tempCameraUri?.let { captureImageLauncher.launch(it) }
    }

    private fun selectAvatar(name: String) {
        selectedAvatarName = name
        updateProfileImageView(name)
    }

    private fun applyRealPhoto(uri: Uri) {
        try {
            val inputStream = requireContext().contentResolver.openInputStream(uri)
                ?: return
            val original = BitmapFactory.decodeStream(inputStream)
            inputStream.close()

            val maxDim = 400
            val scale = minOf(maxDim.toFloat() / original.width,
                              maxDim.toFloat() / original.height, 1f)
            val scaled = Bitmap.createScaledBitmap(
                original,
                (original.width * scale).toInt(),
                (original.height * scale).toInt(),
                true
            )

            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos)
            val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            selectedAvatarName = "data:image/jpeg;base64,$base64"
            binding.profileImage.setImageBitmap(scaled)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Erro ao carregar imagem", Toast.LENGTH_SHORT).show()
        }
    }

    // ── Display ───────────────────────────────────────────────────────────────

    private fun updateProfileImageView(value: String) {
        if (value.startsWith("data:image/jpeg;base64,")) {
            try {
                val bytes = Base64.decode(
                    value.removePrefix("data:image/jpeg;base64,"), Base64.NO_WRAP
                )
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                binding.profileImage.setImageBitmap(bmp)
            } catch (e: Exception) {
                e.printStackTrace()
                binding.profileImage.setImageResource(R.drawable.avatar_1)
            }
        } else {
            binding.profileImage.setImageResource(getAvatarDrawableId(value))
        }
    }

    private fun getAvatarDrawableId(avatarName: String) = when (avatarName) {
        "avatar_1" -> R.drawable.avatar_1
        "avatar_2" -> R.drawable.avatar_2
        "avatar_3" -> R.drawable.avatar_3
        "avatar_4" -> R.drawable.avatar_4
        else       -> R.drawable.avatar_1
    }

    // ── Firebase ──────────────────────────────────────────────────────────────

    private fun loadUserData() {
        binding.progressBar.visibility = View.VISIBLE
        binding.btnSaveAccount.isEnabled = false

        FirebaseRepository.getCurrentUserDetails { user ->
            if (!isAdded) return@getCurrentUserDetails
            binding.progressBar.visibility = View.GONE
            binding.btnSaveAccount.isEnabled = true

            if (user != null) {
                currentUserData = user
                binding.nameEdit.setText(user.name)
                binding.contactEdit.setText(user.contact)
                if (user.age > 0) binding.ageEdit.setText(user.age.toString())

                selectedAvatarName = user.profileImageUrl
                updateProfileImageView(selectedAvatarName)
            } else {
                Toast.makeText(requireContext(), "Erro ao carregar dados", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveUserData() {
        val name = binding.nameEdit.text.toString().trim()
        val contact = binding.contactEdit.text.toString().trim()
        val age = binding.ageEdit.text.toString().trim().toIntOrNull() ?: 0

        if (name.isEmpty()) {
            binding.nameLayout.error = "O nome não pode estar vazio"
            return
        }
        binding.nameLayout.error = null

        binding.progressBar.visibility = View.VISIBLE
        binding.btnSaveAccount.isEnabled = false

        val userToSave = currentUserData?.copy(
            name = name,
            contact = contact,
            age = age,
            profileImageUrl = selectedAvatarName
        ) ?: User(
            uid = FirebaseRepository.currentUser?.uid ?: "",
            name = name,
            contact = contact,
            age = age,
            profileImageUrl = selectedAvatarName
        )

        FirebaseRepository.saveUserDetails(userToSave)
            .addOnCompleteListener { task ->
                if (!isAdded) return@addOnCompleteListener
                binding.progressBar.visibility = View.GONE
                binding.btnSaveAccount.isEnabled = true

                if (task.isSuccessful) {
                    currentUserData = userToSave
                    Toast.makeText(requireContext(), "Dados guardados!", Toast.LENGTH_SHORT).show()
                    findNavController().navigateUp()
                } else {
                    Toast.makeText(requireContext(),
                        "Erro ao guardar: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
                }
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
