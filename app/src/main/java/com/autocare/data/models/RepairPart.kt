package com.autocare.data.models

data class RepairPart(
    var name: String = "",
    var quantity: Int = 1,
    var unitCost: Double = 0.0
) {
    val totalCost: Double get() = quantity * unitCost

    fun toMap(): Map<String, Any> = mapOf(
        "name" to name,
        "quantity" to quantity,
        "unitCost" to unitCost
    )

    companion object {
        fun fromMap(map: Map<*, *>): RepairPart = RepairPart(
            name     = map["name"] as? String ?: "",
            quantity = (map["quantity"] as? Long)?.toInt() ?: 1,
            unitCost = (map["unitCost"] as? Double) ?: ((map["unitCost"] as? Long)?.toDouble() ?: 0.0)
        )
    }
}
