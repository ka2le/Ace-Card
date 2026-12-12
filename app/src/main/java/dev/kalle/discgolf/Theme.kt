package dev.kalle.discgolf

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.delay
import kotlin.math.*

/*
 * Ace Card, second pass: the scorecard and the disc.
 *
 * A near-white page in near-black ink. Soft panels hold things together (borrowed from
 * CloudBreak's cards and ReadWings' pill controls); pastel appears only where it means something:
 * the hole's band, a player's tint, and the colour of a score. The yellow flying disc from the
 * launcher icon marks the throw: the primary action ends in it, the current hole is a disc on the
 * ruler, and the add buttons are discs.
 */
val Ink = Color(0xFF141713)
val Paper = Color(0xFFFCFBF8)
/** Soft card surface on the page, like CloudBreak's panels in daylight. */
val Panel = Color(0xFFF1EFE9)
val Plate = Color(0xFFFFFFFF)
val Quiet = Color(0xFF5C6159)
val Line = Ink.copy(alpha = .10f)
val Hairline = Ink.copy(alpha = .24f)
val CourseEditHighlight = Color(0xFFEDD59B)
val Danger = Color(0xFFB3473D)
/** CloudBreak's disc, exactly: yellow top and dome, orange underside. */
val DiscTop = Color(0xFFF7B500)
val DiscRim = Color(0xFFF2841C)

/** Muted forest tones; neighbours always differ in hue so consecutive holes look unlike. */
val HoleColors = listOf(0xFFC9D8C5, 0xFFE3D3BC, 0xFFC4D3DC, 0xFFD9C6C0, 0xFFCFD6B8, 0xFFD2CADC,
    0xFFE2DAB0, 0xFFBFD3CF, 0xFFDCCAB5, 0xFFC8CFDA, 0xFFD6D9C2, 0xFFE0C9C4, 0xFFC2D5C2,
    0xFFD8D0BE, 0xFFC6D6E0, 0xFFDDD2C9, 0xFFCBD3BE, 0xFFD3CDD8).map(::Color)
fun holeColor(index: Int) = HoleColors[index.mod(HoleColors.size)]
/** Pale tints that tell players apart (avatars, the scorecard's name column, the icon's rows). */
val PlayerTints = listOf(0xFFDCE7EF, 0xFFF1E6D3, 0xFFDDE9D9, 0xFFF1DEDA, 0xFFE7E1EF, 0xFFEAE7D1).map(::Color)
fun playerTint(index: Int) = PlayerTints[index.mod(PlayerTints.size)]

/**
 * Every score has a colour as well as its scorecard mark, so an entry reads at a glance:
 * ace blue, eagle mint, birdie green, par a slight grey, bogey red, double purple, triple+ brown.
 */
enum class Result(private val english: String, val color: Color) {
    Ace("Ace", Color(0xFFC2DAF4)), Eagle("Eagle", Color(0xFFA9DDCB)), Birdie("Birdie", Color(0xFFCDE8C2)),
    Par("Par", Color(0xFFE8E7E2)), Bogey("Bogey", Color(0xFFF5CDC8)), Double("Double", Color(0xFFDDCFEF)),
    Triple("Triple+", Color(0xFFE2CFBA));

    val label: String get() = when (this) {
        Double -> uiText(english, "Dubbel")
        Triple -> uiText(english, "Trippel+")
        else -> english
    }
}
fun result(score: Int, par: Int): Result {
    val d = score - par
    return when {
        score == 1 && par > 1 -> Result.Ace
        d <= -2 -> Result.Eagle
        d == -1 -> Result.Birdie
        d == 0 -> Result.Par
        d == 1 -> Result.Bogey
        d == 2 -> Result.Double
        else -> Result.Triple
    }
}
fun scoreColor(score: Int, par: Int) = result(score, par).color

val Barlow = FontFamily(Font(R.font.barlow_regular, FontWeight.Normal), Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_bold, FontWeight.Bold))
val Condensed = FontFamily(Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold), Font(R.font.barlow_condensed_bold, FontWeight.Bold))
private val HoleFigures = FontFamily(Font(R.font.barlow_condensed_extralight, FontWeight.ExtraLight))
/** Every figure: condensed, tabular, so scores don't jump sideways as they change. */
val Figures = TextStyle(fontFamily = Condensed, fontFeatureSettings = "tnum")

/** Controls: buttons, keys, fields, menus. */
val Soft = RoundedCornerShape(14.dp)
/** Panels and cards. */
val Card = RoundedCornerShape(22.dp)
val Pill = RoundedCornerShape(50)
/** Kept for older call sites: the control shape. */
val Square = Soft

@Composable fun DiscTheme(content: @Composable () -> Unit) {
    val t = Typography()
    fun TextStyle.b() = copy(fontFamily = Barlow)
    val type = Typography(displayLarge = t.displayLarge.b(), displayMedium = t.displayMedium.b(), displaySmall = t.displaySmall.b(),
        headlineLarge = t.headlineLarge.b(), headlineMedium = t.headlineMedium.b(), headlineSmall = t.headlineSmall.b(),
        titleLarge = t.titleLarge.b(), titleMedium = t.titleMedium.b(), titleSmall = t.titleSmall.b(),
        bodyLarge = t.bodyLarge.b(), bodyMedium = t.bodyMedium.b(), bodySmall = t.bodySmall.b(),
        labelLarge = t.labelLarge.b(), labelMedium = t.labelMedium.b(), labelSmall = t.labelSmall.b())
    MaterialTheme(colorScheme = lightColorScheme(primary = Ink, onPrimary = Color.White, surface = Paper, onSurface = Ink,
        background = Paper, onBackground = Ink, onSurfaceVariant = Quiet, secondaryContainer = Panel, outline = Hairline,
        surfaceContainer = Plate, surfaceContainerHigh = Plate, surfaceContainerHighest = Panel, error = Danger), typography = type) {
        CompositionLocalProvider(LocalContentColor provides Ink, LocalTextStyle provides TextStyle(fontFamily = Barlow), content = content)
    }
}
@Composable fun Rule(color: Color = Line) { HorizontalDivider(color = color, thickness = 1.dp) }
/** Small tracked capitals for the few fixed labels a scorecard prints: HOLE, PAR. */
@Composable fun Label(text: String, modifier: Modifier = Modifier, color: Color = Ink.copy(alpha = .72f)) {
    // Screen readers get the words in normal case rather than spelled-out capitals.
    Text(text.uppercase(), modifier.semantics { contentDescription = text }, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.8.sp, maxLines = 1)
}
/** A screen's title, large like ReadWings' "Books". */
@Composable fun PageTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = (-.3).sp)
}
fun Modifier.panel(color: Color = Panel) = this.clip(Card).background(color)

/**
 * The flying disc, drawn like the launcher's: a flat ellipse tilted along its line of flight,
 * an orange rim underneath and a low dome on top. [r] is half its width.
 */
fun DrawScope.drawDisc(center: Offset, r: Float, tilt: Float = -10.2f) {
    rotate(tilt, center) {
        drawOval(DiscRim, Offset(center.x - r, center.y - .18f * r), Size(2 * r, .44f * r))
        drawOval(DiscTop, Offset(center.x - r, center.y - .18f * r), Size(2 * r, .36f * r))
        drawArc(DiscTop, 180f, 180f, true, Offset(center.x - r, center.y - .26f * r), Size(2 * r, .52f * r))
    }
}
/** The disc on its own, with optional speed lines trailing behind it. */
@Composable fun FlyingDisc(modifier: Modifier = Modifier, trail: Color? = null) {
    Canvas(modifier.size(36.dp, 16.dp)) {
        val r = if (trail != null) size.width * .3f else size.width / 2f
        val c = Offset(size.width - r, size.height / 2f)
        if (trail != null) {
            // Short streaks along the same heading as the disc.
            val a = Math.toRadians(-10.2).toFloat()
            listOf(-.16f to .9f, .14f to .62f).forEach { (dy, len) ->
                val end = Offset(c.x - r * 1.18f, c.y + dy * size.height + r * .12f)
                val start = Offset(end.x - len * size.width * .42f * cos(a), end.y - len * size.width * .42f * sin(a))
                drawLine(trail, start, end, 1.6.dp.toPx(), StrokeCap.Round)
            }
        }
        drawDisc(c, r)
    }
}

/**
 * A small round button that is a disc seen from above: yellow flight plate, its orange rim
 * showing underneath, and an ink glyph. Used for adding things.
 */
@Composable fun DiscButton(mark: Mark, label: String, modifier: Modifier = Modifier, size: Dp = 52.dp, action: () -> Unit) {
    Box(modifier.size(size).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = action)
        .semantics { contentDescription = label }.drawBehind {
            val r = this.size.minDimension / 2f
            drawCircle(DiscRim, r * .92f, Offset(r, r + r * .08f))
            drawCircle(DiscTop, r * .92f, Offset(r, r - r * .02f))
            drawCircle(Ink.copy(alpha = .10f), r * .6f, Offset(r, r - r * .02f), style = Stroke(1.dp.toPx()))
        }, contentAlignment = Alignment.Center) {
        Glyph(mark, Ink, Modifier.size(22.dp))
    }
}

/** The disc-with-a-glyph as a plain icon, for menu rows that add something. */
@Composable fun DiscIcon(mark: Mark, size: Dp = 32.dp) {
    Box(Modifier.size(size).drawBehind {
        val r = this.size.minDimension / 2f
        drawCircle(DiscRim, r * .92f, Offset(r, r + r * .08f))
        drawCircle(DiscTop, r * .92f, Offset(r, r - r * .02f))
    }, contentAlignment = Alignment.Center) { Glyph(mark, Ink, Modifier.size(size * .5f)) }
}

/**
 * The primary action: an ink bar. With [disc], the bar ends in the flying disc, like the tear
 * through the launcher's scorecard.
 */
@Composable fun Action(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, mark: Mark? = null, trailing: String? = null,
    disc: Boolean = false, containerColor: Color = Ink, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(16.dp), compact: Boolean = false, action: () -> Unit) {
    val content = if (enabled) Color.White else Ink.copy(alpha = .45f)
    Button(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 64.dp), shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = Color.White,
            disabledContainerColor = Ink.copy(alpha = .08f), disabledContentColor = Ink.copy(alpha = .45f)),
        contentPadding = PaddingValues(start = 22.dp, end = if (disc) 14.dp else 22.dp, top = 14.dp, bottom = 14.dp)) {
        if (mark == null && trailing == null && !disc) Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        else {
            // Full-width bars push the disc to the far end; a compact button keeps it beside the label.
            Text(label, if (compact) Modifier.padding(end = 10.dp) else Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) Text(trailing, Modifier.padding(end = 12.dp), color = content.copy(alpha = .7f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, style = Figures)
            if (disc && enabled) FlyingDisc(Modifier.size(52.dp, 22.dp), trail = Color.White.copy(alpha = .35f))
            else if (mark != null) Glyph(mark, content, Modifier.size(24.dp))
        }
    }
}
/** Secondary action: the same shape, drawn as an outline. */
@Composable fun OutlineAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    OutlinedButton(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, if (enabled) Ink else Hairline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}
@Composable fun QuietAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Ink, action: () -> Unit) {
    TextButton(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = Soft,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}
@Composable fun Field(value: String, change: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    size: Int = 18, singleLine: Boolean = true, options: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    actions: KeyboardActions = KeyboardActions.Default, underline: Boolean = true) {
    BasicTextField(value, change, modifier.heightIn(min = 48.dp).semantics { contentDescription = placeholder },
        singleLine = singleLine, textStyle = TextStyle(color = Ink, fontFamily = Barlow, fontSize = size.sp, fontWeight = if (size >= 24) FontWeight.Bold else FontWeight.Normal),
        keyboardOptions = options, keyboardActions = actions, cursorBrush = SolidColor(Ink), decorationBox = { inner ->
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    if (value.isEmpty()) Text(placeholder, color = Quiet.copy(alpha = .8f), fontSize = size.sp, fontWeight = if (size >= 24) FontWeight.Bold else FontWeight.Normal)
                    inner()
                }
                if (underline) Rule(Hairline)
            }
        })
}

/**
 * The app's own line glyphs. SETTINGS is two slider rails whose knobs are discs; NEXT is a flight path;
 * MORE is a stack of discs; BASKET is a basket; PIN is a location target; GRID is a scorecard.
 */
enum class Mark { Back, Next, Settings, More, Chevron, Close, Pin, Basket, Disc, Plus, Minus, Grid, Handle, Trash, Check, Pen, Star, StarFilled }

@Composable fun Glyph(mark: Mark, color: Color = Ink, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) { drawGlyph(mark, color) }
}
private fun DrawScope.drawGlyph(mark: Mark, color: Color) {
    val u = size.width / 24f
    val w = 1.8f * u
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x: Float, y: Float, xx: Float, yy: Float, width: Float = w) = drawLine(color, p(x, y), p(xx, yy), width, StrokeCap.Round)
    fun stroke(width: Float = w, block: Path.() -> Unit) = drawPath(Path().apply(block), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    fun fill(block: Path.() -> Unit) = drawPath(Path().apply(block), color)
    fun arrowHead(tipX: Float, tipY: Float, fromX: Float, fromY: Float) {
        val a = atan2(fromY - tipY, fromX - tipX)
        for (turn in listOf(-0.65f, 0.65f)) line(tipX, tipY, tipX + cos(a + turn) * 4.6f, tipY + sin(a + turn) * 4.6f)
    }
    when (mark) {
        Mark.Star, Mark.StarFilled -> {
            val star = Path().apply {
                repeat(10) { i ->
                    val angle = -Math.PI / 2 + i * Math.PI / 5
                    val radius = if (i % 2 == 0) 9f else 4.2f
                    val x = (12f + cos(angle).toFloat() * radius) * u
                    val y = (12f + sin(angle).toFloat() * radius) * u
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }; close()
            }
            if (mark == Mark.StarFilled) drawPath(star, color) else drawPath(star, color, style = Stroke(w, join = StrokeJoin.Round))
        }
        Mark.Back -> { line(14.5f, 5.5f, 8f, 12f, 2f*u); line(8f, 12f, 14.5f, 18.5f, 2f*u) }
        Mark.Next -> { stroke { moveTo(3.5f*u, 17.5f*u); quadraticTo(8f*u, 7.5f*u, 20f*u, 10.5f*u) }; arrowHead(20f, 10.5f, 12f, 8.4f) }
        Mark.Chevron -> { line(7f, 9.5f, 12f, 14.5f, 2f*u); line(12f, 14.5f, 17f, 9.5f, 2f*u) }
        Mark.Close -> { line(6.5f, 6.5f, 17.5f, 17.5f, 2f*u); line(17.5f, 6.5f, 6.5f, 17.5f, 2f*u) }
        Mark.Plus -> { line(12f, 5f, 12f, 19f, 2.2f*u); line(5f, 12f, 19f, 12f, 2.2f*u) }
        Mark.Minus -> line(5f, 12f, 19f, 12f, 2.2f*u)
        Mark.More -> listOf(6.5f, 12f, 17.5f).forEach { y -> drawOval(color, p(8.6f, y - 1.4f), Size(6.8f*u, 2.8f*u)) }
        Mark.Settings -> {
            line(3f, 8f, 12.4f, 8f); line(17.6f, 8f, 21f, 8f); drawCircle(color, 2.6f*u, p(15f, 8f), style = Stroke(w))
            line(3f, 16f, 6.4f, 16f); line(11.6f, 16f, 21f, 16f); drawCircle(color, 2.6f*u, p(9f, 16f), style = Stroke(w))
        }
        Mark.Pin -> {
            drawCircle(color, 7f*u, p(12f, 12f), style = Stroke(w)); drawCircle(color, 2.2f*u, p(12f, 12f))
            line(12f, 1.5f, 12f, 4f); line(12f, 20f, 12f, 22.5f); line(1.5f, 12f, 4f, 12f); line(20f, 12f, 22.5f, 12f)
        }
        Mark.Basket -> {
            line(5.5f, 4f, 18.5f, 4f, 1.8f*u)
            line(12f, 4f, 12f, 20f, 1.6f*u)
            listOf(7f, 9.5f, 14.5f, 17f).forEach { x -> line(x, 5.2f, 12f + (x - 12f) * .35f, 10.5f, 1.1f*u) }
            fill { moveTo(4.5f*u, 11f*u); lineTo(19.5f*u, 11f*u); lineTo(17f*u, 15f*u); lineTo(7f*u, 15f*u); close() }
            line(8f, 20.5f, 16f, 20.5f, 1.8f*u)
        }
        Mark.Disc -> {
            drawOval(color, p(2.5f, 8f), Size(19f*u, 8f*u), style = Stroke(w))
            drawOval(color, p(7f, 10f), Size(10f*u, 3.4f*u), style = Stroke(1.1f*u))
        }
        Mark.Grid -> {
            drawRoundRect(color, p(3.5f, 5f), Size(17f*u, 14f*u), androidx.compose.ui.geometry.CornerRadius(2.5f*u), style = Stroke(w))
            line(3.5f, 9.6f, 20.5f, 9.6f); line(9.2f, 5f, 9.2f, 19f); line(14.8f, 5f, 14.8f, 19f)
        }
        Mark.Handle -> listOf(8f, 12f, 16f).forEach { y -> line(6f, y, 18f, y, 1.6f*u) }
        Mark.Trash -> {
            line(4.5f, 6.5f, 19.5f, 6.5f); line(9.5f, 6.5f, 10f, 4f); line(10f, 4f, 14f, 4f); line(14f, 4f, 14.5f, 6.5f)
            stroke { moveTo(6.5f*u, 6.5f*u); lineTo(7.6f*u, 20f*u); lineTo(16.4f*u, 20f*u); lineTo(17.5f*u, 6.5f*u) }
            line(10.3f, 10f, 10.5f, 16.5f, 1.4f*u); line(13.7f, 10f, 13.5f, 16.5f, 1.4f*u)
        }
        Mark.Check -> { line(5f, 12.5f, 10f, 17.5f, 2.2f*u); line(10f, 17.5f, 19f, 7f, 2.2f*u) }
        Mark.Pen -> {
            stroke { moveTo(15.5f*u, 4.5f*u); lineTo(19.5f*u, 8.5f*u); lineTo(9f*u, 19f*u); lineTo(4.5f*u, 19.5f*u); lineTo(5f*u, 15f*u); close() }
            line(13.2f, 6.8f, 17.2f, 10.8f, 1.4f*u)
        }
    }
}

/**
 * Icon button with on-demand help: a long press names the action without performing it.
 * [tile] gives it a soft square background (CloudBreak's settings tile).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Tool(mark: Mark, label: String, modifier: Modifier = Modifier, tint: Color = Ink, outlined: Boolean = false, tile: Color? = null, action: () -> Unit) {
    var help by remember { mutableStateOf(false) }
    LaunchedEffect(help) { if (help) { delay(1800); help = false } }
    val background = tile ?: if (outlined) Panel else null
    val shape = if (background != null) Soft else CircleShape
    Box(modifier.size(48.dp).clip(shape).then(if (background != null) Modifier.background(background) else Modifier)
        .combinedClickable(onClickLabel = label, onLongClickLabel = uiText("Show name", "Visa namn"), onLongClick = { help = true }, onClick = action)
        .semantics { contentDescription = label; role = Role.Button }, contentAlignment = Alignment.Center) {
        Glyph(mark, tint)
        if (help) Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, -150), onDismissRequest = { help = false }) {
            Text(label, Modifier.background(Ink, Soft).padding(horizontal = 14.dp, vertical = 9.dp), color = Color.White, fontSize = 16.sp)
        }
    }
}

/**
 * Pill segments (CloudBreak's Forecast | Radar, ReadWings' Day | Night). The chosen segment is a
 * white plate marked with a small disc.
 */
@Composable fun <T> Segments(options: List<T>, selected: T, modifier: Modifier = Modifier, height: Dp = 52.dp,
    label: (T) -> String, description: (T) -> String = label, role: Role = Role.Tab, choose: (T) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(Panel).padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val on = option == selected
            Row(Modifier.weight(1f).height(height)
                .then(if (on) Modifier.shadow(1.dp, RoundedCornerShape(14.dp)).background(Plate, RoundedCornerShape(14.dp)) else Modifier)
                .clip(RoundedCornerShape(14.dp))
                .selectable(on, role = role, onClick = { choose(option) })
                .semantics { contentDescription = description(option) },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (on) FlyingDisc(Modifier.padding(end = 7.dp).size(16.dp, 8.dp))
                Text(label(option), color = if (on) Ink else Quiet, fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** A single square key, used where one value has its own row (pars in the course editor). */
@Composable fun StepKey(symbol: String, description: String, enabled: Boolean = true, size: Dp = 56.dp, action: () -> Unit) {
    Box(Modifier.size(size).clip(Soft).background(Plate).border(1.dp, if (enabled) Hairline else Line, Soft)
        .clickable(enabled = enabled, onClickLabel = description, role = Role.Button, onClick = action).semantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        Glyph(if (symbol == "+") Mark.Plus else Mark.Minus, if (enabled) Ink else Ink.copy(alpha = .22f), Modifier.size(22.dp))
    }
}
/**
 * minus | score | plus. The keys are white plates. The result colour fills the inside of the
 * score's mark and eases to the new colour as it changes; a par sits on a grey cell.
 */
@Composable fun Stepper(score: Int, par: Int, minus: String, plus: String, scoreLabel: String, modifier: Modifier = Modifier,
    height: Dp = 76.dp, keyWidth: Dp = 96.dp, fontSize: TextUnit = 46.sp, change: (Int) -> Unit) {
    val result = result(score, par)
    val cell by animateColorAsState(if (result == Result.Par) Result.Par.color else Plate, tween(220), label = "score cell")
    val inside by animateColorAsState(result.color, tween(220), label = "score colour")
    Row(modifier.height(height), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        StepperKey(-1, minus, score > 1, keyWidth, change)
        Box(Modifier.weight(1f).fillMaxHeight().clip(Soft).background(cell).border(1.dp, Line, Soft), contentAlignment = Alignment.Center) {
            ScoreMark(score, par, fontSize, height - 14.dp, Modifier.semantics { contentDescription = scoreLabel }, fill = inside)
        }
        StepperKey(1, plus, score < 30, keyWidth, change)
    }
}
@Composable private fun StepperKey(sign: Int, label: String, enabled: Boolean, width: Dp, change: (Int) -> Unit) {
    Box(Modifier.width(width).fillMaxHeight().clip(Soft).background(Plate).border(1.dp, Line, Soft)
        .clickable(enabled = enabled, onClickLabel = label, role = Role.Button) { change(sign) }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Glyph(if (sign > 0) Mark.Plus else Mark.Minus, if (enabled) Ink else Ink.copy(alpha = .2f), Modifier.size(24.dp))
    }
}

/**
 * The score as a scorecard writes it: one ring for a birdie, two for an eagle or better,
 * one box for a bogey, two for a double bogey or worse. With [fill], the result colour fills the
 * inside of the mark; a par has no mark, so its colour is the caller's cell.
 */
@Composable fun ScoreMark(score: Int, par: Int, fontSize: TextUnit, box: Dp, modifier: Modifier = Modifier, color: Color = Ink, fill: Color? = null) {
    val d = score - par
    Box(modifier.size(box).drawBehind {
        val s = (box.toPx() / 32f).coerceIn(1.2f.dp.toPx(), 2.dp.toPx())
        val gap = s * 1.8f
        val outer = if (d <= -2 || d >= 2) 0f else gap * .6f
        fun ring(inset: Float) = drawCircle(color, size.minDimension / 2 - inset - s / 2, style = Stroke(s))
        fun square(inset: Float) = drawRect(color, Offset(inset + s / 2, inset + s / 2),
            Size(size.width - 2 * inset - s, size.height - 2 * inset - s), style = Stroke(s))
        if (fill != null && d != 0) {
            if (d < 0) drawCircle(fill, size.minDimension / 2 - outer - s / 2)
            else drawRect(fill, Offset(outer + s / 2, outer + s / 2), Size(size.width - 2 * outer - s, size.height - 2 * outer - s))
        }
        when {
            d <= -2 -> { ring(0f); ring(gap + s) }
            d == -1 -> ring(gap * .6f)
            d == 1 -> square(gap * .6f)
            d >= 2 -> { square(0f); square(gap + s) }
        }
    }, contentAlignment = Alignment.Center) {
        Text("$score", color = color, fontSize = fontSize, fontWeight = FontWeight.Bold, style = Figures)
    }
}

/** The colour key, as small swatches: shown under the scorecard. */
@Composable fun ScoreLegend(modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Result.entries.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Swatches take the mark's shape: rings under par, boxes over, a grey chip for par.
                val shape = when (r) { Result.Par -> RoundedCornerShape(4.dp); Result.Ace, Result.Eagle, Result.Birdie -> CircleShape; else -> RoundedCornerShape(0.dp) }
                Box(Modifier.size(16.dp).clip(shape).background(r.color).then(if (r == Result.Par) Modifier else Modifier.border(1.2.dp, Ink, shape)))
                Text(r.label, Modifier.padding(start = 6.dp), fontSize = 14.sp, color = Quiet)
            }
        }
    }
}

/**
 * The header's line pattern: fine concentric rings spreading from beyond the right edge, like the
 * chain ring of a basket seen from above. Identical on every hole, so only the colour changes.
 */
@Composable fun Rings(modifier: Modifier = Modifier, color: Color = Ink) {
    Canvas(modifier.clipToBounds()) {
        val center = Offset(size.width + 36.dp.toPx(), size.height * .5f)
        val gap = 13.dp.toPx(); val line = 1.dp.toPx()
        val count = ((size.width + 36.dp.toPx() + size.height) / gap).toInt()
        for (k in 1..count) drawCircle(color.copy(alpha = if (k % 4 == 0) .13f else .065f), k * gap, center, style = Stroke(line))
    }
}

/** Condensed figures with the line box trimmed to the digits, so big numbers don't add empty height. */
fun tightFigures(lineHeight: TextUnit) = Figures.copy(lineHeight = lineHeight,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))

/** A square hairline checkbox with its label; the whole row is the target. */
@Composable fun CheckRow(label: String, checked: Boolean, modifier: Modifier = Modifier, change: (Boolean) -> Unit) {
    Row(modifier.heightIn(min = 48.dp).clip(Soft).clickable(role = Role.Checkbox, onClickLabel = label) { change(!checked) }
        .semantics(mergeDescendants = true) { stateDescription = if (checked) uiText("Checked", "Markerad") else uiText("Not checked", "Inte markerad") }.padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).border(1.5.dp, Ink, RoundedCornerShape(5.dp)).background(if (checked) Ink else Color.Transparent, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center) {
            if (checked) Glyph(Mark.Check, Color.White, Modifier.size(16.dp))
        }
        Text(label, Modifier.padding(start = 12.dp), fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * "This is me" as a small pill beside the name rather than a row of its own. Off: an outline that
 * says Me. On: ink, with the disc.
 */
@Composable fun MeChip(checked: Boolean, modifier: Modifier = Modifier, change: (Boolean) -> Unit) {
    Row(modifier.heightIn(min = 48.dp).clip(Pill).background(if (checked) Ink else Color.Transparent)
        .border(1.5.dp, if (checked) Ink else Hairline, Pill)
        .clickable(role = Role.Checkbox, onClickLabel = uiText("This is me", "Det här är jag")) { change(!checked) }
        .semantics(mergeDescendants = true) { contentDescription = uiText("This is me", "Det här är jag"); stateDescription = if (checked) uiText("Checked", "Markerad") else uiText("Not checked", "Inte markerad") }
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (checked) FlyingDisc(Modifier.padding(end = 8.dp).size(20.dp, 9.dp))
        Text(uiText("Me", "Jag"), color = if (checked) Color.White else Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

/** Initials on the player's tint; the player marked as me carries a small disc. */
@Composable fun Avatar(name: String, tint: Color, me: Boolean = false, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size)) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Text(initials(name), fontSize = (size.value * .38f).sp, fontWeight = FontWeight.Bold, style = Figures, color = Ink)
        }
        if (me) FlyingDisc(Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 2.dp).size(22.dp, 10.dp))
    }
}
fun initials(name: String): String {
    val words = name.trim().split(" ").filter { it.isNotBlank() }
    return when { words.isEmpty() -> "?"; words.size == 1 -> words[0].take(2); else -> "${words[0].first()}${words[1].first()}" }.uppercase()
}

/**
 * Thin hole numbers keep the ruler's rhythm. Longer pars stretch vertically, retaining the
 * same digit width. Long courses scroll rather than compressing two-digit holes into each other.
 */
@Composable fun HoleStrip(round: Round, modifier: Modifier = Modifier, go: ((Int) -> Unit)? = null) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cellWidth = (maxWidth / round.course.pars.size).coerceAtLeast(20.dp)
        val viewport = maxWidth
        LaunchedEffect(round.hole, cellWidth, viewport) {
            val left = with(density) { (cellWidth * round.hole).roundToPx() }
            val right = with(density) { (cellWidth * (round.hole + 1) - viewport).roundToPx() }
            if (left < scroll.value) scroll.animateScrollTo(left)
            else if (right > scroll.value) scroll.animateScrollTo(right)
        }
        Row(Modifier.horizontalScroll(scroll).height(48.dp)) {
            round.course.pars.forEachIndexed { i, par ->
                val current = i == round.hole
                val reachable = go != null && !current && round.canGoTo(i)
                Box(Modifier.width(cellWidth).fillMaxHeight()
                    .then(if (reachable) Modifier.clickable(role = Role.Button, onClickLabel = (if (AppLanguage.swedish) "Gå till hål ${i + 1}" else "Go to hole ${i + 1}")) { go?.invoke(i) } else Modifier)
                    .semantics(mergeDescendants = true) {
                        contentDescription = (if (AppLanguage.swedish) "Hål ${i + 1}, par $par" else "Hole ${i + 1}, par $par") + when { current -> uiText(", current", ", aktuellt"); i in round.recorded -> uiText(", recorded", ", registrerat"); else -> "" }
                        selected = current
                    }
                    .drawBehind {
                        if (current) {
                            drawDisc(Offset(size.width / 2, 7.dp.toPx()), 8.dp.toPx())
                        }
                    }, contentAlignment = Alignment.BottomCenter) {
                    Text("${i + 1}", Modifier.padding(bottom = 2.dp).graphicsLayer {
                        scaleY = 1f + (par.coerceIn(3, 5) - 3) * .4f
                        transformOrigin = TransformOrigin(.5f, 1f)
                    }, fontFamily = HoleFigures, fontWeight = FontWeight.ExtraLight,
                        fontSize = 18.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false,
                        color = if (current || i in round.recorded) Ink else Quiet)
                }
            }
        }
    }
}

/** A course's pars as ink ticks, taller for longer holes: its profile at a glance. */
@Composable fun ParProfile(pars: List<Int>, modifier: Modifier = Modifier, color: Color = Ink) {
    Canvas(modifier.fillMaxWidth().height(18.dp)) {
        val step = size.width / pars.size
        pars.forEachIndexed { i, par ->
            val x = step * (i + .5f)
            val len = size.height * (.3f + .7f * ((par.coerceIn(2, 6) - 2) / 4f))
            drawLine(color.copy(alpha = .5f), Offset(x, size.height), Offset(x, size.height - len), 1.6.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable fun Notice(message: String, actionLabel: String? = null, action: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().clip(Soft).background(Panel).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(message, color = Ink, fontSize = 16.sp)
        if (actionLabel != null) QuietAction(actionLabel, Modifier.offset(x = (-12).dp), action = action)
    }
}
@Composable fun PageHeader(title: String, back: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Tool(Mark.Back, uiText("Back", "Tillbaka"), action = back)
        Text(title, Modifier.weight(1f).padding(start = 4.dp, end = 12.dp), color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

/** A plain menu item at the app's size; [danger] items are red. */
@Composable fun MenuItem(text: String, danger: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text, fontSize = 18.sp, color = if (danger) Danger else Ink) }, onClick = onClick, trailingIcon = trailing,
        modifier = Modifier.heightIn(min = 52.dp))
}

/** Asks once before something that loses data; Undo follows anyway. */
@Composable fun Confirm(title: String, text: String, confirm: String, dismiss: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, shape = Card, containerColor = Plate,
        title = { Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = { Text(text, fontSize = 17.sp, color = Quiet, lineHeight = 24.sp) },
        confirmButton = { QuietAction(confirm, color = Danger, action = accept) },
        dismissButton = { QuietAction(uiText("Cancel", "Avbryt"), action = dismiss) })
}

/** Centred empty state: a disc in flight over a dashed path, and a line of text. */
@Composable fun EmptyState(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(top = 48.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(200.dp, 70.dp)) {
            val path = Path().apply { moveTo(8.dp.toPx(), size.height - 6.dp.toPx()); quadraticTo(size.width * .45f, -8.dp.toPx(), size.width - 40.dp.toPx(), size.height * .42f) }
            drawPath(path, Ink.copy(alpha = .35f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))))
            drawDisc(Offset(size.width - 22.dp.toPx(), size.height * .46f), 22.dp.toPx(), tilt = 8f)
        }
        Text(title, Modifier.padding(top = 18.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp), color = Quiet, fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
    }
}
