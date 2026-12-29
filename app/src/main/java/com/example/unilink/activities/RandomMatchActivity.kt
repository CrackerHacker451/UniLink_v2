package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AnimationUtils
import androidx.appcompat.app.AppCompatActivity
import com.example.unilink.R
import com.example.unilink.databinding.ActivityRandomMatchBinding
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.CallSession
import com.example.unilink.utils.ImageLoaderUtils
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.UUID

class RandomMatchActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRandomMatchBinding
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val queue = db.collection("matchQueue")
    private val handler = Handler(Looper.getMainLooper())
    private var listener: ListenerRegistration? = null
    @Volatile private var attempt: String? = null
    private var skip = ""
    private var owner = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        owner = auth.currentUser?.uid.orEmpty()
        if (owner.isBlank()) { finish(); return }
        binding = ActivityRandomMatchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnStartMatch.setOnClickListener { startMatching() }
        binding.btnCancelMatch.setOnClickListener { stopMatching("Search cancelled") }
        binding.btnSkipUser.visibility = View.GONE
        binding.tvSubStatus.text = "Only students currently searching can match. A match starts a video call."
        UserRepository().getCurrentUser { user ->
            if (!isFinishing && !isDestroyed) {
                ImageLoaderUtils.loadSmartImage(binding.ivMyAvatar, user?.profileImageUrl, isCircle = true)
            }
        }
        skip = intent.getStringExtra("skipPartnerId").orEmpty()
        if (skip.isNotEmpty() && savedInstanceState == null) startMatching()
    }

    private fun current(ticket: String) =
        !isFinishing && !isDestroyed && ticket == attempt && auth.currentUser?.uid == owner

    private fun startMatching() {
        if (attempt != null || auth.currentUser?.uid != owner) return
        val ticket = UUID.randomUUID().toString()
        attempt = ticket
        val topic = when (binding.chipGroupInterests.checkedChipId) {
            R.id.chipStudy -> "study"
            R.id.chipChat -> "social"
            else -> "any"
        }
        setSearching(true, "Looking for students…")
        handler.postDelayed({
            if (current(ticket)) stopMatching("No match yet. Try again in a moment.")
        }, 25_000)
        val mine = queue.document(owner)
        val entry = mapOf("state" to "waiting", "ticket" to ticket, "topic" to topic,
            "joinedAt" to FieldValue.serverTimestamp(), "skip" to skip)
        // Transactions require an online client. A queued offline write must not opt someone in later.
        db.runTransaction { tx ->
            tx.get(mine)
            if (attempt == ticket) tx.set(mine, entry)
            true
        }.addOnSuccessListener {
            if (!current(ticket)) { releaseTicket(owner, ticket); return@addOnSuccessListener }
            listener = mine.addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
                if (!current(ticket)) return@addSnapshotListener
                if (error != null) {
                    stopMatching("Search unavailable. Check your connection and retry.")
                    return@addSnapshotListener
                }
                if (snapshot == null || snapshot.metadata.isFromCache || snapshot.metadata.hasPendingWrites() ||
                    snapshot.getString("ticket") != ticket || snapshot.getString("state") != "paired") return@addSnapshotListener
                val peer = snapshot.getString("peer") ?: return@addSnapshotListener
                val call = snapshot.getString("callId") ?: return@addSnapshotListener
                if (peer == skip || peer == owner || peer.isBlank() || !call.startsWith("session_")) {
                    stopMatching("Match expired. Please retry.")
                    return@addSnapshotListener
                }
                clearSearch()
                startActivity(Intent(this, VideoCallActivity::class.java)
                    .putExtra("partnerId", peer).putExtra("channelId", call)
                    .putExtra("isRandomMatch", true).putExtra("isOffer", owner < peer))
                finish()
            }
            scan(ticket, topic)
        }.addOnFailureListener {
            if (current(ticket)) stopMatching("Unable to start. Check your connection and retry.")
        }
    }

    private fun scan(ticket: String, topic: String) {
        if (!current(ticket)) return
        fun retry() {
            if (current(ticket)) handler.postDelayed({ scan(ticket, topic) }, 2200)
        }
        queue.whereEqualTo("state", "waiting").orderBy("joinedAt", Query.Direction.DESCENDING)
            .limit(30).get(Source.SERVER).addOnSuccessListener { page ->
                if (!current(ticket)) return@addOnSuccessListener
                val candidate = page.documents.filter {
                    val other = it.getString("topic")
                    it.id != owner && it.id != skip && it.getString("skip") != owner &&
                        (topic == "any" || other == "any" || topic == other) &&
                        System.currentTimeMillis() - (it.getTimestamp("joinedAt")?.toDate()?.time ?: 0) in -5000L..25000L
                }.randomOrNull()
                if (candidate == null) { retry(); return@addOnSuccessListener }
                val mine = queue.document(owner)
                val session = CallSession.newId(random = true)
                db.runTransaction { tx ->
                    val us = tx.get(mine)
                    val them = tx.get(candidate.reference)
                    if (us.getString("ticket") != ticket || them.getString("ticket") != candidate.getString("ticket") ||
                        us.getString("state") != "waiting" || them.getString("state") != "waiting") return@runTransaction false
                    tx.update(mine, "state", "paired", "peer", candidate.id, "callId", session)
                    tx.update(candidate.reference, "state", "paired", "peer", owner, "callId", session)
                    true
                }.addOnCompleteListener { retry() }
            }.addOnFailureListener { retry() }
    }

    private fun setSearching(searching: Boolean, message: String) {
        binding.btnStartMatch.visibility = if (searching) View.GONE else View.VISIBLE
        binding.btnCancelMatch.visibility = if (searching) View.VISIBLE else View.GONE
        binding.tvStatus.text = message
        binding.viewPulse.visibility = if (searching) View.VISIBLE else View.GONE
        if (searching) binding.viewPulse.startAnimation(AnimationUtils.loadAnimation(this, R.anim.pulse))
        else binding.viewPulse.clearAnimation()
        for (i in 0 until binding.chipGroupInterests.childCount) {
            binding.chipGroupInterests.getChildAt(i).isEnabled = !searching
        }
    }

    private fun clearSearch() {
        attempt = null
        listener?.remove()
        listener = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun releaseTicket(uid: String, ticket: String) {
        val ref = queue.document(uid)
        db.runTransaction { tx ->
            if (tx.get(ref).getString("ticket") == ticket) tx.delete(ref)
            true
        }
    }

    private fun stopMatching(message: String) {
        val ticket = attempt ?: return
        clearSearch()
        setSearching(false, message)
        releaseTicket(owner, ticket)
    }

    override fun onStop() {
        stopMatching("Search stopped. Tap Start to resume.")
        super.onStop()
    }
}
