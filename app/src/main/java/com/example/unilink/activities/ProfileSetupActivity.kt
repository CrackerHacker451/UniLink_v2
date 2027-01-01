package com.example.unilink.activities

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.unilink.R
import com.example.unilink.databinding.ActivityProfileSetupBinding
import com.example.unilink.models.User
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.ImageLoaderUtils
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth

class ProfileSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileSetupBinding
    private val auth = FirebaseAuth.getInstance()
    private val userRepository = UserRepository()
    private val editor by lazy { androidx.lifecycle.ViewModelProvider(this)[ProfileSaveModel::class.java] }
    private var original: List<String>? = null
    private val inputs get() = with(binding) {
        listOf(etFullName, etUsername, etBio, etCity, etState, etSkills, etGoals,
            etSchoolName, etCollegeName, etBranch, etYear)
    }

    private fun values() = inputs.map { it.text.toString() } + binding.rbCollege.isChecked.toString()
    private fun editable(enabled: Boolean) {
        inputs.forEach { it.isEnabled = enabled }
        binding.rbCollege.isEnabled = enabled
        binding.rbSchool.isEnabled = enabled
        binding.btnPickImage.isEnabled = enabled
        binding.btnSaveProfile.isEnabled = enabled
    }

    private fun status(message: String) {
        binding.profileStatus.text = message
        binding.profileStatus.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
        if (message.isNotBlank()) binding.profileStatus.post {
            val view = binding.profileStatus
            view.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.width, view.height))
        }
    }

    private var existingUser: User? = null
    
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedImageUri = it
            status("Photo selected. Save to apply it.")
            ImageLoaderUtils.loadSmartImage(
                imageView = binding.ivSetupAvatar,
                url = it.toString(),
                placeholderRes = R.drawable.ic_profile_placeholder,
                isCircle = true
            )
        }
    }

    private var selectedImageUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityProfileSetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnGetLocation.visibility = View.GONE
        binding.root.fitForm()
        binding.toolbar.title = if (intent.getBooleanExtra("firstSetup", false)) "Complete profile" else "Edit profile"
        binding.toolbar.setNavigationIcon(R.drawable.ic_lobby_up)
        binding.toolbar.navigationContentDescription = "Back"
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (editor.state.value == ProfileSaveModel.State.SAVING) {
                    status("Saving in progress. Leaving will not cancel the save.")
                }
                if (original == null || (original == values() && selectedImageUri == null)) {
                    finish()
                    return
                }
                val saving = editor.state.value == ProfileSaveModel.State.SAVING
                androidx.appcompat.app.AlertDialog.Builder(this@ProfileSetupActivity)
                    .setMessage(if (saving) "Save is still pending. Leave without waiting?" else "Discard unsaved profile changes?")
                    .setNegativeButton(if (saving) "Wait" else "Keep editing", null)
                    .setPositiveButton(if (saving) "Leave" else "Discard") { _, _ -> finish() }.show()
            }
        })
        inputs.forEach { it.isSaveEnabled = false }
        binding.rbCollege.isSaveEnabled = false
        binding.rbSchool.isSaveEnabled = false

        binding.rgUserType.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId == binding.rbCollege.id) {
                binding.llCollegeFields.visibility = View.VISIBLE
                binding.llSchoolFields.visibility = View.GONE
            } else {
                binding.llCollegeFields.visibility = View.GONE
                binding.llSchoolFields.visibility = View.VISIBLE
            }
        }

        binding.btnPickImage.setOnClickListener {
            try {
                pickImageLauncher.launch("image/*")
            } catch (_: android.content.ActivityNotFoundException) {
                status("No image picker available. You can still save without a new photo.")
            }
        }

        binding.btnSaveProfile.setOnClickListener {
            saveProfile()
        }

        binding.retryProfile.setOnClickListener { loadExistingProfile() }
        editor.state.observe(this) { state ->
            if (existingUser == null) return@observe
            renderSave(state)
        }
        if (savedInstanceState?.getString("owner") == auth.uid && auth.uid != null) {
            editor.draft = savedInstanceState?.getStringArrayList("fields")
            selectedImageUri = savedInstanceState?.getString("photo")?.let { Uri.parse(it) }
        }
        loadExistingProfile()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        existingUser?.let {
            outState.putString("owner", it.uid)
            outState.putStringArrayList("fields", ArrayList(values()))
            outState.putString("photo", selectedImageUri?.toString())
        }
        super.onSaveInstanceState(outState)
    }

    private fun loadExistingProfile() {
        editable(false)
        binding.retryProfile.visibility = View.GONE
        val uid = auth.uid
        if (uid == null) {
            status("Sign in again to edit your profile.")
            return
        }
        status("Loading profile…")
        binding.progressBar.visibility = View.VISIBLE
        userRepository.getUserById(uid) { user ->
            if (isFinishing || isDestroyed) return@getUserById
            binding.progressBar.visibility = View.GONE
            if (user == null || user.uid != uid || auth.uid != uid) {
                status("Could not load your profile. Check your connection and retry.")
                binding.retryProfile.visibility = View.VISIBLE
                return@getUserById
            }
            existingUser = user
            populateFields(user)
            original = values()
            editor.draft?.takeIf { it.size == inputs.size + 1 }?.let { draft ->
                inputs.forEachIndexed { index, field -> field.setText(draft[index]) }
                binding.rgUserType.check(if (draft.last().toBoolean()) binding.rbCollege.id else binding.rbSchool.id)
                selectedImageUri?.let { ImageLoaderUtils.loadSmartImage(binding.ivSetupAvatar, it.toString(), isCircle = true) }
            }
            editor.draft = null
            renderSave(editor.state.value ?: ProfileSaveModel.State.IDLE)
        }
    }

    private fun renderSave(state: ProfileSaveModel.State) {
        val saving = state == ProfileSaveModel.State.SAVING
        editable(!saving)
        binding.progressBar.visibility = if (saving) View.VISIBLE else View.GONE
        binding.btnSaveProfile.text = if (saving) "Saving…" else "Save changes"
        when (state) {
            ProfileSaveModel.State.IDLE -> status("")
            ProfileSaveModel.State.SAVING -> status("Saving profile…")
            ProfileSaveModel.State.UPLOAD_FAILED -> status("Photo upload failed. Choose another photo or tap Save changes to retry.")
            ProfileSaveModel.State.FAILED -> status("Profile could not be saved. Your edits are here. Check your connection and try again.")
            ProfileSaveModel.State.SAVED -> {
                if (auth.uid != existingUser?.uid || isFinishing) return
                Toast.makeText(this, "Profile saved", Toast.LENGTH_SHORT).show()
                if (intent.getBooleanExtra("firstSetup", false) || com.example.unilink.utils.CampusLink.destination(intent) != null) {
                    startActivity(com.example.unilink.utils.CampusLink.forward(intent, android.content.Intent(this, MainActivity::class.java)))
                }
                finish()
            }
        }
    }

    private fun populateFields(user: User) {
        binding.etFullName.setText(user.name)
        binding.etUsername.setText(user.username)
        binding.etBio.setText(user.bio)
        binding.etCity.setText(user.city)
        binding.etState.setText(user.state)

        binding.etSkills.setText(user.skills?.joinToString(", "))
        binding.etGoals.setText(user.goals)

        if (user.collegeName.isNullOrBlank() && (user.userType == "School" || !user.schoolName.isNullOrBlank())) {
            binding.rbSchool.isChecked = true
            binding.etSchoolName.setText(user.schoolName)
        } else {
            binding.rbCollege.isChecked = true
            binding.etCollegeName.setText(user.collegeName)
            binding.etBranch.setText(user.branch)
            binding.etYear.setText(user.yearOrSemester)
        }
        
        ImageLoaderUtils.loadSmartImage(
            imageView = binding.ivSetupAvatar,
            url = user.profileImageUrl,
            placeholderRes = R.drawable.ic_profile_placeholder,
            isCircle = true,
            fallbackName = null
        )
    }

    private fun saveProfile() {
        val fullName = binding.etFullName.text.toString().trim()
        val username = binding.etUsername.text.toString().trim()
        
        if (binding.etFullName.invalid(FormChecks.name(fullName))) return
        if (binding.etUsername.invalid(FormChecks.username(username))) return
        if (binding.etBio.invalid(FormChecks.bio(binding.etBio.text.toString()))) return
        val uid = existingUser?.uid
        if (uid == null || auth.uid != uid) {
            status("Your session changed. Sign in again before saving.")
            return
        }
        val user = existingUser?.copy() ?: return

        user.name = fullName
        user.username = username
        user.bio = binding.etBio.text.toString().trim()
        user.city = binding.etCity.text.toString().trim()
        user.state = binding.etState.text.toString().trim()

        user.goals = binding.etGoals.text.toString().trim()
        user.skills = binding.etSkills.text.toString().trim().split(",").map { it.trim() }.filter { it.isNotEmpty() }

        
        if (binding.rbCollege.isChecked) {
            user.collegeName = binding.etCollegeName.text.toString().trim()
            user.branch = binding.etBranch.text.toString().trim()
            user.yearOrSemester = binding.etYear.text.toString().trim()
        } else {
            user.schoolName = binding.etSchoolName.text.toString().trim()
        }

        val remove = com.google.firebase.firestore.FieldValue.delete()
        val fields = mutableMapOf<String, Any?>(
            "name" to user.name, "username" to user.username, "bio" to user.bio,
            "skills" to user.skills, "goals" to user.goals,
            "city" to user.city, "state" to user.state,
            "userType" to user.userType,
            "latitude" to remove, "longitude" to remove, "phoneNumber" to remove,
            "collegeName" to if (binding.rbCollege.isChecked) user.collegeName else remove,
            "branch" to if (binding.rbCollege.isChecked) user.branch else remove,
            "yearOrSemester" to if (binding.rbCollege.isChecked) user.yearOrSemester else remove,
            "schoolName" to if (binding.rbSchool.isChecked) user.schoolName else remove
        )
        editor.save(uid, fields, selectedImageUri)
    }
}
