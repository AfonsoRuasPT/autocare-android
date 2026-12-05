package com.autocare.common

import android.content.Context
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import android.view.View
import androidx.appcompat.widget.PopupMenu
import android.content.Intent
import com.autocare.R
import com.autocare.data.repository.FirebaseRepository
import com.autocare.ui.RoleSelectionActivity

object Utility {

    fun showToast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun formatDate(timestamp: Long): String {
        return try {
            val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            sdf.format(Date(timestamp))
        } catch (e: Exception) {
            "N/A"
        }
    }

    /**
     * Calculates the distance in kilometers between two points using the Haversine formula.
     */
    fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Radius of the earth in km
        val latDistance = Math.toRadians(lat2 - lat1)
        val lonDistance = Math.toRadians(lon2 - lon1)
        val a = sin(latDistance / 2) * sin(latDistance / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(lonDistance / 2) * sin(lonDistance / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}

fun Fragment.setupToolbarMenu(menuButton: View) {
    menuButton.setOnClickListener { view ->
        val popup = PopupMenu(requireContext(), view)
        popup.menuInflater.inflate(R.menu.toolbar_menu, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_settings -> {
                    findNavController().navigate(R.id.settingsFragment)
                    true
                }
                R.id.action_logout -> {
                    FirebaseRepository.logout()
                    val intent = Intent(requireContext(), RoleSelectionActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    activity?.finish()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }
}
