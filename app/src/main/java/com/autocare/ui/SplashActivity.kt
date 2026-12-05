package com.autocare.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat
import com.autocare.R
import com.autocare.common.LocaleHelper
import com.autocare.data.repository.FirebaseRepository

class SplashActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply night mode setting
        val settingsPrefs = getSharedPreferences("autocare_settings", MODE_PRIVATE)
        val isDarkMode = settingsPrefs.getBoolean("dark_mode", false)
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val prefs = getSharedPreferences("autocare_prefs", MODE_PRIVATE)
        val isCleared = prefs.getBoolean("data_cleared_v5", false)
        if (!isCleared) {
            FirebaseRepository.clearAndReinjectTestData {
                prefs.edit().putBoolean("data_cleared_v5", true).apply()
                proceedImmediately()
            }
        } else {
            FirebaseRepository.injectTestData()
            proceedWithDelay()
        }
    }

    private fun proceedWithDelay() {
        Handler(Looper.getMainLooper()).postDelayed({
            proceedImmediately()
        }, 2000L)
    }

    private fun proceedImmediately() {
        val currentUser = FirebaseRepository.currentUser
        if (currentUser == null) {
            // User is not logged in, go to Role Selection
            startActivity(Intent(this@SplashActivity, RoleSelectionActivity::class.java))
            finish()
        } else {
            // Check user role in Firestore to launch appropriate MainActivity
            FirebaseRepository.getUserDetails(currentUser.uid) { profile ->
                if (profile != null) {
                    val intent = if (profile.role == "SHOP") {
                        Intent(this@SplashActivity, ShopMainActivity::class.java)
                    } else {
                        Intent(this@SplashActivity, MainActivity::class.java)
                    }
                    startActivity(intent)
                } else {
                    // Profile not found, fallback to role selection
                    startActivity(Intent(this@SplashActivity, RoleSelectionActivity::class.java))
                }
                finish()
            }
        }
    }
}
