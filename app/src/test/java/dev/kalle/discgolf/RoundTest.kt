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
    @Test fun rosterLocksOnFirstScoreAndAllowsClearBefore() {
        val r = round().replacePlayer(1,null).replacePlayer(1,"c")
        assertEquals(listOf("a","c"),r.players)
        assertThrows(IllegalArgumentException::class.java) { r.replacePlayer(1,"a") }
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
    @Test fun roundCannotFinishWithUnrecordedHoles() {
        assertThrows(IllegalArgumentException::class.java) { round().copy(hole=2).finish() }
    }
    @Test fun serializationRetainsDraftActiveAndHistory() {
        val b = Book(courses=listOf(c), players=listOf(Player("a","A"),Player("b","B")), rounds=listOf(round().next().next().finish()),
            active=round().withScore("a",1).next(),lastCourse=c.id,lastPlayers=listOf("b","a"),draft=c.copy(name=""),importImages=listOf("image.jpg"),importNote="Blue tees")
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
}
