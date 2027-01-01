package dev.kalle.discgolf

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.launch

/** Identity comes from the complete saved list, independent of filters or throwing order. */
internal fun List<Player>.tintSlot(id: String): Int {
    val index = indexOfFirst { it.id == id }
    return getOrNull(index)?.tintSlot ?: index.coerceAtLeast(0)
}

internal fun Book.movingPlayer(from: Int, to: Int): Book {
    val anchored = players.mapIndexed { i, player ->
        if (player.tintSlot == null) player.copy(tintSlot = i) else player
    }
    return copy(players = anchored.filterNot { it.removed }.moved(from, to) + anchored.filter { it.removed })
}

internal data class PlayerLabel(val full: String, val compact: String, val code: String, val slot: Int)

/** Prefer familiar initials. For collisions try the differing word, then a short unique pair
 * from that word. Exact duplicates get stable numbers in original player order. */
internal fun List<Player>.labels(ids: List<String>): Map<String, PlayerLabel> {
    val people = associateBy { it.id }
    val names = ids.associateWith { people[it]?.name?.trim().orEmpty().ifBlank { uiText("Player", "Spelare") } }
    val ordered = ids.sortedBy { tintSlot(it) }
    val initials = names.mapValues { initials(it.value) }
    val words = names.mapValues { it.value.split(Regex("\\s+")) }
    val taken = initials.values.groupingBy { it }.eachCount().filterValues { it == 1 }.keys.toMutableSet()
    return ordered.associateWith { id ->
        val name = names.getValue(id)
        val same = ordered.filter { names.getValue(it).equals(name, true) }
        val suffix = if (same.size > 1) " · ${same.indexOf(id) + 1}" else ""
        val group = ordered.filter { initials[it] == initials[id] }
        val parts = words.getValue(id)
        val index = parts.indices.firstOrNull { i -> group.any { words.getValue(it).getOrNull(i) != parts[i] } }
            ?: parts.lastIndex
        val word = parts[index]
        val peers = (group - id).map { words.getValue(it).getOrNull(index).orEmpty().uppercase() }
        val letters = word.uppercase()
        val code = if (group.size == 1) initials.getValue(id) else {
            val candidates = (1 until letters.length).mapNotNull { i ->
                val pair = "${letters.first()}${letters[i]}"
                pair.takeIf { peers.none { p -> p.firstOrNull() == letters.first() && p.getOrNull(i) == letters[i] } }
            } + listOf("${letters.first()}${letters.last()}", letters.takeLast(2))
            candidates.firstOrNull { same.size == 1 && it.isNotBlank() && taken.add(it) }
                ?: generateSequence(ordered.indexOf(id) + 1) { it + 1 }.map { "#$it" }.first { taken.add(it) }
        }
        val compact = if (same.size > 1 || names.values.count { it.contains(word, true) } > 1) code else word
        PlayerLabel(name + suffix, compact, code, tintSlot(id))
    }
}

/** A short name is always inspectable without opening the score editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PlayerName(label: PlayerLabel, size: TextUnit, modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Bold, codeOnly: Boolean = false, reveal: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(TextStyle(fontSize = size, fontWeight = weight,
        fontFamily = if (codeOnly) Figures.fontFamily else Barlow))
    val tooltip = rememberTooltipState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val visible = if (codeOnly) label.code else listOf(label.full, label.compact).firstOrNull {
            measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= width
        } ?: label.code
        if (!reveal || visible == label.full) Text(visible, style = style, maxLines = 1, softWrap = false)
        else TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(label.full) } }, state = tooltip) {
            Text(visible, Modifier.clickable(onClickLabel = uiText("Show full name", "Visa hela namnet")) {
                scope.launch { tooltip.show() }
            }.semantics { contentDescription = label.full }, style = style, maxLines = 1, softWrap = false)
        }
    }
}
