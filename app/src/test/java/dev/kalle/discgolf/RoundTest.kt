package dev.kalle.discgolf

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class RoundTest {
    private val c = Course(id="course", name="Test course", pars=listOf(3,4,3))
    private fun round() = Round(course=c, players=listOf("a","b"))
    @Test fun defaultsAreParAndNextCommitsEveryone() {
        val r = round()
        assertTrue(r.rosterOpen); assertEquals(3,r.score("a")); assertEquals(0,r.relative("a")); assertEquals(3,r.total("a"))
        val next = r.next()
        assertEquals(1,next.hole); assertFalse(next.rosterOpen); assertEquals(setOf(0),next.recorded)
        assertEquals(3,next.scores["a"]!![0]); assertNull(next.scores["a"]!![1]); assertEquals(7,next.total("a"))
    }
    @Test fun previousEditsDoNotEraseLaterScores() {
        var r = round().withScore("a",-1).next().withScore("b",1).next()
        r = r.previous().previous().withScore("a",1).next()
        assertEquals(5,r.score("b")); assertEquals(3,r.score("a",0)); assertEquals(0,r.relative("a")); assertEquals(1,r.relative("b"))
    }
    @Test fun reorderMovesOneItemAndKeepsTheRest() {
        assertEquals(listOf("b","c","a"),listOf("a","b","c").moved(0,2))
        assertEquals(listOf("c","a","b"),listOf("a","b","c").moved(2,0))
        assertEquals(listOf("a","b"),listOf("a","b").moved(0,5))
        assertTrue(Book().players.isEmpty()); assertNull(Book().me)
    }
    @Test fun finishedRoundsCanBeCorrectedFromHistory() {
        val done = round().next().next().finish()
        val fixed = done.adjusted("a",1,1)
        assertEquals(5,fixed.score("a",1)); assertEquals(11,fixed.total("a")); assertEquals(done.finished,fixed.finished)
        assertEquals(1,fixed.adjusted("a",0,-9).score("a",0))
        assertThrows(IllegalArgumentException::class.java) { round().next().adjusted("a",3,1) }
    }
    @Test fun savedUnplayedHolesCanBeFilledAndCompleteAPartialRound() {
        val partial = round().commit()
        val first = partial.adjusted("a",1,0)
        assertEquals(4,first.scores["a"]!![1]); assertNull(first.scores["b"]!![1]); assertEquals(setOf(0),first.recorded)
        assertEquals(7,first.total("a")); assertEquals(3,first.total("b")); assertNull(first.finished)
        val second = first.adjusted("b",1,1)
        assertEquals(setOf(0,1),second.recorded)
        val completed = second.adjusted("a",2,-1).adjusted("b",2,0)
        assertEquals(setOf(0,1,2),completed.recorded); assertNotNull(completed.finished)
        assertEquals(9,completed.total("a")); assertEquals(11,completed.total("b"))
        assertEquals(1,stats("a",listOf(completed)).rounds)
        assertEquals(completed,Codec.round(Codec.round(completed)))
    }
    @Test fun holeJumpsDoNotRecordSkippedHoles() {
        val r = round().withScore("a",1).next().next()
        assertEquals(2,r.frontier); assertTrue(r.canGoTo(0)); assertTrue(round().canGoTo(1))
        val back = r.goTo(0).withScore("b",-1)
        assertEquals(2,back.goTo(2).hole); assertEquals(4,back.score("a",0)); assertEquals(2,back.score("b",0))
        val jumped = round().goTo(2)
        assertTrue(jumped.recorded.isEmpty()); assertTrue(jumped.scores.isEmpty())
        val next = jumped.next()
        assertEquals(0,next.hole); assertEquals(setOf(2),next.recorded)
        assertThrows(IllegalArgumentException::class.java) { round().goTo(3) }
        assertEquals("birdie",scoreName(2,3)); assertEquals("ace",scoreName(1,3)); assertEquals("double bogey",scoreName(5,3))
    }
    @Test fun scoreHistoryUsesOnlyThatPlayersEnteredHolesInCourseOrder() {
        val empty = round().goTo(2)
        assertTrue(empty.scoredHoles("a").isEmpty())
        val partial = round().withScore("a", -1).goTo(2)
        assertEquals(listOf(0), partial.scoredHoles("a"))
        assertTrue(partial.scoredHoles("b").isEmpty())
        assertEquals(listOf(0, 2), partial.withScore("a", 1).scoredHoles("a"))
        val played = round().next().next()
        assertEquals(listOf(0, 1), played.scoredHoles("a"))
        assertEquals(listOf(0, 1), played.scoredHoles("b"))
        assertEquals(played.scoredHoles("a"), played.goTo(0).scoredHoles("a"))
        assertEquals(listOf(0, 1, 2), played.commit().scoredHoles("b"))
    }
    @Test fun scorecardChangesOnlyTheChosenPlayerAndHole() {
        val changed = round().withScoreAt("a",2,1)
        assertEquals(0,changed.hole); assertEquals(4,changed.score("a",2)); assertNull(changed.scores["a"]!![1])
        assertTrue(changed.recorded.isEmpty()); assertEquals(7,changed.total("a")); assertEquals(3,changed.total("b"))
        val both = changed.withScoreAt("b",2,0)
        assertEquals(setOf(2),both.recorded); assertEquals(3,both.score("b",2))
        assertEquals(both,Codec.round(Codec.round(both)))
    }
    @Test fun rosterLocksOnFirstScoreAndAllowsClearBefore() {
        val r = round().replacePlayer(1,null).replacePlayer(1,"c")
        assertEquals(listOf("a","c"),r.players)
        assertEquals(listOf("c","a"), r.replacePlayer(1,"a").players)          // picking someone already playing swaps places
        assertThrows(IllegalArgumentException::class.java) { r.replacePlayer(2,"a") }
        val mid = round().withScore("a",-1).next().startingToAdd().replacePlayer(0,"b")
        assertEquals(listOf("b","a"), mid.players); assertEquals(2, mid.score("a",0)); assertEquals(3, mid.score("b",0))
        assertThrows(IllegalArgumentException::class.java) { r.withScore("a",1).replacePlayer(1,null) }
        assertThrows(IllegalArgumentException::class.java) { r.copy(players=emptyList()).next() }
    }
    @Test fun finishedHistoryAndCourseSnapshotsStayIndependent() {
        val done = round().withScore("a",-1).next().next().finish()
        val edited = c.copy(pars=listOf(5,5,5))
        assertEquals(3,done.course.pars[0]); assertEquals(5,edited.pars[0])
        val stats = stats("a",listOf(done,round()))
        assertEquals(1,stats.rounds); assertEquals(1,stats.birdies); assertEquals(2,stats.pars); assertEquals(9.0,stats.average!!,0.0)
        assertEquals(-1,stats.best)
    }
    @Test fun liveParEditsKeepRelativeScoresAndUnplayedCells() {
        val original = round().withScore("a",-1).withScore("b",1).next().withScore("a",-1)
        val revised = original.revisedCourse(c.copy(pars=listOf(4,5,3)))
        assertEquals(3,revised.score("a",0)); assertEquals(5,revised.score("b",0)); assertEquals(4,revised.score("a",1))
        assertNull(revised.scores["b"]!![1]); assertEquals(original.recorded,revised.recorded); assertEquals(original.hole,revised.hole)
        assertEquals(original.relative("a"),revised.relative("a")); assertEquals(original.relative("b"),revised.relative("b"))
        assertEquals(original.total("a")+2,revised.total("a")); assertEquals(mapOf(0 to 3,1 to 4),revised.parChanges)
        assertEquals(revised,Codec.round(Codec.round(revised)))
        val legacy = Codec.round(original).apply { remove("parChanges") }
        assertEquals(original,Codec.round(legacy))
    }
    @Test fun repeatedParEditsKeepOriginalMarkersAndCanBeReverted() {
        val original = round().withScore("a",-1).next()
        val revised = original.revisedCourse(c.copy(pars=listOf(4,4,3))).revisedCourse(c.copy(pars=listOf(5,4,3)))
        assertEquals(4,revised.score("a",0)); assertEquals(mapOf(0 to 3),revised.parChanges)
        val restored = revised.revisedCourse(c)
        assertEquals(original,restored)
    }
    @Test fun courseResizingKeepsPlayedHolesAndRejectsImpossibleScores() {
        val original = round().goTo(2).withScore("a",-1)
        assertThrows(IllegalArgumentException::class.java) { original.revisedCourse(c.copy(pars=listOf(3,4))) }
        val grown = original.revisedCourse(c.copy(pars=listOf(3,4,3,5)))
        assertEquals(2,grown.score("a",2)); assertNull(grown.scores["a"]!![3]); assertEquals(2,grown.hole)
        assertThrows(IllegalArgumentException::class.java) { round().withScore("a",-1).revisedCourse(c.copy(pars=listOf(1,4,3))) }
        assertEquals(listOf(3,4,3),original.course.pars)
        assertNotNull(Book(active=original).courseEditProblem(c.copy(pars=listOf(3,4))))
        assertEquals(1,round().goTo(2).revisedCourse(c.copy(pars=listOf(3,4))).hole)
    }
    @Test fun stoppingAndStartingKeepsTheOldRoundAndItsGroupAtomically() {
        val original = round().withScore("a",-1)
        val book = Book(courses=listOf(c),players=listOf(Player("a","A"),Player("b","B")),active=original)
        val other = c.copy(id="other",name="Other")
        assertThrows(IllegalArgumentException::class.java) { book.startingRound(other) }
        val switched = book.startingRound(other,stopCurrent=true)
        assertEquals(other,switched.active!!.course); assertEquals(original.players,switched.active!!.players)
        assertEquals(original.id,switched.rounds.single().id); assertEquals(2,switched.rounds.single().score("a",0))
        assertEquals(setOf(0),switched.rounds.single().recorded); assertNull(switched.rounds.single().finished)
        assertEquals(switched,Codec.decode(Codec.encode(switched)))
        assertTrue(book.copy(active=original.copy(players=emptyList(),scores=emptyMap())).startingRound(other,true).rounds.isEmpty())
    }
    @Test fun roundCannotFinishWithUnrecordedHoles() {
        assertThrows(IllegalArgumentException::class.java) { round().copy(hole=2).finish() }
    }
    @Test fun serializationRetainsDraftActiveAndHistory() {
        val b = Book(courses=listOf(c), players=listOf(Player("a","A"),Player("b","B")), rounds=listOf(round().next().next().finish()),
            active=round().withScore("a",1).next(),lastCourse=c.id,lastPlayers=listOf("b","a"),draft=c.copy(name=""),importImages=listOf("image.jpg"),importNote="Blue tees",me="b")
        assertEquals(b,Codec.decode(Codec.encode(b)))
    }
    @Test fun nearbySelectionPrefersLastLayoutButNotDistantLastCourse() {
        val a = c.copy(id="a",point=Point(59.0,18.0)); val b = a.copy(id="b",layout="Blue"); val far = a.copy(id="far",point=Point(60.0,18.0))
        assertEquals("b",suggestedCourse(listOf(a,b,far),Point(59.0,18.0),"b")!!.id)
        assertEquals("a",suggestedCourse(listOf(a,b,far),Point(59.0,18.0),"far")!!.id)
        assertEquals("far",suggestedCourse(listOf(a,b,far),null,"far")!!.id)
    }
    @Test fun importRejectsUnknownParsWithoutOverwritingDraft() {
        val imported = importedCourse("""{"name":"New course","layout":"Blue","pars":[3,4,3]}""",c)
        assertEquals(c.id,imported.id); assertEquals(listOf(3,4,3),imported.pars)
        assertThrows(IllegalArgumentException::class.java) { importedCourse("""{"name":"Unknown","pars":[3,null,3]}""",c) }
        assertThrows(IllegalArgumentException::class.java) { importedCourse("""{"name":"Unknown","pars":[3,2.5]}""",c) }
        assertEquals("Test course",c.name)
    }
    @Test fun imagesUseResponsesContentParts() {
        val request = ChatProtocol.request("gpt-6-luna",listOf(ChatMessage("user","Read course",images=listOf("data:image/jpeg;base64,YWJj"))))
        val content = request.getJSONArray("input").getJSONObject(0).getJSONArray("content")
        assertEquals("input_text",content.getJSONObject(0).getString("type"))
        assertEquals("input_image",content.getJSONObject(1).getString("type"))
        assertFalse(request.getBoolean("store")); assertTrue(request.getBoolean("stream"))
    }
    @Test fun loginRejectsWrongStateAndChangedClient() {
        assertThrows(IllegalArgumentException::class.java) { ChatProtocol.callback("/auth/callback?state=bad&code=a&client_id=c","good",null) }
        assertThrows(IllegalArgumentException::class.java) { ChatProtocol.callback("/auth/callback?state=ok&code=a&client_id=c","ok","other") }
    }
    @Test fun deletedPlayersLeaveTheListButKeepTheirRounds() {
        val a = Player("a","Kalle"); val b = Player("b","Maja")
        val played = round().next().next().next().finish()
        val book = Book(courses=listOf(c), players=listOf(a,b), rounds=listOf(played), lastPlayers=listOf("a","b"), me="a")
        val gone = book.withoutPlayer("a")
        assertEquals(listOf(b), gone.roster); assertNull(gone.me); assertEquals(listOf("b"), gone.lastPlayers)
        assertEquals(played, gone.rounds.single()); assertEquals("Kalle", gone.players.first { it.id == "a" }.name)
        assertEquals(listOf("b"), gone.startingRound(c).active!!.players)
        val back = gone.restoringPlayer("a", book)
        assertEquals(book.players, back.players); assertEquals("a", back.me); assertEquals(listOf("a","b"), back.lastPlayers)
        val saved = Codec.decode(Codec.encode(gone))
        assertTrue(saved.players.first { it.id == "a" }.removed); assertFalse(saved.players.first { it.id == "b" }.removed)
    }
    @Test fun deletingAPlayerOnlyChangesARoundStillChoosingItsGroup() {
        val book = Book(courses=listOf(c), players=listOf(Player("a","Kalle"), Player("b","Maja")), active=round())
        val open = book.withoutPlayer("a")
        assertEquals(listOf("b"), open.active!!.players)
        assertEquals(listOf("a","b"), open.restoringPlayer("a", book).active!!.players)
        val locked = book.copy(active=round().next()).withoutPlayer("a")
        assertEquals(listOf("a","b"), locked.active!!.players)
    }
    @Test fun deletingACourseKeepsPlayedRoundsAndProtectsTheRoundInPlay() {
        val played = round().next().next().next().finish()
        val book = Book(courses=listOf(c), rounds=listOf(played), lastCourse=c.id)
        val gone = book.withoutCourse(c.id)
        assertTrue(gone.courses.isEmpty()); assertNull(gone.lastCourse); assertEquals(c, gone.rounds.single().course)
        assertThrows(IllegalArgumentException::class.java) { book.copy(active=round()).withoutCourse(c.id) }
    }
    @Test fun scoresHaveOneColourEach() {
        assertEquals(Result.Ace, result(1,3)); assertEquals(Result.Eagle, result(3,5)); assertEquals(Result.Birdie, result(2,3))
        assertEquals(Result.Par, result(3,3)); assertEquals(Result.Bogey, result(4,3)); assertEquals(Result.Double, result(5,3))
        assertEquals(Result.Triple, result(6,3)); assertEquals(Result.Triple, result(12,3)); assertEquals(Result.Par, result(1,1))
        assertEquals(Result.entries.size, Result.entries.map { it.color }.toSet().size)
    }
    @Test fun playersCanJoinMidRoundOnParUntilTheHoleChanges() {
        var r = round().withScore("a",-1).next().next()          // holes 1 and 2 played, on hole 3
        assertFalse(r.rosterOpen); assertThrows(IllegalArgumentException::class.java) { r.replacePlayer(2, "c") }
        r = r.startingToAdd().replacePlayer(2, "c")
        assertTrue(r.adding); assertEquals(listOf("a","b","c"), r.players)
        assertEquals(listOf(3,4,null), r.scores["c"]); assertEquals(0, r.relative("c")); assertEquals(setOf(0,1), r.recorded)
        assertTrue(r.canChange(2)); assertTrue(r.canChange(0))
        r = r.replacePlayer(2, "d")                                // swap the newcomer for someone else
        assertEquals(listOf("a","b","d"), r.players); assertNull(r.scores["c"]); assertEquals(listOf(3,4,null), r.scores["d"])
        val fixed = r.replacePlayer(0, "e")                        // wrong name after a few holes: the spot keeps its scores
        assertEquals(listOf("e","b","d"), fixed.players); assertEquals(listOf(2,4,null), fixed.scores["e"]); assertNull(fixed.scores["a"])
        assertEquals(-1, fixed.relative("e")); assertEquals(setOf(0,1), fixed.recorded)
        val saved = Codec.round(Codec.round(r))
        assertTrue(saved.adding); assertEquals(listOf("d"), saved.joining); assertEquals(r.scores, saved.scores)
        r = r.withScoreAt("d", 0, 1).next()                        // later adjustable; moving on closes it
        assertFalse(r.adding); assertFalse(r.canChange(2)); assertEquals(4, r.score("d", 0)); assertEquals(setOf(0,1,2), r.recorded)
        assertThrows(IllegalArgumentException::class.java) { r.replacePlayer(3, "e") }
        assertFalse(round().next().startingToAdd().previous().adding)
    }
}
