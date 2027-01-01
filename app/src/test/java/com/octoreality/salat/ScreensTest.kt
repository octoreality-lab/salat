package com.octoreality.salat

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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

/** Walks through every screen. With -Droborazzi.test.record=true it also saves pictures to build/screens. */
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
    fun `dashboard shows the month`() {
        val store = store()
        val random = Random(4)
        val today = LocalDate.of(2026, 12, 27)
        for (back in 0L until 60L) for (prayer in 0 until PRAYERS) {
            repeat(intArrayOf(0, 1, 1, 2, 2, 3, 3, 3).random(random)) { store.cycle(today.toEpochDay() - back, prayer) }
        }
        compose.setContent { App(store, today, sky("2026-12-27T20:00", store), Screen.DASHBOARD) }
        compose.waitForIdle()
        save("dashboard")
    }

    @Test
    fun `widget shows today`() {
        val store = store()
        val packed = listOf(3, 2, 1, 0, 0).foldIndexed(0) { i, day, status -> day or (status shl (i * 2)) }
        for ((name, height, showDate) in listOf(Triple("widget", 140, true), Triple("widget_small", 76, false))) {
            val parent = FrameLayout(context)
            val view = SalatWidget.views(context, store, date, packed, showDate).apply(context, parent)
            val scale = context.resources.displayMetrics.density
            view.measure(
                View.MeasureSpec.makeMeasureSpec((340 * scale).toInt(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec((height * scale).toInt(), View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            view.captureRoboImage("build/screens/$name.png")
        }
    }
}
