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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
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
val StatusFill = arrayOf(Glass, Color(0xF08A3A34), Color(0xF080601B), Color(0xF01D6A84), Color(0xF01F7340))

/** Brighter shades for marks without text on them, kept apart for color-blind readers. */
val StatusMark = arrayOf(Color(0xFF55637D), Color(0xFFD9503F), Color(0xFFC99A3C), Color(0xFF2F97B8), Color(0xFF2E8B4A))

private const val FIELD_LENGTH = 40
private val DeleteFill = Color(0xFF7A2F35)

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

private fun DrawScope.pin(): Path = Path().apply {
    // A drop whose point is the bottom of the icon.
    moveTo(size.width * .5f, size.height)
    cubicTo(size.width * .5f, size.height, size.width * .14f, size.height * .64f, size.width * .14f, size.height * .38f)
    cubicTo(size.width * .14f, size.height * .17f, size.width * .3f, size.height * .02f, size.width * .5f, size.height * .02f)
    cubicTo(size.width * .7f, size.height * .02f, size.width * .86f, size.height * .17f, size.width * .86f, size.height * .38f)
    cubicTo(size.width * .86f, size.height * .64f, size.width * .5f, size.height, size.width * .5f, size.height)
    close()
}

/** A place still to pick. */
val PinIcon: DrawScope.() -> Unit = {
    drawPath(pin(), Ink, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round))
    drawCircle(Ink, size.width * .11f, Offset(size.width * .5f, size.height * .38f), style = Stroke(1.8.dp.toPx()))
}

/** A place that is picked. */
val PinnedIcon: DrawScope.() -> Unit = {
    val hole = Path().apply { addOval(Rect(Offset(size.width * .5f, size.height * .38f), size.width * .14f)) }
    drawPath(Path.combine(PathOperation.Difference, pin(), hole), Ink)
}

/** The pin in the middle of the map. */
val MapPinIcon: DrawScope.() -> Unit = {
    drawPath(pin(), Color(0xFF1F7340))
    drawPath(pin(), Ink, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
    drawCircle(Ink, size.width * .13f, Offset(size.width * .5f, size.height * .38f))
}

/** Where the phone is. */
val LocateIcon: DrawScope.() -> Unit = {
    drawCircle(Ink, size.width * .3f, style = Stroke(1.8.dp.toPx()))
    drawCircle(Ink, size.width * .1f)
    line(.5f, .02f, .5f, .2f)
    line(.5f, .8f, .5f, .98f)
    line(.02f, .5f, .2f, .5f)
    line(.8f, .5f, .98f, .5f)
}

val DotsIcon: DrawScope.() -> Unit = {
    repeat(3) { drawCircle(Ink, 1.8.dp.toPx(), center.copy(x = size.width * (.14f + .36f * it))) }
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

@Composable
fun TopBar(title: String, back: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 24.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(stringResource(R.string.back), onTap = back, icon = RightIcon)
        Label(title, 26.sp, Modifier.padding(start = 4.dp))
    }

@Composable
fun Card(content: @Composable () -> Unit) =
    Column(Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(24.dp)).background(Glass).padding(vertical = 4.dp)) { content() }

@Composable
fun AddRow(name: String, modifier: Modifier, onTap: () -> Unit) = Row(
    Modifier.fillMaxWidth().tappable(onTap = onTap).then(modifier).padding(vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Canvas(Modifier.padding(horizontal = 1.dp).size(18.dp), PlusIcon)
    Label(name, 18.sp, Modifier.padding(start = 14.dp))
}

/** The ring of a choice among several. */
@Composable
fun Radio(selected: Boolean) = Canvas(Modifier.size(20.dp)) {
    val stroke = 1.8.dp.toPx()
    drawCircle(if (selected) Ink else InkFaint, (size.minDimension - stroke) / 2, style = Stroke(stroke))
    if (selected) drawCircle(Ink, size.minDimension * .25f)
}

/** One line of text to fill in. */
@Composable
fun Field(state: TextFieldState, modifier: Modifier, onDone: () -> Unit) = BasicTextField(
    state = state,
    inputTransformation = InputTransformation.maxLengthTrim(FIELD_LENGTH),
    modifier = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(PanelRaised)
        .padding(horizontal = 18.dp, vertical = 14.dp),
    lineLimits = TextFieldLineLimits.SingleLine,
    textStyle = TextStyle(color = Ink, fontSize = 20.sp, fontFamily = Messiri),
    cursorBrush = SolidColor(Ink),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    onKeyboardAction = { onDone() },
)

/** Takes the place of an editor in its sheet. */
@Composable
fun ConfirmDelete(name: String, detail: String, cancel: () -> Unit, delete: () -> Unit) {
    Label(stringResource(R.string.delete_question, name), 21.sp)
    Label(detail, 16.sp, Modifier.padding(top = 6.dp, bottom = 20.dp), color = InkSoft, maxLines = 2)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action(stringResource(R.string.delete), Modifier.weight(1f), DeleteFill, onTap = delete)
        Action(stringResource(R.string.cancel), Modifier.weight(1f), onTap = cancel)
    }
}
