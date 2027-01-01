package com.octoreality.salat

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos

/** Sky colors from top to horizon when the sun stands at [altitude] degrees. */
private class SkyStop(val altitude: Double, val top: Long, val middle: Long, val horizon: Long)

private val MORNING = listOf(
    SkyStop(-18.0, 0xFF080D1F, 0xFF0E1733, 0xFF18233F),
    SkyStop(-12.0, 0xFF0C1433, 0xFF1C2550, 0xFF3A3560),
    SkyStop(-6.0, 0xFF172859, 0xFF454675, 0xFFA76F80),
    SkyStop(0.0, 0xFF2A4A80, 0xFF76789F, 0xFFDDA38C),
    SkyStop(10.0, 0xFF265C8C, 0xFF5D8DB0, 0xFFCDBFA6),
    SkyStop(28.0, 0xFF20588D, 0xFF4684AF, 0xFF8DB9CE),
    SkyStop(60.0, 0xFF1B5590, 0xFF3E85B8, 0xFF83BAD0),
)

private val EVENING = listOf(
    SkyStop(-18.0, 0xFF080D1F, 0xFF0E1733, 0xFF18233F),
    SkyStop(-12.0, 0xFF0D1330, 0xFF231F4A, 0xFF47335A),
    SkyStop(-6.0, 0xFF18234F, 0xFF4B3A6B, 0xFFAD5F5C),
    SkyStop(0.0, 0xFF28406F, 0xFF80607F, 0xFFD98A5E),
    SkyStop(10.0, 0xFF265581, 0xFF6C86A0, 0xFFD3AE80),
    SkyStop(28.0, 0xFF20588D, 0xFF4684AF, 0xFF8DB9CE),
    SkyStop(60.0, 0xFF1B5590, 0xFF3E85B8, 0xFF83BAD0),
)

private val WINTER_HAZE = Color(0xFF64788A)
private val SUMMER_WARMTH = Color(0xFFE3BE84)

/**
 * The background for one moment in Tunisia. The sun's height gives the hour and most of the
 * season; winter days are then a little hazier and summer horizons warmer.
 * Called once each time the app comes on screen, never while it is showing.
 */
fun skyBrush(epochMillis: Long, place: Governorate): Brush {
    val (altitude, morning) = sunAltitude(epochMillis, place)
    val stops = if (morning) MORNING else EVENING
    val upper = stops.indexOfFirst { it.altitude >= altitude }.let { if (it < 0) stops.lastIndex else maxOf(it, 1) }
    val a = stops[upper - 1]
    val b = stops[upper]
    val t = ((altitude - a.altitude) / (b.altitude - a.altitude)).coerceIn(0.0, 1.0).toFloat()

    val dayOfYear = Math.floorMod(epochMillis / 86_400_000L, 365L)
    val summer = cos(2 * PI * (dayOfYear - 172) / 365).toFloat() // 1 in late June, -1 in late December
    val daylight = ((altitude + 6) / 16).coerceIn(0.0, 1.0).toFloat()
    val haze = 0.22f * daylight * maxOf(0f, -summer)
    val warmth = 0.16f * daylight * maxOf(0f, summer)

    return Brush.verticalGradient(
        listOf(
            lerp(lerp(Color(a.top), Color(b.top), t), WINTER_HAZE, haze * 0.5f),
            lerp(lerp(Color(a.middle), Color(b.middle), t), WINTER_HAZE, haze),
            lerp(lerp(lerp(Color(a.horizon), Color(b.horizon), t), WINTER_HAZE, haze), SUMMER_WARMTH, warmth),
        ),
    )
}
