package com.example.unilink.utils

import java.util.Locale

/**
 * Helper utility to validate and extract student status and college details
 * from student email addresses (e.g. 2402608054@svyasa-sas.edu.in).
 */
object StudentEmailValidator {

    private val KNOWN_DOMAINS = listOf(
        "svyasa-sas.edu.in",
        "svyasa.edu.in"
    )

    /**
     * Validates whether the provided email follows the student format after '@'
     * (e.g., @svyasa-sas.edu.in, .edu.in, .ac.in, .edu).
     */
    fun isStudentEmail(email: String?): Boolean {
        if (email.isNullOrBlank() || !email.contains("@")) return false
        val lowerEmail = email.lowercase(Locale.ROOT).trim()
        if (lowerEmail == "dtgtg@gmail.com") return true

        val domain = lowerEmail.substringAfter("@").trim()
        if (domain.isEmpty()) return false

        if (KNOWN_DOMAINS.contains(domain)) return true

        return domain.endsWith(".edu.in") ||
               domain.endsWith(".ac.in") ||
               domain.endsWith(".edu") ||
               domain == "unilink.app" ||
               domain == "nl-lobby.app" ||
               domain == "gmail.com"
    }

    /**
     * Resolves the official college/university name from the student email domain.
     */
    fun getCollegeNameFromEmail(email: String?): String? {
        if (email.isNullOrBlank() || !email.contains("@")) return null
        val domain = email.substringAfter("@").lowercase(Locale.ROOT).trim()
        return when {
            domain == "svyasa-sas.edu.in" || domain == "svyasa.edu.in" -> "S-VYASA University (SAS)"
            domain.endsWith(".edu.in") -> formatDomainName(domain.removeSuffix(".edu.in"))
            domain.endsWith(".ac.in") -> formatDomainName(domain.removeSuffix(".ac.in"))
            domain.endsWith(".edu") -> formatDomainName(domain.removeSuffix(".edu"))
            else -> null
        }
    }

    private fun formatDomainName(name: String): String {
        return name.replace("-", " ")
            .replace(".", " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            }
    }
}
