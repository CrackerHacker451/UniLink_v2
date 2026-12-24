package com.example.unilink.activities

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import coil.load
import coil.transform.CircleCropTransformation
import com.example.unilink.R
import com.example.unilink.databinding.ActivityProfileSetupBinding
import com.example.unilink.models.User
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.ImageLoaderUtils
import com.example.unilink.utils.ThemeUtils
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale

class ProfileSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileSetupBinding
    private val auth = FirebaseAuth.getInstance()
    private val userRepository = UserRepository()
    private val storageRepository = com.example.unilink.repository.StorageRepository()
    private var existingUser: User? = null
    
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedImageUri = it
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
        binding.btnSaveProfile.isEnabled = false

        loadExistingProfile()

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
            pickImageLauncher.launch("image/*")
        }

        binding.btnSaveProfile.setOnClickListener {
            saveProfile()
        }

        startAnimations()
    }

    private fun startAnimations() {
        val pulse = android.view.animation.AnimationUtils.loadAnimation(this, R.anim.pulse)
        binding.btnSaveProfile.startAnimation(pulse)
    }

    private fun loadExistingProfile() {
        val uid = auth.currentUser?.uid ?: return
        binding.progressBar.visibility = View.VISIBLE
        userRepository.getUserById(uid) { user ->
            if (isFinishing || isDestroyed) return@getUserById
            binding.progressBar.visibility = View.GONE
            if (user != null) {
                existingUser = user
                populateFields(user)
                binding.btnSaveProfile.isEnabled = true
            } else {
                Toast.makeText(this, "Could not load your profile. Reopen it when connected.", Toast.LENGTH_LONG).show()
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

        if (user.userType == "School" || (!user.schoolName.isNullOrBlank() && user.collegeName.isNullOrBlank())) {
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
            fallbackName = user.name
        )
    }

    private fun saveProfile() {
        val fullName = binding.etFullName.text.toString().trim()
        val username = binding.etUsername.text.toString().trim()
        
        if (fullName.length !in 1..100 || username.length !in 2..30 || binding.etBio.text.toString().length > 500) {
            Toast.makeText(this, "Use 1–100 characters for name, 2–30 for username and up to 500 for bio.", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = auth.currentUser?.uid ?: return
        val user = existingUser?.takeIf { it.uid == uid } ?: return
        binding.btnSaveProfile.isEnabled = false
        
        user.name = fullName
        user.username = username
        user.bio = binding.etBio.text.toString().trim()
        user.city = binding.etCity.text.toString().trim()
        user.state = binding.etState.text.toString().trim()

        user.goals = binding.etGoals.text.toString().trim()
        user.skills = binding.etSkills.text.toString().trim().split(",").map { it.trim() }.filter { it.isNotEmpty() }

        
        if (binding.rbCollege.isChecked) {
            user.userType = "College"
            user.collegeName = binding.etCollegeName.text.toString().trim()
            user.branch = binding.etBranch.text.toString().trim()
            user.yearOrSemester = binding.etYear.text.toString().trim()
        } else {
            user.userType = "School"
            user.schoolName = binding.etSchoolName.text.toString().trim()
        }

        binding.progressBar.visibility = View.VISIBLE
        
        if (selectedImageUri != null) {
            storageRepository.uploadProfilePicture(uid, selectedImageUri!!) { url ->
                if (isFinishing || isDestroyed) return@uploadProfilePicture
                if (url != null) {
                    user.profileImageUrl = url
                    performSave(user)
                } else {
                    binding.btnSaveProfile.isEnabled = true
                    binding.progressBar.visibility = View.GONE
                    Toast.makeText(this, "Failed to upload image", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            performSave(user)
        }
    }

    private fun performSave(user: User) {
        if (auth.currentUser?.uid != user.uid) return
        val remove = com.google.firebase.firestore.FieldValue.delete()
        val fields = mutableMapOf<String, Any?>(
            "name" to user.name, "username" to user.username, "bio" to user.bio,
            "skills" to user.skills, "goals" to user.goals,
            "city" to user.city, "state" to user.state,
            "latitude" to remove, "longitude" to remove, "phoneNumber" to remove,
            "collegeName" to if (binding.rbCollege.isChecked) user.collegeName else remove,
            "branch" to if (binding.rbCollege.isChecked) user.branch else remove,
            "yearOrSemester" to if (binding.rbCollege.isChecked) user.yearOrSemester else remove,
            "schoolName" to if (binding.rbSchool.isChecked) user.schoolName else remove
        )
        if (selectedImageUri != null) fields["profileImageUrl"] = user.profileImageUrl
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(user.uid)
            .update(fields).addOnCompleteListener { result ->
            if (isFinishing || isDestroyed) return@addOnCompleteListener
            binding.btnSaveProfile.isEnabled = true
            val success = result.isSuccessful
            binding.progressBar.visibility = View.GONE
            if (success) {
                Toast.makeText(this, "Profile Saved!", Toast.LENGTH_SHORT).show()
                if (intent.getBooleanExtra("firstSetup",false) || com.example.unilink.utils.CampusLink.destination(intent) != null) {
                    startActivity(com.example.unilink.utils.CampusLink.forward(intent, android.content.Intent(this, MainActivity::class.java)))
                }
                finish()
            } else {
                Toast.makeText(this, "Failed to save profile", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
