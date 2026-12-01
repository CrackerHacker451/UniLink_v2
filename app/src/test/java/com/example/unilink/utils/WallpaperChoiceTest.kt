package com.example.unilink.utils

import org.junit.Assert.*
import org.junit.Test

class WallpaperChoiceTest {
    @Test fun chatOverrideWins() {
        val default = WallpaperChoice("banner_nebula", "#A855F7")
        val specific = WallpaperChoice("banner_lightning", "#22D3EE")
        assertEquals(specific, WallpaperChoice.resolve(specific, default))
        assertEquals(default, WallpaperChoice.resolve(null, default))
    }

    @Test fun explicitNoneOverridesDefault() {
        val none = WallpaperChoice(WallpaperChoice.NONE)
        assertEquals(none, WallpaperChoice.resolve(none, WallpaperChoice("banner_nebula")))
    }

    @Test fun rejectsExternalAndTemporaryPaths() {
        listOf("content://gallery/123", "https://example.com/a.jpg", "../photo.jpg", "/sdcard/image.jpg").forEach {
            assertNull(WallpaperChoice.decode(it))
        }
    }

    @Test fun acceptsPersistedPhotoAndValidAccent() {
        val choice = WallpaperChoice("photo_12345678-1234-1234-1234-123456789abc.jpg", "#123456")
        assertEquals(choice, WallpaperChoice.decode(choice.encode()))
        assertEquals("", WallpaperChoice.decode("banner_nebula|bad")?.accent)
    }
}
