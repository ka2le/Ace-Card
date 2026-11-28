package dev.kalle.discgolf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable fun RoundScreen(round: Round, players: List<Player>, store: ScoreStore, courses: () -> Unit, edit: () -> Unit, finished: (String) -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var undoPlayers by remember { mutableStateOf<List<String>?>(null) }
    val view = LocalView.current
    var keepAwake by rememberSaveable { mutableStateOf(true) }
    DisposableEffect(keepAwake) { view.keepScreenOn = keepAwake; onDispose { view.keepScreenOn = false } }
    fun forward() {
        if (round.players.isEmpty()) return
        if (round.hole < round.course.pars.lastIndex) store.round { it.next() }
    }
    fun createAt(index: Int) {
        val player = store.addPlayer()
        store.round { it.replacePlayer(index.coerceAtMost(it.players.size), player.id) }
    }
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val liveForward by rememberUpdatedState(::forward)
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val compact = maxHeight < 680.dp || round.players.size > 2
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(round.course.name, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                Text(round.course.layout, Modifier.padding(top = 3.dp), fontSize = 15.sp, color = Quiet)
            }
            Tool(Mark.Cog, "Round settings") { settings = !settings }
        }
        if (settings) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Keep screen on", Modifier.weight(1f), fontSize = 16.sp)
                Switch(keepAwake, { keepAwake = it })
            }
            Row { QuietAction("Courses", action = courses); QuietAction("Edit course", action = edit) }
            Text("Course edits apply to the next round.", fontSize = 14.sp, color = Quiet)
            QuietAction(if (round.players.isEmpty()) "Close empty round" else "End & keep scores") {
                store.endEarly(); if (store.error == null) courses()
            }
            Rule()
        }
        if (compact) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Hole ${round.hole + 1}", Modifier.weight(1f), fontSize = 36.sp, fontWeight = FontWeight.Medium)
                Text("of ${round.course.pars.size} · Par ${round.course.pars[round.hole]}", fontSize = 17.sp)
            }
            // Totals remain in the viewport while the individual score controls scroll.
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text("Totals", Modifier.padding(bottom = 4.dp), color = Quiet, fontSize = 12.sp)
                round.players.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { id ->
                            val player = players.firstOrNull { it.id == id }
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(player?.name.orEmpty().ifBlank { "Player" }, Modifier.weight(1f).padding(end = 5.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                                Text("${round.total(id)} (${relativeText(round.relative(id))})", fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.semantics { contentDescription = "${player?.name}: total ${round.total(id)}, ${relativeText(round.relative(id))} to par" })
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Rule()
            }
        }
        var drag by remember { mutableFloatStateOf(0f) }
        LazyColumn(Modifier.weight(1f).pointerInput(round.id) {
            detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragCancel = { drag = 0f }, onDragEnd = {
                when { drag > threshold -> store.round { it.previous() }; drag < -threshold -> liveForward() }
                drag = 0f
            }) { change, amount -> change.consume(); drag += amount }
        }, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (compact) 0.dp else 18.dp, bottom = 18.dp)) {
            if (!compact) item {
                Row(Modifier.fillMaxWidth().padding(bottom = 22.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("HOLE", fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp)
                        Text("${round.hole + 1}", fontSize = 100.sp, lineHeight = 108.sp, fontWeight = FontWeight.Light)
                    }
                    Column(Modifier.padding(bottom = 12.dp), horizontalAlignment = Alignment.End) {
                        Text("Par ${round.course.pars[round.hole]}", fontSize = 24.sp, fontWeight = FontWeight.Medium)
                        Text("of ${round.course.pars.size} holes", Modifier.padding(top = 6.dp), fontSize = 15.sp, color = Quiet)
                    }
                }
                Rule()
            }
            itemsIndexed(round.players, key = { _, id -> id }) { index, id ->
                val player = players.firstOrNull { it.id == id }
                if (compact) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (round.rosterOpen) PlayerChoice(player, index, round, players, store, { createAt(index) }, Modifier.weight(1f), compact = true)
                        else Text(player?.name.orEmpty().ifBlank { "Player" }, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                        StepKey("−", "Fewer strokes for ${player?.name}", round.score(id) > 1) { store.round { it.withScore(id, -1) } }
                        Text("${round.score(id)}", Modifier.width(40.dp).semantics { contentDescription = "${player?.name}: ${round.score(id)} strokes on hole ${round.hole + 1}" }, fontSize = 36.sp, textAlign = TextAlign.Center)
                        StepKey("+", "More strokes for ${player?.name}", round.score(id) < 30) { store.round { it.withScore(id, 1) } }
                    }
                } else {
                Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 22.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (round.rosterOpen) PlayerChoice(player, index, round, players, store, { createAt(index) }, Modifier.weight(1f))
                        else Text(player?.name.orEmpty().ifBlank { "Player" }, Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Medium)
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${round.total(id)}  (${relativeText(round.relative(id))})", fontSize = 22.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.semantics { contentDescription = "${player?.name}: total ${round.total(id)}, ${relativeText(round.relative(id))} to par" })
                            Text("total", color = Quiet, fontSize = 14.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        StepKey("−", "Fewer strokes for ${player?.name}", round.score(id) > 1) { store.round { it.withScore(id, -1) } }
                        Text("${round.score(id)}", fontSize = 51.sp, fontWeight = FontWeight.Normal,
                            modifier = Modifier.semantics { contentDescription = "${player?.name}: ${round.score(id)} strokes on hole ${round.hole + 1}" })
                        StepKey("+", "More strokes for ${player?.name}", round.score(id) < 30) { store.round { it.withScore(id, 1) } }
                    }
                }
                }
                Rule()
            }
            if (round.rosterOpen) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerChoice(null, round.players.size, round, players, store, { createAt(round.players.size) }, Modifier.weight(1f))
                        if (round.players.isNotEmpty()) QuietAction("Clear players") { undoPlayers = round.players; store.round { it.copy(players = emptyList(), scores = emptyMap()) } }
                    }
                    if (round.players.isEmpty()) Text("Choose who’s playing.", Modifier.padding(top = 10.dp), fontSize = 16.sp, color = Quiet)
                    if (undoPlayers != null && round.players.isEmpty()) QuietAction("Undo clear") {
                        val ids = undoPlayers!!; store.round { it.copy(players = ids) }; undoPlayers = null
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (round.hole > 0) Tool(Mark.Back, "Previous hole", Modifier.size(56.dp)) { store.round { it.previous() } }
            else Spacer(Modifier.width(8.dp))
            Action(if (round.hole == round.course.pars.lastIndex) "Finish round" else "Next Hole", Modifier.weight(1f), round.players.isNotEmpty()) {
                if (round.hole == round.course.pars.lastIndex) {
                    val id = round.id; store.finish(); if (store.error == null) finished(id)
                } else forward()
            }
        }
    }
    }
}

@Composable private fun PlayerChoice(player: Player?, index: Int, round: Round, players: List<Player>, store: ScoreStore, create: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable(player?.id) { mutableStateOf(player?.name?.isBlank() == true) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun done() { if (player?.name?.isNotBlank() == true) { renaming = false; focusManager.clearFocus(); keyboard?.hide() } }
    LaunchedEffect(player?.id, renaming) {
        if (player != null && renaming) { focus.requestFocus(); keyboard?.show() }
    }
    Box(modifier) {
        if (player != null && renaming) Row(verticalAlignment = Alignment.CenterVertically) {
            Field(player.name, { name -> store.change { b -> b.copy(players = b.players.map { if (it.id == player.id) it.copy(name = name) else it }) } }, "Player name", Modifier.weight(1f).focusRequester(focus),
                options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { done() }))
            if (!compact) QuietAction("Done", enabled = player.name.isNotBlank(), action = ::done)
        }
        else Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { menu = true }.heightIn(min = 48.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(player?.name ?: "+ Add player", Modifier.weight(1f, fill = false), fontSize = if (player == null) 18.sp else if (compact) 20.sp else 25.sp,
                fontWeight = FontWeight.Medium, maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            Tool(Mark.Chevron, if (player == null) "Choose a player" else "Change ${player.name}") { menu = true }
        }
        DropdownMenu(menu, { menu = false }) {
            players.filter { it.id !in round.players || it.id == player?.id }.forEach { p ->
                DropdownMenuItem(text = { Text(p.name.ifBlank { "Unnamed player" }) }, onClick = { store.round { it.replacePlayer(index, p.id) }; menu = false })
            }
            DropdownMenuItem(text = { Text("NEW PLAYER") }, onClick = { menu = false; create() })
            DropdownMenuItem(text = { Text("No player") }, onClick = { if (player != null) store.round { it.replacePlayer(index, null) }; menu = false })
        }
    }
}
