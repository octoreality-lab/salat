package com.octoreality.salat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.Future

data class Profile(val id: Long, val name: String)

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

    /** Epoch day to packed statuses, for the current profile. */
    val marks = mutableStateMapOf<Long, Int>()

    private var ready = false

    /** Waits for the load started with the process, normally finished before the first screen needs it. */
    fun awaitReady() {
        if (ready) return
        val loaded = loading.get()
        profiles.addAll(loaded.profiles)
        defaultId = loaded.defaultId
        current = loaded.profiles.first { it.id == loaded.defaultId }
        governorate = loaded.governorate
        marks.putAll(loaded.marks)
        ready = true
    }

    /** Moves one salat of the current profile to its next status. */
    fun cycle(day: Long, prayer: Int) = setDay(current.id, day, (marks[day] ?: 0).withNextStatus(prayer))

    private fun setDay(profile: Long, day: Long, packed: Int) {
        if (profile == current.id) marks[day] = packed
        io.execute {
            db.setDay(profile, day, packed)
            if (profile == defaultId && day == today().toEpochDay()) SalatWidget.render(context, this, packed)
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
                SalatWidget.render(context, this, packed)
                done()
            }
        }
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
    }

    fun switchToDefault() = switchTo(profiles.first { it.id == defaultId })

    fun addProfile(name: String) {
        profiles += Profile(io.submit<Long> { db.addProfile(name) }.get(), name)
        refreshWidget()
    }

    fun rename(profile: Profile, name: String) {
        val renamed = profile.copy(name = name)
        profiles[profiles.indexOfFirst { it.id == profile.id }] = renamed
        if (current.id == profile.id) current = renamed
        io.execute { db.rename(profile.id, name) }
        refreshWidget()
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
    }

    private class Loaded(
        val profiles: List<Profile>,
        val defaultId: Long,
        val governorate: Governorate,
        val marks: Map<Long, Int>,
    )

    private class Db(private val context: Context) : SQLiteOpenHelper(context, "salat.db", null, 1) {
        init {
            setWriteAheadLoggingEnabled(true)
        }

        override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE profile (id INTEGER PRIMARY KEY, name TEXT NOT NULL)")
            db.execSQL(
                "CREATE TABLE day (profile INTEGER NOT NULL REFERENCES profile(id) ON DELETE CASCADE, " +
                    "day INTEGER NOT NULL, statuses INTEGER NOT NULL, PRIMARY KEY (profile, day)) WITHOUT ROWID",
            )
            db.execSQL("CREATE TABLE setting (name TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
            db.execSQL("INSERT INTO profile VALUES (1, ?)", arrayOf(context.getString(R.string.first_user)))
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

        fun load(): Loaded {
            val profiles = buildList {
                readableDatabase.rawQuery("SELECT id, name FROM profile ORDER BY id", null).use {
                    while (it.moveToNext()) add(Profile(it.getLong(0), it.getString(1)))
                }
            }
            val defaultId = get(DEFAULT_PROFILE)?.toLong()?.takeIf { id -> profiles.any { it.id == id } }
                ?: profiles.first().id
            val governorate = get(GOVERNORATE).let { id -> GOVERNORATES.find { it.id == id } } ?: GOVERNORATES.first()
            return Loaded(profiles, defaultId, governorate, days(defaultId))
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

        fun addProfile(name: String): Long =
            writableDatabase.insertOrThrow("profile", null, ContentValues().apply { put("name", name) })

        fun rename(id: Long, name: String) =
            writableDatabase.execSQL("UPDATE profile SET name = ? WHERE id = ?", arrayOf<Any>(name, id))

        fun delete(id: Long) = writableDatabase.execSQL("DELETE FROM profile WHERE id = ?", arrayOf<Any>(id))

        private fun get(name: String): String? =
            readableDatabase.rawQuery("SELECT value FROM setting WHERE name = ?", arrayOf(name))
                .use { if (it.moveToFirst()) it.getString(0) else null }

        fun set(name: String, value: String) =
            writableDatabase.execSQL("INSERT OR REPLACE INTO setting VALUES (?, ?)", arrayOf<Any>(name, value))
    }

    private companion object {
        const val DEFAULT_PROFILE = "default_profile"
        const val GOVERNORATE = "governorate"
    }
}
