package com.autocare.ui.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.autocare.data.models.User
import com.autocare.data.repository.FirebaseRepository
import com.google.firebase.auth.FirebaseAuth

class AuthViewModel : ViewModel() {

    private val _loading = MutableLiveData<Boolean>()
    val loading: LiveData<Boolean> get() = _loading

    private val _authError = MutableLiveData<String?>()
    val authError: LiveData<String?> get() = _authError

    private val _verificationStatus = MutableLiveData<Boolean>()
    val verificationStatus: LiveData<Boolean> get() = _verificationStatus

    private val _registrationSuccess = MutableLiveData<Boolean>()
    val registrationSuccess: LiveData<Boolean> get() = _registrationSuccess

    private val _userRole = MutableLiveData<String?>()
    val userRole: LiveData<String?> get() = _userRole

    // Selected role during onboarding session
    var selectedRole: String = "CLIENT"

    fun login(email: String, password: String, onResult: (Boolean) -> Unit) {
        _loading.value = true
        _authError.value = null
        
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = FirebaseAuth.getInstance().currentUser
                    if (user != null) {
                        FirebaseRepository.getUserDetails(user.uid) { details ->
                            if (details == null) {
                                val fallbackUser = when (email.lowercase()) {
                                    "shop@autocare.com" -> User(user.uid, "Precision Auto Clinic", "shop@autocare.com", "SHOP", "912345678", 38.7300, -9.1450, "Precision Auto Clinic")
                                    "client@autocare.com" -> User(user.uid, "John Client", "client@autocare.com", "CLIENT", "911111111", 38.7223, -9.1393, null)
                                    else -> {
                                        val resolvedName = if (!user.displayName.isNullOrEmpty()) user.displayName!! else email.substringBefore("@")
                                        User(user.uid, resolvedName, email, if (selectedRole == "SHOP") "SHOP" else "CLIENT", "", 38.7223, -9.1393, if (selectedRole == "SHOP") "Mechanic Shop" else null)
                                    }
                                }
                                FirebaseRepository.saveUserDetails(fallbackUser).addOnCompleteListener {
                                    _loading.value = false
                                    _userRole.value = fallbackUser.role
                                    onResult(true)
                                }
                            } else {
                                _loading.value = false
                                _userRole.value = details.role
                                onResult(true)
                            }
                        }
                    } else {
                        _loading.value = false
                        onResult(false)
                    }
                } else {
                    _loading.value = false
                    _authError.value = task.exception?.localizedMessage ?: "Authentication failed"
                    onResult(false)
                }
            }
    }

    fun register(name: String, email: String, contact: String, shopName: String?, password: String) {
        _loading.value = true
        _authError.value = null

        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val firebaseUser = FirebaseAuth.getInstance().currentUser
                    if (firebaseUser != null) {
                        val profileUpdates = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                            .setDisplayName(name)
                            .build()
                        firebaseUser.updateProfile(profileUpdates).addOnCompleteListener {
                            val newUser = User(
                                uid = firebaseUser.uid,
                                name = name,
                                email = email,
                                role = selectedRole,
                                contact = contact,
                                shopName = if (selectedRole == "SHOP") shopName else null
                            )
                            FirebaseRepository.saveUserDetails(newUser)
                                .addOnCompleteListener { saveTask ->
                                    if (saveTask.isSuccessful) {
                                        _loading.value = false
                                        _userRole.value = selectedRole
                                        _registrationSuccess.value = true
                                    } else {
                                        _loading.value = false
                                        _authError.value = saveTask.exception?.localizedMessage ?: "Failed to save profile"
                                    }
                                }
                        }
                    }
                } else {
                    _loading.value = false
                    _authError.value = task.exception?.localizedMessage ?: "Registration failed"
                }
            }
    }

    fun checkVerificationStatus(onResult: (Boolean) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            onResult(false)
            return
        }

        _loading.value = true
        user.reload().addOnCompleteListener {
            _loading.value = false
            val verified = user.isEmailVerified
            _verificationStatus.value = verified
            if (verified) {
                FirebaseRepository.getUserDetails(user.uid) { details ->
                    _userRole.value = details?.role
                }
            }
            onResult(verified)
        }
    }

    fun resendVerificationEmail() {
        _loading.value = true
        FirebaseRepository.sendEmailVerification().addOnCompleteListener {
            _loading.value = false
        }
    }
}
