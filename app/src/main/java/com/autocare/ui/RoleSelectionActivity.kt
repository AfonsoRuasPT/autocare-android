package com.autocare.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.autocare.databinding.ActivityRoleSelectionBinding
import com.autocare.common.LocaleHelper

class RoleSelectionActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }


    private lateinit var binding: ActivityRoleSelectionBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        binding = ActivityRoleSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.cardUser.setOnClickListener {
            navigateToAuth("CLIENT")
        }

        binding.cardShop.setOnClickListener {
            navigateToAuth("SHOP")
        }
    }

    private fun navigateToAuth(role: String) {
        val intent = Intent(this, AuthActivity::class.java).apply {
            putExtra("EXTRA_ROLE", role)
        }
        startActivity(intent)
    }
}
