package com.octoreality.salat

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private var today by mutableStateOf(today())
    private var sky by mutableStateOf<Brush?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) store.switchToDefault()
        setContent { App(store, today, sky ?: return@setContent) }
        if (savedInstanceState == null) askForNotifications()
    }

    /** For the daily reminder. Android says to explain first once the user has refused: then it is not asked again. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return
        if (!shouldShowRequestPermissionRationale(permission)) requestPermissions(arrayOf(permission), 0)
    }

    /** The day and the sky are worked out once each time the app comes on screen. */
    override fun onStart() {
        super.onStart()
        today = today()
        sky = skyBrush(System.currentTimeMillis(), store.governorate)
    }
}

enum class Screen { DAY, DASHBOARD, SETTINGS, MOSQUES }

@Composable
fun App(store: Store, today: LocalDate, sky: Brush, start: Screen = Screen.DAY) {
    var screen by rememberSaveable { mutableStateOf(start) }
    val kept = rememberSaveableStateHolder()
    fun back() {
        // The settings stay where they were scrolled to while the mosques are open.
        if (screen == Screen.SETTINGS) kept.removeState(Screen.SETTINGS)
        screen = if (screen == Screen.MOSQUES) Screen.SETTINGS else Screen.DAY
    }
    BackHandler(screen != Screen.DAY, ::back)

    // Arabic only, so right-to-left whatever the phone's language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize().background(sky)) {
            Crossfade(screen, animationSpec = tween(200), label = "screen") {
                when (it) {
                    Screen.DAY -> DayScreen(store, today, { screen = Screen.DASHBOARD }, { screen = Screen.SETTINGS })
                    Screen.DASHBOARD -> DashboardScreen(store, today, ::back)
                    Screen.SETTINGS -> kept.SaveableStateProvider(it) { SettingsScreen(store, { screen = Screen.MOSQUES }, ::back) }
                    Screen.MOSQUES -> MosquesScreen(store, ::back)
                }
            }
        }
    }
}
