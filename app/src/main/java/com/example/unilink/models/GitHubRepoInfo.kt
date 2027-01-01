package com.example.unilink.models

data class GitHubRepoInfo(
    var owner: String = "",
    var repoName: String = "",
    var repoUrl: String = "",
    var starsCount: Int = 0,
    var forksCount: Int = 0,
    var openIssuesCount: Int = 0,
    var primaryLanguage: String = "Kotlin",
    var lastCommitMessage: String? = null
) {
    companion object {
        fun parseUrl(rawUrl: String): GitHubRepoInfo? {
            val url = rawUrl.trim()
            if (!url.contains("github.com/")) return null
            val path = url.substringAfter("github.com/").trim('/')
            val parts = path.split('/')
            if (parts.size < 2) return null
            val owner = parts[0]
            val repo = parts[1].removeSuffix(".git")
            return GitHubRepoInfo(
                owner = owner,
                repoName = repo,
                repoUrl = "https://github.com/$owner/$repo",
                primaryLanguage = "Kotlin"
            )
        }
    }
}
