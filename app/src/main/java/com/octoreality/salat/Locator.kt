package com.octoreality.salat

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
private const val WAIT = 15_000L
private const val GOOD_METRES = 20f

/** Finds where the phone is, once each time it is asked. */
class Locator(private val context: Context, private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set

    /** Why the last search failed. */
    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set

    internal var askPermission: () -> Unit = {}
    internal var found: (Location) -> Unit = {}

    fun start() {
        problem = null
        if (PERMISSIONS.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) search() else askPermission()
    }

    internal fun answered(granted: Boolean) = if (granted) search() else problem = R.string.position_refused

    private fun search() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val manager = context.getSystemService(LocationManager::class.java)
                val providers = manager.getProviders(true) - LocationManager.PASSIVE_PROVIDER
                if (providers.isEmpty()) problem = R.string.position_off
                else manager.locate(providers)?.let(found) ?: run { problem = R.string.position_not_found }
            } finally {
                busy = false
            }
        }
    }
}

/** [found] is called with the phone's position, as precise as could be had. */
@Composable
fun rememberLocator(found: (Location) -> Unit): Locator {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locator = remember { Locator(context, scope) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        locator.answered(answers.values.any { it })
    }
    val current by rememberUpdatedState(found)
    locator.askPermission = { launcher.launch(PERMISSIONS) }
    locator.found = { current(it) }
    return locator
}

/** The first good position, or the best one when the wait is over. */
@SuppressLint("MissingPermission") // checked before the search
private suspend fun LocationManager.locate(providers: List<String>): Location? {
    var best: Location? = null
    val good = CompletableDeferred<Unit>()
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (location.accuracy <= (best?.accuracy ?: Float.MAX_VALUE)) best = location
            if (location.accuracy <= GOOD_METRES) good.complete(Unit)
        }

        // These three have no default before Android 11.
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }
    try {
        for (provider in providers) requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
        withTimeoutOrNull(WAIT) { good.await() }
    } finally {
        removeUpdates(listener)
    }
    return best
}
