package com.octoreality.salat

/** The states a tap cycles through. Their order is also the height of the bars in the dashboard. */
object Status {
    const val NONE = 0

    /** قضاء: done after its time. */
    const val QADA = 1
    const val ALONE = 2
    const val GROUP = 3
    const val MOSQUE = 4
    const val COUNT = 5
}

private const val BITS = 3
private const val MASK = (1 shl BITS) - 1

/** A day is one Int: three bits of status for each of the five salats. */
fun Int.statusOf(prayer: Int): Int = (this ushr (prayer * BITS)) and MASK

fun Int.withStatus(prayer: Int, status: Int): Int =
    (this and (MASK shl (prayer * BITS)).inv()) or (status shl (prayer * BITS))

fun Int.withNextStatus(prayer: Int): Int = withStatus(prayer, (statusOf(prayer) + 1) % Status.COUNT)
