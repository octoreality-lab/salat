package com.octoreality.salat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

private val Dusk = Color(0xB8101B2D)
private val GroundTop = Color(0xFF202E4A)
private val GroundEdge = Color(0xFF2C3C5E)
private val GroundTile = Color(0xFF2E3D5C)
private val FridayBand = Color(0xFF453C78)
private val FridayTile = Color(0xFF6A5CB0)

/** One graph per user, the current one on top. All of them show the same days and scroll together. */
@Composable
fun DashboardScreen(store: Store, today: LocalDate, back: () -> Unit) {
    val users = store.dashboardProfiles
    val marks = users.map { key(it.id) { marksOf(store, it) } }
    val firstDay = minOf(marks.mapNotNull { it.keys.minOrNull() }.minOrNull() ?: Long.MAX_VALUE, today.toEpochDay() - MIN_DAYS)
    val timeline = remember { Timeline() }

    // The cubes pile up once when the screen opens.
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(700, easing = LinearEasing)) }

    Column(Modifier.fillMaxSize().background(Dusk).systemBarsPadding()) {
        TopBar(stringResource(R.string.dashboard), back)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // With several users, the next graph shows enough to invite scrolling down.
            val height = if (users.size == 1) maxHeight else max(maxHeight * 0.74f, min(maxHeight, 430.dp))
            LazyColumn(Modifier.fillMaxSize().scrollable(timeline.scrolling, Orientation.Horizontal)) {
                items(users.size, { users[it].id }) { index ->
                    val named = store.profiles.size > 1
                    Graph(users[index].name, named, marks[index], firstDay, today.toEpochDay(), timeline, { rise.value }, Modifier.fillMaxWidth().height(height))
                }
            }
        }
        Legend()
    }
}

/** The days of [user]: live for the current one, read when the screen opens for the others. */
@Composable
private fun marksOf(store: Store, user: Profile): Map<Long, Int> =
    if (user.id == store.current.id) store.marks
    else produceState(emptyMap<Long, Int>(), store.outsideChanges) { value = store.marksOf(user) }.value

/** How far the days are pushed to the left, in pixels. Zero shows today. */
private class Timeline {
    var offset by mutableFloatStateOf(0f)
        private set
    var end = 0f

    val scrolling = ScrollableState { delta ->
        val before = offset
        offset = (offset - delta).coerceIn(0f, end)
        before - offset
    }
}

@Composable
private fun Legend() {
    val statuses = stringArrayResource(R.array.statuses)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 18.dp), Arrangement.SpaceEvenly) {
        for (status in Status.MOSQUE downTo Status.QADA) LegendEntry(StatusMark[status], statuses[status])
        LegendEntry(FridayTile, stringArrayResource(R.array.weekdays)[DayOfWeek.FRIDAY.value - 1])
    }
}

@Composable
private fun LegendEntry(color: Color, name: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(color))
    Label(name, 15.sp, Modifier.padding(start = 5.dp), color = InkSoft)
}

/**
 * Every day on one ground, seen from above at an angle without perspective. Days run from right to left and
 * scroll; the five salats lie one behind the other. Each level of a status is one cube. When [named], the ground
 * also carries the name of the [user], in front of everything else.
 */
@Composable
private fun Graph(
    user: String,
    named: Boolean,
    marks: Map<Long, Int>,
    firstDay: Long,
    lastDay: Long,
    timeline: Timeline,
    rise: () -> Float,
    modifier: Modifier,
) {
    val prayers = stringArrayResource(R.array.prayers)
    val months = stringArrayResource(R.array.months)
    val description = "${stringResource(R.string.dashboard)} $user"
    val text = rememberTextMeasurer(cacheSize = 64)

    Box(
        modifier
            .clipToBounds()
            .semantics { contentDescription = description }
            .drawWithCache {
                val names = prayers.map { text.measure(it, TextStyle(color = Ink, fontSize = 20.sp, fontFamily = Messiri)) }
                val numbers = List(31) { text.measure("${it + 1}", TextStyle(color = Ink, fontSize = 19.sp, fontFamily = Messiri)) }
                val monthStyle = TextStyle(color = InkSoft, fontSize = 19.sp, fontFamily = Messiri)
                val monthHeight = text.measure(months[0], monthStyle).size.height
                val userName = if (!named) null else text.measure(
                    user,
                    TextStyle(color = Ink, fontSize = 24.sp, fontFamily = Messiri),
                    TextOverflow.Ellipsis,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = (size.width - 24.dp.toPx()).toInt().coerceAtLeast(0)),
                )
                val lines = (numbers[0].size.height + monthHeight + (userName?.size?.height ?: 0)).toFloat()
                val view = View(size, this, lines)
                val towers = List(Status.COUNT) { Tower(view, it) }
                val namesFrom = size.width - 12.dp.toPx() - names.maxOf { it.size.width } * view.ux - 6.dp.toPx()

                // The oldest day can be brought fully into view in the back row too.
                val oldest = view.x((lastDay - firstDay) * view.pitch + view.cube, view.back)
                timeline.end = (oldest + view.pitch - namesFrom).coerceAtLeast(0f)

                // Days fade out before they reach the salat names.
                val fade = view.pitch * 0.5f
                val fridayBand = Brush.horizontalGradient(listOf(FridayBand, FridayBand.copy(alpha = 0f)), namesFrom - fade, namesFrom)

                onDrawBehind {
                    val shift = -timeline.offset / view.ux
                    val progress = rise()
                    fun left(day: Long) = (lastDay - day) * view.pitch + shift
                    fun alpha(day: Long, v: Float) =
                        ((namesFrom - view.x(left(day) + view.cube, v + view.cube)) / fade).coerceIn(0f, 1f)

                    // Days that touch the screen in at least one row.
                    val newest = minOf(lastDay, lastDay - floor((view.u(0f, view.back) - shift) / view.pitch).toLong())
                    val eldest = maxOf(firstDay, lastDay - ceil((view.u(size.width, view.front) - shift) / view.pitch).toLong())
                    val margin = (view.pitch - view.cube) / 2

                    ground(view, left(lastDay) - margin)

                    for (day in eldest..newest) if (LocalDate.ofEpochDay(day).dayOfWeek == DayOfWeek.FRIDAY) {
                        drawPath(view.quad(left(day) - margin, view.front, view.pitch, view.back - view.front), fridayBand)
                    }

                    names.forEachIndexed { row, name ->
                        val v = view.row(row) + view.cube / 2 + name.size.height / 2f
                        onGround(view, name, view.u(size.width - 12.dp.toPx(), v) - name.size.width, v)
                    }

                    for (row in 0 until PRAYERS) {
                        val v = view.row(row)
                        for (day in newest downTo eldest) {
                            val u = left(day)
                            val alpha = alpha(day, v)
                            if (alpha == 0f) break
                            val friday = LocalDate.ofEpochDay(day).dayOfWeek == DayOfWeek.FRIDAY
                            val status = (marks[day] ?: 0).statusOf(row)
                            val order = (lastDay - day).coerceAtMost(10) / 10f
                            val levels = min(status, floor((progress * 1.6f - order * 0.6f).coerceIn(0f, 1f) * Status.MOSQUE + 0.01f).toInt())
                            translate(view.x(u, v), view.y(u, v)) {
                                drawPath(towers[0].top, if (friday) FridayTile else GroundTile, alpha)
                                if (levels > 0) tower(towers[levels], StatusMark[status], alpha)
                            }
                        }
                    }

                    val numbersAt = -view.cube * 0.35f
                    for (day in eldest..newest) {
                        val date = LocalDate.ofEpochDay(day)
                        val number = numbers[date.dayOfMonth - 1]
                        onGround(view, number, left(day) + (view.cube - number.size.width) / 2, numbersAt, alpha(day, view.row(PRAYERS - 1)) * if (day == lastDay) 1f else 0.75f)
                    }

                    // Each month's name stays in view as long as one of its days does.
                    val monthsAt = numbersAt - numbers[0].size.height
                    var month = YearMonth.from(LocalDate.ofEpochDay(newest))
                    var free = Float.NEGATIVE_INFINITY
                    while (month.atEndOfMonth().toEpochDay() >= eldest) {
                        val name = text.measure("${months[month.monthValue - 1]} ${month.year}", monthStyle)
                        val first = maxOf(month.atDay(1).toEpochDay(), firstDay)
                        val last = minOf(month.atEndOfMonth().toEpochDay(), lastDay)
                        val right = minOf(left(first) + view.cube, view.u(size.width - 12.dp.toPx(), monthsAt))
                        // The front of the ground reaches past the screen edge, so the newest name starts further in.
                        val inset = if (last == lastDay) view.u(12.dp.toPx(), monthsAt).coerceAtLeast(0f) else 0f
                        val at = maxOf(right - name.size.width, left(last) + inset, free)
                        onGround(view, name, at, monthsAt)
                        free = at + name.size.width + view.cube / 2
                        month = month.minusMonths(1)
                    }

                    if (userName != null) {
                        val v = monthsAt - monthHeight
                        onGround(view, userName, view.u(size.width - 12.dp.toPx(), v) - userName.size.width, v)
                    }
                }
            },
    )
}

private const val MIN_DAYS = 13L
private const val ELEVATION = 57.0
private const val MAX_TURN = 14.0
private const val GAP = 0.25f // between two days, in cubes

/**
 * An orthographic camera turned a little to the left and looking down at the ground.
 * Ground positions are u to the right and v away from the viewer, in pixels; z is up.
 */
private class View(size: Size, density: Density, lines: Float) {
    private val down = sin(Math.toRadians(ELEVATION)).toFloat()
    private val turn = min(Math.toRadians(MAX_TURN), atan(0.19 * size.height / size.width / down)).toFloat()

    val ux = cos(turn)
    val uy = sin(turn) * down
    val vx = sin(turn)
    val vy = -cos(turn) * down
    val zy = -cos(Math.toRadians(ELEVATION)).toFloat()

    val cube: Float
    val pitch: Float
    private val rows: Float
    val front: Float
    val back: Float
    private val originX: Float
    private val originY: Float

    init {
        with(density) {
            val perV = down / cos(turn) // screen height taken by one step away from the viewer
            val slope = size.width * tan(turn) * down
            val free = size.height - 20.dp.toPx() - slope - lines * perV
            fun fit(rows: Float) = free / ((4 * rows + 1.9f) * perV - Status.MOSQUE * zy)
            // In a low graph the salats move closer before the cubes get small.
            cube = maxOf(fit(IDEAL_ROWS), min(36.dp.toPx(), fit(CLOSE_ROWS)), min(28.dp.toPx(), fit(LEAST_ROWS))).coerceAtMost(44.dp.toPx())
            val spacing = ((free + Status.MOSQUE * zy * cube) / (perV * cube) - 1.9f) / 4
            rows = cube * spacing.coerceIn(LEAST_ROWS, IDEAL_ROWS)
            pitch = cube * (1 + GAP)
            front = -lines - cube * 0.55f
            back = rows * (PRAYERS - 1) + cube * 1.35f
            originX = 14.dp.toPx()
            val height = slope + (back - front) * perV - Status.MOSQUE * zy * cube
            originY = (size.height + height) / 2 - slope + front * perV
        }
    }

    /** Where the row of a salat starts: the first salat is the furthest away. */
    fun row(prayer: Int) = rows * (PRAYERS - 1 - prayer)

    fun x(u: Float, v: Float) = originX + u * ux + v * vx
    fun y(u: Float, v: Float, z: Float = 0f) = originY + u * uy + v * vy + z * zy

    /** The u that stands at [x] on the screen for a given v. */
    fun u(x: Float, v: Float) = (x - originX - v * vx) / ux

    fun quad(u: Float, v: Float, du: Float, dv: Float) = Path().apply {
        moveTo(x(u, v), y(u, v))
        lineTo(x(u + du, v), y(u + du, v))
        lineTo(x(u + du, v + dv), y(u + du, v + dv))
        lineTo(x(u, v + dv), y(u, v + dv))
        close()
    }

    private companion object {
        // Distance between two salats, in cubes: a full tower just leaves the one behind it in view.
        const val IDEAL_ROWS = 2.8f
        const val CLOSE_ROWS = 2.2f
        const val LEAST_ROWS = 1.5f
    }
}

/** The faces of a pile of cubes, drawn from its front left corner. With no cube, [top] is a tile on the ground. */
private class Tower(view: View, levels: Int) {
    val body = Path()
    val front = Path()
    val side = Path()
    val top = Path()

    init {
        val c = view.cube
        val seam = c * 0.05f
        fun Path.face(vararg points: Float) { // u, v, z
            for (i in points.indices step 3) {
                val x = points[i] * view.ux + points[i + 1] * view.vx
                val y = points[i] * view.uy + points[i + 1] * view.vy + points[i + 2] * view.zy
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        val h = c * levels
        if (levels > 0) {
            body.face(0f, 0f, 0f, c, 0f, 0f, c, c, 0f, c, c, h, 0f, c, h, 0f, 0f, h)
            for (level in 0 until levels) {
                val low = c * level + if (level == 0) 0f else seam
                val high = c * (level + 1)
                front.face(0f, 0f, low, c, 0f, low, c, 0f, high, 0f, 0f, high)
                side.face(c, 0f, low, c, c, low, c, c, high, c, 0f, high)
            }
        }
        top.face(0f, 0f, h, c, 0f, h, c, c, h, 0f, c, h)
    }
}

private fun DrawScope.tower(tower: Tower, color: Color, alpha: Float) {
    if (alpha == 1f) drawPath(tower.body, lerp(color, Color.Black, 0.6f))
    drawPath(tower.side, lerp(color, Color.Black, 0.35f), alpha)
    drawPath(tower.front, color, alpha)
    drawPath(tower.top, lerp(color, Color.White, 0.35f), alpha)
}

/** The slab everything stands on, from just after today to beyond the right edge. */
private fun DrawScope.ground(view: View, left: Float) {
    val right = view.u(size.width, view.front) + view.cube * 4
    val edge = 7.dp.toPx()
    drawPath(
        Path().apply {
            moveTo(view.x(left, view.front), view.y(left, view.front))
            lineTo(view.x(right, view.front), view.y(right, view.front))
            lineTo(view.x(right, view.front), view.y(right, view.front) + edge)
            lineTo(view.x(left, view.front), view.y(left, view.front) + edge)
            close()
        },
        GroundEdge,
    )
    drawPath(view.quad(left, view.front, right - left, view.back - view.front), GroundTop)
}

/** Prints [text] flat on the ground, its top left corner at (u, v). */
private fun DrawScope.onGround(view: View, text: TextLayoutResult, u: Float, v: Float, alpha: Float = 1f) {
    val matrix = Matrix()
    matrix[0, 0] = view.ux
    matrix[0, 1] = view.uy
    matrix[1, 0] = -view.vx
    matrix[1, 1] = -view.vy
    matrix[3, 0] = view.x(u, v)
    matrix[3, 1] = view.y(u, v)
    withTransform({ transform(matrix) }) { drawText(text, topLeft = Offset.Zero, alpha = alpha) }
}
