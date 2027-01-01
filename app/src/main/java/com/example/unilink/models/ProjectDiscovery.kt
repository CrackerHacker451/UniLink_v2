package com.example.unilink.models

internal enum class TeamFilter(val label: String) {
    EXPLORE("All projects"), OPEN("Open spots"), MINE("My teams"), EVENTS("Hackathons")
}

internal enum class StackFilter(val label: String, val terms: Set<String> = emptySet()) {
    ALL("All skills"),
    AI("AI", setOf("ai", "ml", "machine learning", "artificial intelligence", "llm")),
    DEV("Development", setOf("dev", "development", "developer", "kotlin", "android", "python", "web", "react", "frontend", "backend", "ios", "javascript")),
    DESIGN("Design", setOf("design", "designer", "ui", "ux", "figma")),
    RESEARCH("Research", setOf("research", "researcher", "science", "analysis"))
}

internal fun discoverProjects(
    projects: List<Project>, viewer: String, filter: TeamFilter, stack: StackFilter,
    query: String, now: Long
): List<Project> {
    val terms = query.trim().lowercase().split(Regex("\\s+"))
    return projects.filter { project ->
        val joined = project.ownerId == viewer || viewer in project.members
        val active = !project.status.equals("Completed", true)
        val matches = when (filter) {
            TeamFilter.EXPLORE -> true
            TeamFilter.MINE -> joined
            TeamFilter.OPEN -> !joined && project.members.size < project.effectiveMaxMembers
            TeamFilter.EVENTS -> !project.hackathonName.isNullOrBlank() ||
                project.tags.orEmpty().any { it.equals("hackathon", true) }
        }
        val fields = (project.effectiveSkills + project.tags.orEmpty() +
            listOfNotNull(project.displayTitle, project.lookingFor)).joinToString(" ").lowercase()
        val search = listOfNotNull(fields, project.description, project.hackathonName, project.ownerName)
            .joinToString(" ").lowercase()
        active && matches && terms.all { it in search } &&
            (stack == StackFilter.ALL || stack.terms.any { term ->
                Regex("\\b" + Regex.escape(term) + "\\b").containsMatchIn(fields)
            })
    }.sortedWith(compareByDescending<Project> { (it.boostUntil?.time ?: 0) > now }
        .thenByDescending { it.createdAt?.time ?: 0L }.thenBy { it.projectId })
}
