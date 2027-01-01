package com.octoreality.salat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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
}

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
private fun UserEditor(store: Store, target: Editing, close: () -> Unit) {
    val profile = (target as? Editing.Existing)?.profile
    val start = profile?.name.orEmpty()
    var name by remember(target) { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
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
        val clean = name.text.trim()
        if (clean.isEmpty()) return
        if (profile == null) store.addProfile(clean) else if (clean != profile.name) store.rename(profile, clean)
        focusManager.clearFocus()
        close()
    }

    LaunchedEffect(target) { if (profile == null) focus.requestFocus() }
    Label(stringResource(R.string.user_name), 16.sp, color = InkSoft)
    BasicTextField(
        value = name,
        onValueChange = { if (it.text.length <= NAME_LENGTH) name = it },
        modifier = Modifier
            .padding(top = 8.dp, bottom = 20.dp)
            .fillMaxWidth()
            .focusRequester(focus)
            .clip(RoundedCornerShape(16.dp))
            .background(PanelRaised)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        singleLine = true,
        textStyle = TextStyle(color = Ink, fontSize = 20.sp, fontFamily = Messiri),
        cursorBrush = SolidColor(Ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { save() }),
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
private fun Places(selected: Governorate, onPick: (Governorate) -> Unit) =
    Column(Modifier.verticalScroll(rememberScrollState())) {
        for (row in GOVERNORATES.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (place in row) Box(
                Modifier
                    .weight(1f)
                    .tappable(role = Role.RadioButton) { onPick(place) }
                    .semantics { this.selected = place === selected }
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (place === selected) Ink else Color.Transparent)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Label(place.name, 18.sp, color = if (place === selected) Panel else Ink, align = TextAlign.Center) }
        }
        Spacer(Modifier.height(4.dp))
    }
