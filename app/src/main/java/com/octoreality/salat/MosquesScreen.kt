package com.octoreality.salat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PRECISE_METRES = 50f
private const val TOWN_ZOOM = 14.0
private const val STREET_ZOOM = 18.0

/** The list of mosques that can be picked for a salat. */
@Composable
fun MosquesScreen(store: Store, back: () -> Unit) {
    var draft by remember { mutableStateOf<MosqueDraft?>(null) }
    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            TopBar(stringResource(R.string.mosques), back)
            Box(Modifier.padding(top = 20.dp)) {
                Card {
                    for (mosque in store.mosques) MosqueRow(mosque, Modifier.fillMaxWidth().tappable { draft = MosqueDraft(mosque) }.padding(horizontal = 20.dp))
                    AddRow(stringResource(R.string.add_mosque), Modifier.padding(horizontal = 20.dp)) { draft = MosqueDraft() }
                }
            }
        }
    }
    MosqueEditor(store, draft, { draft = null }) { draft = null }
}

@Composable
private fun MosqueRow(mosque: Mosque, modifier: Modifier) = Column(modifier.padding(vertical = 14.dp)) {
    Label(mosque.title, 19.sp)
    mosque.detail?.let { Label(it, 15.sp, color = InkSoft) }
}

/** Picks the mosque of a salat. [pick] gets null to forget the one picked before. */
@Composable
fun MosqueChoices(mosques: List<Mosque>, picked: Mosque?, pick: (Mosque?) -> Unit, add: () -> Unit) {
    for (mosque in mosques) Row(
        Modifier.fillMaxWidth().tappable { pick(mosque) }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Radio(mosque.id == picked?.id)
        MosqueRow(mosque, Modifier.padding(start = 14.dp))
    }
    if (picked != null) Row(
        Modifier.fillMaxWidth().tappable { pick(null) }.padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Radio(false)
        Label(stringResource(R.string.no_mosque), 19.sp, Modifier.padding(start = 14.dp), color = InkSoft)
    }
    AddRow(stringResource(R.string.add_mosque), Modifier.padding(horizontal = 8.dp), add)
}

/** Edits [draft] in a sheet, with the map over the whole screen when it is needed. */
@Composable
fun MosqueEditor(store: Store, draft: MosqueDraft?, close: () -> Unit, saved: (Mosque) -> Unit) {
    // The sheet keeps its last content while it slides away.
    var shown by remember { mutableStateOf(MosqueDraft()) }
    LaunchedEffect(draft) { draft?.let { shown = it } }
    val current = draft ?: shown
    var map by remember(current) { mutableStateOf<MapView?>(null) }

    Sheet(draft != null, close) {
        var confirming by remember { mutableStateOf(false) }
        val mosque = current.saved
        if (confirming && mosque != null) ConfirmDelete(mosque.title, stringResource(R.string.delete_mosque_detail), { confirming = false }) {
            store.delete(mosque)
            close()
        } else MosqueFields(
            current,
            openMap = { rough ->
                val start = rough ?: current.position
                map = if (start != null) MapView(start, STREET_ZOOM) else MapView(store.governorate.run { Position(lat, lng) }, TOWN_ZOOM)
            },
            save = { saved(store.save(current.result)) },
            delete = if (mosque == null) null else ({ confirming = true }),
        )
    }

    AnimatedVisibility(map != null && draft != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
        val view = remember { map!! }
        MapPicker(view, { map = null }) {
            current.position = it
            map = null
        }
    }
}

@Composable
private fun MosqueFields(draft: MosqueDraft, openMap: (Position?) -> Unit, save: () -> Unit, delete: (() -> Unit)?) {
    val focus = LocalFocusManager.current
    val locator = rememberLocator {
        val position = Position(it.latitude, it.longitude)
        // A rough position is only a place to start from on the map.
        if (it.accuracy <= PRECISE_METRES) draft.position = position else openMap(position)
    }

    Label(stringResource(R.string.mosque_name), 16.sp, color = InkSoft)
    Field(draft.name, Modifier.padding(top = 8.dp, bottom = 14.dp)) { focus.clearFocus() }
    Label(stringResource(R.string.mosque_location), 16.sp, color = InkSoft)
    Field(draft.location, Modifier.padding(top = 8.dp, bottom = 14.dp)) { focus.clearFocus() }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(stringResource(R.string.position), 16.sp, Modifier.weight(1f), color = InkSoft)
        if (draft.position != null) Label(
            stringResource(R.string.remove),
            16.sp,
            Modifier.tappable { draft.position = null }.padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
        )
    }
    draft.position?.let { position ->
        Box(Modifier.padding(top = 8.dp).tappable { openMap(null) }.clip(RoundedCornerShape(16.dp))) {
            MapPreview(position, Modifier.fillMaxWidth().height(150.dp))
        }
    }
    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
        Action(stringResource(if (locator.busy) R.string.locating else R.string.current_position), Modifier.weight(1f), enabled = !locator.busy) {
            focus.clearFocus()
            locator.start()
        }
        Action(stringResource(R.string.on_map), Modifier.weight(1f)) {
            focus.clearFocus()
            openMap(null)
        }
    }
    locator.problem?.let { Label(stringResource(it), 15.sp, Modifier.padding(top = 8.dp), maxLines = 2) }

    Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) {
        Action(stringResource(R.string.save), Modifier.weight(1f), StatusFill[Status.MOSQUE], enabled = !draft.isEmpty) {
            focus.clearFocus()
            save()
        }
        if (delete != null) Action(stringResource(R.string.delete), Modifier.weight(1f)) {
            focus.clearFocus()
            delete()
        }
    }
}
