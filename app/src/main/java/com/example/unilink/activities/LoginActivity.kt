package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.lifecycleScope
import com.example.unilink.R
import com.example.unilink.databinding.ActivityLoginBinding
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ThemeUtils
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.ConnectionResult
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val auth = FirebaseAuth.getInstance()
    private lateinit var credentialManager: CredentialManager
    private var isLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        try { ThemeUtils.applyTheme(this) } catch (_: Exception) {}
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        credentialManager = CredentialManager.create(this)

        setupListeners()
        runEntryAnimations()
        if (savedInstanceState != null && auth.currentUser != null) handleUserSync()

    }

    private fun setupListeners() {
        binding.btnPreview.setOnClickListener { CampusPreview.show(this) }
        binding.btnGoogleLogin.setOnClickListener {
            HapticUtils.playSelection(it)
            signInWithGoogle()
        }

        binding.btnNewtonLogin.setOnClickListener {
            HapticUtils.playSelection(it)
            showNewtonLoginDialog()
        }
    }

    private fun showNewtonLoginDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_newton_login, null)
        val etUsername = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etUsername)
        val etPassword = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPassword)

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton(R.string.shared_account_sign_in, null)
            .setNegativeButton("Cancel", null)
            .setNeutralButton(R.string.shared_account_create) { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://newtonslobby.com/#signup")))
                } catch (_: android.content.ActivityNotFoundException) {
                    Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val username = etUsername.text.toString().trim()
            val password = etPassword.text.toString()
            when {
                username.isEmpty() -> {
                    etUsername.error = getString(R.string.enter_login_name)
                    etUsername.requestFocus()
                }
                password.isEmpty() -> {
                    etPassword.error = getString(R.string.enter_login_password)
                    etPassword.requestFocus()
                }
                else -> {
                    dialog.dismiss()
                    signInWithNewton(username, password)
                }
            }
        }
    }

    private fun signInWithNewton(username: String, password: String) {
        if (isLoading) return
        val email = if ('@' in username) username else "$username@nl-lobby.app"
        showLoading(show = true, status = "Verifying with Newton's Lobby...")
        
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (isFinishing || isDestroyed) return@addOnCompleteListener
                if (task.isSuccessful) {
                    handleUserSync()
                } else {
                    showLoading(show = false)
                    Toast.makeText(this, R.string.shared_account_login_failed, Toast.LENGTH_LONG).show()
                }
            }
    }

    private fun runEntryAnimations() {
        val slideUp = AnimationUtils.loadAnimation(this, R.anim.slide_in_up)
        val fadeIn = AnimationUtils.loadAnimation(this, android.R.anim.fade_in)
        
        binding.llBranding.startAnimation(fadeIn)
        binding.loginCard.startAnimation(slideUp)
        binding.tvLegal.startAnimation(fadeIn)
    }

    private fun signInWithGoogle() {
        if (isLoading) return
        val availability = GoogleApiAvailability.getInstance()
        val status = availability.isGooglePlayServicesAvailable(this)
        if (status != ConnectionResult.SUCCESS) {
            if (availability.isUserResolvableError(status)) {
                availability.getErrorDialog(this, status, 9001)?.show()
            } else {
                Toast.makeText(this, "Google Play services is unavailable. Use Newton Login or update your device.", Toast.LENGTH_LONG).show()
            }
            return
        }

        // An explicit Google button must use the dedicated button flow rather
        // than One Tap, which can be unavailable due to account prompt settings.
        val webClientId = getString(R.string.default_web_client_id)
        if (!webClientId.endsWith(".apps.googleusercontent.com")) {
            Toast.makeText(this, "Google sign-in is not configured. Contact the app administrator.", Toast.LENGTH_LONG).show()
            return
        }

        lifecycleScope.launch {
            showLoading(true, "Opening Google sign-in…")
            try {
                val option = GetSignInWithGoogleOption.Builder(webClientId).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val result = credentialManager.getCredential(request = request, context = this@LoginActivity)
                val credential = result.credential
                if (credential !is androidx.credentials.CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    throw IllegalStateException("Unexpected credential type")
                }
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                if (token.isBlank()) throw IllegalStateException("Missing Google ID token")
                showLoading(true, "Authenticating with Firebase…")
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                    .addOnCompleteListener { task ->
                        if (isFinishing || isDestroyed) return@addOnCompleteListener
                        if (task.isSuccessful) handleUserSync()
                        else {
                            Log.w("LoginActivity", "Firebase sign-in failed: " +
                                (task.exception as? com.google.firebase.auth.FirebaseAuthException)?.errorCode)
                            loginFailure("Google authentication failed. Check your connection or contact the app administrator.")
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                // Do not retry automatically; cancellation also occurs with misconfigured OAuth.
                Log.w("LoginActivity", "Google credential cancelled: " + e.type)
                loginFailure("Google sign-in was cancelled. Tap Google to try again, or use Newton Login.")
            } catch (e: NoCredentialException) {
                Log.w("LoginActivity", "No Google credential: " + e.type)
                loginFailure("No Google account is available. Add or reauthenticate an account in Android Settings.")
            } catch (e: GetCredentialProviderConfigurationException) {
                Log.w("LoginActivity", "Google credential provider configuration: " + e.type)
                loginFailure("Google sign-in provider unavailable. Update Google Play services and try again.")
            } catch (e: GetCredentialUnsupportedException) {
                Log.w("LoginActivity", "Google credential unsupported: " + e.type)
                loginFailure("Google sign-in is unsupported on this device. Use Newton Login.")
            } catch (e: GetCredentialException) {
                Log.w("LoginActivity", "Google credential error: " + e.type)
                loginFailure("Google sign-in unavailable. Check Google Play services, your account and connection.")
            } catch (e: Exception) {
                Log.w("LoginActivity", "Google sign-in processing error: " + e.javaClass.simpleName)
                loginFailure("Could not complete Google sign-in. Please try again.")
            }
        }
    }

    private fun loginFailure(message: String) {
        if (isFinishing || isDestroyed) return
        showLoading(false)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun handleUserSync() {
        if (isFinishing || isDestroyed) return
        val user = auth.currentUser ?: return loginFailure("Sign-in session expired. Please try again.")
        val uid = user.uid
        val email = user.email.orEmpty()
        if (email.isBlank()) {
            auth.signOut()
            return loginFailure("Your account has no email address. Use an account with a valid email.")
        }

        showLoading(true, "Syncing campus profile…")
        val prefix = email.substringBefore("@").replace(Regex("[^a-zA-Z0-9_]"), "").take(15)
        val username = if (prefix.length >= 2) prefix + "_" + uid.take(4) else "user_" + uid.take(8)
        val name = user.displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(100) ?: username
        val db = FirebaseFirestore.getInstance()
        val profile = db.collection("users").document(uid)

        // Only create if the server confirms the profile doesn't exist.
        // Do not serialize User here: that model includes server-only World ID fields,
        // and merging it would overwrite unrelated account state.
        db.runTransaction { transaction ->
            if (transaction.get(profile).exists()) {
                false
            } else {
                transaction.set(profile, mapOf(
                    "uid" to uid, "name" to name, "username" to username, "email" to email,
                    "userType" to "Student", "bio" to "", "profileImageUrl" to user.photoUrl?.toString(),
                    "uniCoins" to 100, "isOnline" to false, "isPremium" to false, "isVip" to false,
                    "isAdmin" to false, "createdAt" to FieldValue.serverTimestamp()
                ))
                true
            }
        }.addOnCompleteListener { task ->
            if (isFinishing || isDestroyed) return@addOnCompleteListener
            if (auth.currentUser?.uid != uid) {
                loginFailure("Account changed. Please sign in again.")
                return@addOnCompleteListener
            }
            if (!task.isSuccessful) {
                Log.w("LoginActivity", "Campus profile sync failed: " +
                    (task.exception as? com.google.firebase.firestore.FirebaseFirestoreException)?.code)
                auth.signOut()
                loginFailure("Signed in, but your campus profile could not be loaded. Check your connection and try again.")
                return@addOnCompleteListener
            }
            showLoading(false)
            if (task.result == true) {
                startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, ProfileSetupActivity::class.java)))
                finish()
            } else {
                navigateToMain()
            }
        }
    }

    private fun showLoading(show: Boolean, status: String = "Syncing...") {
        this.isLoading = show
        binding.btnPreview.isEnabled = !show
        binding.btnGoogleLogin.isEnabled = !show
        binding.btnNewtonLogin.isEnabled = !show
        binding.loadingOverlay.animate().cancel()
        if (show) {
            binding.loadingOverlay.visibility = View.VISIBLE
            binding.tvLoadingStatus.text = status
            binding.loadingOverlay.alpha = 1f
        } else {
            binding.loadingOverlay.visibility = View.GONE
            binding.loadingOverlay.alpha = 0f
        }
    }

    private fun navigateToMain() {
        startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, MainActivity::class.java)))
        finish()
    }
}
