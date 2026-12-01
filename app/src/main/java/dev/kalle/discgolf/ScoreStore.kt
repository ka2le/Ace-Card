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
        val saved = if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) Codec.decode(file.openRead().bufferedReader().use { it.readText() }) else Book()
        saved.withCourseCatalog().also { merged ->
            if (merged != saved) {
                val output = file.startWrite()
                try { output.write(Codec.encode(merged).toByteArray()); file.finishWrite(output) }
                catch (t: Throwable) { file.failWrite(output); throw t }
            }
        }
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
    fun start(course: Course, stopCurrent: Boolean = false) = change { it.startingRound(course, stopCurrent) }
    fun selectLayout(course: Course, id: String) = change { b ->
        b.copy(courses = b.courses.map { if (it.id == course.id) it.selectingLayout(id) else it },
            draft = b.draft?.let { d -> if (d.id == course.id && d.availableLayouts.any { it.id == id }) d.selectingLayout(id) else d })
    }
    fun finish() = change { b ->
        val r = b.active ?: return@change b
        val done = r.finish()
        b.copy(active = null, rounds = b.rounds + done, lastPlayers = r.players, lastCourse = r.course.id)
    }
    fun endEarly() = change { it.endingRound() }
    fun star(course: Course) = change { b ->
        val next = b.courses.firstOrNull { it.id == course.id }?.let { it.copy(starred = !it.starred) } ?: return@change b
        b.copy(courses = b.courses.map { if (it.id == next.id) next else it },
            draft = b.draft?.let { if (it.id == next.id) it.copy(starred = next.starred) else it })
    }
    fun addPlayer(name: String = ""): Player {
        val p = Player(name = name)
        change { it.copy(players = it.players + p) }
        return p
    }
    fun draft(course: Course) = change { b ->
        val valid = runCatching { course.checked() }.getOrNull()?.takeIf { b.courseEditProblem(it) == null }
        b.copy(draft = course, courses = b.courses.map { if (it.id == course.id && valid != null) valid else it },
            active = if (valid != null && b.active?.course?.id == valid.id && b.active.course.layoutId == valid.layoutId) b.active.revisedCourse(valid) else b.active)
    }
    fun saveCourse() = change { b ->
        val c = b.draft!!.checked()
        // Edited courses keep their place in the user's order; new ones go last.
        val courses = if (b.courses.any { it.id == c.id }) b.courses.map { if (it.id == c.id) c else it } else b.courses + c
        b.copy(courses = courses, draft = null, importImages = emptyList(), importNote = "",
            active = if (b.active?.course?.id == c.id && b.active.course.layoutId == c.layoutId) b.active.revisedCourse(c) else b.active)
    }
}
