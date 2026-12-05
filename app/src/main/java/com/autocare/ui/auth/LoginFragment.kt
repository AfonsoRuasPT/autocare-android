package com.autocare.ui.auth

import android.content.Intent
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
import com.autocare.databinding.FragmentLoginBinding
import com.autocare.ui.AuthActivity
import com.autocare.ui.MainActivity
import com.autocare.ui.ShopMainActivity

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    // Shared ViewModel linked to host AuthActivity
    private val viewModel: AuthViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Show context subtitle based on chosen role path
        val selectedRole = viewModel.selectedRole
        binding.loginRoleSub.text = if (selectedRole == "SHOP") {
            "Signing in as Shop Owner"
        } else {
            "Signing in as Car Owner"
        }

        binding.loginBtn.setOnClickListener {
            performLogin()
        }

        binding.registerTextViewBtn.setOnClickListener {
            findNavController().navigate(R.id.action_loginFragment_to_registerFragment)
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
            binding.loginBtn.visibility = if (isLoading) View.GONE else View.VISIBLE
        }

        viewModel.authError.observe(viewLifecycleOwner) { errorMsg ->
            errorMsg?.let {
                Utility.showToast(requireContext(), it)
            }
        }
    }

    private fun performLogin() {
        val email = binding.emailEditText.text.toString().trim()
        val password = binding.passwordEditText.text.toString().trim()

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailLayout.error = "Please enter a valid email address"
            return
        } else {
            binding.emailLayout.error = null
        }

        if (password.length < 6) {
            binding.passwordLayout.error = "Password must be at least 6 characters"
            return
        } else {
            binding.passwordLayout.error = null
        }

        viewModel.login(email, password) { success ->
            if (success) {
                // Route to appropriate activity based on role returned
                val intent = if (viewModel.userRole.value == "SHOP") {
                    Intent(requireContext(), ShopMainActivity::class.java)
                } else {
                    Intent(requireContext(), MainActivity::class.java)
                }
                startActivity(intent)
                activity?.finish()
            } else {
                // If login fails due to verification requirement, direct them
                if (viewModel.verificationStatus.value == false) {
                    findNavController().navigate(R.id.action_loginFragment_to_emailVerificationFragment)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
