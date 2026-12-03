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
        Text("Scorebook", style = MaterialTheme.typography.titleLarge)
        Text("Export rounds, layouts, players, active and partial scores, course drafts and their photos. Accounts and device permissions stay on this phone.")
        QuietAction(if (busy) "Transferring…" else "Export scorebook", enabled = !busy && exportPath == null && store.error == null) {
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
        QuietAction("Restore scorebook…", enabled = !busy && exportPath == null && store.error == null) { restore.launch(arrayOf("application/json", "application/octet-stream")) }
        failure?.let { Notice("Scorebook: $it") }
        message?.let { Text(it) }
    }
    val archive = review
    if (archive != null) AlertDialog(
        onDismissRequest = { if (!busy) { review = null; original = null } },
        title = { Text("Replace this scorebook?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                fun summary(label: String, b: Book) = "$label: ${b.rounds.size} saved rounds (${b.rounds.count { it.finished == null }} partial), ${b.courses.size} courses, ${b.courses.sumOf { it.availableLayouts.size }} layouts, ${b.players.size} players, ${if (b.draft == null) "no" else "one"} course draft, ${b.importImages.size} draft photos."
                Text(summary("On this phone", original ?: store.book))
                Text(summary("From file", archive.book))
                Text("Courses from file: " + archive.book.courses.joinToString { c -> "${c.name} (${c.availableLayouts.joinToString { it.name }})" }.ifBlank { "none" })
                Text("Players from file: " + archive.book.players.joinToString { it.name.ifBlank { "Unnamed player" } + if (it.removed) " (removed)" else "" }.ifBlank { "none" })
                original?.active?.let { Text("Currently being scored: ${it.course.name} · ${it.course.layout}, hole ${it.hole + 1}. This round will be replaced.") }
                archive.book.active?.let { Text("Restores active round: ${it.course.name} · ${it.course.layout}, hole ${it.hole + 1}.") }
                Text("Replaces the entire scorebook, including player selections, notes, course order and historical layout snapshots. No merging. You can Undo before making further changes.")
                TextButton(onClick = { reviewRounds = !reviewRounds }) { Text(if (reviewRounds) "Hide round details" else "Review round details") }
                if (reviewRounds) {
                    Text("Replaced rounds: " + (original?.rounds.orEmpty()).asReversed().joinToString("\n") { "${it.course.name} · ${it.course.layout} · ${date(it.started)}" }.ifBlank { "none" })
                    Text("Rounds from file: " + archive.book.rounds.asReversed().joinToString("\n") { "${it.course.name} · ${it.course.layout} · ${date(it.started)}" }.ifBlank { "none" })
                }
                failure?.let { Notice(it) }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { review = null; original = null }) { Text("Cancel") } },
        confirmButton = { TextButton(enabled = !busy && store.error == null, onClick = {
            val before = original ?: return@TextButton
            if (store.book != before) { failure = "Scores changed during review. Cancel and select the file again for a current review."; return@TextButton }
            busy = true; failure = null
            scope.launch {
                var staged: Book? = null
                try {
                    staged = withContext(Dispatchers.IO) { archive.stagePhotos(directory) }
                    val next = staged
                    store.change { current -> require(current == before) { "Scores changed during review. Review the file again." }; next }
                    if (store.error != null) error(store.error!!)
                    review = null; original = null; message = "Scorebook restored."
                    restored(before, next)
                } catch (e: Exception) {
                    staged?.importImages?.filter { it !in store.book.importImages }?.forEach { File(directory, it).delete() }
                    failed(e)
                } finally { busy = false }
            }
        }) { Text(if (busy) "Restoring…" else "Replace scorebook") } }
    )
}
