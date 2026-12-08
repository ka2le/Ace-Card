package dev.kalle.discgolf

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Review is one import transaction; leaving it never modifies the scorebook. */
@Composable fun UDiscImportScreen(store: ScoreStore, back: () -> Unit, imported: (UDiscImportPlan) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedOnce by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by rememberSaveable { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<UDiscImportPlan?>(null) }
    fun close() { path?.let { File(it).delete() }; back() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) { if (path == null) close() }
        else scope.launch {
            busy = true; failure = null; review = null
            try {
                val next = withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use(UDiscCsv::read)
                        ?: error("Could not open this CSV. Choose the file again.")
                    File(context.cacheDir, "udisc-${newId()}.csv").apply { writeText(text, Charsets.UTF_8) }.absolutePath
                }
                path?.let { File(it).delete() }
                review = null; path = next
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failure = e.message ?: "Could not read the UDisc CSV. Export it again and choose the new file."
            } finally { busy = false }
        }
    }
    fun choose() { pickedOnce = true; picker.launch(arrayOf("*/*")) }
    LaunchedEffect(Unit) { if (!pickedOnce) choose() }
    val book = store.book
    LaunchedEffect(path, book) {
        val selected = path ?: return@LaunchedEffect
        busy = true; failure = null; review = null
        try {
            val text = withContext(Dispatchers.IO) { File(selected).inputStream().use(UDiscCsv::read) }
            review = withContext(Dispatchers.Default) { UDiscCsv.plan(text, book) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failure = e.message ?: "Could not read the UDisc CSV. Export it again and choose the new file."
        } finally { busy = false }
    }
    BackHandler { close() }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Import UDisc CSV", ::close)
        val plan = review
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) item { Text("Reading rounds…") }
            failure?.let { item { Notice(it, "Choose CSV", ::choose) } }
            if (!busy && failure == null && plan == null) item {
                Text("Choose the round/scorecard CSV exported from UDisc.")
                QuietAction("Choose CSV", action = ::choose)
            }
            if (plan != null) {
                item {
                    Text(if (plan.rounds.isEmpty()) "No new rounds to import" else "${plan.rounds.size} rounds to add", style = MaterialTheme.typography.titleLarge)
                    val changes = listOfNotNull(
                        plan.newCourses.size.takeIf { it > 0 }?.let { "$it new courses" },
                        plan.newLayouts.size.takeIf { it > 0 }?.let { "$it new layouts" },
                        plan.newPlayers.size.takeIf { it > 0 }?.let { "$it new players" })
                    if (changes.isNotEmpty()) Text(changes.joinToString(" · "))
                    Text("Courses and players match by name. Exported pars stay with each round; existing layouts keep their current pars.")
                    if (plan.duplicates > 0) Text("${plan.duplicates} previously imported rounds skipped.")
                    if (plan.problems.isNotEmpty()) Text("${plan.problems.size} import problems listed below. Only valid rounds will be added.")
                    QuietAction("Choose another CSV", enabled = !busy, action = ::choose)
                }
                plan.rounds.groupBy { it.course.id to it.course.layoutId }.forEach { (_, rounds) ->
                    val course = rounds.first().course
                    item {
                        Column(Modifier.padding(top = 8.dp)) {
                            Text("${course.name} · ${course.layout}", style = MaterialTheme.typography.titleMedium)
                            val creation = when {
                                plan.newCourses.any { it.id == course.id } -> "Create course"
                                plan.newLayouts.any { it.second.id == course.layoutId } -> "Create layout"
                                else -> null
                            }
                            if (creation != null) Text("$creation · ${course.pars.size} holes · par ${course.par}")
                        }
                    }
                    items(rounds, key = { it.id }) { round ->
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("${date(round.started)}" + if (round.finished == null) " · partial round" else "")
                            Text(round.players.joinToString(" · ") { id ->
                                "${plan.after.players.first { it.id == id }.name}: ${round.total(id)} (${relativeText(round.relative(id))})"
                            })
                        }
                    }
                }
                if (plan.problems.isNotEmpty()) item { Text("Could not import", style = MaterialTheme.typography.titleMedium) }
                items(plan.problems) { Text(it) }
            }
        }
        if (plan != null && plan.rounds.isNotEmpty()) Action("Import ${plan.rounds.size} rounds",
            Modifier.fillMaxWidth().padding(16.dp), enabled = !busy && store.error == null) {
            store.change { current ->
                require(current == plan.before) { "Scores changed during review. Choose the CSV again to refresh the import." }
                plan.after
            }
            if (store.error == null) { path?.let { File(it).delete() }; imported(plan) }
            else failure = store.error
        }
    }
}
