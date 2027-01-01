package com.octoreality.salat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Month name between two arrows that move [pager] by one month. Shared with the dashboard. */
@Composable
fun MonthBar(month: YearMonth, pager: PagerState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    fun move(step: Int) {
        val page = (pager.targetPage + step).coerceIn(0, pager.pageCount - 1)
        scope.launch { pager.animateScrollToPage(page) }
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Arrow(stringResource(R.string.previous_month), pager.targetPage > 0, RightIcon) { move(-1) }
        Label(
            "${stringArrayResource(R.array.months)[month.monthValue - 1]} ${month.year}",
            21.sp,
            Modifier.weight(1f),
            align = TextAlign.Center,
        )
        Arrow(stringResource(R.string.next_month), pager.targetPage < pager.pageCount - 1, LeftIcon) { move(1) }
    }
}

@Composable
private fun Arrow(description: String, enabled: Boolean, icon: DrawScope.() -> Unit, onTap: () -> Unit) =
    IconButton(description, Modifier.alpha(if (enabled) 1f else 0.3f), enabled, onTap, icon)

@Composable
fun Calendar(selected: LocalDate, today: LocalDate, first: LocalDate, last: LocalDate, onPick: (LocalDate) -> Unit) {
    val firstMonth = YearMonth.from(first)
    fun pageOf(date: LocalDate) = ChronoUnit.MONTHS.between(firstMonth, YearMonth.from(date)).toInt()
    val pager = rememberPagerState(pageOf(selected)) { pageOf(last) + 1 }

    MonthBar(firstMonth.plusMonths(pager.currentPage.toLong()), pager)
    Row(Modifier.padding(vertical = 8.dp)) {
        for (name in stringArrayResource(R.array.weekdays_short)) {
            Label(name, 15.sp, Modifier.weight(1f), color = InkSoft, align = TextAlign.Center)
        }
    }
    HorizontalPager(pager, Modifier.fillMaxWidth().height(288.dp), verticalAlignment = Alignment.Top) { page ->
        val month = firstMonth.plusMonths(page.toLong())
        val leading = month.atDay(1).dayOfWeek.value - 1
        Column {
            for (week in 0 until (leading + month.lengthOfMonth() + 6) / 7) Row {
                for (column in 0 until 7) {
                    val day = week * 7 + column - leading + 1
                    if (day !in 1..month.lengthOfMonth()) {
                        Box(Modifier.weight(1f).height(48.dp))
                    } else {
                        val date = month.atDay(day)
                        Day(date, date == selected, date == today, date in first..last, date > today, Modifier.weight(1f), onPick)
                    }
                }
            }
        }
    }
}

@Composable
private fun Day(
    date: LocalDate,
    selected: Boolean,
    isToday: Boolean,
    enabled: Boolean,
    future: Boolean,
    modifier: Modifier,
    onPick: (LocalDate) -> Unit,
) = Box(modifier.height(48.dp).tappable(enabled) { onPick(date) }, contentAlignment = Alignment.Center) {
    val fill = if (selected) Ink else if (isToday) PanelRaised else Color.Transparent
    Box(Modifier.size(42.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
        Label("${date.dayOfMonth}", 18.sp, color = if (selected) Panel else if (future) InkFaint else Ink)
    }
}
