package com.autocare.ui.client

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.autocare.common.Utility
import com.autocare.data.models.Car
import com.autocare.data.models.MaintenanceRecord
import com.autocare.data.repository.FirebaseRepository
import com.autocare.data.repository.GeminiRepository
import com.autocare.databinding.FragmentCarAiChatBinding
import com.autocare.databinding.ItemAiMessageBinding
import kotlinx.coroutines.launch

class CarAiChatFragment : Fragment() {

    private var _binding: FragmentCarAiChatBinding? = null
    private val binding get() = _binding!!

    private val args: CarAiChatFragmentArgs by navArgs()

    data class AiMessage(val text: String, val isUser: Boolean)

    private val messages = mutableListOf<AiMessage>()
    private lateinit var adapter: MessageAdapter

    // Conversation history for multi-turn context (without the system prompt)
    private val chatHistory = mutableListOf<Pair<String, Boolean>>()

    // Car context built from Firestore
    private var systemContext = ""
    private var carLoaded = false

    // Suggested prompts shown before first question
    private val suggestions = listOf(
        "Quando devo fazer a próxima revisão?",
        "Os meus pneus precisam de ser substituídos?",
        "Dicas de manutenção para este carro",
        "O que significa a luz de aviso no painel?"
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCarAiChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = MessageAdapter(messages)
        binding.rvMessages.layoutManager = LinearLayoutManager(requireContext()).apply {
            stackFromEnd = true
        }
        binding.rvMessages.adapter = adapter

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }

        // Load car data from Firestore
        loadCarContext(args.carId)

        // Build suggestion chips
        buildSuggestions()

        // Send on button click
        binding.btnSend.setOnClickListener { sendMessage() }

        // Send on keyboard "send" action
        binding.etMessage.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage()
                true
            } else false
        }
    }

    private fun loadCarContext(carId: String) {
        FirebaseRepository.getCar(carId) { car ->
            if (!isAdded) return@getCar
            FirebaseRepository.getMaintenanceRecords(carId) { records ->
                if (!isAdded) return@getMaintenanceRecords
                systemContext = buildSystemContext(car, records)
                carLoaded = true

                // Update header with car name
                car?.let {
                    binding.tvCarName.text = "${it.make} ${it.model} — Assistente IA"
                }

                // Show welcome message
                requireActivity().runOnUiThread {
                    val carName = car?.let { "${it.make} ${it.model}" } ?: "o teu carro"
                    addAiMessage("Olá! Sou o teu assistente IA para $carName. Tenho acesso ao histórico de manutenção e dados do veículo. Em que posso ajudar?")
                }
            }
        }
    }

    private fun buildSystemContext(car: Car?, records: List<MaintenanceRecord>): String {
        val sb = StringBuilder()
        sb.appendLine("És um assistente especializado em automóveis. O utilizador vai fazer-te perguntas sobre o seu carro.")
        sb.appendLine("Responde sempre em Português de Portugal, de forma clara e útil.")
        sb.appendLine()
        sb.appendLine("=== DADOS DO VEÍCULO ===")

        if (car != null) {
            sb.appendLine("Marca: ${car.make}")
            sb.appendLine("Modelo: ${car.model}")
            sb.appendLine("Ano: ${car.year}")
            sb.appendLine("Quilómetros actuais: ${car.mileage} km")

            if (car.lastTireChangeMileage > 0) {
                sb.appendLine("Última troca de pneus: aos ${car.lastTireChangeMileage} km")
            }
            if (car.lastRevisionMileage > 0) {
                sb.appendLine("Última revisão: aos ${car.lastRevisionMileage} km")
            }
        } else {
            sb.appendLine("(dados do veículo não disponíveis)")
        }

        sb.appendLine()
        sb.appendLine("=== HISTÓRICO DE MANUTENÇÃO (${records.size} registos) ===")

        if (records.isEmpty()) {
            sb.appendLine("Sem registos de manutenção.")
        } else {
            // Show last 10 records to keep context manageable
            records.take(10).forEach { r ->
                val date = Utility.formatDate(r.date)
                sb.appendLine("• $date — ${r.problem} — €${String.format("%.2f", r.cost)} — Oficina: ${r.shopName}")
            }
        }

        sb.appendLine()
        sb.appendLine("Com base nestes dados, responde às perguntas do utilizador sobre manutenção, diagnóstico, dicas, etc.")

        return sb.toString()
    }

    private fun buildSuggestions() {
        suggestions.forEach { text ->
            val chip = TextView(requireContext()).apply {
                this.text = text
                textSize = 12f
                setTextColor(0xFF7C3AED.toInt()) // dark purple to match bg_button_ai light purple bg
                background = ContextCompat.getDrawable(requireContext(), com.autocare.R.drawable.bg_button_ai)
                val ph = (12 * resources.displayMetrics.density).toInt()
                val pv = (7 * resources.displayMetrics.density).toInt()
                setPadding(ph, pv, ph, pv)
                val lp = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = (8 * resources.displayMetrics.density).toInt()
                layoutParams = lp
                setOnClickListener {
                    binding.etMessage.setText(text)
                    sendMessage()
                }
            }
            binding.llSuggestions.addView(chip)
        }
    }

    private fun sendMessage() {
        val text = binding.etMessage.text.toString().trim()
        if (text.isEmpty()) return
        if (!carLoaded) {
            Utility.showToast(requireContext(), "A carregar dados do carro...")
            return
        }

        binding.etMessage.setText("")
        addUserMessage(text)

        // Hide suggestions after first message
        binding.scrollSuggestions.visibility = View.GONE

        // Show thinking indicator
        binding.llThinking.visibility = View.VISIBLE

        // Copy history snapshot before adding new message
        val historyCopy = chatHistory.toList()

        lifecycleScope.launch {
            val response = GeminiRepository.askCarQuestion(
                systemContext = systemContext,
                history = historyCopy,
                userMessage = text
            )

            // Add to history
            chatHistory.add(Pair(text, true))
            chatHistory.add(Pair(response, false))

            if (isAdded) {
                requireActivity().runOnUiThread {
                    binding.llThinking.visibility = View.GONE
                    addAiMessage(stripMarkdown(response))
                }
            }
        }
    }

    private fun addUserMessage(text: String) {
        messages.add(AiMessage(text, isUser = true))
        adapter.notifyItemInserted(messages.size - 1)
        binding.rvMessages.scrollToPosition(messages.size - 1)
    }

    private fun addAiMessage(text: String) {
        messages.add(AiMessage(text, isUser = false))
        adapter.notifyItemInserted(messages.size - 1)
        binding.rvMessages.scrollToPosition(messages.size - 1)
    }

    /**
     * Strips common markdown syntax so Gemini responses render cleanly in a plain TextView.
     * Converts: **bold** → bold, *italic* → italic, `code` → code,
     * # headers → text, - bullets → • bullets, removes extra blank lines.
     */
    private fun stripMarkdown(text: String): String {
        return text
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")          // **bold**  → bold
            .replace(Regex("\\*(.+?)\\*"), "$1")                 // *italic* → italic
            .replace(Regex("`(.+?)`"), "$1")                     // `code`   → code
            .replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "") // # headers → text
            .replace(Regex("^[-*]\\s+", RegexOption.MULTILINE), "• ") // - list  → • list
            .replace(Regex("\n{3,}"), "\n\n")                    // collapse 3+ blank lines
            .trim()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // --- Adapter ---

    inner class MessageAdapter(private val list: List<AiMessage>) :
        RecyclerView.Adapter<MessageAdapter.MsgViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MsgViewHolder {
            val b = ItemAiMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return MsgViewHolder(b)
        }

        override fun onBindViewHolder(holder: MsgViewHolder, position: Int) {
            holder.bind(list[position])
        }

        override fun getItemCount() = list.size

        inner class MsgViewHolder(private val b: ItemAiMessageBinding) :
            RecyclerView.ViewHolder(b.root) {

            fun bind(msg: AiMessage) {
                if (msg.isUser) {
                    b.flUserBubble.visibility = View.VISIBLE
                    b.llAiBubble.visibility = View.GONE
                    b.tvUserText.text = msg.text
                } else {
                    b.flUserBubble.visibility = View.GONE
                    b.llAiBubble.visibility = View.VISIBLE
                    b.tvAiText.text = msg.text
                }
            }
        }
    }
}
