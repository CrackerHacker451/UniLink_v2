package com.example.unilink

import android.content.Intent
import android.net.Uri
import android.widget.EditText
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.unilink.activities.CreatePostActivity
import com.example.unilink.activities.CreateTeamActivity
import com.example.unilink.utils.CampusLink
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LobbyUiTest {
    @Test fun forwardOnlyOnce() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("newtonslobby://campus/chat/abc"))
        val next = CampusLink.forward(intent, Intent())
        assertEquals("chat/abc", CampusLink.consume(next))
        assertNull(CampusLink.consume(next))
        assertNull(CampusLink.destination(Intent(Intent.ACTION_VIEW, Uri.parse("newtonslobby://campus/chat/abc?extra=true"))))
    }

    @Test fun composerRecreationAndNestedBack() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(CreatePostActivity::class.java).use { scenario ->
            scenario.onActivity { post ->
                val text = post.findViewById<EditText>(R.id.etPostContent)
                post.findViewById<View>(R.id.btnPost).performClick()
                assertNotNull(text.error)
                assertTrue(text.hasFocus())
                text.setText("Local draft")
                val remove = post.findViewById<View>(R.id.btnRemoveImage)
                assertEquals("Remove photo", remove.contentDescription.toString())
                assertTrue(remove.isFocusable)
            }
            scenario.recreate()
            scenario.onActivity { post ->
                assertEquals("Local draft", post.findViewById<EditText>(R.id.etPostContent).text.toString())
                post.startActivity(Intent(post, CreateTeamActivity::class.java))
            }
            instrumentation.waitForIdleSync()
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            androidx.test.espresso.Espresso.pressBackUnconditionally()
            instrumentation.waitForIdleSync()
            scenario.onActivity { post ->
                assertFalse(post.isFinishing)
                assertEquals("Local draft", post.findViewById<EditText>(R.id.etPostContent).text.toString())
            }
        }
    }

    @Test fun invalidTeamFocusAndKeyboard() {
        ActivityScenario.launch(CreateTeamActivity::class.java).use { scenario ->
            scenario.onActivity { team ->
                team.findViewById<View>(R.id.btnCreateTeam).performClick()
                val title = team.findViewById<EditText>(R.id.etTeamTitle)
                assertNotNull(title.error)
                assertTrue(title.hasFocus())
                assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT, title.imeOptions and android.view.inputmethod.EditorInfo.IME_MASK_ACTION)
                assertTrue(team.findViewById<View>(R.id.btnAiSuggest).measuredHeight >= 48 * team.resources.displayMetrics.density - 1)
                assertTrue(team.resources.configuration.fontScale >= 1.4f || com.google.firebase.FirebaseApp.getInstance().options.projectId != "demo-lobby-ui")
                assertTrue(title.createAccessibilityNodeInfo().isEditable)
                assertNotNull(title.createAccessibilityNodeInfo().error)
                title.setText("Demo")
            }
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
            scenario.onActivity { team ->
                assertTrue(team.findViewById<EditText>(R.id.etTeamDescription).hasFocus())
            }
        }
    }
}
