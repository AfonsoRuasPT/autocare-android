package com.autocare.ui.client

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.R
import com.autocare.common.Utility
import com.autocare.data.models.Car
import com.autocare.data.models.Message
import com.autocare.data.models.User
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentChatMessageBinding
import com.autocare.databinding.ItemMessageReceivedBinding
import com.autocare.databinding.ItemMessageSentBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatMessageFragment : Fragment() {

    companion object {
        private const val VIEW_TYPE_SENT = 1
        private const val VIEW_TYPE_RECEIVED = 2
    }

    private var _binding: FragmentChatMessageBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()
    private val args: ChatMessageFragmentArgs by navArgs()

    private lateinit var messageAdapter: MessageAdapter
    private var chatId: String = ""
    private var resolvedPartnerName: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChatMessageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        chatId = args.chatId
        resolvedPartnerName = args.otherUserName

        binding.chatPartnerName.text = resolvedPartnerName

        if (args.otherUserId.isNotEmpty()) {
            FirebaseRepository.getUserDetails(args.otherUserId) { user ->
                user?.let {
                    val nameToDisplay = if (it.role == "SHOP") it.shopName ?: it.name else it.name
                    binding.chatPartnerName.text = nameToDisplay
                    resolvedPartnerName = nameToDisplay
                }
            }
        }

        binding.backBtn.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.messagesRecyclerView.layoutManager = LinearLayoutManager(requireContext()).apply {
            stackFromEnd = true // Scroll to bottom when keyboard opens
        }

        binding.sendBtn.setOnClickListener {
            sendMessage()
        }

        viewModel.messages.observe(viewLifecycleOwner) { messagesList ->
            messageAdapter = MessageAdapter(messagesList)
            binding.messagesRecyclerView.adapter = messageAdapter
            if (messagesList.isNotEmpty()) {
                binding.messagesRecyclerView.smoothScrollToPosition(messagesList.size - 1)
            }
            if (chatId.isNotEmpty()) {
                FirebaseRepository.currentUser?.uid?.let { uid ->
                    FirebaseRepository.markChatAsSeen(chatId, uid)
                }
            }
        }

        if (chatId.isNotEmpty()) {
            viewModel.loadMessages(chatId)
            FirebaseRepository.currentUser?.uid?.let { uid ->
                FirebaseRepository.markChatAsSeen(chatId, uid)
            }
        }

        // Shop role check: Show/hide create repair proposal button
        FirebaseRepository.getCurrentUserDetails { currentUser ->
            if (currentUser != null && currentUser.role == "SHOP") {
                binding.createRepairBtn.visibility = View.VISIBLE
                binding.createRepairBtn.setOnClickListener {
                    showCreateRepairDialog(args.otherUserId, currentUser)
                }
            }
        }
    }

    private fun showCreateRepairDialog(clientId: String, shopUser: User) {
        binding.progressBar.visibility = View.VISIBLE
        FirebaseRepository.getCars(clientId) { carsList ->
            binding.progressBar.visibility = View.GONE
            if (carsList.isEmpty()) {
                Utility.showToast(requireContext(), "Client has no registered vehicles to initiate a repair.")
                return@getCars
            }
            displayRepairProposalDialog(clientId, shopUser, carsList)
        }
    }

    private fun displayRepairProposalDialog(clientId: String, shopUser: User, carsList: List<Car>) {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_create_repair, null)
        val carSpinner = dialogView.findViewById<androidx.appcompat.widget.AppCompatSpinner>(R.id.car_spinner)
        val repairTypeSpinner = dialogView.findViewById<androidx.appcompat.widget.AppCompatSpinner>(R.id.repair_type_spinner)
        val problemEditText = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.problem_edit_text)
        val priceEditText = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.price_edit_text)

        val carNames = carsList.map { "${it.make} ${it.model} (${it.year})" }
        val spinnerAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, carNames)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        carSpinner.adapter = spinnerAdapter

        // Pre-select the car mentioned in the booking message (e.g. "Veículo: BMW 330e")
        val messages = viewModel.messages.value ?: emptyList()
        val bookingMsg = messages.lastOrNull { it.text.contains("Veículo:") || it.text.contains("Vehicle:") }
        if (bookingMsg != null) {
            val vehicleLine = bookingMsg.text.lines()
                .firstOrNull { it.contains("Veículo:") || it.contains("Vehicle:") } ?: ""
            val mentionedCar = vehicleLine
                .replace("Veículo:", "").replace("Vehicle:", "")
                .replace("🚗", "").trim()
            val bestMatch = carsList.indexOfFirst { car ->
                val fullName = "${car.make} ${car.model}"
                fullName.contains(mentionedCar, ignoreCase = true) ||
                mentionedCar.contains(car.make, ignoreCase = true) ||
                mentionedCar.contains(car.model, ignoreCase = true)
            }
            if (bestMatch >= 0) carSpinner.setSelection(bestMatch)
        }

        // Pre-fill problem from booking message
        if (bookingMsg != null) {
            val problemLine = bookingMsg.text.lines()
                .firstOrNull { it.contains("Problema:") || it.contains("Problem:") } ?: ""
            val mentionedProblem = problemLine
                .replace("Problema:", "").replace("Problem:", "")
                .replace("🔧", "").trim()
            if (mentionedProblem.isNotEmpty()) problemEditText.setText(mentionedProblem)
        }

        val repairCategories = listOf(
            "Revisão Geral (General Service)",
            "Motor (Engine)",
            "Travões (Brakes)",
            "Suspensão & Direção (Suspension & Steering)",
            "Pneus & Alinhamento (Tires & Alignment)",
            "Eletricidade & Eletrónica (Electricity)",
            "Chapa & Pintura (Bodywork)",
            "Outro (Other)"
        )
        val repairTypeAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, repairCategories)
        repairTypeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        repairTypeSpinner.adapter = repairTypeAdapter

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle("Create Repair Proposal")
            .setView(dialogView)
            .setPositiveButton("Send Proposal", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selectedIndex = carSpinner.selectedItemPosition
            if (selectedIndex < 0 || selectedIndex >= carsList.size) {
                Utility.showToast(requireContext(), "Please select a vehicle.")
                return@setOnClickListener
            }
            val selectedCar = carsList[selectedIndex]

            val selectedTypeIndex = repairTypeSpinner.selectedItemPosition
            val repairType = if (selectedTypeIndex >= 0) repairCategories[selectedTypeIndex] else "General"

            val proposedWork = problemEditText.text.toString().trim()
            if (proposedWork.isEmpty()) {
                problemEditText.error = "Please enter proposed work description."
                return@setOnClickListener
            }

            val priceStr = priceEditText.text.toString().trim()
            if (priceStr.isEmpty()) {
                priceEditText.error = "Please enter estimated price."
                return@setOnClickListener
            }
            val price = priceStr.toDoubleOrNull()
            if (price == null || price < 0) {
                priceEditText.error = "Please enter a valid price."
                return@setOnClickListener
            }

            val clientName = resolvedPartnerName
            val repairData = mapOf(
                "carId" to selectedCar.id,
                "clientId" to clientId,
                "clientName" to clientName,
                "carModel" to "${selectedCar.make} ${selectedCar.model}",
                "problem" to proposedWork,
                "repairType" to repairType,
                "price" to price,
                "status" to "PROPOSAL_PENDING",
                "shopId" to shopUser.uid,
                "shopName" to (shopUser.shopName ?: "Mechanic Shop"),
                "timestamp" to System.currentTimeMillis()
            )

            binding.progressBar.visibility = View.VISIBLE
            FirebaseRepository.createActiveRepair(repairData).addOnCompleteListener { task ->
                binding.progressBar.visibility = View.GONE
                if (task.isSuccessful) {
                    Utility.showToast(requireContext(), "Repair proposal initialized successfully!")
                    
                    val proposalMessage = "🛠️ I've initialized a new repair tracking proposal for your ${selectedCar.make} ${selectedCar.model}.\n• Type: $repairType\n• Description: $proposedWork\n• Estimated Price: ${String.format("%.2f", price)} €\n\nPlease review and accept/decline this proposal under your Tracking tab!"
                    if (chatId.isNotEmpty()) {
                        viewModel.sendMessage(chatId, proposalMessage)
                    } else {
                        viewModel.startChatWithShop(clientId, clientName) { newChatId ->
                            chatId = newChatId
                            viewModel.sendMessage(newChatId, proposalMessage)
                        }
                    }
                    dialog.dismiss()
                } else {
                    Utility.showToast(requireContext(), "Failed to initialize repair proposal.")
                }
            }
        }
    }

    private fun sendMessage() {
        val text = binding.messageEditText.text.toString().trim()
        if (text.isEmpty()) return

        if (chatId.isNotEmpty()) {
            viewModel.sendMessage(chatId, text)
            binding.messageEditText.text.clear()
        } else {
            // Handle scenario where chat wasn't pre-created
            viewModel.startChatWithShop(args.otherUserId, resolvedPartnerName) { newChatId ->
                chatId = newChatId
                viewModel.sendMessage(newChatId, text)
                binding.messageEditText.text.clear()
                viewModel.loadMessages(newChatId)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // --- RecyclerView Adapter & ViewHolder for Message Bubbles ---

    private inner class MessageAdapter(private val messagesList: List<Message>) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemViewType(position: Int): Int {
            val currentUid = FirebaseRepository.currentUser?.uid ?: ""
            return if (messagesList[position].senderId == currentUid) {
                VIEW_TYPE_SENT
            } else {
                VIEW_TYPE_RECEIVED
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == VIEW_TYPE_SENT) {
                val binding = ItemMessageSentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
                SentMessageViewHolder(binding)
            } else {
                val binding = ItemMessageReceivedBinding.inflate(LayoutInflater.from(parent.context), parent, false)
                ReceivedMessageViewHolder(binding)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val message = messagesList[position]
            if (holder is SentMessageViewHolder) {
                holder.bind(message)
            } else if (holder is ReceivedMessageViewHolder) {
                holder.bind(message)
            }
        }

        override fun getItemCount(): Int = messagesList.size

        // Sent Message ViewHolder
        inner class SentMessageViewHolder(private val itemBinding: ItemMessageSentBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {
            fun bind(message: Message) {
                itemBinding.messageText.text = message.text
                itemBinding.messageTime.text = formatTime(message.timestamp)
            }
        }

        // Received Message ViewHolder
        inner class ReceivedMessageViewHolder(private val itemBinding: ItemMessageReceivedBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {
            fun bind(message: Message) {
                itemBinding.messageText.text = message.text
                itemBinding.messageTime.text = formatTime(message.timestamp)
            }
        }

        private fun formatTime(timestamp: Long): String {
            return try {
                val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
                sdf.format(Date(timestamp))
            } catch (e: Exception) {
                ""
            }
        }
    }
}
