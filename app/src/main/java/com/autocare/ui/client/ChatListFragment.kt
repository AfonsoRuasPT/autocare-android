package com.autocare.ui.client

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autocare.R
import com.autocare.common.*
import com.autocare.data.models.Chat
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentChatListBinding
import com.autocare.databinding.ItemChatBinding

class ChatListFragment : Fragment() {

    private var _binding: FragmentChatListBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ClientViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChatListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbarMenu(binding.menuBtn)

        binding.chatsRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        viewModel.chats.observe(viewLifecycleOwner) { chatList ->
            if (chatList.isEmpty()) {
                binding.emptyText.visibility = View.VISIBLE
                binding.chatsRecyclerView.visibility = View.GONE
            } else {
                binding.emptyText.visibility = View.GONE
                binding.chatsRecyclerView.visibility = View.VISIBLE
                binding.chatsRecyclerView.adapter = ChatAdapter(chatList)
            }
        }

        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadChats()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // --- RecyclerView Adapter & ViewHolder for Chat Rooms ---

    private inner class ChatAdapter(private val chatsList: List<Chat>) :
        RecyclerView.Adapter<ChatAdapter.ChatViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChatViewHolder {
            val binding = ItemChatBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return ChatViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ChatViewHolder, position: Int) {
            holder.bind(chatsList[position])
        }

        override fun getItemCount(): Int = chatsList.size

        inner class ChatViewHolder(private val itemBinding: ItemChatBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(chat: Chat) {
                val currentUid = FirebaseRepository.currentUser?.uid ?: ""
                val otherUserId = chat.participants.find { it != currentUid } ?: ""

                // Display a fallback name immediately based on the activity role
                val isShop = activity?.javaClass?.simpleName == "ShopMainActivity"
                val fallbackName = if (isShop) "Client" else "Mechanic Shop"
                itemBinding.chatName.text = fallbackName
                itemBinding.chatLastMessage.text = chat.lastMessage
                itemBinding.chatTime.text = Utility.formatDate(chat.lastMessageTime)

                // Show/hide unseen indicator based on current user ID in unseenBy
                itemBinding.unseenIndicator.visibility = if (chat.unseenBy.contains(currentUid)) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

                // Handle item click to navigate to messaging immediately
                itemView.setOnClickListener {
                    val currentName = itemBinding.chatName.text.toString()
                    val action = ChatListFragmentDirections
                        .actionChatListFragmentToChatMessageFragment(
                            chatId = chat.id,
                            otherUserId = otherUserId,
                            otherUserName = currentName
                        )
                    findNavController().navigate(action)
                }

                FirebaseRepository.getUserDetails(otherUserId) { otherUser ->
                    otherUser?.let {
                        val nameToDisplay = if (it.role == "SHOP") it.shopName ?: it.name else it.name
                        itemBinding.chatName.text = nameToDisplay

                        // Update click listener with the fetched user details
                        itemView.setOnClickListener {
                            val action = ChatListFragmentDirections
                                .actionChatListFragmentToChatMessageFragment(
                                    chatId = chat.id,
                                    otherUserId = otherUserId,
                                    otherUserName = nameToDisplay
                                )
                            findNavController().navigate(action)
                        }
                    }
                }
            }
        }
    }
}
