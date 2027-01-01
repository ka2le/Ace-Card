package dev.kalle.discgolf

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.Base64

/** A portable whole-book snapshot. Authentication and device preferences never enter this format. */
data class ScorebookArchive(val book: Book, val photos: Map<String, ByteArray>) {
    companion object {
        const val MAX_BYTES = 24 * 1024 * 1024
        private const val PHOTO_BYTES = 4 * 1024 * 1024
        private fun safeName(name: String) = name.matches(Regex("[A-Za-z0-9_-]+\\.jpg"))

        fun read(input: InputStream): ScorebookArchive {
            val out = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (true) {
                val count = input.read(chunk)
                if (count < 0) break
                require(out.size() + count <= MAX_BYTES) { "Scorebook exceeds the 24 MB restore limit." }
                out.write(chunk, 0, count)
            }
            return decode(out.toString(Charsets.UTF_8.name()))
        }

        fun capture(book: Book, directory: File): ScorebookArchive {
            validate(book)
            val photos = book.allDraftImages.associateWith { name ->
                require(safeName(name)) { "Invalid draft photo name." }
                val file = File(directory, name)
                require(file.isFile) { "A draft photo is missing. Remove or replace it before exporting." }
                require(file.length() in 1..PHOTO_BYTES.toLong()) { "A draft photo exceeds the 4 MB export limit." }
                file.readBytes()
            }
            return ScorebookArchive(book, photos)
        }

        fun decode(text: String): ScorebookArchive {
            require(text.toByteArray().size <= MAX_BYTES) { "Scorebook exceeds the 24 MB restore limit." }
            val root = JSONObject(text)
            require(root.getString("format") == "acecard-scorebook" && root.get("version") == 1) { "Unsupported scorebook archive." }
            val raw = root.getJSONObject("book")
            // Codec also reads older local books. Archives require the complete declared field set.
            listOf("version", "courses", "players", "rounds", "lastPlayers", "images", "note", "catalogSeen").forEach { require(raw.has(it)) { (if (AppLanguage.swedish) "Resultatboken är ofullständig. $it saknas." else "Incomplete scorebook: $it is missing.") } }
            fun ints(array: JSONArray, minimum: Int, maximum: Int, nullable: Boolean = false) {
                for (i in 0 until array.length()) {
                    if (nullable && array.isNull(i)) continue
                    val n = array.get(i)
                    require(n is Number && n.toDouble() == n.toInt().toDouble() && n.toInt() in minimum..maximum) { "Invalid scorebook number." }
                }
            }
            fun course(j: JSONObject) {
                ints(j.getJSONArray("pars"), 1, 9)
                j.getJSONArray("layouts").let { a -> for (i in 0 until a.length()) ints(a.getJSONObject(i).getJSONArray("pars"), 1, 9) }
            }
            raw.getJSONArray("courses").let { a -> for (i in 0 until a.length()) course(a.getJSONObject(i)) }
            raw.optJSONObject("draft")?.let(::course)
            raw.optJSONArray("otherDrafts")?.let { a -> for (i in 0 until a.length()) course(a.getJSONObject(i).getJSONObject("course")) }
            fun round(j: JSONObject) {
                course(j.getJSONObject("course"))
                ints(j.getJSONArray("recorded"), 0, 35)
                j.optJSONArray("skipped")?.let { ints(it, 0, 35) }
                val played = j.getJSONArray("recorded")
                require((0 until played.length()).map { played.getInt(it) }.distinct().size == played.length()) { "Duplicate recorded holes." }
                val scores = j.getJSONObject("scores")
                scores.keys().forEach { ints(scores.getJSONArray(it), 1, 30, true) }
            }
            raw.getJSONArray("rounds").let { a -> for (i in 0 until a.length()) round(a.getJSONObject(i)) }
            raw.optJSONObject("active")?.let(::round)
            val book = Codec.decode(raw.toString())
            // Reject coercions (e.g. "3", 3.5, or "true") tolerated by the local legacy codec.
            fun sameTypes(actual: Any, expected: Any) {
                when (expected) {
                    is JSONObject -> {
                        require(actual is JSONObject) { "Invalid scorebook object." }
                        expected.keys().forEach { key -> if (actual.has(key)) sameTypes(actual.get(key), expected.get(key)) }
                    }
                    is JSONArray -> {
                        require(actual is JSONArray && actual.length() == expected.length()) { "Invalid scorebook list." }
                        for (i in 0 until expected.length()) sameTypes(actual.get(i), expected.get(i))
                    }
                    is Number -> require(actual is Number && actual.toDouble() == expected.toDouble()) { "Invalid scorebook number." }
                    is String -> require(actual is String) { "Invalid scorebook text." }
                    is Boolean -> require(actual is Boolean) { "Invalid scorebook flag." }
                    else -> require(actual === JSONObject.NULL) { "Invalid empty score." }
                }
            }
            sameTypes(raw, JSONObject(Codec.encode(book)))
            validate(book)
            val images = root.getJSONObject("photos")
            require(images.keys().asSequence().toSet() == book.allDraftImages.toSet()) { "Draft photos do not match the scorebook." }
            val photos = book.allDraftImages.associateWith { name ->
                require(safeName(name)) { "Invalid draft photo name." }
                val encoded = images.getString(name)
                require(encoded.length <= (PHOTO_BYTES + 2) / 3 * 4) { "A draft photo exceeds the 4 MB restore limit." }
                Base64.getDecoder().decode(encoded).also { require(it.isNotEmpty() && it.size <= PHOTO_BYTES) { "Invalid draft photo." } }
            }
            return ScorebookArchive(book, photos)
        }

        fun validate(book: Book) {
            fun identities(ids: List<String>) { require(ids.all { it.isNotBlank() } && ids.distinct().size == ids.size) { "Missing or duplicate scorebook identities." } }
            fun course(c: Course, draft: Boolean = false) {
                require(c.id.isNotBlank() && c.layoutId.isNotBlank()) { "Missing course identity." }
                require(draft || c.name.isNotBlank()) { "A saved course has no name." }
                require(c.pars.size in 1..36 && c.pars.all { it in 1..9 }) { "Invalid course pars." }
                identities(c.layouts.map { it.id })
                c.layouts.forEach { require(it.pars.size in 1..36 && it.pars.all { p -> p in 1..9 }) { "Invalid layout pars." } }
            }
            identities(book.courses.map { it.id }); identities(book.players.map { it.id })
            identities(book.rounds.map { it.id } + listOfNotNull(book.active?.id))
            val players = book.players.map { it.id }.toSet()
            book.courses.forEach { course(it) }; book.draft?.let { course(it, true) }
            identities(book.otherDrafts.map { it.course.id } + listOfNotNull(book.draft?.id))
            book.otherDrafts.forEach { course(it.course, true) }
            (book.rounds + listOfNotNull(book.active)).forEach { r ->
                course(r.course); identities(r.players)
                require(r.players.all { it in players } && r.scores.keys.all { it in r.players }) { "A round refers to an unknown player." }
                require(r.hole in r.course.pars.indices && r.recorded.all { it in r.course.pars.indices }) { "Invalid round hole." }
                require(r.skipped.all { it in r.course.pars.indices && it !in r.recorded }) { "Invalid skipped hole." }
                require(!r.resumed || (r.id == book.active?.id && r.players.isNotEmpty())) { "Invalid resumed round." }
                require(r.scores.values.all { row -> row.size == r.course.pars.size && row.all { it == null || it in 1..30 } }) { "Invalid round scores." }
                require(r.recorded.all { hole -> r.players.isNotEmpty() && r.players.all { r.scores[it]?.get(hole) != null } }) { "A recorded hole is missing scores." }
                require(r.finished == null || r.recorded.size == r.course.pars.size) { "A completed round has unplayed holes." }
                require(r.parChanges.all { (hole, par) -> hole in r.course.pars.indices && par in 1..9 }) { "Invalid par changes." }
                require(r.joinHole == null || r.joinHole == r.hole) { "Invalid player-entry position." }
                require(r.joining.distinct().size == r.joining.size && r.joining.all { it in r.players }) { "Invalid joining players." }
            }
            require(book.active?.finished == null) { "The active round is already finished." }
            require(book.lastPlayers.distinct().size == book.lastPlayers.size && book.lastPlayers.all { it in players } && (book.me == null || book.me in players)) { "Invalid saved player selection." }
            val images = book.allDraftImages
            require(book.importImages.size <= 4 && book.otherDrafts.all { it.images.size <= 4 } &&
                images.distinct().size == images.size && images.all(::safeName)) { "Invalid draft photos." }
        }
    }

    fun encode(): String = JSONObject().put("format", "acecard-scorebook").put("version", 1)
        .put("book", JSONObject(Codec.encode(book)))
        .put("photos", JSONObject().apply { photos.forEach { (name, bytes) -> put(name, Base64.getEncoder().encodeToString(bytes)) } })
        .toString().also { require(it.toByteArray().size <= MAX_BYTES) { "Scorebook exceeds the 24 MB export limit." } }

    /** Stage new filenames first; the one atomic book write makes them reachable together. */
    fun stagePhotos(directory: File): Book {
        directory.mkdirs()
        val staged = mutableListOf<File>()
        try {
            fun stage(images: List<String>) = images.map { old ->
                val file = File(directory, "${newId()}.jpg")
                staged += file
                file.outputStream().use { it.write(photos.getValue(old)); it.fd.sync() }
                file.name
            }
            return book.copy(importImages = stage(book.importImages),
                otherDrafts = book.otherDrafts.map { it.copy(images = stage(it.images)) })
        } catch (e: Exception) { staged.forEach { it.delete() }; throw e }
    }
}
