package com.example.unilink.models

enum class UserRole(val label: String, val level: Int) {
    STUDENT("Student", 1),
    CLUB_MODERATOR("Club Moderator", 2),
    CLUB_ADMIN("Club Admin", 3),
    PLATFORM_MODERATOR("Platform Moderator", 4),
    PLATFORM_ADMIN("Platform Admin", 5);

    companion object {
        fun fromUser(user: User?): UserRole {
            if (user == null) return STUDENT
            return when {
                user.isAdmin -> PLATFORM_ADMIN
                user.userType.equals("Moderator", ignoreCase = true) -> PLATFORM_MODERATOR
                user.userType.equals("ClubAdmin", ignoreCase = true) -> CLUB_ADMIN
                user.userType.equals("ClubModerator", ignoreCase = true) -> CLUB_MODERATOR
                else -> STUDENT
            }
        }
    }
}
