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
import com.autocare.databinding.ActivityShopMainBinding
import com.autocare.ui.shop.ShopViewModel
import com.autocare.data.repository.FirebaseRepository

class ShopMainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }


    private lateinit var binding: ActivityShopMainBinding
    private val viewModel: ShopViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must be called before super.onCreate and setContentView
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        binding = ActivityShopMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Apply window insets: status bar → spacer height, nav bar → bottom nav padding
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            binding.statusBarSpacer.updateLayoutParams { height = bars.top }
            binding.bottomNavShop.updatePadding(bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        val navHostFragment = supportFragmentManager.findFragmentById(R.id.shop_nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        NavigationUI.setupWithNavController(binding.bottomNavShop, navController)

        binding.bottomNavShop.setOnItemReselectedListener { item ->
            navController.popBackStack(item.itemId, false)
        }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            val topLevel = setOf(
                R.id.shopDashboardFragment,
                R.id.chatListFragment,
                R.id.shopFinancialsFragment,
                R.id.shopHistoryFragment,
                R.id.shopProfileFragment
            )
            binding.bottomNavShop.visibility =
                if (destination.id in topLevel) View.VISIBLE else View.GONE
        }

        viewModel.chats.observe(this) { chatsList ->
            val currentUid = FirebaseRepository.currentUser?.uid ?: ""
            val unseenCount = chatsList.count { it.unseenBy.contains(currentUid) }
            if (unseenCount > 0) {
                val badge = binding.bottomNavShop.getOrCreateBadge(R.id.chatListFragment)
                badge.isVisible = true
                badge.number = unseenCount
            } else {
                binding.bottomNavShop.removeBadge(R.id.chatListFragment)
            }
        }
        viewModel.loadChats()
    }
}
