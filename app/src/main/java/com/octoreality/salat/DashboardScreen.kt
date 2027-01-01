package com.octoreality.salat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private val Dusk = Color(0xB8101B2D)

@Composable
fun DashboardScreen(store: Store, today: LocalDate, back: () -> Unit) {
    val thisMonth = YearMonth.from(today)
    val firstMonth = remember(store.current.id) {
        store.marks.keys.minOrNull()?.let { minOf(YearMonth.from(LocalDate.ofEpochDay(it)), thisMonth) } ?: thisMonth
    }
    val lastPage = ChronoUnit.MONTHS.between(firstMonth, thisMonth).toInt()
    val pager = rememberPagerState(lastPage) { lastPage + 1 }
    val month = firstMonth.plusMonths(pager.currentPage.toLong())

    // The bars rise once when the screen opens.
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(650, easing = LinearEasing)) }

    Column(Modifier.fillMaxSize().background(Dusk).systemBarsPadding()) {
        TopBar(stringResource(R.string.dashboard), back)
        MonthBar(month, pager, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp))
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { it }) { page ->
            Skyline(store.marks, firstMonth.plusMonths(page.toLong()), today) { rise.value }
        }
        Legend(store.marks, month)
    }
}

/** One colored square, name and count for each way of praying, best first. */
@Composable
private fun Legend(marks: Map<Long, Int>, month: YearMonth) {
    val names = stringArrayResource(R.array.statuses)
    val counts = countStatuses(marks, month)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), Arrangement.SpaceEvenly) {
        for (status in Status.MOSQUE downTo Status.ALONE) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(StatusMark[status]))
            Label(names[status], 16.sp, Modifier.padding(horizontal = 8.dp), color = InkSoft)
            Label("${counts[status]}", 18.sp)
        }
    }
}

private fun countStatuses(marks: Map<Long, Int>, month: YearMonth) = IntArray(Status.COUNT).also { counts ->
    val first = month.atDay(1).toEpochDay()
    for (day in first until first + month.lengthOfMonth()) {
        val packed = marks[day] ?: continue
        for (prayer in 0 until PRAYERS) counts[packed.statusOf(prayer)]++
    }
}

/**
 * A month in 2.5D. Days run from right to left, the five salats stand one behind the other,
 * and each bar is as high as its status. A day without the salat is a flat tile.
 * Rows are spaced further apart than the tallest bar, so nothing is ever hidden.
 */
@Composable
private fun Skyline(marks: Map<Long, Int>, month: YearMonth, today: LocalDate, rise: () -> Float) {
    val prayers = stringArrayResource(R.array.prayers)
    val text = rememberTextMeasurer(cacheSize = 16)
    val description = stringResource(R.string.dashboard)
    val faces = remember { Array(Status.COUNT) { Array(3) { Path() } } }

    Canvas(Modifier.fillMaxSize().padding(horizontal = 16.dp).semantics { contentDescription = description }) {
        val days = month.lengthOfMonth()
        val firstDay = month.atDay(1).toEpochDay()
        val lastPast = (today.toEpochDay() - firstDay).toInt()

        val depthY = 9.dp.toPx()
        val plinth = 3.dp.toPx()
        val shear = 7.dp.toPx() // how far each row steps left of the one in front of it
        val labels = 58.dp.toPx()
        val pitch = (size.width - labels - shear * (PRAYERS - 1) - 6.dp.toPx()) / days
        val width = pitch * 0.64f
        val depthX = pitch * 0.34f
        val bottom = size.height - 30.dp.toPx()
        val rowHeight = (bottom / PRAYERS).coerceAtMost(112.dp.toPx())
        val step = (rowHeight - depthY - 10.dp.toPx()) / (Status.COUNT - 1)
        val top = (bottom - rowHeight * PRAYERS) / 2

        faces.forEach { status -> status.forEach(Path::rewind) }
        val progress = rise()

        for (row in 0 until PRAYERS) {
            val right = size.width - labels - shear * (PRAYERS - 1 - row)
            val base = top + rowHeight * (row + 1)

            // The ground this row stands on.
            val left = right - pitch * days
            val edge = 3.dp.toPx()
            drawPath(quad(left - edge, base + edge / 2, right + edge, base + edge / 2, -depthX - edge, -depthY - edge), Color(0x1FFFFFFF))
            drawRect(Color(0x33000000), Offset(left - edge, base + edge / 2), Size(right - left + edge * 2, plinth))

            val name = text.measure(prayers[row], TextStyle(color = Ink, fontSize = 16.sp, fontFamily = Messiri))
            drawText(name, topLeft = Offset(right + 10.dp.toPx(), base - depthY / 2 - name.size.height / 2f))

            for (day in 0 until days) {
                if (day > lastPast) break
                val status = (marks[firstDay + day] ?: 0).statusOf(row)
                val x2 = right - pitch * day - (pitch - width) / 2
                val x1 = x2 - width
                val grown = (progress * 1.6f - day * 0.6f / days).coerceIn(0f, 1f)
                val height = step * status * (1 - (1 - grown) * (1 - grown))
                val (front, side, roof) = faces[status]
                if (status != Status.NONE) {
                    front.sweep(x1, base, x2, base, 0f, -height)
                    side.sweep(x1, base, x1, base - height, -depthX, -depthY)
                }
                roof.sweep(x1, base - height, x2, base - height, -depthX, -depthY)
            }
        }

        for (status in 0 until Status.COUNT) {
            val color = StatusMark[status]
            val (front, side, roof) = faces[status]
            drawPath(side, lerp(color, Color.Black, 0.42f))
            drawPath(front, color)
            drawPath(roof, if (status == Status.NONE) color.copy(alpha = 0.55f) else lerp(color, Color.White, 0.38f))
        }

        dayNumbers(text, days, size.width - labels, pitch, top + rowHeight * PRAYERS + 8.dp.toPx())
    }
}

private fun DrawScope.dayNumbers(
    text: TextMeasurer, days: Int, right: Float, pitch: Float, y: Float,
) {
    for (day in intArrayOf(1, 5, 10, 15, 20, 25, 30)) {
        if (day > days) break
        val number = text.measure("$day", TextStyle(color = InkSoft, fontSize = 14.sp, fontFamily = Messiri))
        drawText(number, topLeft = Offset(right - pitch * (day - 0.5f) - number.size.width / 2f, y))
    }
}

private fun quad(x1: Float, y1: Float, x2: Float, y2: Float, dx: Float, dy: Float) =
    Path().apply { sweep(x1, y1, x2, y2, dx, dy) }

/** Adds the parallelogram made by moving the edge (x1, y1)-(x2, y2) by (dx, dy). */
private fun Path.sweep(x1: Float, y1: Float, x2: Float, y2: Float, dx: Float, dy: Float) {
    moveTo(x1, y1)
    lineTo(x2, y2)
    lineTo(x2 + dx, y2 + dy)
    lineTo(x1 + dx, y1 + dy)
    close()
}
