package com.autocare.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.navigation.fragment.NavHostFragment
import com.autocare.R
import com.autocare.common.LocaleHelper
import com.autocare.ui.auth.AuthViewModel

class AuthActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }


    val viewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auth)

        // Capture selected role from onboarding intent
        val role = intent.getStringExtra("EXTRA_ROLE") ?: "CLIENT"
        viewModel.selectedRole = role

        val navHostFragment = supportFragmentManager.findFragmentById(R.id.auth_nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        // Route directly to verification check if user is registered but unverified
        val showVerification = intent.getBooleanExtra("SHOW_VERIFICATION", false)
        if (showVerification) {
            navController.navigate(R.id.emailVerificationFragment)
        }
    }
}
