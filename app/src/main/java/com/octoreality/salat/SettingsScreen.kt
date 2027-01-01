package com.octoreality.salat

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val NAME_LENGTH = 24
private val DeleteFill = Color(0xFF7A2F35)

private sealed interface Editing {
    data object New : Editing
    data class Existing(val profile: Profile) : Editing
}

@Composable
fun SettingsScreen(store: Store, back: () -> Unit) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    var placesOpen by remember { mutableStateOf(false) }
    var reminderOpen by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            TopBar(stringResource(R.string.settings), back)

            Section(stringResource(R.string.default_user))
            Card {
                for (profile in store.profiles) UserRow(
                    profile,
                    isDefault = profile.id == store.defaultId,
                    makeDefault = { store.makeDefault(profile) },
                    edit = { editing = Editing.Existing(profile) },
                )
                Row(
                    Modifier.fillMaxWidth().tappable { editing = Editing.New }.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(18.dp), PlusIcon)
                    Label(stringResource(R.string.add_user), 18.sp, Modifier.padding(start = 16.dp))
                }
            }

            if (store.profiles.size > 1) {
                Section(stringResource(R.string.show_in_dashboard))
                Card { for (profile in store.profiles) DashboardRow(profile) { store.showInDashboard(profile, it) } }
            }

            Section(stringResource(R.string.governorate))
            Card {
                Row(
                    Modifier.fillMaxWidth().tappable { placesOpen = true }.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(store.governorate.name, 19.sp, Modifier.weight(1f))
                    Canvas(Modifier.size(12.dp), DownIcon)
                }
            }
            Label(
                stringResource(R.string.times_method),
                14.sp,
                Modifier.padding(horizontal = 28.dp, vertical = 10.dp),
                color = InkSoft,
                maxLines = 2,
            )

            Section(stringResource(R.string.reminder))
            Card {
                Row(
                    Modifier.fillMaxWidth().tappable { reminderOpen = true }.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val (prayer, delay) = store.reminder
                    val delayName = stringArrayResource(R.array.reminder_delays)[ReminderTime.DELAYS.indexOf(delay)]
                    val salat = stringArrayResource(R.array.prayers)[prayer]
                    Label(stringResource(R.string.reminder_time, delayName, salat), 19.sp, Modifier.weight(1f))
                    Label(clock(store.reminder.on(today(), store.governorate)), 18.sp, Modifier.padding(horizontal = 14.dp), color = InkSoft)
                    Canvas(Modifier.size(12.dp), DownIcon)
                }
            }
        }
    }

    // The sheet keeps its last content while it slides away.
    var shown by remember { mutableStateOf<Editing>(Editing.New) }
    LaunchedEffect(editing) { editing?.let { shown = it } }
    Sheet(editing != null, { editing = null }) { UserEditor(store, editing ?: shown) { editing = null } }

    Sheet(placesOpen, { placesOpen = false }) {
        Places(store.governorate) {
            store.moveTo(it)
            placesOpen = false
        }
    }

    Sheet(reminderOpen, { reminderOpen = false }) {
        ReminderEditor(store.reminder) {
            store.remindAt(it)
            reminderOpen = false
        }
    }
}

/** Reads as a sentence from top to bottom: a delay, "after", a salat. */
@Composable
private fun ReminderEditor(time: ReminderTime, save: (ReminderTime) -> Unit) {
    var chosen by remember(time) { mutableStateOf(time) }
    val delays = stringArrayResource(R.array.reminder_delays)
    val prayers = stringArrayResource(R.array.prayers)
    for (row in ReminderTime.DELAYS.indices.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in row) Choice(delays[i], ReminderTime.DELAYS[i] == chosen.delay, Modifier.weight(1f)) {
            chosen = chosen.copy(delay = ReminderTime.DELAYS[i])
        }
    }
    Label(stringResource(R.string.after), 16.sp, Modifier.fillMaxWidth().padding(vertical = 12.dp), color = InkSoft, align = TextAlign.Center)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in prayers.indices) Choice(prayers[i], i == chosen.prayer, Modifier.weight(1f)) { chosen = chosen.copy(prayer = i) }
    }
    Action(stringResource(R.string.save), Modifier.fillMaxWidth().padding(top = 20.dp), StatusFill[Status.MOSQUE]) { save(chosen) }
}

@Composable
private fun Choice(name: String, selected: Boolean, modifier: Modifier, onPick: () -> Unit) = Box(
    modifier
        .tappable(role = Role.RadioButton, onTap = onPick)
        .semantics { this.selected = selected }
        .clip(RoundedCornerShape(14.dp))
        .background(if (selected) Ink else Color.Transparent)
        .padding(vertical = 13.dp),
    contentAlignment = Alignment.Center,
) { Label(name, 18.sp, color = if (selected) Panel else Ink, align = TextAlign.Center) }

@Composable
fun TopBar(title: String, back: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 24.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(stringResource(R.string.back), onTap = back, icon = RightIcon)
        Label(title, 26.sp, Modifier.padding(start = 4.dp))
    }

@Composable
private fun Section(title: String) =
    Label(title, 16.sp, Modifier.padding(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 10.dp), color = InkSoft)

@Composable
private fun Card(content: @Composable () -> Unit) =
    Column(Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(24.dp)).background(Glass).padding(vertical = 4.dp)) { content() }

@Composable
private fun UserRow(profile: Profile, isDefault: Boolean, makeDefault: () -> Unit, edit: () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .tappable(role = Role.RadioButton, onTap = makeDefault)
                .semantics(mergeDescendants = true) { selected = isDefault }
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(20.dp)) {
                val stroke = 1.8.dp.toPx()
                drawCircle(if (isDefault) Ink else InkFaint, (size.minDimension - stroke) / 2, style = Stroke(stroke))
                if (isDefault) drawCircle(Ink, size.minDimension * .25f)
            }
            Label(profile.name, 19.sp, Modifier.padding(start = 14.dp))
        }
        val description = "${stringResource(R.string.edit_user)} ${profile.name}"
        Box(
            Modifier.padding(end = 8.dp).size(48.dp).tappable(onTap = edit).semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(18.dp)) { repeat(3) { drawCircle(InkSoft, 1.8.dp.toPx(), center.copy(x = size.width * (.12f + .38f * it))) } }
        }
    }

@Composable
private fun DashboardRow(profile: Profile, show: (Boolean) -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .tappable(role = Role.Checkbox) { show(!profile.inDashboard) }
        .semantics(mergeDescendants = true) { toggleableState = ToggleableState(profile.inDashboard) }
        .padding(horizontal = 20.dp, vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Canvas(Modifier.size(20.dp)) {
        val corner = CornerRadius(6.dp.toPx())
        if (profile.inDashboard) {
            drawRoundRect(Ink, cornerRadius = corner)
            tick(Panel)
        } else {
            val stroke = 1.8.dp.toPx()
            drawRoundRect(InkFaint, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), corner, Stroke(stroke))
        }
    }
    Label(profile.name, 19.sp, Modifier.padding(start = 14.dp))
}

@Composable
private fun UserEditor(store: Store, target: Editing, close: () -> Unit) {
    val profile = (target as? Editing.Existing)?.profile
    val name = remember(target) { TextFieldState(profile?.name.orEmpty()) }
    var confirming by remember(target) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    if (confirming && profile != null) {
        Label(stringResource(R.string.delete_user, profile.name), 21.sp)
        Label(stringResource(R.string.delete_user_detail), 16.sp, Modifier.padding(top = 6.dp, bottom = 20.dp), color = InkSoft)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(stringResource(R.string.delete), Modifier.weight(1f), DeleteFill) {
                store.delete(profile)
                close()
            }
            Action(stringResource(R.string.cancel), Modifier.weight(1f)) { confirming = false }
        }
        return
    }

    fun save() {
        val clean = name.text.toString().trim()
        if (clean.isEmpty()) return
        if (profile == null) store.addProfile(clean) else if (clean != profile.name) store.rename(profile, clean)
        focusManager.clearFocus()
        close()
    }

    LaunchedEffect(target) { if (profile == null) focus.requestFocus() }
    Label(stringResource(R.string.user_name), 16.sp, color = InkSoft)
    BasicTextField(
        state = name,
        inputTransformation = InputTransformation.maxLengthTrim(NAME_LENGTH),
        modifier = Modifier
            .padding(top = 8.dp, bottom = 20.dp)
            .fillMaxWidth()
            .focusRequester(focus)
            .clip(RoundedCornerShape(16.dp))
            .background(PanelRaised)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = TextStyle(color = Ink, fontSize = 20.sp, fontFamily = Messiri),
        cursorBrush = SolidColor(Ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = { save() },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action(stringResource(R.string.save), Modifier.weight(1f), StatusFill[Status.MOSQUE], enabled = name.text.isNotBlank()) { save() }
        if (profile != null && store.profiles.size > 1) {
            Action(stringResource(R.string.delete), Modifier.weight(1f)) {
                focusManager.clearFocus()
                confirming = true
            }
        }
    }
}

@Composable
private fun Places(selected: Governorate, onPick: (Governorate) -> Unit) {
    for (row in GOVERNORATES.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (place in row) Choice(place.name, place === selected, Modifier.weight(1f)) { onPick(place) }
    }
}
