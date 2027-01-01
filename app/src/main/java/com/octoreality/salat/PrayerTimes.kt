package com.octoreality.salat

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Tunisia has stayed on UTC+1 all year since 2009. */
val TUNIS: ZoneId = ZoneId.of("Africa/Tunis")
private const val UTC_OFFSET = 1.0

const val PRAYERS = 5
private const val TWILIGHT = 18.0
private const val SUN_RADIUS_AND_REFRACTION = 0.8333
private const val NOON_MARGIN_MINUTES = 7
private const val SUNSET_MARGIN_MINUTES = 2

/** [dip] is how far, in degrees, the town's elevation lowers its horizon. */
class Governorate(val id: String, val name: String, val lat: Double, val lng: Double, val dip: Double)

val GOVERNORATES = listOf(
    Governorate("tunis", "تونس", 36.800, 10.183, 0.09),
    Governorate("ariana", "أريانة", 36.891, 10.182, 0.07),
    Governorate("ben_arous", "بن عروس", 36.738, 10.281, 0.07),
    Governorate("manouba", "منوبة", 36.824, 10.069, 0.21),
    Governorate("nabeul", "نابل", 36.451, 10.735, 0.12),
    Governorate("zaghouan", "زغوان", 36.399, 10.147, 0.44),
    Governorate("bizerte", "بنزرت", 37.276, 9.873, 0.17),
    Governorate("beja", "باجة", 36.726, 9.192, 0.50),
    Governorate("jendouba", "جندوبة", 36.500, 8.783, 0.39),
    Governorate("kef", "الكاف", 36.184, 8.715, 0.87),
    Governorate("siliana", "سليانة", 36.085, 9.371, 0.64),
    Governorate("sousse", "سوسة", 35.833, 10.639, 0.12),
    Governorate("monastir", "المنستير", 35.775, 10.831, 0.05),
    Governorate("mahdia", "المهدية", 35.508, 11.075, 0.06),
    Governorate("sfax", "صفاقس", 34.733, 10.750, 0.15),
    Governorate("kairouan", "القيروان", 35.677, 10.097, 0.26),
    Governorate("kasserine", "القصرين", 35.168, 8.836, 0.83),
    Governorate("sidi_bouzid", "سيدي بوزيد", 35.036, 9.485, 0.59),
    Governorate("gabes", "قابس", 33.893, 10.103, 0.09),
    Governorate("medenine", "مدنين", 33.345, 10.494, 0.31),
    Governorate("tataouine", "تطاوين", 32.933, 10.450, 0.50),
    Governorate("gafsa", "قفصة", 34.421, 8.787, 0.56),
    Governorate("tozeur", "توزر", 33.924, 8.131, 0.21),
    Governorate("kebili", "قبلي", 33.687, 8.970, 0.20),
)

/** Position of the sun at [utcHour] on [epochDay]: declination in radians, equation of time in hours. */
private class Sun(epochDay: Long, utcHour: Double) {
    val declination: Double
    val equationOfTime: Double

    init {
        val n = epochDay - 10957.5 + utcHour / 24 // days since J2000
        val anomaly = Math.toRadians((357.529 + 0.98560028 * n).mod(360.0))
        val mean = (280.459 + 0.98564736 * n).mod(360.0)
        val longitude = Math.toRadians(mean + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
        val obliquity = Math.toRadians(23.439 - 0.00000036 * n)
        val rightAscension = Math.toDegrees(atan2(cos(obliquity) * sin(longitude), cos(longitude))) / 15
        declination = asin(sin(obliquity) * sin(longitude))
        equationOfTime = (mean / 15 - rightAscension + 12).mod(24.0) - 12
    }

    fun noon(lng: Double) = 12 + UTC_OFFSET - lng / 15 - equationOfTime

    /** Hours between solar noon and the moment the sun stands at [altitude] radians. */
    fun hoursFromNoon(altitude: Double, lat: Double): Double {
        val phi = Math.toRadians(lat)
        val c = (sin(altitude) - sin(phi) * sin(declination)) / (cos(phi) * cos(declination))
        return Math.toDegrees(acos(c.coerceIn(-1.0, 1.0))) / 15
    }
}

/**
 * The five salat times as minutes after midnight, following the method of the
 * Tunisian meteorological institute (INM): twilight at 18°, single-shadow asr,
 * 7 minutes after solar noon and 2 minutes after sunset.
 */
fun prayerTimes(date: LocalDate, place: Governorate): IntArray {
    val day = date.toEpochDay()
    val midnight = Sun(day, 0.0)

    fun crossing(degreesBelowHorizon: Double, side: Int): Double {
        val altitude = Math.toRadians(-(degreesBelowHorizon + place.dip))
        var t = midnight.noon(place.lng) + side * 5
        repeat(4) {
            val sun = Sun(day, t - UTC_OFFSET)
            t = sun.noon(place.lng) + side * sun.hoursFromNoon(altitude, place.lat)
        }
        return t
    }

    val noon = midnight.noon(place.lng)
    val noonZenith = abs(Math.toRadians(place.lat) - midnight.declination)
    val asr = noon + midnight.hoursFromNoon(atan(1 / (1 + tan(noonZenith))), place.lat)

    return intArrayOf(
        minutes(crossing(TWILIGHT, -1)),
        minutes(noon, NOON_MARGIN_MINUTES),
        minutes(asr),
        minutes(crossing(SUN_RADIUS_AND_REFRACTION, 1), SUNSET_MARGIN_MINUTES),
        minutes(crossing(TWILIGHT, 1)),
    )
}

private fun minutes(hours: Double, margin: Int = 0) = floor(hours * 60 + margin + 0.5).toInt()

/** Height of the sun in degrees at [epochMillis]; second value is true before solar noon. */
fun sunAltitude(epochMillis: Long, place: Governorate): Pair<Double, Boolean> {
    val day = Math.floorDiv(epochMillis, 86_400_000L)
    val utc = Math.floorMod(epochMillis, 86_400_000L) / 3_600_000.0
    val sun = Sun(day, utc)
    val hourAngle = Math.toRadians((utc + UTC_OFFSET - sun.noon(place.lng)) * 15)
    val phi = Math.toRadians(place.lat)
    val altitude = asin(sin(phi) * sin(sun.declination) + cos(phi) * cos(sun.declination) * cos(hourAngle))
    return Math.toDegrees(altitude) to (sin(hourAngle) < 0)
}

fun clock(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return "${h / 10}${h % 10}:${m / 10}${m % 10}"
}
