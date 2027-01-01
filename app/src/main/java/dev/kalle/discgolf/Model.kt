package dev.kalle.discgolf

import java.util.UUID
import kotlin.math.*

fun newId(): String = UUID.randomUUID().toString()
/** [removed] players leave the Players list and new rounds; past scorecards keep their name and scores. */
data class Player(val id: String = newId(), val name: String = "", val removed: Boolean = false,
    /** Until first reordered the original place in the complete player list is stable. */
    val tintSlot: Int? = null)
data class Point(val lat: Double, val lon: Double) {
    init { require(lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) { uiText("Choose valid GPS coordinates", "Välj giltiga GPS-koordinater") } }
}
data class CourseLayout(val id: String = newId(), val name: String, val pars: List<Int>,
    val source: String = "", val parsVerified: Boolean = true) {
    val par get() = pars.sum()
}

data class Course(val id: String = newId(), val name: String = "", val layout: String = "Standard",
    val pars: List<Int> = List(9) { 3 }, val point: Point? = null,
    val bundled: Boolean = false, val starred: Boolean = false, val area: String = "",
    val source: String = "", val parsVerified: Boolean = true,
    val layoutId: String = "default", val layouts: List<CourseLayout> = emptyList()) {
    val par get() = pars.sum()
    // The selected layout stays in the legacy fields so old scorecards remain readable.
    val availableLayouts get() = layouts.map { if (it.id == layoutId) currentLayout else it }
        .let { if (it.any { l -> l.id == layoutId }) it else listOf(currentLayout) + it }
    val currentLayout get() = CourseLayout(layoutId, layout, pars, source, parsVerified)
    fun selectingLayout(id: String): Course {
        val options = availableLayouts
        val selected = options.firstOrNull { it.id == id } ?: error((if (AppLanguage.swedish) "Välj en slinga för $name" else "Choose a layout for $name"))
        return copy(layoutId = selected.id, layout = selected.name, pars = selected.pars,
            source = selected.source, parsVerified = selected.parsVerified, layouts = options)
    }
    fun addingLayout(): Course {
        val added = CourseLayout(name = uiText("New layout", "Ny slinga"), pars = List(9) { 3 }, parsVerified = false)
        return copy(layouts = availableLayouts + added).selectingLayout(added.id)
    }
    fun checked(): Course {
        require(name.isNotBlank()) { uiText("Give this course a name", "Ge banan ett namn") }
        require(pars.size in 1..36 && pars.all { it in 1..9 }) { uiText("Use 1–36 holes, with pars from 1 to 9", "Använd 1–36 hål med par mellan 1 och 9") }
        return copy(name = name.trim(), layout = layout.trim().ifBlank { "Standard" })
    }
}
/** Keep the selected layout and its stored copy in sync for both par edits and count changes. */
internal fun Course.withEditedPars(values: List<Int>) =
    copy(pars = values, layouts = layouts.map { if (it.id == layoutId) it.copy(pars = values) else it })

/** The editor owns this cache for one visit. Only the visible holes go into the draft. */
internal fun Course.resizeHoles(count: Int, remembered: MutableMap<String, List<Int>>): Course {
    val previous = remembered[layoutId].orEmpty()
    val all = pars + previous.drop(pars.size)
    remembered[layoutId] = all
    return withEditedPars(List(count) { all.getOrElse(it) { 3 } })
}

data class Round(val id: String = newId(), val course: Course, val players: List<String>,
    val hole: Int = 0, val scores: Map<String, List<Int?>> = emptyMap(), val recorded: Set<Int> = emptySet(),
    val started: Long = System.currentTimeMillis(), val finished: Long? = null,
    /** Original pars for holes changed during this round; retained with the finished scorecard. */
    val parChanges: Map<Int, Int> = emptyMap(),
    /** Set while players are being added mid-round: the hole it was opened on. Moving to another hole closes it. */
    val joinHole: Int? = null,
    /** Players added since [joinHole] opened. */
    val joining: List<String> = emptyList(),
    /** Live scoring assumes par on the displayed hole; imported cards count only supplied scores. */
    val assumeCurrentPar: Boolean = true,
    /** Holes left without submitting the whole group. Never infer visits from a high hole number. */
    val skipped: Set<Int> = emptySet(),
    /** A historical card in play keeps its own layout even if the course directory changes. */
    val resumed: Boolean = false) {
    val hasRecordedScores get() = recorded.isNotEmpty() || scores.values.any { row -> row.any { it != null } }
    val rosterOpen get() = !resumed && !hasRecordedScores
    /** Adding players mid-round, on this hole. */
    val adding get() = joinHole != null && joinHole == hole && finished == null
    /** Whether the player in this slot can still be swapped or removed: before the first score, or while adding. */
    fun canChange(index: Int) = index in 0..players.size && (rosterOpen || adding)
    /** Open the player picker on the current hole, as before the first score. */
    fun startingToAdd(): Round { require(finished == null) { uiText("This round is finished", "Rundan är avslutad") }; return copy(joinHole = hole, joining = emptyList()) }
    fun doneAdding(): Round = copy(joinHole = null, joining = emptyList())
    fun score(player: String, at: Int = hole): Int = scores[player]?.getOrNull(at) ?: course.pars[at]
    /** Entered results in course order; skipped holes and assumed current par are excluded. */
    fun scoredHoles(player: String): List<Int> = course.pars.indices.filter {
        it in recorded || scores[player]?.getOrNull(it) != null
    }
    fun withScore(player: String, delta: Int): Round {
        return withScoreAt(player, hole, delta)
    }
    fun withScoreAt(player: String, at: Int, delta: Int): Round {
        require(player in players && finished == null)
        require(at in course.pars.indices)
        val row = scores[player] ?: List(course.pars.size) { null }
        val updated = scores + (player to row.mapIndexed { i, s -> if (i == at) (score(player, at) + delta).coerceIn(1, 30) else s })
        val full = players.all { updated[it]?.getOrNull(at) != null }
        return copy(scores = updated, recorded = if (full) recorded + at else recorded,
            skipped = if (full) skipped - at else skipped)
    }
    fun commit(): Round {
        require(players.isNotEmpty()) { uiText("Add a player first", "Lägg till en spelare först") }
        return copy(recorded = recorded + hole, skipped = skipped - hole, scores = scores + players.associateWith { player ->
            (scores[player] ?: List(course.pars.size) { null }).mapIndexed { i, s -> if (i == hole) score(player) else s }
        })
    }
    /** Next hole (or the next unplayed one) is possible: there is a group and somewhere to go. */
    val canAdvance get() = players.isNotEmpty() && (hole < course.pars.lastIndex || (recorded + hole).size < course.pars.size)
    fun next(): Round = commit().let { it.copy(hole = if (hole < course.pars.lastIndex) hole + 1 else it.frontier, joinHole = null, joining = emptyList()) }
    fun previous(): Round = goTo(maxOf(0, hole - 1))
    /** The next hole to return to after reaching the end with a gap in the scorecard. */
    val frontier get() = course.pars.indices.firstOrNull { it !in recorded } ?: course.pars.lastIndex
    fun canGoTo(target: Int) = target in course.pars.indices
    fun goTo(target: Int): Round {
        require(canGoTo(target)) { uiText("Choose a hole on this course", "Välj ett hål på den här banan") }
        return doneAdding().copy(hole = target,
            skipped = if (hole != target && hole !in recorded) skipped + hole else skipped)
    }
    fun incomplete(at: Int) = at !in recorded && (at in skipped || scores.values.any { it.getOrNull(at) != null })
    fun finish(): Round {
        val done = commit()
        require(done.recorded.size == course.pars.size) { uiText("Record every hole before finishing", "Registrera alla hål innan du slutför rundan") }
        return done.doneAdding().copy(finished = System.currentTimeMillis(), resumed = false)
    }
    /** Correct or enter a saved score; a hole becomes played when every player's score is entered. */
    fun adjusted(player: String, at: Int, delta: Int): Round {
        require(player in players && at in course.pars.indices) { uiText("Choose a player and hole on this scorecard", "Välj en spelare och ett hål på det här scorekortet") }
        val row = scores[player] ?: List(course.pars.size) { null }
        val updated = scores + (player to row.mapIndexed { i, s -> if (i == at) (score(player, at) + delta).coerceIn(1, 30) else s })
        val played = if (players.all { updated[it]?.getOrNull(at) != null }) recorded + at else recorded
        return copy(scores = updated, recorded = played, skipped = skipped - played,
            finished = finished ?: if (played.size == course.pars.size) System.currentTimeMillis() else null)
    }
    fun cleared(player: String, at: Int): Round {
        require(finished == null && player in players && scores[player]?.getOrNull(at) != null)
        val row = scores.getValue(player).toMutableList().apply { this[at] = null }
        return copy(scores = scores + (player to row), recorded = recorded - at, skipped = skipped + at,
            assumeCurrentPar = false)
    }
    fun recordedTotal(player: String) = scores[player].orEmpty().filterNotNull().sum()
    fun estimatesPar(player: String) = assumeCurrentPar && hole !in recorded && scores[player]?.getOrNull(hole) == null
    fun counts(player: String, at: Int) = at in recorded || (assumeCurrentPar && at == hole) || scores[player]?.getOrNull(at) != null
    fun total(player: String): Int = course.pars.indices.filter { counts(player, it) }.sumOf { score(player, it) }
    fun relative(player: String): Int = course.pars.indices.filter { counts(player, it) }.sumOf { score(player, it) - course.pars[it] }
    fun revisedCourse(revision: Course, restoredPars: Map<Int, Int> = emptyMap()): Round {
        require(!resumed && finished == null && revision.id == course.id && revision.layoutId == course.layoutId) { uiText("Only this round's layout can be updated", "Endast den här rundans slinga kan uppdateras") }
        val updated = revision.checked()
        val removed = course.pars.indices.firstOrNull { i -> i >= updated.pars.size && (i in recorded || scores.values.any { it.getOrNull(i) != null }) }
        require(removed == null) { (if (AppLanguage.swedish) "Det finns resultat på hål ${removed!! + 1}. Behåll hålet eller avsluta rundan innan du kortar banan." else "Hole ${removed!! + 1} has recorded scores. Keep that hole or finish this round before shortening the course.") }
        val adjusted = scores.mapValues { (_, row) ->
            List(updated.pars.size) { i -> row.getOrNull(i)?.let { value ->
                val score = value + updated.pars[i] - course.pars[i]
                require(score in 1..30) { (if (AppLanguage.swedish) "Hål ${i + 1} skulle få $score kast. Ändra par eller rätta resultatet först." else "Hole ${i + 1} would have $score throws. Change its par or correct its score first.") }
                score
            } }
        }
        val changes = updated.pars.indices.mapNotNull { i ->
            val original = parChanges[i] ?: course.pars.getOrNull(i) ?: restoredPars[i]
            if (original != null && original != updated.pars[i]) i to original else null
        }.toMap()
        return copy(course = updated, hole = hole.coerceAtMost(updated.pars.lastIndex), scores = adjusted,
            recorded = recorded.filter { it in updated.pars.indices }.toSet(), parChanges = changes,
            skipped = skipped.filter { it in updated.pars.indices }.toSet())
    }
    fun replacePlayer(index: Int, player: String?): Round {
        require(rosterOpen || adding) { uiText("Players are fixed after the first score", "Det går inte att ändra spelarlistan efter första resultatet") }
        val old = players.getOrNull(index)
        if (old == player) return this
        // Choosing someone already in the round swaps the two places (throwing order); everyone keeps their own scores.
        val at = player?.let { players.indexOf(it) } ?: -1
        if (at >= 0) {
            require(old != null) { uiText("This player is already playing", "Spelaren är redan med") }
            return copy(players = players.toMutableList().apply { this[at] = old; this[index] = player!! })
        }
        val next = players.toMutableList()
        if (index == next.size) { if (player != null) next.add(player) }
        else if (player == null) next.removeAt(index) else next[index] = player
        require(!resumed || next.isNotEmpty()) { uiText("Keep at least one player on this scorecard", "Behåll minst en spelare på scorekortet") }
        if (rosterOpen && !adding) return copy(players = next, scores = scores.filterKeys { it in next })
        // Mid-round: whoever takes an existing spot keeps that spot's scores (a wrong name fixed after a
        // few holes); a new spot starts on par for every hole already played (adjustable later).
        val row = old?.let { scores[it] } ?: List(course.pars.size) { i -> if (i in recorded) course.pars[i] else null }
        return copy(players = next, scores = scores.filterKeys { it in next } + (player?.let { mapOf(it to row) } ?: emptyMap()),
            joining = joining.filter { it != old } + listOfNotNull(player))
    }
}
data class CourseDraft(val course: Course, val images: List<String> = emptyList(), val note: String = "")

data class Book(val courses: List<Course> = emptyList(), val players: List<Player> = emptyList(),
    val rounds: List<Round> = emptyList(), val active: Round? = null, val lastCourse: String? = null,
    val lastPlayers: List<String> = players.map { it.id }, val draft: Course? = null,
    val importImages: List<String> = emptyList(), val importNote: String = "",
    /** The player marked "This is me", if any. */
    val me: String? = null,
    /** Catalog IDs already considered, including courses the user deleted or already had. */
    val catalogSeen: Set<String> = emptySet(),
    val otherDrafts: List<CourseDraft> = emptyList())

val Book.currentDraft get() = draft?.let { CourseDraft(it, importImages, importNote) }
val Book.allDraftImages get() = importImages + otherDrafts.flatMap { it.images }
val Book.draftCount get() = otherDrafts.size + if (draft != null) 1 else 0

// Keep the foreground draft in the original fields for existing scorebooks.
private fun Book.showDraft(next: CourseDraft?, others: List<CourseDraft>) = copy(
    draft = next?.course, importImages = next?.images.orEmpty(), importNote = next?.note.orEmpty(), otherDrafts = others)

fun Book.editingCourse(course: Course?): Book {
    // Older web exports can contain attachments without a course. Keep them separate.
    if (draft == null && (importImages.isNotEmpty() || importNote.isNotEmpty())) return copy(draft = Course()).editingCourse(course)
    val target = course ?: otherDrafts.find { draft -> courses.none { it.id == draft.course.id } }?.course ?: draft ?: Course()
    if (draft?.id == target.id) return this
    val saved = otherDrafts.find { it.course.id == target.id }
    val others = otherDrafts.filterNot { it == saved } + listOfNotNull(currentDraft)
    return showDraft(saved ?: CourseDraft(target), others)
}

fun Book.closingDraft(): Book = showDraft(otherDrafts.lastOrNull(), otherDrafts.dropLast(1))

/** Return a resumed card to its original place in time, retaining its one permanent identity. */
internal fun Book.archive(saved: Round?): Book {
    val r = active ?: return this
    require(rounds.none { it.id == r.id } && (saved == null || saved.id == r.id))
    val history = if (saved == null) rounds else rounds.toMutableList().apply {
        val position = indexOfLast { it.started <= saved.started } + 1
        add(position, saved)
    }
    return copy(active = null, rounds = history, lastPlayers = r.players, lastCourse = r.course.id)
}

fun Book.endingRound(fillPar: Boolean = true): Book {
    val r = active ?: return this
    val saved = if (r.players.isEmpty()) null else {
        val card = (if (fillPar) r.commit() else r).doneAdding().copy(resumed = false, assumeCurrentPar = false)
        if (card.recorded.size == card.course.pars.size) card.finish() else card
    }
    return archive(saved)
}

fun Book.resumingRound(id: String): Book {
    require(active == null) { uiText("End the current round first", "Avsluta den pågående rundan först") }
    val saved = rounds.singleOrNull { it.id == id }
    require(saved != null && saved.finished == null && saved.players.isNotEmpty() &&
        saved.recorded.size < saved.course.pars.size && saved.players.all { id -> players.any { it.id == id } }) {
        uiText("This scorecard can no longer be continued", "Det går inte längre att fortsätta rundan")
    }
    return copy(rounds = rounds - saved, active = saved.doneAdding().copy(
        hole = saved.frontier, resumed = true, assumeCurrentPar = true))
}

/** Players that can be picked: everyone not deleted. */
val Book.roster get() = players.filterNot { it.removed }

fun Book.startingRound(course: Course, stopCurrent: Boolean = false, fillPar: Boolean = true): Book {
    require(course.parsVerified) { (if (AppLanguage.swedish) "Kontrollera par för ${course.name} innan du börjar" else "Check the pars for ${course.name} before starting") }
    require(active == null || stopCurrent) { uiText("Stop the current round before starting another", "Avsluta pågående runda innan du startar en ny") }
    val book = if (active != null) endingRound(fillPar) else this
    val group = book.lastPlayers.filter { id -> book.roster.any { it.id == id } }
        .ifEmpty { listOfNotNull(book.me?.takeIf { id -> book.roster.any { it.id == id } }) }
    return book.copy(active = Round(course = course, players = group), lastCourse = course.id)
}

/**
 * Delete a player from the list. Played rounds keep their scores and name. A round still choosing
 * its group drops them; a round already being scored keeps them until it ends.
 */
fun Book.withoutPlayer(id: String): Book = copy(
    players = players.map { if (it.id == id) it.copy(removed = true) else it },
    lastPlayers = lastPlayers - id, me = me.takeIf { it != id },
    active = active?.let { r -> if (id in r.players && (r.rosterOpen || id in r.joining)) r.replacePlayer(r.players.indexOf(id), null) else r })

/** Undo [withoutPlayer]: bring the player back with their place in the last group, "me" and round slot. */
fun Book.restoringPlayer(id: String, before: Book): Book = copy(
    players = players.map { if (it.id == id) it.copy(removed = false) else it },
    lastPlayers = if (id in before.lastPlayers && id !in lastPlayers) before.lastPlayers.filter { it in lastPlayers || it == id } else lastPlayers,
    me = if (before.me == id && me == null) id else me,
    active = active?.let { r ->
        val slot = before.active?.takeIf { it.id == r.id }?.players?.indexOf(id) ?: -1
        if (slot >= 0 && r.rosterOpen && id !in r.players) r.replacePlayer(r.players.size, id).let { placed ->
            placed.copy(players = placed.players.moved(placed.players.lastIndex, slot.coerceAtMost(placed.players.lastIndex)))
        } else r
    })

/** Delete a saved course. Played rounds keep their own copy of its layout. */
fun Book.withoutCourse(id: String): Book {
    require(active?.course?.id != id) { uiText("End the round on this course before deleting it", "Avsluta rundan på banan innan du tar bort den") }
    val kept = if (draft?.id == id) closingDraft() else copy(otherDrafts = otherDrafts.filterNot { it.course.id == id })
    return kept.copy(courses = courses.filterNot { it.id == id },
        lastCourse = lastCourse.takeIf { it != id })
}

internal fun Book.roundUsingLayout(course: Course) = active?.takeIf {
    !it.resumed && it.course.id == course.id && it.course.layoutId == course.layoutId
}

fun Book.courseEditProblem(course: Course): String? {
    val valid = runCatching { course.checked() }.getOrNull() ?: return null
    return roundUsingLayout(valid)?.let { runCatching { it.revisedCourse(valid) }.exceptionOrNull()?.message }
}

fun distance(a: Point, b: Point): Double {
    val r = Math.PI / 180
    val v = sin((b.lat - a.lat) * r / 2).pow(2) + cos(a.lat * r) * cos(b.lat * r) * sin((b.lon - a.lon) * r / 2).pow(2)
    return 6371000 * 2 * atan2(sqrt(v), sqrt((1 - v).coerceAtLeast(0.0)))
}
fun suggestedCourse(courses: List<Course>, location: Point?, last: String?, accuracy: Float = 0f): Course? {
    if (location != null && accuracy <= 1200f) {
        val nearby = courses.filter { it.point?.let { p -> distance(p, location) <= 1200 + accuracy.coerceAtLeast(0f) } == true }
        if (nearby.isNotEmpty()) return nearby.firstOrNull { it.id == last } ?: nearby.minBy { distance(it.point!!, location) }
    }
    return courses.firstOrNull { it.id == last } ?: courses.firstOrNull()
}
/** The list with the item at [from] moved to [to]; used by drag-to-reorder. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
fun relativeText(n: Int) = when { n == 0 -> "E"; n > 0 -> "+$n"; else -> "−${-n}" }
fun scoreName(score: Int, par: Int): String = when {
    score == 1 -> "ace"; score - par <= -3 -> "albatross"; score - par == -2 -> "eagle"; score - par == -1 -> "birdie"
    score == par -> "par"; score - par == 1 -> "bogey"; score - par == 2 -> uiText("double bogey", "dubbelbogey"); else -> (if (AppLanguage.swedish) "${relativeText(score - par)} mot par" else "${relativeText(score - par)} to par") }
data class Stats(val rounds: Int, val average: Double?, val best: Int?, val birdies: Int, val eagles: Int, val pars: Int, val bogeys: Int)
fun stats(player: String, rounds: List<Round>): Stats {
    val complete = rounds.filter { it.finished != null && player in it.players }
    val deltas = complete.flatMap { r -> r.course.pars.indices.map { r.score(player, it) - r.course.pars[it] } }
    return Stats(complete.size, complete.map { it.total(player) }.takeIf { it.isNotEmpty() }?.average(),
        complete.minOfOrNull { it.relative(player) }, deltas.count { it == -1 }, deltas.count { it <= -2 }, deltas.count { it == 0 }, deltas.count { it > 0 })
}

/** Alternatives within each selection; course and player selections narrow one another. */
fun Book.historyMatching(courses: Collection<String>, people: Collection<String>, together: Boolean = false): List<Round> = rounds.asReversed().filter { r ->
    (courses.isEmpty() || r.course.id in courses) && (people.isEmpty() ||
        if (together) r.players.containsAll(people) else r.players.any { it in people })
}

data class HistoryChoice(val id: String, val name: String, val detail: String, val searchable: String = "$name $detail")

internal val Course.historyLabel get() = name to displayLayout

internal fun List<Round>.layoutsWithDifferentPars(): Set<Pair<String, String>> =
    groupBy({ it.course.historyLabel }, { it.course.par })
        .filterValues { pars -> pars.any { it != pars.first() } }.keys

internal fun Round.extraProgress(player: String): Int? =
    if (finished != null) null else scoredHoles(player).size.takeIf { it != recorded.size }

fun Book.historyCourseChoices(): List<HistoryChoice> = rounds.groupBy { it.course.id }.map { (id, played) ->
    val snapshots = played.map { it.course }
    val current = courses.firstOrNull { it.id == id } ?: snapshots.last()
    val detail = snapshots.map { it.displayLayout }.distinct().joinToString(" · ")
    HistoryChoice(id, current.name, detail, "${current.name} ${snapshots.joinToString { "${it.name} ${it.displayLayout}" }}")
}.sortedBy { it.name.lowercase() }

fun Book.historyPlayerChoices(): List<HistoryChoice> {
    val played = rounds.flatMap { it.players }.toSet()
    return players.filter { it.id in played }.map { p ->
        HistoryChoice(p.id, p.name.ifBlank { uiText("Unnamed player", "Namnlös spelare") }, if (p.removed) uiText("Removed player", "Borttagen spelare") else "")
    }.sortedBy { it.name.lowercase() }
}
