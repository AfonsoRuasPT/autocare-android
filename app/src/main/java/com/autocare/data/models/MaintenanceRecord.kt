package com.autocare.data.models

data class MaintenanceRecord(
    val id: String = "",
    val carId: String = "",
    val problem: String = "",
    val cost: Double = 0.0,
    val shopId: String = "",
    val shopName: String = "",
    val date: Long = 0L,
    val imageURL: String = ""
)
