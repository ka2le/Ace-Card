package dev.kalle.discgolf

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class ScorecardWorkflowTest {
    private val group = listOf(Player("a", "Alex Berg"), Player("b", "Alex Bergstrom"),
        Player("c", "Robin Lindberg Andersson"), Player("d", "Robin Lindberg Axelsson"))
    private val course = Course("park", "Pine Ridge", "North", listOf(3, 4, 3))
    private val round = Round("old", course, listOf("b", "a"), started = 100)
    private val book = Book(listOf(course), group, active = round).withCourseCatalog()

    @Test fun clearRestoresBlankWithoutPhantomParAndUndoDoesNotUndoOtherEdits() {
        var disk = book.endingRound()
        val store = ScoreStore({ disk }) { disk = it }
        store.clearScore(round.id, "b", 0)
        var card = disk.rounds.single()
        assertTrue(card.recorded.isEmpty())
        assertNull(card.scores.getValue("b")[0])
        assertEquals(0, card.total("b"))
        assertEquals(3, card.total("a"))
        assertTrue(card.incomplete(0))
        store.editScore(round.id, "a", 0, 1, history = true)
        store.restoreScore(round.id, "b", 0, 3)
        card = disk.rounds.single()
        assertEquals(4, card.score("a"))
        assertEquals(3, card.score("b"))
        assertEquals(setOf(0), card.recorded)
        assertFalse(card.incomplete(0))
        store.restoreScore(round.id, "b", 0, 1)
        assertNotNull(store.error)
        assertEquals(card, disk.rounds.single())
        ScorebookArchive.validate(disk)
        assertThrows(IllegalArgumentException::class.java) { round.next().next().finish().cleared("a", 0) }
    }

    @Test fun jumpMarksOnlyVisitedGapsAndGridTotalsIgnoreCurrentPar() {
        val next = round.next()
        val skipped = next.goTo(2)
        assertTrue(skipped.incomplete(1))
        assertFalse(skipped.incomplete(0))
        assertFalse(skipped.incomplete(2))
        assertEquals(7, next.total("b"))
        assertTrue(next.estimatesPar("b"))
        assertEquals(3, next.recordedTotal("b"))
        assertEquals(3, skipped.recordedTotal("b"))
        val fixed = Codec.round(Codec.round(skipped)).previous().withScore("b", -1)
        assertFalse(fixed.estimatesPar("b"))
        assertTrue(fixed.incomplete(1))
        assertFalse(fixed.commit().incomplete(1))
        assertEquals(setOf(2), fixed.commit().skipped) // returning from hole 3 left it blank
    }

    @Test fun liveBreakdownExplainsOnlyTheCurrentPlayersUnrecordedPar() {
        var live = round.copy(course = course.copy(pars = listOf(3, 4, 4, 3, 4, 3)))
        repeat(5) { live = live.next() }
        live = live.withScore("a", -1)
        assertNull(live.pendingStrokeBreakdown("a"))
        assertEquals(21, live.total("b"))
        assertEquals("18 recorded + 3 par", live.pendingStrokeBreakdown("b"))
        assertEquals(18, live.recordedTotal("b"))
        assertNull(live.previous().pendingStrokeBreakdown("b"))
        assertNull(live.copy(assumeCurrentPar = false).pendingStrokeBreakdown("b"))

        val entered = live.withScore("b", 1).withScore("b", -1)
        assertEquals(21, entered.total("b"))
        assertEquals(21, entered.recordedTotal("b"))
        assertNull(entered.pendingStrokeBreakdown("b"))
    }

    @Test fun endWithOrWithoutFillingAndUndoAreAtomicAcrossCourseSwitch() {
        val other = course.copy(id = "south", name = "Other")
        for (partial in listOf(round.next(), round.next().withScore("b", 2))) {
            val before = book.copy(active = partial)
            for (fill in listOf(false, true)) {
                var disk = before
                val store = ScoreStore({ disk }) { disk = it }
                store.start(other, stopCurrent = true, fillPar = fill)
                val saved = disk.rounds.single()
                assertEquals(if (fill) 4 else null, saved.scores.getValue("a")[1])
                assertEquals(partial.scores["b"]?.get(1) ?: if (fill) 4 else null, saved.scores.getValue("b")[1])
                assertEquals(if (fill) 7 else 3, saved.total("a"))
                assertEquals(if (fill) 2 else 1, saved.recorded.size)
                assertEquals(other, disk.active!!.course)
                store.undoEnding(before, disk)
                assertEquals(before, disk)
                store.start(other, stopCurrent = true, fillPar = fill)
                val after = disk
                store.editScore(disk.active!!.id, "a", 0, 1)
                store.undoEnding(before, after)
                assertNotNull(store.error)
                assertEquals(4, disk.active!!.score("a"))
                ScorebookArchive.validate(disk)
            }
        }
    }

    @Test fun resumeMovesOneHistoricalSnapshotAndKeepsItsPlaceScoresAndRemovedPlayers() {
        val before = round.withScore("b", 1).next().withScore("a", -1).goTo(2).commit().startingToAdd()
        val old = before.copy(parChanges = mapOf(0 to 4), assumeCurrentPar = false)
        val recent = old.copy(id = "recent", started = 200)
        val saved = book.copy(rounds = listOf(old, recent), active = null).withoutPlayer("b").withoutCourse(course.id)
        val live = saved.resumingRound(old.id)
        val restored = ScorebookArchive.decode(ScorebookArchive(live, emptyMap()).encode()).book
        assertEquals(live, restored)
        val resumed = restored.active!!
        assertEquals(old.course, restored.courseGroups().personal.first())
        assertEquals(old.players, resumed.players)
        assertEquals(old.parChanges, resumed.parChanges)
        assertEquals(old.scores, resumed.scores)
        assertEquals(1, resumed.hole)
        assertFalse(resumed.adding)
        assertEquals(listOf(recent), restored.rounds)
        assertThrows(IllegalArgumentException::class.java) { restored.resumingRound(recent.id) }
        assertThrows(IllegalArgumentException::class.java) { restored.resumingRound(old.id) }
        var disk = restored
        val store = ScoreStore({ disk }) { disk = it }
        store.round { it.next() }
        store.finish()
        assertNull(disk.active)
        assertEquals(listOf(old.id, recent.id), disk.rounds.map { it.id })
        val finished = disk.rounds.first()
        assertEquals(old.started, finished.started)
        assertEquals(old.course, finished.course)
        assertEquals(listOf(4, 4, 3), finished.scores["b"])
        assertEquals(listOf(3, 3, 3), finished.scores["a"])
        assertNotNull(finished.finished)
        assertFalse(finished.resumed)
        assertThrows(IllegalArgumentException::class.java) { disk.resumingRound(old.id) }
        ScorebookArchive.validate(disk)
    }

    @Test fun failedResumeOrPendingCorrectionKeepsHistoryIntact() {
        val original = book.endingRound()
        var fail = true
        var disk = original
        val store = ScoreStore({ disk }) { if (fail) throw IOException("full") else disk = it }
        store.resume(round.id)
        assertEquals(original, store.book)
        store.editScore(round.id, "a", 0, 1, history = true)
        fail = false
        store.resume(round.id)
        assertNotNull(store.error)
        assertEquals(original, disk)
        store.retryScore(store.pending.single())
        store.resume(round.id)
        assertEquals(4, disk.active!!.score("a", 0))
        store.openCourse(course)
        store.draft(course.copy(pars = listOf(4, 4, 4)))
        store.saveCourse()
        assertEquals(course, disk.active!!.course)
        store.endEarly(fillPar = false)
        assertEquals(setOf(0), disk.rounds.single().recorded)
        assertEquals(4, disk.rounds.single().total("a"))
    }

    @Test fun compareIsPerLayoutAndParSnapshotWithSignedMarginsTiesAndNoPartialRounds() {
        val pair = listOf("a", "b")
        val win = round.withScore("b", 3).next().next().finish()
        val loss = round.copy(id = "loss", started = 200).withScore("a", 1).next().next().finish()
        val tie = round.copy(id = "tie", started = 300).next().next().finish()
        val east = tie.copy(id = "east", course = course.copy(layoutId = "east"))
        val revised = tie.copy(id = "revised", course = course.copy(pars = listOf(4, 4, 4)))
        val solo = round.copy(id = "solo", players = listOf("a")).next().next().finish()
        val history = book.copy(rounds = listOf(win, loss, tie, east, revised, solo, round.copy(id = "gap").commit()))
        assertEquals(7, history.historyMatching(emptyList(), pair).size)
        assertEquals(6, history.historyMatching(emptyList(), pair, true).size)
        val series = history.comparePlayers(listOf("park"), pair)
        assertEquals(3, series.size)
        val north = series.single { it.matches.size > 1 }
        assertEquals(listOf(0, -1, 3), north.matches.map { it.margin })
        assertEquals(1, north.firstWins)
        assertEquals(1, north.secondWins)
        assertEquals(1, north.ties)
        assertTrue(history.comparePlayers(listOf("elsewhere"), pair).isEmpty())
        assertEquals(listOf(0, 1, -3), history.comparePlayers(emptyList(), pair.reversed())
            .single { it.matches.size > 1 }.matches.map { it.margin })
    }

    @Test fun playerIdentitySurvivesReorderAndSubsetAndDistinguishesNamesakes() {
        val people = group + Player("e", "Alex Berg")
        val ids = people.map { it.id }
        val labels = people.labels(ids)
        assertEquals(ids.size, labels.values.map { it.code }.distinct().size)
        assertEquals(ids.size, labels.values.map { it.full }.distinct().size)
        val reordered = Codec.decode(Codec.encode(Book(players = people).movingPlayer(0, 3)))
        assertEquals(labels, reordered.players.labels(ids.reversed()))
        assertEquals(labels["c"]!!.slot, reordered.players.labels(listOf("c", "a"))["c"]!!.slot)
        assertEquals(labels["b"]!!.slot, reordered.withoutPlayer("b").players.tintSlot("b"))
    }
}
