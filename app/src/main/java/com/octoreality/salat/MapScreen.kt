package com.octoreality.salat

import android.content.Context
import android.graphics.BitmapFactory
import android.net.http.HttpResponseCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/** OpenStreetMap's own server. Its rules: https://operations.osmfoundation.org/policies/tiles/ */
internal var tileServer = "https://tile.openstreetmap.org"
private const val USER_AGENT = "Salat/${BuildConfig.VERSION_NAME} (Android app ${BuildConfig.APPLICATION_ID})"
private const val COPYRIGHT = "https://www.openstreetmap.org/copyright"
private const val CACHE_BYTES = 30L * 1024 * 1024
private const val TILES_IN_MEMORY = 80
private const val RETRY_MILLIS = 3_000L

private const val MAX_TILE_ZOOM = 19
private const val CLOSE_ZOOM = 18.0
private val TILE_SIDE = 170.dp // at a whole zoom level: sharp, with names that can still be read

/** The whole screen: the map moves under a fixed pin. */
@Composable
fun MapPicker(view: MapView, back: () -> Unit, pick: (Position) -> Unit) {
    BackHandler(onBack = back)
    val locator = rememberLocator { view.show(Position(it.latitude, it.longitude), CLOSE_ZOOM) }

    Column(Modifier.fillMaxSize().background(Panel).systemBarsPadding()) {
        Box(Modifier.padding(bottom = 8.dp)) { TopBar(stringResource(R.string.pick_position), back) }
        MapArea(view, Modifier.weight(1f).fillMaxWidth().dragging(view, rememberCoroutineScope())) { offline ->
            (locator.problem ?: R.string.map_offline.takeIf { offline })?.let {
                Label(
                    stringResource(it),
                    16.sp,
                    Modifier.align(Alignment.TopCenter).padding(12.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).clip(CircleShape).background(Panel)) {
                IconButton(stringResource(R.string.current_position), enabled = !locator.busy, onTap = locator::start, icon = if (locator.busy) DotsIcon else LocateIcon)
            }
        }
        Action(
            stringResource(R.string.use_position),
            Modifier.padding(20.dp).fillMaxWidth(),
            StatusFill[Status.MOSQUE],
        ) { pick(view.position) }
    }
}

/** A small map that does not move, to recognize a saved position. */
@Composable
fun MapPreview(position: Position, modifier: Modifier) =
    MapArea(remember(position) { MapView(position, CLOSE_ZOOM - 1) }, modifier) { }

@Composable
private fun MapArea(view: MapView, modifier: Modifier, content: @Composable BoxScope.(offline: Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tiles = remember { Tiles(context.applicationContext, scope) }
    val side = with(LocalDensity.current) { TILE_SIDE.toPx() }
    var size by remember { mutableStateOf(Size.Zero) }
    LaunchedEffect(view, side) { snapshotFlow { view.visible(size, side) }.collect(tiles::want) }

    Box(modifier.clipToBounds().background(Color(0xFFE6E4E0)).onSizeChanged { size = it.toSize() }) {
        Canvas(Modifier.fillMaxSize()) { for (tile in view.visible(this.size, side)) draw(tile, tiles, view, side) }
        Canvas(Modifier.align(Alignment.Center).offset(y = (-20).dp).size(40.dp), MapPinIcon)
        val links = LocalUriHandler.current
        Label(
            "\u200E© OpenStreetMap",
            12.sp,
            Modifier.align(Alignment.BottomStart).tappable { links.openUri(COPYRIGHT) }
                .background(Color(0xCCFFFFFF)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color(0xFF223047),
        )
        content(tiles.offline)
    }
}

private fun Modifier.dragging(view: MapView, scope: CoroutineScope): Modifier = this
    .pointerInput(view) {
        val side = TILE_SIDE.toPx()
        detectTransformGestures { centroid, pan, zoom, _ ->
            view.drag(centroid - Offset(size.width / 2f, size.height / 2f), pan, log2(zoom.toDouble()), side)
        }
    }
    .pointerInput(view) {
        val side = TILE_SIDE.toPx()
        detectTapGestures(onDoubleTap = { place ->
            scope.launch {
                var done = 0f
                animate(0f, 1f, animationSpec = tween(220)) { value, _ ->
                    view.drag(place - Offset(size.width / 2f, size.height / 2f), Offset.Zero, (value - done).toDouble(), side)
                    done = value
                }
            }
        })
    }

/** What part of the world is on screen. [x] and [y] are its centre on the square web map, from 0 to 1. */
class MapView(position: Position, zoom: Double) {
    private var x by mutableDoubleStateOf(0.0)
    private var y by mutableDoubleStateOf(0.0)
    private var zoom by mutableDoubleStateOf(0.0)

    init {
        show(position, zoom)
    }

    val position: Position get() = Position(Math.toDegrees(atan(sinh(PI * (1 - 2 * y)))), x * 360 - 180)

    fun show(position: Position, zoom: Double) {
        x = (position.lng + 180) / 360
        y = (1 - asinh(tan(Math.toRadians(position.lat))) / PI) / 2
        this.zoom = zoom
    }

    /** Keeps the place under the fingers there. [about] is their middle, from the centre of the screen. */
    fun drag(about: Offset, pan: Offset, zoomBy: Double, side: Float) {
        val before = side * 2.0.pow(zoom)
        zoom = (zoom + zoomBy).coerceIn(4.0, MAX_TILE_ZOOM + 1.5)
        val after = side * 2.0.pow(zoom)
        x = (x + (about.x - pan.x) / before - about.x / after).coerceIn(0.0, 1.0)
        y = (y + (about.y - pan.y) / before - about.y / after).coerceIn(0.0, 1.0)
    }

    private val tileZoom get() = zoom.roundToInt().coerceAtMost(MAX_TILE_ZOOM)

    private fun sideOnScreen(side: Float) = side * 2.0.pow(zoom - tileZoom)

    /** The tiles on screen, the middle ones first. */
    fun visible(size: Size, side: Float): List<Tile> {
        if (size.isEmpty()) return emptyList()
        val z = tileZoom
        val count = 1 shl z
        val shown = sideOnScreen(side)
        fun range(middle: Double, length: Float) =
            floor(middle * count - length / 2 / shown).toInt().coerceAtLeast(0)..floor(middle * count + length / 2 / shown).toInt().coerceAtMost(count - 1)
        return range(y, size.height).flatMap { row -> range(x, size.width).map { Tile(z, it, row) } }
            .sortedBy { hypot(it.x + 0.5 - x * count, it.y + 0.5 - y * count) }
    }

    /** Where [tile] goes on a screen of [size]. */
    fun place(tile: Tile, size: Size, side: Float): Pair<IntOffset, IntSize> {
        val count = 1 shl tile.z
        val shown = sideOnScreen(side)
        fun edge(index: Int, middle: Double, length: Float) = ((index - middle * count) * shown + length / 2).roundToInt()
        val left = edge(tile.x, x, size.width)
        val top = edge(tile.y, y, size.height)
        // Both edges are rounded the same way as the neighbours', so no gap shows between tiles.
        return IntOffset(left, top) to IntSize(edge(tile.x + 1, x, size.width) - left, edge(tile.y + 1, y, size.height) - top)
    }
}

data class Tile(val z: Int, val x: Int, val y: Int)

private fun DrawScope.draw(tile: Tile, tiles: Tiles, view: MapView, side: Float) {
    val (offset, size) = view.place(tile, this.size, side)
    // Until a tile arrives, the part of a wider one that is already there stands in for it.
    for (up in 0..4) {
        val image = tiles.images[Tile(tile.z - up, tile.x shr up, tile.y shr up)] ?: continue
        val part = image.width shr up
        val mask = (1 shl up) - 1
        drawImage(image, IntOffset((tile.x and mask) * part, (tile.y and mask) * part), IntSize(part, part), offset, size)
        return
    }
}

/** Loads the tiles on screen, and only those. */
private class Tiles(context: Context, private val scope: CoroutineScope) {
    val images = mutableStateMapOf<Tile, ImageBitmap>()
    var offline by mutableStateOf(false)
        private set

    private val jobs = HashMap<Tile, Job>()
    private val network = Dispatchers.IO.limitedParallelism(4)

    /** Follows the expiry dates given by the server, and asks again only for what changed. */
    private val cache by lazy {
        HttpResponseCache.getInstalled() ?: try {
            HttpResponseCache.install(File(context.cacheDir, "map"), CACHE_BYTES)
        } catch (_: IOException) {
            null
        }
    }

    fun want(tiles: List<Tile>) {
        val wanted = tiles.toSet()
        jobs.entries.removeAll { (tile, job) -> (tile !in wanted).also { if (it) job.cancel() } }
        for (tile in tiles) if (tile !in images && tile !in jobs) jobs[tile] = scope.launch {
            while (true) {
                try {
                    withContext(network) { fetch(tile) }?.let { images[tile] = it }
                    offline = false
                    break
                } catch (_: IOException) {
                    offline = true
                    delay(RETRY_MILLIS)
                }
            }
        }
        if (images.size > TILES_IN_MEMORY) images.keys.filter { it !in wanted }.take(images.size - TILES_IN_MEMORY).forEach(images::remove)
    }

    /** Null when the server has no such tile or refuses; throws when it can't be reached. */
    private fun fetch(tile: Tile): ImageBitmap? {
        cache
        val connection = URL("$tileServer/${tile.z}/${tile.x}/${tile.y}.png").openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
        return connection.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }
}
