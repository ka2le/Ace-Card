package dev.kalle.discgolf

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

internal class ScoreFile(directory: File) {
    private val file = File(directory, "scorebook.json")
    private val pending = File(directory, "scorebook.json.new")
    private val backup = File(directory, "scorebook.json.bak")

    // AtomicFile.finishWrite can silently log a failed sync or rename. Only publish
    // a scorebook after the checked replacement in the same private directory.
    private fun replaceWith(source: File) {
        Files.move(source.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    fun read(): Book = when {
        // A legacy AtomicFile backup takes precedence. Validate it before replacing anything.
        !Files.notExists(backup.toPath()) -> Codec.decode(backup.readText()).also { replaceWith(backup) }
        Files.notExists(file.toPath()) -> Book()
        else -> Codec.decode(file.readText())
    }

    fun write(book: Book) {
        val data = Codec.encode(book).toByteArray()
        pending.outputStream().use { output ->
            output.write(data)
            output.fd.sync()
        }
        replaceWith(pending)
    }
}

class ScoreStore internal constructor(private val read: () -> Book, private val write: (Book) -> Unit) {
    private constructor(file: ScoreFile) : this(file::read, file::write)
    constructor(context: Context) : this(ScoreFile(context.filesDir))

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

    fun discardScore(edit: ScoreEdit) { pending = pending - edit }

    // Include failed edits in the same write as a hole commit or archival. A failed
    // transition leaves both the stored round and its original retries untouched.
    private fun Round.withPendingScores(at: Int? = null): Round =
        pending.fold(this) { current, edit ->
            if (edit.history || edit.target(book) == null || (at != null && edit.hole != at)) current
            else current.withScoreAt(edit.player, edit.hole, edit.intended - current.score(edit.player, edit.hole))
        }

    private fun Book.beforeArchiving() = copy(active = active?.withPendingScores())
    fun endingPreview(): Round? = book.active?.withPendingScores()

    fun resume(id: String) = change { b ->
        require(pending.none { it.roundId == id }) {
            uiText("Retry or discard the unsaved score first", "Försök spara igen eller kasta ändringen först")
        }
        b.resumingRound(id)
    }

    fun clearScore(id: String, player: String, hole: Int) = change { b ->
        val round = b.rounds.single { it.id == id }
        b.copy(rounds = b.rounds.map { if (it.id == id) round.cleared(player, hole) else it })
    }

    /** Undo only the cleared cell. Keep independent changes elsewhere on this card. */
    fun restoreScore(id: String, player: String, hole: Int, value: Int) = change { b ->
        val round = b.rounds.singleOrNull { it.id == id }
        require(round != null && round.scores[player]?.getOrNull(hole) == null &&
            pending.none { it.roundId == id && it.player == player && it.hole == hole }) {
            uiText("This score has changed", "Resultatet har ändrats")
        }
        b.copy(rounds = b.rounds.map { if (it.id == id) it.adjusted(player, hole, value - it.course.pars[hole]) else it })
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
    fun round(transform: (Round) -> Round) = change { b ->
        val source = b.active ?: return@change b
        val target = transform(source)
        // Both the button and a completed swipe pass a precomputed next() round.
        val committed = source.hole !in source.recorded && source.hole in target.recorded
        b.copy(active = if (committed) target.withPendingScores(source.hole) else target)
    }
    fun start(course: Course, stopCurrent: Boolean = false, fillPar: Boolean = true) =
        change { it.beforeArchiving().startingRound(course, stopCurrent, fillPar) }
    fun selectLayout(course: Course, id: String) = change { b ->
        fun select(c: Course) = if (c.id == course.id && c.availableLayouts.any { it.id == id }) c.selectingLayout(id) else c
        b.copy(courses = b.courses.map { if (it.id == course.id) it.selectingLayout(id) else it },
            draft = b.draft?.let(::select), otherDrafts = b.otherDrafts.map { it.copy(course = select(it.course)) })
    }
    fun finish() = change { b ->
        val r = b.active ?: return@change b
        val done = r.withPendingScores().finish()
        b.archive(done)
    }
    fun endEarly(fillPar: Boolean = true) = change { it.beforeArchiving().endingRound(fillPar) }

    fun undoEnding(previous: Book, after: Book) = change { current ->
        require(current == after && pending.none { it.roundId == after.active?.id || it.roundId == previous.active?.id }) {
            uiText("The round has changed. Your new scores were kept.", "Rundan har ändrats. Dina nya resultat finns kvar.")
        }
        previous
    }
    fun star(course: Course) = change { b ->
        val next = b.courses.firstOrNull { it.id == course.id }?.let { it.copy(starred = !it.starred) } ?: return@change b
        b.copy(courses = b.courses.map { if (it.id == next.id) next else it },
            draft = b.draft?.let { if (it.id == next.id) it.copy(starred = next.starred) else it },
            otherDrafts = b.otherDrafts.map { if (it.course.id == next.id) it.copy(course = it.course.copy(starred = next.starred)) else it })
    }
    fun addPlayer(name: String = "", slot: Int? = null): Player? {
        val p = Player(name = name)
        change { b ->
            val round = if (slot == null) b.active else requireNotNull(b.active).replacePlayer(slot, p.id)
            b.copy(players = b.players + p, active = round)
        }
        return p.takeIf { error == null && !unreadable }
    }
    fun openCourse(course: Course?) = change { b ->
        val editing = b.editingCourse(course)
        val draft = editing.draft ?: return@change editing
        if (course != null && draft.layoutId != course.layoutId && draft.name.isNotBlank() &&
            editing.courseEditProblem(draft) == null && draft.availableLayouts.any { it.id == course.layoutId })
            editing.copy(draft = draft.selectingLayout(course.layoutId))
        else editing
    }

    fun draft(course: Course, restoredPars: Map<Int, Int> = emptyMap()) = change { previous ->
        val b = previous.editingCourse(course)
        val valid = runCatching { course.checked() }.getOrNull()?.takeIf { b.courseEditProblem(it) == null }
        b.copy(draft = course, courses = b.courses.map { if (it.id == course.id && valid != null) valid else it },
            active = valid?.let { b.roundUsingLayout(it)?.revisedCourse(it, restoredPars) } ?: b.active)
    }
    fun saveCourse() = change { b ->
        val c = b.draft!!.checked()
        // Edited courses keep their place in the user's order; new ones go last.
        val courses = if (b.courses.any { it.id == c.id }) b.courses.map { if (it.id == c.id) c else it } else b.courses + c
        b.closingDraft().copy(courses = courses,
            active = if (b.active?.resumed == false && b.active.course.id == c.id && b.active.course.layoutId == c.layoutId) b.active.revisedCourse(c) else b.active)
    }
}
