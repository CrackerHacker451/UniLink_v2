package com.example.unilink.activities

import android.net.Uri
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.example.unilink.repository.StorageRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class ProfileSaveModel : ViewModel() {
    enum class State { IDLE, SAVING, UPLOAD_FAILED, FAILED, SAVED }
    val state = MutableLiveData(State.IDLE)
    var draft: List<String>? = null

    fun save(uid: String, fields: MutableMap<String, Any?>, photo: Uri?) {
        if (state.value == State.SAVING) return
        state.value = State.SAVING
        fun commit() {
            if (FirebaseAuth.getInstance().uid != uid) {
                state.value = State.FAILED
                return
            }
            FirebaseFirestore.getInstance().collection("users").document(uid)
                .update(fields).addOnCompleteListener {
                    state.value = if (it.isSuccessful) State.SAVED else State.FAILED
                }
        }
        if (photo == null) commit()
        else StorageRepository().uploadProfilePicture(uid, photo) { url ->
            if (url.isNullOrBlank()) state.value = State.UPLOAD_FAILED
            else {
                fields["profileImageUrl"] = url
                commit()
            }
        }
    }
}
