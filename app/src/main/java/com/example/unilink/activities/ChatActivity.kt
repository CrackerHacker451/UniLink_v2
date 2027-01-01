package com.example.unilink.activities

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.lifecycle.lifecycleScope
import androidx.core.graphics.ColorUtils
import com.example.unilink.utils.ChatWallpaperStore
import com.example.unilink.utils.WallpaperChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import coil.transform.CircleCropTransformation
import com.example.unilink.R
import com.example.unilink.adapters.ChatAdapter
import com.example.unilink.databinding.ActivityChatBinding
import com.example.unilink.models.ChatMessage
import com.example.unilink.repository.ChatRepository
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.EncryptionUtils
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.SwipeReplyCallback
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

class ChatActivity : AppCompatActivity() {

    private var _binding: ActivityChatBinding? = null
    private val binding get() = _binding!!

    private val auth = FirebaseAuth.getInstance()
    private val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
    private val chatRepository = ChatRepository()
    private val userRepository = UserRepository()
    private val storageRepository = com.example.unilink.repository.StorageRepository()

    private lateinit var adapter: ChatAdapter
    private var chatId: String? = null
    private var receiverId: String? = null
    private var isGroup: Boolean = false
    private var isProjectSync: Boolean = false
    private var currentUsername: String = ""

    private var peerListener: ListenerRegistration? = null
    private var chatRoomListener: ListenerRegistration? = null
    private var messageListener: ListenerRegistration? = null
    private var duelStartListener: ListenerRegistration? = null
    private var replyToMessage: ChatMessage? = null
    private var editingMessage: ChatMessage? = null
    private val wallpaperStore by lazy { ChatWallpaperStore(this) }
    private var wallpaperRequest: coil.request.Disposable? = null
    private var appliedWallpaper: WallpaperChoice? = null
    private var wallpaperBusy = false
    private var originalSendTint: ColorStateList? = null
    private var originalStrokeColor: Int = Color.TRANSPARENT

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            val cid = chatId ?: return@let
            val rid = receiverId ?: ""
            
            if (isProjectSync) {
                val owner = auth.currentUser?.uid ?: return@let
                val imageId = java.util.UUID.randomUUID().toString()
                fun result(ok: Boolean) {
                    if (_binding != null && !ok) Toast.makeText(this, "Could not share photo", Toast.LENGTH_SHORT).show()
                }
                storageRepository.uploadProjectImage(cid, owner, imageId, it) { uploaded ->
                    if (uploaded) chatRepository.sendProjectImage(cid, owner, imageId, currentUsername) { sent ->
                        if (!sent) storageRepository.discardProjectImage(cid, owner, imageId)
                        result(sent)
                    }
                    else result(false)
                }
                return@let
            }
            
            Toast.makeText(this, "Uploading image...", Toast.LENGTH_SHORT).show()
            storageRepository.uploadChatImage(cid, it) { url ->
                if (url != null) {
                    chatRepository.sendImageMessage(cid, url, currentUsername, isGroup, rid) { success ->
                        if (success) Toast.makeText(this, "Image Sent!", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(this, "Failed to upload image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        _binding = ActivityChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.appBarLayout.updatePadding(top = systemBars.top)
            binding.inputArea.updatePadding(bottom = if (ime.bottom > 0) ime.bottom else systemBars.bottom)
            insets
        }

        chatId = intent.getStringExtra("chatId")
        receiverId = intent.getStringExtra("receiverId")
        if (chatId.isNullOrEmpty() && !receiverId.isNullOrEmpty()) {
            val currentUid = auth.currentUser?.uid ?: ""
            chatId = chatRepository.getChatId(currentUid, receiverId!!)
        }
        isGroup = intent.getBooleanExtra("isGroup", false)
        isProjectSync = intent.getBooleanExtra("isProjectSync", false)
        val receiverName = intent.getStringExtra("receiverName") ?: intent.getStringExtra("chatName")

        if (!isGroup && !isProjectSync) receiverId?.let { target ->
            binding.studentSafety.visibility = View.VISIBLE
            binding.studentSafety.setOnClickListener { StudentSafety.open(this, target) }
        }
        setupToolbar(receiverName)
        setupRecyclerView()
        originalSendTint = binding.btnSend.backgroundTintList
        originalStrokeColor = binding.quickActionBarCard.strokeColor
        setupInputLogic()
        setupQuickActions()
        fetchCurrentUsername()
        listenForMessages()
        
        if (!isProjectSync) {
            listenForChatRoomUpdates()
            listenForDuelStart()
        }
        applySavedWallpaper()
        setupToolbarActions()
        
        chatId?.let { 
            
            com.example.unilink.repository.NotificationRepository().markNotificationsByTargetAsRead(it)
        }
    }

    private fun setupToolbarActions() {
        val canCall = !isGroup && !isProjectSync && !receiverId.isNullOrBlank() && receiverId != auth.currentUser?.uid
        binding.btnVideoCall.visibility = if (canCall) View.VISIBLE else View.GONE
        binding.btnVideoCall.setOnClickListener {
            if (!canCall || !it.isEnabled) return@setOnClickListener
            val rid = receiverId ?: return@setOnClickListener
            it.isEnabled = false
            val cid = com.example.unilink.utils.CallSession.newId()
            val rName = binding.tvChatReceiverName.text.toString()

            val intent = Intent(this, VideoCallActivity::class.java).apply {
                putExtra("channelId", cid)
                putExtra("partnerId", rid)
                putExtra("partnerName", rName)
                putExtra("isOffer", true)
            }
            startActivity(intent)


        }

        binding.btnViewProfile.setOnClickListener {
            receiverId?.let { rid ->
                val intent = Intent(this, ProfileActivity::class.java).apply {
                    putExtra("userId", rid)
                }
                startActivity(intent)
            }
        }

        binding.btnChatSettings.setOnClickListener {
            showWallpaperPicker()
        }

        binding.btnMore.setOnClickListener {
            showMessageActionsMenu()
        }
    }

    private fun showMessageActionsMenu() {
        val popup = androidx.appcompat.widget.PopupMenu(this, binding.btnMore)
        popup.menu.add("Clear Chat")
        popup.menu.add("Export Chat")
        if (!isGroup && !isProjectSync && receiverId != null) popup.menu.add("Report or block")
        popup.menu.add("Change Wallpaper")

        popup.setOnMenuItemClickListener { item ->
            when (item.title) {
                "Report or block" -> {
                    receiverId?.let { rid ->
                        StudentSafety.open(this, rid)
                    }
                }
                "Change Wallpaper" -> {
                    showWallpaperPicker()
                }
                else -> Toast.makeText(this, "Action executed", Toast.LENGTH_SHORT).show()
            }
            true
        }
        popup.show()
    }

    private fun wallpaperChatKey(): String? {
        val id = chatId?.takeIf { it.isNotBlank() } ?: return null
        return (if (isProjectSync) "project:" else "chat:") + id
    }

    private fun resetWallpaperAppearance() {
        if (_binding == null) return
        wallpaperRequest?.dispose()
        wallpaperRequest = null
        binding.ivChatWallpaper.setImageDrawable(null)
        binding.ivChatWallpaper.background = null
        binding.ivChatWallpaper.visibility = View.GONE
        binding.wallpaperScrim.visibility = View.GONE
        binding.btnSend.backgroundTintList = originalSendTint
        binding.quickActionBarCard.strokeColor = originalStrokeColor
        if (::adapter.isInitialized && adapter.dynamicThemeColor != null) {
            adapter.dynamicThemeColor = null
            adapter.notifyDataSetChanged()
        }
    }

    private fun applySavedWallpaper(force: Boolean = false) {
        val uid = auth.currentUser?.uid ?: return
        val key = wallpaperChatKey() ?: return
        if (_binding == null) return
        val choice = wallpaperStore.resolve(uid, key)
        if (!force && choice == appliedWallpaper) return
        appliedWallpaper = choice
        resetWallpaperAppearance()
        if (choice == null || choice.ref == WallpaperChoice.NONE) return
        val drawable = WallpaperChoice.presets[choice.ref]
        if (drawable != null) {
            binding.ivChatWallpaper.setImageResource(drawable)
            binding.ivChatWallpaper.visibility = View.VISIBLE
            binding.wallpaperScrim.visibility = View.VISIBLE
            applyDynamicChatTheme(choice.accent)
            return
        }
        val file = wallpaperStore.photoFile(uid, choice.ref)
        if (file == null || !file.isFile) {
            Toast.makeText(this, "Saved photo is unavailable. Choose a wallpaper again.", Toast.LENGTH_SHORT).show()
            return
        }
        binding.ivChatWallpaper.visibility = View.VISIBLE
        wallpaperRequest = binding.ivChatWallpaper.load(file) {
            crossfade(false)
            listener(onSuccess = { _, _ ->
                if (_binding != null && appliedWallpaper == choice) {
                    binding.wallpaperScrim.visibility = View.VISIBLE
                    applyDynamicChatTheme(choice.accent)
                }
            }, onError = { _, _ ->
                if (_binding != null && appliedWallpaper == choice) {
                    // Don't leave a broken image or a stale accent on screen.
                    binding.ivChatWallpaper.visibility = View.GONE
                    binding.wallpaperScrim.visibility = View.GONE
                    Toast.makeText(this@ChatActivity, "Could not load wallpaper. Choose another photo.", Toast.LENGTH_SHORT).show()
                }
            })
        }
    }

    private fun applyDynamicChatTheme(hexColor: String) {
        if (_binding == null || hexColor.isEmpty()) return
        try {
            var colorInt = Color.parseColor(hexColor)
            // The outgoing message text and send icon are white in every app theme.
            while (ColorUtils.calculateContrast(Color.WHITE, colorInt) < 4.5) {
                colorInt = ColorUtils.blendARGB(colorInt, Color.BLACK, 0.12f)
            }
            binding.btnSend.backgroundTintList = ColorStateList.valueOf(colorInt)
            binding.quickActionBarCard.strokeColor = colorInt
            val safeColor = String.format(java.util.Locale.US, "#%06X", colorInt and 0xFFFFFF)
            if (::adapter.isInitialized && adapter.dynamicThemeColor != safeColor) {
                adapter.dynamicThemeColor = safeColor
                adapter.notifyDataSetChanged()
            }
        } catch (e: Exception) {
            Log.w("ChatActivity", "Invalid wallpaper accent", e)
        }
    }

    private fun chooseWallpaperScope(onChoose: (Boolean) -> Unit) {
        if (isFinishing || isDestroyed || wallpaperBusy) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Apply wallpaper")
            .setMessage("Only visible on this device. A default wallpaper applies to chats without their own override, and replaces the override in this chat.")
            .setPositiveButton("This chat only") { _, _ -> onChoose(false) }
            .setNegativeButton("My default") { _, _ -> onChoose(true) }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun saveWallpaper(choice: WallpaperChoice?, uri: android.net.Uri? = null, asDefault: Boolean = false) {
        val uid = auth.currentUser?.uid ?: return
        val key = wallpaperChatKey() ?: return
        if (wallpaperBusy) return
        wallpaperBusy = true
        Toast.makeText(this, "Saving wallpaper…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    if (uri != null) wallpaperStore.savePhoto(uid, key, uri, asDefault)
                    else wallpaperStore.save(uid, key, choice, asDefault)
                }
                if (_binding != null && !isFinishing && auth.currentUser?.uid == uid) {
                    if (saved) {
                        applySavedWallpaper(force = true)
                        Toast.makeText(this@ChatActivity, "Wallpaper saved on this device.", Toast.LENGTH_SHORT).show()
                    } else Toast.makeText(this@ChatActivity, "Could not save wallpaper. Try another image.", Toast.LENGTH_LONG).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ChatActivity", "Wallpaper save failed", e)
                if (_binding != null) Toast.makeText(this@ChatActivity, "Could not save wallpaper.", Toast.LENGTH_SHORT).show()
            } finally {
                wallpaperBusy = false
            }
        }
    }

    private val pickWallpaperGalleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) chooseWallpaperScope { asDefault -> saveWallpaper(null, uri, asDefault) }
    }

    private fun showWallpaperPicker() {
        if (wallpaperBusy) {
            Toast.makeText(this, "Wallpaper is being saved.", Toast.LENGTH_SHORT).show()
            return
        }
        if (auth.currentUser == null || wallpaperChatKey() == null) {
            Toast.makeText(this, "Open a valid conversation first.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = arrayOf("Custom gallery photo", "Deep space nebula", "Sci-fi cyberpunk",
            "Cyber lightning", "Aurora purple", "Emerald forest", "Sunset amber",
            "Use my default in this chat", "No wallpaper in this chat", "Clear my default wallpaper")
        val presets = arrayOf(
            WallpaperChoice("banner_nebula", "#A855F7"), WallpaperChoice("banner_sci_fi", "#06B6D4"),
            WallpaperChoice("banner_lightning", "#22D3EE"), WallpaperChoice("bg_aura_premium", "#EC4899"),
            WallpaperChoice("bg_mesh_gradient", "#10B981"), WallpaperChoice("bg_premium_card", "#FACC15"))
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Chat wallpaper")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> pickWallpaperGalleryLauncher.launch("image/*")
                    in 1..6 -> chooseWallpaperScope { asDefault -> saveWallpaper(presets[which - 1], asDefault = asDefault) }
                    7 -> saveWallpaper(null)
                    8 -> saveWallpaper(WallpaperChoice(WallpaperChoice.NONE))
                    9 -> com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("Clear default wallpaper?")
                        .setMessage("Chats with their own wallpaper will keep it.")
                        .setPositiveButton("Clear") { _, _ ->
                            val uid = auth.currentUser?.uid ?: return@setPositiveButton
                            if (wallpaperStore.clearDefault(uid)) applySavedWallpaper(force = true)
                            else Toast.makeText(this, "Could not clear default wallpaper.", Toast.LENGTH_SHORT).show()
                        }.setNegativeButton("Cancel", null).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun listenForDuelStart() {
        val uid = auth.currentUser?.uid ?: return
        duelStartListener = db.collection("duels")
            .whereEqualTo("hostId", uid)
            .whereEqualTo("status", "started")
            .addSnapshotListener { snapshot, _ ->
                val doc = snapshot?.documents?.firstOrNull() ?: return@addSnapshotListener
                val duelId = doc.id
                val partnerId = doc.getString("receiverId") ?: ""
                val subject = doc.getString("subject") ?: "General"
                
                val intent = Intent(this, DuelQuizActivity::class.java).apply {
                    putExtra("duelId", duelId)
                    putExtra("subject", subject)
                    putExtra("isHost", true)
                    putExtra("partnerId", partnerId)
                }
                startActivity(intent)
                
                duelStartListener?.remove()
                duelStartListener = null
            }
    }

    private fun listenForChatRoomUpdates() {
        chatId?.let { id ->
            chatRoomListener = chatRepository.observeChatRoom(id) { room ->
                if (_binding == null || room == null) return@observeChatRoom
                
                if (!isGroup && receiverId != null) {
                    val isReceiverTyping = room.typingStatus[receiverId] == true
                    binding.typingIndicator.visibility = if (isReceiverTyping) View.VISIBLE else View.GONE
                }

                // Room snapshots are for shared chat state, never personal wallpaper settings.
            }
        }
    }

    private fun setupToolbar(name: String?) {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.toolbar.setNavigationOnClickListener { finish() }

        if (isProjectSync) {
            binding.tvChatReceiverName.text = name ?: "Project"
            binding.tvChatReceiverStatus.text = "Shared with team members"
        } else if (isGroup) {
            binding.tvChatReceiverStatus.text = "Group Chat"
            binding.ivChatReceiverAvatar.setImageResource(R.drawable.ic_profile_placeholder)
            db.collection("chats").document(chatId ?: "").get().addOnSuccessListener { doc ->
                if (_binding == null) return@addOnSuccessListener
                val gName = doc.getString("groupName") ?: name
                binding.tvChatReceiverName.text = gName ?: "Group Chat"
            }
        } else if (receiverId != null) {
            peerListener = userRepository.observeUser(receiverId!!) { user ->
                if (_binding == null) return@observeUser
                val displayName = user?.name?.ifEmpty { user.username } ?: name ?: "Student"
                binding.tvChatReceiverName.text = displayName
                binding.tvChatReceiverStatus.text = if (user?.isOnline == true) "Online" else "Offline"
                binding.tvChatReceiverStatus.setTextColor(
                    if (user?.isOnline == true) android.graphics.Color.parseColor("#22C55E")
                    else android.graphics.Color.GRAY
                )

                com.example.unilink.utils.ImageLoaderUtils.loadSmartImage(
                    binding.ivChatReceiverAvatar,
                    user?.profileImageUrl,
                    R.drawable.ic_profile_placeholder,
                    isCircle = true,
                    fallbackName = user?.name
                )
            }
        } else {
            binding.tvChatReceiverName.text = name ?: "Student"
        }
    }

    private fun setupRecyclerView() {
        adapter = ChatAdapter(
            currentUserId = auth.currentUser?.uid ?: "",
            chatId = chatId ?: "",
            onMessageClick = { msg, _ -> showMessageActions(msg) },
            onMessageDoubleTap = { msg -> chatRepository.toggleReaction(chatId!!, msg.messageId, "❤️") },
            onPollVote = { _, _ -> },
            onDuelAccept = { msg -> acceptDuelChallenge(msg) },
            onDoubtReply = { msg -> enterReplyMode(msg) }
        )
        binding.rvMessages.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.rvMessages.adapter = adapter
        binding.rvMessages.setHasFixedSize(false)
        binding.rvMessages.itemAnimator = null

        val swipeCallback = SwipeReplyCallback(this) { position ->
            adapter.getMessageAt(position)?.let { enterReplyMode(it) }
        }
        ItemTouchHelper(swipeCallback).attachToRecyclerView(binding.rvMessages)
    }

    private fun acceptDuelChallenge(msg: ChatMessage) {
        val currentUid = auth.currentUser?.uid ?: return
        val cid = chatId ?: return
        
        userRepository.getUserById(currentUid) { user ->
            if ((user?.uniCoins ?: 0) < 50) {
                Toast.makeText(this, "Insufficient UniCoins! Need 50 to accept duel.", Toast.LENGTH_LONG).show()
                return@getUserById
            }
            
            chatRepository.updateDuelStatus(cid, msg.messageId, "active")
            val intent = Intent(this, DuelQuizActivity::class.java).apply {
                putExtra("chatId", cid)
                putExtra("messageId", msg.messageId)
                putExtra("subject", msg.duelSubject ?: "General Knowledge")
                putExtra("wager", msg.duelWager ?: 25)
                putExtra("partnerId", msg.senderId)
                putExtra("isHost", false)
            }
            startActivity(intent)
        }
    }

    private var visibleChatMessages = emptyList<ChatMessage>()

    private fun showMessageActions(msg: ChatMessage) {
        if (isProjectSync && msg.type == com.example.unilink.repository.ProjectImage.TYPE) {
            val project = chatId ?: return
            storageRepository.readProjectImage(project, msg.senderId, msg.messageId) { bytes ->
                if (_binding == null || isFinishing || isDestroyed) return@readProjectImage
                if (bytes == null) {
                    Toast.makeText(this, "Photo unavailable", Toast.LENGTH_SHORT).show()
                    return@readProjectImage
                }
                val image = android.widget.ImageView(this).apply {
                    adjustViewBounds = true
                    contentDescription = "Project photo"
                    load(bytes) {
                        diskCachePolicy(coil.request.CachePolicy.DISABLED)
                        memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    }
                }
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setView(image).setPositiveButton("Close", null).show()
            }
            return
        }
        val actions = mutableListOf("Copy", "Forward", "Reply")
        val ownId = auth.currentUser?.uid
        val question = visibleChatMessages.firstOrNull {
            it.messageId == msg.replyToId && it.senderId == ownId && it.type == "doubt" && it.helpfulEligible
        }
        if (!isProjectSync && ownId != null && question != null && msg.type == "text" && msg.senderId != ownId) {
            actions.add("Mark Helpful")
        }
        if (!isProjectSync && msg.senderId == auth.currentUser?.uid) {
            actions.add("Edit")
            actions.add("Delete")
        }

        val adapter = android.widget.ArrayAdapter(this, R.layout.item_dialog_choice, actions)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setAdapter(adapter) { _, which ->
                when (actions[which]) {
                    "Copy" -> {
                        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val decrypted = EncryptionUtils.decrypt(msg.messageText, chatId ?: "")
                        val clip = android.content.ClipData.newPlainText("UniLink Message", decrypted)
                        if (android.os.Build.VERSION.SDK_INT >= 24) {
                            clip.description.extras = android.os.PersistableBundle().apply {
                                putBoolean("android.content.extra.IS_SENSITIVE", true)
                            }
                        }
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(this, "Message copied", Toast.LENGTH_SHORT).show()
                    }
                    "Forward" -> showForwardDialog(msg)
                    "Reply" -> enterReplyMode(msg)
                    "Mark Helpful" -> {
                        val id = chatId ?: return@setAdapter
                        val questionId = question?.messageId ?: return@setAdapter
                        chatRepository.markHelpfulAnswer(id, questionId, msg.messageId) { _, feedback ->
                            if (!isFinishing && !isDestroyed) Toast.makeText(this, feedback, Toast.LENGTH_SHORT).show()
                        }
                    }
                    "Edit" -> enterEditMode(msg)
                    "Delete" -> {
                        chatId?.let { id ->
                            chatRepository.deleteMessage(id, msg.messageId, isGroup) { success ->
                                if (success) Toast.makeText(this, "Message deleted", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }.show()
    }

    private fun showForwardDialog(msg: ChatMessage) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val dialogBinding = com.example.unilink.databinding.BottomSheetForwardBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        val decryptedText = EncryptionUtils.decrypt(msg.messageText, chatId ?: "")

        chatRepository.getRecentChats { rooms ->
            val adapter = com.example.unilink.adapters.ChatRoomAdapter(rooms, auth.currentUser?.uid ?: "") { room ->
                chatRepository.forwardMessage(room.chatId, decryptedText, currentUsername, room.isGroup, if (room.isGroup) null else room.participants.firstOrNull { it != auth.currentUser?.uid }) { success ->
                    if (success) {
                        Toast.makeText(this, "Message forwarded to ${if (room.isGroup) room.groupName else "student"}", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    }
                }
            }
            dialogBinding.rvForwardList.layoutManager = LinearLayoutManager(this)
            dialogBinding.rvForwardList.adapter = adapter
        }
        dialog.show()
    }

    private fun enterReplyMode(msg: ChatMessage) {
        replyToMessage = msg
        binding.replyPreview.visibility = View.VISIBLE
        binding.tvReplyTarget.text = EncryptionUtils.decrypt(msg.messageText, chatId ?: "")
        binding.etMessage.requestFocus()
    }

    private fun enterEditMode(msg: ChatMessage) {
        editingMessage = msg
        binding.etMessage.setText(EncryptionUtils.decrypt(msg.messageText, chatId ?: ""))
        binding.btnSend.setImageResource(android.R.drawable.ic_menu_edit)
        binding.etMessage.requestFocus()
    }

    private fun cancelReply() {
        replyToMessage = null
        binding.replyPreview.visibility = View.GONE
    }

    private fun sendMessage() {
        val text = binding.etMessage.text.toString().trim()
        if (text.isEmpty()) return

        val cid = chatId ?: return
        val rid = receiverId ?: ""

        if (editingMessage != null) {
            chatRepository.editMessage(cid, editingMessage!!.messageId, text, isGroup) {
                editingMessage = null
                binding.btnSend.setImageResource(android.R.drawable.ic_menu_send)
            }
        } else {
            val replyTextDecrypted = replyToMessage?.let { EncryptionUtils.decrypt(it.messageText, cid) }
            chatRepository.sendMessage(cid, text, currentUsername, isGroup, rid, replyToMessage?.messageId, replyTextDecrypted, isProjectSync) {
                if (it) {
                    cancelReply()
                    playSendSound()
                    HapticUtils.playSuccess(binding.btnSend)
                }
            }
        }
        binding.etMessage.setText("")
    }

    private fun playSendSound() {
        try {
            binding.root.playSoundEffect(android.view.SoundEffectConstants.CLICK)
        } catch (_: Exception) {}
    }

    private var typingHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var stopTypingRunnable = Runnable {
        chatId?.let { id -> chatRepository.setTypingStatus(id, false) }
    }

    private fun setupInputLogic() {
        binding.etMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !s.isNullOrBlank()
                binding.btnSend.visibility = if (hasText) View.VISIBLE else View.GONE
                binding.btnVoice.visibility = if (hasText) View.GONE else View.VISIBLE
                
                chatId?.let { id ->
                    if (hasText) {
                        chatRepository.setTypingStatus(id, true)
                        typingHandler.removeCallbacks(stopTypingRunnable)
                        typingHandler.postDelayed(stopTypingRunnable, 2500)
                    } else {
                        typingHandler.removeCallbacks(stopTypingRunnable)
                        chatRepository.setTypingStatus(id, false)
                    }
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnSend.setOnClickListener { sendMessage() }
        binding.btnVoice.setOnClickListener { 
            userRepository.getCurrentUser { user ->
                if (user?.isPremium == true) {
                    Toast.makeText(this, "🎙️ Sending voice message...", Toast.LENGTH_SHORT).show()
                    chatId?.let { id ->
                        receiverId?.let { rid ->
                            chatRepository.sendVoiceMessage(id, rid) { success ->
                                if (success) Toast.makeText(this, "Voice message sent!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } else {
                    com.example.unilink.utils.PremiumDialogHelper.showPremiumPurchaseDialog(this)
                }
            }
        }
        binding.btnCloseReply.setOnClickListener { cancelReply() }
        
        binding.btnAttach.setOnClickListener { 
            pickImageLauncher.launch("image/*")
        }
    }

    private fun setupQuickActions() {
        if (!isGroup) {
            binding.qaPoll.visibility = View.GONE
        } else {
            binding.qaPoll.visibility = View.VISIBLE
        }

        binding.qaPoll.setOnClickListener { showPollDialog() }
        binding.qaDoubt.setOnClickListener { showDoubtDialog() }
        binding.qaToken.setOnClickListener { 
            if (isGroup) {
                Toast.makeText(this, "Token transfers available in 1-on-1 private chats", Toast.LENGTH_SHORT).show()
            } else {
                showTokenTransferDialog()
            }
        }
        binding.qaCode.setOnClickListener { showCodeDialog() }
        binding.qaDuel.setOnClickListener {
            if (isGroup) {
                Toast.makeText(this, "Duels available in 1-on-1 private chats", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            showDuelRequestDialog()
        }
    }

    private fun showPollDialog() {
        if (!isGroup) {
            Toast.makeText(this, "Polls are only available in group chats!", Toast.LENGTH_SHORT).show()
            return
        }
        val etQuestion = android.widget.EditText(this).apply {
            hint = "Enter poll question (e.g. When is the project deadline?)"
            setPadding(30, 20, 30, 20)
        }

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Create Group Poll 📊")
            .setView(etQuestion)
            .setPositiveButton("Create Poll") { _, _ ->
                val question = etQuestion.text.toString().trim()
                if (question.isNotEmpty()) {
                    val cid = chatId ?: return@setPositiveButton
                    val options = mapOf("Option A" to 0, "Option B" to 0, "Option C" to 0)
                    chatRepository.sendPollMessage(cid, question, options, currentUsername) { success ->
                        if (success) Toast.makeText(this, "Poll created! 📊", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDoubtDialog() {
        if (isProjectSync) {
            Toast.makeText(this, "Helpful Answer rewards are available in regular chats.", Toast.LENGTH_SHORT).show()
            return
        }
        val dialogView = layoutInflater.inflate(R.layout.dialog_token_transfer, null)
        val etQuestion = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etTokenAmount)
        val etReward = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etTokenNote)

        etQuestion.hint = "Enter doubt question..."
        (etReward.parent?.parent as? View)?.visibility = View.GONE

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Ask Academic Doubt 🧠")
            .setView(dialogView)
            .setPositiveButton("Post Doubt 🚀") { _, _ ->
                val question = etQuestion.text.toString().trim()
                if (question.isNotEmpty()) {
                    val cid = chatId ?: return@setPositiveButton
                    val rid = receiverId ?: ""
                    chatRepository.sendDoubtMessage(cid, question, currentUsername, isGroup, rid) { success ->
                        Toast.makeText(this, if (success) "Question posted. A helpful reply can earn 5 UniCoins." else "Could not post question.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCodeDialog() {
        val etCode = android.widget.EditText(this).apply {
            hint = "Paste or write code snippet here..."
            minLines = 4
            setPadding(30, 20, 30, 20)
        }

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Share Code Snippet 💻")
            .setView(etCode)
            .setPositiveButton("Share Code") { _, _ ->
                val code = etCode.text.toString().trim()
                if (code.isNotEmpty()) {
                    val cid = chatId ?: return@setPositiveButton
                    val formattedText = "```kotlin\n$code\n```"
                    chatRepository.sendMessage(cid, formattedText, currentUsername, isGroup, receiverId) {
                        Toast.makeText(this, "Code snippet shared! 💻", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDuelRequestDialog() {
        if (isGroup) {
            Toast.makeText(this, "Quiz duels are available in 1-on-1 private chats!", Toast.LENGTH_SHORT).show()
            return
        }

        val subjects = arrayOf("Computer Science & Algorithms 💻", "AI & Machine Learning 🧠", "Web3 & Blockchain 🔗", "General Knowledge 🌍", "Physics & Math 📐")

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Challenge Partner to Quiz Duel ⚔️")
            .setItems(subjects) { _, which ->
                val selectedSubject = subjects[which].split(" ")[0]
                val cid = chatId ?: return@setItems
                val rid = receiverId ?: return@setItems

                chatRepository.sendDuelRequest(cid, rid, 25, selectedSubject) { success ->
                    if (success) {
                        Toast.makeText(this, "⚔️ Challenge sent! Waiting for partner to accept...", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Failed to send duel challenge", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTokenTransferDialog() {
        val cid = chatId ?: return
        val rid = receiverId ?: return
        
        val dialogView = layoutInflater.inflate(R.layout.dialog_token_transfer, null)
        val etAmount = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etTokenAmount)
        val etNote = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etTokenNote)
        
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton("Send") { _, _ ->
                val amount = etAmount.text.toString().toIntOrNull() ?: 0
                val note = etNote.text.toString().trim()
                if (amount > 0) {
                    chatRepository.sendTokenTransfer(cid, rid, amount, note) { success ->
                        if (success) Toast.makeText(this, "Tokens Sent! 💰", Toast.LENGTH_SHORT).show()
                        else Toast.makeText(this, "Insufficient balance or error", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun fetchCurrentUsername() {
        userRepository.getCurrentUser { user ->
            currentUsername = user?.name ?: user?.username ?: auth.currentUser?.displayName ?: "Student"
        }
    }

    private fun listenForMessages() {
        chatId?.let { id ->
            messageListener = chatRepository.listenForMessages(id, isProjectSync, null, {
                if (_binding != null) Toast.makeText(this, "Chat unavailable", Toast.LENGTH_SHORT).show()
            }) { messages, _, _ ->
                if (_binding == null) return@listenForMessages
                visibleChatMessages = messages
                if (!isProjectSync) auth.currentUser?.uid?.let { viewer ->
                    chatRepository.markChatAsRead(id, viewer, {
                        _binding != null && chatId == id && hasWindowFocus()
                    }) {}
                }
                adapter.updateMessages(messages) {
                    if (messages.isNotEmpty()) {
                        binding.rvMessages.post {
                            binding.rvMessages.smoothScrollToPosition(adapter.itemCount - 1)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        _binding?.btnVideoCall?.isEnabled = true
        if (_binding != null && !wallpaperBusy) applySavedWallpaper()
    }

    override fun onPause() {
        super.onPause()
        chatId?.let { id ->
            typingHandler.removeCallbacks(stopTypingRunnable)
            chatRepository.setTypingStatus(id, false)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        peerListener?.remove()
        chatRoomListener?.remove()
        messageListener?.remove()
        duelStartListener?.remove()
        wallpaperRequest?.dispose()
        wallpaperRequest = null
        _binding = null
    }
}
