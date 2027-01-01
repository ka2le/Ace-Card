package dev.kalle.discgolf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** Positive margin means the first selected player used fewer throws. */
internal data class Match(val round: Round, val first: Int, val second: Int) {
    val margin get() = second - first
}

internal data class MatchSeries(val course: Course, val matches: List<Match>) {
    val firstWins get() = matches.count { it.margin > 0 }
    val secondWins get() = matches.count { it.margin < 0 }
    val ties get() = matches.count { it.margin == 0 }
}

internal fun Book.comparePlayers(courses: List<String>, pair: List<String>): List<MatchSeries> {
    require(pair.size == 2 && pair[0] != pair[1])
    return historyMatching(courses, pair, together = true)
        .filter { it.finished != null && it.recorded.size == it.course.pars.size }
        .sortedByDescending { it.started }
        .groupBy { Triple(it.course.id, it.course.layoutId, it.course.pars) }
        .values.map { group ->
            MatchSeries(group.first().course, group.map { Match(it, it.recordedTotal(pair[0]), it.recordedTotal(pair[1])) })
        }
}

@Composable internal fun HistoryModes(count: Int, together: Boolean, comparing: Boolean, change: (Boolean, Boolean) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Plate)
        FilterChip(selected = together && !comparing, colors = colors, onClick = { change(comparing || !together, false) },
            label = { Text(uiText("Together", "Tillsammans"), fontSize = 16.sp) })
        if (count == 2) FilterChip(selected = comparing, colors = colors, onClick = { change(together, !comparing) },
            label = { Text(uiText("Compare", "Jämför"), fontSize = 16.sp) })
    }
}

@Composable internal fun Comparison(book: Book, courses: List<String>, pair: List<String>, state: LazyListState,
    open: (String) -> Unit) {
    val series = remember(book.rounds, courses, pair) { book.comparePlayers(courses, pair) }
    val identities = remember(book.players, pair, AppLanguage.swedish) { book.players.labels(pair) }
    val first = identities.getValue(pair[0])
    val second = identities.getValue(pair[1])
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 10.dp, bottom = 24.dp)) {
        if (series.isEmpty()) item {
            EmptyState(uiText("No finished rounds together", "Inga färdigspelade rundor tillsammans"),
                uiText("Try another course or turn off Compare to see partial rounds.", "Prova en annan bana eller stäng av Jämför för att visa avbrutna rundor."))
        } else item {
            Text(uiText("Finished rounds by layout", "Färdigspelade rundor per slinga"), fontSize = 15.sp, color = Quiet)
        }
        series.forEach { group ->
            val c = group.course
            item {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(14.dp)) {
                    Text("${c.name} · ${c.displayLayout}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${holeCount(c.pars.size)} · par ${c.par}", color = Quiet, fontSize = 15.sp)
                    if (series.count { it.course.id == c.id && it.course.layoutId == c.layoutId } > 1)
                        Text(c.pars.joinToString(" · "), fontSize = 14.sp, color = Quiet)
                    WinCount(first, group.firstWins)
                    WinCount(second, group.secondWins)
                    if (group.ties > 0) Text(uiText("Ties: ${group.ties}", "Oavgjorda: ${group.ties}"), fontSize = 16.sp)
                }
            }
            itemsIndexed(group.matches, key = { _, match -> match.round.id }) { index, match ->
                val winner = if (match.margin > 0) first else second
                val swing = group.matches.getOrNull(index + 1)?.let { match.margin - it.margin }
                Column(Modifier.fillMaxWidth().clickable(onClickLabel = uiText("Open scorecard", "Öppna scorekort")) {
                    open(match.round.id)
                }.padding(vertical = 12.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(date(match.round.started), fontSize = 17.sp)
                        Text("${match.first} – ${match.second}", fontSize = 20.sp, fontWeight = FontWeight.Bold, style = Figures)
                    }
                    Text(if (match.margin == 0) uiText("Tie", "Oavgjort")
                        else uiText("${winner.full} won by ${abs(match.margin)}", "${winner.full} vann med ${abs(match.margin)} kast"),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    if (swing != null && swing != 0) {
                        val improved = if (swing > 0) first.full else second.full
                        Text(uiText("Swing since last round: ${abs(swing)} to $improved", "Förändring sedan förra rundan: ${abs(swing)} kast till $improved"),
                            fontSize = 15.sp, color = Quiet)
                    }
                }
                Rule()
            }
        }
    }
}

@Composable private fun WinCount(player: PlayerLabel, wins: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 6.dp).size(12.dp).background(playerTint(player.slot), CircleShape))
        Text(player.full, Modifier.weight(1f).padding(end = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(if (wins == 1) uiText("1 win", "1 seger") else uiText("$wins wins", "$wins segrar"), fontSize = 16.sp)
    }
}
