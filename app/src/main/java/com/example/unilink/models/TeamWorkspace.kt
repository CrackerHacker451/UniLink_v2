package com.example.unilink.models

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class TeamTask(
    var taskId: String = "",
    var title: String = "",
    var assigneeUid: String? = null,
    var assigneeName: String? = null,
    var status: String = "todo", // todo, in_progress, done
    @ServerTimestamp var createdAt: Date? = null
)

data class TeamWorkspace(
    var workspaceId: String = "",
    var teamId: String = "",
    var title: String = "",
    var tasks: List<TeamTask> = emptyList(),
    var sharedNotes: String? = null,
    @ServerTimestamp var updatedAt: Date? = null
)
