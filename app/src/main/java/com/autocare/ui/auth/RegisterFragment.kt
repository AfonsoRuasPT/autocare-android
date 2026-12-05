package com.autocare.ui.auth

import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.autocare.R
import com.autocare.common.Utility
import com.autocare.databinding.FragmentRegisterBinding

class RegisterFragment : Fragment() {

    private var _binding: FragmentRegisterBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRegisterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val selectedRole = viewModel.selectedRole
        binding.registerSubtitle.text = if (selectedRole == "SHOP") {
            "Registering a new Shop Account"
        } else {
            "Registering a new Car Owner Account"
        }

        // Dynamically toggle shop name layout visibility based on role selection
        if (selectedRole == "SHOP") {
            binding.shopNameLayout.visibility = View.VISIBLE
        } else {
            binding.shopNameLayout.visibility = View.GONE
        }

        binding.registerBtn.setOnClickListener {
            performRegistration()
        }

        binding.loginTextViewBtn.setOnClickListener {
            findNavController().navigateUp()
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
            binding.registerBtn.visibility = if (isLoading) View.GONE else View.VISIBLE
        }

        viewModel.authError.observe(viewLifecycleOwner) { errorMsg ->
            errorMsg?.let {
                Utility.showToast(requireContext(), it)
            }
        }

        viewModel.registrationSuccess.observe(viewLifecycleOwner) { success ->
            if (success) {
                Utility.showToast(requireContext(), "Conta criada! Verifica o teu email para continuar.")
                findNavController().navigate(R.id.action_registerFragment_to_emailVerificationFragment)
            }
        }
    }

    private fun performRegistration() {
        val name = binding.nameEditText.text.toString().trim()
        val email = binding.emailEditText.text.toString().trim()
        val contact = binding.contactEditText.text.toString().trim()
        val shopName = binding.shopNameEditText.text.toString().trim()
        val password = binding.passwordEditText.text.toString().trim()
        val confirmPassword = binding.confirmPasswordEditText.text.toString().trim()

        if (name.isBlank()) {
            binding.nameLayout.error = "Name cannot be empty"
            return
        } else {
            binding.nameLayout.error = null
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailLayout.error = "Please enter a valid email address"
            return
        } else {
            binding.emailLayout.error = null
        }

        if (contact.isBlank()) {
            binding.contactLayout.error = "Contact phone number is required"
            return
        } else {
            binding.contactLayout.error = null
        }

        if (viewModel.selectedRole == "SHOP" && shopName.isBlank()) {
            binding.shopNameLayout.error = "Shop name is required"
            return
        } else {
            binding.shopNameLayout.error = null
        }

        if (password.length < 6) {
            binding.passwordLayout.error = "Password must be at least 6 characters"
            return
        } else {
            binding.passwordLayout.error = null
        }

        if (password != confirmPassword) {
            binding.confirmPasswordLayout.error = "Passwords do not match"
            return
        } else {
            binding.confirmPasswordLayout.error = null
        }

        viewModel.register(name, email, contact, if (viewModel.selectedRole == "SHOP") shopName else null, password)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
