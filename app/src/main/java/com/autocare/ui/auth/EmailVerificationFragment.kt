package com.autocare.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.autocare.R
import com.autocare.common.Utility
import com.autocare.databinding.FragmentEmailVerificationBinding
import com.autocare.data.repository.FirebaseRepository
import com.autocare.ui.MainActivity
import com.autocare.ui.ShopMainActivity

class EmailVerificationFragment : Fragment() {

    private var _binding: FragmentEmailVerificationBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmailVerificationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.checkStatusBtn.setOnClickListener {
            viewModel.checkVerificationStatus { verified ->
                if (verified) {
                    Utility.showToast(requireContext(), "Email verified successfully!")
                    val intent = if (viewModel.userRole.value == "SHOP") {
                        Intent(requireContext(), ShopMainActivity::class.java)
                    } else {
                        Intent(requireContext(), MainActivity::class.java)
                    }
                    startActivity(intent)
                    activity?.finish()
                } else {
                    Utility.showToast(requireContext(), "Email not verified yet. Please check your inbox.")
                }
            }
        }

        binding.resendEmailBtn.setOnClickListener {
            viewModel.resendVerificationEmail()
            Utility.showToast(requireContext(), "Verification email resent.")
        }

        binding.logoutBtn.setOnClickListener {
            FirebaseRepository.logout()
            // Reset state and return to login
            findNavController().navigate(R.id.loginFragment)
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
            binding.checkStatusBtn.visibility = if (isLoading) View.GONE else View.VISIBLE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
