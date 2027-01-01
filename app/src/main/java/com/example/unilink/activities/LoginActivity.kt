package com.example.unilink.activities

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.unilink.utils.StudentEmailValidator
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

    private val legacyGoogleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.data != null) {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
                val idTokenString: String? = account.idToken
                if (!idTokenString.isNullOrBlank()) {
                    showLoading(show = true, status = "Authenticating with Firebase…")
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(idTokenString, null))
                        .addOnCompleteListener(this) { authTask ->
                            if (authTask.isSuccessful) handleUserSync()
                            else authFailure(authTask.exception)
                        }
                } else {
                    loginFailure("Google Sign-In token missing. Please try again.")
                }
            } catch (e: com.google.android.gms.common.api.ApiException) {
                loginFailure(when (e.statusCode) {
                    10 -> "Google configuration mismatch. Check this APK’s signing SHA-1 and package in Firebase."
                    12501 -> "Google sign-in cancelled."
                    else -> "Google sign-in failed (code ${e.statusCode}). Try again."
                })
            } catch (e: Exception) {
                loginFailure("Google sign-in failed. Check your account and connection.")
            }
        } else {
            showLoading(show = false)
        }
    }

    private fun fallbackLegacyGoogleSignIn() {
        if (isDestroyed || isFinishing) return
        try {
            val options = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
                com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
            ).requestIdToken(getString(R.string.default_web_client_id)).requestEmail().build()
            val client = com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this, options)
            legacyGoogleSignInLauncher.launch(client.signInIntent)
        } catch (_: android.content.ActivityNotFoundException) {
            loginFailure("Google sign-in is unavailable. Update Google Play services.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try { ThemeUtils.applyTheme(this) } catch (_: Exception) {}
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        credentialManager = CredentialManager.create(this)

        binding.btnPreview.setOnClickListener { CampusPreview.show(this) }
        binding.btnNewtonLogin.visibility = View.VISIBLE
        binding.tvLoginDesc.text = "Sign in with your verified Newton student Google account."
        setupListeners()
        if (auth.currentUser != null) handleUserSync()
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
        if (isLoading) return
        val dialogView = layoutInflater.inflate(R.layout.dialog_newton_login, null)
        val etUsername = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etUsername) ?: return
        val etPassword = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPassword) ?: return

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Sign in", null)
            .setNegativeButton("Cancel", null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val email = etUsername.text.toString().trim()
            val password = etPassword.text.toString()
            if (etUsername.invalid(if (android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) null
                else "Enter your campus email address")) return@setOnClickListener
            if (etPassword.invalid(if (password.isBlank()) "Enter your password" else null)) return@setOnClickListener
            dialog.dismiss()
            signInWithEmail(email, password)
        }
    }

    private fun signInWithEmail(email: String, password: String) {
        if (isLoading) return
        showLoading(true, "Authenticating Newton account…")
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener(this) { task ->
                if (isFinishing || isDestroyed) return@addOnCompleteListener
                if (task.isSuccessful) {
                    handleUserSync()
                } else {
                    loginFailure(if (task.exception is com.google.firebase.FirebaseNetworkException)
                        "Network unavailable. Reconnect and try again."
                    else "Could not sign in. Check your campus email and password.")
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
                Toast.makeText(this, "Google Play services is unavailable. Update Google Play services.", Toast.LENGTH_LONG).show()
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
                        else authFailure(task.exception)
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                // Do not retry automatically; cancellation also occurs with misconfigured OAuth.
                Log.w("LoginActivity", "Google credential cancelled: " + e.type)
                showGoogleRetry("Google sign-in was cancelled. If the account picker keeps closing, try the other Google sign-in method.")
            } catch (e: NoCredentialException) {
                Log.w("LoginActivity", "No Google credential: " + e.type)
                showGoogleRetry("No Google account was returned. Add your Newton account in Android Settings or try the other Google sign-in method.")
            } catch (e: GetCredentialProviderConfigurationException) {
                Log.w("LoginActivity", "Google credential provider configuration: " + e.type)
                fallbackLegacyGoogleSignIn()
            } catch (e: GetCredentialUnsupportedException) {
                Log.w("LoginActivity", "Google credential unsupported: " + e.type)
                fallbackLegacyGoogleSignIn()
            } catch (e: GetCredentialException) {
                Log.w("LoginActivity", "Google credential error: " + e.type)
                loginFailure("Google sign-in unavailable. Check Google Play services, your account and connection.")
            } catch (e: Exception) {
                Log.w("LoginActivity", "Google sign-in processing error: " + e.javaClass.simpleName)
                loginFailure("Could not complete Google sign-in. Please try again.")
            }
        }
    }

    private fun showGoogleRetry(message: String) {
        if (isFinishing || isDestroyed) return
        showLoading(false)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Google sign-in")
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Try another method") { _, _ -> fallbackLegacyGoogleSignIn() }
            .show()
    }

    private fun authFailure(error: Exception?) {
        val code = (error as? com.google.firebase.auth.FirebaseAuthException)?.errorCode
        Log.w("LoginActivity", "Firebase sign-in failed: " + (code ?: error?.javaClass?.simpleName))
        loginFailure(when {
            error is com.google.firebase.FirebaseNetworkException -> "Network unavailable. Reconnect and try again."
            code == "ERROR_OPERATION_NOT_ALLOWED" -> "Google sign-in is disabled in Firebase. Contact the campus team."
            code == "ERROR_USER_DISABLED" -> "Account disabled. Contact the campus team."
            code == "ERROR_INVALID_CREDENTIAL" -> "Google credential rejected. Check the app signing configuration."
            else -> "Firebase rejected sign-in (${code ?: "AUTH"}). Ask the campus team to check your roster and sign-in logs."
        })
    }

    private fun loginFailure(message: String) {
        if (isFinishing || isDestroyed) return
        showLoading(false)
        androidx.appcompat.app.AlertDialog.Builder(this).setMessage(message).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun handleUserSync() {
        if (isFinishing || isDestroyed) return
        val user = auth.currentUser ?: return loginFailure("Sign-in session expired. Please try again.")
        showLoading(true, "Checking student access…")
        StudentSession.verify(user) { status ->
            if (isFinishing || isDestroyed || auth.currentUser?.uid != user.uid) return@verify
            if (status == StudentSession.Status.APPROVED) {
                syncApproved(user)
                return@verify
            }
            auth.signOut()
            loginFailure(when (status) {
                StudentSession.Status.TOKEN_ERROR -> "Could not refresh your sign-in. Check your connection and try again."
                StudentSession.Status.UNVERIFIED -> "Use your verified Newton student email."
                else -> "Campus approval missing. Ask NST to check your roster entry and the Firebase login hook."
            })
        }
    }

    private fun syncApproved(user: com.google.firebase.auth.FirebaseUser) {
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

        val detectedCollege = StudentEmailValidator.getCollegeNameFromEmail(email)
        val campusId = detectedCollege?.lowercase()?.replace(Regex("[^a-z0-9_]"), "") ?: "newton_campus"
        // Only create if the server confirms the profile doesn't exist.
        // Do not serialize User here: that model includes server-only World ID fields,
        // and merging it would overwrite unrelated account state.
        db.runTransaction { transaction ->
            val doc = transaction.get(profile)
            if (doc.exists()) {
                transaction.set(profile, mapOf("verified" to true, "campusId" to campusId), com.google.firebase.firestore.SetOptions.merge())
                false
            } else {
                val profileMap = mutableMapOf<String, Any?>(
                    "uid" to uid, "name" to name, "username" to username, "email" to email,
                    "userType" to "Student", "bio" to "", "profileImageUrl" to user.photoUrl?.toString(),
                    "uniCoins" to 100, "isOnline" to false, "isPremium" to false, "isVip" to false,
                    "isAdmin" to false, "verified" to true, "campusId" to campusId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (detectedCollege != null) {
                    profileMap["collegeName"] = detectedCollege
                    profileMap["branch"] = detectedCollege
                }
                transaction.set(profile, profileMap)
                true
            }
        }.addOnCompleteListener { task ->
            if (isFinishing || isDestroyed || auth.currentUser?.uid != uid) return@addOnCompleteListener
            if (!task.isSuccessful) {
                Log.w("LoginActivity", "Campus profile sync failed: " +
                    (task.exception as? com.google.firebase.firestore.FirebaseFirestoreException)?.code)
                auth.signOut()
                val code = (task.exception as? com.google.firebase.firestore.FirebaseFirestoreException)?.code
                loginFailure("Profile sync failed (${code ?: "unknown"}). Please contact the campus team.")
                return@addOnCompleteListener
            }
            showLoading(false)
            if (task.result == true) {
                startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, ProfileSetupActivity::class.java).putExtra("firstSetup", true)))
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
