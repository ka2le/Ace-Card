package dev.kalle.discgolf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

val Ink = Color(0xFF202723)
val Paper = Color(0xFFF5F7F5)
val Quiet = Color(0xFF515D57)
val Line = Ink.copy(alpha = .18f)
val HoleColors = listOf(0xFFBDE5FF, 0xFFFFCCA5, 0xFFC5EDB0, 0xFFFFBDBD, 0xFFA8E5DD, 0xFFE0C6F5,
    0xFFF9E697, 0xFFB9D0F7, 0xFFF3C2DD, 0xFFBCE8CB, 0xFFFFCFB5, 0xFFC7C3F5, 0xFFCBEC9F,
    0xFFFFBDC8, 0xFFA5DFEC, 0xFFE7CCF1, 0xFFF4DE9A, 0xFFB8E4D4).map(::Color)

@Composable fun DiscTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Ink, onPrimary = Color.White, surface = Paper, onSurface = Ink,
        onSurfaceVariant = Quiet, secondaryContainer = HoleColors[0], outline = Quiet), content = content)
}
@Composable fun Rule() { HorizontalDivider(color = Line, thickness = 1.dp) }
@Composable fun Action(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 60.dp), shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}
@Composable fun QuietAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    TextButton(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
@Composable fun Field(value: String, change: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    size: Int = 18, singleLine: Boolean = true, options: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    actions: KeyboardActions = KeyboardActions.Default) {
    BasicTextField(value, change, modifier.heightIn(min = 48.dp).semantics { contentDescription = placeholder },
        singleLine = singleLine, textStyle = TextStyle(color = Ink, fontSize = size.sp, fontWeight = if (size >= 24) FontWeight.SemiBold else FontWeight.Normal),
        keyboardOptions = options, keyboardActions = actions, cursorBrush = SolidColor(Ink), decorationBox = { inner ->
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    if (value.isEmpty()) Text(placeholder, color = Quiet, fontSize = size.sp)
                    inner()
                }
                Rule()
            }
        })
}
enum class Mark { Back, Cog, More, Chevron, Close, Pin }
@Composable fun Tool(mark: Mark, label: String, modifier: Modifier = Modifier, action: () -> Unit) {
    IconButton(onClick = action, modifier = modifier.size(48.dp).semantics { contentDescription = label }) {
        Canvas(Modifier.size(24.dp)) {
            val w = size.width; val h = size.height; val stroke = 2.dp.toPx()
            fun line(x: Float, y: Float, xx: Float, yy: Float) = drawLine(Ink, Offset(w*x,h*y), Offset(w*xx,h*yy), stroke)
            when (mark) {
                Mark.Back -> { line(.65f,.2f,.35f,.5f); line(.35f,.5f,.65f,.8f) }
                Mark.Chevron -> { line(.25f,.4f,.5f,.65f); line(.5f,.65f,.75f,.4f) }
                Mark.Close -> { line(.25f,.25f,.75f,.75f); line(.75f,.25f,.25f,.75f) }
                Mark.More -> listOf(.25f,.5f,.75f).forEach { drawCircle(Ink, 1.8.dp.toPx(), Offset(w*.5f,h*it)) }
                Mark.Cog -> {
                    drawCircle(Ink, w*.3f, style = Stroke(stroke)); drawCircle(Ink, w*.08f, style = Stroke(stroke))
                    repeat(8) { val a = it * Math.PI/4; line((.5+cos(a)*.3).toFloat(),(.5+sin(a)*.3).toFloat(),(.5+cos(a)*.43).toFloat(),(.5+sin(a)*.43).toFloat()) }
                }
                Mark.Pin -> { drawCircle(Ink, w*.3f, Offset(w*.5f,h*.37f), style=Stroke(stroke)); line(.3f,.62f,.5f,.9f); line(.5f,.9f,.7f,.62f); drawCircle(Ink,w*.07f,Offset(w*.5f,h*.37f)) }
            }
        }
    }
}
@Composable fun StepKey(symbol: String, description: String, enabled: Boolean = true, action: () -> Unit) {
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .54f))
        .clickable(enabled = enabled, onClickLabel = description, onClick = action).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Text(symbol, color = if (enabled) Ink else Quiet.copy(alpha = .4f), fontSize = 30.sp, fontWeight = FontWeight.Normal)
    }
}
@Composable fun Notice(message: String, actionLabel: String? = null, action: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(Color(0xFFFFE4CE)).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(message, color = Ink, fontSize = 15.sp)
        if (actionLabel != null) QuietAction(actionLabel, action = action)
    }
}
@Composable fun PageHeader(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Tool(Mark.Back, "Back", action = back)
        Text(title, Modifier.weight(1f).padding(end = 16.dp), color = Ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    }
}
