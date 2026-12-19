package app.tempo

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tempo.data.Settings
import app.tempo.data.ThemeMode
import app.tempo.planner.Outcome
import app.tempo.planner.Peak
import app.tempo.ui.Tab
import app.tempo.ui.TempoViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every screen with Robolectric's native graphics and saves PNGs to /screenshots,
 * so the app can be compared with the design prototype without a device.
 * It also clicks through the main flow (start a session, finish, check in) as a smoke test.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h850dp-xxhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<TempoApp>()

    private fun save(name: String) {
        waitFor { true }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("tempo.screenshotDir") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Room delivers updates through the main looper, which Robolectric only runs when asked; compose.waitUntil
    // does not drain it, so this loop does.
    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Timed out waiting for the app state" }
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun start(theme: ThemeMode): TempoViewModel {
        val container = app.container
        runBlocking { container.settings.update { Settings(theme = theme) } }
        val vm = TempoViewModel(container)
        compose.setContent { TempoRoot(vm, onDarkChanged = {}) }
        waitFor { vm.state.value.loaded }
        return vm
    }

    private fun onboard(vm: TempoViewModel) {
        runBlocking {
            app.container.repository.addSampleSubjects()
            app.container.repository.completeOnboarding()
        }
        waitFor { vm.state.value.settings.onboarded && vm.state.value.week.firstOrNull()?.sessions?.isNotEmpty() == true }
    }

    @Test
    fun lightModeWalkthrough() {
        val vm = start(ThemeMode.LIGHT)
        save("01-onboarding-welcome")

        compose.onNodeWithText("Add my subjects").performClick()
        waitFor { true }
        save("02-onboarding-subjects")

        onboard(vm)
        save("03-today")

        // Start the first session from the Today card, finish it and check in as Shaky.
        compose.onAllNodesWithText("Start session")[0].performClick()
        waitFor { vm.tab.value == Tab.FOCUS && vm.state.value.focus?.chosen == true }
        save("04-focus")

        // "Just 5 minutes": sprint, then choose to check in straight away.
        compose.onNodeWithText("Just 5 minutes").performClick()
        waitFor { vm.state.value.focus?.let { it.sprint && it.running } == true }
        save("04b-sprint-running")
        compose.onNodeWithText("Finish & check in →").performClick()
        waitFor { vm.state.value.focus?.let { it.sprint && it.checkIn } == true }
        save("04c-sprint-done")
        compose.onNodeWithText("It went well, check in now →").performClick()
        waitFor { vm.state.value.focus?.let { !it.sprint && it.checkIn } == true }
        save("05-check-in")
        compose.onNodeWithText("Shaky").performClick()
        waitFor { vm.tab.value == Tab.TODAY && vm.state.value.week.first().sessions.any { it.done } }
        save("06-today-after-check-in")

        vm.selectTab(Tab.WEEK)
        waitFor { true }
        save("07-week")
        vm.selectTab(Tab.SUBJECTS)
        waitFor { true }
        save("08-subjects")
        vm.toast.value?.let { vm.clearToast(it.id) } // the simulated clock never lets it time out
        vm.selectTab(Tab.RULES)
        waitFor { true }
        save("09-rules")
        compose.onNodeWithText("Weekly pattern").performScrollTo()
        save("09b-rules-pattern")
        compose.onNodeWithText("View updated timetable").performScrollTo()
        save("09c-rules-steps")

        val shaky = runBlocking { app.container.database.dao().allLogs() }
        assertTrue("the click-through recorded one Shaky check-in", shaky.single().outcome == Outcome.SHAKY.name)
    }

    @Test
    fun darkModeScreens() {
        val vm = start(ThemeMode.DARK)
        onboard(vm)
        save("10-today-dark")
        vm.selectTab(Tab.WEEK)
        waitFor { true }
        save("11-week-dark")
        vm.selectTab(Tab.FOCUS)
        waitFor { true }
        save("12-focus-dark")
        vm.selectTab(Tab.RULES)
        waitFor { true }
        save("13-rules-dark")
    }

    /** Best focus time set (suggested times on the cards) and the welcome-back notice after missed days. */
    @Test
    fun catchUpAndSuggestedTimes() {
        val vm = start(ThemeMode.LIGHT)
        onboard(vm)
        val t = app.container.repository.today()
        runBlocking {
            app.container.settings.update {
                it.copy(peak = Peak.EVENING, weekdayStartMinute = 16 * 60, weekendStartMinute = 16 * 60, easeUntilDay = t + 2, easeNoticeDay = t, easeMissedDays = 3)
            }
            app.container.repository.replan("test", includeToday = true)
        }
        waitFor { vm.state.value.easeNotice == 3 && vm.state.value.week.first().sessions.firstOrNull()?.startMinute != null }
        save("14-today-catch-up")
        compose.onNodeWithText("Sounds good").performClick()
        waitFor { vm.state.value.easeNotice == 0 }
        save("15-today-easing")
        assertTrue(vm.state.value.easing)
        assertTrue(vm.state.value.week.first().sessions.size <= 2)
    }
}
