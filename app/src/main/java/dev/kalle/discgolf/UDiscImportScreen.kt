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
                        ?: error(uiText("Could not open this CSV. Choose the file again.", "Det gick inte att öppna CSV-filen. Välj filen igen."))
                    File(context.cacheDir, "udisc-${newId()}.csv").apply { writeText(text, Charsets.UTF_8) }.absolutePath
                }
                path?.let { File(it).delete() }
                review = null; path = next
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failure = e.message ?: uiText("Could not read the UDisc CSV. Export it again and choose the new file.", "Det gick inte att läsa CSV-filen från UDisc. Exportera igen och välj den nya filen.")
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
            failure = e.message ?: uiText("Could not read the UDisc CSV. Export it again and choose the new file.", "Det gick inte att läsa CSV-filen från UDisc. Exportera igen och välj den nya filen.")
        } finally { busy = false }
    }
    BackHandler { close() }
    Column(Modifier.fillMaxSize()) {
        PageHeader(uiText("Import UDisc CSV", "Importera UDisc-CSV"), ::close)
        val plan = review
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) item { Text(uiText("Reading rounds…", "Läser in rundor…")) }
            failure?.let { item { Notice(it, uiText("Choose CSV", "Välj CSV-fil"), ::choose) } }
            if (!busy && failure == null && plan == null) item {
                Text(uiText("Choose the round/scorecard CSV exported from UDisc.", "Välj CSV-filen med rundor eller scorekort som du exporterade från UDisc."))
                QuietAction(uiText("Choose CSV", "Välj CSV-fil"), action = ::choose)
            }
            if (plan != null) {
                item {
                    Text(if (plan.rounds.isEmpty()) uiText("No new rounds to import", "Inga nya rundor att importera") else (if (AppLanguage.swedish) "${plan.rounds.size} ${if (plan.rounds.size == 1) "runda" else "rundor"} att lägga till" else "${plan.rounds.size} rounds to add"), style = MaterialTheme.typography.titleLarge)
                    val changes = listOfNotNull(
                        plan.newCourses.size.takeIf { it > 0 }?.let { (if (AppLanguage.swedish) "$it ${if (it == 1) "ny bana" else "nya banor"}" else "$it new courses") },
                        plan.newLayouts.size.takeIf { it > 0 }?.let { (if (AppLanguage.swedish) "$it ${if (it == 1) "ny slinga" else "nya slingor"}" else "$it new layouts") },
                        plan.newPlayers.size.takeIf { it > 0 }?.let { (if (AppLanguage.swedish) "$it ${if (it == 1) "ny spelare" else "nya spelare"}" else "$it new players") })
                    if (changes.isNotEmpty()) Text(changes.joinToString(" · "))
                    Text(uiText("Courses and players match by name. Exported pars stay with each round; existing layouts keep their current pars.", "Banor och spelare matchas efter namn. Varje runda behåller exporterade parvärden. Befintliga slingor behåller sina nuvarande parvärden."))
                    if (plan.duplicates > 0) Text((if (AppLanguage.swedish) "${plan.duplicates} tidigare importerade ${if (plan.duplicates == 1) "runda hoppades" else "rundor hoppades"} över." else "${plan.duplicates} previously imported rounds skipped."))
                    if (plan.problems.isNotEmpty()) Text((if (AppLanguage.swedish) "Antal importproblem nedan: ${plan.problems.size}. Endast giltiga rundor läggs till." else "${plan.problems.size} import problems listed below. Only valid rounds will be added."))
                    QuietAction(uiText("Choose another CSV", "Välj en annan CSV-fil"), enabled = !busy, action = ::choose)
                }
                plan.rounds.groupBy { it.course.id to it.course.layoutId }.forEach { (_, rounds) ->
                    val course = rounds.first().course
                    item {
                        Column(Modifier.padding(top = 8.dp)) {
                            Text("${course.name} · ${course.displayLayout}", style = MaterialTheme.typography.titleMedium)
                            val creation = when {
                                plan.newCourses.any { it.id == course.id } -> uiText("Create course", "Skapa bana")
                                plan.newLayouts.any { it.second.id == course.layoutId } -> uiText("Create layout", "Skapa slinga")
                                else -> null
                            }
                            if (creation != null) Text((if (AppLanguage.swedish) "$creation · ${course.pars.size} hål · par ${course.par}" else "$creation · ${course.pars.size} holes · par ${course.par}"))
                        }
                    }
                    items(rounds, key = { it.id }) { round ->
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("${date(round.started)}" + if (round.finished == null) uiText(" · partial round", " · avbruten runda") else "")
                            Text(round.players.joinToString(" · ") { id ->
                                "${plan.after.players.first { it.id == id }.name}: ${round.total(id)} (${relativeText(round.relative(id))})"
                            })
                        }
                    }
                }
                if (plan.problems.isNotEmpty()) item { Text(uiText("Could not import", "Kunde inte importeras"), style = MaterialTheme.typography.titleMedium) }
                items(plan.problems) { Text(it) }
            }
        }
        if (plan != null && plan.rounds.isNotEmpty()) Action((if (AppLanguage.swedish) "Importera ${plan.rounds.size} ${if (plan.rounds.size == 1) "runda" else "rundor"}" else "Import ${plan.rounds.size} rounds"),
            Modifier.fillMaxWidth().padding(16.dp), enabled = !busy && store.error == null) {
            store.change { current ->
                require(current == plan.before) { uiText("Scores changed during review. Choose the CSV again to refresh the import.", "Resultaten ändrades under granskningen. Välj CSV-filen igen för att uppdatera importen.") }
                plan.after
            }
            if (store.error == null) { path?.let { File(it).delete() }; imported(plan) }
            else failure = store.error
        }
    }
}
