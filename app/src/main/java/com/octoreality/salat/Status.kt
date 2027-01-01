package com.octoreality.salat

/** The states a tap cycles through. Their order is also the height of the bars in the dashboard. */
object Status {
    const val NONE = 0
    const val ALONE = 1
    const val GROUP = 2
    const val MOSQUE = 3
    const val COUNT = 4
}

/** A day is one Int: two bits of status for each of the five salats. */
fun Int.statusOf(prayer: Int): Int = (this ushr (prayer * 2)) and 3

fun Int.withNextStatus(prayer: Int): Int {
    val next = (statusOf(prayer) + 1) % Status.COUNT
    return (this and (3 shl (prayer * 2)).inv()) or (next shl (prayer * 2))
}
