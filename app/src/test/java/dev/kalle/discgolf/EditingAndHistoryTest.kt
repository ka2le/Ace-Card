package dev.kalle.discgolf

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class EditingAndHistoryTest {
    private val course = Course("ridge", "Ridge", "East", listOf(3, 2, 4, 3, 3, 3, 3, 4, 5))
    private val players = listOf(Player("a", "Ali"), Player("b", "Bea"), Player("c", "Cam"))
    private val group = players.map { it.id }

    @After fun resetLanguage() = AppLanguage.restore(null)

    @Test fun rejectedShorteningAndRecoveryDoNotChangeScoresOrMarks() {
        val round = Round(course = course, players = group, parChanges = mapOf(1 to 3))
            .withScore("a", -1).withScore("b", -1).withScore("c", -1).next().next()
            .withScore("a", -2).withScore("b", -1).withScore("c", 1)
        var saved = Book(courses = listOf(course), players = players, active = round)
        val store = ScoreStore({ saved }, { saved = it })
        val visit = mutableMapOf<String, List<Int>>()
        store.openCourse(course)
        repeat(2) {
            store.draft(store.book.draft!!.resizeHoles(2, visit))
            assertNotNull(store.book.courseEditProblem(store.book.draft!!))
            assertEquals(round, saved.active)
            store.draft(store.book.draft!!.resizeHoles(9, visit))
            assertNull(store.book.courseEditProblem(store.book.draft!!))
            assertEquals(30, saved.draft!!.par)
        }
        store.saveCourse()
        assertNull(store.error)
        val reloaded = Codec.decode(Codec.encode(saved))
        assertEquals(round, reloaded.active)
        assertEquals(listOf(6, 7, 9), group.map { reloaded.active!!.recordedTotal(it) })
    }

    @Test fun rememberedParsFollowTheirLayoutAndOnlyLastForOneVisit() {
        val long = course.copy(pars = List(18) { when (it) { 10 -> 4; 17 -> 5; else -> 3 } })
        val visit = mutableMapOf<String, List<Int>>()
        val nine = long.resizeHoles(9, visit)
        val changed = nine.copy(pars = listOf(2) + nine.pars.drop(1))
        val second = changed.addingLayout().resizeHoles(18, visit)
        assertEquals(List(18) { 3 }, second.pars)
        val first = second.selectingLayout(long.layoutId).resizeHoles(12, visit)
        assertEquals(2, first.pars.first())
        assertEquals(4, first.pars[10])
        val edited = first.withEditedPars(first.pars.toMutableList().apply { set(10, 6) })
        assertEquals(edited.currentLayout, edited.layouts.single { it.id == edited.layoutId })
        val extended = edited.resizeHoles(9, visit).resizeHoles(19, visit)
        assertEquals(6, extended.pars[10])
        assertEquals(5, extended.pars[17])
        assertEquals(3, extended.pars[18])
        val saved = Codec.decode(Codec.encode(Book(courses = listOf(nine)))).courses.single()
        assertEquals(9, saved.pars.size)
        assertEquals(List(18) { 3 }, saved.resizeHoles(18, mutableMapOf()).pars)
    }

    @Test fun parNoticeAppliesToIndividualScoresButNotAnUnplayedOrResumedLayout() {
        val fresh = Round(course = course, players = group)
        val played = fresh.withScore("b", 0)
        assertFalse(Book(active = fresh).roundUsingLayout(course)!!.hasRecordedScores)
        assertTrue(Book(active = played).roundUsingLayout(course)!!.hasRecordedScores)
        assertNull(Book(active = played).roundUsingLayout(course.addingLayout()))
        assertNull(Book(active = played).roundUsingLayout(course.copy(id = "other")))
        assertNull(Book(active = played.copy(resumed = true)).roundUsingLayout(course))
    }

    @Test fun restoringAnUnplayedBackNineRestoresItsLiveParChangeMarkers() {
        val long = course.copy(pars = List(18) { 3 })
        val round = Round(course = long, players = group).commit()
        var saved = Book(courses = listOf(long), players = players, active = round)
        val store = ScoreStore({ saved }, { saved = it })
        val visit = mutableMapOf<String, List<Int>>()
        val edited = long.copy(pars = long.pars.toMutableList().apply { set(10, 4); set(17, 5) })
        store.draft(edited)
        val markers = saved.active!!.parChanges
        assertEquals(mapOf(10 to 3, 17 to 3), markers)
        store.draft(edited.resizeHoles(9, visit), markers)
        assertTrue(saved.active!!.parChanges.isEmpty())
        store.draft(saved.draft!!.resizeHoles(18, visit), markers)
        assertEquals(edited.pars, saved.active!!.course.pars)
        assertEquals(markers, saved.active!!.parChanges)
        assertEquals(round.scores, saved.active!!.scores)
        store.draft(long)
        assertTrue(saved.active!!.parChanges.isEmpty())
    }

    @Test fun accessibleScoreDistinguishesARealParEvenWhenTheNumberIsUnchanged() {
        val blank = Round(course = course, players = group)
        val entered = blank.withScore("a", 1).withScore("a", -1)
        val label = "Ali: 3 strokes on hole 1, par"
        assertEquals("$label, estimated, not recorded", blank.scoreDescription("Ali", "a", 0))
        assertEquals(label, entered.scoreDescription("Ali", "a", 0))
        assertEquals(label, blank.next().previous().scoreDescription("Ali", "a", 0))
        assertTrue(blank.goTo(2).scoreDescription("Ali", "a", 0).endsWith("not recorded"))
        AppLanguage.restore("sv")
        assertTrue(blank.scoreDescription("Ali", "a", 0).endsWith("uppskattat, inte registrerat"))
        assertEquals("Ali: 3 kast på hål 1, par", entered.scoreDescription("Ali", "a", 0))
    }

    @Test fun exceptionsDisappearWhenTheGroupCatchesUp() {
        val partial = Round(course = course, players = group, assumeCurrentPar = false)
            .commit().goTo(3).withScore("a", -1).withScore("b", 0)
        assertEquals(setOf(0), partial.recorded)
        assertEquals(listOf(2, 2, null), group.map(partial::extraProgress))
        val caughtUp = partial.adjusted("c", 3, 1)
        assertTrue(group.all { caughtUp.extraProgress(it) == null })
        assertEquals(setOf(0, 3), caughtUp.recorded)
    }

    @Test fun distinguishOnlyDifferentTotalsWithTheSameVisibleNames() {
        fun card(layout: Course) = Round(course = layout, players = group)
        val sameTotal = course.copy(pars = course.pars.reversed())
        val unique = course.copy(layout = "Short", pars = listOf(3))
        val rounds = listOf(card(course), card(sameTotal), card(unique), card(unique.copy(name = "Lake")))
        assertTrue(rounds.layoutsWithDifferentPars().isEmpty())
        val changed = card(course.copy(id = "duplicate", pars = List(9) { 3 }))
        assertEquals(setOf("Ridge" to "East"), (rounds + changed).layoutsWithDifferentPars())
    }

    @Test fun countsUseTheAppropriateSingularAndPlural() {
        assertEquals("No finished rounds", playerSummary(0, 0))
        assertEquals("1 round · 1 birdie", playerSummary(1, 1))
        assertEquals("2 rounds · 0 birdies", playerSummary(2, 0))
        assertEquals(listOf("0 holes", "1 hole", "2 holes"), (0..2).map(::holeCount))
        AppLanguage.restore("sv")
        assertEquals("1 runda · 1 birdie", playerSummary(1, 1))
        assertEquals("2 rundor · 2 birdies", playerSummary(2, 2))
        assertEquals(listOf("0 hål", "1 hål", "2 hål"), (0..2).map(::holeCount))
    }
}
