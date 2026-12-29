package com.example.unilink.activities

import android.widget.EditText
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal fun EditText.invalid(message: String?): Boolean {
    error = message
    if (message == null) return false
    requestFocus()
    announceForAccessibility(message)
    return true
}

internal fun View.fitForm() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout())
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}
