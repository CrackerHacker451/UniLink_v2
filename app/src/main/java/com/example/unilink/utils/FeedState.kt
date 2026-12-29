package com.example.unilink.utils

enum class FeedState(val label: String, val retry: Boolean = false) {
    LOADING("Loading campus posts…"),
    REFRESH("Refreshing posts…"),
    OLDER("Loading older posts…"),
    CACHE("Showing saved posts. Tap to reconnect.", true),
    WAITING("No response yet. Tap to retry.", true),
    FAILED("Could not refresh campus posts. Tap to retry.", true),
    OLDER_FAILED("Could not load older posts. Tap to retry.", true),
    SEARCH("No visible posts in this batch. Check older posts.", true),
    EMPTY("No campus posts yet. Use Create post to share one."),
    READY("");

    companion object {
        fun snapshot(cached: Boolean, empty: Boolean, more: Boolean, extending: Boolean) = when {
            cached && extending -> OLDER
            cached && empty -> LOADING
            cached -> CACHE
            !empty -> READY
            more -> SEARCH
            else -> EMPTY
        }
    }
}

fun <T> uniquePosts(posts: List<T>, id: (T) -> String) = posts.distinctBy(id)
