package dev.kalle.discgolf

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.ZoneId

class UDiscCsvTest {
    private val header = "PlayerName,CourseName,LayoutName,Date,Total,+/-,Hole1,Hole2,Hole3"
    private val par = "Par,Pine Park,Blue,2026-10-12 1430,10,,3,4,3"
    private val alice = "Alice,Pine Park,Blue,2026-10-12 1430,9,-1,2,4,3"
    private val bob = "Bob,Pine Park,Blue,2026-10-12 1430,11,1,3,4,4"
    private fun csv(vararg rows: String) = (listOf(header) + rows).joinToString("\r\n")
    private fun plan(text: String = csv(par, alice, bob), book: Book = Book()) = UDiscCsv.plan(text, book, ZoneId.of("UTC"))

    @Test fun importsGroupDateScoresPlayersAndPlayableCourse() {
        val p = plan()
        assertTrue(p.problems.toString(), p.problems.isEmpty())
        val r = p.rounds.single()
        assertEquals(2, r.players.size)
        assertEquals(listOf(3, 4, 3), r.course.pars)
        assertEquals(1791815400000L, r.started)
        assertEquals(r.started, r.finished)
        assertEquals(setOf(0, 1, 2), r.recorded)
        assertEquals(9, r.total(r.players[0]))
        assertEquals(-1, r.relative(r.players[0]))
        assertEquals(11, r.total(r.players[1]))
        assertNull(p.newCourses.single().point)
        assertTrue(p.newCourses.single().parsVerified)
        assertEquals(p.newCourses.single().id, p.after.startingRound(p.newCourses.single()).active!!.course.id)
        ScorebookArchive.validate(p.after)
        assertEquals(p.after, Codec.decode(Codec.encode(p.after)))
    }

    @Test fun quotingBomMultilineUnicodeSemicolonsAndEscapedQuotes() {
        val raw = csv(par, alice).replace("Pine Park", "\"Pine, \"\"North\"\"\nPark\"").replace("Alice", "Åsa")
        val text = UDiscCsv.read(ByteArrayInputStream(("\uFEFF" + raw).toByteArray()))
        val imported = plan(text)
        assertEquals("Pine, \"North\"\nPark", imported.newCourses.single().name)
        assertEquals("Åsa", imported.newPlayers.single().name)
        assertEquals(1, plan(csv(par, alice).replace(',', ';')).rounds.size)
    }

    @Test fun importsMultipleLayoutsWithoutChangingExistingCoursesActiveRoundOrPreferences() {
        val c = Course("local", "pine park", "Blue", listOf(4, 4, 4), point = Point(59.0, 17.0), starred = true)
        val player = Player("known", " alice ")
        val active = Round(course = c, players = listOf(player.id))
        val before = Book(courses = listOf(c), players = listOf(player), active = active, lastCourse = c.id,
            lastPlayers = listOf(player.id), me = player.id, draft = Course(name = "Draft"), importNote = "Keep")
        val p = plan(csv(par, alice, par.replace("Blue", "Red"), alice.replace("Blue", "Red")), before)
        assertEquals(2, p.rounds.size)
        assertEquals(0, p.newCourses.size)
        assertEquals(0, p.newPlayers.size)
        assertEquals(1, p.newLayouts.size)
        val updated = p.after.courses.single()
        assertEquals(c.currentLayout, updated.currentLayout)
        assertEquals(c.point, updated.point)
        assertTrue(updated.starred)
        assertEquals(active, p.after.active)
        assertEquals(before.copy(courses = p.after.courses, rounds = p.after.rounds), p.after)
        assertEquals(setOf("local"), p.rounds.map { it.course.id }.toSet())
        assertTrue(p.rounds.all { it.course.pars == listOf(3, 4, 3) })
        ScorebookArchive.validate(p.after)
    }

    @Test fun repeatedImportsAndChangedExportScoresDoNotDuplicateImportedRounds() {
        val first = plan()
        val reloaded = Codec.decode(Codec.encode(first.after))
        val second = plan(book = reloaded)
        assertEquals(reloaded, second.after)
        assertEquals(1, second.duplicates)
        assertTrue(second.rounds.isEmpty())
        val edited = plan(csv(par, alice.replace("9,-1,2", "10,0,3"), bob), reloaded)
        assertEquals(1, edited.duplicates)
        assertEquals(reloaded, edited.after)
        val movedZone = UDiscCsv.plan(csv(par, alice, bob), reloaded, ZoneId.of("America/New_York"))
        assertEquals(1, movedZone.duplicates)
    }

    @Test fun partialRoundsCountOnlyActualScoresEvenWhenNoHoleIsShared() {
        val p = plan(csv(par, alice.replace("9,-1,2,4,3", "2,-1,2,0,-"), bob.replace("11,1,3,4,4", "4,0,,4,")))
        val r = p.rounds.single()
        assertNull(r.finished)
        assertTrue(r.recorded.isEmpty())
        assertEquals(2, r.total(r.players[0]))
        assertEquals(4, r.total(r.players[1]))
        assertEquals(-1, r.relative(r.players[0]))
        assertNull(r.scores[r.players[0]]!![1])
        val reloaded = Codec.decode(Codec.encode(p.after)).rounds.single()
        assertFalse(reloaded.assumeCurrentPar)
        assertEquals(4, reloaded.total(r.players[1]))
        assertEquals(0, stats(r.players[0], p.after.rounds).rounds)
        assertEquals(5, r.adjusted(r.players[0], 1, -1).total(r.players[0]))
        ScorebookArchive.validate(p.after)
        assertEquals(p.after, ScorebookArchive.decode(ScorebookArchive(p.after, emptyMap()).encode()).book)
    }

    @Test fun resumedPartialCannotBeImportedAgainWhileInPlay() {
        val raw = csv(par, alice.replace("9,-1,2,4,3", "2,-1,2,0,-"), bob)
        val imported = plan(raw)
        val active = imported.after.resumingRound(imported.rounds.single().id)
        val repeated = plan(raw, active)
        assertEquals(1, repeated.duplicates)
        assertEquals(active, repeated.after)
        ScorebookArchive.validate(repeated.after)
    }

    @Test fun acceptsShortRowsWithTrailingUnusedHoleColumnsAndIgnoresColumnOrder() {
        val p = plan(csv(par, alice).replace(header, "$header,Hole4,Hole5"))
        assertEquals(3, p.rounds.single().course.pars.size)
        val reordered = "CourseName,LayoutName,PlayerName,Date,Total,Hole3,Hole1,Hole2\n" +
            "Pine Park,Blue,Par,2026-10-12 1430,10,3,3,4\nPine Park,Blue,Alice,2026-10-12 1430,9,3,2,4"
        assertEquals(listOf(2, 4, 3), plan(reordered).rounds.single().scores.values.single())
    }

    @Test fun importsStartAndEndDateVariantWithOffsetsRatingsAndZeroPadding() {
        val modern = "PlayerName,CourseName,LayoutName,StartDate,EndDate,Total,+/-,RoundRating,Hole1,Hole2,Hole3,Hole4,Hole5\n" +
            "Par,Pine Park,Blue,2026-10-12 1630+0200,2026-10-12 1730+0200,10,,,3,4,3,0,0\n" +
            "Alice,Pine Park,Blue,2026-10-12 1630+0200,2026-10-12 1730+0200,9,-1,185,2,4,3,0,0"
        val p = plan(modern)
        assertTrue(p.problems.toString(), p.problems.isEmpty())
        val r = p.rounds.single()
        assertEquals(1791815400000L, r.started)
        assertEquals(r.started + 3600000, r.finished)
        assertEquals(listOf(3, 4, 3), p.newCourses.single().pars)
        assertEquals(9, r.total(r.players.single()))
        val otherOffset = modern.replace("1630+0200", "1030-0400").replace("1730+0200", "1130-0400")
        assertEquals(1, plan(otherOffset, p.after).duplicates)
        ScorebookArchive.validate(p.after)
    }

    @Test fun rejectsInvalidEndDatesBeforeStagingAnyCoursesOrPlayers() {
        val modern = csv(par, alice).replace("Date,Total", "StartDate,EndDate,Total")
            .replace("2026-10-12 1430,", "2026-10-12 1430,2026-10-12 1300,")
        val p = plan(modern)
        assertEquals(Book(), p.after)
        assertTrue(p.problems.single().contains("End date is earlier"))
    }

    @Test fun missingParsUseOnlyAnUnambiguousVerifiedSavedLayout() {
        val failed = plan(csv(alice))
        assertTrue(failed.rounds.isEmpty())
        assertTrue(failed.problems.single().contains("No per-hole pars"))
        assertEquals(Book(), failed.after)
        val saved = Course("c", "Pine Park", "Blue", listOf(3, 4, 3))
        val success = plan(csv(alice), Book(courses = listOf(saved)))
        assertEquals(saved.id, success.rounds.single().course.id)
        assertTrue(plan(csv(alice), Book(courses = listOf(saved.copy(parsVerified = false)))).rounds.isEmpty())
        assertTrue(plan(csv(alice), Book(courses = listOf(saved.copy(layout = "Red")))).rounds.isEmpty())
    }

    @Test fun invalidGroupsAreReportedWithoutCreatingOrphanDataAndOtherRoundsCanImport() {
        val bad = bob.replace("11,1,3,4,4", "99,1,3,4,4")
        val validPar = par.replace("Pine Park", "Birch Park")
        val validPlayer = alice.replace("Pine Park", "Birch Park")
        val p = plan(csv(par, alice, bad, validPar, validPlayer))
        assertEquals(1, p.rounds.size)
        assertEquals("Birch Park", p.newCourses.single().name)
        assertEquals("Alice", p.newPlayers.single().name)
        assertTrue(p.problems.single().contains("total differs"))
    }

    @Test fun rejectsBadParsScoresDatesAndAmbiguousNamesWithoutChangingBook() {
        val samples = listOf(
            csv(par.replace("10,,3,4,3", "10,,3,,3"), alice),
            csv(par.replace("10,,3,4,3", "10,,3,10,3"), alice),
            csv(par, alice.replace("9,-1,2,4,3", "9,-1,31,4,3")),
            csv(par, alice, alice.replace("9,-1,2,4,3", "10,0,3,4,3")),
            csv(par.replace("2026-10-12", "2026-02-30"), alice.replace("2026-10-12", "2026-02-30")),
            csv(par, alice, par.replace("10,,3,4,3", "9,,3,3,3")))
        samples.forEach { text ->
            val p = plan(text)
            assertTrue(text, p.rounds.isEmpty())
            assertEquals(Book(), p.after)
            assertTrue(p.problems.isNotEmpty())
        }
        val sameName = Book(players = listOf(Player(name = "Alice"), Player(name = "ALICE")))
        assertEquals(sameName, plan(book = sameName).after)
        val c = Course(name = "Pine Park")
        val sameCourse = Book(courses = listOf(c, c.copy(id = "other")))
        assertEquals(sameCourse, plan(book = sameCourse).after)
    }

    @Test fun repeatedIdenticalRowsAreDeduplicatedAndNewestCourseParsWin() {
        val earlierPar = par.replace("2026-10-12", "2025-10-12").replace("10,,3,4,3", "9,,3,3,3")
        val earlier = alice.replace("2026-10-12", "2025-10-12").replace("9,-1,2,4,3", "8,-1,2,3,3")
        val p = plan(csv(earlierPar, earlier, par, alice, alice, par))
        assertEquals(2, p.rounds.size)
        assertEquals(listOf(3, 4, 3), p.newCourses.single().pars)
        assertEquals(1, p.newCourses.single().availableLayouts.size)
        assertEquals(listOf(3, 3, 3), p.rounds.last().course.pars)
        assertEquals(p.rounds.first().id, p.after.historyMatching(emptyList(), emptyList()).first().id)
        assertEquals(1, p.newPlayers.size)
    }

    @Test fun supportsOffsetIsoAndColonDatesAndKeepsExistingRoundsChronological() {
        val existing = Round(course = Course(name = "Recent"), players = emptyList(), started = Long.MAX_VALUE)
        listOf("2026-10-12 14:30", "2026-10-12 14:30:00", "2026-10-12T14:30:00", "2026-10-12T16:30:00+02:00").forEach { date ->
            val p = plan(csv(par, alice).replace("2026-10-12 1430", date), Book(rounds = listOf(existing)))
            assertEquals(1791815400000L, p.rounds.single().started)
            assertEquals(existing, p.after.rounds.last())
        }
    }

    @Test fun rejectsUnsupportedMalformedOversizedAndNonUtf8Files() {
        listOf("", "name,total\nAlice,3", "$header\n\"Par,broken", header.replace("Hole2", "Hole1"), header.replace("Hole2", "Hole4"))
            .forEach { assertThrows(IllegalArgumentException::class.java) { plan(it) } }
        assertThrows(IllegalArgumentException::class.java) { UDiscCsv.read(ByteArrayInputStream(ByteArray(UDiscCsv.MAX_BYTES + 1))) }
        assertThrows(IllegalArgumentException::class.java) { UDiscCsv.read(ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28))) }
    }

    @Test fun legacyRoundDefaultsKeepLiveParAssumptions() {
        val course = Course(name = "Legacy", pars = listOf(3, 4, 3))
        val legacy = Round(course = course, players = listOf("a"))
        val book = Book(players = listOf(Player("a", "Alice")), active = legacy)
        val raw = Codec.encode(book).replace("\"assumeCurrentPar\":true,", "").replace(",\"assumeCurrentPar\":true", "")
        assertTrue(Codec.decode(raw).active!!.assumeCurrentPar)
        assertEquals(3, Codec.decode(raw).active!!.total("a"))
    }
}
