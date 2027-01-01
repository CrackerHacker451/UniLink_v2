package com.example.unilink.models

data class CollegeScoreRank(
    var collegeName: String = "",
    var totalPoints: Int = 0,
    var rank: Int = 1,
    var participatingStudents: Int = 0
)

data class CrossCollegeLeague(
    var leagueId: String = "",
    var leagueName: String = "2026 Inter-Campus Hackathon League",
    var participatingColleges: List<String> = listOf("Newton School", "S-VYASA", "IIT Madras", "BITS Pilani"),
    var leaderboard: List<CollegeScoreRank> = emptyList(),
    var activeCompetitionsCount: Int = 4,
    var seasonStatus: String = "active" // active, playoffs, season_ended
)
