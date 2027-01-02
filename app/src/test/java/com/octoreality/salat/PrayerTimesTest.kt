package com.octoreality.salat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs

/** Spot checks against the times shown on https://www.meteo.tn/fr/heures-prieres */
class PrayerTimesTest {
    private val published = mapOf(
        "tunis 2024-10-08" to "04:54 12:14 15:22 17:54 19:18",
        "tunis 2025-04-08" to "04:25 12:28 15:59 18:50 20:18",
        "tunis 2026-03-22" to "04:53 12:33 15:54 18:35 20:00",
        "tunis 2027-01-01" to "05:59 12:30 14:55 17:16 18:47",
        "bizerte 2027-07-10" to "03:17 12:33 16:18 19:46 21:35",
        "kef 2027-08-10" to "03:57 12:38 16:17 19:28 21:03",
        "kasserine 2027-06-10" to "03:17 12:31 16:12 19:45 21:31",
        "sfax 2027-11-10" to "05:19 12:08 14:55 17:18 18:43",
        "tozeur 2027-06-21" to "03:31 12:36 16:14 19:45 21:28",
        "tataouine 2027-06-21" to "03:25 12:27 16:03 19:34 21:15",
    )

    @Test
    fun `times stay within one minute of the published ones`() {
        for ((key, times) in published) {
            val (id, date) = key.split(" ")
            val calculated = prayerTimes(LocalDate.parse(date), GOVERNORATES.first { it.id == id })
            times.split(" ").map { it.take(2).toInt() * 60 + it.takeLast(2).toInt() }.forEachIndexed { i, expected ->
                assertTrue("$key salat $i: ${clock(calculated[i])}", abs(calculated[i] - expected) <= 1)
            }
        }
    }

    @Test
    fun `every governorate has five ordered times on every day`() {
        assertEquals(24, GOVERNORATES.map { it.id }.toSet().size)
        for (place in GOVERNORATES) for (offset in 0L until 366L) {
            val times = prayerTimes(LocalDate.of(2028, 1, 1).plusDays(offset), place).toList()
            assertEquals(times.sorted(), times)
            assertTrue(times.first() > 120 && times.last() < 24 * 60)
        }
    }

    @Test
    fun `a tap cycles through the statuses without touching the other salats`() {
        var day = 0.withNextStatus(1)
        val seen = List(Status.COUNT + 1) { day.statusOf(4).also { day = day.withNextStatus(4) } }
        assertEquals(listOf(Status.NONE, Status.QADA, Status.ALONE, Status.GROUP, Status.MOSQUE, Status.NONE), seen)
        assertEquals(Status.QADA, day.statusOf(1))
    }
}
