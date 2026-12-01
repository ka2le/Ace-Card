package dev.kalle.discgolf

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CourseLayoutsTest {
    private fun course(id: String) = CourseCatalog.courses.first { it.id == "uppland-$id" }

    @Test fun publishedLayoutOptionsHaveTheCorrectOrderedParsAndTotals() {
        val dom = course("domarringen")
        assertEquals(listOf(9,9,18,18), dom.availableLayouts.map { it.pars.size })
        assertEquals(listOf(27,27,55,55), dom.availableLayouts.map { it.par })
        assertEquals(listOf(3,3,3,3,3,4,3,3,3), dom.selectingLayout("green-robo").pars.drop(9))
        val ultuna = course("ultuna")
        assertEquals(listOf(18,18,20,20), ultuna.availableLayouts.map { it.pars.size })
        assertEquals(listOf(57,58,63,64), ultuna.availableLayouts.map { it.par })
        val raw = javaClass.getResourceAsStream("/course-layouts-2026-11-30.json")!!.bufferedReader().use { it.readText() }
        val expected = JSONObject(raw).getJSONArray("layouts")
        repeat(expected.length()) { i ->
            val entry = expected.getJSONObject(i)
            val actual = course(entry.getString("course")).selectingLayout(entry.getString("id"))
            val pars = entry.getJSONArray("pars")
            assertEquals((0 until pars.length()).map { pars.getInt(it) }, actual.pars)
            assertEquals(entry.getInt("par"), actual.par)
        }
    }

    @Test fun selectingAndEditingLayoutsPersistsAndSharesOnlyCourseMetadata() {
        val original = course("ultuna").copy(name = "My Ultuna", starred = true)
        val edited = original.copy(pars = original.pars.mapIndexed { i,p -> if (i == 0) 4 else p })
        val switched = edited.selectingLayout("competition-x")
        assertEquals(20, switched.pars.size)
        assertEquals(edited.pars, switched.selectingLayout("default").pars)
        assertEquals(original.name, switched.name); assertEquals(original.point, switched.point); assertTrue(switched.starred)
        val book = Book(courses = listOf(switched), active = Round(course = original, players = listOf("a")).withScore("a", -1))
        assertEquals(book, Codec.decode(Codec.encode(book)))
        assertEquals(18, book.active!!.course.pars.size)
        assertThrows(IllegalArgumentException::class.java) { book.active!!.revisedCourse(switched) }
        val added = switched.addingLayout().copy(layout = "Short", pars = listOf(3,4,3))
        val returned = added.selectingLayout("default").selectingLayout(added.layoutId)
        assertEquals(listOf(3,4,3), returned.pars); assertEquals("Short", returned.layout)
    }

    @Test fun oldInstallationsGainAlternativesWithoutOverwritingDraftsOrScorecards() {
        val legacy = course("domarringen").copy(layout = "My green tees", pars = listOf(4) + List(8) { 3 }, layouts = emptyList())
        val active = Round(course = legacy, players = listOf("a")).withScore("a", -1)
        val before = Book(courses = listOf(legacy), active = active, rounds = listOf(active.copy(finished = 1)),
            draft = legacy.copy(layout = "Draft name"), catalogSeen = CourseCatalog.courses.map { it.id }.toSet())
        val migrated = Codec.decode(Codec.encode(before)).withCourseCatalog()
        assertEquals(4, migrated.courses.single().availableLayouts.size)
        assertEquals(legacy.pars, migrated.courses.single().pars)
        assertEquals("My green tees", migrated.courses.single().layout)
        assertEquals("Draft name", migrated.draft!!.layout)
        assertEquals(4, migrated.draft!!.availableLayouts.size)
        assertEquals(before.active, migrated.active); assertEquals(before.rounds, migrated.rounds)
        assertEquals(migrated, migrated.withCourseCatalog())
        val deleted = migrated.copy(active = null).withoutCourse(legacy.id)
        assertTrue(deleted.withCourseCatalog().courses.isEmpty())
    }
}
