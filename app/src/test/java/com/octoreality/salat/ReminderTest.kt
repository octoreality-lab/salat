package com.octoreality.salat

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val tunis = GOVERNORATES.first { it.name == "تونس" }
    private val day = today().toEpochDay()

    private fun shown(): List<String> = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.getCharSequence(Notification.EXTRA_TEXT).toString() }

    private fun Store.remind() = CountDownLatch(1).let { latch ->
        refreshReminder(due = true) { latch.countDown() }
        latch.await()
    }

    @Test
    fun `it comes one hour after the last salat, or when chosen`() {
        fun next(time: String, at: ReminderTime = ReminderTime.USUAL) = Reminder.next(ZonedDateTime.parse("${time}+01:00"), at, tunis).toLocalDateTime().toString()
        assertEquals("18:47", clock(prayerTimes(today().withYear(2027).withDayOfYear(1), tunis).last()))
        assertEquals("2027-01-01T19:47", next("2027-01-01T08:00:00"))
        assertEquals("2027-01-01T19:47", next("2027-01-01T19:46:59"))
        assertEquals("2027-01-02T19:47", next("2027-01-01T19:47:00"))
        assertEquals("2027-01-01T17:46", next("2027-01-01T08:00:00", ReminderTime(prayer = 3, delay = 30)))
    }

    @Test
    fun `it always comes before midnight`() {
        val latest = ReminderTime(PRAYERS - 1, ReminderTime.DELAYS.last())
        for (place in GOVERNORATES) for (day in 1..365) {
            val time = latest.on(LocalDate.ofYearDay(2027, day), place)
            assertTrue("${place.name} $day ${clock(time)}", time < 24 * 60 - 10)
        }
    }

    @Test
    fun `after an earlier salat it only counts the salats up to that one`() {
        Store(context).apply { awaitReady() }.run {
            remindAt(ReminderTime(prayer = 3, delay = 30))
            for (prayer in 0..2) cycle(day, prayer)
            remind()
            assertEquals(listOf("لم تُسجَّل بعد: المغرب"), shown())
            cycle(day, 3)
            remind()
            assertEquals(emptyList<String>(), shown())
        }
        assertEquals(ReminderTime(prayer = 3, delay = 30), Store(context).apply { awaitReady() }.reminder)
    }

    @Test
    fun `it names the salats that are not marked`() {
        val store = Store(context).apply { awaitReady() }
        for (prayer in listOf(0, 1, 3)) store.cycle(day, prayer)
        store.remind()
        assertEquals(listOf("لم تُسجَّل بعد: العصر، العشاء"), shown())

        store.cycle(day, 2)
        store.cycle(day, 4)
        store.remind()
        assertEquals(emptyList<String>(), shown())
    }

    @Test
    fun `it follows the default user`() {
        val store = Store(context).apply { awaitReady() }
        repeat(PRAYERS) { store.cycle(day, it) }
        store.addProfile("مريم")
        store.switchTo(store.profiles[1])
        store.remind()
        assertEquals(emptyList<String>(), shown())
        store.makeDefault(store.profiles[1])
        store.remind()
        assertEquals(1, shown().size)
    }

    @Test
    @Config(application = SalatApp::class)
    fun `the app asks once to show notifications`() {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        fun asked() = Robolectric.buildActivity(MainActivity::class.java).use { shadowOf(it.setup().get()).lastRequestedPermission }
        assertEquals(listOf(permission), asked()?.requestedPermissions?.toList())

        shadowOf(context.packageManager).setShouldShowRequestPermissionRationale(permission, true) // refused
        assertNull(asked())
        shadowOf(context.packageManager).setShouldShowRequestPermissionRationale(permission, false)
        shadowOf(context as Application).grantPermissions(permission)
        assertNull(asked())
    }

    @Test
    fun `it is planned as soon as the app starts`() {
        val store = Store(context).apply { awaitReady() }
        CountDownLatch(1).let { latch ->
            store.refreshWidget { latch.countDown() }
            latch.await()
        }
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals(2, alarms.size)
        val expected = Reminder.next(ZonedDateTime.now(TUNIS), ReminderTime.USUAL, store.governorate).toInstant().toEpochMilli()
        assertTrue(alarms.all { it.triggerAtMs == expected })
    }
}
