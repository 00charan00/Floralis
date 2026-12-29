package com.floralis.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.floralis.app.data.models.WeightEntry
import com.floralis.app.presentation.MainViewModel
import com.floralis.app.security.PinHasher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented UI tests. The activity is launched by the rule before [wipe] runs, so tests wait for the wiped state
 * to be rendered instead of assuming it.
 */
class FloralisUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FloralisApp
    private val repo get() = app.repository

    @Before fun wipe() {
        // Pre-grant notifications so Android's permission dialog (shown at the end of onboarding) doesn't cover the UI.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { repo.deleteEverything() }
    }

    /** True once any node containing [text] exists. Tolerates the very first frames, before compose has a hierarchy. */
    private fun has(text: String): Boolean = try {
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    } catch (_: IllegalStateException) { false }

    private fun waitFor(text: String) = rule.waitUntil(10_000) { has(text) }

    /** A finished setup. The backup folder is a fake URI: the system folder picker can't be driven from a test. */
    private fun onboard(name: String = "Sam") = runBlocking {
        repo.updateSettings { it.copy(backupFolderUri = "content://test/backup") }
        repo.updateProfile { it.copy(name = name, onboarded = true) }
    }

    @Test fun onboardingFlowReachesHome() {
        waitFor("What should we call you?")
        rule.onNodeWithText("Floralis").assertIsDisplayed()
        rule.onNodeWithText("What should we call you?").performTextInput("Sam")
        rule.onNodeWithText("Continue").performClick()   // -> about you
        waitFor("About you")
        rule.onNodeWithText("Skip").performClick()       // dob, height, weight
        waitFor("Your cycle")
        rule.onNodeWithText("Skip").performClick()       // last period
        waitFor("Gentle reminders")
        rule.onNodeWithText("Start blooming").performClick()
        // The mandatory backup folder comes next; the picker can't be driven here, so the choice is made directly.
        waitFor("Automatic backup")
        rule.onNodeWithText("Continue").assertIsNotEnabled()
        runBlocking { repo.updateSettings { it.copy(backupFolderUri = "content://test/backup") } }
        waitFor("Welcome")
        rule.onNodeWithText("Welcome", substring = true).assertIsDisplayed()
        assertTrue(repo.data.value.profile.onboarded)
        assertEquals("Sam", repo.data.value.profile.name)
    }

    @Test fun nameIsRequiredToLeaveTheFirstStep() {
        waitFor("What should we call you?")
        rule.onNodeWithText("Continue").performClick()
        waitFor("Please tell us what to call you")
        assertFalse(has("About you"))
    }

    @Test fun existingUserWithoutNameOrFolderMustFinishSetup() {
        runBlocking { repo.updateProfile { it.copy(onboarded = true) } }   // an earlier version's profile: no name, no folder
        waitFor("Almost there")
        rule.onNodeWithText("Continue").assertIsNotEnabled()
        rule.onNodeWithText("What should we call you?").performTextInput("Sam")
        rule.onNodeWithText("Continue").assertIsNotEnabled()   // still needs the backup folder
        runBlocking { repo.updateSettings { it.copy(backupFolderUri = "content://test/backup") } }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Continue")).fetchSemanticsNodes().isNotEmpty() && try { rule.onNodeWithText("Continue").assertIsEnabled(); true } catch (_: AssertionError) { false } }
        rule.onNodeWithText("Continue").performClick()
        waitFor("Welcome")
        assertEquals("Sam", repo.data.value.profile.name)
    }

    @Test fun invalidHeightBlocksOnboardingAndShowsAMessage() {
        waitFor("What should we call you?")
        rule.onNodeWithText("What should we call you?").performTextInput("Sam")
        rule.onNodeWithText("Continue").performClick()
        waitFor("About you")
        rule.onNodeWithText("Height (cm)").performTextInput("50")
        rule.onNodeWithText("Continue").performClick()
        waitFor("Height should be between")
        assertFalse(repo.data.value.profile.onboarded)
    }

    @Test fun preferencesPersistAfterOnboarding() {
        runBlocking {
            repo.updateProfile { it.copy(name = "Sam", onboarded = true) }
            repo.updateProfile { it.copy(heightCm = 165f) }
            repo.saveWeight(WeightEntry("w1", "2026-01-01", 58.5f))
        }
        val reloaded = com.floralis.app.data.repository.FloralisRepository(app.filesDir)
        runBlocking { reloaded.load() }
        assertEquals(165f, reloaded.data.value.profile.heightCm)
        assertEquals(58.5f, reloaded.data.value.weights.single().kg)
        assertEquals("Sam", reloaded.data.value.profile.name)
    }

    @Test fun moodLoggedFromCheckInIsSaved() {
        onboard()
        waitFor("Welcome")
        rule.onNodeWithText("Check-in").performClick()
        waitFor("Choose one or more")
        rule.onNodeWithText("Happy", substring = true).performClick()
        rule.onNodeWithText("Save mood").performClick()
        rule.waitUntil(5_000) { repo.data.value.moods.size == 1 }
        assertEquals("Happy", repo.data.value.moods.single().name)
    }

    @Test fun lockScreenGivesInstantFeedbackAndUnlocks() {
        onboard()
        waitFor("Welcome")
        val salt = PinHasher.newSalt()
        runBlocking { repo.updateSettings { it.copy(pinSalt = salt, pinHash = PinHasher.hash("1234", salt), pinLength = 4) } }
        val vm = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        rule.runOnUiThread { vm.lockNow() }
        waitFor("Enter your PIN")

        // wrong PIN: error appears right after the 4th digit
        listOf("9", "9", "9", "9").forEach { rule.onNodeWithText(it).performClick() }
        waitFor("didn't match")

        // correct PIN unlocks
        listOf("1", "2", "3", "4").forEach { rule.onNodeWithText(it).performClick() }
        waitFor("Welcome")
    }

    @Test fun placeInTheAppSurvivesALock() {
        onboard()
        waitFor("Welcome")
        val salt = PinHasher.newSalt()
        runBlocking { repo.updateSettings { it.copy(pinSalt = salt, pinHash = PinHasher.hash("1234", salt), pinLength = 4) } }
        rule.onNodeWithText("Check-in").performClick()
        waitFor("Choose one or more")
        val vm = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        rule.runOnUiThread { vm.lockNow() }
        waitFor("Enter your PIN")
        listOf("1", "2", "3", "4").forEach { rule.onNodeWithText(it).performClick() }
        waitFor("Choose one or more") // back on Check-in, not reset to Home
    }

    @Test fun pinHashingVerifiesAndRejects() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("1234", salt)
        assertTrue(PinHasher.verify("1234", salt, hash))
        assertFalse(PinHasher.verify("1235", salt, hash))
        assertNotEquals("1234", hash)
    }

    @Test fun notificationScheduleDoesNotCrashWithoutPermission() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        com.floralis.app.notifications.Notifier.rescheduleAll(ctx, com.floralis.app.data.models.AppData())
    }
}
