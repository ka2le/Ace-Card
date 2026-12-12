package dev.kalle.discgolf

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

internal class ScoreFile(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "scorebook.json"))

    fun read(): Book {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return Book()
        return Codec.decode(file.openRead().bufferedReader().use { it.readText() })
    }

    fun write(book: Book) {
        val output = file.startWrite()
        try {
            output.write(Codec.encode(book).toByteArray())
            file.finishWrite(output)
        } catch (t: Throwable) {
            file.failWrite(output)
            throw t
        }
    }
}

class ScoreStore internal constructor(private val read: () -> Book, private val write: (Book) -> Unit) {
    private constructor(file: ScoreFile) : this(file::read, file::write)
    constructor(context: Context) : this(ScoreFile(context))

    class ScoreEdit internal constructor(
        val roundId: String, val player: String, val hole: Int, val intended: Int,
        internal val history: Boolean, private val original: Int?, private val par: Int
    ) {
        internal fun sameCell(other: ScoreEdit) = roundId == other.roundId && history == other.history &&
            player == other.player && hole == other.hole

        internal fun target(book: Book): Round? {
            val round = if (history) book.rounds.find { it.id == roundId } else book.active?.takeIf { it.id == roundId }
            return round?.takeIf { player in it.players && it.course.pars.getOrNull(hole) == par &&
                it.scores[player]?.getOrNull(hole) == original }
        }
    }

    var pending by mutableStateOf(emptyList<ScoreEdit>()); private set
    var error by mutableStateOf<String?>(null); private set
    var unreadable by mutableStateOf(false); private set
    var book by mutableStateOf(load()); private set
    private fun load(): Book = try {
        val saved = read()
        saved.withCourseCatalog().also { if (it != saved) write(it) }
    } catch (_: Exception) { unreadable = true; error = "Saved scores could not be opened. The original file is kept."; Book() }
    fun retry() { if (unreadable) { unreadable = false; error = null; book = load() } }
    fun dismissError() { if (!unreadable) error = null }

    fun change(replaceBook: Boolean = false, transform: (Book) -> Book) {
        if (unreadable) return
        try {
            val next = transform(book)
            write(next)
            book = next
            pending = if (replaceBook) emptyList() else pending.filter { it.target(next) != null }
            error = null
        } catch (e: Exception) { error = e.message ?: "Could not save scores. Try again." }
    }

    fun editScore(roundId: String, player: String, hole: Int, delta: Int, history: Boolean = false) {
        if (unreadable) return
        val round = if (history) book.rounds.find { it.id == roundId } else book.active?.takeIf { it.id == roundId }
        if (round == null || player !in round.players || hole !in round.course.pars.indices) return
        val intended = (round.score(player, hole) + delta).coerceIn(1, 30)
        saveScore(ScoreEdit(roundId, player, hole, intended, history, round.scores[player]?.getOrNull(hole), round.course.pars[hole]))
    }

    fun retryScore(edit: ScoreEdit) {
        if (edit in pending) saveScore(edit)
    }

    private fun saveScore(edit: ScoreEdit) {
        val round = edit.target(book) ?: return
        val delta = edit.intended - round.score(edit.player, edit.hole)
        val next = if (edit.history) {
            val updated = round.adjusted(edit.player, edit.hole, delta)
            book.copy(rounds = book.rounds.map { if (it.id == round.id) updated else it })
        } else book.copy(active = round.withScoreAt(edit.player, edit.hole, delta))
        try {
            write(next)
        } catch (e: Exception) {
            pending = pending.filterNot(edit::sameCell) + edit
            error = null
            return
        }
        book = next
        pending = pending.filter { !edit.sameCell(it) && it.target(next) != null }
        error = null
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
