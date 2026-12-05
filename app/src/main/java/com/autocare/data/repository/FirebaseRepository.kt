package com.autocare.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.autocare.data.models.Car
import com.autocare.data.models.Chat
import com.autocare.data.models.GlobalPriceIndex
import com.autocare.data.models.MaintenanceRecord
import com.autocare.data.models.Message
import com.autocare.data.models.User
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
object FirebaseRepository {

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val firestore: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    val currentUser: FirebaseUser? get() = auth.currentUser

    // Collection References
    private val usersCollection: CollectionReference get() = firestore.collection("users")
    private val carsCollection: CollectionReference get() = firestore.collection("cars")
    private val globalPriceCollection: CollectionReference get() = firestore.collection("global_price_index")
    private val chatsCollection: CollectionReference get() = firestore.collection("chats")
    private val repairsCollection: CollectionReference get() = firestore.collection("repairs")

    // --- Authentication ---

    fun isEmailVerified(): Boolean {
        auth.currentUser?.reload()
        return auth.currentUser?.isEmailVerified ?: false
    }

    fun sendEmailVerification(): Task<Void> {
        return auth.currentUser?.sendEmailVerification() ?: Tasks.forException(Exception("No user logged in"))
    }

    fun logout() {
        auth.signOut()
    }

    // --- User Roles & Profiles ---

    fun saveUserDetails(user: User): Task<Void> {
        val uid = auth.currentUser?.uid ?: return Tasks.forException(Exception("No user logged in"))
        val userWithUid = user.copy(uid = uid)
        return usersCollection.document(uid).set(userWithUid)
    }

    fun getUserDetails(uid: String, onResult: (User?) -> Unit) {
        usersCollection.document(uid).get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    onResult(doc.toObject(User::class.java))
                } else {
                    onResult(null)
                }
            }
            .addOnFailureListener {
                onResult(null)
            }
    }

    fun getCurrentUserDetails(onResult: (User?) -> Unit) {
        val uid = auth.currentUser?.uid
        if (uid != null) {
            getUserDetails(uid, onResult)
        } else {
            onResult(null)
        }
    }

    // --- Cars / Garage ---

    fun getCars(ownerId: String, onResult: (List<Car>) -> Unit) {
        carsCollection.whereEqualTo("ownerId", ownerId).get()
            .addOnSuccessListener { snapshots ->
                val cars = snapshots.documents.mapNotNull { it.toObject(Car::class.java)?.copy(id = it.id) }
                onResult(cars)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    fun addCar(car: Car): Task<Void> {
        val ownerId = auth.currentUser?.uid ?: return Tasks.forException(Exception("No user logged in"))
        val docRef = carsCollection.document()
        val carWithId = car.copy(id = docRef.id, ownerId = ownerId)
        return docRef.set(carWithId)
    }

    fun updateCar(car: Car): Task<Void> {
        return carsCollection.document(car.id).set(car)
    }

    fun getCar(carId: String, onResult: (Car?) -> Unit) {
        carsCollection.document(carId).get()
            .addOnSuccessListener { doc ->
                onResult(doc.toObject(Car::class.java)?.copy(id = doc.id))
            }
            .addOnFailureListener {
                onResult(null)
            }
    }

    // --- Maintenance Records ---

    fun getMaintenanceRecords(carId: String, onResult: (List<MaintenanceRecord>) -> Unit) {
        firestore.collection("maintenance_records")
            .whereEqualTo("carId", carId)
            .orderBy("date", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { snapshots ->
                val logs = snapshots.documents.mapNotNull { it.toObject(MaintenanceRecord::class.java)?.copy(id = it.id) }
                onResult(logs)
            }
            .addOnFailureListener {
                // In case index is missing, try loading without order by
                firestore.collection("maintenance_records")
                    .whereEqualTo("carId", carId)
                    .get()
                    .addOnSuccessListener { snapshots ->
                        val logs = snapshots.documents.mapNotNull { it.toObject(MaintenanceRecord::class.java)?.copy(id = it.id) }
                        onResult(logs.sortedByDescending { it.date })
                    }
                    .addOnFailureListener {
                        onResult(emptyList())
                    }
            }
    }

    fun addMaintenanceRecord(record: MaintenanceRecord, carMileage: Int): Task<Void> {
        val docRef = firestore.collection("maintenance_records").document()
        val recordWithId = record.copy(id = docRef.id)
        
        // 1. Save Maintenance Record
        val saveRecordTask = docRef.set(recordWithId)

        // 2. Update Car Mileage
        val updateCarTask = carsCollection.document(record.carId).update("mileage", carMileage)

        return Tasks.whenAll(saveRecordTask, updateCarTask)
    }

    fun deleteMaintenanceRecord(recordId: String): Task<Void> {
        return firestore.collection("maintenance_records").document(recordId).delete()
    }

    fun deleteCar(carId: String): Task<Void> {
        return carsCollection.document(carId).delete()
    }

    fun saveToGlobalPriceIndex(index: GlobalPriceIndex): Task<Void> {
        val docRef = globalPriceCollection.document()
        return docRef.set(index.copy(id = docRef.id))
    }

    // --- Recommendations Query ---

    fun getGlobalPriceIndex(problem: String, onResult: (List<GlobalPriceIndex>) -> Unit) {
        globalPriceCollection.whereEqualTo("problem", problem).get()
            .addOnSuccessListener { snapshots ->
                val indexList = snapshots.documents.mapNotNull { it.toObject(GlobalPriceIndex::class.java) }
                onResult(indexList)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    fun getAllShops(onResult: (List<User>) -> Unit) {
        usersCollection.whereEqualTo("role", "SHOP").get()
            .addOnSuccessListener { snapshots ->
                val shops = snapshots.documents.mapNotNull { it.toObject(User::class.java) }
                onResult(shops)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    // --- Active Repairs / Tracking ---

    fun getRepairTrackingForCar(carId: String, onResult: (DocumentSnapshot?) -> Unit) {
        repairsCollection.whereEqualTo("carId", carId).get()
            .addOnSuccessListener { snapshots ->
                if (!snapshots.isEmpty) {
                    // Filter out completed (PICKED_UP) repairs — only return active ones
                    val active = snapshots.documents.filter {
                        it.getString("status")?.uppercase() != "PICKED_UP"
                    }
                    if (active.isEmpty()) {
                        onResult(null)
                        return@addOnSuccessListener
                    }
                    // Return most recent active repair
                    val sorted = active.sortedByDescending {
                        it.getLong("updatedAt") ?: it.getLong("timestamp") ?: 0L
                    }
                    onResult(sorted.first())
                } else {
                    onResult(null)
                }
            }
            .addOnFailureListener {
                onResult(null)
            }
    }

    fun getRepairTrackingForClient(clientId: String, onResult: (DocumentSnapshot?) -> Unit) {
        repairsCollection.whereEqualTo("clientId", clientId).get()
            .addOnSuccessListener { snapshots ->
                if (!snapshots.isEmpty) {
                    val sortedDocs = snapshots.documents.sortedByDescending {
                        it.getLong("timestamp") ?: 0L
                    }
                    onResult(sortedDocs.first())
                } else {
                    onResult(null)
                }
            }
            .addOnFailureListener {
                onResult(null)
            }
    }

    fun getAllRepairTrackingForClient(clientId: String, onResult: (List<DocumentSnapshot>) -> Unit) {
        repairsCollection.whereEqualTo("clientId", clientId).get()
            .addOnSuccessListener { snapshots ->
                if (!snapshots.isEmpty) {
                    val sortedDocs = snapshots.documents
                        .filter { it.getString("status")?.uppercase() != "PICKED_UP" }
                        .sortedByDescending { it.getLong("timestamp") ?: 0L }
                    onResult(sortedDocs)
                } else {
                    onResult(emptyList())
                }
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }


    fun updateRepairStatus(repairId: String, newStatus: String): Task<Void> {
        val updates = mutableMapOf<String, Any>(
            "status" to newStatus,
            "updatedAt" to System.currentTimeMillis()
        )
        if (newStatus.uppercase() == "PICKED_UP") {
            updates["pickedUpAt"] = System.currentTimeMillis()
            // Auto-clear tire/revision alert on the car when the repair is completed
            repairsCollection.document(repairId).get().addOnSuccessListener { doc ->
                val carId    = doc.getString("carId") ?: return@addOnSuccessListener
                val problem  = (doc.getString("problem") ?: "").lowercase()
                val repType  = (doc.getString("repairType") ?: "").lowercase()
                val combined = "$problem $repType"
                val now      = System.currentTimeMillis()

                val tireKeywords     = listOf("pneu", "tire", "tyre", "borracha")
                val revisionKeywords = listOf("revisão", "revisao", "revision", "inspecção", "inspecao", "service")

                getCar(carId) { car ->
                    val carFields = mutableMapOf<String, Any>()
                    if (tireKeywords.any { combined.contains(it) }) {
                        carFields["lastTireChangeMileage"] = car?.mileage ?: 0
                        carFields["lastTireChangeDate"]    = now
                    }
                    if (revisionKeywords.any { combined.contains(it) }) {
                        carFields["lastRevisionMileage"] = car?.mileage ?: 0
                        carFields["lastRevisionDate"]    = now
                    }
                    if (carFields.isNotEmpty()) {
                        carsCollection.document(carId).update(carFields)
                    }
                }
            }
        }
        return repairsCollection.document(repairId).update(updates)
    }

    /** All non-PICKED_UP repairs for this shop (active dashboard). */
    fun getActiveRepairsForShop(shopId: String, onResult: (List<DocumentSnapshot>) -> Unit) {
        repairsCollection.whereEqualTo("shopId", shopId).get()
            .addOnSuccessListener { snapshots ->
                val active = snapshots.documents.filter {
                    it.getString("status")?.uppercase() != "PICKED_UP"
                }
                onResult(active)
            }
            .addOnFailureListener { onResult(emptyList()) }
    }

    /** All repairs for this shop regardless of status (for financials overview). */
    fun getAllRepairsForShop(shopId: String, onResult: (List<DocumentSnapshot>) -> Unit) {
        repairsCollection.whereEqualTo("shopId", shopId).get()
            .addOnSuccessListener { snapshots ->
                val all = snapshots.documents
                    .sortedByDescending { it.getLong("updatedAt") ?: it.getLong("timestamp") ?: 0L }
                onResult(all)
            }
            .addOnFailureListener { onResult(emptyList()) }
    }

    /** Repairs marked PICKED_UP for this shop (history). */
    fun getPickedUpRepairsForShop(shopId: String, onResult: (List<DocumentSnapshot>) -> Unit) {
        repairsCollection.whereEqualTo("shopId", shopId).get()
            .addOnSuccessListener { snapshots ->
                val history = snapshots.documents
                    .filter { it.getString("status")?.uppercase() == "PICKED_UP" }
                    .sortedByDescending { it.getLong("updatedAt") ?: it.getLong("timestamp") ?: 0L }
                onResult(history)
            }
            .addOnFailureListener { onResult(emptyList()) }
    }

    // --- Repair Financials ---

    /** Saves parts, labor entries, and charged amount to a repair document. */
    fun saveRepairFinancials(
        repairId: String,
        parts: List<com.autocare.data.models.RepairPart>,
        laborEntries: List<com.autocare.data.models.LaborEntry>,
        chargedAmount: Double
    ): Task<Void> {
        return repairsCollection.document(repairId).update(
            mapOf(
                "parts"         to parts.map { it.toMap() },
                "laborEntries"  to laborEntries.map { it.toMap() },
                "chargedAmount" to chargedAmount
            )
        )
    }

    /** Saves the mechanic hourly rates to the shop's user document. */
    fun saveMechanicRates(rates: Map<String, Double>): Task<Void> {
        val uid = auth.currentUser?.uid ?: return Tasks.forException(Exception("No user"))
        return usersCollection.document(uid).update("mechanicRates", rates)
    }

    fun deleteRepair(repairId: String): Task<Void> {
        return repairsCollection.document(repairId).delete()
    }

    fun getRepair(repairId: String, onResult: (DocumentSnapshot?) -> Unit) {
        // Force server fetch so we always get the latest chargedAmount / financials data
        repairsCollection.document(repairId)
            .get(com.google.firebase.firestore.Source.SERVER)
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    onResult(doc)
                } else {
                    onResult(null)
                }
            }
            .addOnFailureListener {
                // Fallback to cache if server unreachable
                repairsCollection.document(repairId).get()
                    .addOnSuccessListener { doc -> onResult(if (doc.exists()) doc else null) }
                    .addOnFailureListener { onResult(null) }
            }
    }

    fun updateRepairFields(repairId: String, fields: Map<String, Any>): Task<Void> {
        return repairsCollection.document(repairId).update(fields)
    }

    fun createActiveRepair(repairData: Map<String, Any>): Task<Void> {
        val docRef = repairsCollection.document()
        val dataWithId = repairData.toMutableMap()
        dataWithId["id"] = docRef.id
        return docRef.set(dataWithId)
    }

    // --- Real-time Chats ---

    fun getChats(userId: String, onResult: (List<Chat>) -> Unit) {
        chatsCollection.whereArrayContains("participants", userId)
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    onResult(emptyList())
                    return@addSnapshotListener
                }
                val chats = snapshots?.documents?.mapNotNull { it.toObject(Chat::class.java)?.copy(id = it.id) }
                onResult(chats?.sortedByDescending { it.lastMessageTime } ?: emptyList())
            }
    }

    fun getOrCreateChat(participants: List<String>, onResult: (String) -> Unit) {
        val sortedParticipants = participants.sorted()
        chatsCollection.whereEqualTo("participants", sortedParticipants).get()
            .addOnSuccessListener { snapshots ->
                if (!snapshots.isEmpty) {
                    onResult(snapshots.documents.first().id)
                } else {
                    val newChatRef = chatsCollection.document()
                    val newChat = Chat(
                        id = newChatRef.id,
                        participants = sortedParticipants,
                        lastMessage = "Conversation started",
                        lastMessageTime = System.currentTimeMillis()
                    )
                    newChatRef.set(newChat).addOnSuccessListener {
                        onResult(newChatRef.id)
                    }
                }
            }
    }

    fun getMessages(chatId: String, onResult: (List<Message>) -> Unit) {
        chatsCollection.document(chatId).collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    onResult(emptyList())
                    return@addSnapshotListener
                }
                val messages = snapshots?.documents?.mapNotNull { it.toObject(Message::class.java) }
                onResult(messages ?: emptyList())
            }
    }

    fun sendMessage(chatId: String, message: Message): Task<Void> {
        val msgRef = chatsCollection.document(chatId).collection("messages").document()
        val saveMsgTask = msgRef.set(message)
        
        val tcs = com.google.android.gms.tasks.TaskCompletionSource<Void>()
        chatsCollection.document(chatId).get().addOnSuccessListener { doc ->
            val participants = doc.get("participants") as? List<String> ?: emptyList()
            val unseenList = participants.filter { it != message.senderId }
            chatsCollection.document(chatId).update(
                mapOf(
                    "lastMessage" to message.text,
                    "lastMessageTime" to message.timestamp,
                    "unseenBy" to unseenList
                )
            ).addOnCompleteListener { task ->
                if (task.isSuccessful) tcs.setResult(null) else tcs.setException(task.exception ?: Exception("Update failed"))
            }
        }.addOnFailureListener { e ->
            tcs.setException(e)
        }
        
        return Tasks.whenAll(saveMsgTask, tcs.task)
    }

    fun markChatAsSeen(chatId: String, userId: String) {
        chatsCollection.document(chatId).get().addOnSuccessListener { doc ->
            val unseenList = doc.get("unseenBy") as? List<String> ?: emptyList()
            if (unseenList.contains(userId)) {
                val updatedList = unseenList.filter { it != userId }
                chatsCollection.document(chatId).update("unseenBy", updatedList)
            }
        }
    }

    // --- Firebase Storage Image Upload ---

    fun uploadCarImage(context: Context, imageUri: Uri, onSuccess: (String) -> Unit, onFailure: (Exception) -> Unit) {
        try {
            val inputStream = context.contentResolver.openInputStream(imageUri)
                ?: return onFailure(Exception("Cannot open image"))
            val original = BitmapFactory.decodeStream(inputStream)
            inputStream.close()

            // Resize to max 400×400 to stay well within Firestore 1 MB doc limit
            val maxDim = 400
            val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
            val scaled = Bitmap.createScaledBitmap(
                original,
                (original.width * scale).toInt(),
                (original.height * scale).toInt(),
                true
            )

            val baos = java.io.ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos)
            val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            onSuccess("data:image/jpeg;base64,$base64")
        } catch (e: Exception) {
            onFailure(e)
        }
    }

    fun injectTestData() {
        // 1. Check if global price index is empty
        globalPriceCollection.limit(1).get().addOnSuccessListener { snapshots ->
            if (snapshots.isEmpty) {
                // Populate mock global price index
                val mockPrices = listOf(
                    GlobalPriceIndex("", "Tire Replacement", "Ford Fiesta", 80.0, "mock_shop_1", "Precision Auto Clinic", 38.7300, -9.1450),
                    GlobalPriceIndex("", "Tire Replacement", "Ford Fiesta", 75.0, "mock_shop_2", "Quick Service Center", 38.7150, -9.1300),
                    GlobalPriceIndex("", "Oil Change", "Renault Clio", 50.0, "mock_shop_2", "Quick Service Center", 38.7150, -9.1300),
                    GlobalPriceIndex("", "Oil Change", "Renault Clio", 65.0, "mock_shop_3", "Classic Garage", 38.7400, -9.1200),
                    GlobalPriceIndex("", "Clutch Replacement", "Ford Fiesta", 350.0, "mock_shop_1", "Precision Auto Clinic", 38.7300, -9.1450),
                    GlobalPriceIndex("", "Clutch Replacement", "Ford Fiesta", 420.0, "mock_shop_3", "Classic Garage", 38.7400, -9.1200)
                )
                for (price in mockPrices) {
                    val docRef = globalPriceCollection.document()
                    docRef.set(price.copy(id = docRef.id))
                }
            }
        }

        // 2. Add mock shops to users collection
        val mockShops = listOf(
            User("mock_shop_1", "Precision Auto Clinic", "shop1@autocare.com", "SHOP", "912345678", 38.7300, -9.1450, "Precision Auto Clinic"),
            User("mock_shop_2", "Quick Service Center", "shop2@autocare.com", "SHOP", "987654321", 38.7150, -9.1300, "Quick Service Center"),
            User("mock_shop_3", "Classic Garage", "shop3@autocare.com", "SHOP", "933333333", 38.7400, -9.1200, "Classic Garage")
        )
        for (shop in mockShops) {
            usersCollection.document(shop.uid).set(shop)
        }

        // 3. Register default test users in Firebase Auth if not exists
        // client@autocare.com / 123456
        auth.createUserWithEmailAndPassword("client@autocare.com", "123456")
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result.user?.uid ?: ""
                    val clientUser = User(uid, "John Client", "client@autocare.com", "CLIENT", "911111111", 38.7223, -9.1393, null)
                    usersCollection.document(uid).set(clientUser)
                    
                    // Create a default car for this client so they have data to test immediately!
                    val mockCar = Car(
                        id = "",
                        ownerId = uid,
                        make = "Ford",
                        model = "Fiesta",
                        year = 2018,
                        mileage = 45000,
                        lastTireChangeMileage = 40000,
                        lastTireChangeDate = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 365), // 1 year ago
                        lastRevisionMileage = 35000,
                        lastRevisionDate = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 180) // 6 months ago
                    )
                    val carDocRef = carsCollection.document()
                    carDocRef.set(mockCar.copy(id = carDocRef.id))
                }
            }

        // shop@autocare.com / 123456
        auth.createUserWithEmailAndPassword("shop@autocare.com", "123456")
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result.user?.uid ?: ""
                    val shopUser = User(uid, "Precision Auto Clinic", "shop@autocare.com", "SHOP", "912345678", 38.7300, -9.1450, "Precision Auto Clinic")
                    usersCollection.document(uid).set(shopUser)
                }
            }

        // client2@autocare.com / 123456
        auth.createUserWithEmailAndPassword("client2@autocare.com", "123456")
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result.user?.uid ?: ""
                    val clientUser = User(uid, "Maria Client", "client2@autocare.com", "CLIENT", "922222222", 38.7100, -9.1200, null)
                    usersCollection.document(uid).set(clientUser)
                    
                    val mockCar = Car(
                        id = "",
                        ownerId = uid,
                        make = "Renault",
                        model = "Clio",
                        year = 2019,
                        mileage = 60000,
                        lastTireChangeMileage = 50000,
                        lastTireChangeDate = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 365),
                        lastRevisionMileage = 45000,
                        lastRevisionDate = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 180)
                    )
                    val carDocRef = carsCollection.document()
                    carDocRef.set(mockCar.copy(id = carDocRef.id))
                }
            }

        // shop1@autocare.com / 123456
        auth.createUserWithEmailAndPassword("shop1@autocare.com", "123456")
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result.user?.uid ?: ""
                    val shopUser = User(uid, "Precision Auto Clinic", "shop1@autocare.com", "SHOP", "912345678", 38.7300, -9.1450, "Precision Auto Clinic")
                    usersCollection.document(uid).set(shopUser)
                }
            }

        // shop2@autocare.com / 123456
        auth.createUserWithEmailAndPassword("shop2@autocare.com", "123456")
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result.user?.uid ?: ""
                    val shopUser = User(uid, "Quick Service Center", "shop2@autocare.com", "SHOP", "987654321", 38.7150, -9.1300, "Quick Service Center")
                    usersCollection.document(uid).set(shopUser)
                }
            }

        // shop3@autocare.com / 123456
        auth.createUserWithEmailAndPassword("shop3@autocare.com", "123456")
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = task.result.user?.uid ?: ""
                    val shopUser = User(uid, "Classic Garage", "shop3@autocare.com", "SHOP", "933333333", 38.7400, -9.1200, "Classic Garage")
                    usersCollection.document(uid).set(shopUser)
                }
            }
    }

    fun clearAndReinjectTestData(onComplete: () -> Unit) {
        android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: Started")
        
        var clientUid = "bikpxnHoz9VGHBITeUGeyCdH0wx2"
        var shopUid = "TePqfwy5Zif7zKlRocbVVHfGfM82"
        
        // Read existing UIDs before clearing collections
        usersCollection.get().addOnCompleteListener { task ->
            if (task.isSuccessful && task.result != null) {
                for (doc in task.result) {
                    val email = doc.getString("email")
                    if (email == "client@autocare.com") {
                        clientUid = doc.id
                        android.util.Log.d("AutoCareDebug", "Found existing clientUid: $clientUid")
                    } else if (email == "shop@autocare.com") {
                        shopUid = doc.id
                        android.util.Log.d("AutoCareDebug", "Found existing shopUid: $shopUid")
                    }
                }
            }
            
            val collections = listOf("users", "cars", "global_price_index", "chats", "repairs", "maintenance_records")
            var completedCount = 0

            fun checkFinished(fromCol: String) {
                completedCount++
                android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: checkFinished called from $fromCol, completedCount: $completedCount / ${collections.size}")
                if (completedCount == collections.size) {
                    android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: All collections cleared. Calling reinjectMockData.")
                    reinjectMockData(clientUid, shopUid, onComplete)
                }
            }

            for (colName in collections) {
                android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: Fetching collection $colName")
                val collRef = firestore.collection(colName)
                collRef.get()
                    .addOnSuccessListener { snapshots ->
                        if (snapshots == null || snapshots.isEmpty) {
                            android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: Collection $colName is empty")
                            checkFinished(colName)
                        } else {
                            android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: Collection $colName has ${snapshots.size()} documents. Deleting...")
                            val batch = firestore.batch()
                            for (doc in snapshots.documents) {
                                batch.delete(doc.reference)
                                // If it's a chat, we also need to delete subcollection messages!
                                if (colName == "chats") {
                                    doc.reference.collection("messages").get().addOnSuccessListener { msgSnapshots ->
                                        if (msgSnapshots != null && !msgSnapshots.isEmpty) {
                                            android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: Deleting messages subcollection for chat ${doc.id}")
                                            val subBatch = firestore.batch()
                                            for (msgDoc in msgSnapshots.documents) {
                                                subBatch.delete(msgDoc.reference)
                                            }
                                            subBatch.commit()
                                        }
                                    }
                                }
                            }
                            batch.commit().addOnCompleteListener { task ->
                                android.util.Log.d("AutoCareDebug", "clearAndReinjectTestData: Batch delete completed for $colName, successful: ${task.isSuccessful}")
                                checkFinished(colName)
                            }
                        }
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("AutoCareDebug", "clearAndReinjectTestData: Failed to get collection $colName", e)
                        checkFinished(colName)
                    }
            }
        }
    }

    private fun reinjectMockData(clientUid: String, shopUid: String, onComplete: () -> Unit) {
        android.util.Log.d("AutoCareDebug", "reinjectMockData: Started with clientUid: $clientUid, shopUid: $shopUid")
        // 1. Re-add global price index
        val mockPrices = listOf(
            GlobalPriceIndex("", "Tire Replacement", "Ford Fiesta", 80.0, "mock_shop_1", "Precision Auto Clinic", 38.7300, -9.1450),
            GlobalPriceIndex("", "Tire Replacement", "Ford Fiesta", 75.0, "mock_shop_2", "Quick Service Center", 38.7150, -9.1300),
            GlobalPriceIndex("", "Oil Change", "Renault Clio", 50.0, "mock_shop_2", "Quick Service Center", 38.7150, -9.1300),
            GlobalPriceIndex("", "Oil Change", "Renault Clio", 65.0, "mock_shop_3", "Classic Garage", 38.7400, -9.1200),
            GlobalPriceIndex("", "Clutch Replacement", "Ford Fiesta", 350.0, "mock_shop_1", "Precision Auto Clinic", 38.7300, -9.1450),
            GlobalPriceIndex("", "Clutch Replacement", "Ford Fiesta", 420.0, "mock_shop_3", "Classic Garage", 38.7400, -9.1200)
        )
        val batch = firestore.batch()
        for (price in mockPrices) {
            val docRef = globalPriceCollection.document()
            batch.set(docRef, price.copy(id = docRef.id))
        }

        // 2. Add mock shops
        val mockShops = listOf(
            User("mock_shop_1", "Precision Auto Clinic", "shop1@autocare.com", "SHOP", "912345678", 38.7300, -9.1450, "Precision Auto Clinic"),
            User("mock_shop_2", "Quick Service Center", "shop2@autocare.com", "SHOP", "987654321", 38.7150, -9.1300, "Quick Service Center"),
            User("mock_shop_3", "Classic Garage", "shop3@autocare.com", "SHOP", "933333333", 38.7400, -9.1200, "Classic Garage")
        )
        for (shop in mockShops) {
            val docRef = usersCollection.document(shop.uid)
            batch.set(docRef, shop)
        }

        batch.commit().addOnCompleteListener { task ->
            android.util.Log.d("AutoCareDebug", "reinjectMockData: Baseline database batch commit completed, successful: ${task.isSuccessful}. Now setting up user profiles.")
            var usersSetupCount = 0
            fun checkUsersSetup() {
                usersSetupCount++
                android.util.Log.d("AutoCareDebug", "reinjectMockData: checkUsersSetup called, count: $usersSetupCount / 2")
                if (usersSetupCount == 2) {
                    android.util.Log.d("AutoCareDebug", "reinjectMockData: Finished all reinject mock data setup.")
                    onComplete()
                }
            }

            // Client
            android.util.Log.d("AutoCareDebug", "reinjectMockData: Writing client profile to users collection for uid: $clientUid")
            val clientUser = User(clientUid, "John Client", "client@autocare.com", "CLIENT", "911111111", 38.7223, -9.1393, null)
            usersCollection.document(clientUid).set(clientUser).addOnCompleteListener { clientTask ->
                android.util.Log.d("AutoCareDebug", "reinjectMockData: Client profile set, successful: ${clientTask.isSuccessful}")
                if (clientTask.isSuccessful) {
                    val mockCar = Car(
                        id = "",
                        ownerId = clientUid,
                        make = "Ford",
                        model = "Fiesta",
                        year = 2018,
                        mileage = 45000,
                        lastTireChangeMileage = 40000,
                        lastTireChangeDate = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 365), // 1 year ago
                        lastRevisionMileage = 35000,
                        lastRevisionDate = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 180) // 6 months ago
                    )
                    val carDocRef = carsCollection.document()
                    carDocRef.set(mockCar.copy(id = carDocRef.id)).addOnCompleteListener { carTask ->
                        android.util.Log.d("AutoCareDebug", "reinjectMockData: Client mock car profile set, successful: ${carTask.isSuccessful}")
                        checkUsersSetup()
                    }
                } else {
                    checkUsersSetup()
                }
            }

            // Shop/Mechanic
            android.util.Log.d("AutoCareDebug", "reinjectMockData: Writing shop profile to users collection for uid: $shopUid")
            val shopUser = User(shopUid, "Precision Auto Clinic", "shop@autocare.com", "SHOP", "912345678", 38.7300, -9.1450, "Precision Auto Clinic")
            usersCollection.document(shopUid).set(shopUser).addOnCompleteListener { shopTask ->
                android.util.Log.d("AutoCareDebug", "reinjectMockData: Shop profile set, successful: ${shopTask.isSuccessful}")
                checkUsersSetup()
            }
        }
    }
}

