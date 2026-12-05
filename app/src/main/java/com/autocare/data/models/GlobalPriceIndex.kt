package com.autocare.data.models

data class GlobalPriceIndex(
    val id: String = "",
    val problem: String = "",
    val carModel: String = "",
    val averageCost: Double = 0.0,
    val shopId: String = "",
    val shopName: String = "",
    val locationLat: Double = 0.0,
    val locationLng: Double = 0.0
)
