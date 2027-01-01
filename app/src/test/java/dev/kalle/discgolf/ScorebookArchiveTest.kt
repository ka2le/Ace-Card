package dev.kalle.discgolf

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

class ScorebookArchiveTest {
    private val course = Course(id = "c", name = "Old course", layout = "Blue", pars = listOf(3, 4, 3),
        layouts = listOf(CourseLayout("other", "Red", listOf(3, 3))))
    private val people = listOf(Player("a", "Kalle"), Player("b", "Maja", removed = true))
    private val partial = Round(id = "r", course = course, players = listOf("a", "b")).withScore("a", -1).next().withScore("b", 1)
    private val book = Book(courses = listOf(course.copy(name = "Renamed course")), players = people,
        rounds = listOf(partial), active = partial.copy(id = "active", joinHole = 1, joining = listOf("b")),
        draft = course.copy(name = ""), lastCourse = "c", lastPlayers = listOf("a"), me = "a",
        importImages = listOf("photo.jpg"), importNote = "Blue tees", catalogSeen = setOf("c"))

    @Test fun roundTripPreservesAllDeclaredFieldsAndPhotoBytes() {
        val archive = ScorebookArchive(book, mapOf("photo.jpg" to byteArrayOf(1, 2, 3)))
        val restored = ScorebookArchive.read(ByteArrayInputStream(archive.encode().toByteArray()))
        assertEquals(book, restored.book)
        assertArrayEquals(byteArrayOf(1, 2, 3), restored.photos["photo.jpg"])
        assertNull(restored.book.rounds.single().scores["a"]!![2])
        assertEquals("Old course", restored.book.rounds.single().course.name)
        assertTrue(restored.book.players.last().removed)
    }

    @Test fun rejectsCorruptUnsupportedDuplicateAndDanglingData() {
        fun encoded(b: Book = book) = ScorebookArchive(b, mapOf("photo.jpg" to byteArrayOf(1))).encode()
        assertThrows(Exception::class.java) { ScorebookArchive.decode("broken") }
        val version = JSONObject(encoded()).put("version", 2)
        assertThrows(Exception::class.java) { ScorebookArchive.decode(version.toString()) }
        assertThrows(Exception::class.java) { ScorebookArchive.decode(encoded(book.copy(players = people + people[0]))) }
        assertThrows(Exception::class.java) { ScorebookArchive.decode(encoded(book.copy(players = people.take(1)))) }
        assertThrows(Exception::class.java) { ScorebookArchive.decode(encoded(book.copy(active = partial))) }
        assertThrows(Exception::class.java) { ScorebookArchive.decode(JSONObject(encoded()).put("photos", JSONObject()).toString()) }
        val numeric = JSONObject(encoded())
        numeric.getJSONObject("book").getJSONArray("rounds").getJSONObject(0).getJSONObject("scores").getJSONArray("a").put(0, 2.5)
        assertThrows(Exception::class.java) { ScorebookArchive.decode(numeric.toString()) }
    }

    @Test fun photoTraversalAndMissingFilesCannotBeExported() {
        val dir = java.nio.file.Files.createTempDirectory("acecard-archive").toFile()
        try {
            assertThrows(Exception::class.java) { ScorebookArchive.capture(book, dir) }
            assertThrows(Exception::class.java) { ScorebookArchive.capture(book.copy(importImages = listOf("../secret.jpg")), dir) }
        } finally { dir.deleteRecursively() }
    }

    @Test fun photoStagingKeepsOriginalsAndUsesNewNames() {
        val dir = java.nio.file.Files.createTempDirectory("acecard-archive").toFile()
        try {
            File(dir, "photo.jpg").writeBytes(byteArrayOf(9))
            val staged = ScorebookArchive(book, mapOf("photo.jpg" to byteArrayOf(1, 2))).stagePhotos(dir)
            assertNotEquals(book.importImages, staged.importImages)
            assertArrayEquals(byteArrayOf(9), File(dir, "photo.jpg").readBytes())
            assertArrayEquals(byteArrayOf(1, 2), File(dir, staged.importImages.single()).readBytes())
            assertEquals(book.copy(importImages = staged.importImages), staged)
        } finally { dir.deleteRecursively() }
    }

    @Test fun suspendedDraftPhotosStayWithTheirOwnerWhenRestored() {
        val suspended = CourseDraft(Course(id = "new"), listOf("other.jpg"), "Other tees")
        val both = book.copy(otherDrafts = listOf(suspended))
        val dir = java.nio.file.Files.createTempDirectory("acecard-archive").toFile()
        try {
            File(dir, "photo.jpg").writeBytes(byteArrayOf(1))
            File(dir, "other.jpg").writeBytes(byteArrayOf(2))
            val staged = ScorebookArchive.decode(ScorebookArchive.capture(both, dir).encode()).stagePhotos(dir)
            assertArrayEquals(byteArrayOf(1), File(dir, staged.importImages.single()).readBytes())
            val previous = staged.closingDraft()
            assertEquals(suspended.note, previous.importNote)
            assertArrayEquals(byteArrayOf(2), File(dir, previous.importImages.single()).readBytes())
            assertThrows(Exception::class.java) { ScorebookArchive.validate(both.copy(importImages = suspended.images)) }
            assertThrows(Exception::class.java) { ScorebookArchive.validate(both.copy(draft = suspended.course)) }
        } finally { dir.deleteRecursively() }
    }

    @Test fun historyMatchesSelectedIdentitiesAndKeepsHistoricalChoices() {
        val otherCourse = course.copy(id = "other-course", name = "Park", layout = "Red")
        val other = partial.copy(id = "other", course = otherCourse, players = listOf("a"), scores = partial.scores.filterKeys { it == "a" })
        val many = book.copy(rounds = (0 until 200).map { other.copy(id = "r$it") } + partial)
        assertEquals(listOf(partial), many.historyMatching(listOf("c"), listOf("b")))
        assertEquals(201, many.historyMatching(listOf("c", "other-course"), listOf("a", "b")).size)
        assertEquals(listOf(partial), many.historyMatching(emptyList(), listOf("b")))
        assertTrue(many.historyMatching(listOf("other-course"), listOf("b")).isEmpty())
        assertEquals("r199", many.historyMatching(listOf("other-course"), listOf("a")).first().id)
        assertEquals(setOf("c", "other-course"), many.historyCourseChoices().map { it.id }.toSet())
        assertEquals("Renamed course", many.historyCourseChoices().first { it.id == "c" }.name)
        assertTrue(many.historyCourseChoices().first { it.id == "c" }.searchable.contains("Old course"))
        assertEquals(setOf("a", "b"), many.historyPlayerChoices().map { it.id }.toSet())
        val duplicates = many.copy(players = people.map { it.copy(name = "Same name") })
        assertEquals(2, duplicates.historyPlayerChoices().size)
        assertEquals(listOf(partial), duplicates.historyMatching(emptyList(), listOf("b")))
    }

    @Test fun photoResponseProblemsAreDistinctFromAccountAndNetworkProblems() {
        assertTrue(courseReadFailure(ChatFailure(401, "invalid_token", "request"), "Sign in").connection)
        assertTrue(courseReadFailure(java.net.SocketTimeoutException(), "Timed out").connection)
        val malformed = courseReadFailure(ChatFailure(200, "invalid_json_response", "request"), "Invalid JSON")
        assertFalse(malformed.connection)
        assertTrue(malformed.message.contains("draft was kept"))
        assertFalse(courseReadFailure(org.json.JSONException("Invalid output"), "Invalid output").connection)
    }
}
