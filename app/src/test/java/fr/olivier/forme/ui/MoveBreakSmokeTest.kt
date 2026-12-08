package fr.olivier.forme.ui

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import fr.olivier.forme.MainActivity
import fr.olivier.forme.feature.movebreak.reminder.MoveBreakWorker
import fr.olivier.forme.feature.movebreak.ui.MOVE_BREAK_SWITCH_TAG
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek

/** V2.31: Réglages › Pause active, off by default; switched on, every 45 min, Saturday added. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MoveBreakSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 15_000)

    private fun shot(name: String) {
        val dir = File("build/smoke-screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun state() = runBlocking {
        EntryPointAccessors.fromApplication(rule.activity.applicationContext, MoveBreakWorker.Deps::class.java).moveBreakReminder().state()
    }

    @Test
    fun switchedOnAndSet() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        rule.waitForHome()
        rule.openSettings()
        rule.onNode(hasText("Pause active") and hasClickAction()).performScrollTo().performClick()
        waitFor("Activer les rappels")
        rule.onNodeWithTag(MOVE_BREAK_SWITCH_TAG).assertIsOff().performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag(MOVE_BREAK_SWITCH_TAG) and isOn(), 15_000)
        waitFor("De 08:00 à 18:00")
        rule.onNode(hasText("45 min") and hasClickAction()).performClick()
        rule.onNode(hasContentDescription("Samedi") and hasClickAction()).performScrollTo().performClick()
        rule.waitUntil(15_000) { DayOfWeek.SATURDAY in state().days }
        shot("p1-move-break-settings")
        val s = state()
        assertTrue(s.enabled)
        assertEquals(DayOfWeek.entries.filter { it != DayOfWeek.SUNDAY }.toSet(), s.days)
        assertEquals(8 * 60 to 18 * 60, s.startMinutes to s.endMinutes)
        val stored = runBlocking { EntryPointAccessors.fromApplication(rule.activity.applicationContext, MoveBreakWorker.Deps::class.java).moveBreakSettings().current() }
        assertEquals(45, stored.intervalMinutes) // two quick taps: both kept
    }
}
