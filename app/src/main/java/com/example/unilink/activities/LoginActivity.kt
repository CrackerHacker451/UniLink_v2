package com.example.unilink.activities

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.example.unilink.R
import com.example.unilink.databinding.ActivityLoginBinding
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ThemeUtils
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val auth = FirebaseAuth.getInstance()
    private lateinit var credentialManager: CredentialManager
    private var isLoading = false

    private val legacyGoogleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
                val idTokenString: String? = account.idToken
                if (!idTokenString.isNullOrEmpty()) {
                    showLoading(show = true, status = "Authenticating with Firebase…")
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(idTokenString, null))
                        .addOnCompleteListener(this) { authTask ->
                            if (authTask.isSuccessful) handleUserSync()
                            else loginFailure("Firebase authentication failed. Check your connection.")
                        }
                } else {
                    loginFailure("Google Sign-In token missing. Please try again.")
                }
            } catch (e: Exception) {
                Log.e("LoginActivity", "Legacy Google Sign-In failed: ${e.message}")
                loginFailure("Google sign-in failed: ${e.localizedMessage}")
            }
        } else {
            showLoading(show = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try { ThemeUtils.applyTheme(this) } catch (_: Exception) {}
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        credentialManager = CredentialManager.create(this)

        setupListeners()
        runEntryAnimations()
    }

    private fun setupListeners() {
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

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton(R.string.shared_account_sign_in) { _, _ ->
                val username = etUsername.text.toString().trim()
                val password = etPassword.text.toString()
                if (username.isNotEmpty() && password.isNotEmpty()) {
                    signInWithNewton(username, password)
                }
            }
            .setNegativeButton("Cancel", null)
            .setNeutralButton(R.string.shared_account_create) { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://newtonslobby.com/#signup")))
                } catch (_: android.content.ActivityNotFoundException) {
                    Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun signInWithNewton(username: String, password: String) {
        if (isLoading) return
        val email = if ('@' in username) username else "$username@nl-lobby.app"
        showLoading(show = true, status = "Verifying with Newton's Lobby...")
        
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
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

    private fun fallbackLegacyGoogleSignIn() {
        val webClientId = getString(R.string.default_web_client_id)
        val gso = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        val googleSignInClient = com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this, gso)
        googleSignInClient.signOut().addOnCompleteListener {
            legacyGoogleSignInLauncher.launch(googleSignInClient.signInIntent)
        }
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
                    .addOnCompleteListener(this@LoginActivity) { task ->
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
                Log.w("LoginActivity", "Google credential cancelled: " + e.type)
                loginFailure("Google sign-in was cancelled. Tap Google to try again, or use Newton Login.")
            } catch (e: Exception) {
                Log.w("LoginActivity", "Google credential fallback: ${e.message}")
                fallbackLegacyGoogleSignIn()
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

        // 1. Direct document check: fast 0ms navigation for existing profiles
        profile.get().addOnCompleteListener(this) { getTask ->
            if (isFinishing || isDestroyed || auth.currentUser?.uid != uid) return@addOnCompleteListener
            if (getTask.isSuccessful && getTask.result?.exists() == true) {
                showLoading(false)
                navigateToMain()
            } else {
                // 2. New student profile creation via transaction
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
                }.addOnCompleteListener(this) { task ->
                    if (isFinishing || isDestroyed || auth.currentUser?.uid != uid) return@addOnCompleteListener
                    showLoading(false)
                    if (task.isSuccessful && task.result == true) {
                        startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, ProfileSetupActivity::class.java)))
                        finish()
                    } else {
                        navigateToMain()
                    }
                }
            }
        }
        }
    }

    private fun showLoading(show: Boolean, status: String = "Syncing...") {
        this.isLoading = show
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
