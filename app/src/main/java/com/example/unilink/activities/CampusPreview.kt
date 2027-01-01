package com.example.unilink.activities

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.view.Window
import com.example.unilink.R
import com.example.unilink.databinding.DialogCampusPreviewBinding
import com.example.unilink.utils.HapticUtils

/** All example actions live only as long as this dialog. */
internal object CampusPreview {

    fun show(context: Context) {
        val dialog = PreviewDialog(context)
        dialog.show()
    }

    private class PreviewDialog(context: Context) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

        private lateinit var binding: DialogCampusPreviewBinding

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            requestWindowFeature(Window.FEATURE_NO_TITLE)

            binding = DialogCampusPreviewBinding.inflate(layoutInflater)
            setContentView(binding.root)

            window?.apply {
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundDrawable(ColorDrawable(Color.parseColor("#030712")))
                @Suppress("DEPRECATION")
                statusBarColor = Color.parseColor("#030712")
            }

            setupViews()
        }

        private fun setupViews() {
            binding.btnBack.setOnClickListener {
                HapticUtils.playSelection(it)
                dismiss()
            }
            binding.btnCloseBottom.setOnClickListener {
                HapticUtils.playSelection(it)
                dismiss()
            }

            setupCardAction(
                button = binding.btnClubAction,
                normalText = context.getString(R.string.preview_club_action_join),
                toggledText = context.getString(R.string.preview_club_action_joined),
            )

            setupCardAction(
                button = binding.btnEventAction,
                normalText = context.getString(R.string.preview_event_action_save),
                toggledText = context.getString(R.string.preview_event_action_saved),
            )

            setupCardAction(
                button = binding.btnStudyAction,
                normalText = context.getString(R.string.preview_study_action_join),
                toggledText = context.getString(R.string.preview_study_action_joined),
            )
        }

        private fun setupCardAction(
            button: com.google.android.material.button.MaterialButton,
            normalText: String,
            toggledText: String,
        ) {
            var selected = false
            fun updateState() {
                button.text = if (selected) toggledText else normalText
                if (selected) {
                    button.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#10B981"))
                    button.setTextColor(Color.parseColor("#030712"))
                    button.setIconResource(R.drawable.ic_preview_check)
                    button.iconTint = ColorStateList.valueOf(Color.parseColor("#030712"))
                } else {
                    button.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#06B6D4"))
                    button.setTextColor(Color.parseColor("#030712"))
                    button.icon = null
                }
            }
            updateState()
            button.setOnClickListener {
                HapticUtils.playSelection(it)
                selected = !selected
                updateState()
            }
        }
    }
}
