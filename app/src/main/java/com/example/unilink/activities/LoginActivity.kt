package com.example.unilink.activities

import android.content.Intent
import android.app.Activity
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
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
                val idTokenString: String? = account.idToken
                if (!idTokenString.isNullOrBlank()) {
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
        binding.btnNewtonLogin.visibility = View.GONE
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
                        else {
                            Log.w("LoginActivity", "Firebase sign-in failed: " +
                                (task.exception as? com.google.firebase.auth.FirebaseAuthException)?.errorCode)
                            loginFailure("Check your connection and use a verified Google account on the Newton student roster.")
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                // Do not retry automatically; cancellation also occurs with misconfigured OAuth.
                Log.w("LoginActivity", "Google credential cancelled: " + e.type)
                loginFailure("Google sign-in was cancelled. Tap Google to try again.")
            } catch (e: NoCredentialException) {
                Log.w("LoginActivity", "No Google credential: " + e.type)
                loginFailure("No Google account is available. Add or reauthenticate an account in Android Settings.")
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

    private fun loginFailure(message: String) {
        if (isFinishing || isDestroyed) return
        showLoading(false)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun handleUserSync() {
        if (isFinishing || isDestroyed) return
        val user = auth.currentUser ?: return loginFailure("Sign-in session expired. Please try again.")
        showLoading(true, "Checking student access…")
        StudentSession.verify(user) { approved ->
            if (isFinishing || isDestroyed || auth.currentUser?.uid != user.uid) return@verify
            if (!approved) {
                auth.signOut()
                loginFailure("Could not verify your Newton student account. Check your network or contact the campus team.")
            } else syncApproved(user)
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
