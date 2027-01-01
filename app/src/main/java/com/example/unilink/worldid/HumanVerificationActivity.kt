package com.example.unilink.worldid

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.unilink.R
import com.example.unilink.activities.StudentSession
import com.example.unilink.utils.ThemeUtils
import com.google.android.gms.tasks.Task
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.resume

/** A callback only prompts a fresh token check. It cannot supply proof or select a URL. */
class HumanVerificationActivity : AppCompatActivity() {
    companion object { const val START = "com.example.unilink.VERIFY" }

    private val auth = FirebaseAuth.getInstance()
    private lateinit var status: TextView
    private lateinit var start: Button
    private lateinit var statusButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        if (!available()) return finish()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
        }
        status = TextView(this).apply {
            textSize = 16f
            text = "World ID verification is optional for campus projects. If you continue, our server creates a short-lived session and receives a proof from World ID. It retains a uniqueness identifier linked to your account. Check the provider’s privacy terms before continuing."
        }
        start = Button(this).apply {
            text = "Continue in browser"
            setOnClickListener { begin() }
        }
        if (getString(R.string.human_gate_base_url).isBlank()) {
            start.isEnabled = false
            status.text = "World ID setup is unavailable for this build. You can still check existing verification or use campus projects."
        }
        statusButton = Button(this).apply {
            text = "Check verification status"
            setOnClickListener { verify() }
        }
        content.addView(status)
        content.addView(start)
        content.addView(statusButton)
        content.addView(Button(this).apply {
            text = "Back"
            setOnClickListener { finish() }
        })
        setContentView(android.widget.ScrollView(this).apply { addView(content) })
        if (intent.action != START) verify()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (available()) verify() else finish()
    }

    private fun available() = StudentSession.allows(auth.currentUser) &&
        (!ThemeUtils.isAppLockEnabled(this) || ThemeUtils.isBiometricSessionPassed())

    private fun verify() {
        statusButton.isEnabled = false
        lifecycleScope.launch {
            if (available() && HumanGate.isVerified(forceRefresh = true)) {
                status.text = "Verified. Return to the previous screen to continue."
                start.isEnabled = false
            } else {
                status.text = "Verification is pending or unavailable. Finish the browser flow, then check again."
            }
            statusButton.isEnabled = true
        }
    }

    private suspend fun <T> Task<T>.value(): T? = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { task ->
            if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null)
        }
    }

    private fun begin() {
        val account = auth.currentUser ?: return finish()
        if (!available()) return finish()
        start.isEnabled = false
        status.text = "Preparing verification…"
        lifecycleScope.launch {
            try {
                val base = getString(R.string.human_gate_base_url).trimEnd('/')
                require(base.matches(Regex("https://[A-Za-z0-9.-]+")))
                val token = requireNotNull(account.getIdToken(true).value()?.token)
                val appToken = requireNotNull(FirebaseAppCheck.getInstance().getAppCheckToken(false).value()?.token)
                check(auth.currentUser === account && available())
                val data = withContext(Dispatchers.IO) {
                    val conn = URL("$base/api/startVerification").openConnection() as HttpsURLConnection
                    try {
                        conn.instanceFollowRedirects = false
                        conn.connectTimeout = 8000
                        conn.readTimeout = 10000
                        conn.requestMethod = "POST"
                        conn.setRequestProperty("Content-Type", "application/json")
                        conn.setRequestProperty("Authorization", "Bearer $token")
                        conn.setRequestProperty("X-Firebase-AppCheck", appToken)
                        conn.doOutput = true
                        conn.outputStream.use { it.write("{}".toByteArray()) }
                        check(conn.responseCode == 200)
                        val body = conn.inputStream.bufferedReader().use { reader ->
                            val buffer = CharArray(4096)
                            var count = 0
                            while (count < buffer.size) {
                                val read = reader.read(buffer, count, buffer.size - count)
                                if (read < 0) break
                                count += read
                            }
                            require(count < buffer.size)
                            String(buffer, 0, count)
                        }
                        JSONObject(body)
                    } finally {
                        conn.disconnect()
                    }
                }
                check(auth.currentUser === account && available() && data.optBoolean("success"))
                if (data.optBoolean("alreadyVerified")) {
                    verify()
                } else {
                    val id = data.getString("pairingId")
                    require(id.matches(Regex("[a-f0-9]{32}")))
                    status.text = "Complete verification in the browser, then check the status here."
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$base/verify.html#p=$id"))
                        .addCategory(Intent.CATEGORY_BROWSABLE))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status.text = "Could not start verification. Please check your connection or contact campus support."
            } finally {
                start.isEnabled = true
            }
        }
    }
}
