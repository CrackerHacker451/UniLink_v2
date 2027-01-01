package com.example.unilink.utils

import com.example.unilink.models.User
import java.util.Locale
import kotlin.math.*

/**
 * Multi-Campus Architecture & Proximity Cluster Manager.
 *
 * Handles:
 * 1) Separate Campus Nodes / Partitioning.
 * 2) Automatic <= 2.0 km Proximity Clustering for neighboring colleges.
 * 3) Feature Division (Local Campus Hub vs. Global Surface).
 */
object CampusClusterManager {

    /** Maximum proximity threshold (2.0 km) for linking neighboring colleges into a joint cluster */
    const val MAX_CAMPUS_PROXIMITY_RADIUS_KM = 2.0

    data class ClusterHub(
        val hubId: String,
        val hubName: String,
        val colleges: List<String>,
        val isMultiCampusCluster: Boolean
    )

    enum class FeatureScope {
        CAMPUS_LOCAL, // Local Proximity / <= 2km Campus Hub (Radar, Barter, Notes, Arena, Doubts, Clubs)
        GLOBAL        // Global Worldwide Surface (Global Chat, Profile, Leaderboard, Hackathons)
    }

    /**
     * Calculates distance between two geographic coordinates in kilometers using the Haversine formula.
     */
    fun calculateDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        val rawDistance = earthRadiusKm * c
        return (round(rawDistance * 10.0) / 10.0).coerceAtLeast(0.0)
    }

    /**
     * Evaluates if two students or colleges are within the <= 2.0 km proximity boundary or same campus.
     */
    fun isWithinCampusProximity(
        lat1: Double?, lon1: Double?,
        lat2: Double?, lon2: Double?,
        college1: String?, college2: String?
    ): Boolean {
        if (!college1.isNullOrBlank() && !college2.isNullOrBlank() && college1.equals(college2, ignoreCase = true)) {
            return true
        }
        if (lat1 == null || lon1 == null || lat2 == null || lon2 == null) {
            return false
        }
        val distance = calculateDistanceKm(lat1, lon1, lat2, lon2)
        return distance <= MAX_CAMPUS_PROXIMITY_RADIUS_KM
    }

    /**
     * Resolves the Cluster Hub for a given user.
     * If neighboring colleges are <= 2km away, links them into a Joint Proximity Cluster.
     */
    fun resolveClusterHub(
        currentUser: User,
        allCampusUsers: List<User>
    ): ClusterHub {
        val myCollege = currentUser.collegeName?.trim().orEmpty().ifBlank { "Campus" }
        val myLat = currentUser.latitude
        val myLng = currentUser.longitude

        val nearbyColleges = mutableSetOf(myCollege)

        if (myLat != null && myLng != null) {
            allCampusUsers.forEach { targetUser ->
                val targetCollege = targetUser.collegeName?.trim()
                val targetLat = targetUser.latitude
                val targetLng = targetUser.longitude

                if (!targetCollege.isNullOrBlank() && targetLat != null && targetLng != null) {
                    val dist = calculateDistanceKm(myLat, myLng, targetLat, targetLng)
                    if (dist <= MAX_CAMPUS_PROXIMITY_RADIUS_KM) {
                        nearbyColleges.add(targetCollege)
                    }
                }
            }
        }

        val isMulti = nearbyColleges.size > 1
        val hubName = if (isMulti) {
            "Joint Campus Cluster (${nearbyColleges.take(2).joinToString(" + ")})"
        } else {
            "$myCollege Hub"
        }

        val hubId = nearbyColleges.sorted().joinToString("_").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]"), "")

        return ClusterHub(
            hubId = hubId,
            hubName = hubName,
            colleges = nearbyColleges.toList(),
            isMultiCampusCluster = isMulti
        )
    }

    /**
     * Categorizes features according to Local Campus Hub vs. Global Surface.
     */
    fun getFeatureScope(featureKey: String): FeatureScope {
        return when (featureKey.lowercase(Locale.ROOT)) {
            "radar", "nearby", "barter", "notes", "vault", "arena", "doubts", "squads", "clubs" -> FeatureScope.CAMPUS_LOCAL
            else -> FeatureScope.GLOBAL
        }
    }

    fun getCrossCollegeLeagues(): List<com.example.unilink.models.CrossCollegeLeague> {
        return listOf(
            com.example.unilink.models.CrossCollegeLeague(
                leagueId = "league_2026_spring",
                leagueName = "2026 Inter-Campus Hackathon League",
                participatingColleges = listOf("Newton School", "S-VYASA", "IIT Madras", "BITS Pilani"),
                leaderboard = listOf(
                    com.example.unilink.models.CollegeScoreRank("Newton School", 1450, 1, 48),
                    com.example.unilink.models.CollegeScoreRank("S-VYASA", 1120, 2, 34),
                    com.example.unilink.models.CollegeScoreRank("IIT Madras", 980, 3, 29)
                ),
                activeCompetitionsCount = 5,
                seasonStatus = "active"
            )
        )
    }
}
