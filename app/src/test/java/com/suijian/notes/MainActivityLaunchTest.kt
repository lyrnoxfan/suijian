package com.suijian.notes

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Launches the real MainActivity with the production dependency graph.
 *
 * This guards against runtime-only wiring failures (e.g. an unregistered ViewModel factory)
 * that plain ViewModel unit tests cannot see.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MainActivityLaunchTest {

    @Test
    fun appStartsAndShowsHomeWithoutCrashing() {
        val intent = Intent(
            ApplicationProvider.getApplicationContext(),
            MainActivity::class.java,
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity)
                assertNotNull(SuijianApplication.instance.container.noteRepository)
            }
        }
    }

    @Test
    fun shareIntakeActivityStartsForTextShare() {
        val intent = Intent(
            ApplicationProvider.getApplicationContext(),
            MainActivity::class.java,
        ).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "来自其他应用的分享文本")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity -> assertNotNull(activity) }
        }
    }
}
