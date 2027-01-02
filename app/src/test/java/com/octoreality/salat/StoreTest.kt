package com.octoreality.salat

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StoreTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val day = today().toEpochDay()

    private fun open() = Store(context).apply { awaitReady() }

    /** Waits until everything queued so far is on disk. */
    private fun Store.settle() = CountDownLatch(1).let { latch ->
        refreshWidget { latch.countDown() }
        latch.await()
    }

    @Test
    fun `marks, users and settings survive a restart`() {
        open().run {
            repeat(Status.GROUP) { cycle(day, 2) }
            addProfile("مريم")
            switchTo(profiles[1])
            cycle(day - 1, 0)
            makeDefault(profiles[1])
            moveTo(GOVERNORATES[5])
            settle()
        }
        open().run {
            assertEquals("مريم", current.name)
            assertEquals(GOVERNORATES[5], governorate)
            assertEquals(mapOf(day - 1 to Status.QADA), marks.toMap())
            switchTo(profiles[0])
            assertEquals(Status.GROUP, marks.getValue(day).statusOf(2))
        }
    }

    @Test
    fun `records of the first versions keep their meaning`() {
        // Two bits for each salat: 1 alone, 2 in a group, 3 in a mosque, here with the fourth one not done.
        val old = 1 or (2 shl 2) or (3 shl 4) or (0 shl 6) or (2 shl 8)
        context.openOrCreateDatabase("salat.db", Context.MODE_PRIVATE, null).run {
            execSQL("CREATE TABLE profile (id INTEGER PRIMARY KEY, name TEXT NOT NULL)")
            execSQL(
                "CREATE TABLE day (profile INTEGER NOT NULL REFERENCES profile(id) ON DELETE CASCADE, " +
                    "day INTEGER NOT NULL, statuses INTEGER NOT NULL, PRIMARY KEY (profile, day)) WITHOUT ROWID",
            )
            execSQL("CREATE TABLE setting (name TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
            execSQL("INSERT INTO profile VALUES (1, 'زياد'), (2, 'مريم')")
            execSQL("INSERT INTO day VALUES (1, $day, 1023), (2, $day, $old), (2, $day - 1, 0)")
            execSQL("INSERT INTO setting VALUES ('default_profile', '2')")
            version = 1
            close()
        }
        open().run {
            assertEquals(listOf("زياد", "مريم"), profiles.map { it.name })
            assertEquals("مريم", current.name)
            assertEquals(2, marks.size)
            assertEquals(
                listOf(Status.ALONE, Status.GROUP, Status.MOSQUE, Status.NONE, Status.GROUP),
                List(PRAYERS) { marks.getValue(day).statusOf(it) },
            )
            assertEquals(0, marks.getValue(day - 1))
            assertEquals(listOf("مريم", "زياد"), dashboardProfiles.map { it.name })
            pickMosque(day, 0, save(Mosque(name = "الزيتونة")))
            settle()
        }
        open().run {
            assertEquals("الزيتونة", mosqueOf(day, 0)?.name)
            switchTo(profiles[0])
            assertEquals(List(PRAYERS) { Status.MOSQUE }, List(PRAYERS) { marks.getValue(day).statusOf(it) })
        }
    }

    @Test
    fun `mosques are kept with the salats done there`() {
        val place = Position(36.79731, 10.17111)
        open().run {
            val first = save(Mosque(name = "الزيتونة", location = "المدينة العتيقة", position = place))
            val second = save(Mosque(position = place))
            pickMosque(day, 0, first)
            pickMosque(day, 4, second)
            pickMosque(day - 1, 4, second)
            pickMosque(day - 1, 4, null)
            save(first.copy(name = "جامع الزيتونة", position = null))
            addProfile("مريم")
            switchTo(profiles[1])
            assertEquals(null, mosqueOf(day, 0))
            settle()
        }
        open().run {
            assertEquals(Mosque(1, "جامع الزيتونة", "المدينة العتيقة"), mosqueOf(day, 0))
            assertEquals("\u206636.79731, 10.17111\u2069", mosqueOf(day, 4)?.title)
            assertEquals(null, mosqueOf(day - 1, 4))
            delete(mosques[0])
            assertEquals(null, mosqueOf(day, 0))
            settle()
        }
        open().run {
            assertEquals(listOf(Mosque(2, position = place)), mosques.toList())
            assertEquals(null, mosqueOf(day, 0))
            assertEquals(2L, mosqueOf(day, 4)?.id)
        }
    }

    @Test
    fun `the dashboard shows the current user first, then the chosen ones`() {
        open().run {
            addProfile("مريم")
            addProfile("يوسف")
            showInDashboard(profiles[1], false)
            switchTo(profiles[2])
            assertEquals(listOf(3L, 1L), dashboardProfiles.map { it.id })
            switchTo(profiles[1])
            assertEquals(listOf(2L, 1L, 3L), dashboardProfiles.map { it.id })
            settle()
        }
        assertEquals(listOf(true, false, true), open().profiles.map { it.inDashboard })
    }

    @Test
    fun `deleting the default user moves to another and removes the history`() {
        open().run {
            addProfile("مريم")
            cycle(day, 0)
            delete(profiles[0])
            assertEquals("مريم", current.name)
            assertEquals(current.id, defaultId)
            assertEquals(0, marks.size)
            delete(current)
            assertEquals(1, profiles.size)
            settle()
        }
        assertEquals(listOf("مريم"), open().profiles.map { it.name })
    }

    @Test
    fun `the widget marks the default user even while another is on screen`() {
        open().run {
            addProfile("مريم")
            switchTo(profiles[1])
            val latch = CountDownLatch(1)
            cycleDefault(day, 4) { latch.countDown() }
            latch.await()
            assertEquals(0, marks.size)
            switchTo(profiles[0])
            assertEquals(Status.QADA, marks.getValue(day).statusOf(4))
        }
    }
}
