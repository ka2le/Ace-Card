package dev.kalle.discgolf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp

@Composable fun RoundScreen(round: Round, players: List<Player>, store: ScoreStore, courses: () -> Unit, edit: () -> Unit, scorecard: () -> Unit, finished: (String) -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var undoPlayers by remember { mutableStateOf<List<String>?>(null) }
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var keepAwake by rememberSaveable { mutableStateOf(true) }
    DisposableEffect(keepAwake) { view.keepScreenOn = keepAwake; onDispose { view.keepScreenOn = false } }
    fun createAt(index: Int) {
        val player = store.addPlayer()
        store.round { it.replacePlayer(index.coerceAtMost(it.players.size), player.id) }
    }
    fun step(id: String, delta: Int) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); store.editScore(round.id, id, round.hole, delta) }
    fun name(id: String) = players.firstOrNull { it.id == id }?.name.orEmpty().ifBlank { uiText("Player", "Spelare") }
    val scoringList = rememberLazyListState()
    HoleGallery(round, store) { round, interactive, navigate ->
    fun forward() = navigate { if (it.canAdvance) it.next() else it }
    fun totalDescription(id: String) = (if (AppLanguage.swedish) "${players.firstOrNull { it.id == id }?.name}: totalt ${round.total(id)}, ${relativeText(round.relative(id))} mot par" else "${players.firstOrNull { it.id == id }?.name}: total ${round.total(id)}, ${relativeText(round.relative(id))} to par")
    val par = round.course.pars[round.hole]
    val last = round.hole == round.course.pars.lastIndex
    val canFinish = last && (round.recorded + round.hole).size == round.course.pars.size
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // One or two players: the large layout. Three or four: the same shape, tighter (name and total
    // above a full-width minus | score | plus). Five or more: one row each, stepper beside the name.
    // Sizes follow the screen height so up to six players fit without scrolling.
    val n = round.players.size
    val big = maxHeight >= 680.dp && n <= 2
    val narrow = maxWidth < 380.dp || LocalDensity.current.fontScale > 1.2f
    val stacked = !big && (n <= 4 || narrow)
    val fourPlayers = n == 4
    val totalColumns = if (maxWidth < 360.dp) 2 else 3
    val totalsStrip = n >= 7
    val header = if (big) 212.dp else 152.dp
    val roster = if (round.rosterOpen || round.adding) 110.dp else 0.dp
    val room = maxHeight - header - 86.dp - 24.dp - roster
    val slot = if (n == 0) 0.dp else (room - 10.dp * (n - 1)) / n
    // Stacked: the name/history row and padding take about 60dp.
    val stackedStep = (slot - 60.dp).coerceIn(54.dp, 76.dp)
    val rowStep = (slot - 14.dp).coerceIn(50.dp, 62.dp)
    Column(Modifier.fillMaxSize()) {
        // The one coloured area: the hole's band, rounded off at the bottom. Same layout on every
        // hole; only the colour changes. The ruler underneath carries the disc at the current hole.
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)).background(holeColor(round.hole))) {
            Rings(Modifier.matchParentSize())
            Column(Modifier.fillMaxWidth()) {
                val numberSize = if (big) 128.sp else 64.sp
                val parSize = if (big) 60.sp else 40.sp
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.padding(bottom = 2.dp)) {
                        Label(uiText("Hole", "Hål"), Modifier.padding(top = 10.dp, bottom = if (big) 8.dp else 4.dp))
                        Text("${round.hole + 1}", fontSize = numberSize, fontWeight = FontWeight.Bold, style = tightFigures(numberSize * .8f))
                    }
                    Column(Modifier.weight(1f).padding(start = 16.dp), horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp), horizontalAlignment = Alignment.End) {
                                Text(round.course.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(round.course.displayLayout, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ink.copy(alpha = .62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box {
                                Tool(Mark.Settings, uiText("Round settings", "Inställningar för rundan"), tile = Color.White.copy(alpha = .5f)) { settings = true }
                                DropdownMenu(settings && interactive, { settings = false }, Modifier.width(288.dp), shape = Soft, containerColor = Plate) {
                                    MenuItem(uiText("Keep screen on", "Håll skärmen tänd"), trailing = { Switch(keepAwake, { keepAwake = it }, colors = SwitchDefaults.colors(checkedTrackColor = Ink)) }) { keepAwake = !keepAwake }
                                    Rule()
                                    MenuItem(tabLabel("Courses")) { settings = false; courses() }
                                    MenuItem(uiText("Edit course", "Redigera bana")) { settings = false; edit() }
                                    if (!round.rosterOpen && !round.adding) MenuItem(uiText("Add & edit players", "Lägg till och redigera spelare")) { settings = false; store.round { it.startingToAdd() } }
                                    Rule()
                                    MenuItem(if (round.players.isEmpty()) uiText("Close empty round", "Stäng tom runda") else uiText("End & keep scores", "Avsluta och behåll resultaten")) {
                                        store.endEarly(); if (store.error == null) { settings = false; courses() }
                                    }
                                }
                            }
                        }
                        Row(Modifier.padding(top = if (big) 14.dp else 6.dp, end = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                            Row(Modifier.padding(bottom = 2.dp).clip(Pill).background(Color.White.copy(alpha = .55f)).clickable(onClickLabel = uiText("Scorecard", "Scorekort"), onClick = scorecard)
                                .heightIn(min = 44.dp).padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Glyph(Mark.Grid, Ink, Modifier.size(20.dp))
                                Text(uiText("Scorecard", "Scorekort"), Modifier.padding(start = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.weight(1f))
                            Label("Par", Modifier.padding(start = 12.dp, end = 8.dp, bottom = 4.dp))
                            Text("$par", fontSize = parSize, fontWeight = FontWeight.Bold, style = tightFigures(parSize * .8f))
                        }
                    }
                }
                HoleStrip(round, Modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 8.dp)) { target -> navigate { it.goTo(target) } }
            }
        }
        if (totalsStrip) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
            // Large groups and short screens keep every total in view while the score rows scroll.
            val columns = totalColumns
            round.players.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { id ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(name(id), Modifier.weight(1f).padding(end = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                            Text(relativeText(round.relative(id)), Modifier.semantics { contentDescription = totalDescription(id) }, fontSize = 18.sp, fontWeight = FontWeight.Bold, style = Figures)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        val listState = if (interactive) scoringList else rememberLazyListState(
            scoringList.firstVisibleItemIndex, scoringList.firstVisibleItemScrollOffset)
        // Opening "Add player" from the menu scrolls to the picker under the group.
        LaunchedEffect(round.adding) { if (round.adding && interactive) listState.animateScrollToItem(round.players.size) }
        val reorder = rememberReorder(listState, round.players) { from, to -> store.round { it.copy(players = it.players.moved(from, to)) } }
        val picked = pickedFeedback()
        // Hold a player card and drag to change the order the group throws in.
        LazyColumn(Modifier.weight(1f).reorderable(reorder, enabled = interactive, picked = picked), state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (fourPlayers) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (fourPlayers) 8.dp else 10.dp)) {
            itemsIndexed(round.players, key = { _, id -> id }) { index, id ->
                val player = players.firstOrNull { it.id == id }
                val score = round.score(id)
                val scoreLabel = (if (AppLanguage.swedish) "${player?.name}: $score kast på hål ${round.hole + 1}, ${scoreName(score, par)}" else "${player?.name}: $score strokes on hole ${round.hole + 1}, ${scoreName(score, par)}")
                val minus = (if (AppLanguage.swedish) "Färre kast för ${player?.name}" else "Fewer strokes for ${player?.name}"); val plus = (if (AppLanguage.swedish) "Fler kast för ${player?.name}" else "More strokes for ${player?.name}")
                Column(Modifier.reorderItem(reorder, id, name(id)).panel()) {
                if (big || stacked) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp,
                    top = if (big) 14.dp else if (fourPlayers) 6.dp else 8.dp,
                    bottom = if (big) 12.dp else if (fourPlayers) 6.dp else 10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f, fill = false)) {
                                if (round.canChange(index) && interactive) PlayerChoice(player, index, round, players, store, { createAt(index) }, compact = !big)
                                else Text(name(id), fontSize = if (big) 26.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            ScoreHistory(round, id, name(id), interactive, Modifier.weight(1.7f)) { target -> navigate { it.goTo(target) } }
                        }
                        Text(relativeText(round.relative(id)), Modifier.semantics { contentDescription = totalDescription(id) },
                            fontSize = if (big) 32.sp else 26.sp, fontWeight = FontWeight.Bold, style = Figures)
                        Text("${round.total(id)}", Modifier.padding(start = 8.dp, bottom = 3.dp), color = Quiet, fontSize = 18.sp, fontWeight = FontWeight.Medium, style = Figures)
                    }
                    key(round.hole) {
                        Stepper(score, par, minus, plus, scoreLabel, Modifier.fillMaxWidth().padding(top = if (big) 10.dp else if (fourPlayers) 4.dp else 6.dp),
                            height = if (big) 80.dp else stackedStep, keyWidth = if (big) 96.dp else 88.dp, fontSize = if (big) 46.sp else 34.sp) { if (interactive) step(id, it) }
                    }
                } else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 7.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f, fill = false)) {
                                if (round.canChange(index) && interactive) PlayerChoice(player, index, round, players, store, { createAt(index) }, compact = true, chevron = false)
                                else Text(name(id), fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            ScoreHistory(round, id, name(id), interactive, Modifier.weight(1.7f)) { target -> navigate { it.goTo(target) } }
                        }
                        if (!totalsStrip) Row(Modifier.semantics(mergeDescendants = true) { contentDescription = totalDescription(id) }, verticalAlignment = Alignment.Bottom) {
                            Text(relativeText(round.relative(id)), fontSize = 20.sp, fontWeight = FontWeight.Bold, style = Figures)
                            Text("${round.total(id)}", Modifier.padding(start = 6.dp, bottom = 1.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Quiet, style = Figures)
                        }
                    }
                    key(round.hole) {
                        Stepper(score, par, minus, plus, scoreLabel, Modifier.width(216.dp), height = rowStep, keyWidth = 64.dp, fontSize = 30.sp) { if (interactive) step(id, it) }
                    }
                }
                }
            }
            if (round.rosterOpen || round.adding) {
                item(key = "roster") {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            if (interactive) PlayerChoice(null, round.players.size, round, players, store, { createAt(round.players.size) })
                            else Text(uiText("+ Add player", "+ Lägg till spelare"), Modifier.heightIn(min = 48.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (round.adding) QuietAction(uiText("Done", "Klar")) { store.round { it.doneAdding() } }
                        else if (round.players.isNotEmpty()) QuietAction(uiText("Clear players", "Rensa spelarlistan")) { undoPlayers = round.players; store.round { it.copy(players = emptyList(), scores = emptyMap()) } }
                    }
                    if (round.adding) Text(uiText("Swap a name to fix it; the scores stay with the spot. New players start on par for the holes already played.", "Byt namn för att rätta till spelarlistan. Resultaten stannar på samma plats. Nya spelare får par på redan spelade hål."),
                        Modifier.padding(top = 8.dp, start = 6.dp), fontSize = 15.sp, color = Quiet, lineHeight = 21.sp)
                    if (round.players.isEmpty()) Text(uiText("Choose who’s playing.", "Välj vilka som spelar."), Modifier.padding(top = 10.dp, start = 6.dp), fontSize = 17.sp, color = Quiet)
                    if (undoPlayers != null && round.players.isEmpty()) QuietAction(uiText("Undo clear", "Ångra rensning")) {
                        val ids = undoPlayers!!; store.round { it.copy(players = ids) }; undoPlayers = null
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (round.hole > 0) Tool(Mark.Back, uiText("Previous hole", "Föregående hål"), Modifier.size(64.dp), outlined = true) { navigate { it.previous() } }
            Action(if (canFinish) uiText("Finish round", "Slutför rundan") else if (last) uiText("Next unplayed hole", "Nästa ospelade hål") else uiText("Next hole", "Nästa hål"), Modifier.weight(1f), round.players.isNotEmpty(),
                mark = if (canFinish) Mark.Basket else null, disc = !canFinish, trailing = if (last) null else "${round.hole + 2}") {
                if (canFinish) { val id = round.id; store.finish(); if (store.error == null) finished(id) } else forward()
            }
        }
    }
    }
    }
}

/** Eighteen results fit beside the name. Further results scroll within the same row. */
@Composable private fun ScoreHistory(round: Round, player: String, name: String, interactive: Boolean, modifier: Modifier = Modifier, go: (Int) -> Unit) {
    val holes = round.scoredHoles(player)
    if (holes.isEmpty()) return
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.padding(horizontal = 6.dp)) {
        val cellWidth = (maxWidth / minOf(holes.size, 18)).coerceAtMost(10.dp)
        Row(Modifier.horizontalScroll(scroll).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            holes.forEach { hole ->
                key(hole) { ScoreHistoryDot(round, player, name, hole, interactive, cellWidth, go) }
            }
        }
    }
}

/** Long press reveals a dot's hole and score without navigating. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ScoreHistoryDot(round: Round, player: String, name: String, hole: Int, interactive: Boolean, width: Dp, go: (Int) -> Unit) {
    val score = round.score(player, hole)
    val par = round.course.pars[hole]
    val description = (if (AppLanguage.swedish) "$name: hål ${hole + 1}, $score kast, ${scoreName(score, par)}" else "$name: hole ${hole + 1}, $score strokes, ${scoreName(score, par)}")
    TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text((if (AppLanguage.swedish) "Hål ${hole + 1}: $score · ${scoreName(score, par)}" else "Hole ${hole + 1}: $score · ${scoreName(score, par)}")) } },
        state = rememberTooltipState(), enableUserInput = interactive) {
        Box(Modifier.width(width).fillMaxHeight()
            .clickable(enabled = interactive, role = Role.Button, onClickLabel = (if (AppLanguage.swedish) "Gå till hål ${hole + 1}" else "Go to hole ${hole + 1}")) { go(hole) }
            .semantics { contentDescription = description; selected = hole == round.hole }, contentAlignment = Alignment.Center) {
            Box(Modifier.size((width * .72f).coerceAtMost(6.dp)).clip(CircleShape)
                .background(scoreColor(score, par)).border(.5.dp, Hairline, CircleShape))
        }
    }
}

@Composable private fun PlayerChoice(player: Player?, index: Int, round: Round, players: List<Player>, store: ScoreStore, create: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, chevron: Boolean = true) {
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable(player?.id) { mutableStateOf(player?.name?.isBlank() == true) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // A filled spot can also pick someone already in the round, which swaps their places; the add row can't.
    val choices = players.filter { !it.removed && (player != null || it.id !in round.players) || it.id == player?.id }
    fun done() { if (player?.name?.isNotBlank() == true) { renaming = false; focusManager.clearFocus(); keyboard?.hide() } }
    LaunchedEffect(player?.id, renaming) {
        if (player != null && renaming) { focus.requestFocus(); keyboard?.show() }
    }
    Box(modifier) {
        if (player != null && renaming) Row(verticalAlignment = Alignment.CenterVertically) {
            Field(player.name, { name -> store.change { b -> b.copy(players = b.players.map { if (it.id == player.id) it.copy(name = name) else it }) } }, uiText("Player name", "Spelarens namn"), Modifier.weight(1f).focusRequester(focus),
                options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { done() }))
            if (!compact) QuietAction(uiText("Done", "Klar"), enabled = player.name.isNotBlank(), action = ::done)
        }
        else Row(Modifier.clip(Soft).clickable(onClickLabel = player?.let { (if (AppLanguage.swedish) "Byt ${it.name}" else "Change ${it.name}") }) { if (player == null && choices.isEmpty()) create() else menu = true }.heightIn(min = 48.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (player == null) DiscButton(Mark.Plus, uiText("Add player", "Lägg till spelare"), Modifier.padding(end = 12.dp), size = 44.dp) { if (choices.isEmpty()) create() else menu = true }
            Text(player?.name ?: uiText("+ Add player", "+ Lägg till spelare"), Modifier.weight(1f, fill = false), fontSize = if (player == null) 19.sp else if (compact) 21.sp else 26.sp,
                fontWeight = FontWeight.SemiBold, maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            // In the tight one-row layout the name itself opens the menu, leaving room for the name.
            if ((player != null && chevron) || (player == null && choices.isNotEmpty())) Tool(Mark.Chevron, if (player == null) uiText("Choose a player", "Välj spelare") else (if (AppLanguage.swedish) "Byt ${player.name}" else "Change ${player.name}")) { menu = true }
        }
        DropdownMenu(menu, { menu = false }, shape = Soft, containerColor = Plate) {
            choices.forEach { p ->
                val current = p.id == player?.id
                // The current player carries a pen: rename them (same player, scores and history; just a clearer name).
                val playing = !current && p.id in round.players
                MenuItem(p.name.ifBlank { uiText("Unnamed player", "Namnlös spelare") }, trailing = when {
                    current -> { { Tool(Mark.Pen, (if (AppLanguage.swedish) "Byt namn på ${p.name}" else "Rename ${p.name}")) { menu = false; renaming = true } } }
                    playing -> { { Text(uiText("Swap", "Byt"), fontSize = 15.sp, color = Quiet, fontWeight = FontWeight.SemiBold) } }
                    else -> null
                }) { if (!current) store.round { it.replacePlayer(index, p.id) }; menu = false }
            }
            // Actions, not names: set apart below the players.
            if (choices.isNotEmpty()) Rule()
            DropdownMenuItem(text = { Text(uiText("+ New player", "+ Ny spelare"), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                onClick = { menu = false; create() }, modifier = Modifier.heightIn(min = 52.dp))
            if (player != null) DropdownMenuItem(text = { Text(uiText("Delete", "Ta bort"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Danger) },
                leadingIcon = { Glyph(Mark.Trash, Danger, Modifier.size(22.dp)) },
                onClick = { menu = false; store.round { it.replacePlayer(index, null) } },
                modifier = Modifier.heightIn(min = 52.dp).semantics { contentDescription = (if (AppLanguage.swedish) "Ta bort ${player.name}" else "Remove ${player.name}") })
        }
    }
}
