package com.autocare.ui.shop

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.autocare.data.models.Chat
import com.autocare.data.models.LaborEntry
import com.autocare.data.models.Message
import com.autocare.data.models.RepairPart
import com.autocare.data.models.User
import com.autocare.data.models.MaintenanceRecord
import com.autocare.data.repository.FirebaseRepository
import com.google.firebase.firestore.DocumentSnapshot

class ShopViewModel : ViewModel() {

    private val _loading = MutableLiveData<Boolean>()
    val loading: LiveData<Boolean> get() = _loading

    private val _activeRepairs = MutableLiveData<List<DocumentSnapshot>>()
    val activeRepairs: LiveData<List<DocumentSnapshot>> get() = _activeRepairs

    private val _repairHistory = MutableLiveData<List<DocumentSnapshot>>()
    val repairHistory: LiveData<List<DocumentSnapshot>> get() = _repairHistory

    private val _allRepairs = MutableLiveData<List<DocumentSnapshot>>()
    val allRepairs: LiveData<List<DocumentSnapshot>> get() = _allRepairs

    // Stats derived from the active list
    private val _statActive = MutableLiveData(0)
    val statActive: LiveData<Int> get() = _statActive
    private val _statReady = MutableLiveData(0)
    val statReady: LiveData<Int> get() = _statReady
    private val _statToday = MutableLiveData(0)
    val statToday: LiveData<Int> get() = _statToday

    private val _shopProfile = MutableLiveData<User?>()
    val shopProfile: LiveData<User?> get() = _shopProfile

    private val _chats = MutableLiveData<List<Chat>>()
    val chats: LiveData<List<Chat>> get() = _chats

    private val _messages = MutableLiveData<List<Message>>()
    val messages: LiveData<List<Message>> get() = _messages

    // --- Repair Management ---

    fun loadActiveRepairs() {
        _loading.value = true
        val shopId = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getActiveRepairsForShop(shopId) { list ->
            _loading.value = false
            _activeRepairs.value = list
            computeStats(list)
        }
    }

    fun loadRepairHistory() {
        _loading.value = true
        val shopId = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getPickedUpRepairsForShop(shopId) { list ->
            _loading.value = false
            _repairHistory.value = list
        }
    }

    fun loadAllRepairs() {
        _loading.value = true
        val shopId = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getAllRepairsForShop(shopId) { list ->
            _loading.value = false
            // Exclude PICKED_UP from Financials — those live in History
            _allRepairs.value = list.filter { it.getString("status")?.uppercase() != "PICKED_UP" }
        }
    }

    private fun computeStats(list: List<com.google.firebase.firestore.DocumentSnapshot>) {
        val todayStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        _statActive.value = list.count { doc ->
            val s = doc.getString("status")?.uppercase() ?: ""
            s !in setOf("READY", "PICKED_UP")
        }
        _statReady.value = list.count { doc ->
            doc.getString("status")?.uppercase() == "READY"
        }
        _statToday.value = list.count { doc ->
            val ts = doc.getLong("updatedAt") ?: doc.getLong("timestamp") ?: 0L
            ts >= todayStart
        }
    }

    fun updateRepairStatus(
        repairId: String,
        newStatus: String,
        onComplete: (Boolean) -> Unit
    ) {
        _loading.value = true

        if (newStatus.uppercase() == "READY") {
            // chargedAmount check + confirmation already handled in Fragment
            // Here we just fetch the doc to log maintenance and send receipt
            FirebaseRepository.getRepair(repairId) { doc ->
                if (doc != null && doc.exists()) {
                    val isAlreadyLogged = doc.getBoolean("logged") ?: false
                    val clientId  = doc.getString("clientId")  ?: ""
                    val shopId    = doc.getString("shopId")     ?: ""
                    val carId     = doc.getString("carId")      ?: ""
                    val carModel  = doc.getString("carModel")   ?: "Vehicle"
                    val problem   = doc.getString("problem")    ?: "General Repair"
                    val shopName  = doc.getString("shopName")   ?: "Shop"
                    val price     = doc.getDouble("price")      ?: 0.0

                    val finishAndNotify: () -> Unit = {
                        val receiptText = buildReceiptMessage(doc, shopName, carModel, problem)
                        if (clientId.isNotEmpty() && shopId.isNotEmpty()) {
                            FirebaseRepository.getOrCreateChat(listOf(shopId, clientId)) { chatId ->
                                val msg = com.autocare.data.models.Message(
                                    senderId  = shopId,
                                    text      = receiptText,
                                    timestamp = System.currentTimeMillis()
                                )
                                FirebaseRepository.sendMessage(chatId, msg)
                            }
                        }
                    }

                    if (!isAlreadyLogged) {
                        val record = MaintenanceRecord(
                            carId    = carId,
                            problem  = problem,
                            cost     = price,
                            shopId   = shopId,
                            shopName = shopName,
                            date     = System.currentTimeMillis(),
                            imageURL = ""
                        )
                        FirebaseRepository.getCar(carId) { car ->
                            val mileage = car?.mileage ?: 0
                            FirebaseRepository.addMaintenanceRecord(record, mileage)
                                .addOnCompleteListener {
                                    val updates = mapOf("status" to "READY", "logged" to true)
                                    FirebaseRepository.updateRepairFields(repairId, updates)
                                        .addOnCompleteListener { task ->
                                            _loading.value = false
                                            onComplete(task.isSuccessful)
                                            if (task.isSuccessful) finishAndNotify()
                                            loadActiveRepairs()
                                        }
                                }
                        }
                    } else {
                        FirebaseRepository.updateRepairStatus(repairId, newStatus)
                            .addOnCompleteListener { task ->
                                _loading.value = false
                                onComplete(task.isSuccessful)
                                if (task.isSuccessful) finishAndNotify()
                                loadActiveRepairs()
                            }
                    }
                } else {
                    FirebaseRepository.updateRepairStatus(repairId, newStatus)
                        .addOnCompleteListener { task ->
                            _loading.value = false
                            onComplete(task.isSuccessful)
                            loadActiveRepairs()
                        }
                }
            }
        } else {
            FirebaseRepository.updateRepairStatus(repairId, newStatus)
                .addOnCompleteListener { task ->
                    _loading.value = false
                    onComplete(task.isSuccessful)
                    loadActiveRepairs()
                }
        }
    }

    // --- Repair Financials ---

    fun saveRepairFinancials(
        repairId: String,
        parts: List<RepairPart>,
        laborEntries: List<LaborEntry>,
        chargedAmount: Double,
        onComplete: (Boolean) -> Unit
    ) {
        FirebaseRepository.saveRepairFinancials(repairId, parts, laborEntries, chargedAmount)
            .addOnCompleteListener { onComplete(it.isSuccessful) }
    }

    fun saveMechanicRates(rates: Map<String, Double>, onComplete: (Boolean) -> Unit) {
        FirebaseRepository.saveMechanicRates(rates)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    // Refresh profile so rates are up-to-date in memory
                    loadShopProfile()
                }
                onComplete(task.isSuccessful)
            }
    }

    // --- Profile & Mechanic Management ---

    fun loadShopProfile() {
        _loading.value = true
        val shopId = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getUserDetails(shopId) { user ->
            _loading.value = false
            _shopProfile.value = user
        }
    }

    fun saveBannerImage(base64: String, onComplete: (Boolean) -> Unit) {
        _loading.value = true
        val currentProfile = _shopProfile.value ?: User()
        val updatedProfile = currentProfile.copy(bannerURL = base64)
        FirebaseRepository.saveUserDetails(updatedProfile)
            .addOnCompleteListener { task ->
                _loading.value = false
                if (task.isSuccessful) _shopProfile.value = updatedProfile
                onComplete(task.isSuccessful)
            }
    }

    fun saveShopProfile(
        shopName: String,
        contact: String,
        latitude: Double,
        longitude: Double,
        description: String = "",
        specializations: List<String> = emptyList(),
        onComplete: (Boolean) -> Unit
    ) {
        _loading.value = true
        val currentProfile = _shopProfile.value ?: User()
        val updatedProfile = currentProfile.copy(
            shopName = shopName,
            contact = contact,
            latitude = latitude,
            longitude = longitude,
            description = description,
            specializations = specializations
        )

        FirebaseRepository.saveUserDetails(updatedProfile)
            .addOnCompleteListener { task ->
                _loading.value = false
                if (task.isSuccessful) {
                    _shopProfile.value = updatedProfile
                }
                onComplete(task.isSuccessful)
            }
    }

    fun addMechanic(name: String, onComplete: (Boolean) -> Unit) {
        if (name.isBlank()) {
            onComplete(false)
            return
        }

        _loading.value = true
        val currentProfile = _shopProfile.value ?: return
        val updatedMechanics = currentProfile.mechanicsList.toMutableList().apply {
            add(name)
        }
        val updatedProfile = currentProfile.copy(mechanicsList = updatedMechanics)

        FirebaseRepository.saveUserDetails(updatedProfile)
            .addOnCompleteListener { task ->
                _loading.value = false
                if (task.isSuccessful) {
                    _shopProfile.value = updatedProfile
                }
                onComplete(task.isSuccessful)
            }
    }

    // --- Chats (Shop Side) ---

    fun loadChats() {
        val uid = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getChats(uid) { list ->
            _chats.value = list
        }
    }

    fun loadMessages(chatId: String) {
        FirebaseRepository.getMessages(chatId) { list ->
            _messages.value = list
        }
    }

    fun sendMessage(chatId: String, text: String) {
        val uid = FirebaseRepository.currentUser?.uid ?: return
        val message = Message(
            senderId = uid,
            text = text,
            timestamp = System.currentTimeMillis()
        )
        FirebaseRepository.sendMessage(chatId, message)
    }

    // ── Receipt builder ──────────────────────────────

    private fun buildReceiptMessage(
        doc: com.google.firebase.firestore.DocumentSnapshot,
        shopName: String,
        carModel: String,
        problem: String
    ): String {
        @Suppress("UNCHECKED_CAST")
        val partsList = doc.get("parts") as? List<Map<*, *>> ?: emptyList()
        val charged   = doc.getDouble("chargedAmount")

        val sb = StringBuilder()
        sb.appendLine("🔔 Your car is ready for pickup!")
        sb.appendLine()
        sb.appendLine("─────────────────────")
        sb.appendLine("🧾 FINAL RECEIPT")
        sb.appendLine("─────────────────────")
        sb.appendLine("🏪 $shopName")
        sb.appendLine("🚗 $carModel")
        sb.appendLine("🔧 $problem")
        sb.appendLine()

        if (partsList.isNotEmpty()) {
            sb.appendLine("PEÇAS")
            var partTotal = 0.0
            partsList.forEach { part ->
                val name  = part["name"] as? String ?: "Peça"
                val qty   = (part["quantity"] as? Long)?.toInt() ?: 1
                val unit  = (part["unitCost"] as? Double) ?: ((part["unitCost"] as? Long)?.toDouble() ?: 0.0)
                val total = qty * unit
                partTotal += total
                sb.appendLine("  • $name × $qty  =  €${String.format("%.2f", total)}")
            }
            sb.appendLine("  Subtotal: €${String.format("%.2f", partTotal)}")
            sb.appendLine()
        }

        sb.appendLine("─────────────────────")
        if (charged != null) {
            sb.appendLine("💶 TOTAL CHARGED:  €${String.format("%.2f", charged)}")
        } else {
            val fallback = doc.getDouble("price") ?: 0.0
            sb.appendLine("💶 TOTAL:  €${String.format("%.2f", fallback)}")
        }
        sb.appendLine("─────────────────────")
        sb.appendLine()
        sb.append("See you soon! 👋")

        return sb.toString()
    }
}
