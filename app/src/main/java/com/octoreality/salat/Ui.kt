package com.octoreality.salat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color.White
val InkSoft = Color(0xC7FFFFFF)
val InkFaint = Color(0x73FFFFFF)

/** Translucent grey that stays visible on a night sky and still carries white text on a bright one. */
val Glass = Color(0x9E465063)
val Panel = Color(0xFF17243A)
val PanelRaised = Color(0xFF24334D)

/** Deep shades that carry white text, used on the salat buttons and the widget. */
val StatusFill = arrayOf(Glass, Color(0xF080601B), Color(0xF01D6A84), Color(0xF01F7340))

/** Brighter shades for marks without text on them, kept apart for color-blind readers. */
val StatusMark = arrayOf(Color(0xFF55637D), Color(0xFFC99A3C), Color(0xFF2F97B8), Color(0xFF2E8B4A))

val Messiri = FontFamily(Font(R.font.el_messiri))

@Composable
fun Label(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Ink,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
) = BasicText(
    text = text,
    modifier = modifier,
    style = TextStyle(color = color, fontSize = size, fontFamily = Messiri, textAlign = align),
    overflow = TextOverflow.Ellipsis,
    maxLines = maxLines,
)

/** A tap target that answers by sinking slightly, without ripple. */
fun Modifier.tappable(
    enabled: Boolean = true,
    label: String? = null,
    role: Role = Role.Button,
    onTap: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.965f else 1f, tween(90), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interaction, indication = null, enabled = enabled, onClickLabel = label, role = role, onClick = onTap)
}

@Composable
fun IconButton(
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onTap: () -> Unit,
    icon: DrawScope.() -> Unit,
) =
    Box(
        modifier
            .size(48.dp)
            .tappable(enabled, onTap = onTap)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Canvas(Modifier.size(22.dp), icon) }

private fun DrawScope.line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
    Ink,
    Offset(x1 * size.width, y1 * size.height),
    Offset(x2 * size.width, y2 * size.height),
    1.8.dp.toPx(),
    StrokeCap.Round,
)

val BarsIcon: DrawScope.() -> Unit = {
    line(.15f, .9f, .15f, .6f)
    line(.5f, .9f, .5f, .12f)
    line(.85f, .9f, .85f, .38f)
}

val SlidersIcon: DrawScope.() -> Unit = {
    val knob = 0.11f * size.width
    val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    line(.05f, .28f, .56f, .28f)
    line(.82f, .28f, .95f, .28f)
    drawCircle(Ink, knob, Offset(.69f * size.width, .28f * size.height), style = stroke)
    line(.95f, .72f, .44f, .72f)
    line(.18f, .72f, .05f, .72f)
    drawCircle(Ink, knob, Offset(.31f * size.width, .72f * size.height), style = stroke)
}

/** Points to the right: back, and earlier, in a right-to-left screen. */
val RightIcon: DrawScope.() -> Unit = {
    line(.36f, .14f, .7f, .5f)
    line(.7f, .5f, .36f, .86f)
}

/** Points to the left: later, in a right-to-left screen. */
val LeftIcon: DrawScope.() -> Unit = {
    line(.64f, .14f, .3f, .5f)
    line(.3f, .5f, .64f, .86f)
}

val DownIcon: DrawScope.() -> Unit = {
    line(.14f, .34f, .5f, .7f)
    line(.5f, .7f, .86f, .34f)
}

val PlusIcon: DrawScope.() -> Unit = {
    line(.5f, .15f, .5f, .85f)
    line(.15f, .5f, .85f, .5f)
}

fun DrawScope.tick(color: Color) {
    val path = Path().apply {
        moveTo(size.width * .29f, size.height * .52f)
        lineTo(size.width * .44f, size.height * .67f)
        lineTo(size.width * .72f, size.height * .36f)
    }
    drawPath(path, color, style = Stroke(size.width * .092f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A panel that rises from the bottom over a dimmed screen. */
@Composable
fun Sheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(visible, onDismiss)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x8C060B16))
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            )
        }
        AnimatedVisibility(
            visible,
            Modifier.statusBarsPadding().padding(top = 24.dp),
            enter = slideInVertically(tween(240)) { it },
            exit = slideOutVertically(tween(180)) { it },
        ) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Panel)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                content = content,
            )
        }
    }
}

/** The one filled button style, for the main action of a sheet. */
@Composable
fun Action(text: String, modifier: Modifier = Modifier, fill: Color = PanelRaised, enabled: Boolean = true, onTap: () -> Unit) =
    Box(
        modifier
            .tappable(enabled, onTap = onTap)
            .clip(RoundedCornerShape(16.dp))
            .background(fill)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Label(text, 17.sp, color = if (enabled) Ink else InkFaint) }
