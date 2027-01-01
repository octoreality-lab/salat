package com.octoreality.salat

import android.Manifest
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.github.takahirom.roborazzi.captureRoboImage
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.math.abs

/** With -Pscreens -PrealMap the pictures show the real map instead of numbered squares. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ar-w393dp-h851dp-420dpi")
class MosquesTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val date = LocalDate.of(2027, 1, 1)
    private val zitouna = Position(36.79731, 10.17111)
    private val agents = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    @Before
    fun startServer() {
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { exchange ->
            agents += exchange.requestHeaders.getFirst("User-Agent")
            val image = square(exchange.requestURI.path)
            exchange.sendResponseHeaders(200, image.size.toLong())
            exchange.responseBody.use { it.write(image) }
        }
        server.start()
        if (!System.getProperty("salat.realMap").toBoolean()) tileServer = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun stopServer() = server.stop(0)

    private fun square(name: String): ByteArray {
        val image = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        Canvas(image).run {
            drawColor(Color.rgb(226, 232, 214))
            drawRect(1f, 1f, 255f, 255f, Paint().apply { style = Paint.Style.STROKE; color = Color.GRAY })
            drawText(name, 20f, 130f, Paint().apply { textSize = 22f; color = Color.DKGRAY })
        }
        return ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun save(name: String) = compose.onRoot().captureRoboImage("build/screens/$name.png")

    /** The map loads on other threads, which the test's own clock does not follow. */
    private fun settleMap() = repeat(if (System.getProperty("salat.realMap").toBoolean()) 40 else 10) {
        Thread.sleep(100)
        compose.waitForIdle()
    }

    private fun open(screen: Screen = Screen.DAY): Store {
        val store = Store(context).apply { awaitReady() }
        val sky = skyBrush(LocalDateTime.parse("2027-01-01T17:05").atZone(TUNIS).toInstant().toEpochMilli(), store.governorate)
        compose.setContent { App(store, date, sky, screen) }
        return store
    }

    @Test
    fun `a mosque is added from a salat, with its place on the map`() {
        val store = open()
        compose.onNodeWithContentDescription("اختيار المسجد").assertDoesNotExist()
        repeat(4) { compose.onNodeWithText("الصبح").performClick() }
        repeat(3) { compose.onNodeWithText("الظهر").performClick() }
        compose.onNodeWithContentDescription("اختيار المسجد").performClick()

        compose.onNodeWithText("حفظ").assertIsNotEnabled()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("جامع الزيتونة")
        compose.onNodeWithText("حفظ").assertIsEnabled()
        compose.onNodeWithText("على الخريطة").performClick()
        settleMap()
        save("map")
        compose.onRoot().performTouchInput { swipe(center, center + Offset(200f, 100f)) }
        settleMap()
        compose.onNodeWithText("اختيار هذا الموقع").performClick()
        settleMap()
        save("mosque")
        compose.onNodeWithText("حفظ").performScrollTo().performClick()
        compose.waitForIdle()
        save("day_mosque")

        val mosque = store.mosqueOf(date.toEpochDay(), 0)!!
        assertEquals("جامع الزيتونة", mosque.name)
        // Dragged to the right and down, so the middle moved west and north of the town.
        assertTrue(mosque.position!!.lng < store.governorate.lng && mosque.position.lat > store.governorate.lat)
        compose.onNodeWithText("جامع الزيتونة").assertExists()
        if (agents.isNotEmpty()) assertTrue(agents.all { it.startsWith("Salat/") })
    }

    @Test
    fun `a saved mosque is picked and forgotten`() {
        val store = open()
        val day = date.toEpochDay()
        store.save(Mosque(name = "جامع الزيتونة", location = "المدينة العتيقة"))
        val second = store.save(Mosque(location = "حي النصر"))
        repeat(4) { compose.onNodeWithText("العشاء").performClick() }
        compose.onNodeWithContentDescription("اختيار المسجد").performClick()
        compose.onNodeWithText("حي النصر").performClick()
        assertEquals(second, store.mosqueOf(day, 4))
        compose.onNodeWithContentDescription("اختيار المسجد").performClick()
        compose.waitForIdle()
        save("mosque_choices")
        compose.onNodeWithText("بدون تحديد").performClick()
        assertEquals(null, store.mosqueOf(day, 4))
    }

    @Test
    fun `mosques are edited in the settings`() {
        val store = open(Screen.SETTINGS)
        store.save(Mosque(name = "جامع الزيتونة", location = "المدينة العتيقة", position = zitouna))
        store.save(Mosque(position = zitouna))
        compose.onNodeWithText("حول التطبيق").performScrollTo().performClick()
        compose.waitForIdle()
        save("about")
        compose.onNodeWithText("com.octoreality.salat").assertExists()
        compose.onNodeWithText("${BuildConfig.VERSION_CODE}").assertExists()
        compose.onRoot().performTouchInput { down(topCenter + Offset(0f, 200f)); up() }

        compose.onNodeWithText("المساجد").performScrollTo().performClick()
        compose.waitForIdle()
        save("mosques")
        compose.onNodeWithText("جامع الزيتونة").performClick()
        settleMap()
        save("mosque_edit")
        compose.onNodeWithText("حذف").performScrollTo().performClick()
        compose.onNodeWithText("حذف جامع الزيتونة؟").assertExists()
        compose.onNodeWithText("حذف").performClick()
        assertEquals(1, store.mosques.size)
        compose.onNodeWithText("$zitouna").assertExists()
    }

    @Test
    fun `the phone's own position is used when it is precise`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = context.getSystemService(LocationManager::class.java)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val store = open(Screen.MOSQUES)
        compose.onNodeWithText("إضافة مسجد").performClick()
        compose.onNodeWithText("موقعي الحالي").performClick()
        compose.waitForIdle()
        shadowOf(manager).simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            latitude = zitouna.lat
            longitude = zitouna.lng
            accuracy = 8f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        settleMap()
        compose.onNodeWithText("حفظ").performScrollTo().performClick()
        assertEquals(zitouna, store.mosques.single().position)
    }

    @Test
    fun `the map keeps its place while it is dragged and zoomed`() {
        val view = MapView(zitouna, 17.0)
        assertEquals(Tile(17, 69239, 51109), view.visible(Size(1000f, 1500f), 400f).first())
        view.drag(Offset(120f, -80f), Offset(35f, 50f), 0.7, 400f)
        view.drag(Offset(85f, -130f), Offset(-35f, -50f), -0.7, 400f)
        assertTrue(abs(view.position.lat - zitouna.lat) < 1e-9 && abs(view.position.lng - zitouna.lng) < 1e-9)
    }
}
