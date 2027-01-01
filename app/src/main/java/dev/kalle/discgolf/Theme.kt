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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LastBaseline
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.delay
import kotlin.math.*

/*
 * Ace Card, second pass: the scorecard and the disc.
 *
 * A near-white page in near-black ink. Soft panels hold things together (borrowed from
 * CloudBreak's cards and ReadWings' pill controls); pastel appears only where it means something:
 * the hole's band, a player's tint, and the colour of a score. A player's tint is their surface
 * wherever they appear: the Players list, the round and their scorecard row, like the rows of the
 * launcher's card. The yellow flying disc from that icon marks the throw: the primary action ends
 * in it, the current hole is a disc on the ruler, the add buttons are discs, and the open tab's
 * icon has one in it.
 *
 * Everything hangs on [Gutter]: titles, fields, cards and bars share the same two edges.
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
/** Light along the shoulder of the dome. */
private val DiscGlint = Color(0xFFFFDC78)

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
 * [difference] is the usual distance from par, which decides the mark shown in the colour key.
 */
enum class Result(private val english: String, val color: Color, val difference: Int) {
    Ace("Ace", Color(0xFFC2DAF4), -2), Eagle("Eagle", Color(0xFFA9DDCB), -2), Birdie("Birdie", Color(0xFFCDE8C2), -1),
    Par("Par", Color(0xFFE8E7E2), 0), Bogey("Bogey", Color(0xFFF5CDC8), 1), Double("Double", Color(0xFFDDCFEF), 2),
    Triple("Triple+", Color(0xFFE2CFBA), 3);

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

/** The page's left and right edge, on every screen. */
val Gutter = 16.dp
/** Controls: buttons, keys, fields, menus. */
val Soft = RoundedCornerShape(16.dp)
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
/** Lets a list run out softly above the bar below it instead of being cut off by it. */
fun Modifier.fadesBelow(color: Color = Paper) = drawWithContent {
    drawContent()
    val tall = 20.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color), startY = size.height - tall, endY = size.height),
        Offset(0f, size.height - tall), Size(size.width, tall))
}

/**
 * A printed label and its figure: HOLE 3, PAR 4. Side by side they share a baseline; with [above]
 * the label sits on top, and neighbouring figures still line up on theirs.
 */
@Composable fun RowScope.Reading(label: String, value: String, size: TextUnit, modifier: Modifier = Modifier, above: Boolean = false) {
    if (above) Column(modifier.alignBy(LastBaseline)) {
        Label(label, Modifier.padding(bottom = 6.dp))
        Text(value, fontSize = size, fontWeight = FontWeight.Bold, style = tightFigures(size * .8f))
    } else {
        Label(label, modifier.alignByBaseline().padding(end = 8.dp))
        Text(value, Modifier.alignByBaseline(), fontSize = size, fontWeight = FontWeight.Bold, style = tightFigures(size * .8f))
    }
}

/**
 * The flying disc, drawn like the launcher's: a flat ellipse tilted along its line of flight,
 * an orange rim underneath and a low dome on top. [r] is half its width.
 */
fun DrawScope.drawDisc(center: Offset, r: Float, tilt: Float = -10.2f) {
    rotate(tilt, center) {
        drawOval(DiscRim, Offset(center.x - r, center.y - .18f * r), Size(2 * r, .44f * r))
        drawOval(DiscTop, Offset(center.x - r, center.y - .18f * r), Size(2 * r, .36f * r))
        drawArc(DiscTop, 180f, 180f, true, Offset(center.x - r, center.y - .26f * r), Size(2 * r, .52f * r))
        // On a tiny disc the glint would only blur the yellow.
        if (r >= 10.dp.toPx()) drawArc(DiscGlint, 200f, 95f, false, Offset(center.x - .74f * r, center.y - .17f * r),
            Size(1.48f * r, .34f * r), style = Stroke(.07f * r, cap = StrokeCap.Round))
    }
}
/** The disc on its own, with optional speed lines trailing behind it. */
@Composable fun FlyingDisc(modifier: Modifier = Modifier, trail: Color? = null) {
    Canvas(modifier.size(36.dp, 16.dp)) {
        val r = if (trail != null) size.width * .3f else size.width / 2f
        val c = Offset(size.width - r, size.height / 2f)
        if (trail != null) {
            // Short streaks along the same heading as the disc, dying out behind it.
            val a = Math.toRadians(-10.2).toFloat()
            listOf(-.16f to .9f, .14f to .62f).forEach { (dy, len) ->
                val end = Offset(c.x - r * 1.18f, c.y + dy * size.height + r * .12f)
                val start = Offset(end.x - len * size.width * .42f * cos(a), end.y - len * size.width * .42f * sin(a))
                drawLine(Brush.linearGradient(listOf(trail.copy(alpha = 0f), trail), start, end), start, end, 1.6.dp.toPx(), StrokeCap.Round)
            }
        }
        drawDisc(c, r)
    }
}

/** A disc from above: the orange rim showing under a yellow flight plate with its moulded ring and a glint. */
private fun DrawScope.drawPlate() {
    val r = size.minDimension / 2f
    val top = Offset(size.width / 2f, size.height / 2f - .07f * r)
    drawCircle(DiscRim, r)
    drawCircle(DiscTop, r * .93f, top)
    drawCircle(DiscRim.copy(alpha = .5f), r * .64f, top, style = Stroke(1.dp.toPx()))
    drawArc(DiscGlint, 195f, 75f, false, Offset(top.x - .79f * r, top.y - .79f * r), Size(1.58f * r, 1.58f * r),
        style = Stroke(.07f * r, cap = StrokeCap.Round))
}
/** A small round button that is a disc seen from above, with an ink glyph. Used for adding things. */
@Composable fun DiscButton(mark: Mark, label: String, modifier: Modifier = Modifier, size: Dp = 52.dp, action: () -> Unit) {
    Box(modifier.clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = action)
        .semantics { contentDescription = label }) { DiscIcon(mark, size) }
}

/** The disc-with-a-glyph as a plain icon. The glyph is centred on the plate, not on plate and rim together. */
@Composable fun DiscIcon(mark: Mark, size: Dp = 32.dp) {
    Box(Modifier.size(size).drawBehind { drawPlate() }.padding(bottom = size * .07f), contentAlignment = Alignment.Center) {
        Glyph(mark, Ink, Modifier.size(size * .46f))
    }
}

/**
 * The primary action: an ink bar. With [disc], the bar ends in the flying disc, like the tear
 * through the launcher's scorecard. On a light [containerColor] it steps back behind an ink one.
 */
@Composable fun Action(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, mark: Mark? = null, trailing: String? = null,
    disc: Boolean = false, containerColor: Color = Ink, shape: androidx.compose.ui.graphics.Shape = Soft, compact: Boolean = false, action: () -> Unit) {
    val tone = if (containerColor == Ink) Color.White else Ink
    val content = if (enabled) tone else Ink.copy(alpha = .45f)
    val textSize = if (compact) 18.sp else 20.sp
    Button(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = if (compact) 52.dp else 64.dp), shape = shape,
        border = if (containerColor == Ink) null else BorderStroke(1.dp, Line),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = tone,
            disabledContainerColor = Ink.copy(alpha = .08f), disabledContentColor = Ink.copy(alpha = .45f)),
        contentPadding = if (compact) PaddingValues(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            else PaddingValues(start = 20.dp, end = if (disc) 16.dp else 20.dp, top = 14.dp, bottom = 14.dp)) {
        if (mark == null && trailing == null && !disc) Text(label, fontSize = textSize, fontWeight = FontWeight.SemiBold)
        else {
            // Full-width bars push the disc to the far end; a compact button keeps it beside the label.
            Text(label, if (compact) Modifier.padding(end = 8.dp) else Modifier.weight(1f), fontSize = textSize, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) Text(trailing, Modifier.padding(end = 12.dp), color = content.copy(alpha = .7f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, style = Figures)
            if (disc && enabled) FlyingDisc(if (compact) Modifier.size(44.dp, 20.dp) else Modifier.size(52.dp, 22.dp), trail = tone.copy(alpha = .55f))
            else if (mark != null) Glyph(mark, content, Modifier.size(if (compact) 22.dp else 30.dp), accent = DiscTop.takeIf { enabled })
        }
    }
}
/** Secondary action: the same shape, drawn as an outline. */
@Composable fun OutlineAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    OutlinedButton(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 56.dp), shape = Soft,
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
    actions: KeyboardActions = KeyboardActions.Default, underline: Boolean = true, lead: Mark? = null, inset: Dp = 0.dp) {
    BasicTextField(value, change, modifier.heightIn(min = 48.dp).semantics { contentDescription = placeholder },
        singleLine = singleLine, textStyle = TextStyle(color = Ink, fontFamily = Barlow, fontSize = size.sp, fontWeight = if (size >= 24) FontWeight.Bold else FontWeight.Normal),
        keyboardOptions = options, keyboardActions = actions, cursorBrush = SolidColor(Ink), decorationBox = { inner ->
            val entry: @Composable (Modifier) -> Unit = { place ->
                Box(place) {
                    if (value.isEmpty()) Text(placeholder, color = Quiet, fontSize = size.sp, fontWeight = if (size >= 24) FontWeight.Bold else FontWeight.Normal)
                    inner()
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = inset)) {
                if (lead == null) entry(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                else Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(lead, Quiet, Modifier.padding(end = 10.dp).size(20.dp))
                    entry(Modifier.weight(1f))
                }
                if (underline) Rule(Hairline)
            }
        })
}
/** Looking something up rather than naming it: a filled field with a lens. The whole field takes the tap. */
@Composable fun SearchField(value: String, change: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Field(value, change, placeholder, modifier.clip(Soft).background(Panel), underline = false, lead = Mark.Search, inset = 14.dp)
}

/**
 * The app's own glyphs, on a 24-unit grid with round ends. The pictures (basket, players, cards)
 * are ink line plus one solid part, like the printed card: the basket's tray, a pair of shoulders,
 * a scorecard's header row. SETTINGS is two rails whose knobs are discs; GRID is a scorecard;
 * HISTORY is a stack of them. An accent puts the disc in the picture: caught in the chains, as a
 * player's head, or filling the birdie ring.
 */
enum class Mark { Back, Settings, Chevron, Close, Pin, Basket, Players, History, Search, Plus, Minus, Grid, Trash, Check, Pen, Star, StarFilled }

@Composable fun Glyph(mark: Mark, color: Color = Ink, modifier: Modifier = Modifier, accent: Color? = null) {
    Canvas(modifier.size(24.dp)) { drawGlyph(mark, color, accent) }
}
/** A closed shape with its corners eased by [soft]; both in pixels. */
private fun softened(points: List<Offset>, soft: Float) = Path().apply {
    points.forEachIndexed { i, corner ->
        fun towards(other: Offset): Offset {
            val edge = other - corner
            return corner + edge * (soft / edge.getDistance()).coerceAtMost(.5f)
        }
        val a = towards(points[(i + points.size - 1) % points.size])
        val b = towards(points[(i + 1) % points.size])
        if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
        quadraticTo(corner.x, corner.y, b.x, b.y)
    }
    close()
}
private fun DrawScope.drawGlyph(mark: Mark, color: Color, accent: Color? = null, u: Float = size.minDimension / 24f, weight: Float = 1.75f) {
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun Path.m(x: Float, y: Float) = moveTo(x * u, y * u)
    fun Path.l(x: Float, y: Float) = lineTo(x * u, y * u)
    fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticTo(cx * u, cy * u, x * u, y * u)
    fun Path.c(ax: Float, ay: Float, bx: Float, by: Float, x: Float, y: Float) = cubicTo(ax * u, ay * u, bx * u, by * u, x * u, y * u)
    // One path per tone: strokes that meet or cross never double up when the colour is translucent.
    fun ink(width: Float = weight, block: Path.() -> Unit) = drawPath(Path().apply(block), color, style = Stroke(width * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    fun fill(block: Path.() -> Unit) = drawPath(Path().apply(block), color)
    fun ring(x: Float, y: Float, r: Float, width: Float = weight) = drawCircle(color, r * u, p(x, y), style = Stroke(width * u))
    /** A scorecard: an outline under a solid header row. */
    fun card(x: Float, y: Float, w: Float, h: Float, band: Float) {
        val r = 2.6f
        fill { m(x, y + band); l(x, y + r); q(x, y, x + r, y); l(x + w - r, y); q(x + w, y, x + w, y + r); l(x + w, y + band); close() }
        drawRoundRect(color, p(x, y), Size(w * u, h * u), CornerRadius(r * u), style = Stroke(weight * u))
    }
    when (mark) {
        Mark.Star, Mark.StarFilled -> {
            // Set low by the difference between a star's centre and the middle of its height.
            val star = softened(List(10) { i ->
                val angle = -PI / 2 + i * PI / 5
                val radius = if (i % 2 == 0) 9.2f else 4.5f
                p(12f + cos(angle).toFloat() * radius, 12.9f + sin(angle).toFloat() * radius)
            }, 1.5f * u)
            if (mark == Mark.StarFilled) drawPath(star, accent ?: color)
            drawPath(star, color, style = Stroke(weight * u, join = StrokeJoin.Round))
        }
        Mark.Back -> ink(2f) { m(15f, 5.5f); l(8.5f, 12f); l(15f, 18.5f) }
        Mark.Chevron -> ink(2.2f) { m(7f, 9.6f); l(12f, 14.6f); l(17f, 9.6f) }
        Mark.Close -> ink(2f) { m(6.5f, 6.5f); l(17.5f, 17.5f); m(17.5f, 6.5f); l(6.5f, 17.5f) }
        Mark.Plus -> ink(2.2f) { m(12f, 5f); l(12f, 19f); m(5f, 12f); l(19f, 12f) }
        Mark.Minus -> ink(2.2f) { m(5f, 12f); l(19f, 12f) }
        Mark.Check -> ink(2.2f) { m(5f, 12.6f); l(10f, 17.4f); l(19f, 7f) }
        Mark.Search -> { ring(10.6f, 10.6f, 6.4f); ink(2.1f) { m(15.4f, 15.4f); l(20f, 20f) } }
        Mark.Settings -> {
            ink { m(3f, 7.5f); l(12.6f, 7.5f); m(18.4f, 7.5f); l(21f, 7.5f); m(3f, 16.5f); l(5.6f, 16.5f); m(11.4f, 16.5f); l(21f, 16.5f) }
            ring(15.5f, 7.5f, 2.9f); ring(8.5f, 16.5f, 2.9f)
        }
        Mark.Pin -> {
            ring(12f, 12f, 6.25f); drawCircle(color, 2.2f * u, p(12f, 12f))
            ink { m(12f, 2.25f); l(12f, 5.75f); m(12f, 18.25f); l(12f, 21.75f); m(2.25f, 12f); l(5.75f, 12f); m(18.25f, 12f); l(21.75f, 12f) }
        }
        Mark.Basket -> {
            ink(weight * .7f) { m(6.7f, 4f); q(9.3f, 7.6f, 9.4f, 12.6f); m(17.3f, 4f); q(14.7f, 7.6f, 14.6f, 12.6f) }
            ink(weight * .85f) { m(12f, 3.6f); l(12f, 21f) }
            ink(weight * 1.15f) { m(5.7f, 3.6f); l(18.3f, 3.6f); m(8.4f, 21f); l(15.6f, 21f) }
            drawPath(softened(listOf(p(4.2f, 12.3f), p(19.8f, 12.3f), p(17.3f, 17.4f), p(6.7f, 17.4f)), 1.1f * u), color)
            if (accent != null) rotate(-14f, p(13f, 8.2f)) {
                drawOval(accent, p(8.2f, 6.4f), Size(9.6f * u, 3.6f * u))
                drawOval(color, p(8.2f, 6.4f), Size(9.6f * u, 3.6f * u), style = Stroke(weight * .7f * u))
            }
        }
        Mark.Players -> {
            ink { m(15.1f, 4.5f); c(17.3f, 4.3f, 18.9f, 5.8f, 18.9f, 7.7f); c(18.9f, 9.6f, 17.3f, 11.1f, 15.1f, 10.9f)
                m(17.7f, 13.7f); c(20.2f, 14.4f, 21.4f, 16.4f, 21.4f, 19.5f); l(18.9f, 19.5f) }
            if (accent != null) drawCircle(accent, 3.4f * u, p(9f, 7.7f))
            ring(9f, 7.7f, 3.4f)
            val shoulders: Path.() -> Unit = { m(3.2f, 19.3f); c(3.2f, 15.8f, 5.6f, 14f, 9f, 14f); c(12.4f, 14f, 14.8f, 15.8f, 14.8f, 19.3f); close() }
            fill(shoulders); ink(1.4f, shoulders)
        }
        Mark.History -> {
            ink { m(7f, 3.3f); l(18.4f, 3.3f); q(21f, 3.3f, 21f, 5.9f); l(21f, 17f) }
            card(3f, 6.9f, 14f, 13.8f, 3.6f)
            if (accent != null) drawCircle(accent, 2f * u, p(7.2f, 15.6f))
            ring(7.2f, 15.6f, 2f, weight * .75f)
            drawRoundRect(color, p(10.9f, 13.7f), Size(3.8f * u, 3.8f * u), CornerRadius(.5f * u), style = Stroke(weight * .75f * u))
        }
        Mark.Grid -> {
            card(3f, 4.6f, 18f, 14.8f, 4.6f)
            ink(weight * .8f) { m(9f, 9.2f); l(9f, 19.4f); m(15f, 9.2f); l(15f, 19.4f); m(3f, 14.3f); l(21f, 14.3f) }
        }
        Mark.Trash -> {
            ink { m(4.5f, 6.6f); l(19.5f, 6.6f); m(9f, 6.4f); l(9.6f, 3.9f); l(14.4f, 3.9f); l(15f, 6.4f)
                m(6.4f, 6.6f); l(7.3f, 18.6f); q(7.45f, 20.4f, 9.2f, 20.4f); l(14.8f, 20.4f); q(16.55f, 20.4f, 16.7f, 18.6f); l(17.6f, 6.6f) }
            ink(1.4f) { m(10.2f, 10.4f); l(10.4f, 16.6f); m(13.8f, 10.4f); l(13.6f, 16.6f) }
        }
        Mark.Pen -> {
            // The stub of a pencil that comes with a scorecard.
            drawPath(softened(listOf(p(4.5f, 19.5f), p(5.8f, 14.8f), p(16f, 4.6f), p(19.4f, 8f), p(9.2f, 18.2f)), 1.1f * u), color,
                style = Stroke(weight * u, join = StrokeJoin.Round))
            ink(1.5f) { m(13.4f, 7.2f); l(16.8f, 10.6f) }
            fill { m(4.5f, 19.5f); l(5.2f, 17f); l(7f, 18.8f); close() }
        }
    }
}

/**
 * Icon button with on-demand help: a long press names the action without performing it.
 * [tile] gives it a soft square background (CloudBreak's settings tile).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Tool(mark: Mark, label: String, modifier: Modifier = Modifier, tint: Color = Ink, outlined: Boolean = false, tile: Color? = null,
    accent: Color? = null, action: () -> Unit) {
    var help by remember { mutableStateOf(false) }
    LaunchedEffect(help) { if (help) { delay(1800); help = false } }
    val background = tile ?: if (outlined) Panel else null
    val shape = if (background != null) Soft else CircleShape
    Box(modifier.size(48.dp).clip(shape).then(if (background != null) Modifier.background(background) else Modifier)
        .combinedClickable(onClickLabel = label, onLongClickLabel = uiText("Show name", "Visa namn"), onLongClick = { help = true }, onClick = action)
        .semantics { contentDescription = label; role = Role.Button }, contentAlignment = Alignment.Center) {
        Glyph(mark, tint, accent = accent)
        if (help) Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, -150), onDismissRequest = { help = false }) {
            Text(label, Modifier.background(Ink, Soft).padding(horizontal = 14.dp, vertical = 9.dp), color = Color.White, fontSize = 16.sp)
        }
    }
}

private val TabShape = RoundedCornerShape(18.dp)
/**
 * The overview's navigation, under the thumb. The open tab is a white plate, and its picture has
 * the disc in it. Labels sit below the pictures so longer words and larger text still fit.
 */
@Composable fun <T> TabBar(options: List<T>, selected: T, modifier: Modifier = Modifier, mark: (T) -> Mark, label: (T) -> String, choose: (T) -> Unit) {
    Row(modifier.clip(Card).background(Panel).padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val on = option == selected
            Column(Modifier.weight(1f).heightIn(min = 58.dp)
                .then(if (on) Modifier.shadow(1.dp, TabShape).background(Plate, TabShape) else Modifier)
                .clip(TabShape)
                .selectable(on, role = Role.Tab, onClick = { choose(option) })
                .semantics { contentDescription = label(option) }
                .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Glyph(mark(option), if (on) Ink else Quiet, Modifier.size(26.dp), accent = DiscTop.takeIf { on })
                Text(label(option), Modifier.padding(top = 2.dp), color = if (on) Ink else Quiet, fontSize = 14.sp, lineHeight = 17.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/**
 * Pill segments (CloudBreak's Forecast | Radar, ReadWings' Day | Night). The chosen segment is a
 * white plate. A segment that opens more choices ([menu]) carries a chevron.
 */
@Composable fun <T> Segments(options: List<T>, selected: T, modifier: Modifier = Modifier, height: Dp = 52.dp,
    label: (T) -> String, description: (T) -> String = label, role: Role = Role.Tab, menu: (T) -> Boolean = { false }, choose: (T) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(Panel).padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val on = option == selected
            Box(Modifier.weight(1f).height(height)
                .then(if (on) Modifier.shadow(1.dp, RoundedCornerShape(14.dp)).background(Plate, RoundedCornerShape(14.dp)) else Modifier)
                .clip(RoundedCornerShape(14.dp))
                .selectable(on, role = role, onClick = { choose(option) })
                .semantics { contentDescription = description(option) },
                contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label(option), Modifier.weight(1f, fill = false), color = if (on) Ink else Quiet, fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    if (menu(option)) Glyph(Mark.Chevron, if (on) Ink else Quiet, Modifier.padding(start = 5.dp).size(14.dp))
                }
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
 * score's mark and eases to the new colour as it changes. Until a score is [entered], the assumed
 * par is only pencilled in: lighter, unmarked, on a cell that recedes into the card.
 */
@Composable fun Stepper(score: Int, par: Int, minus: String, plus: String, scoreLabel: String, modifier: Modifier = Modifier,
    height: Dp = 76.dp, keyWidth: Dp = 96.dp, fontSize: TextUnit = 46.sp, entered: Boolean = true, change: (Int) -> Unit) {
    val cell by animateColorAsState(if (entered) Plate else Plate.copy(alpha = .4f), tween(220), label = "score cell")
    val inside by animateColorAsState(result(score, par).color, tween(220), label = "score colour")
    Row(modifier.height(height), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        StepperKey(-1, minus, score > 1, keyWidth, change)
        Box(Modifier.weight(1f).fillMaxHeight().clip(Soft).background(cell).border(1.dp, Line, Soft), contentAlignment = Alignment.Center) {
            ScoreMark(score, par, fontSize, height - 14.dp, Modifier.semantics { contentDescription = scoreLabel },
                color = if (entered) Ink else Quiet, fill = inside.takeIf { entered }, weight = if (entered) FontWeight.Bold else FontWeight.Medium)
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
 * The mark a scorecard draws around a score: one ring for a birdie, two for an eagle or better,
 * one box for a bogey, two for a double bogey or worse. With [fill], the result colour fills the
 * mark; a par has no outline, only a soft chip of the same size.
 */
fun Modifier.scoreMark(difference: Int, fill: Color?, color: Color = Ink) = drawBehind {
    drawScoreMark(difference, fill, color)
}

private fun DrawScope.drawScoreMark(difference: Int, fill: Color?, color: Color, digit: Size = Size.Zero, selected: Boolean = false) {
    val box = size.minDimension
    val s = (box / 32f).coerceIn(1.2.dp.toPx(), 2.dp.toPx())
    val gap = s * 1.8f
    val outer = if (abs(difference) >= 2) 0f else gap * .6f
    if (digit != Size.Zero) {
        // Only a narrow scorecard column can constrain the rings independently of the text.
        val radius = box / 2 - outer
        // Leave 1 dp between the ring and the 2 dp frame. Double rings use the 1.5 dp gutter.
        val reserve = when { !selected -> 0.dp; difference < -1 -> 1.5.dp; else -> 3.dp }
        val available = size.width / 2 - reserve.toPx()
        val inner = radius - if (difference < -1) gap + 2 * s else s
        if (radius > available || hypot(digit.width, digit.height) / 2 + 1.dp.toPx() > inner) {
            fittedRings(digit, difference < -1, available, fill, color)
            return
        }
    }
    val corner = box * .08f
    fun ring(inset: Float) = drawCircle(color, box / 2 - inset - s / 2, style = Stroke(s))
    fun square(inset: Float) = drawRoundRect(color, Offset(inset + s / 2, inset + s / 2),
        Size(size.width - 2 * inset - s, size.height - 2 * inset - s), CornerRadius((corner - inset / 2).coerceAtLeast(0f)), style = Stroke(s))
    if (fill != null) {
        if (difference < 0) drawCircle(fill, box / 2 - outer - s / 2)
        else drawRoundRect(fill, Offset(outer + s / 2, outer + s / 2), Size(size.width - 2 * outer - s, size.height - 2 * outer - s),
            CornerRadius(if (difference == 0) box * .22f else corner))
    }
    when {
        difference <= -2 -> { ring(0f); ring(gap + s) }
        difference == -1 -> ring(outer)
        difference == 1 -> square(outer)
        difference >= 2 -> { square(0f); square(gap + s) }
    }
}
/** Use spare height in the same cell. The inset ring and selection border each need their own gap. */
private fun DrawScope.fittedRings(digit: Size, double: Boolean, available: Float, fill: Color?, color: Color) {
    val clearance = 1.dp.toPx()
    // A selected eagle must also fit two strokes and the space between them on each side.
    val stroke = if (double) ((available - digit.width / 2 - clearance) / 3).coerceIn(.75.dp.toPx(), clearance) else clearance
    val inset = if (double) 3 * stroke else stroke
    val radius = min(available, size.minDimension / 2)
    // Extend the straight sides just enough for the digit's corners to clear the rounded ends.
    val inner = (radius - inset).coerceAtLeast(0f)
    val x = digit.width / 2 + clearance
    val cap = sqrt((inner * inner - x * x).coerceAtLeast(0f))
    val height = (radius + max(0f, digit.height / 2 + clearance - cap)).coerceAtMost(16.dp.toPx())
    fun ring(offset: Float) {
        val rx = radius - offset - stroke / 2
        val ry = height - offset - stroke / 2
        val origin = center - Offset(rx, ry)
        val bounds = Size(2 * rx, 2 * ry)
        val corner = CornerRadius(min(rx, ry))
        if (offset == 0f && fill != null) drawRoundRect(fill, origin, bounds, corner)
        drawRoundRect(color, origin, bounds, corner, style = Stroke(stroke))
    }
    ring(0f)
    if (double) ring(2 * stroke)
}

@Composable fun CardScoreMark(score: Int, par: Int, selected: Boolean, modifier: Modifier) {
    val fill = scoreColor(score, par)
    if (score >= par) {
        ScoreMark(score, par, 16.sp, 28.dp, modifier, fill = fill)
        return
    }
    // Text layout boxes include font leading. Measure the actual tabular glyph in the grid's font.
    val resources = LocalContext.current.resources
    val px = with(LocalDensity.current) { 16.sp.toPx() }
    val digit = remember(score, px, resources) {
        val bounds = android.graphics.Rect()
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).run {
            typeface = resources.getFont(R.font.barlow_condensed_bold)
            fontFeatureSettings = "tnum"
            textSize = px
            getTextBounds(score.toString(), 0, 1, bounds)
            // Account for unequal side bearings within the tabular advance.
            val middle = measureText(score.toString()) / 2
            val halfWidth = max(middle - bounds.left, bounds.right - middle)
            // Centering the line box puts the baseline below its centre. The foot of a 2
            // can touch a circle even when the height of the glyph alone looks safe.
            val lineMiddle = (ascent() + descent()) / 2
            val halfHeight = max(lineMiddle - bounds.top, bounds.bottom - lineMiddle)
            Size(2 * halfWidth, 2 * halfHeight)
        }
    }
    Box(modifier.size(28.dp).drawBehind { drawScoreMark(score - par, fill, Ink, digit, selected) }, contentAlignment = Alignment.Center) {
        Text("$score", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, style = Figures)
    }
}

@Composable fun ScoreMark(score: Int, par: Int, fontSize: TextUnit, box: Dp, modifier: Modifier = Modifier, color: Color = Ink, fill: Color? = null,
    weight: FontWeight = FontWeight.Bold) {
    Box(modifier.size(box).scoreMark(score - par, fill, color), contentAlignment = Alignment.Center) {
        Text("$score", color = color, fontSize = fontSize, fontWeight = weight, style = Figures)
    }
}
/** The same marks at their smallest, for a run of results: round under par, square over, a plain dot for par. */
fun DrawScope.drawScoreDot(difference: Int, fill: Color) {
    val s = 1.dp.toPx()
    val edge = Ink.copy(alpha = .72f)
    when {
        difference == 0 -> drawCircle(Ink.copy(alpha = .3f), size.minDimension * .25f)
        difference < 0 -> { drawCircle(fill); drawCircle(edge, size.minDimension / 2 - s / 2, style = Stroke(s)) }
        else -> {
            // A square looks larger than a circle of the same width.
            val inset = size.minDimension * .05f
            val side = Size(size.width - 2 * inset - s, size.height - 2 * inset - s)
            drawRect(fill, Offset(inset + s / 2, inset + s / 2), side)
            drawRect(edge, Offset(inset + s / 2, inset + s / 2), side, style = Stroke(s))
        }
    }
}

/** The colour key in even columns, drawn with the marks themselves: shown under the scorecard. */
@Composable fun ScoreLegend(modifier: Modifier = Modifier) {
    val columns = if (LocalDensity.current.fontScale > 1.2f) 3 else 4
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Result.entries.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { r ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(20.dp).scoreMark(r.difference, r.color))
                        Text(r.label, Modifier.padding(start = 7.dp), fontSize = 14.sp, color = Quiet, maxLines = 1)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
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

/**
 * Condensed figures with the line box cut down to the digits, so big numbers don't add empty height.
 * At .8 of the font size the box ends exactly on the baseline. Trim must stay None: trimming both
 * ends of a single line makes Compose ignore the line height and restore the font's full box.
 */
fun tightFigures(lineHeight: TextUnit) = Figures.copy(lineHeight = lineHeight,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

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

/** Initials on the player's tint, or on white where the tint is already the surface. */
@Composable fun Avatar(name: String, tint: Color, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
        Text(initials(name), fontSize = (size.value * .38f).sp, fontWeight = FontWeight.Bold, style = Figures, color = Ink)
    }
}
fun initials(name: String): String {
    val words = name.trim().split(" ").filter { it.isNotBlank() }
    return when { words.isEmpty() -> "?"; words.size == 1 -> words[0].take(2); else -> "${words[0].first()}${words[1].first()}" }.uppercase()
}

/**
 * Thin hole numbers keep the ruler's rhythm. Longer pars stretch vertically, retaining the
 * same digit width. Long courses scroll rather than compressing two-digit holes into each other.
 * The disc hovers just above the current number, however tall that number stands.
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
                val gap = !current && round.incomplete(i)
                val reachable = go != null && !current && round.canGoTo(i)
                val stretch = 1f + (par.coerceIn(3, 5) - 3) * .4f
                Box(Modifier.width(cellWidth).fillMaxHeight()
                    .then(if (reachable) Modifier.clickable(role = Role.Button, onClickLabel = (if (AppLanguage.swedish) "Gå till hål ${i + 1}" else "Go to hole ${i + 1}")) { go?.invoke(i) } else Modifier)
                    .semantics(mergeDescendants = true) {
                        contentDescription = (if (AppLanguage.swedish) "Hål ${i + 1}, par $par" else "Hole ${i + 1}, par $par") + when { current -> uiText(", current", ", aktuellt"); i in round.recorded -> uiText(", recorded", ", registrerat"); gap -> uiText(", incomplete", ", ofullständigt"); else -> "" }
                        selected = current
                    }
                    .drawBehind {
                        // An 18sp digit reaches 16.2sp above its line's bottom edge, before stretching.
                        val top = size.height - 2.dp.toPx() - 16.2.sp.toPx() * stretch
                        val above = Offset(size.width / 2, (top - 7.dp.toPx()).coerceAtLeast(5.dp.toPx()))
                        if (current) drawDisc(above, 9.dp.toPx())
                        else if (gap) drawCircle(Ink, 3.dp.toPx(), above, style = Stroke(1.5.dp.toPx()))
                    }, contentAlignment = Alignment.BottomCenter) {
                    Text("${i + 1}", Modifier.padding(bottom = 2.dp).graphicsLayer {
                        scaleY = stretch
                        transformOrigin = TransformOrigin(.5f, 1f)
                    }, fontFamily = if (current) Condensed else HoleFigures, fontWeight = if (current) FontWeight.SemiBold else FontWeight.ExtraLight,
                        fontSize = 18.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false,
                        color = if (current || i in round.recorded) Ink else Quiet)
                }
            }
        }
    }
}

/**
 * A course's holes in order, each in a deeper shade of the colour its page has in a round, and
 * taller for a higher par. Starts flush with the text above it instead of spreading out.
 */
@Composable fun ParProfile(pars: List<Int>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(22.dp)) {
        val step = (size.width / pars.size).coerceAtMost(15.dp.toPx())
        val bar = step * .74f
        pars.forEachIndexed { i, par ->
            val tall = size.height * (.5f + .25f * (par.coerceIn(2, 5) - 3))
            drawRoundRect(lerp(holeColor(i), Ink, .2f), Offset(i * step, size.height - tall), Size(bar, tall),
                CornerRadius(min(bar / 2, 3.dp.toPx())))
        }
    }
}

@Composable fun Notice(message: String, actionLabel: String? = null, action: () -> Unit = {}) =
    Notice(message, actionLabel, discard = null, action = action)

@Composable fun Notice(message: String, actionLabel: String?, discard: (() -> Unit)?, action: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Soft).background(Panel).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(message, color = Ink, fontSize = 16.sp)
        if (actionLabel != null) FlowRow(Modifier.offset(x = (-12).dp)) {
            QuietAction(actionLabel, action = action)
            if (discard != null) QuietAction(uiText("Discard edit", "Kasta ändringen"), action = discard)
        }
    }
}
/** Back, a title level with it, and any [subtitle] lines on the title's own left edge. */
@Composable fun PageHeader(title: String, back: () -> Unit, subtitle: (@Composable ColumnScope.() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = if (subtitle == null) Alignment.CenterVertically else Alignment.Top) {
        Tool(Mark.Back, uiText("Back", "Tillbaka"), action = back)
        Column(Modifier.weight(1f).padding(start = 2.dp, end = 12.dp)) {
            Text(title, Modifier.padding(top = if (subtitle == null) 0.dp else 8.dp), color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) subtitle()
        }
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

/** Centred empty state: a disc on its way into the basket, and a line of text. */
@Composable fun EmptyState(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(top = 48.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(208.dp, 84.dp)) {
            val basket = 72.dp.toPx()
            val path = Path().apply { moveTo(6.dp.toPx(), size.height - 6.dp.toPx()); quadraticTo(size.width * .26f, -10.dp.toPx(), size.width - 104.dp.toPx(), size.height * .3f) }
            drawPath(path, Ink.copy(alpha = .35f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))))
            translate(size.width - basket, size.height - basket) { drawGlyph(Mark.Basket, Ink, u = basket / 24f, weight = 1.3f) }
            drawDisc(Offset(size.width - 79.dp.toPx(), size.height * .38f), 18.dp.toPx(), tilt = 10f)
        }
        Text(title, Modifier.padding(top = 18.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp), color = Quiet, fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
    }
}
