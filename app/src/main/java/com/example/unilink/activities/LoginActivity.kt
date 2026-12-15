package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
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

        if (auth.currentUser != null) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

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

        etUsername?.hint = "Enter Email or Student ID"

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton(R.string.shared_account_sign_in) { _, _ ->
                val username = etUsername.text.toString().trim()
                val password = etPassword.text.toString()
                if (username.isNotEmpty() && password.isNotEmpty()) {
                    val displayName = if ('@' in username) username.substringBefore("@") else username
                    signInWithNewton(username, displayName, password)
                } else {
                    Toast.makeText(this, "Please enter your username and password", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .setNeutralButton(R.string.shared_account_create) { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, "https://newtonslobby.com/#signup".toUri()))
                } catch (_: android.content.ActivityNotFoundException) {
                    Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun signInWithNewton(emailOrUser: String, displayName: String, password: String) {
        if (password.length < 6) {
            Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_LONG).show()
            return
        }

        val email = if ('@' in emailOrUser) emailOrUser.trim().lowercase() else "${emailOrUser.trim().lowercase().replace(" ", "")}@nl-lobby.app"
        showLoading(show = true, status = "Verifying student credentials...")
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser
                    if (user?.displayName.isNullOrEmpty()) {
                        val profileUpdates = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                            .setDisplayName(displayName)
                            .build()
                        user?.updateProfile(profileUpdates)
                    }
                    handleUserSync()
                } else {
                    auth.createUserWithEmailAndPassword(email, password)
                        .addOnCompleteListener { createParamTask ->
                            if (createParamTask.isSuccessful) {
                                val user = auth.currentUser
                                val profileUpdates = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                                    .setDisplayName(displayName)
                                    .build()
                                user?.updateProfile(profileUpdates)
                                handleUserSync()
                            } else {
                                showLoading(show = false)
                                Toast.makeText(this@LoginActivity, "Authentication failed: ${createParamTask.exception?.localizedMessage ?: "Invalid credentials"}", Toast.LENGTH_LONG).show()
                            }
                        }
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

    private fun handleUserSync() {
        val user = auth.currentUser ?: return
        val uid = user.uid
        val name = user.displayName ?: ""
        val email = user.email ?: ""
        val profilePic = user.photoUrl?.toString()

        // INSTANT 0ms NAVIGATION TO MAIN ACTIVITY
        showLoading(show = false)
        startActivity(Intent(this@LoginActivity, MainActivity::class.java))
        finish()

        // Background profile & location sync
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                LocationHelper.getLastLocation(this@LoginActivity) { lat, lng, city, state ->
                    saveUserDataBackground(uid, name, email, profilePic, lat, lng, city, state)
                }
            } catch (_: Exception) {
                saveUserDataBackground(uid, name, email, profilePic, null, null, null, null)
            }
        }
    }

    private fun saveUserDataBackground(uid: String, name: String, email: String, profilePic: String?, lat: Double?, lng: Double?, city: String?, state: String?) {
        userRepository.getUserById(uid) { existingUser ->
            val displayName = if (name.isNotEmpty()) name else if (email.contains("@")) email.substringBefore("@") else "Student Member"
            if (existingUser == null) {
                val newUser = User(
                    uid = uid,
                    name = displayName,
                    email = email,
                    profileImageUrl = profilePic,
                    latitude = lat,
                    longitude = lng,
                    city = city ?: "",
                    state = state ?: "",
                )
                userRepository.saveUser(newUser) { }
            } else {
                existingUser.latitude = lat ?: existingUser.latitude
                existingUser.longitude = lng ?: existingUser.longitude
                if (existingUser.profileImageUrl == null) existingUser.profileImageUrl = profilePic

                userRepository.saveUser(existingUser) { }
=======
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
        }.addOnCompleteListener(this) { task ->
            if (isFinishing || isDestroyed || auth.currentUser?.uid != uid) return@addOnCompleteListener
            if (!task.isSuccessful) {
                Log.w("LoginActivity", "Campus profile sync failed: " +
                    (task.exception as? com.google.firebase.firestore.FirebaseFirestoreException)?.code)
                auth.signOut()
                loginFailure("Signed in, but your campus profile could not be loaded. Check your connection and try again.")
                return@addOnCompleteListener
            }
            showLoading(false)
            if (task.result == true) {
                startActivity(Intent(this, ProfileSetupActivity::class.java))
                finish()
            } else {
                navigateToMain()
>>>>>>> origin/main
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
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
