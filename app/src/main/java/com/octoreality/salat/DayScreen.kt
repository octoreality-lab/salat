package com.octoreality.salat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

/** Days that can be swiped to: from 2000 up to one year after today. */
private val FIRST_DAY = LocalDate.of(2000, 1, 1)
private const val DAYS_AHEAD = 366

@Composable
fun DayScreen(store: Store, today: LocalDate, openDashboard: () -> Unit, openSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val todayPage = (today.toEpochDay() - FIRST_DAY.toEpochDay()).toInt()
    val pager = rememberPagerState(todayPage) { todayPage + DAYS_AHEAD + 1 }
    val date by remember { derivedStateOf { FIRST_DAY.plusDays(pager.currentPage.toLong()) } }
    var calendarOpen by remember { mutableStateOf(false) }
    var usersOpen by remember { mutableStateOf(false) }
    var visit by remember { mutableStateOf<Visit?>(null) }

    // The app comes back on a later day than it was left: show the new day.
    var openedOn by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    LaunchedEffect(today) {
        if (openedOn != today.toEpochDay()) {
            openedOn = today.toEpochDay()
            pager.scrollToPage(todayPage)
        }
    }

    fun goTo(target: LocalDate) {
        val page = (target.toEpochDay() - FIRST_DAY.toEpochDay()).toInt()
        // Near days slide; far ones jump to a neighbour first so that the slide stays short.
        scope.launch {
            if (abs(page - pager.currentPage) > 2) pager.scrollToPage(if (page > pager.currentPage) page - 1 else page + 1)
            pager.animateScrollToPage(page)
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        // The end padding puts the last icon right above the edge of the cards.
        Row(Modifier.padding(start = 24.dp, end = 7.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).tappable(label = stringResource(R.string.open_calendar)) { calendarOpen = true }) {
                Label(stringArrayResource(R.array.weekdays)[date.dayOfWeek.value - 1], 32.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(context.shortDate(date), 18.sp, color = InkSoft)
                    Spacer(Modifier.width(8.dp))
                    Canvas(Modifier.size(11.dp), DownIcon)
                }
            }
            if (store.profiles.size > 1) Box(Modifier.weight(0.6f), contentAlignment = Alignment.CenterEnd) {
                Label(
                    store.current.name,
                    17.sp,
                    Modifier
                        .tappable(label = stringResource(R.string.switch_user)) { usersOpen = true }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                )
            }
            IconButton(stringResource(R.string.dashboard), onTap = openDashboard, icon = BarsIcon)
            IconButton(stringResource(R.string.settings), onTap = openSettings, icon = SlidersIcon)
        }

        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { it }) { page ->
            val day = FIRST_DAY.plusDays(page.toLong())
            Salats(store, day, enabled = day <= today) { visit = Visit(day.toEpochDay(), it) }
        }

        BackToToday(visible = date != today) { goTo(today) }
    }

    Sheet(calendarOpen, { calendarOpen = false }) {
        Calendar(selected = date, today = today, first = FIRST_DAY) {
            calendarOpen = false
            goTo(it)
        }
    }

    MosquePicker(store, visit) { visit = null }

    Sheet(usersOpen, { usersOpen = false }) {
        for (profile in store.profiles) {
            Label(
                profile.name,
                20.sp,
                Modifier
                    .fillMaxWidth()
                    .tappable {
                        store.switchTo(profile)
                        usersOpen = false
                    }
                    .padding(vertical = 14.dp, horizontal = 8.dp),
                color = if (profile.id == store.current.id) Ink else InkSoft,
            )
        }
    }
}

private class Visit(val day: Long, val prayer: Int)

/** Picks the mosque of one salat, or adds one. Goes straight to adding when none is saved yet. */
@Composable
private fun MosquePicker(store: Store, visit: Visit?, close: () -> Unit) {
    // The sheet keeps its last content while it slides away.
    var shown by remember { mutableStateOf(Visit(0, 0)) }
    LaunchedEffect(visit) { visit?.let { shown = it } }
    val current = visit ?: shown
    var draft by remember(visit) { mutableStateOf(if (store.mosques.isEmpty()) MosqueDraft() else null) }

    fun pick(mosque: Mosque?) {
        store.pickMosque(current.day, current.prayer, mosque)
        close()
    }
    Sheet(visit != null && draft == null, close) {
        MosqueChoices(store.mosques, store.mosqueOf(current.day, current.prayer), ::pick) { draft = MosqueDraft() }
    }
    MosqueEditor(store, draft.takeIf { visit != null }, { if (store.mosques.isEmpty()) close() else draft = null }, ::pick)
}

@Composable
private fun BackToToday(visible: Boolean, onTap: () -> Unit) =
    Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            Label(
                stringResource(R.string.back_to_today),
                17.sp,
                Modifier
                    .tappable(onTap = onTap)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Glass)
                    .padding(horizontal = 22.dp, vertical = 9.dp),
            )
        }
    }

@Composable
private fun Salats(store: Store, date: LocalDate, enabled: Boolean, pickMosque: (prayer: Int) -> Unit) {
    val names = stringArrayResource(R.array.prayers)
    val times = remember(date, store.governorate) { prayerTimes(date, store.governorate) }
    val epochDay = date.toEpochDay()
    val short = LocalWindowInfo.current.containerDpSize.height < 480.dp

    val button: @Composable (Int, Modifier) -> Unit = { prayer, modifier ->
        SalatButton(
            name = names[prayer],
            time = clock(times[prayer]),
            status = (store.marks[epochDay] ?: 0).statusOf(prayer),
            enabled = enabled,
            upright = short,
            mosque = store.mosqueOf(epochDay, prayer),
            pickMosque = { pickMosque(prayer) },
            modifier = modifier,
        ) { store.cycle(epochDay, prayer) }
    }

    if (short) {
        Row(Modifier.fillMaxSize().padding(20.dp, 12.dp, 20.dp, 0.dp), Arrangement.spacedBy(10.dp)) {
            repeat(PRAYERS) { button(it, Modifier.weight(1f).fillMaxHeight()) }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(20.dp, 20.dp, 20.dp, 4.dp), Arrangement.spacedBy(12.dp)) {
            repeat(PRAYERS) { button(it, Modifier.weight(1f, fill = false).fillMaxHeight().heightIn(max = 128.dp).fillMaxWidth()) }
        }
    }
}

@Composable
private fun SalatButton(
    name: String,
    time: String,
    status: Int,
    enabled: Boolean,
    upright: Boolean,
    mosque: Mosque?,
    pickMosque: () -> Unit,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    val statusName = stringArrayResource(R.array.statuses)[status]
    val haptics = LocalHapticFeedback.current
    val fill by animateColorAsState(StatusFill[status], tween(180), label = "status")
    val shape = RoundedCornerShape(24.dp)

    val surface = modifier
        .tappable(enabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onTap()
        }
        .semantics(mergeDescendants = true) { stateDescription = statusName }
        .clip(shape)
        .drawBehind { drawRect(fill) }
        .padding(horizontal = if (upright) 10.dp else 24.dp)

    val title: @Composable () -> Unit = {
        Label(name, if (upright) 22.sp else 27.sp, color = if (enabled) Ink else InkSoft)
        Label(time, 18.sp, color = InkSoft)
    }
    val inMosque = status == Status.MOSQUE
    val state: @Composable () -> Unit = {
        if (status != Status.NONE) Label(statusName, if (upright) 15.sp else 18.sp)
        if (inMosque && mosque != null) Label(mosque.title, 14.sp, color = InkSoft)
    }
    val place: @Composable () -> Unit = {
        if (inMosque && enabled) {
            IconButton(stringResource(R.string.pick_mosque), onTap = pickMosque, icon = if (mosque == null) PinIcon else PinnedIcon)
        }
    }

    if (upright) {
        Column(surface, Arrangement.Center, Alignment.CenterHorizontally) {
            title()
            Spacer(Modifier.height(8.dp))
            state()
            place()
            if (enabled) Check(status, Modifier.padding(top = if (inMosque) 0.dp else 8.dp))
        }
    } else {
        Row(surface, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 12.dp)) { title() }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) { state() }
            place()
            if (enabled) Check(status, Modifier.padding(start = if (inMosque) 2.dp else 14.dp))
        }
    }
}

/** An empty ring until the salat is done, then a filled one with a tick. */
@Composable
private fun Check(status: Int, modifier: Modifier) = Canvas(modifier.size(26.dp)) {
    val stroke = 1.8.dp.toPx()
    if (status == Status.NONE) {
        drawCircle(InkFaint, (size.minDimension - stroke) / 2, style = Stroke(stroke))
    } else {
        drawCircle(Ink)
        tick(StatusFill[status].copy(alpha = 1f))
    }
}
