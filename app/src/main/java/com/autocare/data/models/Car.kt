package com.autocare.data.models

data class Car(
    val id: String = "",
    val ownerId: String = "",
    val make: String = "",
    val model: String = "",
    val year: Int = 0,
    val mileage: Int = 0,
    val imageURL: String = "",
    val lastTireChangeMileage: Int = 0,
    val lastTireChangeDate: Long = 0L,
    val lastRevisionMileage: Int = 0,
    val lastRevisionDate: Long = 0L
)
