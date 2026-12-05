package com.autocare.data.models

data class LaborEntry(
    var mechanicName: String = "",
    var hours: Double = 0.0,
    var hourlyRate: Double = 0.0
) {
    val totalCost: Double get() = hours * hourlyRate

    fun toMap(): Map<String, Any> = mapOf(
        "mechanicName" to mechanicName,
        "hours" to hours,
        "hourlyRate" to hourlyRate
    )

    companion object {
        fun fromMap(map: Map<*, *>): LaborEntry = LaborEntry(
            mechanicName = map["mechanicName"] as? String ?: "",
            hours        = (map["hours"] as? Double) ?: ((map["hours"] as? Long)?.toDouble() ?: 0.0),
            hourlyRate   = (map["hourlyRate"] as? Double) ?: ((map["hourlyRate"] as? Long)?.toDouble() ?: 0.0)
        )
    }
}
