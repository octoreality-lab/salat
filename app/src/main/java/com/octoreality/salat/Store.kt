package com.octoreality.salat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.Future

data class Profile(val id: Long, val name: String, val inDashboard: Boolean = true)

fun today(): LocalDate = LocalDate.now(TUNIS)

/**
 * All app data. Screens read the in-memory state; every change is applied there at once
 * and written to the database on [io], so a tap never waits for the disk.
 * State is only changed on the main thread.
 */
class Store(private val context: Context) {
    private val io = Executors.newSingleThreadExecutor()
    private val db = Db(context)
    private val loading: Future<Loaded> = io.submit<Loaded> { db.load() }

    val profiles = mutableStateListOf<Profile>()
    var current by mutableStateOf(Profile(0, ""))
        private set
    var defaultId by mutableLongStateOf(0L)
        private set
    var governorate by mutableStateOf(GOVERNORATES.first())
        private set

    var reminder by mutableStateOf(ReminderTime.USUAL)
        private set

    /** Epoch day to packed statuses, for the current profile. */
    val marks = mutableStateMapOf<Long, Int>()

    /** Goes up when the widget changes a profile that is not the current one. */
    var outsideChanges by mutableIntStateOf(0)
        private set

    /** The current profile, then the others chosen in the settings. */
    val dashboardProfiles: List<Profile>
        get() = listOf(current) + profiles.filter { it.inDashboard && it.id != current.id }

    val mosques = mutableStateListOf<Mosque>()

    /** The mosque picked for a salat of the current profile, by [visit]. */
    private val visits = mutableStateMapOf<Long, Long>()

    private var ready = false

    /** Waits for the load started with the process, normally finished before the first screen needs it. */
    fun awaitReady() {
        if (ready) return
        val loaded = loading.get()
        profiles.addAll(loaded.profiles)
        defaultId = loaded.defaultId
        current = loaded.profiles.first { it.id == loaded.defaultId }
        governorate = loaded.governorate
        reminder = loaded.reminder
        marks.putAll(loaded.marks)
        mosques.addAll(loaded.mosques)
        visits.putAll(loaded.visits)
        ready = true
        // Android drops the alarms and the widget's content when the app is force-stopped.
        refreshWidget()
        refreshReminder()
    }

    /** Moves one salat of the current profile to its next status. */
    fun cycle(day: Long, prayer: Int) = setDay(current.id, day, (marks[day] ?: 0).withNextStatus(prayer))

    private fun setDay(profile: Long, day: Long, packed: Int) {
        if (profile == current.id) marks[day] = packed
        io.execute {
            db.setDay(profile, day, packed)
            if (profile == defaultId && day == today().toEpochDay()) showToday(packed)
        }
    }

    /** Same as [cycle], from the widget: always for the default profile. */
    fun cycleDefault(day: Long, prayer: Int, done: () -> Unit) {
        if (current.id == defaultId) {
            cycle(day, prayer)
            io.execute(done)
        } else {
            val profile = defaultId
            io.execute {
                val packed = db.day(profile, day).withNextStatus(prayer)
                db.setDay(profile, day, packed)
                showToday(packed)
                done()
            }
            outsideChanges++
        }
    }

    /** All days of a profile, straight from the database. */
    suspend fun marksOf(profile: Profile): Map<Long, Int> = withContext(io.asCoroutineDispatcher()) { db.days(profile.id) }

    /** Today changed for the default profile. */
    private fun showToday(packed: Int) {
        SalatWidget.render(context, this, packed)
        Reminder.update(context, reminder, packed)
    }

    /** Sets the next daily reminder. With [due], it is time to show the one of today. */
    fun refreshReminder(due: Boolean = false, done: () -> Unit = {}) {
        val profile = defaultId
        val place = governorate
        val time = reminder
        io.execute {
            if (due) Reminder.show(context, time, db.day(profile, today().toEpochDay()))
            Reminder.schedule(context, time, place)
            done()
        }
    }

    fun remindAt(time: ReminderTime) {
        reminder = time
        io.execute {
            db.set(REMINDER_SALAT, time.prayer.toString())
            db.set(REMINDER_DELAY, time.delay.toString())
        }
        refreshReminder()
    }

    fun refreshWidget(done: () -> Unit = {}) {
        val profile = defaultId
        io.execute {
            SalatWidget.render(context, this, db.day(profile, today().toEpochDay()))
            done()
        }
    }

    fun switchTo(profile: Profile) {
        if (profile.id == current.id) return
        current = profile
        marks.clear()
        marks.putAll(io.submit<Map<Long, Int>> { db.days(profile.id) }.get())
        visits.clear()
        visits.putAll(io.submit<Map<Long, Long>> { db.visits(profile.id) }.get())
    }

    fun switchToDefault() = switchTo(profiles.first { it.id == defaultId })

    fun addProfile(name: String) {
        profiles += Profile(io.submit<Long> { db.addProfile(name) }.get(), name)
        refreshWidget()
    }

    fun rename(profile: Profile, name: String) {
        replace(profile.copy(name = name))
        io.execute { db.rename(profile.id, name) }
        refreshWidget()
    }

    fun showInDashboard(profile: Profile, shown: Boolean) {
        replace(profile.copy(inDashboard = shown))
        io.execute { db.showInDashboard(profile.id, shown) }
    }

    private fun replace(profile: Profile) {
        profiles[profiles.indexOfFirst { it.id == profile.id }] = profile
        if (current.id == profile.id) current = profile
    }

    /** The last profile is never deleted; the default moves to the first remaining one if needed. */
    fun delete(profile: Profile) {
        if (profiles.size < 2) return
        profiles.removeAll { it.id == profile.id }
        io.execute { db.delete(profile.id) }
        if (defaultId == profile.id) makeDefault(profiles.first()) else refreshWidget()
        if (current.id == profile.id) switchToDefault()
    }

    fun makeDefault(profile: Profile) {
        defaultId = profile.id
        io.execute { db.set(DEFAULT_PROFILE, profile.id.toString()) }
        refreshWidget()
    }

    fun moveTo(place: Governorate) {
        governorate = place
        io.execute { db.set(GOVERNORATE, place.id) }
        refreshWidget()
        refreshReminder()
    }

    fun mosqueOf(day: Long, prayer: Int): Mosque? = visits[visit(day, prayer)]?.let { id -> mosques.find { it.id == id } }

    /** Remembers the mosque of one salat of the current profile, or forgets it with null. */
    fun pickMosque(day: Long, prayer: Int, mosque: Mosque?) {
        if (mosque == null) visits.remove(visit(day, prayer)) else visits[visit(day, prayer)] = mosque.id
        val profile = current.id
        io.execute { db.setVisit(profile, day, prayer, mosque?.id) }
    }

    /** Adds a mosque, or changes it when it already has an id. */
    fun save(mosque: Mosque): Mosque {
        if (mosque.id == 0L) return mosque.copy(id = io.submit<Long> { db.addMosque(mosque) }.get()).also(mosques::add)
        mosques[mosques.indexOfFirst { it.id == mosque.id }] = mosque
        io.execute { db.changeMosque(mosque) }
        return mosque
    }

    /** Its salats stay done in a mosque, without its name. */
    fun delete(mosque: Mosque) {
        mosques.removeAll { it.id == mosque.id }
        visits.values.removeAll { it == mosque.id }
        io.execute { db.deleteMosque(mosque.id) }
    }

    private class Loaded(
        val profiles: List<Profile>,
        val defaultId: Long,
        val governorate: Governorate,
        val reminder: ReminderTime,
        val marks: Map<Long, Int>,
        val mosques: List<Mosque>,
        val visits: Map<Long, Long>,
    )

    private class Db(private val context: Context) : SQLiteOpenHelper(context, "salat.db", null, 4) {
        init {
            setWriteAheadLoggingEnabled(true)
        }

        override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE profile (id INTEGER PRIMARY KEY, name TEXT NOT NULL, $DASHBOARD_COLUMN)")
            db.execSQL(
                "CREATE TABLE day (profile INTEGER NOT NULL REFERENCES profile(id) ON DELETE CASCADE, " +
                    "day INTEGER NOT NULL, statuses INTEGER NOT NULL, PRIMARY KEY (profile, day)) WITHOUT ROWID",
            )
            db.execSQL("CREATE TABLE setting (name TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
            db.execSQL("INSERT INTO profile (id, name) VALUES (1, ?)", arrayOf(context.getString(R.string.first_user)))
            createMosques(db)
        }

        private fun createMosques(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE mosque (id INTEGER PRIMARY KEY, name TEXT NOT NULL, location TEXT NOT NULL, lat REAL, lng REAL)")
            db.execSQL(
                "CREATE TABLE visit (profile INTEGER NOT NULL REFERENCES profile(id) ON DELETE CASCADE, " +
                    "day INTEGER NOT NULL, prayer INTEGER NOT NULL, " +
                    "mosque INTEGER NOT NULL REFERENCES mosque(id) ON DELETE CASCADE, " +
                    "PRIMARY KEY (profile, day, prayer)) WITHOUT ROWID",
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) db.execSQL("ALTER TABLE profile ADD COLUMN $DASHBOARD_COLUMN")
            if (oldVersion < 3) createMosques(db)
            if (oldVersion < 4) {
                // Each salat had two bits, and no status between "not done" and "alone".
                val salats = (0 until PRAYERS).joinToString(" | ") { prayer ->
                    val old = "((statuses >> ${prayer * 2}) & 3)"
                    "(($old + ($old > 0)) << ${prayer * 3})"
                }
                db.execSQL("UPDATE day SET statuses = $salats")
            }
        }

        fun load(): Loaded {
            val profiles = buildList {
                readableDatabase.rawQuery("SELECT id, name, dashboard FROM profile ORDER BY id", null).use {
                    while (it.moveToNext()) add(Profile(it.getLong(0), it.getString(1), it.getInt(2) != 0))
                }
            }
            val defaultId = get(DEFAULT_PROFILE)?.toLong()?.takeIf { id -> profiles.any { it.id == id } }
                ?: profiles.first().id
            val governorate = get(GOVERNORATE).let { id -> GOVERNORATES.find { it.id == id } } ?: GOVERNORATES.first()
            val reminder = ReminderTime(
                get(REMINDER_SALAT)?.toInt() ?: ReminderTime.USUAL.prayer,
                get(REMINDER_DELAY)?.toInt() ?: ReminderTime.USUAL.delay,
            )
            return Loaded(profiles, defaultId, governorate, reminder, days(defaultId), mosques(), visits(defaultId))
        }

        fun days(profile: Long): Map<Long, Int> = buildMap {
            readableDatabase.rawQuery("SELECT day, statuses FROM day WHERE profile = $profile", null).use {
                while (it.moveToNext()) put(it.getLong(0), it.getInt(1))
            }
        }

        fun day(profile: Long, day: Long): Int =
            readableDatabase.rawQuery("SELECT statuses FROM day WHERE profile = $profile AND day = $day", null)
                .use { if (it.moveToFirst()) it.getInt(0) else 0 }

        fun setDay(profile: Long, day: Long, statuses: Int) = writableDatabase.execSQL(
            "INSERT OR REPLACE INTO day VALUES (?, ?, ?)", arrayOf<Any>(profile, day, statuses),
        )

        private fun mosques(): List<Mosque> = buildList {
            readableDatabase.rawQuery("SELECT id, name, location, lat, lng FROM mosque ORDER BY id", null).use {
                while (it.moveToNext()) {
                    val position = if (it.isNull(3) || it.isNull(4)) null else Position(it.getDouble(3), it.getDouble(4))
                    add(Mosque(it.getLong(0), it.getString(1), it.getString(2), position))
                }
            }
        }

        fun visits(profile: Long): Map<Long, Long> = buildMap {
            readableDatabase.rawQuery("SELECT day, prayer, mosque FROM visit WHERE profile = $profile", null).use {
                while (it.moveToNext()) put(visit(it.getLong(0), it.getInt(1)), it.getLong(2))
            }
        }

        fun setVisit(profile: Long, day: Long, prayer: Int, mosque: Long?) =
            if (mosque == null) {
                writableDatabase.execSQL("DELETE FROM visit WHERE profile = $profile AND day = $day AND prayer = $prayer")
            } else {
                writableDatabase.execSQL("INSERT OR REPLACE INTO visit VALUES (?, ?, ?, ?)", arrayOf<Any>(profile, day, prayer, mosque))
            }

        private fun values(mosque: Mosque) = ContentValues().apply {
            put("name", mosque.name)
            put("location", mosque.location)
            put("lat", mosque.position?.lat)
            put("lng", mosque.position?.lng)
        }

        fun addMosque(mosque: Mosque): Long = writableDatabase.insertOrThrow("mosque", null, values(mosque))

        fun changeMosque(mosque: Mosque) =
            writableDatabase.update("mosque", values(mosque), "id = ?", arrayOf(mosque.id.toString()))

        fun deleteMosque(id: Long) = writableDatabase.execSQL("DELETE FROM mosque WHERE id = ?", arrayOf<Any>(id))

        fun addProfile(name: String): Long =
            writableDatabase.insertOrThrow("profile", null, ContentValues().apply { put("name", name) })

        fun rename(id: Long, name: String) =
            writableDatabase.execSQL("UPDATE profile SET name = ? WHERE id = ?", arrayOf<Any>(name, id))

        fun showInDashboard(id: Long, shown: Boolean) =
            writableDatabase.execSQL("UPDATE profile SET dashboard = ? WHERE id = ?", arrayOf<Any>(if (shown) 1 else 0, id))

        fun delete(id: Long) = writableDatabase.execSQL("DELETE FROM profile WHERE id = ?", arrayOf<Any>(id))

        private fun get(name: String): String? =
            readableDatabase.rawQuery("SELECT value FROM setting WHERE name = ?", arrayOf(name))
                .use { if (it.moveToFirst()) it.getString(0) else null }

        fun set(name: String, value: String) =
            writableDatabase.execSQL("INSERT OR REPLACE INTO setting VALUES (?, ?)", arrayOf<Any>(name, value))
    }

    private companion object {
        /** One number for a salat of a day. */
        fun visit(day: Long, prayer: Int): Long = day * 8 + prayer

        const val DASHBOARD_COLUMN = "dashboard INTEGER NOT NULL DEFAULT 1"
        const val DEFAULT_PROFILE = "default_profile"
        const val GOVERNORATE = "governorate"
        const val REMINDER_SALAT = "reminder_salat"
        const val REMINDER_DELAY = "reminder_delay"
    }
}
