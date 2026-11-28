package dev.kalle.discgolf

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

class ScoreStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "scorebook.json"))
    var error by mutableStateOf<String?>(null); private set
    private var unreadable = false
    var book by mutableStateOf(load()); private set
    private fun load(): Book = try {
        if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) Codec.decode(file.openRead().bufferedReader().use { it.readText() }) else Book()
    } catch (_: Exception) { unreadable = true; error = "Saved scores could not be opened. The original file is kept. Retry opening it."; Book() }
    fun retry() { unreadable = false; error = null; book = load() }
    fun change(transform: (Book) -> Book) {
        if (unreadable) { error = "Saved scores could not be opened. Retry opening them before making changes."; return }
        try {
            val next = transform(book)
            val output = file.startWrite()
            try { output.write(Codec.encode(next).toByteArray()); file.finishWrite(output) }
            catch (t: Throwable) { file.failWrite(output); throw t }
            book = next; error = null
        } catch (e: Exception) { error = e.message ?: "Could not save scores. Try again." }
    }
    fun round(transform: (Round) -> Round) = change { b -> b.active?.let { b.copy(active = transform(it)) } ?: b }
    fun start(course: Course) = change { b ->
        val players = b.lastPlayers.filter { id -> b.players.any { it.id == id } }
        b.copy(active = Round(course = course, players = players), lastCourse = course.id)
    }
    fun finish() = change { b ->
        val r = b.active ?: return@change b
        val done = r.finish()
        b.copy(active = null, rounds = b.rounds + done, lastPlayers = r.players, lastCourse = r.course.id)
    }
    fun endEarly() = change { b ->
        val r = b.active ?: return@change b
        // Keep the displayed hole and any later holes already recorded after going back.
        // A null finished timestamp distinguishes partial history from completed rounds.
        val saved = if (r.players.isEmpty()) null else r.commit().let { if (it.recorded.size == it.course.pars.size) it.finish() else it }
        b.copy(active = null, rounds = b.rounds + listOfNotNull(saved), lastPlayers = r.players, lastCourse = r.course.id)
    }
    fun addPlayer(name: String = ""): Player {
        val p = Player(name = name)
        change { it.copy(players = it.players + p) }
        return p
    }
    fun draft(course: Course) = change { b ->
        val valid = runCatching { course.checked() }.getOrNull()
        b.copy(draft = course, courses = b.courses.map { if (it.id == course.id && valid != null) valid else it })
    }
    fun saveCourse() = change { b ->
        val c = b.draft!!.checked()
        b.copy(courses = b.courses.filterNot { it.id == c.id } + c, draft = null, importImages = emptyList(), importNote = "")
    }
}
