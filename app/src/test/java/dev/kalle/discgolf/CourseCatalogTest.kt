package dev.kalle.discgolf

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CourseCatalogTest {
    @Test fun catalogIsValidAndCoversTheRequestedRegion() {
        val courses = CourseCatalog.courses
        assertEquals(16, courses.size)
        assertEquals(courses.size, courses.distinctBy { it.id }.size)
        courses.forEach { c ->
            assertEquals(c, c.checked())
            assertTrue(c.bundled); assertFalse(c.starred)
            assertTrue(c.source.startsWith("https://"))
            assertTrue(distance(CourseCatalog.uppsala, c.point!!) < 55_000)
        }
        assertTrue(courses.any { it.area == "Knivsta" })
        assertTrue(courses.any { it.area.contains("Stockholm") })
        assertTrue(courses.all { it.parsVerified })
        assertEquals(listOf(3,3,4,3,3,3,3,3,3), courses.first { it.id == "uppland-knivsta" }.pars)
        assertEquals(18, courses.first { it.id == "uppland-ultuna" }.pars.size)
        assertEquals(57, courses.first { it.id == "uppland-ultuna" }.par)
        assertFalse(courses.any { it.name.contains("Gränby") })
    }

    @Test fun migrationPreservesExistingLayoutsDraftsScoresOrderAndDeletions() {
        val own = Course(id = "my-domarringen", name = "Domarringen", pars = listOf(4,3,3))
        val draft = own.copy(name = "Draft")
        val active = Round(course = own, players = listOf("a")).withScore("a", -1)
        val original = Book(courses = listOf(own), draft = draft, active = active, lastCourse = own.id)
        val migrated = original.withCourseCatalog()
        assertEquals(own, migrated.courses.first())
        assertFalse(migrated.courses.any { it.id == "uppland-domarringen" })
        assertEquals(draft, migrated.draft); assertEquals(active, migrated.active)
        assertEquals(own.id, migrated.lastCourse)
        assertEquals(migrated, migrated.withCourseCatalog())
        val deleted = migrated.withoutCourse("uppland-knivsta")
        assertEquals(deleted, Codec.decode(Codec.encode(deleted)).withCourseCatalog())
        val edited = migrated.copy(courses = migrated.courses.map { it.copy(name = it.name + " custom", starred = true) })
        assertEquals(edited, Codec.decode(Codec.encode(edited)).withCourseCatalog())
    }

    @Test fun groupingPromotesOwnedStarredPlayedActiveAndNearbyExactlyOnce() {
        val catalog = CourseCatalog.courses
        val home = Course(name = "My course")
        val starred = catalog[1].copy(starred = true)
        val played = catalog[2]
        val nearby = catalog.first { it.id == "uppland-knivsta" }
        val active = catalog[4]
        val book = Book(courses = listOf(home, catalog[0], starred, played, nearby, active),
            rounds = listOf(Round(course = played, players = listOf("a")).commit()),
            active = Round(course = active, players = emptyList()))
        val groups = book.courseGroups(nearby.point, 10f)
        assertEquals(listOf(active.id, home.id, starred.id, played.id, nearby.id), groups.personal.map { it.id })
        assertEquals(listOf(catalog[0].id), groups.explore.map { it.id })
        assertEquals(book.courses.size, (groups.personal + groups.explore).distinctBy { it.id }.size)
        assertTrue(book.courseGroups().explore.any { it.id == nearby.id })
        assertTrue(book.courseGroups(nearby.point, 1001f).explore.any { it.id == nearby.id })
    }

    @Test fun oneKilometreBoundaryDoesNotGrowWithAccuracyOrAcceptBadFixes() {
        val c = Course(name = "Boundary", point = Point(0.0, 0.0))
        val inside = Point(0.0, Math.toDegrees(999.0 / 6371000))
        val outside = Point(0.0, Math.toDegrees(1001.0 / 6371000))
        assertTrue(c.isNearby(inside, 50f)); assertFalse(c.isNearby(outside, 800f))
        assertFalse(c.isNearby(inside, Float.NaN)); assertFalse(c.isNearby(inside, -1f))
        assertFalse(c.isNearby(null, 1f)); assertFalse(c.copy(point = null).isNearby(inside, 1f))
    }

    @Test fun starsAndCatalogMetadataRoundTripAndOldBooksStillOpen() {
        val c = CourseCatalog.courses.first().copy(starred = true)
        val b = Book(courses = listOf(c), catalogSeen = setOf(c.id))
        assertEquals(b, Codec.decode(Codec.encode(b)))
        val legacyCourse = JSONObject("""{"id":"old","name":"Old course","layout":"Standard","pars":[3,4,3]}""")
        val legacy = Codec.course(legacyCourse)
        assertFalse(legacy.bundled); assertFalse(legacy.starred); assertTrue(legacy.parsVerified)
        val legacyBook = JSONObject(Codec.encode(Book(courses = listOf(legacy)))).apply { remove("catalogSeen") }
        assertEquals(legacy, Codec.decode(legacyBook.toString()).withCourseCatalog().courses.first())
    }

    @Test fun reorderingKeepsOtherGroupAndActiveSlotsAndUncheckedParsCannotStart() {
        val a = Course(id = "a", name = "A")
        val b = Course(id = "b", name = "B")
        val c = Course(id = "c", name = "C", bundled = true)
        val d = Course(id = "d", name = "D")
        val book = Book(courses = listOf(a,c,b,d))
        assertEquals(listOf("b","c","d","a"), book.movingCourse(listOf("a","b","d"),0,2).courses.map { it.id })
        val unknown = Course(name = "Unreviewed layout", parsVerified = false)
        assertThrows(IllegalArgumentException::class.java) { Book().startingRound(unknown) }
        assertEquals(unknown.id, Book().startingRound(unknown.copy(parsVerified = true)).active!!.course.id)
    }

    @Test fun researchedParsMatchTheIndependentlyExtractedPublishedScorecards() {
        val raw = javaClass.getResourceAsStream("/course-layouts-2026-11-29.json")!!.bufferedReader().use { it.readText() }
        val layouts = JSONObject(raw).getJSONArray("layouts")
        assertEquals(6, layouts.length())
        repeat(layouts.length()) { i ->
            val source = layouts.getJSONObject(i)
            val c = CourseCatalog.courses.first { it.id == source.getString("courseId") }
            val holes = source.getJSONArray("scorecard")
            val expected = (0 until holes.length()).map { at -> holes.getJSONObject(at).getInt("par") }
            assertEquals(c.name, expected, c.pars)
            assertEquals(c.name, source.getInt("par"), c.par)
            assertEquals(c.name, source.getInt("holes"), c.pars.size)
            assertTrue(c.parsVerified)
        }
    }

    private fun oldPlaceholder(key: String): Course {
        val current = CourseCatalog.courses.first { it.id == "uppland-$key" }
        val source = when (key) {
            "sigtuna" -> "https://www.pdga.com/course-directory/course/sigtuna-discgolfpark"
            "balsta" -> "https://www.pdga.com/course-directory/course/balsta-frisbeegolfbana"
            "bro" -> "https://www.pdga.com/course-directory/course/bro"
            "sollentuna" -> "https://www.sollentuna.se/uppleva--gora/idrott-och-motion/idrottsanlaggningar/Edsbergs-sportfalt/"
            "jarva" -> "https://jarvadiscgolfpark.com/priser-2/"
            else -> current.source
        }
        return current.copy(pars = List(current.pars.size) { 3 }, parsVerified = false,
            layout = if (key == "jarva") "18 holes" else "Standard", source = source)
    }

    @Test fun alreadySeededInstallationsReceiveVerifiedParsWithoutLosingPersonalMetadata() {
        val old = listOf("sigtuna","balsta","bro","angsjo","sollentuna","jarva").map(::oldPlaceholder)
        val named = old[1].copy(name = "My Bålsta", starred = true, point = Point(59.55, 17.49))
        val book = Book(courses = listOf(named) + old.filterNot { it.id == named.id },
            draft = named.copy(name = "Bålsta draft"), catalogSeen = CourseCatalog.courses.map { it.id }.toSet())
        val upgraded = Codec.decode(Codec.encode(book)).withCourseCatalog()
        val c = upgraded.courses.first()
        assertEquals(named.id, c.id); assertEquals(named.name, c.name); assertTrue(c.starred)
        assertEquals(named.point, c.point); assertEquals(60, c.par); assertTrue(c.parsVerified)
        assertEquals("Bålsta draft", upgraded.draft!!.name); assertEquals(c.pars, upgraded.draft!!.pars)
        assertTrue(upgraded.courses.all { it.parsVerified })
        assertEquals(book.courses.map { it.id }, upgraded.courses.map { it.id })
        assertEquals(upgraded, Codec.decode(Codec.encode(upgraded)).withCourseCatalog())
        assertEquals(5, upgraded.withoutCourse(c.id).withCourseCatalog().courses.size)
    }

    @Test fun catalogRefreshPreservesEditedReviewedPlayedAndActiveLayouts() {
        val old = oldPlaceholder("balsta")
        val seen = CourseCatalog.courses.map { it.id }.toSet()
        val manuallyEdited = old.copy(pars = old.pars.mapIndexed { i, p -> if (i == 0) 4 else p })
        val variants = listOf(manuallyEdited, old.copy(layout = "My tees"), old.copy(parsVerified = true),
            old.copy(source = "https://example.com/my-layout"), old.copy(bundled = false))
        variants.forEach { edited ->
            val b = Book(courses = listOf(edited), catalogSeen = seen)
            assertEquals(b, b.withCourseCatalog())
        }
        val drafting = Book(courses = listOf(old), draft = manuallyEdited, catalogSeen = seen)
        assertEquals(drafting, drafting.withCourseCatalog())
        val history = Book(courses = listOf(old), rounds = listOf(Round(course = old, players = listOf("a")).commit()), catalogSeen = seen)
        assertEquals(history, history.withCourseCatalog())
        val active = Book(courses = listOf(old), active = Round(course = old, players = listOf("a")), catalogSeen = seen)
        assertEquals(active, active.withCourseCatalog())
    }
}
