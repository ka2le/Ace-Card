package dev.kalle.discgolf

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable fun RoundScreen(round: Round, players: List<Player>, store: ScoreStore, courses: () -> Unit, edit: () -> Unit, scorecard: () -> Unit, end: () -> Unit, finished: (String) -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var undoPlayers by remember { mutableStateOf<List<String>?>(null) }
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var keepAwake by rememberSaveable { mutableStateOf(true) }
    DisposableEffect(keepAwake) { view.keepScreenOn = keepAwake; onDispose { view.keepScreenOn = false } }
    val scoringList = rememberLazyListState()
    var rosterSpace by rememberSaveable(round.hole) { mutableIntStateOf(0) }
    val identities = remember(players, round.players, AppLanguage.swedish) { players.labels(round.players) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf<String?>(null) }
    var newName by rememberSaveable { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun createAt(index: Int) {
        replacing = round.players.getOrNull(index)
        creating = true
        scoringList.requestScrollToItem(round.players.size)
    }
    fun closeEntry() {
        focusManager.clearFocus()
        keyboard?.hide()
        creating = false
        replacing = null
        newName = ""
        showAdd = true
    }
    fun submit(another: Boolean) {
        val active = store.book.active?.takeIf { it.id == round.id } ?: return
        val slot = replacing?.let { active.players.indexOf(it) } ?: active.players.size
        if (newName.isBlank() || slot < 0 || !active.canChange(slot)) return
        if (store.addPlayer(newName.trim(), slot) == null) return
        if (another) {
            newName = ""
            replacing = null
            scoringList.requestScrollToItem(store.book.active!!.players.size)
        } else closeEntry()
    }
    BackHandler(creating) { closeEntry() }
    // A user returning from the card may have entered the first score, locking this roster.
    LaunchedEffect(round.rosterOpen, round.adding) {
        if (creating && !round.rosterOpen && !round.adding) store.round { it.startingToAdd() }
    }
    LaunchedEffect(showAdd, round.players.size) {
        if (showAdd && (round.rosterOpen || round.adding)) {
            scoringList.scrollToItem(round.players.size)
            showAdd = false
        }
    }
    fun step(id: String, delta: Int) {
        if (round.rosterOpen && scoringList.canScrollBackward) {
            // Removing the Add row must not clamp a scrolled list and move a second tap.
            rosterSpace = scoringList.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "roster" }?.size ?: 0
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        store.editScore(round.id, id, round.hole, delta)
    }
    fun name(id: String) = identities.getValue(id).full
    HoleGallery(round, store, swipeEnabled = !creating) { round, interactive, navigate ->
    fun forward() = navigate { if (it.canAdvance) it.next() else it }
    fun totalDescription(id: String) = uiText("${name(id)}: total ${round.total(id)}, ${relativeText(round.relative(id))} to par",
        "${name(id)}: totalt ${round.total(id)}, ${relativeText(round.relative(id))} mot par") +
        if (round.estimatesPar(id)) uiText(", assuming par on this hole", ", räknat med par på detta hål") else ""
    val par = round.course.pars[round.hole]
    val last = round.hole == round.course.pars.lastIndex
    val canFinish = last && (round.recorded + round.hole).size == round.course.pars.size
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = maxWidth
    val height = maxHeight
    // One or two players: the large layout. Three or four: the same shape, tighter (name and total
    // above a full-width minus | score | plus). Five or more: one row each, stepper beside the name.
    // Sizes follow the screen height so up to six players fit without scrolling.
    val n = round.players.size
    val big = maxHeight >= 720.dp && n <= 2
    val narrow = maxWidth < 380.dp || LocalDensity.current.fontScale > 1.2f
    val stacked = !big && (n <= 4 || narrow)
    val fourPlayers = n == 4
    val totalColumns = if (maxWidth < 360.dp) 2 else 3
    val totalsStrip = n >= 7
    val header = if (big) 236.dp else if (fourPlayers) 162.dp else 170.dp
    val roster = if (!fourPlayers && (round.rosterOpen || round.adding)) 110.dp else 0.dp
    val room = maxHeight - header - 86.dp - 24.dp - roster
    val slot = if (n == 0) 0.dp else (room - 10.dp * (n - 1)) / n
    // Stacked: the name/history row and padding take about 60dp.
    val stackedStep = if (fourPlayers) (slot - 52.dp).coerceIn(54.dp, 72.dp) else (slot - 60.dp).coerceIn(54.dp, 76.dp)
    val rowStep = (slot - 14.dp).coerceIn(50.dp, 62.dp)
    Column(Modifier.fillMaxSize()) {
        // The one coloured area: the hole's band, rounded off at the bottom. Same layout on every
        // hole; only the colour changes. The ruler underneath carries the disc at the current hole.
        if (!creating || height >= 500.dp) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)).background(holeColor(round.hole))) {
            Rings(Modifier.matchParentSize())
            // Two lines on the page's edges: where you are with its settings, then the hole and its
            // par on one baseline with the whole card beside them.
            Column(Modifier.fillMaxWidth()) {
                val tile = Color.White.copy(alpha = .55f)
                Row(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(round.course.name, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(round.course.displayLayout, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = Ink.copy(alpha = .68f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box {
                        Tool(Mark.Settings, uiText("Round settings", "Inställningar för rundan"), tile = tile) { settings = true }
                        val menuScroll = rememberScrollState()
                        DropdownMenu(settings && interactive, { settings = false }, Modifier.width(288.dp), scrollState = menuScroll, shape = Soft, containerColor = Plate) {
                            MenuItem(uiText("Keep screen on", "Håll skärmen tänd"), trailing = { Switch(keepAwake, { keepAwake = it }, colors = SwitchDefaults.colors(checkedTrackColor = Ink)) }) { keepAwake = !keepAwake }
                            Rule()
                            MenuItem(tabLabel("Courses")) { settings = false; courses() }
                            if (!round.resumed) MenuItem(uiText("Edit course", "Redigera bana")) { settings = false; edit() }
                            else SavedLayoutCue(menuScroll)
                            if (!round.rosterOpen && !round.adding) MenuItem(uiText("Add & edit players", "Lägg till och redigera spelare")) { settings = false; store.round { it.startingToAdd() } }
                            Rule()
                            MenuItem(if (round.players.isEmpty()) uiText("Close empty round", "Stäng tom runda") else uiText("End & keep scores", "Avsluta och behåll resultaten")) {
                                settings = false
                                end()
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = if (big) 8.dp else 2.dp),
                    verticalAlignment = if (big) Alignment.Bottom else Alignment.CenterVertically) {
                    Row(Modifier.weight(1f)) {
                        Reading(uiText("Hole", "Hål"), "${round.hole + 1}", if (big) 112.sp else 64.sp, above = big)
                        Reading("Par", "$par", if (big) 60.sp else 40.sp, Modifier.padding(start = if (big) 28.dp else 20.dp), above = big)
                    }
                    // Two-digit holes need the room on a narrow screen or with larger text; the tool still names itself on a long press.
                    if (width >= 360.dp * LocalDensity.current.fontScale) Row(Modifier.clip(Soft).background(tile)
                        .clickable(role = Role.Button, onClickLabel = uiText("Scorecard", "Scorekort"), onClick = scorecard)
                        .heightIn(min = 48.dp).padding(start = 14.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Mark.Grid, Ink, Modifier.size(22.dp))
                        Text(uiText("Scorecard", "Scorekort"), Modifier.padding(start = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    } else Tool(Mark.Grid, uiText("Scorecard", "Scorekort"), tile = tile, action = scorecard)
                }
                HoleStrip(round, Modifier.padding(start = 14.dp, end = 14.dp, top = if (fourPlayers) 0.dp else 4.dp,
                    bottom = if (fourPlayers) 4.dp else 8.dp)) { target -> navigate { it.goTo(target) } }
            }
        }
        if (totalsStrip && !creating) Column(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 6.dp)) {
            // Large groups and short screens keep every total in view while the score rows scroll.
            val columns = totalColumns
            round.players.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { id ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            PlayerName(identities.getValue(id), 15.sp, Modifier.weight(1f).padding(end = 4.dp), FontWeight.Medium)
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
        LaunchedEffect(creating, round.players.size, height) {
            if (creating && interactive) listState.scrollToItem(round.players.size)
        }
        val reorder = rememberReorder(listState, round.players) { from, to -> store.round { it.copy(players = it.players.moved(from, to)) } }
        val picked = pickedFeedback()
        // Hold a player card and drag to change the order the group throws in.
        LazyColumn(Modifier.weight(1f).reorderable(reorder, enabled = interactive && !creating, picked = picked), state = listState,
            contentPadding = PaddingValues(horizontal = Gutter, vertical = if (fourPlayers && !creating) 4.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (fourPlayers) 4.dp else 10.dp,
                if (creating) Alignment.Bottom else Alignment.Top)) {
            itemsIndexed(round.players, key = { _, id -> id }) { index, id ->
                val player = players.firstOrNull { it.id == id }
                val score = round.score(id)
                val scoreLabel = round.scoreDescription(name(id), id, round.hole)
                val minus = (if (AppLanguage.swedish) "Färre kast för ${player?.name}" else "Fewer strokes for ${player?.name}"); val plus = (if (AppLanguage.swedish) "Fler kast för ${player?.name}" else "More strokes for ${player?.name}")
                val entered = round.scores[id]?.getOrNull(round.hole) != null
                Column(Modifier.reorderItem(reorder, id, name(id)).panel()) {
                if (big || stacked) Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp,
                    top = if (big) 14.dp else if (fourPlayers) 0.dp else 8.dp,
                    bottom = if (big) 14.dp else if (fourPlayers) 4.dp else 12.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = if (fourPlayers) 40.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            val dots = round.scoredHoles(id).size
                            Box(Modifier.weight(1f, fill = false)) {
                                if (interactive && !creating && round.canChange(index)) PlayerChoice(player, index, round, players, store, { createAt(index) },
                                    compact = !big, identity = identities.getValue(id), tight = fourPlayers, doneEditing = { showAdd = true })
                                else PlayerName(identities.getValue(id), if (big) 26.sp else 22.sp)
                            }
                            if (dots > 0) ScoreHistory(round, id, name(id), interactive, Modifier.width((dots.coerceAtMost(18) * 10 + 12).dp.coerceAtMost(width * .32f))) { target -> navigate { it.goTo(target) } }
                        }
                        Row {
                            Text(relativeText(round.relative(id)), Modifier.alignByBaseline().semantics { contentDescription = totalDescription(id) },
                                fontSize = if (big) 32.sp else 26.sp, fontWeight = FontWeight.Bold, style = Figures)
                            LiveStrokes(round, id, name(id), interactive, Modifier.alignByBaseline().padding(start = 8.dp))
                        }
                    }
                    key(round.hole) {
                        Stepper(score, par, minus, plus, scoreLabel, Modifier.fillMaxWidth().padding(top = if (big) 10.dp else if (fourPlayers) 0.dp else 6.dp),
                            height = if (big) 80.dp else stackedStep, keyWidth = if (big) 96.dp else 88.dp, fontSize = if (big) 46.sp else 34.sp, entered = entered) { if (interactive) step(id, it) }
                    }
                } else Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dots = round.scoredHoles(id).size
                            Box(Modifier.weight(1f, fill = false)) {
                                if (interactive && !creating && round.canChange(index)) PlayerChoice(player, index, round, players, store, { createAt(index) },
                                    compact = true, chevron = false, identity = identities.getValue(id), tight = fourPlayers, doneEditing = { showAdd = true })
                                else PlayerName(identities.getValue(id), 21.sp)
                            }
                            if (dots > 0) ScoreHistory(round, id, name(id), interactive, Modifier.width((dots.coerceAtMost(18) * 10 + 12).dp.coerceAtMost(64.dp))) { target -> navigate { it.goTo(target) } }
                        }
                        if (!totalsStrip) Row(Modifier.semantics(mergeDescendants = true) { contentDescription = totalDescription(id) }) {
                            Text(relativeText(round.relative(id)), Modifier.alignByBaseline(), fontSize = 20.sp, fontWeight = FontWeight.Bold, style = Figures)
                            LiveStrokes(round, id, name(id), interactive, Modifier.alignByBaseline().padding(start = 6.dp), compact = true)
                        }
                    }
                    key(round.hole) {
                        Stepper(score, par, minus, plus, scoreLabel, Modifier.width(216.dp), height = rowStep, keyWidth = 64.dp, fontSize = 30.sp, entered = entered) { if (interactive) step(id, it) }
                    }
                }
                }
            }
            if (round.rosterOpen || round.adding || creating) {
                item(key = "roster") {
                    if (creating && interactive) {
                        NameEntry(newName, { newName = it }, replacing?.let { identities[it]?.full }, ::closeEntry, ::submit)
                    } else {
                        val separate = width < 350.dp || LocalDensity.current.fontScale > 1.15f || AppLanguage.swedish
                        @Composable fun add() {
                            if (interactive) PlayerChoice(null, round.players.size, round, players, store, { createAt(round.players.size) },
                                doneEditing = { showAdd = true })
                            else Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                DiscIcon(Mark.Plus, 44.dp)
                                Text(uiText("Add player", "Lägg till spelare"), Modifier.padding(start = 12.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        @Composable fun finishRoster() {
                            if (round.adding) QuietAction(uiText("Done", "Klar")) { store.round { it.doneAdding() } }
                            else if (round.players.isNotEmpty()) QuietAction(uiText("Clear players", "Rensa spelarlistan")) {
                                undoPlayers = round.players
                                store.round { it.copy(players = emptyList(), scores = emptyMap()) }
                            }
                        }
                        if (separate) Column(Modifier.fillMaxWidth()) {
                            add()
                            Box(Modifier.align(Alignment.End)) { finishRoster() }
                        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { add() }
                            finishRoster()
                        }
                    }
                    if (!creating && round.adding) Text(uiText("Swap a name to fix it; the scores stay with the spot. New players start on par for the holes already played.", "Byt namn för att rätta till spelarlistan. Resultaten stannar på samma plats. Nya spelare får par på redan spelade hål."),
                        Modifier.padding(top = 8.dp), fontSize = 15.sp, color = Quiet, lineHeight = 21.sp)
                    if (!creating && round.players.isEmpty()) Text(uiText("Choose who’s playing.", "Välj vilka som spelar."), Modifier.padding(top = 10.dp), fontSize = 17.sp, color = Quiet)
                    if (!creating && undoPlayers != null && round.players.isEmpty()) QuietAction(uiText("Undo clear", "Ångra rensning"), Modifier.offset(x = (-12).dp)) {
                        val ids = undoPlayers!!; store.round { it.copy(players = ids) }; undoPlayers = null
                    }
                }
            } else if (rosterSpace > 0) {
                item { Spacer(Modifier.height(with(LocalDensity.current) { rosterSpace.toDp() })) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (round.hole > 0 && !creating) Tool(Mark.Back, uiText("Previous hole", "Föregående hål"), Modifier.size(64.dp), outlined = true) { navigate { it.previous() } }
            Action(if (canFinish) uiText("Finish round", "Slutför rundan") else if (last) uiText("Next unplayed hole", "Nästa ospelade hål") else uiText("Next hole", "Nästa hål"), Modifier.weight(1f), round.players.isNotEmpty() && !creating,
                mark = if (canFinish) Mark.Basket else null, disc = !canFinish, trailing = if (last) null else "${round.hole + 2}") {
                if (canFinish) { val id = round.id; store.finish(); if (store.error == null) finished(id) } else forward()
            }
        }
    }
    }
    }
}

/** Reserve the Edit course slot without turning a saved layout into a command. */
@Composable private fun SavedLayoutCue(menuScroll: ScrollState) {
    var fits by remember { mutableStateOf(true) }
    if (!fits) return
    // Measure the actual labels at the user's text size. Once omitted, stay compact until the menu closes.
    LaunchedEffect(menuScroll) {
        snapshotFlow { menuScroll.viewportSize > 0 && menuScroll.maxValue > 0 }.first { it }
        fits = false
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(MenuDefaults.DropdownMenuItemContentPadding),
        contentAlignment = Alignment.CenterStart) {
        Text(uiText("Saved layout", "Sparad slinga"), style = MaterialTheme.typography.labelLarge, fontSize = 18.sp, color = Quiet)
    }
}

internal fun Round.pendingStrokeBreakdown(player: String): String? {
    if (!estimatesPar(player)) return null
    val recorded = recordedTotal(player)
    val par = course.pars[hole]
    return uiText("$recorded recorded + $par par", if (recorded == 1) "1 registrerat kast + $par för par" else "$recorded registrerade kast + $par för par")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LiveStrokes(round: Round, id: String, name: String, interactive: Boolean, modifier: Modifier, compact: Boolean = false) {
    val total = round.total(id)
    val detail = if (interactive) round.pendingStrokeBreakdown(id) else null
    @Composable fun Figure(modifier: Modifier) {
        Text(total.toString(), modifier, color = Quiet, fontSize = if (compact) 16.sp else 18.sp, fontWeight = FontWeight.Medium, style = Figures)
    }
    if (detail == null) Figure(modifier)
    else key(round.hole) {
        val tooltip = rememberTooltipState()
        val scope = rememberCoroutineScope()
        // Keep the baseline on the row's direct child and leave long presses to player reordering.
        Box(modifier) {
            TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(detail) } }, state = tooltip, enableUserInput = false) {
                Figure(Modifier.clickable(onClickLabel = uiText("Show stroke breakdown", "Visa fördelning av kast")) {
                    scope.launch { tooltip.show() }
                }.semantics { contentDescription = uiText("$name: total $total, $detail", "$name: totalt $total, $detail") })
            }
        }
    }
}

@Composable private fun NameEntry(value: String, change: (String) -> Unit, replacing: String?, cancel: () -> Unit, submit: (Boolean) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
    Column(Modifier.fillMaxWidth()) {
        if (replacing != null) Text(uiText("Replace $replacing", "Ersätt $replacing"), color = Quiet, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(value, change, uiText("Player name", "Spelarens namn"), Modifier.weight(1f).focusRequester(focus),
                options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { if (value.isBlank()) cancel() else submit(false) }))
            Tool(Mark.Close, uiText("Cancel", "Avbryt"), action = cancel)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (value.isNotBlank()) {
                QuietAction(uiText("Add another", "Lägg till en till"), Modifier.weight(1f, fill = false)) { submit(true) }
                Spacer(Modifier.weight(.1f))
                QuietAction(uiText("Done", "Klar")) { submit(false) }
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
            Box(Modifier.size((width * .8f).coerceAtMost(8.dp)).drawBehind { drawScoreDot(score - par, scoreColor(score, par)) })
        }
    }
}

@Composable private fun PlayerChoice(player: Player?, index: Int, round: Round, players: List<Player>, store: ScoreStore, create: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, chevron: Boolean = true,
    identity: PlayerLabel? = null, tight: Boolean = false, doneEditing: () -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable(player?.id) { mutableStateOf(player?.name?.isBlank() == true) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // A filled spot can also pick someone already in the round, which swaps their places; the add row can't.
    val choices = players.filter { !it.removed && (player != null || it.id !in round.players) || it.id == player?.id }
    fun done() { if (player?.name?.isNotBlank() == true) { renaming = false; focusManager.clearFocus(); keyboard?.hide(); doneEditing() } }
    LaunchedEffect(player?.id, renaming) {
        if (player != null && renaming) { focus.requestFocus(); keyboard?.show() }
    }
    Box(modifier) {
        if (player != null && renaming) Row(verticalAlignment = Alignment.CenterVertically) {
            Field(player.name, { name -> store.change { b -> b.copy(players = b.players.map { if (it.id == player.id) it.copy(name = name) else it }) } }, uiText("Player name", "Spelarens namn"), Modifier.weight(1f).focusRequester(focus),
                options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { done() }))
            if (!compact) QuietAction(uiText("Done", "Klar"), enabled = player.name.isNotBlank(), action = ::done)
        }
        else Row(Modifier.clip(Soft).clickable(onClickLabel = player?.let { (if (AppLanguage.swedish) "Byt ${it.name}" else "Change ${it.name}") }) { if (player == null && choices.isEmpty()) create() else menu = true }.heightIn(min = if (tight) 40.dp else 48.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (player == null) DiscButton(Mark.Plus, uiText("Add player", "Lägg till spelare"), Modifier.padding(end = 12.dp), size = 44.dp) { if (choices.isEmpty()) create() else menu = true }
            if (identity != null) PlayerName(identity, if (compact) 21.sp else 26.sp, Modifier.weight(1f, fill = false),
                FontWeight.SemiBold, reveal = false)
            // The plus is on the disc.
            else Text(uiText("Add player", "Lägg till spelare"), Modifier.weight(1f, fill = false)
                .semantics { contentDescription = uiText("+ Add player", "+ Lägg till spelare") },
                fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            if ((player != null && chevron) || (player == null && choices.isNotEmpty())) {
                if (tight) Glyph(Mark.Chevron, Ink, Modifier.padding(start = 8.dp).size(18.dp))
                else Tool(Mark.Chevron, if (player == null) uiText("Choose a player", "Välj spelare") else (if (AppLanguage.swedish) "Byt ${player.name}" else "Change ${player.name}")) { menu = true }
            }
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
                }) {
                    if (!current) {
                        store.round { it.replacePlayer(index, p.id) }
                        if (player == null && store.error == null) doneEditing()
                    }
                    menu = false
                }
            }
            // Actions, not names: set apart below the players.
            if (choices.isNotEmpty()) Rule()
            DropdownMenuItem(text = { Text(uiText("+ New player", "+ Ny spelare"), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                onClick = { menu = false; create() }, modifier = Modifier.heightIn(min = 52.dp))
            if (player != null && (!round.resumed || round.players.size > 1)) DropdownMenuItem(text = { Text(uiText("Delete", "Ta bort"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Danger) },
                leadingIcon = { Glyph(Mark.Trash, Danger, Modifier.size(22.dp)) },
                onClick = { menu = false; store.round { it.replacePlayer(index, null) } },
                modifier = Modifier.heightIn(min = 52.dp).semantics { contentDescription = (if (AppLanguage.swedish) "Ta bort ${player.name}" else "Remove ${player.name}") })
        }
    }
}
