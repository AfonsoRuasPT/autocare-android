package com.autocare.ui.client

import android.content.Context
import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autocare.common.Utility
import com.autocare.data.models.Car
import com.autocare.data.models.Chat
import com.autocare.data.models.GlobalPriceIndex
import com.autocare.data.models.MaintenanceRecord
import com.autocare.data.models.Message
import com.autocare.data.models.User
import com.autocare.data.repository.FirebaseRepository
import com.autocare.data.repository.GeminiRepository
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.launch

class ClientViewModel : ViewModel() {

    private val _loading = MutableLiveData<Boolean>()
    val loading: LiveData<Boolean> get() = _loading

    private val _cars = MutableLiveData<List<Car>>()
    val cars: LiveData<List<Car>> get() = _cars

    private val _logs = MutableLiveData<List<MaintenanceRecord>>()
    val logs: LiveData<List<MaintenanceRecord>> get() = _logs

    private val _recommendations = MutableLiveData<List<ShopRecommendation>>()
    val recommendations: LiveData<List<ShopRecommendation>> get() = _recommendations

    private val _activeRepair = MutableLiveData<DocumentSnapshot?>()
    val activeRepair: LiveData<DocumentSnapshot?> get() = _activeRepair

    private val _activeRepairsList = MutableLiveData<List<DocumentSnapshot>>()
    val activeRepairsList: LiveData<List<DocumentSnapshot>> get() = _activeRepairsList

    private val _chats = MutableLiveData<List<Chat>>()
    val chats: LiveData<List<Chat>> get() = _chats

    private val _messages = MutableLiveData<List<Message>>()
    val messages: LiveData<List<Message>> get() = _messages

    // Geolocation defaults to Lisbon, PT
    var clientLatitude: Double = 38.7223
    var clientLongitude: Double = -9.1393

    // Selected car ID for active tracking tab
    var selectedCarIdForTracking: String = ""

    // Pre-fill values for Find Shops tab (set when user taps a badge alert)
    var pendingSearchCar: String = ""   // "Make Model"
    var pendingSearchIssue: String = "" // e.g. "Troca de pneus" or "Revisão geral"

    init {
        loadClientLocation()
    }

    private fun loadClientLocation() {
        FirebaseRepository.getCurrentUserDetails { profile ->
            if (profile != null) {
                profile.latitude?.let { clientLatitude = it }
                profile.longitude?.let { clientLongitude = it }
            }
        }
    }

    // --- Garage Car Management ---

    fun loadCars() {
        _loading.value = true
        val ownerId = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getCars(ownerId) { list ->
            _loading.value = false
            _cars.value = list
        }
    }

    fun saveCarProfile(context: Context, car: Car, imageUri: Uri?, onComplete: (Boolean) -> Unit) {
        _loading.value = true
        if (imageUri != null) {
            FirebaseRepository.uploadCarImage(context, imageUri, { downloadUrl ->
                val updatedCar = car.copy(imageURL = downloadUrl)
                saveCarToFirestore(updatedCar, onComplete)
            }, {
                _loading.value = false
                onComplete(false)
            })
        } else {
            saveCarToFirestore(car, onComplete)
        }
    }

    fun deleteCar(carId: String, onComplete: (Boolean) -> Unit) {
        _loading.value = true
        FirebaseRepository.deleteCar(carId).addOnCompleteListener { task ->
            _loading.value = false
            onComplete(task.isSuccessful)
            if (task.isSuccessful) loadCars()
        }
    }

    private fun saveCarToFirestore(car: Car, onComplete: (Boolean) -> Unit) {
        if (car.id.isEmpty()) {
            FirebaseRepository.addCar(car).addOnCompleteListener { task ->
                _loading.value = false
                onComplete(task.isSuccessful)
                loadCars()
            }
        } else {
            FirebaseRepository.updateCar(car).addOnCompleteListener { task ->
                _loading.value = false
                onComplete(task.isSuccessful)
                loadCars()
            }
        }
    }

    // --- Warning Evaluations (Tires & Revisions) ---

    fun checkTireAlert(car: Car): Boolean {
        // Warning: Tire change needed if mileage diff > 10,000 km or > 3 years
        // Only trigger mileage check if user has actually set the last tire change mileage
        val mileageLimit = 10000
        val timeLimitMs = 3L * 365 * 24 * 3600 * 1000L
        val mileageDiff = car.mileage - car.lastTireChangeMileage
        val timeDiff = System.currentTimeMillis() - car.lastTireChangeDate
        val mileageAlert = car.lastTireChangeMileage > 0 && mileageDiff >= mileageLimit
        val timeAlert = car.lastTireChangeDate > 0L && timeDiff >= timeLimitMs
        return mileageAlert || timeAlert
    }

    fun checkRevisionAlert(car: Car): Boolean {
        // Warning: Revision needed if mileage diff > 15,000 km or > 1 year
        // Only trigger mileage check if user has actually set the last revision mileage
        val mileageLimit = 15000
        val timeLimitMs = 365L * 24 * 3600 * 1000L
        val mileageDiff = car.mileage - car.lastRevisionMileage
        val timeDiff = System.currentTimeMillis() - car.lastRevisionDate
        val mileageAlert = car.lastRevisionMileage > 0 && mileageDiff >= mileageLimit
        val timeAlert = car.lastRevisionDate > 0L && timeDiff >= timeLimitMs
        return mileageAlert || timeAlert
    }

    // --- Maintenance Logs ---

    fun loadLogs(carId: String) {
        _loading.value = true
        FirebaseRepository.getMaintenanceRecords(carId) { list ->
            _loading.value = false
            _logs.value = list
        }
    }

    /**
     * AI scan receipt using Gemini multimodal endpoint
     */
    fun scanReceiptAndAddLog(context: Context, carId: String, imageUri: Uri, onResult: (Boolean, String) -> Unit) {
        _loading.value = true
        viewModelScope.launch {
            try {
                // 1. Analyze receipt using Gemini
                val receipt = GeminiRepository.analyzeReceipt(context, imageUri)
                
                // 2. Fetch car details to get the model name
                FirebaseRepository.getCar(carId) { car ->
                    if (car == null) {
                        _loading.value = false
                        onResult(false, "Car not found")
                        return@getCar
                    }

                    // 3. Find matching shop from Firestore user profiles
                    FirebaseRepository.getAllShops { shops ->
                        val matchedShop = shops.find { 
                            it.shopName?.contains(receipt.shop, ignoreCase = true) == true ||
                            receipt.shop.contains(it.shopName ?: "", ignoreCase = true)
                        }
                        
                        val shopId = matchedShop?.uid ?: "unknown_shop_id"
                        val shopName = matchedShop?.shopName ?: receipt.shop
                        val shopLat = matchedShop?.latitude ?: 38.7223
                        val shopLng = matchedShop?.longitude ?: -9.1393

                        // 4. Upload receipt image to storage if needed
                        FirebaseRepository.uploadCarImage(context, imageUri, { imageDownloadUrl ->
                            val record = MaintenanceRecord(
                                carId = carId,
                                problem = receipt.problem,
                                cost = receipt.cost,
                                shopId = shopId,
                                shopName = shopName,
                                date = System.currentTimeMillis(),
                                imageURL = imageDownloadUrl
                            )

                            // 5. Save record in database and update car mileage
                            FirebaseRepository.addMaintenanceRecord(record, car.mileage).addOnCompleteListener { logTask ->
                                if (logTask.isSuccessful) {
                                    // 6. Write to Global Price Index for sorting search recommendations
                                    val index = GlobalPriceIndex(
                                        problem = receipt.problem,
                                        carModel = "${car.make} ${car.model}".trim(),
                                        averageCost = receipt.cost,
                                        shopId = shopId,
                                        shopName = shopName,
                                        locationLat = shopLat,
                                        locationLng = shopLng
                                    )
                                    FirebaseRepository.saveToGlobalPriceIndex(index).addOnCompleteListener {
                                        _loading.value = false
                                        onResult(true, "Successfully scanned and logged!")
                                        loadLogs(carId)
                                    }
                                } else {
                                    _loading.value = false
                                    onResult(false, "Failed to write record")
                                }
                            }
                        }, { uploadError ->
                            _loading.value = false
                            onResult(false, "Image upload failed: ${uploadError.localizedMessage}")
                        })
                    }
                }
            } catch (e: Exception) {
                _loading.value = false
                onResult(false, "Scan error: ${e.localizedMessage}")
            }
        }
    }

    // --- Search & Recommendations Logic ---

    data class ShopRecommendation(
        val shopId: String,
        val shopName: String,
        val cost: Double,
        val priorityLevel: Int, // 1 = Specific Model & Problem, 2 = Problem (any model), 3 = Shop Average Overall
        val matchedProblem: String,
        val matchedModel: String,
        val distance: Double,
        val latitude: Double,
        val longitude: Double
    )

    /** Load all shops within 20 km sorted by distance — shown by default before any search. */
    fun loadNearbyShops() {
        _loading.value = true
        FirebaseRepository.getAllShops { shops ->
            val userLat = clientLatitude
            val userLng = clientLongitude
            val nearby = shops
                .map { shop ->
                    val distance = Utility.calculateDistance(
                        userLat, userLng,
                        shop.latitude ?: 38.7223,
                        shop.longitude ?: -9.1393
                    )
                    ShopRecommendation(
                        shopId = shop.uid,
                        shopName = shop.shopName ?: shop.name,
                        cost = 0.0,
                        priorityLevel = 3,
                        matchedProblem = "Nearby",
                        matchedModel = "",
                        distance = distance,
                        latitude = shop.latitude ?: 38.7223,
                        longitude = shop.longitude ?: -9.1393
                    )
                }
                .filter { it.distance <= 20.0 }
                .sortedBy { it.distance }
            _loading.value = false
            _recommendations.value = nearby
        }
    }

    fun searchRecommendations(carModel: String, problem: String) {
        _loading.value = true
        // 1. Query price indices matching problem
        FirebaseRepository.getGlobalPriceIndex(problem) { logs ->
            // 2. Fetch all shops to calculate fallback average overall if problem match is scarce
            FirebaseRepository.getAllShops { shops ->
                
                val userLat = clientLatitude
                val userLng = clientLongitude

                // 3. Filter logs/shops within 20km
                val recommendationsList = mutableListOf<ShopRecommendation>()

                // Group prices by shop
                val logsByShop = logs.groupBy { it.shopId }

                shops.forEach { shop ->
                    val distance = Utility.calculateDistance(userLat, userLng, shop.latitude ?: 38.7223, shop.longitude ?: -9.1393)
                    
                    // Filter: Only local shops (within 20 km)
                    if (distance <= 20.0) {
                        val shopLogs = logsByShop[shop.uid]

                        if (!shopLogs.isNullOrEmpty()) {
                            // Try to find direct model match
                            val specificModelMatch = shopLogs.find { it.carModel.equals(carModel, ignoreCase = true) }
                            
                            if (specificModelMatch != null) {
                                // Priority 1: Cheapest for this specific model & problem
                                recommendationsList.add(
                                    ShopRecommendation(
                                        shopId = shop.uid,
                                        shopName = shop.shopName ?: "Shop",
                                        cost = specificModelMatch.averageCost,
                                        priorityLevel = 1,
                                        matchedProblem = problem,
                                        matchedModel = carModel,
                                        distance = distance,
                                        latitude = shop.latitude ?: 38.7223,
                                        longitude = shop.longitude ?: -9.1393
                                    )
                                )
                            } else {
                                // Priority 2: Cheapest for this problem (any model)
                                val bestProblemCost = shopLogs.minByOrNull { it.averageCost }
                                    ?: return@forEach
                                recommendationsList.add(
                                    ShopRecommendation(
                                        shopId = shop.uid,
                                        shopName = shop.shopName ?: "Shop",
                                        cost = bestProblemCost.averageCost,
                                        priorityLevel = 2,
                                        matchedProblem = problem,
                                        matchedModel = bestProblemCost.carModel,
                                        distance = distance,
                                        latitude = shop.latitude ?: 38.7223,
                                        longitude = shop.longitude ?: -9.1393
                                    )
                                )
                            }
                        } else {
                            // Priority 3: Cheapest overall (No direct problem logged, mock generic shop average or default lookup)
                            // We calculate shop average overall cost from any database items if exist, else default baseline
                            recommendationsList.add(
                                ShopRecommendation(
                                    shopId = shop.uid,
                                    shopName = shop.shopName ?: "Shop",
                                    cost = 250.00, // Baseline fallback average overall
                                    priorityLevel = 3,
                                    matchedProblem = "General Service",
                                    matchedModel = "Any Model",
                                    distance = distance,
                                    latitude = shop.latitude ?: 38.7223,
                                    longitude = shop.longitude ?: -9.1393
                                )
                            )
                        }
                    }
                }

                // 4. Sort: Priority 1 -> Priority 2 -> Priority 3, then by cheapest cost
                val sorted = recommendationsList.sortedWith(
                    compareBy<ShopRecommendation> { it.priorityLevel }
                        .thenBy { it.cost }
                ).take(4) // Recommend ~4 shops

                _loading.value = false
                _recommendations.value = sorted
            }
        }
    }

    // --- Repair Tracking ---

    fun loadActiveRepairTracking(carId: String) {
        _loading.value = true
        FirebaseRepository.getRepairTrackingForCar(carId) { doc ->
            _loading.value = false
            _activeRepair.value = doc
        }
    }

    fun loadActiveRepairTrackingForClient(clientId: String) {
        _loading.value = true
        FirebaseRepository.getRepairTrackingForClient(clientId) { doc ->
            _loading.value = false
            if (doc != null) {
                val carId = doc.getString("carId") ?: ""
                if (carId.isNotEmpty()) {
                    selectedCarIdForTracking = carId
                }
            }
            _activeRepair.value = doc
        }
    }

    fun loadAllActiveRepairTrackingForClient(clientId: String, onComplete: () -> Unit = {}) {
        _loading.value = true
        FirebaseRepository.getAllRepairTrackingForClient(clientId) { list ->
            _loading.value = false
            _activeRepairsList.value = list
            onComplete()
        }
    }


    // --- Chat Flow ---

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

    @Suppress("UNUSED_PARAMETER")
    fun startChatWithShop(shopId: String, shopName: String, onChatStarted: (String) -> Unit) {
        val uid = FirebaseRepository.currentUser?.uid ?: return
        FirebaseRepository.getOrCreateChat(listOf(uid, shopId)) { chatId ->
            onChatStarted(chatId)
        }
    }
}
