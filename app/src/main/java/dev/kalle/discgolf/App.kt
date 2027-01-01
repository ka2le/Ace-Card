package dev.kalle.discgolf

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** Pause provider work on interruptions, but keep a pending editor target until navigation or a pin change. */
@Composable private fun LocationScreen(activity: MainActivity, automatic: Boolean, draft: Course? = null) {
    DisposableEffect(activity, draft?.id, draft?.point) {
        onDispose { activity.leaveLocationScreen() }
    }
    LifecycleResumeEffect(activity, draft?.id, draft?.point) {
        activity.requests.resume(automatic)
        onPauseOrDispose { activity.requests.pause() }
    }
}

@Composable fun DiscApp(activity: MainActivity, store: ScoreStore, cloud: ChatWorkbench) {
    val book = store.book
    var screen by rememberSaveable { mutableStateOf("overview") }
    var tab by rememberSaveable { mutableStateOf("Courses") }
    var playerId by rememberSaveable { mutableStateOf<String?>(null) }
    var historyId by rememberSaveable { mutableStateOf<String?>(null) }
    var liveScorecard by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var historyCourses by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var historyCourseSearch by rememberSaveable { mutableStateOf("") }
    var historyPlayerSearch by rememberSaveable { mutableStateOf("") }
    var historyPlayers by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var courseQuery by rememberSaveable { mutableStateOf("") }
    var settings by rememberSaveable { mutableStateOf(false) }
    var editorReturn by rememberSaveable { mutableStateOf("overview") }
    val courseList = rememberLazyListState()
    val profileStates = rememberSaveableStateHolder()
    val roundStates = rememberSaveableStateHolder()
    val historyList = rememberLazyListState()
    val comparisonList = rememberLazyListState()
    var together by rememberSaveable { mutableStateOf(false) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var inspectedLayout by rememberSaveable { mutableStateOf("") }
    var endingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    /** Removes something at once and offers Undo, so nothing needs a second confirmation step. */
    fun undoable(message: String, undo: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(message, uiText("Undo", "Ångra"), withDismissAction = true, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) undo()
        }
    }
    fun endRound(next: Course?, fill: Boolean) {
        val active = store.endingPreview() ?: return
        val before = store.book.copy(active = active)
        // At the unfiltered top, follow the active card instead of anchoring to the old course ID.
        val keepCoursesAtTop = courseQuery.isBlank() && !courseList.canScrollBackward
        endingFor = null
        if (next != null) store.start(next, stopCurrent = true, fillPar = fill) else store.endEarly(fill)
        if (store.error != null) return
        screen = if (next == null) "overview" else "round"
        if (next == null || keepCoursesAtTop) courseList.requestScrollToItem(0)
        val after = store.book
        undoable(if (AppLanguage.swedish) "${active.course.name} avslutad" else "${active.course.name} ended") {
            store.undoEnding(before, after)
            if (store.error == null) {
                historyId = null
                playerId = null
                settings = false
                liveScorecard = false
                screen = "round"
            }
        }
    }
    fun requestEnd(next: Course? = null) {
        val active = store.endingPreview() ?: return
        if (active.players.any { active.scores[it]?.getOrNull(active.hole) == null }) endingFor = next?.id.orEmpty()
        else endRound(next, true)
    }
    fun deleteRound(round: Round) {
        val list = if (comparing) comparisonList else historyList
        val atTop = playerId == null && tab == "History" && !list.canScrollBackward
        val removed = store.book.rounds.firstOrNull { it.id == round.id } ?: return
        val index = store.book.rounds.indexOfFirst { it.id == round.id }
        if (index < 0) return
        store.change { b -> b.copy(rounds = b.rounds.filterNot { it.id == round.id }) }
        if (store.error != null) return
        historyId = null
        undoable((if (AppLanguage.swedish) "${removed.course.name} · ${date(removed.started)} har tagits bort" else "${removed.course.name} · ${date(removed.started)} deleted")) {
            store.change { b ->
                if (b.active?.id == removed.id || b.rounds.any { it.id == removed.id }) b else b.copy(rounds = b.rounds.toMutableList().apply { add(index.coerceAtMost(size), removed) })
            }
            if (atTop && !list.canScrollBackward && store.error == null) list.requestScrollToItem(0)
        }
    }
    fun deletePlayer(player: Player) {
        val before = store.book
        store.change { it.withoutPlayer(player.id) }
        if (store.error != null) return
        playerId = null
        undoable((if (AppLanguage.swedish) "${player.name.ifBlank { "Spelare" }} har tagits bort" else "${player.name.ifBlank { "Player" }} deleted")) { store.change { it.restoringPlayer(player.id, before) } }
    }
    val playerList = rememberLazyListState()
    val prefs = remember { activity.getSharedPreferences("preferences", 0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        activity.requests.permissionReturned()
    }
    fun locate(result: ((Point) -> Unit)? = null) {
        activity.locationResult = result
        prefs.edit().putBoolean("asked-location", true).apply()
        if (activity.hasLocation()) activity.locate()
        else if (activity.locationError == LocationProblem.Permission) activity.recoverLocation()
        else {
            activity.requests.requestingPermission()
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    fun edit(c: Course?, fromRound: Boolean = false) {
        store.openCourse(c)
        if (store.error != null) return
        inspectedLayout = if (fromRound) book.active?.course?.reviewKey.orEmpty() else ""
        editorReturn = if (fromRound) "scorecard" else "overview"
        screen = "edit"; settings = false
    }
    fun leave(save: Boolean = false) {
        // Valid existing courses already save in place; leaving completes their editing context.
        val draft = store.book.draft
        val returnToRound = screen == "edit" && editorReturn == "scorecard" && store.book.active != null
        if (screen == "edit" && draft != null && (save || (store.book.courses.any { it.id == draft.id } &&
                runCatching { draft.checked() }.isSuccess && store.book.courseEditProblem(draft) == null))) {
            store.saveCourse()
            if (store.error != null) return
        }
        screen = if (returnToRound) "round" else "overview"
        settings = false; playerId = null; historyId = null; liveScorecard = returnToRound && store.book.active?.course?.reviewKey != inspectedLayout
    }
    fun back() = leave()
    fun deleteCourse(course: Course) {
        val index = store.book.courses.indexOfFirst { it.id == course.id }
        if (index < 0) return
        val saved = store.book.courses[index]
        store.change { it.withoutCourse(course.id) }
        if (store.error != null) return
        screen = "overview"; settings = false
        undoable((if (AppLanguage.swedish) "${saved.name} har tagits bort" else "${saved.name} deleted")) {
            store.change { b -> if (b.courses.any { it.id == saved.id }) b else b.copy(courses = b.courses.toMutableList().apply { add(index.coerceAtMost(size), saved) }) }
        }
    }
    BackHandler(screen != "overview" || playerId != null || settings || historyId != null) {
        when { liveScorecard -> liveScorecard = false; settings -> settings = false; historyId != null -> historyId = null; playerId != null -> playerId = null; else -> back() }
    }
    val round = book.active
    val overview = screen == "overview" && !settings && playerId == null && historyId == null
    endingFor?.let { target ->
        val next = book.courses.find { it.id == target }
        val preview = store.endingPreview()
        if (preview != null && (target.isEmpty() || next != null)) {
            EndRoundChoice(preview, next, { endingFor = null }) { fill -> endRound(next, fill) }
        }
    }
    Box(Modifier.fillMaxSize().background(Paper)) {
    if (screen == "round" && round != null && !liveScorecard && historyId == null && playerId == null)
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.safeDrawing).background(holeColor(round.hole)))
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        store.error?.let { Box(Modifier.padding(12.dp)) { if (store.unreadable) Notice(retainedMessage(it), uiText("Retry opening scores", "Försök öppna resultaten igen"), store::retry) else Notice(retainedMessage(it), uiText("Dismiss", "Stäng"), store::dismissError) } }
        store.pending.lastOrNull { edit ->
            (edit.history && historyId == edit.roundId) ||
                (!edit.history && round?.id == edit.roundId && (liveScorecard || screen == "round") && historyId == null && playerId == null)
        }?.let { edit ->
            val name = book.players.find { it.id == edit.player }?.name.orEmpty().ifBlank { uiText("Player", "Spelare") }
            Box(Modifier.padding(12.dp)) {
                Notice((if (AppLanguage.swedish) "Det gick inte att spara resultatet för $name, ${edit.intended} kast på hål ${edit.hole + 1}." else "Could not save $name’s score of ${edit.intended} on hole ${edit.hole + 1}."), uiText("Retry saving", "Försök spara igen"),
                    discard = { store.discardScore(edit) }) { store.retryScore(edit) }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth()) {
        when {
            liveScorecard && round != null -> Scorecard(round, book.players, { liveScorecard = false },
                change = { player, hole, delta -> store.editScore(round.id, player, hole, delta) },
                jump = { hole -> store.round { it.goTo(hole) }; liveScorecard = false })
            historyId != null -> book.rounds.firstOrNull { it.id == historyId }?.let { r ->
                Scorecard(r, book.players, { historyId = null }, delete = { deleteRound(r) },
                    activeCourse = round?.course?.name,
                    resume = {
                        store.resume(r.id)
                        if (store.error == null) {
                            roundStates.removeState(r.id)
                            historyId = null
                            playerId = null
                            screen = "round"
                        }
                    },
                    clear = { player, hole ->
                        val score = r.scores[player]?.getOrNull(hole)
                        if (score != null) {
                            store.clearScore(r.id, player, hole)
                            if (store.error == null) {
                                val name = book.players.find { it.id == player }?.name.orEmpty()
                                undoable(if (AppLanguage.swedish) "$name · hål ${hole + 1} rensat" else "$name · hole ${hole + 1} cleared") {
                                    store.restoreScore(r.id, player, hole, score)
                                }
                            }
                        }
                    }) { player, hole, delta ->
                    store.editScore(r.id, player, hole, delta, history = true)
                }
            }
            playerId != null -> book.players.firstOrNull { it.id == playerId }?.let { p ->
                profileStates.SaveableStateProvider(p.id) {
                    Profile(p, book, { name -> store.change { b -> b.copy(players = b.players.map { if (it.id == p.id) it.copy(name = name) else it }) } },
                        { historyId = it }, { playerId = null }, setMe = { mine -> store.change { b -> b.copy(me = if (mine) p.id else b.me.takeIf { it != p.id }) } },
                        delete = { deletePlayer(p) })
                }
            }
            screen == "udisc-import" -> UDiscImportScreen(store, { screen = "overview" }) { plan ->
                screen = "overview"
                undoable((if (AppLanguage.swedish) "${if (plan.rounds.size == 1) "En runda importerades" else "${plan.rounds.size} rundor importerades"} från UDisc" else "${plan.rounds.size} UDisc ${if (plan.rounds.size == 1) "round" else "rounds"} imported")) {
                    store.change { current -> require(current == plan.after) { uiText("The scorebook changed after import. Undo is no longer available.", "Resultatboken har ändrats efter importen. Det går inte längre att ångra.") }; plan.before }
                }
            }
            screen == "edit" && book.draft != null -> {
                val draft = book.draft
                LocationScreen(activity, automatic = draft.point == null, draft = draft)
                CourseEditor(draft, store, cloud, activity.location, activity.locating && activity.locationResult != null,
                    activity.locationError, { locate { point -> store.book.draft?.takeIf { it.id == draft.id && it.point == draft.point }?.let { store.draft(it.copy(point = point)) } } }, activity::recoverLocation,
                    { leave(save = true) }, ::back,
                    delete = draft.takeIf { d -> book.courses.any { it.id == d.id } && round?.course?.id != d.id }?.let { d -> { deleteCourse(d) } })
            }
            screen == "round" && round != null -> roundStates.SaveableStateProvider(round.id) {
                RoundScreen(round, book.players, store, { back() },
                { edit(book.courses.firstOrNull { it.id == round.course.id }?.let { saved ->
                    if (saved.availableLayouts.any { it.id == round.course.layoutId }) saved.selectingLayout(round.course.layoutId) else saved
                } ?: round.course, fromRound = true) },
                { liveScorecard = true }, end = { requestEnd() }) { id -> historyId = id; screen = "overview" }
            }
            settings -> {
                PageHeader(uiText("Settings", "Inställningar"), { settings = false })
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter)) {
                    CodexPanel(cloud)
                    ScorebookTransfer(store) { before, restored ->
                        undoable(uiText("Scorebook restored", "Resultatboken har återställts")) {
                            store.change(replaceBook = true) { current -> require(current == restored) { uiText("The scorebook changed after restore. Undo is no longer available.", "Resultatboken har ändrats efter återställningen. Det går inte längre att ångra.") }; before }
                        }
                    }
                    HorizontalDivider(color = Quiet.copy(alpha = .15f))
                    LanguageSetting(Modifier.padding(bottom = 16.dp))
                }
            }
            else -> {
                // ReadWings-style title with tools on the right; navigation at the bottom, under the thumb.
                Row(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (tab == "History") {
                        PageTitle(tabLabel(tab))
                        Box(Modifier.weight(1f).padding(end = 4.dp), contentAlignment = Alignment.CenterEnd) {
                            QuietAction(uiText("Import UDisc CSV", "Importera UDisc-CSV"), enabled = store.error == null) { screen = "udisc-import" }
                        }
                    } else PageTitle(tabLabel(tab), Modifier.weight(1f))
                    if (tab == "Courses" && book.courses.isNotEmpty()) {
                        if (activity.locating) Text(uiText("Locating…", "Söker position…"), Modifier.padding(end = 10.dp), fontSize = 15.sp, color = Quiet)
                        else Tool(Mark.Pin, uiText("Find nearby courses", "Hitta banor i närheten"), Modifier.padding(end = 8.dp), tile = Panel) { locate() }
                    }
                    Tool(Mark.Settings, uiText("Settings", "Inställningar"), tile = Panel) { settings = true }
                }
                Box(Modifier.weight(1f).fadesBelow()) {
                    when (tab) {
                        "Courses" -> CoursesTab(book, round, activity, courseList, store, courseQuery, { courseQuery = it },
                            start = { c ->
                                if (round != null) requestEnd(c)
                                else { store.start(c); if (store.error == null) screen = "round" }
                            }, end = { requestEnd() },
                            resume = { screen = "round" }, edit = { edit(it) })
                        "History" -> Column(Modifier.fillMaxSize()) {
                            var beforeFilter by remember(historyCourses) { mutableStateOf<ComparisonPosition?>(null) }
                            fun resetLists() {
                                historyList.requestScrollToItem(0)
                                comparisonList.requestScrollToItem(0)
                            }
                            if (book.rounds.isNotEmpty() || historyCourses.isNotEmpty() || historyPlayers.isNotEmpty()) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HistoryFilter(tabLabel("Courses"), book.historyCourseChoices(), historyCourses, historyCourseSearch, { historyCourseSearch = it }, Modifier.weight(1f)) {
                                        historyCourses = ArrayList(it); resetLists()
                                    }
                                    HistoryFilter(tabLabel("Players"), book.historyPlayerChoices(), historyPlayers, historyPlayerSearch, { historyPlayerSearch = it }, Modifier.weight(1f),
                                        together = comparing || together,
                                        onOpen = {
                                            beforeFilter = if (comparing) ComparisonPosition(historyPlayers, together,
                                                comparisonList.firstVisibleItemIndex, comparisonList.firstVisibleItemScrollOffset) else null
                                        },
                                        onClear = { beforeFilter = null }) {
                                        historyPlayers = ArrayList(it)
                                        val restore = beforeFilter?.takeIf { saved -> saved.players == it }
                                        if (restore != null) {
                                            together = restore.together
                                            comparing = true
                                            comparisonList.requestScrollToItem(restore.index, restore.offset)
                                        } else {
                                            if (it.size < 2) together = false
                                            if (it.size != 2) comparing = false
                                            resetLists()
                                        }
                                    }
                                }
                            }
                            if (historyPlayers.size > 1) {
                                HistoryModes(historyPlayers.size, together, comparing) { all, compare ->
                                    if (together != all) historyList.requestScrollToItem(0)
                                    together = all
                                    comparing = compare
                                }
                            }
                            if (comparing && historyPlayers.size == 2) {
                                Comparison(book, historyCourses, historyPlayers, comparisonList) { historyId = it }
                            } else {
                                val filtered = book.historyMatching(historyCourses, historyPlayers, together)
                                val differingPars = remember(book.rounds, AppLanguage.swedish) { book.rounds.layoutsWithDifferentPars() }
                                LazyColumn(Modifier.weight(1f), state = historyList, contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp)) {
                                    if (filtered.isEmpty()) item {
                                        if (book.rounds.isEmpty()) EmptyState(uiText("No rounds yet", "Inga rundor än"), uiText("Finished and ended rounds land here, newest first.", "Avslutade rundor visas här, med den senaste först."))
                                        else EmptyState(uiText("No matching rounds", "Inga matchande rundor"), uiText("Try changing the course or player filters.", "Prova att ändra filtret för banor eller spelare."))
                                    }
                                    items(filtered, key = { it.id }) { r ->
                                        RoundHistoryRow(r, book.players, r.course.historyLabel in differingPars) { historyId = r.id }
                                    }
                                }
                            }
                        }
                        else -> PlayersTab(book, query, { query = it }, playerList, store, open = { playerId = it })
                    }
                }
            }
        }
        }
        SnackbarHost(snackbar, Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { data ->
            Snackbar(data, shape = Soft, containerColor = Ink, contentColor = Paper, actionColor = DiscTop, dismissActionContentColor = Paper)
        }
        if (overview) TabBar(listOf("Courses", "Players", "History"), tab, Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 12.dp),
            mark = { when (it) { "Players" -> Mark.Players; "History" -> Mark.History; else -> Mark.Basket } }, label = ::tabLabel) { tab = it }
    }
    }
}

private data class ComparisonPosition(val players: List<String>, val together: Boolean, val index: Int, val offset: Int)

private val Course.reviewKey get() = listOf(name, layoutId, layout, pars).toString()

@Composable private fun EndRoundChoice(round: Round, next: Course?, dismiss: () -> Unit, finish: (Boolean) -> Unit) {
    val hole = round.hole + 1
    val par = round.course.pars[round.hole]
    val missing = round.players.count { round.scores[it]?.getOrNull(round.hole) == null }
    AlertDialog(onDismissRequest = dismiss, shape = Card, containerColor = Plate,
        title = { Text(if (AppLanguage.swedish) "Avsluta ${round.course.name}?" else "End ${round.course.name}?") },
        text = {
            Column {
                Text(if (AppLanguage.swedish) "Hål $hole · par $par. Resultat saknas för $missing av ${round.players.size} spelare."
                    else "Hole $hole · par $par. Missing scores for $missing of ${round.players.size} players.")
                if (next != null) Text(if (AppLanguage.swedish) "Startar sedan ${next.name}, ${next.displayLayout}."
                    else "Then start ${next.name}, ${next.displayLayout}.", Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                QuietAction(uiText("Fill missing scores with par", "Fyll i par där resultat saknas")) { finish(true) }
                QuietAction(uiText("Leave scores blank", "Lämna resultaten tomma")) { finish(false) }
                QuietAction(uiText("Cancel", "Avbryt"), action = dismiss)
            }
        })
}

@Composable private fun CoursesTab(book: Book, round: Round?, activity: MainActivity, state: androidx.compose.foundation.lazy.LazyListState, store: ScoreStore,
    query: String, search: (String) -> Unit, start: (Course) -> Unit, end: () -> Unit, resume: () -> Unit, edit: (Course?) -> Unit) {
    if (book.courses.isNotEmpty()) LocationScreen(activity, automatic = true)
    val location = activity.location
    val accuracy = activity.accuracy
    val groups = remember(book, location, accuracy) { book.courseGroups(location, accuracy) }
    val playing = round?.course?.id
    val personalIds = groups.personal.filter { it.id != playing }.map { it.id }
    val exploreIds = groups.explore.map { it.id }
    val personalOrder = rememberReorder(state, personalIds) { from, to -> store.change { it.movingCourse(personalIds, from, to) } }
    val exploreOrder = rememberReorder(state, exploreIds) { from, to -> store.change { it.movingCourse(exploreIds, from, to) } }
    fun matches(c: Course) = query.isBlank() || "${c.name} ${c.area} ${c.availableLayouts.joinToString { c.layoutLabel(it) }}".contains(query.trim(), ignoreCase = true)
    val personal = groups.personal.filter(::matches)
    val explore = groups.explore.filter(::matches)
    val picked = pickedFeedback()
    Column(Modifier.fillMaxSize()) {
    if (book.courses.size > 8 || query.isNotEmpty()) SearchField(query, search, uiText("Find course", "Sök bana"), Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, bottom = 6.dp))
    LazyColumn(Modifier.weight(1f).reorderable(personalOrder, query.isBlank(), picked).reorderable(exploreOrder, query.isBlank(), picked), state = state,
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        activity.locationError?.let { message -> item(key = "location-error") {
            Notice(message.message, message.action, activity::recoverLocation)
        } }
        if (personal.isEmpty() && explore.isEmpty() && query.isNotBlank()) item(key = "no-matches") {
            Text((if (AppLanguage.swedish) "Inga banor matchar ”$query”" else "No courses match “$query”"), Modifier.padding(vertical = 8.dp), color = Quiet)
        }
        items(personal, key = { it.id }) { c ->
            Box(if (c.id == playing || query.isNotBlank()) Modifier else Modifier.reorderItem(personalOrder, c.id, c.name)) {
                CourseTile(c, round?.takeIf { it.course.id == c.id }, round != null, c.isNearby(location, accuracy),
                    start = { start(c) }, resume = resume, edit = { edit(c) }, end = end, star = { store.star(c) },
                    selectLayout = { store.selectLayout(c, it) })
            }
        }
        item(key = "add-course") { AddRow(if (book.draft != null) uiText("Continue course setup", "Fortsätt redigera banan") else uiText("Add course", "Lägg till bana")) { edit(null) } }
        if (explore.isNotEmpty()) item(key = "explore-divider") {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(uiText("Explore courses", "Utforska banor"), Modifier.padding(end = 14.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Quiet)
                HorizontalDivider(Modifier.weight(1f), color = Hairline)
            }
        }
        items(explore, key = { it.id }) { c ->
            Box(if (query.isNotBlank()) Modifier else Modifier.reorderItem(exploreOrder, c.id, c.name)) {
                CourseTile(c, null, round != null, false, start = { start(c) }, resume = resume, edit = { edit(c) },
                    end = end, star = { store.star(c) }, selectLayout = { store.selectLayout(c, it) })
            }
        }
    }
    }
}

/** The last row of a list: a disc button and what it adds. */
@Composable private fun AddRow(label: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Card).clickable(onClickLabel = label, onClick = action)
        .semantics(mergeDescendants = true) { contentDescription = "+ $label"; role = Role.Button }
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        DiscButton(Mark.Plus, label, size = 48.dp, action = action)
        Text(label, Modifier.padding(start = 14.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Favourite and edit, level with the course's name. */
@Composable private fun CourseTools(c: Course, star: () -> Unit, edit: () -> Unit) {
    Tool(if (c.starred) Mark.StarFilled else Mark.Star, if (c.starred) (if (AppLanguage.swedish) "Ta bort ${c.name} från favoriter" else "Unstar ${c.name}") else (if (AppLanguage.swedish) "Lägg till ${c.name} i favoriter" else "Star ${c.name}"),
        accent = DiscTop, action = star)
    Tool(Mark.Pen, (if (AppLanguage.swedish) "Redigera ${c.name}" else "Edit ${c.name}"), action = edit)
}

/**
 * One course. The course in play is a card in its hole's colour with the ring pattern and the
 * Continue bar attached underneath. Every other course is a soft panel with a compact Start,
 * which is only ink while there is no round to continue.
 */
@Composable private fun CourseTile(c: Course, active: Round?, hasRound: Boolean, nearby: Boolean,
    start: () -> Unit, resume: () -> Unit, edit: () -> Unit, end: () -> Unit, star: () -> Unit, selectLayout: (String) -> Unit) {
    val playing = active?.course ?: c
    val details = "${playing.displayLayout} · ${holeCount(playing.pars.size)}" + if (playing.parsVerified) " · par ${playing.par}" else uiText(" · pars unverified", " · par ej kontrollerat")
    if (active != null) Column(Modifier.fillMaxWidth().clip(Card)) {
        Box(Modifier.fillMaxWidth().background(holeColor(active.hole))) {
            Rings(Modifier.matchParentSize())
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 7.dp)) {
                        Text(playing.name, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                        Text(details, Modifier.padding(top = 2.dp), fontSize = 15.sp, color = Ink.copy(alpha = .7f))
                    }
                    if (!active.resumed) CourseTools(c, star, edit)
                }
                // The figures and End round stand on one baseline.
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Reading(uiText("Hole", "Hål"), "${active.hole + 1}", 46.sp)
                    Reading("Par", "${active.course.pars[active.hole]}", 30.sp, Modifier.padding(start = 20.dp))
                    Spacer(Modifier.weight(1f))
                    QuietAction(uiText("End round", "Avsluta rundan"), Modifier.alignByBaseline(), action = end)
                }
            }
        }
        Action(uiText("Continue", "Fortsätt"), Modifier.fillMaxWidth().semantics { contentDescription = uiText("Continue round", "Fortsätt rundan") }, disc = true,
            shape = RoundedCornerShape(0.dp), action = resume)
    } else Column(Modifier.fillMaxWidth().panel().padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 9.dp)) {
                Text(c.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (c.area.isNotBlank() || nearby) Text(listOfNotNull(c.area.takeIf { it.isNotBlank() }, uiText("Nearby", "I närheten").takeIf { nearby }).joinToString(" · "),
                    Modifier.padding(top = 2.dp), fontSize = 15.sp, color = Quiet)
            }
            CourseTools(c, star, edit)
        }
        @Composable fun go() {
            val label = if (!c.parsVerified) uiText("Check pars", "Kontrollera par") else if (hasRound) uiText("Start new", "Starta ny") else uiText("Start", "Starta")
            // Checking pars opens the editor, so it carries the editor's pencil rather than a throw.
            Action(label, Modifier.semantics {
                contentDescription = if (!c.parsVerified) (if (AppLanguage.swedish) "Kontrollera par för ${c.name}" else "Check pars for ${c.name}") else if (hasRound) (if (AppLanguage.swedish) "Avsluta pågående runda och starta ${c.name}, ${c.displayLayout}" else "Stop current round and start ${c.name}, ${c.displayLayout}") else (if (AppLanguage.swedish) "Starta ${c.name}, ${c.displayLayout}" else "Start ${c.name}, ${c.displayLayout}")
            }, disc = c.parsVerified, mark = Mark.Pen.takeIf { !c.parsVerified }, compact = true,
                containerColor = if (hasRound || !c.parsVerified) Plate else Ink, action = if (c.parsVerified) start else edit)
        }
        // The layout, its holes and Start belong together. Give the text its own line when a longer
        // label or larger type would squeeze it.
        if (c.parsVerified && LocalDensity.current.fontScale <= 1.3f) Row(Modifier.fillMaxWidth().padding(top = 2.dp, end = 12.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                LayoutPicker(c, selectLayout, Modifier.fillMaxWidth())
                ParProfile(c.pars, Modifier.padding(top = 8.dp))
            }
            go()
        } else {
            LayoutPicker(c, selectLayout, Modifier.fillMaxWidth().padding(end = 12.dp, top = 2.dp))
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 12.dp), verticalAlignment = Alignment.Bottom) {
                if (c.parsVerified) ParProfile(c.pars, Modifier.weight(1f).padding(end = 12.dp)) else Spacer(Modifier.weight(1f))
                go()
            }
        }
    }
}

/** The layout selection sits with the course and drives its profile and Start action. */
@Composable fun LayoutPicker(course: Course, select: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember(course.id) { mutableStateOf(false) }
    val options = course.availableLayouts
    if (options.size == 1) {
        Text("${course.displayLayout} · ${holeCount(course.pars.size)} · " + if (course.parsVerified) "par ${course.par}" else uiText("pars unverified", "par ej kontrollerat"),
            modifier, fontSize = 15.sp, color = Quiet)
        return
    }
    Box(modifier) {
        // The text starts on this shape's edge, so a rounder corner would clip a wrapped first line.
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = uiText("Choose layout", "Välj slinga"), onClick = { expanded = true })
            .semantics(mergeDescendants = true) { contentDescription = (if (AppLanguage.swedish) "Slinga på ${course.name}: ${course.displayLayout}, ${course.pars.size} hål, par ${course.par}" else "Layout for ${course.name}: ${course.displayLayout}, ${holeCount(course.pars.size)}, par ${course.par}") }
            .heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${course.displayLayout}· ${holeCount(course.pars.size)} · " + if (course.parsVerified) "par ${course.par}" else uiText("pars unverified", "par ej kontrollerat"),
                Modifier.weight(1f, fill = false), fontSize = 15.sp, color = Quiet)
            Glyph(Mark.Chevron, Quiet, Modifier.padding(start = 6.dp).size(14.dp))
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.widthIn(min = 280.dp, max = 360.dp), shape = Soft, containerColor = Plate) {
            options.forEach { layout ->
                DropdownMenuItem(text = {
                    Column {
                        Text(course.layoutLabel(layout), fontSize = 18.sp, fontWeight = if (layout.id == course.layoutId) FontWeight.Bold else FontWeight.Normal)
                        Text("${holeCount(layout.pars.size)} · " + if (layout.parsVerified) "par ${layout.par}" else uiText("pars unverified", "par ej kontrollerat"), fontSize = 15.sp, color = Quiet)
                    }
                }, trailingIcon = { if (layout.id == course.layoutId) Glyph(Mark.Check, Ink, Modifier.size(20.dp)) },
                    modifier = Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "${course.layoutLabel(layout)}, ${layout.pars.size} hål, par ${layout.par}" else "${course.layoutLabel(layout)}, ${holeCount(layout.pars.size)}, par ${layout.par}") },
                    onClick = { expanded = false; select(layout.id) })
            }
        }
    }
}

@Composable private fun PlayersTab(book: Book, query: String, search: (String) -> Unit, state: androidx.compose.foundation.lazy.LazyListState,
    store: ScoreStore, open: (String) -> Unit) {
    val roster = book.roster
    Column(Modifier.fillMaxSize().padding(horizontal = Gutter)) {
        if (roster.size > 5) SearchField(query, search, uiText("Find player", "Sök spelare"), Modifier.fillMaxWidth().padding(bottom = 6.dp))
        val playerOrder = rememberReorder(state, roster.map { it.id }) { from, to ->
            store.change { it.movingPlayer(from, to) }
        }
        val picked = pickedFeedback()
        // Hold a player and drag to reorder (not while a search filters the list).
        LazyColumn(Modifier.weight(1f).reorderable(playerOrder, query.isBlank(), picked), state = state,
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (roster.isEmpty()) item { EmptyState(uiText("Who’s playing?", "Vilka spelar?"), uiText("Add the people you play with. Tick one as you, and rounds start with you.", "Lägg till dem du spelar med. Markera dig själv så är du med från start.")) }
            items(roster.filter { it.name.contains(query, true) }, key = { it.id }) { p ->
                val s = stats(p.id, book.rounds)
                // Each player on their own tint, as in the round and on the scorecard.
                Box(Modifier.reorderItem(playerOrder, p.id, p.name.ifBlank { uiText("New player", "Ny spelare") })) {
                    Row(Modifier.fillMaxWidth().panel(playerTint(book.players.tintSlot(p.id))).clickable { open(p.id) }
                        .padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name.ifBlank { "?" }, Plate)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Row {
                                Text(p.name.ifBlank { uiText("New player", "Ny spelare") }, Modifier.weight(1f, fill = false).alignByBaseline(), fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                                if (p.id == book.me) Label(uiText("Me", "Jag"), Modifier.alignByBaseline().padding(start = 10.dp, end = if (s.best != null) 10.dp else 0.dp))
                            }
                            Text(playerSummary(s.rounds, s.birdies), Modifier.padding(top = 1.dp), fontSize = 15.sp, color = Quiet)
                        }
                        s.best?.let { Column(horizontalAlignment = Alignment.End) { Text(relativeText(it), fontSize = 28.sp, fontWeight = FontWeight.Bold, style = tightFigures(26.sp)); Label(uiText("Best", "Bäst"), Modifier.padding(top = 3.dp), color = Quiet) } }
                    }
                }
            }
            item { AddRow(uiText("Add player", "Lägg till spelare")) { store.addPlayer()?.let { open(it.id) } } }
        }
    }
}

@Composable fun Profile(player: Player, book: Book, rename: (String) -> Unit, history: (String) -> Unit, back: () -> Unit,
    setMe: (Boolean) -> Unit = {}, delete: () -> Unit = {}) {
    val nameFocus = remember { FocusRequester() }
    var editingName by remember(player.id) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    LaunchedEffect(player.id) { if (player.name.isBlank() && state.firstVisibleItemIndex == 0) nameFocus.requestFocus() }
    val name = player.name.ifBlank { uiText("this player", "den här spelaren") }
    PageHeader(tabLabel("Players"), back) {
        Box {
            Tool(Mark.Settings, uiText("Player settings", "Spelarinställningar")) { menu = true }
            DropdownMenu(menu, { menu = false }, shape = Soft, containerColor = Plate) {
                MenuItem(uiText("Delete player", "Ta bort spelare"), danger = true) { menu = false; confirm = true }
            }
        }
    }
    if (confirm) Confirm((if (AppLanguage.swedish) "Ta bort $name?" else "Delete $name?"), uiText("They leave the Players list. Rounds they played keep their scores.", "Spelaren tas bort från spelarlistan. Resultaten finns kvar i tidigare rundor."), uiText("Delete", "Ta bort"),
        { confirm = false }) { confirm = false; delete() }
    val s = stats(player.id, book.rounds)
    val played = remember(book.rounds, player.id) { book.rounds.asReversed().filter { player.id in it.players } }
    val differingPars = remember(played, AppLanguage.swedish) { played.layoutsWithDifferentPars() }
    val index = book.players.tintSlot(player.id)
    LazyColumn(state = state, contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            // Share a column for the avatar and Me only when a word would otherwise split.
            Layout(content = {
                Avatar(player.name.ifBlank { "?" }, playerTint(index), size = 56.dp)
                Field(player.name, rename, uiText("Player name", "Spelarens namn"), Modifier.padding(start = 14.dp, end = 12.dp)
                    .focusRequester(nameFocus).onFocusChanged { editingName = it.isFocused }, size = 28, singleLine = editingName,
                    options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    actions = KeyboardActions(onDone = { focusManager.clearFocus() }))
                // Only one player can be "me"; turning it on here moves the mark from anyone else.
                MeChip(player.id == book.me, change = setMe)
            }) { (avatar, field, me), constraints ->
                val width = constraints.maxWidth
                val icon = avatar.measure(constraints)
                val chip = me.measure(constraints)
                val inline = width - icon.width - chip.width
                val stack = field.minIntrinsicWidth(constraints.maxHeight) > inline
                val side = if (stack) maxOf(icon.width, chip.width) else icon.width
                val nameWidth = if (stack) width - side else inline
                val entry = field.measure(constraints.copy(maxWidth = nameWidth.coerceAtLeast(0)))
                val gap = 8.dp.roundToPx()
                val identityHeight = if (stack) icon.height + gap + chip.height else maxOf(icon.height, chip.height)
                val h = maxOf(identityHeight, entry.height)
                layout(width, h) {
                    val top = (h - identityHeight) / 2
                    icon.placeRelative((side - icon.width) / 2, if (stack) top else (h - icon.height) / 2)
                    entry.placeRelative(side, (h - entry.height) / 2)
                    if (stack) chip.placeRelative((side - chip.width) / 2, top + icon.height + gap)
                    else chip.placeRelative(width - chip.width, (h - chip.height) / 2)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().panel(playerTint(index)).padding(20.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(s.rounds.toString(), uiText("Finished", "Färdigspelade"))
                    Stat(s.average?.let { "%.1f".format(AppLanguage.locale, it) } ?: "—", uiText("Avg. strokes", "Kast i snitt"))
                    Stat(s.best?.let(::relativeText) ?: "—", uiText("Best to par", "Bäst mot par"))
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 20.dp)) {
                    val cols = if (maxWidth >= 260.dp * LocalDensity.current.fontScale) 4 else 2
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = cols, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ResultCount(s.eagles, "Eagles+", Result.Eagle, Modifier.weight(1f))
                        ResultCount(s.birdies, "Birdies", Result.Birdie, Modifier.weight(1f))
                        ResultCount(s.pars, uiText("Pars", "Par"), Result.Par, Modifier.weight(1f))
                        ResultCount(s.bogeys, "Bogeys+", Result.Bogey, Modifier.weight(1f))
                    }
                }
            }
        }
        if (played.isEmpty()) item { Text(uiText("Finished rounds will appear here.", "Här visas färdigspelade rundor."), color = Quiet, fontSize = 17.sp) }
        else item { Label(uiText("Rounds", "Rundor"), Modifier.padding(top = 8.dp), color = Quiet) }
        items(played, key = { it.id }) { r -> RoundHistoryRow(r, book.players, r.course.historyLabel in differingPars, player.id) { history(r.id) } }
    }
}
@Composable private fun Stat(value: String, label: String) {
    Column { Text(value, fontSize = 32.sp, fontWeight = FontWeight.Bold, style = Figures); Text(label, Modifier.padding(top = 2.dp), color = Quiet, fontSize = 14.sp) }
}
/** A count inside the mark and colour that result has on the scorecard. */
@Composable private fun ResultCount(count: Int, label: String, result: Result, modifier: Modifier = Modifier) {
    val box = 54.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(box).scoreMark(result.difference, result.color), contentAlignment = Alignment.Center) {
            Text("$count", fontSize = 23.sp, fontWeight = FontWeight.Bold, style = Figures, maxLines = 1, softWrap = false)
        }
        Text(label, Modifier.padding(top = 6.dp), fontSize = 13.sp, color = Ink.copy(alpha = .72f), maxLines = 1)
    }
}
fun date(time: Long): String = SimpleDateFormat("d MMM yyyy", AppLanguage.locale).format(Date(time))

/** The same played round keeps its identity and navigation in History and a player's profile. */
@Composable private fun RoundHistoryRow(round: Round, players: List<Player>, showPar: Boolean, player: String? = null, open: () -> Unit) {
    val day = remember(round.started, AppLanguage.locale) { SimpleDateFormat("d", AppLanguage.locale).format(Date(round.started)) }
    val month = remember(round.started, AppLanguage.locale) { SimpleDateFormat("MMM", AppLanguage.locale).format(Date(round.started)) }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = uiText("Open scorecard", "Öppna scorekort"), onClick = open).padding(vertical = 14.dp), verticalAlignment = Alignment.Top) {
        // A date stub, like the corner of a printed card: the month in its ink header row.
        Column(Modifier.width(48.dp).clip(RoundedCornerShape(12.dp)).background(Panel), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(month.trimEnd('.').uppercase(AppLanguage.locale), Modifier.fillMaxWidth().background(Ink).padding(vertical = 3.dp).semantics { contentDescription = month },
                color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, textAlign = TextAlign.Center, maxLines = 1)
            Text(day, Modifier.padding(top = 6.dp, bottom = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, style = tightFigures(22.sp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(round.course.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            val year = SimpleDateFormat("yyyy", AppLanguage.locale).format(Date(round.started))
            val par = if (showPar) " · par ${round.course.par}" else ""
            Text("${round.course.displayLayout}$par · $year", Modifier.padding(top = 1.dp), fontSize = 15.sp, color = Quiet)
            if (round.finished == null) {
                val count = "${round.recorded.size}/${round.course.pars.size}"
                Text(if (AppLanguage.swedish) "$count hål" else "$count holes", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            if (player != null) FlowRow(Modifier.padding(top = 8.dp), itemVerticalAlignment = Alignment.Bottom) {
                Text(relativeText(round.relative(player)), fontSize = 22.sp, fontWeight = FontWeight.Bold, style = Figures)
                round.extraProgress(player)?.let { Text("(${holeCount(it)})", Modifier.padding(start = 5.dp), fontSize = 15.sp, color = Quiet) }
                Text((if (AppLanguage.swedish) "${round.recordedTotal(player)} totalt" else "${round.recordedTotal(player)} total"), Modifier.padding(start = 8.dp), fontSize = 16.sp, color = Quiet, style = Figures)
            }
            else {
                val labels = remember(players, round.players, AppLanguage.swedish) { players.labels(round.players) }
                FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    round.players.sortedBy { round.recordedTotal(it) }.forEach { id ->
                        Row {
                            Text(labels.getValue(id).full, Modifier.weight(1f, fill = false).alignByBaseline(), fontSize = 15.sp)
                            Text(relativeText(round.relative(id)), Modifier.alignByBaseline().padding(start = 5.dp), fontSize = 20.sp,
                                fontWeight = FontWeight.Bold, style = Figures)
                            round.extraProgress(id)?.let { Text("(${holeCount(it)})", Modifier.alignByBaseline().padding(start = 5.dp), fontSize = 15.sp, color = Quiet) }
                        }
                    }
                }
            }
        }
    }
    Rule()
}

/**
 * A round as a printed scorecard: fixed blocks of nine holes, hole numbers and par on top, then
 * one row per player. Each entered score sits on its result colour inside its mark. Tap a score
 * to adjust it directly underneath that player's row; changes save immediately.
 */
@Composable fun Scorecard(round: Round, players: List<Player>, back: () -> Unit, jump: ((Int) -> Unit)? = null, delete: (() -> Unit)? = null,
    activeCourse: String? = null, resume: (() -> Unit)? = null, clear: ((String, Int) -> Unit)? = null,
    change: (String, Int, Int) -> Unit) {
    val labels = remember(players, round.players, AppLanguage.swedish) { players.labels(round.players) }
    fun name(id: String) = labels.getValue(id).full
    var selectedPlayer by rememberSaveable(round.id) { mutableStateOf<String?>(null) }
    var selectedHole by rememberSaveable(round.id) { mutableIntStateOf(-1) }
    var menu by remember { mutableStateOf(false) }
    BackHandler(selectedPlayer != null) { selectedPlayer = null; selectedHole = -1 }
    val pars = round.course.pars
    val scroll = rememberScrollState()
    // Reserve this line throughout an edit, including the last blank on a partial card.
    val showProgress = rememberSaveable(round.id) { round.finished == null }
    Column(Modifier.fillMaxSize()) {
        PageHeader(round.course.name, back, subtitle = {
            Text("${round.course.displayLayout} · ${date(round.started)}", color = Quiet, fontSize = 16.sp)
            if (showProgress) Text(uiText("${round.recorded.size} of ${holeCount(pars.size)}", "${round.recorded.size} av ${pars.size} hål"),
                color = Quiet, fontSize = 16.sp)
        }) {
            if (delete != null) Box {
                Tool(Mark.Settings, uiText("Round settings", "Inställningar för rundan")) { menu = true }
                DropdownMenu(menu, { menu = false }, shape = Soft, containerColor = Plate) {
                    MenuItem(uiText("Delete round", "Ta bort runda"), danger = true) { menu = false; delete() }
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = Gutter)) {
            // Continuing is a separate action. A long conflict message must not collapse
            // above the keys when the last missing score completes the card.
            if (resume != null && showProgress && selectedPlayer == null) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (round.finished == null && round.players.isNotEmpty() && round.recorded.size < pars.size) {
                        if (activeCourse == null) QuietAction(if (AppLanguage.swedish) "Fortsätt på hål ${round.frontier + 1}" else "Continue at hole ${round.frontier + 1}", Modifier.offset(x = (-12).dp), action = resume)
                        else Text(if (AppLanguage.swedish) "Avbruten runda. Avsluta $activeCourse innan du fortsätter här." else "Partial round. End $activeCourse before continuing here.",
                            fontSize = 15.sp, color = Quiet)
                    } else if (round.finished != null) Text(uiText("Round complete", "Rundan är klar"), fontSize = 16.sp)
                }
            }
            // Capacity depends on the maximum possible value, never on this tap's result.
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp)) {
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val minCard = remember(measurer, density, pars.size) {
                    val digits = "8".repeat((pars.size * 30).toString().length)
                    val relativeWidth = listOf("+", "−").maxOf { sign ->
                        measurer.measure(sign + digits, Figures.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold)).size.width
                    }
                    val strokesWidth = measurer.measure(digits, Figures.copy(fontSize = 15.sp)).size.width
                    with(density) { (relativeWidth + strokesWidth).toDp() + 32.dp }
                }
                val columns = ((maxWidth + 8.dp) / (minCard + 8.dp)).toInt().coerceIn(1, 4)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    round.players.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { id ->
                                val identity = labels.getValue(id)
                                // The same tint as this player's row in the card below.
                                val card = Modifier.weight(1f).clip(Soft).background(playerTint(identity.slot)).padding(horizontal = 12.dp, vertical = 10.dp)
                                @Composable fun totals() {
                                    Row(Modifier.padding(top = 4.dp)) {
                                        Text(relativeText(round.relative(id)), Modifier.alignByBaseline(), fontSize = 30.sp, fontWeight = FontWeight.Bold, style = tightFigures(26.sp))
                                        Text("${round.recordedTotal(id)}", Modifier.alignByBaseline().padding(start = 6.dp), fontSize = 15.sp, color = Quiet, style = Figures)
                                    }
                                }
                                if (columns == 1) Row(card, verticalAlignment = Alignment.CenterVertically) {
                                    PlayerName(identity, 15.sp, Modifier.weight(1f).padding(end = 8.dp), FontWeight.SemiBold)
                                    totals()
                                } else Column(card) {
                                    PlayerName(identity, 15.sp, weight = FontWeight.SemiBold)
                                    totals()
                                }
                            }
                        }
                    }
                }
            }
            val side = 40.dp
            val tot = 38.dp
            // Keep the printed nine-hole grouping at every screen width. Selecting a cell
            // reveals full-width controls, so adjustments do not use tiny +/- grid buttons.
            val perRow = 9
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                pars.indices.chunked(perRow).forEach { block ->
                    val currentBlock = remember { BringIntoViewRequester() }
                    var grid by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    LaunchedEffect(round.id) { if (selectedPlayer == null && jump != null && round.hole in block) currentBlock.bringIntoView() }
                    Column(Modifier.fillMaxWidth().bringIntoViewRequester(currentBlock).onPlaced { grid = it }
                        .clip(RoundedCornerShape(16.dp)).background(Plate)
                        .border(1.dp, Hairline, RoundedCornerShape(16.dp))) {
                        Row(Modifier.fillMaxWidth().height(if (jump != null) 46.dp else 34.dp).background(Ink), verticalAlignment = Alignment.CenterVertically) {
                            Text(uiText("Hole", "Hål"), Modifier.width(side).padding(start = 8.dp), fontSize = 12.sp, color = Color.White.copy(alpha = .7f))
                            block.forEach { i ->
                                val current = jump != null && i == round.hole
                                Box(Modifier.weight(1f).fillMaxHeight()
                                    .then(if (jump != null) Modifier.clickable(onClickLabel = (if (AppLanguage.swedish) "Öppna hål ${i + 1}" else "Open hole ${i + 1}")) { jump(i) } else Modifier)
                                    .semantics { contentDescription = (if (AppLanguage.swedish) "Hål ${i + 1}" else "Hole ${i + 1}") + if (current) uiText(", current", ", aktuellt") else "" }, contentAlignment = Alignment.Center) {
                                    Text("${i + 1}", Modifier.requiredSize(28.dp)
                                        .then(if (current) Modifier.background(DiscTop, CircleShape) else Modifier)
                                        .wrapContentHeight(), textAlign = TextAlign.Center, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                        color = if (current) Ink else Color.White, style = Figures)
                                }
                            }
                            repeat(perRow - block.size) { Spacer(Modifier.weight(1f)) }
                            Text("Tot", Modifier.width(tot), fontSize = 12.sp, color = Color.White.copy(alpha = .7f), textAlign = TextAlign.Center)
                        }
                        Row(Modifier.fillMaxWidth().height(28.dp).background(Panel), verticalAlignment = Alignment.CenterVertically) {
                            Text("Par", Modifier.width(side).padding(start = 8.dp), fontSize = 12.sp, color = Quiet)
                            block.forEach { i ->
                                val old = round.parChanges[i]
                                Text("${pars[i]}" + if (old != null) "*" else "", Modifier.weight(1f)
                                    .background(if (old != null) CourseEditHighlight else Color.Transparent)
                                    .semantics { if (old != null) contentDescription = (if (AppLanguage.swedish) "Hål ${i + 1}: par ändrat från $old till ${pars[i]}" else "Hole ${i + 1}: par changed from $old to ${pars[i]}") },
                                    textAlign = TextAlign.Center, fontSize = 15.sp, color = if (old != null) Ink else Quiet, style = Figures)
                            }
                            repeat(perRow - block.size) { Spacer(Modifier.weight(1f)) }
                            Text("${block.sumOf { pars[it] }}", Modifier.width(tot), fontSize = 15.sp, color = Quiet, style = Figures, textAlign = TextAlign.Center)
                        }
                        round.players.forEachIndexed { p, id ->
                            if (p > 0) HorizontalDivider(color = Plate, thickness = 1.dp)
                            // The player's tint runs along the whole row; scores sit on it in their marks.
                            Row(Modifier.fillMaxWidth().height(46.dp).background(playerTint(labels.getValue(id).slot)), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(side).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    PlayerName(labels.getValue(id), 14.sp, codeOnly = true)
                                }
                                block.forEach { i ->
                                    val score = round.scores[id]?.getOrNull(i)
                                    val selected = selectedPlayer == id && selectedHole == i
                                    // Let the selection frame use the horizontal gutter around a double ring.
                                    // Keep the padding inside that frame so hit testing stays on the same cell.
                                    val frame = if (selected) Modifier.border(2.dp, Ink, RoundedCornerShape(8.dp)) else Modifier
                                    val doubleRing = score != null && score <= pars[i] - 2
                                    Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp)
                                        .then(if (doubleRing) frame else Modifier).padding(horizontal = 1.5.dp).clip(RoundedCornerShape(8.dp))
                                        .then(if (score != null && i in round.parChanges) Modifier.drawBehind {
                                            drawRect(CourseEditHighlight, Offset(0f, size.height - 4.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 4.dp.toPx()))
                                        } else Modifier)
                                        .then(if (doubleRing) Modifier else frame)
                                        .clickable(onClickLabel = (if (AppLanguage.swedish) "Ändra resultat för ${name(id)}, hål ${i + 1}" else "Change ${name(id)}, hole ${i + 1}")) { selectedPlayer = id; selectedHole = i },
                                        contentAlignment = Alignment.Center) {
                                        if (score == null) Box(Modifier.size(4.dp).background(Quiet.copy(alpha = .55f), CircleShape).semantics { contentDescription = (if (AppLanguage.swedish) "${name(id)}, hål ${i + 1}: inte spelat" else "${name(id)}, hole ${i + 1}: unplayed") })
                                        else CardScoreMark(score, pars[i], selected, Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "${name(id)}, hål ${i + 1}: $score, ${scoreName(score, pars[i])}" else "${name(id)}, hole ${i + 1}: $score, ${scoreName(score, pars[i])}") +
                                            (round.parChanges[i]?.let { (if (AppLanguage.swedish) ", justerat när par ändrades från $it till ${pars[i]}" else ", adjusted after par changed from $it to ${pars[i]}") } ?: "") })
                                    }
                                }
                                repeat(perRow - block.size) { Spacer(Modifier.weight(1f)) }
                                Text("${block.sumOf { round.scores[id]?.getOrNull(it) ?: 0 }}", Modifier.width(tot), fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold, style = Figures, textAlign = TextAlign.Center)
                            }
                            if (selectedPlayer == id && selectedHole in block) {
                                val adjustment = remember { BringIntoViewRequester() }
                                var throughActions by remember { mutableStateOf<Rect?>(null) }
                                // Keep the hole numbers if only the editor's trailing whitespace would be clipped.
                                LaunchedEffect(selectedPlayer, selectedHole, scroll.viewportSize, throughActions?.width) {
                                    val bounds = throughActions ?: return@LaunchedEffect
                                    if (scroll.viewportSize == 0) return@LaunchedEffect
                                    if (bounds.height <= scroll.viewportSize) currentBlock.bringIntoView(bounds)
                                    else adjustment.bringIntoView()
                                }
                                Column(Modifier.fillMaxWidth().bringIntoViewRequester(adjustment).background(Panel).padding(12.dp)) {
                                    val entered = round.scores[id]?.getOrNull(selectedHole)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                                            Text(name(id), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                                            Text(if (AppLanguage.swedish) "Hål ${selectedHole + 1} · par ${pars[selectedHole]}" else "Hole ${selectedHole + 1} · par ${pars[selectedHole]}",
                                                color = Quiet, fontSize = 16.sp)
                                            round.parChanges[selectedHole]?.let { old ->
                                                Text((if (AppLanguage.swedish) "Par $old → ${pars[selectedHole]} · resultatet i förhållande till par är oförändrat" else "Par $old → ${pars[selectedHole]} · score kept relative to par"), fontSize = 14.sp, color = Quiet)
                                            }
                                        }
                                        Tool(Mark.Close, uiText("Close score adjustment", "Stäng resultatjustering")) { selectedPlayer = null; selectedHole = -1 }
                                    }
                                    Stepper(round.score(id, selectedHole), pars[selectedHole],
                                        (if (AppLanguage.swedish) "Färre kast för ${name(id)} på hål ${selectedHole + 1}" else "Fewer strokes for ${name(id)} on hole ${selectedHole + 1}"), (if (AppLanguage.swedish) "Fler kast för ${name(id)} på hål ${selectedHole + 1}" else "More strokes for ${name(id)} on hole ${selectedHole + 1}"),
                                        round.scoreDescription(name(id), id, selectedHole), Modifier.fillMaxWidth().padding(top = 8.dp),
                                        height = 64.dp, keyWidth = 72.dp, fontSize = 32.sp, entered = entered != null) { delta -> change(id, selectedHole, delta) }
                                    // A repeated tap must never land on another action. Keep opposite actions
                                    // on separate sides below the keys and keep the result out of the header.
                                    Row(Modifier.fillMaxWidth().heightIn(min = if (LocalDensity.current.fontScale > 1.2f || AppLanguage.swedish) 84.dp else 48.dp)
                                        .wrapContentHeight().onPlaced { actions ->
                                            grid?.let { blockLayout ->
                                                val bottom = blockLayout.localBoundingBoxOf(actions, clipBounds = false).bottom
                                                throughActions = Rect(0f, 0f, blockLayout.size.width.toFloat(), bottom)
                                            }
                                        },
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) {
                                            if (entered == null) QuietAction(uiText("Record par", "Registrera par")) { change(id, selectedHole, 0) }
                                            else Text(result(entered, pars[selectedHole]).label, Modifier.padding(start = 4.dp), color = Quiet, fontSize = 16.sp)
                                        }
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                                            if (clear != null && entered != null && round.finished == null)
                                                QuietAction(uiText("Clear score", "Rensa resultat")) { clear(id, selectedHole) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            ScoreLegend(Modifier.padding(top = 18.dp))
            Column(Modifier.padding(top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (round.parChanges.isNotEmpty()) Text(uiText("* Par changed during this round; entered scores stay relative to par.", "* Par ändrades under rundan. Registrerade resultat behåller samma avvikelse från par."), fontSize = 14.sp, color = Quiet)
                Text(if (jump != null) uiText("Only recorded scores count here. Tap a hole number to play it, a score to adjust it.", "Här räknas bara registrerade resultat. Tryck på ett hålnummer för att spela hålet eller på ett resultat för att justera det.")
                    else uiText("Tap a score to adjust it.", "Tryck på ett resultat för att justera det."), fontSize = 14.sp, color = Quiet)
            }
        }
    }
}

@Composable fun CodexPanel(cloud: ChatWorkbench, modifier: Modifier = Modifier) {
    val state by cloud.state.collectAsState()
    val context = LocalContext.current
    var browserError by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.signingIn) { Text(retainedMessage(state.status), fontSize = 16.sp); QuietAction(uiText("Cancel sign-in", "Avbryt inloggning"), Modifier.offset(x = (-12).dp), action = cloud::cancelLogin) }
        else if (!state.allowed) Action(uiText("Continue with ChatGPT", "Fortsätt med ChatGPT"), Modifier.fillMaxWidth(), enabled = !state.busy) {
            cloud.signIn(state.retryClient.ifBlank { state.active }.takeIf { it.isNotBlank() }) { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { browserError = "No browser available to sign in. Install or enable a browser, then try again."; cloud.cancelLogin() }
            }
        }
        if (state.allowed) {
            if (state.accounts.size > 1) state.accounts.forEach { account ->
                QuietAction((if (account.client == state.active) "✓ " else "") + account.displayLabel, Modifier.offset(x = (-12).dp), enabled = !state.busy, action = { cloud.select(account.client) })
            }
            var choosing by remember { mutableStateOf(false) }
            Box(Modifier.offset(x = (-12).dp)) {
                QuietAction(state.models.firstOrNull { it.slug == state.model }?.name ?: uiText("Choose model", "Välj modell"), enabled = !state.busy) { choosing = true }
                DropdownMenu(choosing, { choosing = false }) {
                    state.models.forEach { model -> DropdownMenuItem(text = { Text(model.name) }, onClick = { cloud.model(model.slug); choosing = false }) }
                }
            }
            Row(Modifier.offset(x = (-12).dp)) { QuietAction(uiText("Refresh models", "Uppdatera modellistan"), enabled = !state.busy, action = { cloud.refreshModels() }); QuietAction(uiText("Sign out", "Logga ut"), enabled = !state.busy, action = { cloud.signOut() }) }
        }
        if (state.busy) Text(retainedMessage(state.status), fontSize = 15.sp, color = Quiet)
        if (state.error.isNotBlank()) Notice("Codex: ${retainedMessage(state.error)}")
        browserError?.let { Notice(retainedMessage(it)) }
    }
}
