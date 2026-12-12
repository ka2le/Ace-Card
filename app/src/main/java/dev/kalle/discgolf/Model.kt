package dev.kalle.discgolf

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

fun newId(): String = UUID.randomUUID().toString()
/** [removed] players leave the Players list and new rounds; past scorecards keep their name and scores. */
data class Player(val id: String = newId(), val name: String = "", val removed: Boolean = false)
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
    val assumeCurrentPar: Boolean = true) {
    val rosterOpen get() = recorded.isEmpty() && scores.values.all { row -> row.all { it == null } }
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
        return copy(scores = updated, recorded = if (players.all { updated[it]?.getOrNull(at) != null }) recorded + at else recorded)
    }
    fun commit(): Round {
        require(players.isNotEmpty()) { uiText("Add a player first", "Lägg till en spelare först") }
        return copy(recorded = recorded + hole, scores = scores + players.associateWith { player ->
            (scores[player] ?: List(course.pars.size) { null }).mapIndexed { i, s -> if (i == hole) score(player) else s }
        })
    }
    /** Next hole (or the next unplayed one) is possible: there is a group and somewhere to go. */
    val canAdvance get() = players.isNotEmpty() && (hole < course.pars.lastIndex || (recorded + hole).size < course.pars.size)
    fun next(): Round = commit().let { it.copy(hole = if (hole < course.pars.lastIndex) hole + 1 else it.frontier, joinHole = null, joining = emptyList()) }
    fun previous(): Round = copy(hole = maxOf(0, hole - 1), joinHole = null, joining = emptyList())
    /** The next hole to return to after reaching the end with a gap in the scorecard. */
    val frontier get() = course.pars.indices.firstOrNull { it !in recorded } ?: course.pars.lastIndex
    fun canGoTo(target: Int) = target in course.pars.indices
    fun goTo(target: Int): Round { require(canGoTo(target)) { uiText("Choose a hole on this course", "Välj ett hål på den här banan") }; return copy(hole = target, joinHole = null, joining = emptyList()) }
    fun finish(): Round {
        val done = commit()
        require(done.recorded.size == course.pars.size) { uiText("Record every hole before finishing", "Registrera alla hål innan du slutför rundan") }
        return done.copy(finished = System.currentTimeMillis())
    }
    /** Correct or enter a saved score; a hole becomes played when every player's score is entered. */
    fun adjusted(player: String, at: Int, delta: Int): Round {
        require(player in players && at in course.pars.indices) { uiText("Choose a player and hole on this scorecard", "Välj en spelare och ett hål på det här scorekortet") }
        val row = scores[player] ?: List(course.pars.size) { null }
        val updated = scores + (player to row.mapIndexed { i, s -> if (i == at) (score(player, at) + delta).coerceIn(1, 30) else s })
        val played = if (players.all { updated[it]?.getOrNull(at) != null }) recorded + at else recorded
        return copy(scores = updated, recorded = played,
            finished = finished ?: if (played.size == course.pars.size) System.currentTimeMillis() else null)
    }
    fun counts(player: String, at: Int) = at in recorded || (assumeCurrentPar && at == hole) || scores[player]?.getOrNull(at) != null
    fun total(player: String): Int = course.pars.indices.filter { counts(player, it) }.sumOf { score(player, it) }
    fun relative(player: String): Int = course.pars.indices.filter { counts(player, it) }.sumOf { score(player, it) - course.pars[it] }
    fun revisedCourse(revision: Course): Round {
        require(finished == null && revision.id == course.id && revision.layoutId == course.layoutId) { uiText("Only this round's layout can be updated", "Endast den här rundans slinga kan uppdateras") }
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
            val original = parChanges[i] ?: course.pars.getOrNull(i)
            if (original != null && original != updated.pars[i]) i to original else null
        }.toMap()
        return copy(course = updated, hole = hole.coerceAtMost(updated.pars.lastIndex), scores = adjusted,
            recorded = recorded.filter { it in updated.pars.indices }.toSet(), parChanges = changes)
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
        if (rosterOpen && !adding) return copy(players = next, scores = scores.filterKeys { it in next })
        // Mid-round: whoever takes an existing spot keeps that spot's scores (a wrong name fixed after a
        // few holes); a new spot starts on par for every hole already played (adjustable later).
        val row = old?.let { scores[it] } ?: List(course.pars.size) { i -> if (i in recorded) course.pars[i] else null }
        return copy(players = next, scores = scores.filterKeys { it in next } + (player?.let { mapOf(it to row) } ?: emptyMap()),
            joining = joining.filter { it != old } + listOfNotNull(player))
    }
}
data class Book(val courses: List<Course> = emptyList(), val players: List<Player> = emptyList(),
    val rounds: List<Round> = emptyList(), val active: Round? = null, val lastCourse: String? = null,
    val lastPlayers: List<String> = players.map { it.id }, val draft: Course? = null,
    val importImages: List<String> = emptyList(), val importNote: String = "",
    /** The player marked "This is me", if any. */
    val me: String? = null,
    /** Catalog IDs already considered, including courses the user deleted or already had. */
    val catalogSeen: Set<String> = emptySet())

fun Book.endingRound(): Book {
    val r = active ?: return this
    val saved = if (r.players.isEmpty()) null else r.commit().let { if (it.recorded.size == it.course.pars.size) it.finish() else it }
    return copy(active = null, rounds = rounds + listOfNotNull(saved), lastPlayers = r.players, lastCourse = r.course.id)
}

/** Players that can be picked: everyone not deleted. */
val Book.roster get() = players.filterNot { it.removed }

fun Book.startingRound(course: Course, stopCurrent: Boolean = false): Book {
    require(course.parsVerified) { (if (AppLanguage.swedish) "Kontrollera par för ${course.name} innan du börjar" else "Check the pars for ${course.name} before starting") }
    require(active == null || stopCurrent) { uiText("Stop the current round before starting another", "Avsluta pågående runda innan du startar en ny") }
    val book = if (active != null) endingRound() else this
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
    return copy(courses = courses.filterNot { it.id == id }, draft = draft?.takeIf { it.id != id },
        lastCourse = lastCourse.takeIf { it != id })
}

fun Book.courseEditProblem(course: Course): String? {
    val valid = runCatching { course.checked() }.getOrNull() ?: return null
    return active?.takeIf { it.course.id == valid.id && it.course.layoutId == valid.layoutId }?.let { runCatching { it.revisedCourse(valid) }.exceptionOrNull()?.message }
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

object Codec {
    fun course(c: Course) = JSONObject().put("id", c.id).put("name", c.name).put("layout", c.layout).put("pars", JSONArray(c.pars))
        .put("bundled", c.bundled).put("starred", c.starred).put("area", c.area).put("source", c.source).put("parsVerified", c.parsVerified)
        .put("layoutId", c.layoutId).put("layouts", JSONArray(c.layouts.map { l -> JSONObject().put("id", l.id).put("name", l.name)
            .put("pars", JSONArray(l.pars)).put("source", l.source).put("parsVerified", l.parsVerified) }))
        .apply { c.point?.let { put("lat", it.lat); put("lon", it.lon) } }
    fun course(j: JSONObject) = Course(j.getString("id"), j.getString("name"), j.getString("layout"),
        j.getJSONArray("pars").let { a -> (0 until a.length()).map { a.getInt(it) } },
        if (j.has("lat")) Point(j.getDouble("lat"), j.getDouble("lon")) else null,
        j.optBoolean("bundled"), j.optBoolean("starred"), j.optString("area"), j.optString("source"), j.optBoolean("parsVerified", true),
        j.optString("layoutId", "default"), j.optJSONArray("layouts")?.let { a -> (0 until a.length()).map { i ->
            val l = a.getJSONObject(i)
            CourseLayout(l.getString("id"), l.getString("name"), l.getJSONArray("pars").let { p -> (0 until p.length()).map { p.getInt(it) } },
                l.optString("source"), l.optBoolean("parsVerified", true))
        } } ?: emptyList())
    fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
    fun round(r: Round) = JSONObject().put("id", r.id).put("course", course(r.course)).put("players", JSONArray(r.players))
        .put("hole", r.hole).put("scores", JSONObject().apply { r.scores.forEach { (p, s) -> put(p, JSONArray(s.map { it ?: JSONObject.NULL })) } })
        .put("recorded", JSONArray(r.recorded.sorted())).put("started", r.started)
        .put("assumeCurrentPar", r.assumeCurrentPar)
        .put("parChanges", JSONObject().apply { r.parChanges.forEach { (hole, par) -> put(hole.toString(), par) } })
        .apply { r.joinHole?.let { put("joinHole", it); put("joining", JSONArray(r.joining)) } }
        .apply { r.finished?.let { put("finished", it) } }
    fun round(j: JSONObject): Round {
        val s = j.getJSONObject("scores")
        return Round(j.getString("id"), course(j.getJSONObject("course")), strings(j.getJSONArray("players")), j.getInt("hole"),
            s.keys().asSequence().associateWith { p -> s.getJSONArray(p).let { a -> (0 until a.length()).map { if (a.isNull(it)) null else a.getInt(it) } } },
            j.getJSONArray("recorded").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }, j.getLong("started"),
            if (j.has("finished")) j.getLong("finished") else null,
            j.optJSONObject("parChanges")?.let { changes -> changes.keys().asSequence().associate { it.toInt() to changes.getInt(it) } } ?: emptyMap(),
            if (j.has("joinHole")) j.getInt("joinHole") else null, strings(j.optJSONArray("joining")), j.optBoolean("assumeCurrentPar", true))
    }
    fun encode(b: Book) = JSONObject().put("version", 1).put("courses", JSONArray(b.courses.map(::course)))
        .put("players", JSONArray(b.players.map { JSONObject().put("id", it.id).put("name", it.name).apply { if (it.removed) put("removed", true) } }))
        .put("rounds", JSONArray(b.rounds.map(::round))).put("lastPlayers", JSONArray(b.lastPlayers))
        .put("images", JSONArray(b.importImages)).put("note", b.importNote).put("catalogSeen", JSONArray(b.catalogSeen.toList()))
        .apply { b.active?.let { put("active", round(it)) }; b.lastCourse?.let { put("lastCourse", it) }; b.draft?.let { put("draft", course(it)) }; b.me?.let { put("me", it) } }.toString()
    fun decode(text: String): Book {
        val j = JSONObject(text)
        require(j.getInt("version") == 1) { uiText("Unsupported scorebook version", "Den här versionen av resultatboken stöds inte") }
        fun <T> read(key: String, transform: (JSONObject) -> T): List<T> = j.getJSONArray(key).let { a -> (0 until a.length()).map { transform(a.getJSONObject(it)) } }
        return Book(read("courses", ::course), read("players") { Player(it.getString("id"), it.getString("name"), it.optBoolean("removed")) }, read("rounds", ::round),
            j.optJSONObject("active")?.let(::round), j.optString("lastCourse").takeIf { it.isNotBlank() }, strings(j.optJSONArray("lastPlayers")),
            j.optJSONObject("draft")?.let(::course), strings(j.optJSONArray("images")), j.optString("note"),
            j.optString("me").takeIf { it.isNotBlank() }, strings(j.optJSONArray("catalogSeen")).toSet())
    }
}

/** Import is deliberately strict: an uncertain or missing par stays a reviewable error. */
fun importedCourse(raw: String, draft: Course): Course {
    val clean = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val j = JSONObject(clean)
    val name = j.optString("name").trim()
    require(name.isNotEmpty() && name.length <= 200) { uiText("Codex could not read the course name. Edit it or try a clearer image.", "Codex kunde inte läsa banans namn. Redigera namnet eller prova en tydligare bild.") }
    val holes = j.getJSONArray("pars")
    require(holes.length() in 1..36) { uiText("Codex returned an invalid number of holes. Your draft was kept.", "Codex angav ett ogiltigt antal hål. Utkastet finns kvar.") }
    val pars = (0 until holes.length()).map { i ->
        val p = holes.opt(i)
        require(p is Number && p.toDouble() == p.toInt().toDouble() && p.toInt() in 1..9) { (if (AppLanguage.swedish) "Det går inte att läsa par för hål ${i + 1}. Utkastet finns kvar. Ange par manuellt eller prova en tydligare bild." else "Hole ${i + 1} has no readable par. Your draft was kept; edit it manually or try a clearer image.") }
        p.toInt()
    }
    return draft.copy(name = name, layout = j.optString("layout").take(200).ifBlank { draft.layout }, pars = pars).checked()
}

/** Alternatives within each selection; course and player selections narrow one another. */
fun Book.historyMatching(courses: Collection<String>, people: Collection<String>): List<Round> = rounds.asReversed().filter { r ->
    (courses.isEmpty() || r.course.id in courses) && (people.isEmpty() || r.players.any { it in people })
}

data class HistoryChoice(val id: String, val name: String, val detail: String, val searchable: String = "$name $detail")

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
