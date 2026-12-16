package com.example.unilink.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectImageTest {
    private val id = "12345678-1234-1234-1234-123456789012"

    @Test fun projectAndAuthorScopeTheStorageObject() {
        assertEquals("teams/team/attachments/alice/$id.jpg", ProjectImage.path("team", "alice", id))
    }

    @Test fun rejectsLinksAndPathSegments() {
        for (value in listOf("", " ", "..", ".", "a/b", "https://example.org/photo", "a\\b")) {
            assertNull(ProjectImage.path(value, "alice", id))
            assertNull(ProjectImage.path("team", value, id))
            assertNull(ProjectImage.path("team", "alice", value))
        }
        assertNull(ProjectImage.path("team", "alice", "$id.jpg"))
    }
}
