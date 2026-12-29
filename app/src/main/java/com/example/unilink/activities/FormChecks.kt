package com.example.unilink.activities

internal object FormChecks {
    fun name(value: String) = if (value.trim().length !in 1..100) "Enter a name of 1–100 characters" else null
    fun username(value: String) = if (value.trim().length !in 2..30) "Use 2–30 characters for your username" else null
    fun bio(value: String) = if (value.trim().length > 500) "Shorten your bio to 500 characters" else null
    fun title(value: String) = if (value.trim().length !in 1..80) "Enter a title of 1–80 characters" else null
    fun description(value: String) = if (value.trim().length !in 1..1000) "Describe the project in 1–1,000 characters" else null
    fun size(value: String) = value.trim().toIntOrNull()?.takeIf { it in 2..20 }
    fun entries(count: Int) = if (count > 30) "Use at most 30 comma-separated items" else null
    fun post(value: String, image: Boolean, story: Boolean = false) = when {
        value.isBlank() && !image -> "Write something or attach a photo"
        !story && value.trim().length > 5000 -> "Shorten your post to 5,000 characters"
        else -> null
    }
}
