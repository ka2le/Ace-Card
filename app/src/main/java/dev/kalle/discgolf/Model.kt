package dev.kalle.discgolf

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

fun newId(): String = UUID.randomUUID().toString()
data class Player(val id: String = newId(), val name: String = "")
data class Point(val lat: Double, val lon: Double) {
    init { require(lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) { "Choose valid GPS coordinates" } }
}
data class Course(val id: String = newId(), val name: String = "", val layout: String = "Standard",
    val pars: List<Int> = List(18) { 3 }, val point: Point? = null) {
    val par get() = pars.sum()
    fun checked(): Course {
        require(name.isNotBlank()) { "Give this course a name" }
        require(pars.size in 1..36 && pars.all { it in 1..9 }) { "Use 1–36 holes, with pars from 1 to 9" }
        return copy(name = name.trim(), layout = layout.trim().ifBlank { "Standard" })
    }
}
data class Round(val id: String = newId(), val course: Course, val players: List<String>,
    val hole: Int = 0, val scores: Map<String, List<Int?>> = emptyMap(), val recorded: Set<Int> = emptySet(),
    val started: Long = System.currentTimeMillis(), val finished: Long? = null) {
    val rosterOpen get() = recorded.isEmpty() && scores.values.all { row -> row.all { it == null } }
    fun score(player: String, at: Int = hole): Int = scores[player]?.getOrNull(at) ?: course.pars[at]
    fun withScore(player: String, delta: Int): Round {
        require(player in players && finished == null)
        val row = scores[player] ?: List(course.pars.size) { null }
        return copy(scores = scores + (player to row.mapIndexed { i, s -> if (i == hole) (score(player) + delta).coerceIn(1, 30) else s }))
    }
    fun commit(): Round {
        require(players.isNotEmpty()) { "Add a player first" }
        return copy(recorded = recorded + hole, scores = scores + players.associateWith { player ->
            (scores[player] ?: List(course.pars.size) { null }).mapIndexed { i, s -> if (i == hole) score(player) else s }
        })
    }
    fun next(): Round = commit().let { it.copy(hole = minOf(hole + 1, course.pars.lastIndex)) }
    fun previous(): Round = copy(hole = maxOf(0, hole - 1))
    fun finish(): Round {
        val done = commit()
        require(done.recorded.size == course.pars.size) { "Record every hole before finishing" }
        return done.copy(finished = System.currentTimeMillis())
    }
    fun total(player: String): Int = course.pars.indices.filter { it in recorded || it == hole }.sumOf { score(player, it) }
    fun relative(player: String): Int = course.pars.indices.filter { it in recorded || it == hole }.sumOf { score(player, it) - course.pars[it] }
    fun replacePlayer(index: Int, player: String?): Round {
        require(rosterOpen) { "Players are fixed after the first score" }
        require(player == null || players.withIndex().none { it.index != index && it.value == player }) { "This player is already playing" }
        val next = players.toMutableList()
        if (index == next.size) { if (player != null) next.add(player) }
        else if (player == null) next.removeAt(index) else next[index] = player
        return copy(players = next, scores = scores.filterKeys { it in next })
    }
}
data class Book(val courses: List<Course> = emptyList(), val players: List<Player> = listOf(Player(name = "You")),
    val rounds: List<Round> = emptyList(), val active: Round? = null, val lastCourse: String? = null,
    val lastPlayers: List<String> = players.map { it.id }, val draft: Course? = null,
    val importImages: List<String> = emptyList(), val importNote: String = "")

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
fun relativeText(n: Int) = when { n == 0 -> "E"; n > 0 -> "+$n"; else -> "−${-n}" }
data class Stats(val rounds: Int, val average: Double?, val best: Int?, val birdies: Int, val eagles: Int, val pars: Int, val bogeys: Int)
fun stats(player: String, rounds: List<Round>): Stats {
    val complete = rounds.filter { it.finished != null && player in it.players }
    val deltas = complete.flatMap { r -> r.course.pars.indices.map { r.score(player, it) - r.course.pars[it] } }
    return Stats(complete.size, complete.map { it.total(player) }.takeIf { it.isNotEmpty() }?.average(),
        complete.minOfOrNull { it.relative(player) }, deltas.count { it == -1 }, deltas.count { it <= -2 }, deltas.count { it == 0 }, deltas.count { it > 0 })
}

object Codec {
    fun course(c: Course) = JSONObject().put("id", c.id).put("name", c.name).put("layout", c.layout).put("pars", JSONArray(c.pars))
        .apply { c.point?.let { put("lat", it.lat); put("lon", it.lon) } }
    fun course(j: JSONObject) = Course(j.getString("id"), j.getString("name"), j.getString("layout"),
        j.getJSONArray("pars").let { a -> (0 until a.length()).map { a.getInt(it) } },
        if (j.has("lat")) Point(j.getDouble("lat"), j.getDouble("lon")) else null)
    fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
    fun round(r: Round) = JSONObject().put("id", r.id).put("course", course(r.course)).put("players", JSONArray(r.players))
        .put("hole", r.hole).put("scores", JSONObject().apply { r.scores.forEach { (p, s) -> put(p, JSONArray(s.map { it ?: JSONObject.NULL })) } })
        .put("recorded", JSONArray(r.recorded.sorted())).put("started", r.started).apply { r.finished?.let { put("finished", it) } }
    fun round(j: JSONObject): Round {
        val s = j.getJSONObject("scores")
        return Round(j.getString("id"), course(j.getJSONObject("course")), strings(j.getJSONArray("players")), j.getInt("hole"),
            s.keys().asSequence().associateWith { p -> s.getJSONArray(p).let { a -> (0 until a.length()).map { if (a.isNull(it)) null else a.getInt(it) } } },
            j.getJSONArray("recorded").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }, j.getLong("started"),
            if (j.has("finished")) j.getLong("finished") else null)
    }
    fun encode(b: Book) = JSONObject().put("version", 1).put("courses", JSONArray(b.courses.map(::course)))
        .put("players", JSONArray(b.players.map { JSONObject().put("id", it.id).put("name", it.name) }))
        .put("rounds", JSONArray(b.rounds.map(::round))).put("lastPlayers", JSONArray(b.lastPlayers))
        .put("images", JSONArray(b.importImages)).put("note", b.importNote)
        .apply { b.active?.let { put("active", round(it)) }; b.lastCourse?.let { put("lastCourse", it) }; b.draft?.let { put("draft", course(it)) } }.toString()
    fun decode(text: String): Book {
        val j = JSONObject(text)
        require(j.getInt("version") == 1) { "Unsupported scorebook version" }
        fun <T> read(key: String, transform: (JSONObject) -> T): List<T> = j.getJSONArray(key).let { a -> (0 until a.length()).map { transform(a.getJSONObject(it)) } }
        return Book(read("courses", ::course), read("players") { Player(it.getString("id"), it.getString("name")) }, read("rounds", ::round),
            j.optJSONObject("active")?.let(::round), j.optString("lastCourse").takeIf { it.isNotBlank() }, strings(j.optJSONArray("lastPlayers")),
            j.optJSONObject("draft")?.let(::course), strings(j.optJSONArray("images")), j.optString("note"))
    }
}

/** Import is deliberately strict: an uncertain or missing par stays a reviewable error. */
fun importedCourse(raw: String, draft: Course): Course {
    val clean = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val j = JSONObject(clean)
    val name = j.optString("name").trim()
    require(name.isNotEmpty() && name.length <= 200) { "Codex could not read the course name. Edit it or try a clearer image." }
    val holes = j.getJSONArray("pars")
    require(holes.length() in 1..36) { "Codex returned an invalid number of holes. Your draft was kept." }
    val pars = (0 until holes.length()).map { i ->
        val p = holes.opt(i)
        require(p is Number && p.toDouble() == p.toInt().toDouble() && p.toInt() in 1..9) { "Hole ${i + 1} has no readable par. Your draft was kept; edit it manually or try a clearer image." }
        p.toInt()
    }
    return draft.copy(name = name, layout = j.optString("layout").take(200).ifBlank { draft.layout }, pars = pars).checked()
}
