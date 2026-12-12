package dev.kalle.discgolf

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class ScoreRetryTest {
    private val round = Round(course = Course(name = "Practice", pars = listOf(3, 4)), players = listOf("a", "b"))
    private var disk = Book(active = round).withCourseCatalog()
    private var writes = 0
    private var fail = false
    private fun open() = ScoreStore({ disk }) {
        if (fail) throw IOException("Storage unavailable")
        disk = it
        writes++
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
