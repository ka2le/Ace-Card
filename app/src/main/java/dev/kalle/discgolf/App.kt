package dev.kalle.discgolf

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable fun DiscApp(activity: MainActivity, store: ScoreStore, cloud: ChatWorkbench) {
    val book = store.book
    var screen by rememberSaveable { mutableStateOf("overview") }
    var tab by rememberSaveable { mutableStateOf("Courses") }
    var playerId by rememberSaveable { mutableStateOf<String?>(null) }
    var historyId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var settings by rememberSaveable { mutableStateOf(false) }
    val prefs = remember { activity.getSharedPreferences("preferences", 0) }
    var permissionRequested by remember { mutableStateOf(prefs.getBoolean("asked-location", false)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionRequested = true; prefs.edit().putBoolean("asked-location", true).apply(); activity.locate()
    }
    fun locate(result: ((Point) -> Unit)? = null) {
        activity.locationResult = result
        if (activity.hasLocation()) activity.locate()
        else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    LaunchedEffect(book.courses.isNotEmpty()) {
        if (book.courses.isNotEmpty() && !permissionRequested && !activity.hasLocation()) locate()
    }
    fun edit(c: Course?) { if (c != null) store.draft(c) else if (book.draft == null) store.draft(Course()); screen = "edit"; settings = false }
    fun back() { screen = "overview"; settings = false; playerId = null; historyId = null }
    BackHandler(screen != "overview" || playerId != null || settings || historyId != null) {
        when { settings -> settings = false; historyId != null -> historyId = null; playerId != null -> playerId = null; else -> back() }
    }
    val round = book.active
    val background = if (screen == "round" && round != null) HoleColors[round.hole % HoleColors.size] else Paper
    Column(Modifier.fillMaxSize().background(background).safeDrawingPadding().imePadding()) {
        store.error?.let { Notice(it, "Retry opening scores", store::retry) }
        when {
            historyId != null -> book.rounds.firstOrNull { it.id == historyId }?.let { Scorecard(it, book.players) { historyId = null } }
            playerId != null -> book.players.firstOrNull { it.id == playerId }?.let { p ->
                Profile(p, book, { name -> store.change { b -> b.copy(players = b.players.map { if (it.id == p.id) it.copy(name = name) else it }) } },
                    { historyId = it }, { playerId = null })
            }
            screen == "edit" && book.draft != null -> CourseEditor(book.draft, store, cloud, activity.location, activity.locating,
                activity.locationError, { locate { point -> store.book.draft?.let { store.draft(it.copy(point = point)) } } },
                { store.saveCourse(); if (store.error == null) back() }, ::back)
            screen == "round" && round != null -> RoundScreen(round, book.players, store, { back() }, { edit(round.course) }) { id -> historyId = id; screen = "overview" }
            settings -> {
                PageHeader("Codex", { settings = false })
                CodexPanel(cloud, Modifier.padding(horizontal = 20.dp))
            }
            else -> {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("Courses", "Players").forEach { name ->
                        Column(Modifier.clip(RoundedCornerShape(6.dp)).clickable { tab = name }.semantics { selected = tab == name; role = Role.Tab }
                            .padding(horizontal = 12.dp, vertical = 12.dp)) {
                            Text(name, color = if (tab == name) Ink else Quiet, fontSize = 22.sp, fontWeight = if (tab == name) FontWeight.SemiBold else FontWeight.Normal)
                            Spacer(Modifier.height(7.dp))
                            Box(Modifier.width(if (name == "Courses") 76.dp else 72.dp).height(3.dp).background(if (tab == name) Ink else Color.Transparent, RoundedCornerShape(2.dp)))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Tool(Mark.Cog, "Codex settings") { settings = true }
                }
                if (tab == "Courses") {
                    val suggested = suggestedCourse(book.courses, activity.location, book.lastCourse, activity.accuracy)
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (round != null) item {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(HoleColors[round.hole % HoleColors.size]).clickable { screen = "round" }.padding(20.dp)) {
                                Text("Continue round", fontSize = 15.sp, color = Quiet)
                                Text(round.course.name, Modifier.padding(top = 4.dp), fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                                Text("${round.course.layout} · Hole ${round.hole + 1} of ${round.course.pars.size}", Modifier.padding(top = 5.dp), fontSize = 15.sp)
                            }
                        }
                        if (book.courses.isEmpty()) item {
                            Column(Modifier.fillMaxWidth().padding(top = 64.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Your first course", fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                                Text("Add a course or a photo of its scorecard. Next time, it’s ready when you arrive.", color = Quiet, fontSize = 18.sp, lineHeight = 27.sp)
                            }
                        }
                        if (suggested != null) item {
                            val nearby = activity.location?.let { p -> suggested.point?.let { distance(it, p) < 1200 + activity.accuracy } } == true
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (nearby) "At your location" else if (suggested.id == book.lastCourse) "Last played" else "Ready to play", Modifier.weight(1f), fontSize = 15.sp, color = Quiet)
                                if (!activity.hasLocation()) QuietAction("Find nearby", action = { locate() })
                                else if (activity.locating) Text("Finding location…", fontSize = 14.sp, color = Quiet)
                                else Tool(Mark.Pin, "Refresh location") { locate() }
                            }
                            CourseTile(suggested, book, true, { if (round == null) { store.start(suggested); screen = "round" } else screen = "round" }, { edit(suggested) }, round == null)
                        }
                        activity.locationError?.let { message -> item {
                            Notice(message, "Location settings") { activity.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                        } }
                        val others = book.courses.filterNot { it.id == suggested?.id }
                        items(others, key = { it.id }) { c ->
                            CourseTile(c, book, false, { if (round == null) { store.start(c); screen = "round" } else screen = "round" }, { edit(c) }, round == null)
                        }
                        item { Action(if (book.draft != null) "Continue course setup" else "Add course", Modifier.fillMaxWidth()) { edit(null) } }
                    }
                } else {
                    Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
                        if (book.players.size > 5) Field(query, { query = it }, "Find player", Modifier.fillMaxWidth())
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                            items(book.players.filter { it.name.contains(query, true) }, key = { it.id }) { p ->
                                val s = stats(p.id, book.rounds)
                                Row(Modifier.fillMaxWidth().clickable { playerId = p.id }.padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(p.name.ifBlank { "New player" }, fontSize = 23.sp, fontWeight = FontWeight.Medium)
                                        Text(if (s.rounds == 0) "No finished rounds" else "${s.rounds} rounds · ${s.birdies} birdies", Modifier.padding(top = 5.dp), fontSize = 15.sp, color = Quiet)
                                    }
                                    s.best?.let { Text(relativeText(it), fontSize = 28.sp, fontWeight = FontWeight.Medium) }
                                }
                                Rule()
                            }
                            item { Action("Add player", Modifier.fillMaxWidth().padding(top = 18.dp)) { playerId = store.addPlayer().id } }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun CourseTile(c: Course, b: Book, large: Boolean, start: () -> Unit, edit: () -> Unit, canStart: Boolean) {
    val tint = HoleColors[b.courses.indexOfFirst { it.id == c.id }.coerceAtLeast(0) % HoleColors.size]
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(if (large) 22.dp else 16.dp)).background(tint)
        .clickable(enabled = canStart, onClickLabel = "Start ${c.name}, ${c.layout}", onClick = start).padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(c.name, Modifier.weight(1f).padding(top = 8.dp), fontSize = if (large) 30.sp else 21.sp, lineHeight = if (large) 35.sp else 26.sp, fontWeight = FontWeight.SemiBold)
            Tool(Mark.More, "Edit ${c.name}", action = edit)
        }
        Text(c.layout, Modifier.padding(top = 3.dp, end = 12.dp), fontSize = 16.sp)
        Text("${c.pars.size} holes · Par ${c.par}", Modifier.padding(top = if (large) 16.dp else 8.dp), fontSize = 15.sp, color = Quiet)
        if (large) Text(if (canStart) "Tap to start" else "Round in progress", Modifier.padding(top = 24.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable fun Profile(player: Player, book: Book, rename: (String) -> Unit, history: (String) -> Unit, back: () -> Unit) {
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(player.id) { if (player.name.isBlank()) nameFocus.requestFocus() }
    PageHeader("Players", back)
    LazyColumn(contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { Field(player.name, rename, "Player name", Modifier.fillMaxWidth().focusRequester(nameFocus), size = 30) }
        val s = stats(player.id, book.rounds)
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Stat(s.rounds.toString(), "Finished")
                Stat(s.average?.let { "%.1f".format(it) } ?: "—", "Avg. strokes")
                Stat(s.best?.let(::relativeText) ?: "—", "Best to par")
            }
            Rule()
            Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat(s.eagles.toString(), "Eagles+"); Stat(s.birdies.toString(), "Birdies"); Stat(s.pars.toString(), "Pars"); Stat(s.bogeys.toString(), "Bogeys+")
            }
        }
        if (book.rounds.none { player.id in it.players }) item { Text("Finished rounds will appear here.", color = Quiet, fontSize = 17.sp) }
        items(book.rounds.asReversed().filter { player.id in it.players }, key = { it.id }) { r ->
            Column(Modifier.fillMaxWidth().clickable { history(r.id) }.padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.course.name, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                        Text("${r.course.layout} · ${date(r.started)}" + if (r.finished == null) " · ${r.recorded.size}/${r.course.pars.size} holes" else "", Modifier.padding(top = 5.dp), fontSize = 14.sp, color = Quiet)
                    }
                    Text("${r.total(player.id)}  (${relativeText(r.relative(player.id))})", fontSize = 23.sp)
                }
            }
            Rule()
        }
    }
}
@Composable private fun Stat(value: String, label: String) {
    Column { Text(value, fontSize = 30.sp, fontWeight = FontWeight.Medium); Text(label, Modifier.padding(top = 5.dp), color = Quiet, fontSize = 14.sp) }
}
fun date(time: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(time))

@Composable fun Scorecard(round: Round, players: List<Player>, back: () -> Unit) {
    PageHeader(round.course.name, back)
    Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Text("${round.course.layout} · ${date(round.started)}", color = Quiet, fontSize = 16.sp)
        if (round.finished == null) Text("${round.recorded.size} of ${round.course.pars.size} holes · partial round", Modifier.padding(top = 8.dp), color = Quiet, fontSize = 16.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            round.players.forEach { id -> Column { Text(players.firstOrNull { it.id == id }?.name.orEmpty().ifBlank { "Player" }, fontSize = 17.sp); Text("${round.total(id)} (${relativeText(round.relative(id))})", fontSize = 22.sp, fontWeight = FontWeight.SemiBold) } }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(64.dp)) { Text("Hole", Modifier.height(44.dp)); round.course.pars.indices.forEach { Text("${it + 1}", Modifier.height(44.dp)) } }
            Column(Modifier.width(64.dp)) { Text("Par", Modifier.height(44.dp)); round.course.pars.forEach { Text("$it", Modifier.height(44.dp)) } }
            round.players.forEach { id -> Column(Modifier.widthIn(min = 92.dp).padding(end = 16.dp)) {
                Text(players.firstOrNull { it.id == id }?.name.orEmpty().ifBlank { "Player" }, Modifier.height(44.dp))
                round.course.pars.indices.forEach { Text(round.scores[id]?.getOrNull(it)?.toString() ?: "—", Modifier.height(44.dp), fontWeight = FontWeight.Medium) }
            } }
        }
    }
}

@Composable fun CodexPanel(cloud: ChatWorkbench, modifier: Modifier = Modifier) {
    val state by cloud.state.collectAsState()
    val context = LocalContext.current
    var browserError by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.signingIn) { Text(state.status, fontSize = 16.sp); QuietAction("Cancel sign-in", action = cloud::cancelLogin) }
        else if (!state.allowed) Action("Continue with ChatGPT", Modifier.fillMaxWidth(), enabled = !state.busy) {
            cloud.signIn(state.retryClient.ifBlank { state.active }.takeIf { it.isNotBlank() }) { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { browserError = "No browser available to sign in. Install or enable a browser, then try again."; cloud.cancelLogin() }
            }
        }
        if (state.allowed) {
            if (state.accounts.size > 1) state.accounts.forEach { account ->
                QuietAction((if (account.client == state.active) "✓ " else "") + account.label, enabled = !state.busy, action = { cloud.select(account.client) })
            }
            var choosing by remember { mutableStateOf(false) }
            Box {
                QuietAction(state.models.firstOrNull { it.slug == state.model }?.name ?: "Choose model", enabled = !state.busy) { choosing = true }
                DropdownMenu(choosing, { choosing = false }) {
                    state.models.forEach { model -> DropdownMenuItem(text = { Text(model.name) }, onClick = { cloud.model(model.slug); choosing = false }) }
                }
            }
            Row { QuietAction("Refresh models", enabled = !state.busy, action = { cloud.refreshModels() }); QuietAction("Sign out", enabled = !state.busy, action = { cloud.signOut() }) }
        }
        if (state.busy) Text(state.status, fontSize = 15.sp, color = Quiet)
        if (state.error.isNotBlank()) Notice("Codex: ${state.error}")
        browserError?.let { Notice(it) }
    }
}
