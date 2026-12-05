package com.autocare.ui.settings

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.autocare.BuildConfig
import com.autocare.R
import com.autocare.common.LocaleHelper
import com.autocare.data.repository.FirebaseRepository
import com.autocare.databinding.FragmentSettingsBinding
import com.autocare.ui.SplashActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val settingsPrefs by lazy {
        requireContext().getSharedPreferences("autocare_settings", Context.MODE_PRIVATE)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupAccountPreview()
        setupAppearance()
        setupLanguage()
        setupNotifications()
        setupSecurity()
        setupAbout()

        binding.backBtn.setOnClickListener {
            findNavController().navigateUp()
        }
    }

    // ── CONTA ──────────────────────────────────────────────────────────────

    private fun setupAccountPreview() {
        val currentUser = FirebaseAuth.getInstance().currentUser
        binding.accountEmail.text = currentUser?.email ?: ""

        FirebaseRepository.getCurrentUserDetails { user ->
            if (!isAdded) return@getCurrentUserDetails
            if (user != null) {
                binding.accountName.text = user.name.ifEmpty { currentUser?.email ?: "Utilizador" }
                val imageUrl = user.profileImageUrl
                if (imageUrl.startsWith("data:image/jpeg;base64,")) {
                    try {
                        val bytes = Base64.decode(
                            imageUrl.removePrefix("data:image/jpeg;base64,"), Base64.NO_WRAP
                        )
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        binding.accountAvatar.setImageBitmap(bmp)
                    } catch (e: Exception) {
                        e.printStackTrace()
                        binding.accountAvatar.setImageResource(R.drawable.avatar_1)
                    }
                } else {
                    val avatarRes = when (imageUrl) {
                        "avatar_2" -> R.drawable.avatar_2
                        "avatar_3" -> R.drawable.avatar_3
                        "avatar_4" -> R.drawable.avatar_4
                        else       -> R.drawable.avatar_1
                    }
                    binding.accountAvatar.setImageResource(avatarRes)
                }
            } else {
                binding.accountName.text = currentUser?.email ?: "Utilizador"
            }
        }

        binding.btnAccount.setOnClickListener {
            findNavController().navigate(R.id.action_settingsFragment_to_accountFragment)
        }
    }

    // ── APARÊNCIA ──────────────────────────────────────────────────────────

    private fun setupAppearance() {
        val isDarkMode = settingsPrefs.getBoolean("dark_mode", false)
        binding.darkModeSwitch.isChecked = isDarkMode
        binding.darkModeSwitch.setOnCheckedChangeListener { _, isChecked ->
            settingsPrefs.edit().putBoolean("dark_mode", isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO,
            )
        }
    }

    // ── IDIOMA ─────────────────────────────────────────────────────────────

    private fun setupLanguage() {
        val currentLang = LocaleHelper.getLanguage(requireContext())
        binding.tvLanguageCurrent.text = if (currentLang == LocaleHelper.LANG_PT) "Português" else "English"

        binding.rowLanguage.setOnClickListener {
            val options = arrayOf("Português", "English")
            val currentIndex = if (LocaleHelper.getLanguage(requireContext()) == LocaleHelper.LANG_PT) 0 else 1

            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.language_dialog_title))
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    val newLang = if (which == 0) LocaleHelper.LANG_PT else LocaleHelper.LANG_EN
                    LocaleHelper.setLanguage(requireContext(), newLang)
                    dialog.dismiss()
                    // Restart app from scratch to apply locale everywhere
                    val intent = Intent(requireContext(), SplashActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    requireActivity().finish()
                }
                .setNegativeButton(getString(R.string.cancel)) { dialog, _ -> dialog.dismiss() }
                .show()
        }
    }

    // ── NOTIFICAÇÕES ───────────────────────────────────────────────────────

    private fun setupNotifications() {
        val notifEnabled = settingsPrefs.getBoolean("allow_notifications", true)
        binding.notificationsSwitch.isChecked = notifEnabled
        updateNotifSubGroupVisibility(notifEnabled)

        binding.notifMaintenanceSwitch.isChecked = settingsPrefs.getBoolean("notif_maintenance", true)
        binding.notifChatSwitch.isChecked = settingsPrefs.getBoolean("notif_chat", true)
        binding.notifProposalsSwitch.isChecked = settingsPrefs.getBoolean("notif_proposals", true)

        binding.notificationsSwitch.setOnCheckedChangeListener { _, isChecked ->
            settingsPrefs.edit().putBoolean("allow_notifications", isChecked).apply()
            updateNotifSubGroupVisibility(isChecked)
            val msg = if (isChecked) "Notificações ativadas" else "Notificações desativadas"
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
        }

        binding.notifMaintenanceSwitch.setOnCheckedChangeListener { _, isChecked ->
            settingsPrefs.edit().putBoolean("notif_maintenance", isChecked).apply()
        }

        binding.notifChatSwitch.setOnCheckedChangeListener { _, isChecked ->
            settingsPrefs.edit().putBoolean("notif_chat", isChecked).apply()
        }

        binding.notifProposalsSwitch.setOnCheckedChangeListener { _, isChecked ->
            settingsPrefs.edit().putBoolean("notif_proposals", isChecked).apply()
        }
    }

    private fun updateNotifSubGroupVisibility(enabled: Boolean) {
        binding.notificationsSubGroup.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    // ── SEGURANÇA ──────────────────────────────────────────────────────────

    private fun setupSecurity() {
        binding.btnChangePassword.setOnClickListener {
            showChangePasswordDialog()
        }

        binding.btnLogout.setOnClickListener {
            showLogoutConfirmationDialog()
        }
    }

    private fun showChangePasswordDialog() {
        val email = FirebaseAuth.getInstance().currentUser?.email
        if (email.isNullOrEmpty()) {
            Toast.makeText(requireContext(), "Sem email associado à conta", Toast.LENGTH_SHORT).show()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Alterar Password")
            .setMessage(
                "Será enviado um email de redefinição de password para:\n\n$email\n\n" +
                    "Verifique a sua caixa de entrada e siga as instruções.",
            )
            .setPositiveButton("Enviar Email") { dialog, _ ->
                dialog.dismiss()
                sendPasswordResetEmail(email)
            }
            .setNegativeButton("Cancelar") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun sendPasswordResetEmail(email: String) {
        FirebaseAuth.getInstance().sendPasswordResetEmail(email)
            .addOnSuccessListener {
                if (!isAdded) return@addOnSuccessListener
                Toast.makeText(
                    requireContext(),
                    "Email enviado. Verifique a sua caixa de entrada.",
                    Toast.LENGTH_LONG,
                ).show()
            }
            .addOnFailureListener { e ->
                if (!isAdded) return@addOnFailureListener
                Toast.makeText(
                    requireContext(),
                    "Erro ao enviar email: ${e.message}",
                    Toast.LENGTH_LONG,
                ).show()
            }
    }

    private fun showLogoutConfirmationDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Terminar Sessão")
            .setMessage("Tem a certeza que pretende terminar sessão?")
            .setPositiveButton("Terminar Sessão") { dialog, _ ->
                dialog.dismiss()
                performLogout()
            }
            .setNegativeButton("Cancelar") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun performLogout() {
        FirebaseRepository.logout()
        val intent = Intent(requireContext(), SplashActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        requireActivity().finish()
    }

    // ── SOBRE ──────────────────────────────────────────────────────────────

    private fun setupAbout() {
        binding.tvAppVersion.text = BuildConfig.VERSION_NAME

        binding.btnTerms.setOnClickListener {
            showTermsDialog()
        }

        binding.btnPrivacy.setOnClickListener {
            showPrivacyPolicyDialog()
        }

        binding.btnSupport.setOnClickListener {
            openSupportEmail()
        }
    }

    private fun showTermsDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Termos de Utilização")
            .setMessage(
                "Ao utilizar o AutoCare, aceita os seguintes termos:\n\n" +
                    "1. Uso Permitido\nA aplicação destina-se exclusivamente à gestão de veículos pessoais e à comunicação com oficinas parceiras certificadas.\n\n" +
                    "2. Responsabilidade\nO AutoCare atua como intermediário entre clientes e oficinas. Não nos responsabilizamos pela qualidade dos serviços prestados pelas oficinas parceiras.\n\n" +
                    "3. Conteúdo\nO utilizador compromete-se a fornecer informações verdadeiras e a não utilizar a plataforma para fins fraudulentos.\n\n" +
                    "4. Alterações\nReservamo-nos o direito de alterar estes termos. O uso continuado da aplicação implica a aceitação das alterações.\n\n" +
                    "Para dúvidas, contacte suporte@autocare.pt.",
            )
            .setPositiveButton("Fechar") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun showPrivacyPolicyDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Política de Privacidade")
            .setMessage(
                "No AutoCare, a sua privacidade é de extrema importância.\n\n" +
                    "Dados Recolhidos\nRecolhemos informações do veículo, histórico de manutenção, localização aproximada e dados de contacto para a prestação dos nossos serviços.\n\n" +
                    "Armazenamento\nTodos os dados são armazenados de forma segura nos serviços Firebase (Google) e nunca são vendidos a terceiros.\n\n" +
                    "Partilha\nOs dados são partilhados apenas com as oficinas com quem inicia uma conversa, e apenas com a sua autorização expressa.\n\n" +
                    "Os seus Direitos\nPode solicitar a eliminação dos seus dados a qualquer momento através de suporte@autocare.pt.\n\n" +
                    "Ao utilizar o AutoCare, consente com este tratamento de dados.",
            )
            .setPositiveButton("Fechar") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun openSupportEmail() {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:suporte@autocare.pt")
            putExtra(Intent.EXTRA_SUBJECT, "Suporte AutoCare - Pedido de Ajuda")
        }
        if (intent.resolveActivity(requireContext().packageManager) != null) {
            startActivity(intent)
        } else {
            Toast.makeText(requireContext(), "Nenhuma aplicação de email encontrada", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
