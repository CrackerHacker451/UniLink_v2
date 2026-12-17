package com.example.unilink.repository

/** Only the message ID crosses Firestore. Derive the object from its project and sender. */
internal object ProjectImage {
    const val TYPE = "project_image"
    const val MAX_BYTES = 8L * 1024 * 1024
    private val uuid = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

    fun path(project: String, sender: String, id: String): String? {
        if (!uuid.matches(id)) return null
        if (listOf(project, sender).any { it.isBlank() || it == "." || it == ".." || '/' in it || '\\' in it }) return null
        return "teams/$project/attachments/$sender/$id.jpg"
    }
}
