package dev.kalle.discgolf

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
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

@Composable fun ScorebookTransfer(store: ScoreStore, restored: (Book, Book) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val directory = File(context.filesDir, "course-images")
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var failure by rememberSaveable { mutableStateOf<String?>(null) }
    var exportPath by rememberSaveable { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<ScorebookArchive?>(null) }
    var original by remember { mutableStateOf<Book?>(null) }
    var reviewRounds by remember { mutableStateOf(false) }
    fun failed(e: Exception) { if (e is CancellationException) throw e; failure = e.message ?: "The scorebook could not be transferred. Your current scores were kept." }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val path = exportPath
        exportPath = null
        if (uri == null) { path?.let { File(it).delete() }; busy = false }
        else scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val snapshot = path?.let(::File)?.takeIf { it.isFile } ?: error("Export snapshot is unavailable. Export again.")
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out -> snapshot.inputStream().use { it.copyTo(out) } }
                        ?: error("Could not write this file. Choose another destination.")
                }
                message = "Scorebook exported."
            } catch (e: Exception) { failed(e) }
            finally { path?.let { File(it).delete() }; busy = false }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true; failure = null; message = null
            try {
                val archive = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use(ScorebookArchive::read) ?: error("Could not open this scorebook. Choose the file again.")
                }
                original = store.book
                reviewRounds = false
                review = archive
            } catch (e: Exception) { failed(e) }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(uiText("Scorebook", "Resultatbok"), style = MaterialTheme.typography.titleLarge)
        Text(uiText("Export rounds, layouts, players, active and partial scores, course drafts and their photos. Accounts and device permissions stay on this phone.", "Exportera rundor, slingor, spelare, resultat från pågående och avbrutna rundor samt banutkast och tillhörande foton. Konton och behörigheter stannar på telefonen."))
        QuietAction(if (busy) uiText("Transferring…", "Överför…") else uiText("Export scorebook", "Exportera resultatbok"), Modifier.offset(x = (-12).dp), enabled = !busy && exportPath == null && store.error == null) {
            val snapshot = store.book
            busy = true; failure = null; message = null
            scope.launch {
                try {
                    val path = withContext(Dispatchers.IO) {
                        val text = ScorebookArchive.capture(snapshot, directory).encode()
                        File(context.cacheDir, "scorebook-${newId()}.json").apply { writeText(text) }.absolutePath
                    }
                    exportPath = path
                    export.launch("AceCard-scorebook.json")
                } catch (e: Exception) { failed(e) }
                finally { busy = false }
            }
        }
        QuietAction(uiText("Restore scorebook…", "Återställ resultatbok…"), Modifier.offset(x = (-12).dp), enabled = !busy && exportPath == null && store.error == null) { restore.launch(arrayOf("application/json", "application/octet-stream")) }
        failure?.let { Notice(uiText("Scorebook: ", "Resultatbok: ") + retainedMessage(it)) }
        message?.let { Text(retainedMessage(it)) }
    }
    val archive = review
    if (archive != null) AlertDialog(
        onDismissRequest = { if (!busy) { review = null; original = null } },
        title = { Text(uiText("Replace this scorebook?", "Ersätt resultatboken?")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                fun summary(label: String, b: Book) = (if (AppLanguage.swedish) "$label: sparade rundor ${b.rounds.size} (varav ${b.rounds.count { it.finished == null }} avbrutna), banor ${b.courses.size}, slingor ${b.courses.sumOf { it.availableLayouts.size }}, spelare ${b.players.size}, banutkast ${b.draftCount}, utkastbilder ${b.allDraftImages.size}." else "$label: ${b.rounds.size} saved rounds (${b.rounds.count { it.finished == null }} partial), ${b.courses.size} courses, ${b.courses.sumOf { it.availableLayouts.size }} layouts, ${b.players.size} players, ${b.draftCount} course draft${if (b.draftCount == 1) "" else "s"}, ${b.allDraftImages.size} draft photos.")
                Text(summary(uiText("On this phone", "På den här telefonen"), original ?: store.book))
                Text(summary(uiText("From file", "Från fil"), archive.book))
                Text(uiText("Courses from file: ", "Banor från filen: ") + archive.book.courses.joinToString { c -> "${c.name} (${c.availableLayouts.joinToString { c.layoutLabel(it) }})" }.ifBlank { uiText("none", "inga") })
                Text(uiText("Players from file: ", "Spelare från filen: ") + archive.book.players.joinToString { it.name.ifBlank { uiText("Unnamed player", "Namnlös spelare") } + if (it.removed) uiText(" (removed)", " (borttagen)") else "" }.ifBlank { uiText("none", "inga") })
                original?.active?.let { Text((if (AppLanguage.swedish) "Pågående runda: ${it.course.name} · ${it.course.displayLayout}, hål ${it.hole + 1}. Den här rundan ersätts." else "Currently being scored: ${it.course.name} · ${it.course.displayLayout}, hole ${it.hole + 1}. This round will be replaced.")) }
                archive.book.active?.let { Text((if (AppLanguage.swedish) "Återställer pågående runda: ${it.course.name} · ${it.course.displayLayout}, hål ${it.hole + 1}." else "Restores active round: ${it.course.name} · ${it.course.displayLayout}, hole ${it.hole + 1}.")) }
                Text(uiText("Replaces the entire scorebook, including player selections, notes, course order and historical layout snapshots. No merging. You can Undo before making further changes.", "Hela resultatboken ersätts, inklusive spelarval, anteckningar, banordning och tidigare versioner av slingor. Inga uppgifter slås ihop. Du kan ångra innan du gör fler ändringar."))
                TextButton(onClick = { reviewRounds = !reviewRounds }) { Text(if (reviewRounds) uiText("Hide round details", "Dölj rundinformation") else uiText("Review round details", "Granska rundor")) }
                if (reviewRounds) {
                    Text(uiText("Replaced rounds: ", "Rundor som ersätts: ") + (original?.rounds.orEmpty()).asReversed().joinToString("\n") { "${it.course.name} · ${it.course.displayLayout} · ${date(it.started)}" }.ifBlank { uiText("none", "inga") })
                    Text(uiText("Rounds from file: ", "Rundor från filen: ") + archive.book.rounds.asReversed().joinToString("\n") { "${it.course.name} · ${it.course.displayLayout} · ${date(it.started)}" }.ifBlank { uiText("none", "inga") })
                }
                failure?.let { Notice(retainedMessage(it)) }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { review = null; original = null }) { Text(uiText("Cancel", "Avbryt")) } },
        confirmButton = { TextButton(enabled = !busy && store.error == null, onClick = {
            val before = original ?: return@TextButton
            if (store.book != before) { failure = "Scores changed during review. Cancel and select the file again for a current review."; return@TextButton }
            busy = true; failure = null
            scope.launch {
                var staged: Book? = null
                try {
                    staged = withContext(Dispatchers.IO) { archive.stagePhotos(directory) }
                    val next = staged
                    store.change(replaceBook = true) { current -> require(current == before) { "Scores changed during review. Review the file again." }; next }
                    if (store.error != null) error(store.error!!)
                    review = null; original = null; message = "Scorebook restored."
                    restored(before, next)
                } catch (e: Exception) {
                    staged?.allDraftImages?.filter { it !in store.book.allDraftImages }?.forEach { File(directory, it).delete() }
                    failed(e)
                } finally { busy = false }
            }
        }) { Text(if (busy) uiText("Restoring…", "Återställer…") else uiText("Replace scorebook", "Ersätt resultatbok")) } }
    )
}
