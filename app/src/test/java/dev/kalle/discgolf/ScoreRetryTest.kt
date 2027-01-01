package dev.kalle.discgolf

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScoreRetryTest {
    @get:Rule val folder = TemporaryFolder()
    private val round = Round(course = Course(name = "Practice", pars = listOf(3, 4)), players = listOf("a", "b"))
    private var disk = Book(active = round).withCourseCatalog()
    private var writes = 0
    private var fail = false
    private fun open() = ScoreStore({ disk }) {
        if (fail) throw IOException("Storage unavailable")
        disk = it
        writes++
    }

    @Test fun failedFinalRenameKeepsRetryAndDoesNotPublishAPlayer() {
        val file = ScoreFile(folder.root)
        val original = disk.copy(players = round.players.map { Player(it, it) })
        file.write(original)
        val store = ScoreStore(file::read, file::write)
        // Block only the final rename. The sibling .new file is still writable.
        val target = File(folder.root, "scorebook.json")
        val saved = File(folder.root, "original")
        Files.move(target.toPath(), saved.toPath())
        assertTrue(target.mkdir())
        store.editScore(round.id, "a", 0, 1)
        val edit = store.pending.single()
        assertEquals(4, edit.intended)
        assertEquals(4, Codec.decode(File(folder.root, "scorebook.json.new").readText()).active!!.score("a"))
        assertNull(store.addPlayer(slot = 2))
        assertNotNull(store.error)
        assertEquals(original, store.book)
        assertTrue(target.delete())
        Files.move(saved.toPath(), target.toPath())
        assertEquals(original, file.read())
        store.retryScore(edit)
        assertTrue(store.pending.isEmpty())
        assertEquals(4, file.read().active!!.score("a"))
        store.round { it.startingToAdd() }
        val added = store.addPlayer(slot = 2)!!
        assertEquals(added.id, file.read().active!!.players.last())
        ScorebookArchive.validate(file.read())
    }

    @Test fun legacyBackupWinsOverInterruptedFileAndStaleNewFile() {
        val file = ScoreFile(folder.root)
        val backup = folder.newFile("scorebook.json.bak")
        backup.writeText(Codec.encode(disk))
        folder.newFile("scorebook.json").writeText("incomplete")
        folder.newFile("scorebook.json.new").writeText(Codec.encode(Book()))
        assertEquals(disk, file.read())
        assertFalse(backup.exists())
        assertEquals(disk, file.read())
        file.write(disk.copy(active = null))
        assertNull(file.read().active)
    }

    @Test fun corruptBackupProtectsBothFilesUntilRecovery() {
        val file = ScoreFile(folder.root)
        file.write(disk)
        val backup = folder.newFile("scorebook.json.bak")
        backup.writeText("incomplete")
        val store = ScoreStore(file::read, file::write)
        assertTrue(store.unreadable)
        assertNull(store.addPlayer())
        assertEquals("incomplete", backup.readText())
        assertEquals(disk, Codec.decode(File(folder.root, "scorebook.json").readText()))
        backup.writeText(Codec.encode(disk))
        store.retry()
        assertFalse(store.unreadable)
        assertEquals(disk, store.book)
    }

    @Test fun failedNextAndSuccessfulSwipeKeepIntendedScore() {
        val store = open()
        fail = true
        store.editScore(round.id, "a", 0, 1)
        store.round { it.next() }
        assertEquals(round, disk.active)
        assertEquals(4, store.pending.single().intended)
        fail = false
        val swipeTarget = round.next()
        store.round { swipeTarget }
        assertEquals(1, disk.active!!.hole)
        assertEquals(4, disk.active!!.score("a", 0))
        assertEquals(3, disk.active!!.score("b", 0))
        assertTrue(store.pending.isEmpty())
    }

    @Test fun finishEndAndStartAnotherCommitPendingScoresOnlyWhenWriteSucceeds() {
        val last = round.next()
        for (transition in listOf<ScoreStore.() -> Unit>({ finish() }, { endEarly() }, { start(round.course, true) })) {
            disk = disk.copy(active = last, rounds = emptyList())
            val store = open()
            fail = true
            store.editScore(round.id, "a", 1, 1)
            store.editScore(round.id, "b", 0, -1)
            store.transition()
            assertEquals(last, disk.active)
            assertEquals(2, store.pending.size)
            fail = false
            store.transition()
            val saved = disk.rounds.single()
            assertEquals(5, saved.score("a", 1))
            assertEquals(2, saved.score("b", 0))
            assertTrue(store.pending.isEmpty())
        }
    }

    @Test fun discardedThrowIsNotReplayedOnNext() {
        val store = open()
        fail = true
        store.editScore(round.id, "a", 0, 1)
        store.discardScore(store.pending.single())
        fail = false
        store.round { it.next() }
        assertEquals(3, disk.active!!.score("a", 0))
    }

    @Test fun endingAPartialRoundKeepsOnlyTheFailedThrowAndTheCurrentHole() {
        val store = open()
        fail = true
        store.editScore(round.id, "a", 0, 1)
        fail = false
        store.endEarly()
        val saved = disk.rounds.single()
        assertNull(saved.finished)
        assertEquals(4, saved.score("a"))
        assertEquals(setOf(0), saved.recorded)
        assertTrue(store.pending.isEmpty())
    }

    @Test fun addAndPlaceIsOneWriteAndFailedProfileHasNoNavigationTarget() {
        disk = disk.copy(players = round.players.map { Player(it, it) })
        val store = open()
        fail = true
        assertNull(store.addPlayer(slot = 2))
        assertEquals("Storage unavailable", store.error)
        assertEquals(round, store.book.active)
        assertNull(store.addPlayer())
        assertEquals(2, store.book.players.size)
        fail = false
        val placed = store.addPlayer(slot = 2)!!
        assertEquals(1, writes)
        assertEquals(placed.id, disk.active!!.players.last())
        assertEquals(placed, disk.players.last())
        assertNotNull(store.addPlayer())
        assertEquals(3, disk.active!!.players.size)
        ScorebookArchive.validate(open().book)
    }

    @Test fun unrelatedCourseVisitsPreserveDraftAndAttachmentsAcrossRestarts() {
        val setup = Course(name = "Draft A")
        disk = disk.copy(draft = setup, importImages = listOf("a.jpg"), importNote = "blue tees",
            players = round.players.map { Player(it, it) }, courses = disk.courses + round.course)
        val original = disk.currentDraft
        val store = open()
        fail = true
        store.openCourse(round.course)
        assertEquals(original, store.book.currentDraft)
        fail = false
        store.openCourse(round.course)
        assertEquals(CourseDraft(round.course), store.book.currentDraft)
        store.change { it.copy(importImages = listOf("b.jpg"), importNote = "red tees") }
        val archive = ScorebookArchive(disk, mapOf("a.jpg" to byteArrayOf(1), "b.jpg" to byteArrayOf(2)))
        disk = ScorebookArchive.decode(archive.encode()).book
        val restored = open()
        assertEquals("red tees", restored.book.importNote)
        restored.draft(round.course.copy(name = "Different"))
        restored.saveCourse()
        assertEquals("Different", disk.active!!.course.name)
        assertEquals(original, open().book.currentDraft)
        val visit = open()
        visit.openCourse(disk.courses.first())
        assertTrue(visit.book.importImages.isEmpty())
        visit.saveCourse()
        assertEquals(original, open().book.currentDraft)
    }

    @Test fun incompleteSavedEditAndNewCourseCanBothResume() {
        val original = Course(name = "Unfinished")
        val saved = disk.courses.first()
        val store = open()
        store.draft(original)
        store.openCourse(saved)
        store.draft(saved.copy(name = ""))
        store.openCourse(null)
        assertEquals(original, disk.draft)
        store.openCourse(saved)
        assertEquals("", disk.draft!!.name)
        store.change { it.withoutCourse(saved.id) }
        assertEquals(original, disk.draft)
    }

    @Test fun retryMergesWithLaterEditsAndPersistsOnce() {
        val store = open()
        fail = true
        store.editScore(round.id, "a", 0, 1)
        val edit = store.pending.single()
        store.retryScore(edit)
        assertEquals(3, store.book.active!!.score("a"))
        fail = false
        store.editScore(round.id, "b", 1, -1)
        val before = writes
        store.retryScore(edit)
        store.retryScore(edit)
        assertEquals(before + 1, writes)
        val saved = open().book.active!!
        assertEquals(0, saved.hole)
        assertNull(saved.finished)
        assertEquals(4, saved.score("a"))
        assertEquals(3, saved.score("b", 1))
    }

    @Test fun laterCellEditAndRoundReplacementInvalidateOldActions() {
        val store = open()
        fail = true
        store.editScore(round.id, "a", 0, 1)
        val first = store.pending.single()
        fail = false
        store.editScore(round.id, "a", 0, -1)
        store.retryScore(first)
        assertTrue(store.pending.isEmpty())
        assertEquals(2, disk.active!!.score("a"))
        fail = true
        store.editScore(round.id, "a", 0, 1)
        val second = store.pending.single()
        fail = false
        store.change { it.copy(active = round.copy(id = "new")) }
        store.retryScore(second)
        assertTrue(store.pending.isEmpty())
        assertEquals(3, disk.active!!.score("a"))
    }

    @Test fun historyRetryPreservesPartialCardAndOtherPendingCells() {
        val store = open()
        store.change { it.copy(active = null, rounds = listOf(round)) }
        fail = true
        store.editScore(round.id, "a", 0, 1, history = true)
        store.editScore(round.id, "b", 1, -1, history = true)
        val edits = store.pending
        assertEquals(2, edits.size)
        fail = false
        edits.forEach(store::retryScore)
        val saved = open().book.rounds.single()
        assertEquals(4, saved.score("a", 0))
        assertEquals(3, saved.score("b", 1))
        assertTrue(saved.recorded.isEmpty())
        assertNull(saved.finished)
    }

    @Test fun unreadableBookAndInvalidTargetsNeverOfferSaveRetry() {
        val broken = ScoreStore({ throw IOException() }) { fail("Unexpected write") }
        broken.editScore(round.id, "a", 0, 1)
        assertTrue(broken.unreadable)
        assertTrue(broken.pending.isEmpty())
        val store = open()
        fail = true
        store.editScore(round.id, "absent", 1, 1)
        assertTrue(store.pending.isEmpty())
    }
}
