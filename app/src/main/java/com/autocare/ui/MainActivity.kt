package com.autocare.ui

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.NavigationUI
import com.autocare.R
import com.autocare.common.LocaleHelper
import com.autocare.databinding.ActivityMainBinding
import com.autocare.ui.client.ClientViewModel
import com.autocare.data.repository.FirebaseRepository

class MainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }


    private lateinit var binding: ActivityMainBinding
    private val viewModel: ClientViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must be called before super.onCreate and setContentView
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Apply window insets: status bar → spacer height, nav bar → bottom nav padding
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            binding.statusBarSpacer.updateLayoutParams { height = bars.top }
            binding.bottomNavClient.updatePadding(bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        val navHostFragment = supportFragmentManager.findFragmentById(R.id.client_nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        NavigationUI.setupWithNavController(binding.bottomNavClient, navController)

        binding.bottomNavClient.setOnItemReselectedListener { item ->
            navController.popBackStack(item.itemId, false)
        }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            if (destination.id == R.id.garageFragment ||
                destination.id == R.id.recommendationsFragment ||
                destination.id == R.id.repairTrackingFragment ||
                destination.id == R.id.chatListFragment) {
                binding.bottomNavClient.visibility = View.VISIBLE
            } else {
                binding.bottomNavClient.visibility = View.GONE
            }
        }

        viewModel.chats.observe(this) { chatsList ->
            val currentUid = FirebaseRepository.currentUser?.uid ?: ""
            val unseenCount = chatsList.count { it.unseenBy.contains(currentUid) }
            if (unseenCount > 0) {
                val badge = binding.bottomNavClient.getOrCreateBadge(R.id.chatListFragment)
                badge.isVisible = true
                badge.number = unseenCount
            } else {
                binding.bottomNavClient.removeBadge(R.id.chatListFragment)
            }
        }
        viewModel.loadChats()
    }
}
