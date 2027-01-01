package com.octoreality.salat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.input.TextFieldState
import java.util.Locale

data class Position(val lat: Double, val lng: Double) {
    /** Kept from left to right by the two marks around it, also inside Arabic text. */
    override fun toString(): String = String.format(Locale.ROOT, "\u2066%.5f, %.5f\u2069", lat, lng)
}

/** At least one of the three fields is set. An [id] of 0 means not saved yet. */
data class Mosque(val id: Long = 0, val name: String = "", val location: String = "", val position: Position? = null) {
    /** The first field that is set, and the next one under it. */
    val title: String get() = fields.first()
    val detail: String? get() = fields.getOrNull(1)

    private val fields get() = listOfNotNull(name.ifEmpty { null }, location.ifEmpty { null }, position?.toString())
}

/** A mosque while it is being edited. */
class MosqueDraft(private val mosque: Mosque = Mosque()) {
    val name = TextFieldState(mosque.name)
    val location = TextFieldState(mosque.location)
    var position by mutableStateOf(mosque.position)

    val saved: Mosque? get() = mosque.takeIf { it.id != 0L }
    val result: Mosque
        get() = mosque.copy(name = name.text.trim().toString(), location = location.text.trim().toString(), position = position)
    val isEmpty: Boolean get() = name.text.isBlank() && location.text.isBlank() && position == null
}
