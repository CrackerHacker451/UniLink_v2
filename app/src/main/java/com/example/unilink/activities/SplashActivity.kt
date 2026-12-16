package com.example.unilink.activities

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.animation.AnimationUtils
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.example.unilink.R
import com.example.unilink.databinding.ActivitySplashBinding
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    private var _binding: ActivitySplashBinding? = null
    private val binding get() = _binding!!
    private val auth = FirebaseAuth.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        try { ThemeUtils.applyTheme(this) } catch (_: Exception) {}
        super.onCreate(savedInstanceState)

        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT

        _binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val gApi = com.google.android.gms.common.GoogleApiAvailability.getInstance()
        val status = gApi.isGooglePlayServicesAvailable(this)
        if (status != com.google.android.gms.common.ConnectionResult.SUCCESS) {
            if (gApi.isUserResolvableError(status)) {
                gApi.getErrorDialog(this, status, 9000)?.show()
            } else {
                Toast.makeText(this, "Google Play Services is required", Toast.LENGTH_LONG).show()
            }
        }

        try {
            val fadeIn = AnimationUtils.loadAnimation(this, android.R.anim.fade_in)
            fadeIn.duration = 1000

            binding.cardLogo.startAnimation(fadeIn)
            binding.tvLogo.startAnimation(fadeIn)
            binding.tvBranding.startAnimation(fadeIn)

            binding.splashProgress.alpha = 0f
            binding.splashProgress.animate()?.alpha(1f)?.setDuration(500)?.setStartDelay(500)?.start()
        } catch (e: Exception) {
            Log.e("SplashActivity", "Animation error", e)
        }

        Handler(Looper.getMainLooper()).postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed

            val currentUser = auth.currentUser
            if (currentUser != null) {
                if (ThemeUtils.isAppLockEnabled(this) && !ThemeUtils.isBiometricSessionPassed()) {
                    showBiometricPromptForLock()
                } else {
                    navigateToMain()
                }
            } else {
                startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, LoginActivity::class.java)))
                finish()
            }
        }, 2000)
    }

    private fun showBiometricPromptForLock() {
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    ThemeUtils.setBiometricSessionPassed(false)
                    showLockedRecovery()
                }
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    ThemeUtils.setBiometricSessionPassed(true)
                    navigateToMain()
                }
                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("UniLink Lock")
            .setSubtitle("Authenticate to access your workspace")
            .setAllowedAuthenticators(ThemeUtils.lockAuthenticators)
            .build()

        if (ThemeUtils.canAuthenticateBiometrics(this)) biometricPrompt.authenticate(promptInfo)
        else showLockedRecovery()
    }

    private fun showLockedRecovery() {
        if (isFinishing || isDestroyed) return
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("App locked")
            .setMessage("Unlock with your device screen lock or biometrics. If unavailable, sign out and authenticate again.")
            .setCancelable(false)
            .setPositiveButton("Try again") { _, _ -> showBiometricPromptForLock() }
            .setNeutralButton("Sign out") { _, _ ->
                auth.signOut()
                ThemeUtils.setBiometricSessionPassed(false)
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
            .setNegativeButton("Close") { _, _ -> finishAffinity() }
            .show()
    }

    private fun navigateToMain() {
        val nextIntent = Intent(this, MainActivity::class.java)
        val chatId = intent.getStringExtra("chatId")
        chatId?.let { nextIntent.putExtra("chatId", it) }
        nextIntent.putExtra("openNotifications", intent.getBooleanExtra("openNotifications", false))
        startActivity(com.example.unilink.utils.CampusLink.forward(intent, nextIntent))
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        _binding = null
    }
}
