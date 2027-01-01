package com.octoreality.salat

import android.app.Application
import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.random.Random

/** Walks through every screen. With -Pscreens it also saves a picture of each to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ar-w393dp-h851dp-420dpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val date = LocalDate.of(2027, 1, 1)

    private fun store() = Store(context).apply { awaitReady() }

    private fun sky(time: String, store: Store) =
        skyBrush(LocalDateTime.parse(time).atZone(TUNIS).toInstant().toEpochMilli(), store.governorate)

    private fun save(name: String) = compose.onRoot().captureRoboImage("build/screens/$name.png")

    @Test
    fun `a salat is marked with taps`() {
        val store = store()
        compose.setContent { App(store, date, sky("2027-01-01T17:05", store)) }
        compose.onNodeWithText("الصبح").assert(hasStateDescription("لم تُؤدَّ"))
        repeat(3) { compose.onNodeWithText("الصبح").performClick() }
        repeat(2) { compose.onNodeWithText("الظهر").performClick() }
        compose.onNodeWithText("العصر").performClick()
        compose.onNodeWithText("الصبح").assert(hasStateDescription("في المسجد"))
        save("day")

        compose.onNodeWithText("الجمعة").performClick()
        compose.waitForIdle()
        save("calendar")
        compose.onNodeWithText("14").performClick()
        compose.onNodeWithText("الخميس").assertExists()
        compose.onNodeWithText("الظهر").performClick()
        compose.onNodeWithText("الظهر").assert(hasStateDescription("لم تُؤدَّ"))
        save("future")
        compose.onNodeWithText("العودة إلى اليوم").performClick()
        compose.onNodeWithText("الجمعة").assertExists()
    }

    @Test
    fun `a new day moves the screen to today`() {
        val store = store()
        var today by mutableStateOf(date)
        compose.setContent { App(store, today, sky("2027-01-01T17:05", store)) }
        compose.onNodeWithText("الجمعة").assertExists()
        today = date.plusDays(1)
        compose.waitForIdle()
        compose.onNodeWithText("السبت").assertExists()
        compose.onNodeWithText("العودة إلى اليوم").assertDoesNotExist()
    }

    @Test
    fun `settings manage users and governorate`() {
        val store = store()
        store.rename(store.current, "زياد")
        store.addProfile("مريم")
        compose.setContent { App(store, date, sky("2027-06-21T12:30", store)) }
        save("noon")
        compose.onNodeWithContentDescription("الإعدادات").performClick()
        save("settings")
        compose.onNodeWithText("تونس").performClick()
        compose.waitForIdle()
        save("governorates")
        compose.onNodeWithText("صفاقس").performClick()
        compose.onNodeWithContentDescription("تعديل المستخدم مريم").performClick()
        compose.waitForIdle()
        save("user")
    }

    @Test
    @Config(qualifiers = "ar-w851dp-h393dp-land-420dpi")
    fun `everything fits on a phone held sideways`() {
        val store = store()
        store.cycle(date.toEpochDay(), 0)
        compose.setContent { App(store, date, sky("2027-01-01T22:00", store)) }
        compose.onNodeWithText("العشاء").assertIsDisplayed()
        save("sideways")
        compose.onNodeWithText("الجمعة").performClick()
        compose.onNodeWithText("31").performScrollTo().performClick()
        compose.onNodeWithText("الأحد").assertExists()
    }

    private fun showDashboard(today: LocalDate = LocalDate.of(2026, 12, 27), days: Long = 60) {
        val store = store()
        val random = Random(4)
        for (back in 0L until days) for (prayer in 0 until PRAYERS) {
            repeat(intArrayOf(0, 1, 1, 2, 2, 3, 3, 3).random(random)) { store.cycle(today.toEpochDay() - back, prayer) }
        }
        compose.setContent { App(store, today, sky("2026-12-27T20:00", store), Screen.DASHBOARD) }
        compose.waitForIdle()
    }

    @Test
    fun `graph scrolls back through the days`() {
        showDashboard()
        save("dashboard")
        repeat(3) {
            compose.onNodeWithContentDescription("لوحة المتابعة").performTouchInput { swipeLeft(right - 40, left + 40, 400) }
            compose.waitForIdle()
        }
        save("dashboard_back")
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h640dp-xhdpi")
    fun `graph fits a small phone on a first day`() {
        showDashboard(LocalDate.of(2027, 1, 1), days = 1)
        save("dashboard_small")
    }

    @Test
    @Config(qualifiers = "ar-w851dp-h393dp-land-420dpi")
    fun `graph fits a phone held sideways`() {
        showDashboard()
        save("dashboard_sideways")
    }

    @Test
    fun `widget shows today`() {
        val store = store()
        val packed = listOf(3, 2, 1, 0, 0).foldIndexed(0) { i, day, status -> day or (status shl (i * 2)) }
        compose.setContent {
            Column {
                for ((height, showDate) in listOf(140 to true, 76 to false)) AndroidView(
                    { SalatWidget.views(context, store, date, packed, showDate).apply(it, FrameLayout(it)) },
                    Modifier.padding(10.dp).size(340.dp, height.dp),
                )
            }
        }
        compose.waitForIdle()
        save("widget")
    }
}
