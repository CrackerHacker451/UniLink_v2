package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.example.unilink.R
import com.example.unilink.databinding.ActivitySettingsBinding
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.NotificationHelper
import com.example.unilink.utils.ThemeUtils
import com.example.unilink.utils.ProductAnalytics
import com.example.unilink.utils.WinterSnowOverlay
import com.google.firebase.auth.FirebaseAuth

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val auth = FirebaseAuth.getInstance()
    private val userRepository = UserRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBar.updatePadding(top = systemBars.top)
            binding.settingsScroll.updatePadding(bottom = systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        setupListeners()
        setupThemeSelectors()
        loadPreferences()
    }

    private fun setupListeners() {
        binding.switchIncognito.setOnCheckedChangeListener { _, isChecked ->
            userRepository.getCurrentUser { user ->
                if (user?.isPremium == true) {
                    userRepository.setIncognitoMode(isChecked) { success ->
                        if (success) Toast.makeText(this, "Incognito mode updated", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    binding.switchIncognito.isChecked = false
                    Toast.makeText(this, "Incognito Mode is a Pro feature! ✨", Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.switchAppLock.setOnCheckedChangeListener { button, isChecked ->
            if (!button.isPressed) return@setOnCheckedChangeListener
            if (!ThemeUtils.canAuthenticateBiometrics(this)) {
                binding.switchAppLock.isChecked = ThemeUtils.isAppLockEnabled(this)
                Toast.makeText(this, "Set up a device screen lock first.", Toast.LENGTH_LONG).show()
                return@setOnCheckedChangeListener
            }
            val session = ThemeUtils.lockSession
            val attempt = session.begin(auth.currentUser?.uid) ?: run {
                binding.switchAppLock.isChecked = ThemeUtils.isAppLockEnabled(this)
                return@setOnCheckedChangeListener
            }
            binding.switchAppLock.isEnabled = false
            showBiometricPrompt { success ->
                if (isFinishing || isDestroyed) return@showBiometricPrompt
                binding.switchAppLock.isEnabled = true
                if (session.complete(attempt, auth.currentUser?.uid, success)) {
                    ThemeUtils.setAppLockEnabled(this, isChecked)
                    if (!isChecked) session.clear()
                    Toast.makeText(this, if (isChecked) "App Lock enabled" else "App Lock disabled", Toast.LENGTH_SHORT).show()
                }
                binding.switchAppLock.isChecked = ThemeUtils.isAppLockEnabled(this)
            }
        }

        binding.switchAuraParticles.setOnCheckedChangeListener { _, isChecked ->
            userRepository.getCurrentUser { user ->
                if (user?.isPremium == true) {
                    com.example.unilink.utils.PrefsUtils.setAuraEnabled(this, isChecked)
                    Toast.makeText(this, "Aura effects updated", Toast.LENGTH_SHORT).show()
                } else {
                    binding.switchAuraParticles.isChecked = false
                    Toast.makeText(this, "Aura Particles are a Pro feature! ✨", Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.switchWinterSnow.setOnCheckedChangeListener { buttonView, isChecked ->
            if (!buttonView.isPressed) return@setOnCheckedChangeListener
            ThemeUtils.setWinterSnowEnabled(this, isChecked)
            WinterSnowOverlay.sync(this)
            Toast.makeText(this, if (isChecked) "Winter snowfall enabled" else "Winter snowfall paused", Toast.LENGTH_SHORT).show()
        }

        binding.rlTestNotification.setOnClickListener {
            NotificationHelper.showNotification(this, "Newton's Lobby 🔔", "This is a test notification with sound!")
        }

        binding.rlSecretUnlock.visibility = android.view.View.GONE
        binding.rlRoyalAdminPanel.visibility = android.view.View.GONE
        binding.rlRoyalAdminPanel.setOnClickListener {
            checkAdminAccess(true)
        }
        binding.rlCopyToken.visibility = if (com.example.unilink.BuildConfig.DEBUG) android.view.View.VISIBLE else android.view.View.GONE

        binding.rlCopyToken.setOnClickListener {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("FCM Token", token)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "Token copied to clipboard!", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rlLogout.setOnClickListener {
            auth.signOut()
            ThemeUtils.lockSession.clear()
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }

        binding.rlDeleteAccount.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Request account deletion")
                .setMessage("Account and associated-data deletion currently requires a verified support request. No data is deleted until the request is processed.")
                .setPositiveButton("Request deletion") { _, _ ->
                    val subject = android.net.Uri.encode("Account Deletion Request")
                    val uri = android.net.Uri.parse("mailto:dtgtgm@gmail.com?subject=$subject")
                    try { startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
                    catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(this, "Email support at dtgtgm@gmail.com to request deletion.", Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.rlReports.setOnClickListener { ReportInbox(this).open() }
        binding.rlBlockedUsers.setOnClickListener {
            startActivity(Intent(this, BlockedUsersActivity::class.java))
        }

        binding.rlProductAnalytics.setOnClickListener { showAnalyticsPreference() }

        binding.rlPrivacy.setOnClickListener {
            showPrivacyPolicyDialog()
        }

        binding.rlOpenWebsite.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(com.example.unilink.utils.CampusLink.homeWebUrl())))
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
            }
        }

        binding.rlCopyWebsiteLink.setOnClickListener {
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Newton's Lobby", com.example.unilink.utils.CampusLink.homeWebUrl()))
            Toast.makeText(this, R.string.web_companion_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAnalyticsPreference() {
        val row = binding.rlProductAnalytics
        row.isEnabled = false
        ProductAnalytics.refresh(this) { current ->
            if (isFinishing || isDestroyed) return@refresh
            row.isEnabled = true
            if (current == null) {
                Toast.makeText(this, "Measurement preference unavailable. Please retry.", Toast.LENGTH_LONG).show()
                return@refresh
            }
            val dialog = AlertDialog.Builder(this)
                .setTitle("Optional product measurement")
                .setMessage("If you opt in, selected app actions are counted to improve features. Only fixed action categories and day/week totals are used. No messages, searches, item IDs, location or individual click history are shown. Only separately verified adults may opt in. This is optional and does not affect app access. You can turn it off here at any time.\n\n" +
                    when {
                        current.locallyPaused && current.preferenceOn -> "Paused on this device. Turn off again to confirm withdrawal for your account."
                        current.optedIn -> "On for your account."
                        current.preferenceOn -> "Collection is paused. A previous opt-in is still saved."
                        current.available -> "Off."
                        else -> "Unavailable or not eligible. No events will be collected."
                    })
                .setNeutralButton("Close", null)
            fun save(enabled: Boolean) {
                row.isEnabled = false
                ProductAnalytics.setPreference(this, enabled) { result ->
                    if (isFinishing || isDestroyed) return@setPreference
                    row.isEnabled = true
                    val message = when {
                        result == null && !enabled -> "Paused on this device. Retry to confirm account-wide withdrawal."
                        result == null -> "Could not enable optional measurement."
                        enabled && result.optedIn -> "Optional measurement is on."
                        !enabled && !result.preferenceOn -> "Optional measurement is off."
                        else -> "Measurement remains unavailable."
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
            if (current.preferenceOn) dialog.setNegativeButton("Turn off") { _, _ -> save(false) }
            if (current.available && !current.optedIn) dialog.setPositiveButton("Opt in") { _, _ -> save(true) }
            dialog.show()
        }
    }

    private fun showPrivacyPolicyDialog() {
        AlertDialog.Builder(this)
            .setTitle("Privacy and your data")
            .setMessage(
                "Firebase processes your account, campus email, profile, messages, uploads and device token for sign-in, collaboration and notifications. Other enrolled users can read shared profiles, including email, and project details.\n\n" +
                "Chat is not end-to-end encrypted. Team messages are shared with current members and mirrored for the website. Avoid sharing passwords, IDs or confidential files.\n\n" +
                "Campus discovery uses shared profiles without GPS. Optional verification uses World ID. AI features may send your input to external providers. Opening hackathons contacts event sources. Check their privacy terms before applying.\n\n" +
                "Optional product measurement is off by default. Separately verified adults can choose to share fixed action categories in Settings; aggregate reports hide groups under five.\n\n" +
                "Edit your profile in the app. For access, correction, withdrawal, complaints or deletion, contact dtgtgm@gmail.com. Deletion requires a verified support request. Shared or legally required records may be retained."
            )
            .setPositiveButton("I Understand", null)
            .show()
    }

    private fun showBiometricPrompt(onResult: (Boolean) -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    onResult(false)
                }
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onResult(true)
                }
                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Biometric Authentication")
            .setSubtitle("Confirm your identity to change App Lock")
            .setAllowedAuthenticators(ThemeUtils.lockAuthenticators)
            .build()

        try {
            biometricPrompt.authenticate(promptInfo)
        } catch (_: IllegalStateException) {
            onResult(false)
        }
    }

    private fun setupThemeSelectors() {
        val activeTheme = ThemeUtils.getSelectedTheme(this)

        val selectionColor = getColor(R.color.neon_cyan)
        val inactiveColor = android.graphics.Color.TRANSPARENT

        binding.themeIceWinter.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.ice_blue))
            cardThemeColor.strokeColor = if (activeTheme == "IceWinter") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("IceWinter") }
        }

        binding.themeCyber.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.bg_dark))
            cardThemeColor.strokeColor = if (activeTheme == "Dark") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("Dark") }
        }

        binding.themeWinter.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundResource(R.drawable.bg_theme_winter_swatch)
            cardThemeColor.contentDescription = "Rusted Iron Winter Theme"
            cardThemeColor.strokeColor = if (activeTheme == ThemeUtils.THEME_WINTER) getColor(R.color.theme_winter_frost) else inactiveColor
            root.setOnClickListener { applyThemeAndRestart(ThemeUtils.THEME_WINTER) }
        }

        binding.themeGlacier.apply {
            viewColor.setBackgroundResource(R.drawable.bg_theme_glacier_swatch)
            cardThemeColor.contentDescription = "Glacier Frost theme"
            cardThemeColor.strokeColor = if (activeTheme == ThemeUtils.THEME_GLACIER)
                getColor(R.color.glacier_ice) else inactiveColor
            root.setOnClickListener { applyThemeAndRestart(ThemeUtils.THEME_GLACIER) }
        }

        binding.themeWhite.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.white))
            cardThemeColor.strokeColor = if (activeTheme == "Light") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("Light") }
        }

        binding.themeTeal.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.liquid_teal))
            cardThemeColor.strokeColor = if (activeTheme == "Teal") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("Teal") }
        }

        binding.themeIndigo.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.liquid_indigo))
            cardThemeColor.strokeColor = if (activeTheme == "Indigo") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("Indigo") }
        }

        binding.themeRose.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.liquid_rose))
            cardThemeColor.strokeColor = if (activeTheme == "Rose") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("Rose") }
        }

        binding.themeAmber.apply {
            root.visibility = android.view.View.VISIBLE
            viewColor.setBackgroundColor(getColor(R.color.liquid_amber))
            cardThemeColor.strokeColor = if (activeTheme == "Amber") selectionColor else inactiveColor
            root.setOnClickListener { applyThemeAndRestart("Amber") }
        }

        binding.switchDarkMode.setOnCheckedChangeListener { buttonView, isChecked ->
            if (!buttonView.isPressed) return@setOnCheckedChangeListener
            val targetTheme = if (isChecked) "Dark" else "Light"
            applyThemeAndRestart(targetTheme)
        }
    }

    private fun applyThemeAndRestart(themeName: String) {
        if (ThemeUtils.getSelectedTheme(this) == themeName) return

        ThemeUtils.saveTheme(this, themeName)
        Toast.makeText(this, if (themeName == ThemeUtils.THEME_GLACIER) "Glacier Frost applied" else "Applied $themeName Theme!", Toast.LENGTH_SHORT).show()

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        binding.rlRoyalAdminPanel.visibility = android.view.View.GONE
        checkAdminAccess(false)
    }

    private fun checkAdminAccess(open: Boolean) {
        val account = auth.currentUser ?: return
        if (!StudentSession.allows(account)) return
        binding.rlRoyalAdminPanel.isEnabled = false
        com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("users").document(account.uid)
            .get(com.google.firebase.firestore.Source.SERVER)
            .addOnCompleteListener(this) { result ->
                if (isFinishing || isDestroyed) return@addOnCompleteListener
                val allowed = result.isSuccessful && auth.currentUser === account &&
                    StudentSession.allows(account) && result.result.data?.get("isAdmin") == true
                binding.rlRoyalAdminPanel.visibility =
                    if (allowed) android.view.View.VISIBLE else android.view.View.GONE
                binding.rlRoyalAdminPanel.isEnabled = allowed
                if (open && allowed) startActivity(Intent(this, AdminDashboardActivity::class.java))
            }
    }

    private fun loadPreferences() {
        val currentTheme = ThemeUtils.getSelectedTheme(this)
        binding.switchDarkMode.isChecked = (currentTheme == "Dark")
        binding.switchAppLock.isChecked = ThemeUtils.isAppLockEnabled(this)
        binding.switchAuraParticles.isChecked = com.example.unilink.utils.PrefsUtils.isAuraEnabled(this)
        binding.rlWinterSnow.visibility = if (ThemeUtils.isSnowTheme(this)) android.view.View.VISIBLE else android.view.View.GONE
        binding.switchWinterSnow.isChecked = ThemeUtils.isWinterSnowEnabled(this)

        userRepository.getCurrentUser { user ->
            binding.switchIncognito.isChecked = user?.isIncognito ?: false
        }
    }
}
