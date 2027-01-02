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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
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
        repeat(4) { compose.onNodeWithText("الصبح").performClick() }
        repeat(3) { compose.onNodeWithText("الظهر").performClick() }
        repeat(2) { compose.onNodeWithText("العصر").performClick() }
        compose.onNodeWithText("المغرب").performClick()
        compose.onNodeWithText("المغرب").assert(hasStateDescription("قضاء"))
        compose.onNodeWithText("الصبح").assert(hasStateDescription("في المسجد"))
        save("day")

        compose.onNodeWithText("الجمعة").performClick()
        compose.waitForIdle()
        save("calendar")
        compose.onNodeWithText("14").assertIsNotEnabled()
        compose.onNodeWithContentDescription("الشهر التالي").assertIsNotEnabled()
        compose.onNodeWithContentDescription("الشهر السابق").performClick()
        compose.onNodeWithText("14").performClick()
        compose.onNodeWithText("الاثنين").assertExists()
        compose.onNodeWithText("العودة إلى اليوم").performClick()
        compose.onRoot().performTouchInput { swipeRight() }
        compose.onNodeWithText("السبت").assertExists()
        compose.onAllNodesWithText("الظهر").filterToOne(isNotEnabled()).performClick().assert(hasStateDescription("لم تُؤدَّ"))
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
        compose.onAllNodesWithText("مريم")[1].performClick().assertIsOff()
        save("settings")
        compose.onNodeWithText("تونس").performClick()
        compose.waitForIdle()
        save("governorates")
        compose.onNodeWithText("صفاقس").performClick()
        compose.onNodeWithText("ساعة بعد العشاء").performScrollTo().performClick()
        compose.waitForIdle()
        save("reminder")
        compose.onNodeWithText("30 دقيقة").performClick()
        compose.onNodeWithText("المغرب").performClick()
        compose.onNodeWithText("حفظ").performClick()
        compose.onNodeWithText("30 دقيقة بعد المغرب").assertExists()
        compose.onNodeWithContentDescription("تعديل المستخدم مريم").performScrollTo().performClick()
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
        compose.onNodeWithContentDescription("الشهر السابق").performClick()
        compose.onNodeWithText("31").performScrollTo().performClick()
        compose.onNodeWithText("الخميس").assertExists()
    }

    private fun showDashboard(today: LocalDate = LocalDate.of(2026, 12, 27), days: Long = 60, users: List<String> = listOf("أنا")) {
        val store = store()
        val random = Random(4)
        store.rename(store.current, users[0])
        users.drop(1).forEach(store::addProfile)
        for (profile in store.profiles.reversed()) {
            store.switchTo(profile)
            for (back in 0L until days) for (prayer in 0 until PRAYERS) {
                repeat(intArrayOf(0, 1, 2, 2, 3, 3, 4, 4, 4).random(random)) { store.cycle(today.toEpochDay() - back, prayer) }
            }
        }
        compose.setContent { App(store, today, sky("2026-12-27T20:00", store), Screen.DASHBOARD) }
        compose.waitForIdle()
    }

    @Test
    fun `graph scrolls back through the days`() {
        showDashboard()
        save("dashboard")
        repeat(3) {
            compose.onNodeWithContentDescription("لوحة المتابعة أنا").performTouchInput { swipeLeft(right - 40, left + 40, 400) }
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
    fun `graphs of several users are stacked and scroll together`() {
        showDashboard(users = listOf("زياد", "مريم", "يوسف"))
        save("dashboard_users")
        compose.onNodeWithContentDescription("لوحة المتابعة زياد").performTouchInput { swipeLeft(right - 40, left + 40, 400) }
        compose.onNodeWithContentDescription("لوحة المتابعة زياد").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("لوحة المتابعة يوسف").assertIsDisplayed()
        save("dashboard_users_down")
    }

    @Test
    fun `widget shows today`() {
        val store = store()
        val packed = listOf(4, 3, 2, 1, 0).foldIndexed(0) { i, day, status -> day.withStatus(i, status) }
        compose.setContent {
            Column {
                for ((width, height) in listOf(340 to 170, 340 to 112, 340 to 76, 250 to 70)) AndroidView(
                    { SalatWidget.views(context, store, date, packed, width, height).apply(it, FrameLayout(it)) },
                    Modifier.padding(10.dp).size(width.dp, height.dp),
                )
            }
        }
        compose.waitForIdle()
        save("widget")
    }
}
