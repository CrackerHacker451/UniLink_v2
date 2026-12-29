package com.example.unilink

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.unilink.activities.CreatePostActivity
import com.example.unilink.activities.ProfileSaveModel
import com.example.unilink.activities.ProfileSetupActivity
import com.example.unilink.fragments.HomeFragment
import com.example.unilink.utils.FeedState
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

// Install endpoints before any screen or repository can start a query.
class LobbyRunner : androidx.test.runner.AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: android.app.Application) {
        super.callApplicationOnCreate(app)
        if (FirebaseApp.getInstance().options.projectId == "demo-lobby-ui") {
            FirebaseAuth.getInstance().useEmulator("10.0.2.2", 9099)
            FirebaseFirestore.getInstance().useEmulator("10.0.2.2", 8080)
            FirebaseStorage.getInstance().useEmulator("10.0.2.2", 9199)
        }
    }
}

@RunWith(AndroidJUnit4::class)
class LobbyStageTest {
    private fun <T> Task<T>.waitResult(): T = Tasks.await(this, 45, TimeUnit.SECONDS)

    private fun <A : android.app.Activity> ActivityScenario<A>.until(label: String, ready: (A) -> Boolean) {
        repeat(200) {
            var done = false
            onActivity { done = ready(it) }
            if (done) return
            Thread.sleep(100)
        }
        fail("Timed out waiting for $label")
    }

    @Test fun isolatedProfileAndFeed() {
        assumeTrue(FirebaseApp.getInstance().options.projectId == "demo-lobby-ui")
        val auth = FirebaseAuth.getInstance()
        val db = FirebaseFirestore.getInstance()
        assertEquals("10.0.2.2:8080", db.firestoreSettings.host)
        auth.signOut()
        fun login() {
            auth.signInWithEmailAndPassword("fixture@example.invalid", "test-fixture-only").waitResult()
            assertEquals("fixture", auth.uid)
        }

        // An unauthenticated read must fail under the real rules.
        ActivityScenario.launch(CreatePostActivity::class.java).use { host ->
            host.onActivity {
                it.supportFragmentManager.beginTransaction()
                    .replace(android.R.id.content, HomeFragment()).commitNow()
            }
            fun state(expected: FeedState) {
                host.until(expected.name) {
                    val label = it.findViewById<TextView>(R.id.tvFeedState)
                    label.text.toString() == expected.label &&
                        !it.findViewById<SwipeRefreshLayout>(R.id.swipeRefreshHome).isRefreshing
                }
            }
            state(FeedState.FAILED)
            login()
            db.disableNetwork().waitResult()
            host.onActivity { it.findViewById<View>(R.id.tvFeedState).performClick() }
            state(FeedState.WAITING)
            db.enableNetwork().waitResult()
            host.onActivity { it.findViewById<View>(R.id.tvFeedState).performClick() }
            state(FeedState.EMPTY)
            val row = mapOf("timestamp" to 1L, "postId" to "same", "authorId" to "fixture",
                "content" to "Isolated fixture", "authorName" to "Fixture")
            db.collection("posts").document("a").set(row).waitResult()
            db.collection("posts").document("b").set(row).waitResult()
            db.collection("posts").document("c").set(row + ("postId" to "different")).waitResult()
            host.until("two unique posts") {
                it.findViewById<RecyclerView>(R.id.rvActivityFeed).adapter?.itemCount == 2
            }
            db.disableNetwork().waitResult()
            state(FeedState.CACHE)
            db.enableNetwork().waitResult()
        }

        fun editor() = ActivityScenario.launch(ProfileSetupActivity::class.java).apply {
            until("profile loaded") { it.findViewById<View>(R.id.btnSaveProfile).isEnabled }
        }
        editor().use { screen ->
            screen.until("editor window") { it.hasWindowFocus() }
            screen.onActivity {
                it.findViewById<EditText>(R.id.etBio).setText("Cancel this")
                it.onBackPressedDispatcher.onBackPressed()
            }
            onView(withText("Discard"))
                .inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog())
                .perform(click())
        }
        editor().use { screen ->
            screen.onActivity {
                val bio = it.findViewById<EditText>(R.id.etBio)
                assertEquals("Before", bio.text.toString())
                bio.setText("After")
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            screen.until("landscape draft") {
                it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                    it.findViewById<View>(R.id.btnSaveProfile).isEnabled &&
                    it.findViewById<EditText>(R.id.etBio).text.toString() == "After"
            }
            screen.onActivity {
                ViewModelProvider(it)[ProfileSaveModel::class.java].save("fixture", mutableMapOf(),
                    Uri.parse("content://invalid.fixture/missing.jpg"))
            }
            screen.until("upload error") {
                it.findViewById<TextView>(R.id.profileStatus).text.startsWith("Photo upload failed") &&
                    it.findViewById<View>(R.id.btnSaveProfile).isEnabled
            }
            screen.onActivity {
                assertEquals("After", it.findViewById<EditText>(R.id.etBio).text.toString())
                it.findViewById<View>(R.id.btnSaveProfile).performClick()
            }
            db.waitForPendingWrites().waitResult()
            val saved = db.document("users/fixture").get(Source.SERVER).waitResult()
            assertEquals("After", saved.getString("bio"))
            assertEquals("Student", saved.getString("userType"))
            assertEquals(false, saved.getBoolean("isAdmin"))
        }
        editor().use { screen ->
            screen.onActivity { assertEquals("After", it.findViewById<EditText>(R.id.etBio).text.toString()) }
        }
        auth.signOut()
    }
}
