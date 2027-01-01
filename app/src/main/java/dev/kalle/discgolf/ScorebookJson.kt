package dev.kalle.discgolf

import org.json.JSONArray
import org.json.JSONObject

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
        .apply { if (r.skipped.isNotEmpty()) put("skipped", JSONArray(r.skipped.sorted()))
            if (r.resumed) put("resumed", true) }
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
            if (j.has("joinHole")) j.getInt("joinHole") else null, strings(j.optJSONArray("joining")), j.optBoolean("assumeCurrentPar", true),
            j.optJSONArray("skipped")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }.orEmpty(), j.optBoolean("resumed"))
    }
    fun encode(b: Book) = JSONObject().put("version", 1).put("courses", JSONArray(b.courses.map(::course)))
        .put("players", JSONArray(b.players.map { JSONObject().put("id", it.id).put("name", it.name).apply {
            if (it.removed) put("removed", true)
            it.tintSlot?.let { slot -> put("tintSlot", slot) }
        } }))
        .put("rounds", JSONArray(b.rounds.map(::round))).put("lastPlayers", JSONArray(b.lastPlayers))
        .put("images", JSONArray(b.importImages)).put("note", b.importNote).put("catalogSeen", JSONArray(b.catalogSeen.toList()))
        .apply { if (b.otherDrafts.isNotEmpty()) put("otherDrafts", JSONArray(b.otherDrafts.map {
            JSONObject().put("course", course(it.course)).put("images", JSONArray(it.images)).put("note", it.note)
        })) }
        .apply { b.active?.let { put("active", round(it)) }; b.lastCourse?.let { put("lastCourse", it) }; b.draft?.let { put("draft", course(it)) }; b.me?.let { put("me", it) } }.toString()
    fun decode(text: String): Book {
        val j = JSONObject(text)
        require(j.getInt("version") == 1) { uiText("Unsupported scorebook version", "Den här versionen av resultatboken stöds inte") }
        fun <T> read(key: String, transform: (JSONObject) -> T): List<T> = j.getJSONArray(key).let { a -> (0 until a.length()).map { transform(a.getJSONObject(it)) } }
        return Book(read("courses", ::course), read("players") { Player(it.getString("id"), it.getString("name"), it.optBoolean("removed"),
            if (it.has("tintSlot")) it.getInt("tintSlot") else null) }, read("rounds", ::round),
            j.optJSONObject("active")?.let(::round), j.optString("lastCourse").takeIf { it.isNotBlank() }, strings(j.optJSONArray("lastPlayers")),
            j.optJSONObject("draft")?.let(::course), strings(j.optJSONArray("images")), j.optString("note"),
            j.optString("me").takeIf { it.isNotBlank() }, strings(j.optJSONArray("catalogSeen")).toSet(),
            if (!j.has("otherDrafts")) emptyList() else read("otherDrafts") {
                CourseDraft(course(it.getJSONObject("course")), strings(it.getJSONArray("images")), it.getString("note"))
            })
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
