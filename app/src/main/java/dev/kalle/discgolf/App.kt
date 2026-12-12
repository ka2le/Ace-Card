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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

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
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    /** Removes something at once and offers Undo, so nothing needs a second confirmation step. */
    fun undoable(message: String, undo: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(message, uiText("Undo", "Ångra"), withDismissAction = true, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) undo()
        }
    }
    fun deleteRound(round: Round) {
        val removed = store.book.rounds.firstOrNull { it.id == round.id } ?: return
        val index = store.book.rounds.indexOfFirst { it.id == round.id }
        if (index < 0) return
        store.change { b -> b.copy(rounds = b.rounds.filterNot { it.id == round.id }) }
        if (store.error != null) return
        historyId = null
        undoable((if (AppLanguage.swedish) "${removed.course.name} · ${date(removed.started)} har tagits bort" else "${removed.course.name} · ${date(removed.started)} deleted")) {
            store.change { b ->
                if (b.rounds.any { it.id == removed.id }) b else b.copy(rounds = b.rounds.toMutableList().apply { add(index.coerceAtMost(size), removed) })
            }
        }
    }
    fun deletePlayer(player: Player) {
        val before = store.book
        store.change { it.withoutPlayer(player.id) }
        if (store.error != null) return
        playerId = null
        undoable((if (AppLanguage.swedish) "${player.name.ifBlank { "Spelare" }} har tagits bort" else "${player.name.ifBlank { "Player" }} deleted")) { store.change { it.restoringPlayer(player.id, before) } }
    }
    val courseList = rememberLazyListState()
    val playerList = rememberLazyListState()
    val historyList = rememberLazyListState()
    val prefs = remember { activity.getSharedPreferences("preferences", 0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        prefs.edit().putBoolean("asked-location", true).apply(); activity.locate()
    }
    fun locate(result: ((Point) -> Unit)? = null) {
        activity.locationResult = result
        prefs.edit().putBoolean("asked-location", true).apply()
        if (activity.hasLocation()) activity.locate()
        else if (activity.locationError == LocationProblem.Permission) activity.recoverLocation()
        else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    DisposableEffect(screen) { onDispose { activity.locationResult = null } }
    fun edit(c: Course?, fromRound: Boolean = false) {
        if (c != null) store.draft(book.draft?.takeIf { it.id == c.id && it.layoutId == c.layoutId } ?: c)
        else if (book.draft == null) store.draft(Course())
        editorReturn = if (fromRound) "scorecard" else "overview"
        screen = "edit"; settings = false
    }
    fun back() {
        // Valid existing courses already save in place; leaving completes their editing context.
        val draft = store.book.draft
        val returnToRound = screen == "edit" && editorReturn == "scorecard" && store.book.active != null
        if (screen == "edit" && draft != null && store.book.courses.any { it.id == draft.id } && runCatching { draft.checked() }.isSuccess && store.book.courseEditProblem(draft) == null) {
            store.saveCourse()
            if (store.error != null) return
        }
        screen = if (returnToRound) "round" else "overview"
        settings = false; playerId = null; historyId = null; liveScorecard = returnToRound
    }
    fun deleteCourse(course: Course) {
        val index = store.book.courses.indexOfFirst { it.id == course.id }
        if (index < 0) { store.change { it.copy(draft = null) }; screen = "overview"; return }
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
                Notice((if (AppLanguage.swedish) "Det gick inte att spara resultatet för $name, ${edit.intended} kast på hål ${edit.hole + 1}." else "Could not save $name’s score of ${edit.intended} on hole ${edit.hole + 1}."), uiText("Retry saving", "Försök spara igen")) { store.retryScore(edit) }
            }
        }
        when {
            liveScorecard && round != null -> Scorecard(round, book.players, { liveScorecard = false },
                change = { player, hole, delta -> store.editScore(round.id, player, hole, delta) },
                jump = { hole -> store.round { it.goTo(hole) }; liveScorecard = false })
            historyId != null -> book.rounds.firstOrNull { it.id == historyId }?.let { r ->
                Scorecard(r, book.players, { historyId = null }, delete = { deleteRound(r) }) { player, hole, delta ->
                    store.editScore(r.id, player, hole, delta, history = true)
                }
            }
            playerId != null -> book.players.firstOrNull { it.id == playerId }?.let { p ->
                Profile(p, book, { name -> store.change { b -> b.copy(players = b.players.map { if (it.id == p.id) it.copy(name = name) else it }) } },
                    { historyId = it }, { playerId = null }, setMe = { mine -> store.change { b -> b.copy(me = if (mine) p.id else b.me.takeIf { it != p.id }) } },
                    delete = { deletePlayer(p) })
            }
            screen == "udisc-import" -> UDiscImportScreen(store, { screen = "overview" }) { plan ->
                screen = "overview"
                undoable((if (AppLanguage.swedish) "${if (plan.rounds.size == 1) "En runda importerades" else "${plan.rounds.size} rundor importerades"} från UDisc" else "${plan.rounds.size} UDisc rounds imported")) {
                    store.change { current -> require(current == plan.after) { uiText("The scorebook changed after import. Undo is no longer available.", "Resultatboken har ändrats efter importen. Det går inte längre att ångra.") }; plan.before }
                }
            }
            screen == "edit" && book.draft != null -> CourseEditor(book.draft, store, cloud, activity.location, activity.locating,
                activity.locationError, { locate { point -> store.book.draft?.takeIf { it.id == book.draft.id }?.let { store.draft(it.copy(point = point)) } } }, activity::recoverLocation,
                { store.saveCourse(); if (store.error == null) back() }, ::back,
                delete = book.draft.takeIf { d -> book.courses.any { it.id == d.id } && round?.course?.id != d.id }?.let { d -> { deleteCourse(d) } })
            screen == "round" && round != null -> RoundScreen(round, book.players, store, { back() },
                { edit(book.courses.firstOrNull { it.id == round.course.id }?.let { saved ->
                    if (saved.availableLayouts.any { it.id == round.course.layoutId }) saved.selectingLayout(round.course.layoutId) else saved
                } ?: round.course, fromRound = true) },
                { liveScorecard = true }) { id -> historyId = id; screen = "overview" }
            settings -> {
                PageHeader(uiText("Settings", "Inställningar"), { settings = false })
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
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
                // ReadWings-style title with tools on the right; CloudBreak-style pill navigation at the bottom, under the thumb.
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PageTitle(tabLabel(tab), Modifier.weight(1f))
                    if (tab == "History") QuietAction(uiText("Import UDisc CSV", "Importera UDisc-CSV"), enabled = store.error == null) { screen = "udisc-import" }
                    if (tab == "Courses" && book.courses.isNotEmpty()) {
                        if (activity.locating) Text(uiText("Locating…", "Söker position…"), Modifier.padding(end = 10.dp), fontSize = 15.sp, color = Quiet)
                        else Tool(Mark.Pin, uiText("Find nearby courses", "Hitta banor i närheten"), Modifier.padding(end = 8.dp)) { locate() }
                    }
                    Tool(Mark.Settings, uiText("Settings", "Inställningar"), tile = Panel) { settings = true }
                }
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        "Courses" -> CoursesTab(book, round, activity, courseList, store, courseQuery, { courseQuery = it },
                            start = { c -> store.start(c, stopCurrent = round != null); if (store.error == null) screen = "round" },
                            resume = { screen = "round" }, edit = { edit(it) })
                        "History" -> Column(Modifier.fillMaxSize()) {
                            if (book.rounds.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HistoryFilter(tabLabel("Courses"), book.historyCourseChoices(), historyCourses, historyCourseSearch, { historyCourseSearch = it }, Modifier.weight(1f)) {
                                    historyCourses = ArrayList(it); historyList.requestScrollToItem(0)
                                }
                                HistoryFilter(tabLabel("Players"), book.historyPlayerChoices(), historyPlayers, historyPlayerSearch, { historyPlayerSearch = it }, Modifier.weight(1f)) {
                                    historyPlayers = ArrayList(it); historyList.requestScrollToItem(0)
                                }
                            }
                            val filtered = book.historyMatching(historyCourses, historyPlayers)
                            LazyColumn(Modifier.weight(1f), state = historyList, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                                if (filtered.isEmpty()) item {
                                    if (book.rounds.isEmpty()) EmptyState(uiText("No rounds yet", "Inga rundor än"), uiText("Finished and ended rounds land here, newest first.", "Avslutade rundor visas här, med den senaste först."))
                                    else EmptyState(uiText("No matching rounds", "Inga matchande rundor"), uiText("Try another course, layout or player.", "Prova en annan bana, slinga eller spelare."))
                                }
                                items(filtered, key = { it.id }) { r -> RoundHistoryRow(r, book.players, open = { historyId = r.id }) }
                            }
                        }
                        else -> PlayersTab(book, query, { query = it }, playerList, store, open = { playerId = it })
                    }
                }
                Segments(listOf("Courses", "Players", "History"), tab, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                    height = 56.dp, label = ::tabLabel) { tab = it }
            }
        }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(16.dp)) { data ->
        Snackbar(data, shape = Soft, containerColor = Ink, contentColor = Paper, actionColor = DiscTop, dismissActionContentColor = Paper)
    }
    }
}

@Composable private fun CoursesTab(book: Book, round: Round?, activity: MainActivity, state: androidx.compose.foundation.lazy.LazyListState, store: ScoreStore,
    query: String, search: (String) -> Unit, start: (Course) -> Unit, resume: () -> Unit, edit: (Course?) -> Unit) {
    val groups = book.courseGroups(activity.location, activity.accuracy)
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
    if (book.courses.size > 8 || query.isNotEmpty()) Field(query, search, uiText("Find course", "Sök bana"), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp))
    LazyColumn(Modifier.weight(1f).reorderable(personalOrder, query.isBlank(), picked).reorderable(exploreOrder, query.isBlank(), picked), state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        activity.locationError?.let { message -> item(key = "location-error") {
            Notice(message.message, message.action, activity::recoverLocation)
        } }
        if (personal.isEmpty() && explore.isEmpty() && query.isNotBlank()) item(key = "no-matches") {
            Text((if (AppLanguage.swedish) "Inga banor matchar ”$query”" else "No courses match “$query”"), Modifier.padding(8.dp), color = Quiet)
        }
        items(personal, key = { it.id }) { c ->
            Box(if (c.id == playing || query.isNotBlank()) Modifier else Modifier.reorderItem(personalOrder, c.id, c.name)) {
                CourseTile(c, round?.takeIf { it.course.id == c.id }, round != null, c.isNearby(activity.location, activity.accuracy),
                    start = { start(c) }, resume = resume, edit = { edit(c) }, end = { store.endEarly() }, star = { store.star(c) },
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
                    end = { store.endEarly() }, star = { store.star(c) }, selectLayout = { store.selectLayout(c, it) })
            }
        }
    }
    }
}

/** The last row of a list: a disc button and what it adds. */
@Composable private fun AddRow(label: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Card).clickable(onClickLabel = label, onClick = action)
        .semantics(mergeDescendants = true) { contentDescription = "+ $label"; role = Role.Button }
        .padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        DiscButton(Mark.Plus, label, size = 48.dp, action = action)
        Text(label, Modifier.padding(start = 14.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * One course. The course in play is a card in its hole's colour with the ring pattern and the
 * Continue bar attached underneath. Every other course is a soft panel with a compact Start.
 */
@Composable private fun CourseTile(c: Course, active: Round?, hasRound: Boolean, nearby: Boolean,
    start: () -> Unit, resume: () -> Unit, edit: () -> Unit, end: () -> Unit, star: () -> Unit, selectLayout: (String) -> Unit) {
    val playing = active?.course ?: c
    val details = (if (AppLanguage.swedish) "${playing.displayLayout} · ${playing.pars.size} hål" else "${playing.displayLayout} · ${playing.pars.size} holes") + if (playing.parsVerified) " · par ${playing.par}" else uiText(" · pars unverified", " · par ej kontrollerat")
    if (active != null) Column(Modifier.fillMaxWidth().clip(Card)) {
        Box(Modifier.fillMaxWidth().background(holeColor(active.hole))) {
            Rings(Modifier.matchParentSize())
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 4.dp)) {
                        Label(uiText("In play", "Pågår"), color = Ink.copy(alpha = .62f))
                        Text(c.name, Modifier.padding(top = 4.dp), fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                        Text(details, Modifier.padding(top = 2.dp), fontSize = 16.sp, color = Ink.copy(alpha = .66f))
                    }
                    Tool(if (c.starred) Mark.StarFilled else Mark.Star, if (c.starred) (if (AppLanguage.swedish) "Ta bort ${c.name} från favoriter" else "Unstar ${c.name}") else (if (AppLanguage.swedish) "Lägg till ${c.name} i favoriter" else "Star ${c.name}"), action = star)
                    Tool(Mark.More, (if (AppLanguage.swedish) "Redigera ${c.name}" else "Edit ${c.name}"), action = edit)
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp, end = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Label(uiText("Hole", "Hål"), Modifier.padding(bottom = 6.dp, end = 6.dp))
                    Text("${active.hole + 1}", fontSize = 40.sp, fontWeight = FontWeight.Bold, style = tightFigures(34.sp))
                    Label("Par", Modifier.padding(start = 16.dp, bottom = 6.dp, end = 6.dp))
                    Text("${active.course.pars[active.hole]}", fontSize = 26.sp, fontWeight = FontWeight.Bold, style = tightFigures(22.sp))
                    Spacer(Modifier.weight(1f))
                    QuietAction(uiText("End round", "Avsluta rundan"), action = end)
                }
            }
        }
        Action(uiText("Continue", "Fortsätt"), Modifier.fillMaxWidth().semantics { contentDescription = uiText("Continue round", "Fortsätt rundan") }, disc = true,
            shape = RoundedCornerShape(0.dp), action = resume)
    } else Column(Modifier.fillMaxWidth().panel().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 6.dp)) {
                Text(c.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (c.area.isNotBlank() || nearby) Text(listOfNotNull(c.area.takeIf { it.isNotBlank() }, uiText("Nearby", "I närheten").takeIf { nearby }).joinToString(" · "),
                    Modifier.padding(top = 2.dp), fontSize = 15.sp, color = Quiet)
            }
            Tool(if (c.starred) Mark.StarFilled else Mark.Star, if (c.starred) (if (AppLanguage.swedish) "Ta bort ${c.name} från favoriter" else "Unstar ${c.name}") else (if (AppLanguage.swedish) "Lägg till ${c.name} i favoriter" else "Star ${c.name}"), action = star)
            Tool(Mark.More, (if (AppLanguage.swedish) "Redigera ${c.name}" else "Edit ${c.name}"), action = edit)
        }
        LayoutPicker(c, selectLayout, Modifier.fillMaxWidth().padding(end = 12.dp, top = 6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (c.parsVerified) ParProfile(c.pars, Modifier.weight(1f).padding(end = 18.dp)) else Spacer(Modifier.weight(1f))
            val label = if (!c.parsVerified) uiText("Check pars", "Kontrollera par") else if (hasRound) uiText("Start new", "Starta ny") else uiText("Start", "Starta")
            Action(label, Modifier.semantics {
                contentDescription = if (!c.parsVerified) (if (AppLanguage.swedish) "Kontrollera par för ${c.name}" else "Check pars for ${c.name}") else if (hasRound) (if (AppLanguage.swedish) "Avsluta pågående runda och starta ${c.name}, ${c.displayLayout}" else "Stop current round and start ${c.name}, ${c.displayLayout}") else (if (AppLanguage.swedish) "Starta ${c.name}, ${c.displayLayout}" else "Start ${c.name}, ${c.displayLayout}")
            }, disc = true, compact = true, action = if (c.parsVerified) start else edit)
        }
    }
}

/** The layout selection sits with the course and drives its profile and Start action. */
@Composable fun LayoutPicker(course: Course, select: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember(course.id) { mutableStateOf(false) }
    val options = course.availableLayouts
    if (options.size == 1) {
        Text((if (AppLanguage.swedish) "${course.displayLayout} · ${course.pars.size} hål · " else "${course.displayLayout} · ${course.pars.size} holes · ") + if (course.parsVerified) "par ${course.par}" else uiText("pars unverified", "par ej kontrollerat"),
            modifier, fontSize = 16.sp, color = Quiet)
        return
    }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().clip(Soft)
            .clickable(role = Role.Button, onClickLabel = uiText("Choose layout", "Välj slinga"), onClick = { expanded = true })
            .semantics(mergeDescendants = true) { contentDescription = (if (AppLanguage.swedish) "Slinga på ${course.name}: ${course.displayLayout}, ${course.pars.size} hål, par ${course.par}" else "Layout for ${course.name}: ${course.displayLayout}, ${course.pars.size} holes, par ${course.par}") }
            .heightIn(min = 40.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text((if (AppLanguage.swedish) "${course.displayLayout} · ${course.pars.size} hål · " else "${course.displayLayout} · ${course.pars.size} holes · ") + if (course.parsVerified) "par ${course.par}" else uiText("pars unverified", "par ej kontrollerat"),
                Modifier.weight(1f, fill = false), fontSize = 16.sp, color = Quiet)
            Glyph(Mark.Chevron, Quiet, Modifier.padding(start = 6.dp).size(14.dp))
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.widthIn(min = 280.dp, max = 360.dp), shape = Soft, containerColor = Plate) {
            options.forEach { layout ->
                DropdownMenuItem(text = {
                    Column {
                        Text(course.layoutLabel(layout), fontSize = 18.sp, fontWeight = if (layout.id == course.layoutId) FontWeight.Bold else FontWeight.Normal)
                        Text((if (AppLanguage.swedish) "${layout.pars.size} hål · " else "${layout.pars.size} holes · ") + if (layout.parsVerified) "par ${layout.par}" else uiText("pars unverified", "par ej kontrollerat"), fontSize = 15.sp, color = Quiet)
                    }
                }, trailingIcon = { if (layout.id == course.layoutId) Glyph(Mark.Check, Ink, Modifier.size(20.dp)) },
                    modifier = Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "${course.layoutLabel(layout)}, ${layout.pars.size} hål, par ${layout.par}" else "${course.layoutLabel(layout)}, ${layout.pars.size} holes, par ${layout.par}") },
                    onClick = { expanded = false; select(layout.id) })
            }
        }
    }
}

@Composable private fun PlayersTab(book: Book, query: String, search: (String) -> Unit, state: androidx.compose.foundation.lazy.LazyListState,
    store: ScoreStore, open: (String) -> Unit) {
    val roster = book.roster
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (roster.size > 5) Field(query, search, uiText("Find player", "Sök spelare"), Modifier.fillMaxWidth().padding(bottom = 4.dp))
        val playerOrder = rememberReorder(state, roster.map { it.id }) { from, to ->
            // Order is kept among the visible players; deleted ones stay where they were.
            store.change { b ->
                val ids = b.roster.map { it.id }.moved(from, to)
                val removed = b.players.filter { it.removed }
                b.copy(players = ids.mapNotNull { id -> b.players.firstOrNull { it.id == id } } + removed)
            }
        }
        val picked = pickedFeedback()
        // Hold a player and drag to reorder (not while a search filters the list).
        LazyColumn(Modifier.weight(1f).reorderable(playerOrder, query.isBlank(), picked), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
            if (roster.isEmpty()) item { EmptyState(uiText("Who’s playing?", "Vilka spelar?"), uiText("Add the people you play with. Tick one as you, and rounds start with you.", "Lägg till dem du spelar med. Markera dig själv så är du med från start.")) }
            items(roster.filter { it.name.contains(query, true) }, key = { it.id }) { p ->
                val s = stats(p.id, book.rounds)
                Column(Modifier.reorderItem(playerOrder, p.id, p.name.ifBlank { uiText("New player", "Ny spelare") })) {
                    Row(Modifier.fillMaxWidth().clickable { open(p.id) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.name.ifBlank { "?" }, playerTint(roster.indexOf(p)), me = p.id == book.me)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(p.name.ifBlank { uiText("New player", "Ny spelare") }, Modifier.weight(1f, fill = false), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (p.id == book.me) Label(uiText("Me", "Jag"), Modifier.padding(start = 10.dp, bottom = 4.dp), color = Quiet)
                            }
                            Text(if (s.rounds == 0) uiText("No finished rounds", "Inga färdigspelade rundor") else (if (AppLanguage.swedish) "${s.rounds} ${if (s.rounds == 1) "runda" else "rundor"} · ${s.birdies} ${if (s.birdies == 1) "birdie" else "birdies"}" else "${s.rounds} rounds · ${s.birdies} birdies"), Modifier.padding(top = 2.dp), fontSize = 15.sp, color = Quiet)
                        }
                        s.best?.let { Column(horizontalAlignment = Alignment.End) { Text(relativeText(it), fontSize = 28.sp, fontWeight = FontWeight.Bold, style = Figures); Label(uiText("Best", "Bäst"), color = Quiet) } }
                    }
                    Rule()
                }
            }
            item { Box(Modifier.padding(top = 12.dp)) { AddRow(uiText("Add player", "Lägg till spelare")) { open(store.addPlayer().id) } } }
        }
    }
}

@Composable fun Profile(player: Player, book: Book, rename: (String) -> Unit, history: (String) -> Unit, back: () -> Unit,
    setMe: (Boolean) -> Unit = {}, delete: () -> Unit = {}) {
    val nameFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(player.id) { if (player.name.isBlank()) nameFocus.requestFocus() }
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
    val index = book.roster.indexOf(player).coerceAtLeast(0)
    LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(player.name.ifBlank { "?" }, playerTint(index), size = 56.dp)
                Field(player.name, rename, uiText("Player name", "Spelarens namn"), Modifier.weight(1f).padding(start = 14.dp, end = 12.dp).focusRequester(nameFocus), size = 28,
                    options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    actions = KeyboardActions(onDone = { focusManager.clearFocus() }))
                // Only one player can be "me"; turning it on here moves the mark from anyone else.
                MeChip(player.id == book.me, change = setMe)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().panel().padding(18.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stat(s.rounds.toString(), uiText("Finished", "Färdigspelade"))
                    Stat(s.average?.let { "%.1f".format(AppLanguage.locale, it) } ?: "—", uiText("Avg. strokes", "Kast i snitt"))
                    Stat(s.best?.let(::relativeText) ?: "—", uiText("Best to par", "Bäst mot par"))
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResultCount(s.eagles, "Eagles+", Result.Eagle.color, Modifier.weight(1f))
                    ResultCount(s.birdies, "Birdies", Result.Birdie.color, Modifier.weight(1f))
                    ResultCount(s.pars, uiText("Pars", "Par"), Result.Par.color, Modifier.weight(1f))
                    ResultCount(s.bogeys, "Bogeys+", Result.Bogey.color, Modifier.weight(1f))
                }
            }
        }
        val played = book.rounds.asReversed().filter { player.id in it.players }
        if (played.isEmpty()) item { Text(uiText("Finished rounds will appear here.", "Här visas färdigspelade rundor."), color = Quiet, fontSize = 17.sp) }
        else item { Label(uiText("Rounds", "Rundor"), Modifier.padding(top = 8.dp), color = Quiet) }
        items(played, key = { it.id }) { r -> RoundHistoryRow(r, book.players, player.id) { history(r.id) } }
    }
}
@Composable private fun Stat(value: String, label: String) {
    Column { Text(value, fontSize = 32.sp, fontWeight = FontWeight.Bold, style = Figures); Text(label, Modifier.padding(top = 2.dp), color = Quiet, fontSize = 14.sp) }
}
/** A count in its score colour, the same colour it has on the scorecard. */
@Composable private fun ResultCount(count: Int, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(Soft).background(color).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", fontSize = 24.sp, fontWeight = FontWeight.Bold, style = Figures)
        Text(label, fontSize = 13.sp, color = Ink.copy(alpha = .72f), maxLines = 1)
    }
}
fun date(time: Long): String = SimpleDateFormat("d MMM yyyy", AppLanguage.locale).format(Date(time))

/** The same played round keeps its identity and navigation in History and a player's profile. */
@Composable private fun RoundHistoryRow(round: Round, players: List<Player>, player: String? = null, open: () -> Unit) {
    val day = remember(round.started, AppLanguage.locale) { SimpleDateFormat("d", AppLanguage.locale).format(Date(round.started)) }
    val month = remember(round.started, AppLanguage.locale) { SimpleDateFormat("MMM", AppLanguage.locale).format(Date(round.started)) }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = uiText("Open scorecard", "Öppna scorekort"), onClick = open).padding(vertical = 14.dp), verticalAlignment = Alignment.Top) {
        // A date stub, like the corner of a printed card.
        Column(Modifier.width(52.dp).clip(Soft).background(Panel).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(day, fontSize = 24.sp, fontWeight = FontWeight.Bold, style = tightFigures(22.sp))
            Label(month, Modifier.padding(top = 4.dp), color = Quiet)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(round.course.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${round.course.displayLayout} · ${date(round.started)}" + if (round.finished == null) (if (AppLanguage.swedish) " · ${round.recorded.size} av ${round.course.pars.size} hål" else " · ${round.recorded.size} of ${round.course.pars.size} holes") else "",
                Modifier.padding(top = 1.dp), fontSize = 15.sp, color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (player != null) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                Text(relativeText(round.relative(player)), fontSize = 22.sp, fontWeight = FontWeight.Bold, style = Figures)
                Text((if (AppLanguage.swedish) "${round.total(player)} totalt" else "${round.total(player)} total"), Modifier.padding(start = 8.dp), fontSize = 16.sp, color = Quiet, style = Figures)
            }
            // The whole group on one row, best first, sharing the width (four per row, no scrolling).
            else round.players.sortedBy { round.total(it) }.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { id ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                            Text(players.firstOrNull { it.id == id }?.name.orEmpty().ifBlank { uiText("Player", "Spelare") }, Modifier.weight(1f, fill = false),
                                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(relativeText(round.relative(id)), Modifier.padding(start = 5.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = Figures)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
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
@Composable fun Scorecard(round: Round, players: List<Player>, back: () -> Unit, jump: ((Int) -> Unit)? = null, delete: (() -> Unit)? = null, change: (String, Int, Int) -> Unit) {
    fun name(id: String) = players.firstOrNull { it.id == id }?.name.orEmpty().ifBlank { uiText("Player", "Spelare") }
    var selectedPlayer by rememberSaveable(round.id) { mutableStateOf<String?>(null) }
    var selectedHole by rememberSaveable(round.id) { mutableIntStateOf(-1) }
    var menu by remember { mutableStateOf(false) }
    BackHandler(selectedPlayer != null) { selectedPlayer = null; selectedHole = -1 }
    val pars = round.course.pars
    Column(Modifier.fillMaxSize()) {
        PageHeader(round.course.name, back) {
            if (delete != null) Box {
                Tool(Mark.Settings, uiText("Round settings", "Inställningar för rundan")) { menu = true }
                DropdownMenu(menu, { menu = false }, shape = Soft, containerColor = Plate) {
                    MenuItem(uiText("Delete round", "Ta bort runda"), danger = true) { menu = false; delete() }
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("${round.course.displayLayout} · ${date(round.started)}" + if (round.finished == null) {
                if (jump != null) (if (AppLanguage.swedish) " · ${round.recorded.size} av ${pars.size} hål registrerade" else " · ${round.recorded.size} of ${pars.size} holes recorded") else (if (AppLanguage.swedish) " · ${round.recorded.size} av ${pars.size} hål · avbruten runda" else " · ${round.recorded.size} of ${pars.size} holes · partial round")
            } else "", Modifier.padding(start = 4.dp), color = Quiet, fontSize = 16.sp)
            // Every player on one row, sharing the width: up to four per row, no sideways scrolling.
            Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                round.players.withIndex().chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (p, id) ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Panel).padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(playerTint(p)).border(1.dp, Line, CircleShape))
                                    Text(name(id), Modifier.padding(start = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                                    Text(relativeText(round.relative(id)), fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = tightFigures(26.sp))
                                    Text("${round.total(id)}", Modifier.padding(start = 6.dp, bottom = 1.dp), fontSize = 15.sp, color = Quiet, maxLines = 1, style = Figures)
                                }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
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
                    LaunchedEffect(round.id) { if (jump != null && round.hole in block) currentBlock.bringIntoView() }
                    Column(Modifier.fillMaxWidth().bringIntoViewRequester(currentBlock).clip(RoundedCornerShape(16.dp)).background(Plate)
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
                            Row(Modifier.fillMaxWidth().height(46.dp).background(playerTint(p)), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(side).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    Text(initials(name(id)), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = Figures)
                                }
                                block.forEach { i ->
                                    val score = round.scores[id]?.getOrNull(i)
                                    val selected = selectedPlayer == id && selectedHole == i
                                    Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 1.5.dp, vertical = 3.dp).clip(RoundedCornerShape(8.dp))
                                        .background(if (score != null && result(score, pars[i]) == Result.Par) Result.Par.color else Color.Transparent)
                                        .then(if (score != null && i in round.parChanges) Modifier.drawBehind {
                                            drawRect(CourseEditHighlight, Offset(0f, size.height - 4.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 4.dp.toPx()))
                                        } else Modifier)
                                        .then(if (selected) Modifier.border(2.dp, Ink, RoundedCornerShape(8.dp)) else Modifier)
                                        .clickable(onClickLabel = (if (AppLanguage.swedish) "Ändra resultat för ${name(id)}, hål ${i + 1}" else "Change ${name(id)}, hole ${i + 1}")) { selectedPlayer = id; selectedHole = i },
                                        contentAlignment = Alignment.Center) {
                                        if (score == null) Text("·", Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "${name(id)}, hål ${i + 1}: inte spelat" else "${name(id)}, hole ${i + 1}: unplayed") }, fontSize = 22.sp, color = Quiet.copy(alpha = .6f))
                                        else ScoreMark(score, pars[i], 16.sp, 28.dp, fill = scoreColor(score, pars[i]), modifier = Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "${name(id)}, hål ${i + 1}: $score, ${scoreName(score, pars[i])}" else "${name(id)}, hole ${i + 1}: $score, ${scoreName(score, pars[i])}") +
                                            (round.parChanges[i]?.let { (if (AppLanguage.swedish) ", justerat när par ändrades från $it till ${pars[i]}" else ", adjusted after par changed from $it to ${pars[i]}") } ?: "") })
                                    }
                                }
                                repeat(perRow - block.size) { Spacer(Modifier.weight(1f)) }
                                Text("${block.filter { round.counts(id, it) }.sumOf { round.score(id, it) }}", Modifier.width(tot), fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold, style = Figures, textAlign = TextAlign.Center)
                            }
                            if (selectedPlayer == id && selectedHole in block) {
                                val adjustment = remember { BringIntoViewRequester() }
                                LaunchedEffect(selectedPlayer, selectedHole) { adjustment.bringIntoView() }
                                Column(Modifier.fillMaxWidth().bringIntoViewRequester(adjustment).background(Panel).padding(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                                            Text(name(id), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                                            val entered = round.scores[id]?.getOrNull(selectedHole)
                                            Text((if (AppLanguage.swedish) "Hål ${selectedHole + 1} · par ${pars[selectedHole]}" else "Hole ${selectedHole + 1} · par ${pars[selectedHole]}") + (entered?.let { " · ${result(it, pars[selectedHole]).label}" } ?: ""),
                                                color = Quiet, fontSize = 16.sp)
                                            round.parChanges[selectedHole]?.let { old ->
                                                Text((if (AppLanguage.swedish) "Par $old → ${pars[selectedHole]} · resultatet i förhållande till par är oförändrat" else "Par $old → ${pars[selectedHole]} · score kept relative to par"), fontSize = 14.sp, color = Quiet)
                                            }
                                        }
                                        Tool(Mark.Close, uiText("Close score adjustment", "Stäng resultatjustering")) { selectedPlayer = null; selectedHole = -1 }
                                    }
                                    if (round.scores[id]?.getOrNull(selectedHole) == null) {
                                        QuietAction(uiText("Record par", "Registrera par")) { change(id, selectedHole, 0) }
                                    }
                                    Stepper(round.score(id, selectedHole), pars[selectedHole],
                                        (if (AppLanguage.swedish) "Färre kast för ${name(id)} på hål ${selectedHole + 1}" else "Fewer strokes for ${name(id)} on hole ${selectedHole + 1}"), (if (AppLanguage.swedish) "Fler kast för ${name(id)} på hål ${selectedHole + 1}" else "More strokes for ${name(id)} on hole ${selectedHole + 1}"),
                                        (if (AppLanguage.swedish) "${name(id)}: ${round.score(id, selectedHole)} kast på hål ${selectedHole + 1}" else "${name(id)}: ${round.score(id, selectedHole)} strokes on hole ${selectedHole + 1}"), Modifier.fillMaxWidth().padding(top = 8.dp),
                                        height = 64.dp, keyWidth = 72.dp, fontSize = 32.sp) { delta -> change(id, selectedHole, delta) }
                                }
                            }
                        }
                    }
                }
            }
            ScoreLegend(Modifier.padding(top = 18.dp, start = 4.dp))
            Column(Modifier.padding(start = 4.dp, top = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (round.parChanges.isNotEmpty()) Text(uiText("* Par changed during this round; entered scores stay relative to par.", "* Par ändrades under rundan. Registrerade resultat behåller samma avvikelse från par."), fontSize = 14.sp, color = Quiet)
                Text(if (jump != null) (if (AppLanguage.swedish) "Hål ${round.hole + 1} ingår i summan. Tryck på ett hålnummer för att spela hålet eller på ett resultat för att justera det." else "Totals include hole ${round.hole + 1}. Tap a hole number to play it, a score to adjust it.")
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
        if (state.signingIn) { Text(retainedMessage(state.status), fontSize = 16.sp); QuietAction(uiText("Cancel sign-in", "Avbryt inloggning"), action = cloud::cancelLogin) }
        else if (!state.allowed) Action(uiText("Continue with ChatGPT", "Fortsätt med ChatGPT"), Modifier.fillMaxWidth(), enabled = !state.busy) {
            cloud.signIn(state.retryClient.ifBlank { state.active }.takeIf { it.isNotBlank() }) { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { browserError = "No browser available to sign in. Install or enable a browser, then try again."; cloud.cancelLogin() }
            }
        }
        if (state.allowed) {
            if (state.accounts.size > 1) state.accounts.forEach { account ->
                QuietAction((if (account.client == state.active) "✓ " else "") + account.displayLabel, enabled = !state.busy, action = { cloud.select(account.client) })
            }
            var choosing by remember { mutableStateOf(false) }
            Box {
                QuietAction(state.models.firstOrNull { it.slug == state.model }?.name ?: uiText("Choose model", "Välj modell"), enabled = !state.busy) { choosing = true }
                DropdownMenu(choosing, { choosing = false }) {
                    state.models.forEach { model -> DropdownMenuItem(text = { Text(model.name) }, onClick = { cloud.model(model.slug); choosing = false }) }
                }
            }
            Row { QuietAction(uiText("Refresh models", "Uppdatera modellistan"), enabled = !state.busy, action = { cloud.refreshModels() }); QuietAction(uiText("Sign out", "Logga ut"), enabled = !state.busy, action = { cloud.signOut() }) }
        }
        if (state.busy) Text(retainedMessage(state.status), fontSize = 15.sp, color = Quiet)
        if (state.error.isNotBlank()) Notice("Codex: ${retainedMessage(state.error)}")
        browserError?.let { Notice(retainedMessage(it)) }
    }
}
