package com.example.unilink.activities

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.unilink.R

/** All example actions live only as long as this dialog. */
internal object CampusPreview {
    fun show(context: Context) {
        fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(12))
            setBackgroundColor(Color.rgb(12, 21, 39))
        }
        fun LinearLayout.label(value: String, size: Int, color: String) {
            addView(TextView(context).apply {
                text = value
                textSize = size.toFloat()
                setTextColor(Color.parseColor(color))
                setPadding(0, 0, 0, dp(7))
            })
        }
        content.label("OFFLINE PREVIEW   /   SAMPLE DATA", 12, "#81E6D9")
        content.label("Around campus", 25, "#FFFFFF")
        content.label("Try joining a club or saving an event. Closing this tour resets your choices.", 14, "#CBD5E1")
        fun card(category: String, title: String, detail: String, action: String, undo: String) {
            val panel = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.rgb(28, 43, 68))
                }
                setPadding(dp(16), dp(16), dp(16), dp(12))
            }
            panel.label(category, 12, "#93C5FD")
            panel.label(title, 20, "#FFFFFF")
            panel.label(detail, 14, "#DCE6F5")
            panel.addView(Button(context).apply {
                isAllCaps = false
                minHeight = dp(48)
                var selected = false
                fun render() {
                    text = if (selected) undo else action
                    setTextColor(Color.rgb(12, 21, 39))
                    backgroundTintList = android.content.res.ColorStateList.valueOf(
                        Color.parseColor(if (selected) "#81E6D9" else "#BFDBFE")
                    )
                }
                render()
                setOnClickListener {
                    selected = !selected
                    render()
                }
            })
            content.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        card("CLUBS", "Robotics Club", "Build a rain gauge with the makers team. Beginners welcome.", "Join club", "Joined · Leave club")
        card("EVENTS", "Prototype night", "Friday · 5 pm · Maker Lab\nBring a project for a live demo.", "Save event", "Saved · Remove event")
        card("STUDY GROUPS", "Physics revision", "Library · Room 2\nPractice motion and forces with classmates.", "Join group", "Joined · Leave group")
        AlertDialog.Builder(context)
            .setView(ScrollView(context).apply { addView(content) })
            .setPositiveButton(R.string.close_preview, null)
            .show()
    }
}
