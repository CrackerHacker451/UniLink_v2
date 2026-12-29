package com.example.unilink.activities

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.unilink.R
import com.example.unilink.adapters.NotificationAdapter
import com.example.unilink.databinding.ActivityNotificationsBinding
import com.example.unilink.repository.NotificationRepository
import com.example.unilink.utils.ThemeUtils

class NotificationsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNotificationsBinding
    private val notificationRepository = NotificationRepository()
    private var notificationListener: com.google.firebase.firestore.ListenerRegistration? = null

    private var markingAll = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityNotificationsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.rvNotifications.layoutManager = LinearLayoutManager(this)
        
        val adapter = NotificationAdapter { notification ->
            notificationRepository.markAsRead(notification.notificationId)
            
            // Handle navigation
            when (notification.type) {
                "chat", "duel", "token" -> {
                    val route = com.example.unilink.utils.CampusLink.parse("chat/" + notification.targetId.orEmpty())
                    if (route != null) {
                        startActivity(Intent(this, MainActivity::class.java)
                            .setData(Uri.parse("newtonslobby://campus/$route")))
                    } else {
                        android.widget.Toast.makeText(this, "Conversation unavailable", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                "vouch" -> {
                    notification.senderId?.let { sid ->
                        val intent = Intent(this, ProfileActivity::class.java).apply {
                            putExtra("userId", sid)
                        }
                        startActivity(intent)
                    }
                }
                "video_call" -> {
                    notification.targetId?.let { cid ->
                        val intent = Intent(this, VideoCallActivity::class.java).apply {
                            putExtra("channelId", cid)
                            putExtra("partnerId", notification.senderId ?: "")
                            putExtra("partnerName", notification.senderName ?: "Peer")
                            putExtra("isOffer", false)
                        }
                        startActivity(intent)
                    }
                }
                else -> {
                    // Only the admin-managed release configuration can offer an app download.
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle(notification.title)
                        .setMessage(notification.message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
            }
        }
        binding.rvNotifications.adapter = adapter
        binding.btnNotificationSettings.setOnClickListener {
            val settings = if (android.os.Build.VERSION.SDK_INT >= 26) {
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                }
            } else {
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            }
            startActivity(settings)
        }
        
        fun listen() {
            notificationListener?.remove()
            val status = binding.emptyNotifications
            status.visibility = android.view.View.VISIBLE
            status.text = "Loading activity…"
            status.setOnClickListener(null)
            notificationListener = notificationRepository.observeNotifications(onError = {
                if (!isFinishing && !isDestroyed) {
                    adapter.submitList(emptyList())
                    status.text = "Couldn’t load notifications. Tap to retry."
                    status.visibility = android.view.View.VISIBLE
                    status.setOnClickListener { listen() }
                }
            }) { notifications ->
                if (isFinishing || isDestroyed) return@observeNotifications
                adapter.submitList(notifications)
                status.text = "No activity to show yet."
                status.visibility = if (notifications.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
            }
        }
        listen()

        binding.toolbar.inflateMenu(R.menu.notifications_menu)
        binding.toolbar.setOnMenuItemClickListener {
            if (it.itemId == R.id.action_mark_all_read) {
                if (!markingAll) {
                    markingAll = true
                    notificationRepository.markAllAsRead { ok ->
                        markingAll = false
                        if (!ok && !isFinishing && !isDestroyed) {
                            android.widget.Toast.makeText(this, "Couldn’t mark all as read. Reconnect and retry.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
                true
            } else false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        notificationListener?.remove()
    }
}
