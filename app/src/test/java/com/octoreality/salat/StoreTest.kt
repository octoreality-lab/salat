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
            cycle(day, 2)
            cycle(day, 2)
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
            assertEquals(mapOf(day - 1 to 1), marks.toMap())
            switchTo(profiles[0])
            assertEquals(Status.GROUP, marks.getValue(day).statusOf(2))
        }
    }

    @Test
    fun `records of version 1 are kept`() {
        context.openOrCreateDatabase("salat.db", Context.MODE_PRIVATE, null).run {
            execSQL("CREATE TABLE profile (id INTEGER PRIMARY KEY, name TEXT NOT NULL)")
            execSQL(
                "CREATE TABLE day (profile INTEGER NOT NULL REFERENCES profile(id) ON DELETE CASCADE, " +
                    "day INTEGER NOT NULL, statuses INTEGER NOT NULL, PRIMARY KEY (profile, day)) WITHOUT ROWID",
            )
            execSQL("CREATE TABLE setting (name TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
            execSQL("INSERT INTO profile VALUES (1, 'زياد'), (2, 'مريم')")
            execSQL("INSERT INTO day VALUES (1, $day, 3), (2, $day, 2)")
            execSQL("INSERT INTO setting VALUES ('default_profile', '2')")
            version = 1
            close()
        }
        open().run {
            assertEquals(listOf("زياد", "مريم"), profiles.map { it.name })
            assertEquals("مريم", current.name)
            assertEquals(mapOf(day to 2), marks.toMap())
            assertEquals(listOf("مريم", "زياد"), dashboardProfiles.map { it.name })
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
            assertEquals(Status.ALONE, marks.getValue(day).statusOf(4))
        }
    }
}
