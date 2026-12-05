package com.autocare.data.models

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val role: String = "", // "CLIENT" or "SHOP"
    val contact: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val shopName: String? = null,
    val mechanicsList: List<String> = emptyList(),
    val mechanicRates: Map<String, Double> = emptyMap(), // mechanic name → hourly rate (€/h)
    val age: Int = 0,
    val profileImageUrl: String = "",
    val bannerURL: String = "",
    val description: String = "",
    val specializations: List<String> = emptyList()
)
