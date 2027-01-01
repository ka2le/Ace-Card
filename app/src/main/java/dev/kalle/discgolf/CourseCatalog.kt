package dev.kalle.discgolf

import java.text.Normalizer

/** Researched 2026-11-29. Sources and layout choices: COURSE_SOURCES.md. */
object CourseCatalog {
    val uppsala = Point(59.8586, 17.6389)
    private fun course(id: String, name: String, area: String, lat: Double, lon: Double,
        source: String, holes: Int = 9, pars: List<Int>? = null, layout: String = "Standard") =
        Course(id = "uppland-$id", name = name, layout = layout, pars = pars ?: List(holes) { 3 },
            point = Point(lat, lon), bundled = true, area = area, source = source, parsVerified = pars != null)
    private fun threes(holes: Int = 9) = List(holes) { 3 }
    val courses = listOf(
        course("domarringen", "Domarringen", "Uppsala", 59.8792453, 17.6276342,
            "https://www.uppsalafrisbee.se/domarringen/", pars = threes(), layout = "Grön slinga"),
        course("robo", "Röbo", "Uppsala", 59.883021, 17.6252028,
            "https://www.uppsalafrisbee.se/robo/", pars = listOf(3,3,3,3,4,3,3,3,3)),
        course("kristallen", "Kristallen", "Årsta, Uppsala", 59.85925535, 17.69717948,
            "https://www.uppsalafrisbee.se/arsta/", pars = listOf(3,3,3,3,4,3,3,3,4), layout = "Orange slinga"),
        course("rosendal", "Rosendal", "Uppsala", 59.8312524, 17.6314135,
            "https://www.uppsalafrisbee.se/rosendal/", pars = listOf(3,3,3,3,3,3,4,3,3)),
        course("malma", "Malmaskolan", "Uppsala", 59.8245087, 17.6245021,
            "https://www.uppsalafrisbee.se/malma/", pars = threes(6)),
        course("gipen", "Gipen", "Gottsunda, Uppsala", 59.8051055, 17.6258251,
            "https://www.uppsalafrisbee.se/gipen/", pars = threes()),
        course("ultuna", "Ultuna", "Uppsala", 59.8120566, 17.6691179,
            "https://www.uppsalafrisbee.se/ultuna/", pars = listOf(3,3,4,3,3,4,3,3,3,3,3,3,3,4,3,3,3,3), layout = "Original · without X holes"),
        course("sandviksbadet", "Sandviksbadet", "Björklinge", 60.0272122, 17.5722917,
            "https://www.uppsalafrisbee.se/sandviksbadet/", pars = threes()),
        course("knivsta", "Knivsta Discgolfpark", "Knivsta", 59.7194317, 17.790566,
            "https://knivsta.se/uppleva-och-gora/idrott-och-motion/discgolf", pars = listOf(3,3,4,3,3,3,3,3,3)),
        course("sigtuna", "Sigtuna DiscGolfPark", "Harberget, Sigtuna", 59.6204537, 17.7269307,
            "https://www.discgolfpark.com/course/sigtuna-discgolfpark/", pars = threes(), layout = "Main"),
        course("balsta", "Bålsta Frisbeegolfbana", "Bålsta", 59.54825, 17.49125,
            "https://udisc.com/courses/balsta-frisbeegolfbana-msQ8", pars = listOf(3,3,3,3,3,3,3,4,3,4,5,4,3,3,3,4,3,3), layout = "Blue 2024"),
        course("bro", "Bro Discgolfbana", "Bro", 59.52022855, 17.64218152,
            "https://udisc.com/courses/bro-discgolf-XRUA", pars = listOf(3,3,4,3,4,3,3,3,5,5,3,4,3,3,3,3,3,3), layout = "Bro Main"),
        course("vasby", "Upplands Väsby DiscGolfPark", "Smedby, Upplands Väsby", 59.50810994, 17.94895649,
            "https://www.discgolfpark.com/sv/course/upplands-vasby-discgolfpark/", pars = threes()),
        course("angsjo", "Ängsjö MultiGolfPark", "Järfälla", 59.5032054, 17.81237743,
            "https://www.discgolfpark.com/course/angsjo-multigolfpark/", pars = threes(), layout = "Main · 5a"),
        course("sollentuna", "Sollentuna Discgolfbana", "Edsberg, Sollentuna", 59.44990736, 17.96784358,
            "https://udisc.com/courses/sollentuna-discgolfbana-3MGR", pars = listOf(3,3,3,4,3,3,3,3,3,3,3,3,3,3,3,3,3,5), layout = "Main"),
        course("jarva", "Järva Discgolf Park", "Kista, Stockholm", 59.40231807, 17.8972656,
            "https://udisc.com/courses/jaerva-discgolf-park-xgc5", pars = listOf(3,3,3,3,3,3,3,3,3,3,4,3,3,3,3,3,4,3), layout = "Main 1–18 · short tees")
    ).map { c ->
        val options = when (c.id) {
            "uppland-domarringen" -> listOf(
                CourseLayout("default", "Grön Slinga", threes(), c.source),
                CourseLayout("black", "Svart Slinga", threes(), c.source),
                // Walk from Domarringen 9 to Röbo 9, then Röbo 1–8.
                CourseLayout("green-robo", "Grön + Röbo", threes() + listOf(3,3,3,3,3,4,3,3,3), c.source),
                CourseLayout("black-robo", "Svart + Röbo", threes() + listOf(3,3,3,3,3,4,3,3,3), c.source))
            "uppland-ultuna" -> {
                val original = c.pars
                val competition = listOf(3,4,3,3,4,3,3,3,3,4,3,3,3,4,3,3,3,3)
                listOf(CourseLayout("default", "Originalslingan", original, c.source),
                    CourseLayout("competition", "Tävlingsslingan", competition, c.source),
                    CourseLayout("original-x", "Originalslingan + X", original.take(14) + listOf(3,3) + original.drop(14), c.source),
                    CourseLayout("competition-x", "Tävlingsslingan + X", competition.take(14) + listOf(3,3) + competition.drop(14), c.source))
            }
            else -> emptyList()
        }
        if (options.isEmpty()) c else c.copy(layout = options.first().name, layouts = options)
    }.sortedBy { distance(uppsala, it.point!!) }

    /** Exact placeholder signatures shipped before these six layouts were researched. */
    private val placeholders = mapOf(
        "uppland-sigtuna" to Triple(9, "Standard", "https://www.pdga.com/course-directory/course/sigtuna-discgolfpark"),
        "uppland-balsta" to Triple(18, "Standard", "https://www.pdga.com/course-directory/course/balsta-frisbeegolfbana"),
        "uppland-bro" to Triple(18, "Standard", "https://www.pdga.com/course-directory/course/bro"),
        "uppland-angsjo" to Triple(9, "Standard", "https://www.discgolfpark.com/course/angsjo-multigolfpark/"),
        "uppland-sollentuna" to Triple(18, "Standard", "https://www.sollentuna.se/uppleva--gora/idrott-och-motion/idrottsanlaggningar/Edsbergs-sportfalt/"),
        "uppland-jarva" to Triple(18, "18 holes", "https://jarvadiscgolfpark.com/priser-2/")
    )
    fun isUntouchedPlaceholder(c: Course): Boolean {
        val (holes, layout, source) = placeholders[c.id] ?: return false
        return c.bundled && !c.parsVerified && c.pars == List(holes) { 3 } && c.layout == layout && c.source == source
    }
}

private fun courseNameKey(name: String): String = Normalizer.normalize(name.lowercase(java.util.Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}"), "").replace(Regex("[^a-z0-9]"), "")
    .removeSuffix("discgolfbana").removeSuffix("discgolfpark").removeSuffix("discgolf")

/** Add once; upgrade only untouched placeholders. Scores and user-reviewed layouts stay unchanged. */
fun Book.withCourseCatalog(): Book {
    val unseen = CourseCatalog.courses.filter { it.id !in catalogSeen }
    val existingNames = courses.map { courseNameKey(it.name) }.toSet()
    val additions = unseen.filter { candidate -> courses.none { it.id == candidate.id } && courseNameKey(candidate.name) !in existingNames }
    val revisions = CourseCatalog.courses.associateBy { it.id }
    val upgraded = mutableSetOf<String>()
    fun revised(c: Course): Course = revisions[c.id]?.let { latest ->
        c.copy(pars = latest.pars, layout = latest.layout, source = latest.source, parsVerified = true)
    } ?: c
    fun withLayouts(c: Course): Course {
        val latest = revisions[c.id] ?: return c
        val known = c.availableLayouts.map { it.id }.toSet()
        val missing = latest.layouts.filter { it.id !in known }
        return if (missing.isEmpty()) c else c.copy(layouts = c.availableLayouts + missing)
    }
    val updated = (courses + additions).map { c ->
        val editing = draft?.takeIf { it.id == c.id } ?: otherDrafts.find { it.course.id == c.id }?.course
        val draftSafe = editing?.let(CourseCatalog::isUntouchedPlaceholder) ?: true
        val hasScores = active?.course?.id == c.id || rounds.any { it.course.id == c.id }
        if (CourseCatalog.isUntouchedPlaceholder(c) && draftSafe && !hasScores) {
            upgraded += c.id; revised(c)
        } else c
    }.map(::withLayouts)
    fun updateDraft(course: Course) = withLayouts(if (course.id in upgraded) revised(course) else course)
    return copy(courses = updated, draft = draft?.let(::updateDraft),
        otherDrafts = otherDrafts.map { it.copy(course = updateDraft(it.course)) },
        catalogSeen = catalogSeen + unseen.map { it.id })
}

/** A broad or absent GPS fix must not promote a distant catalog course. Distances are in metres. */
fun Course.isNearby(location: Point?, accuracy: Float): Boolean = location != null && point != null &&
    accuracy.isFinite() && accuracy in 0f..1000f && distance(point, location) <= 1000.0

data class CourseGroups(val personal: List<Course>, val explore: List<Course>)
fun Book.courseGroups(location: Point? = null, accuracy: Float = Float.MAX_VALUE): CourseGroups {
    val played = rounds.map { it.course.id }.toSet()
    val (personal, explore) = courses.partition { !it.bundled || it.starred || it.id in played ||
        it.id == active?.course?.id || it.isNearby(location, accuracy) }
    // A resumed card may belong to a course removed from the directory. Keep Continue reachable.
    val playing = active?.let { r -> personal.find { it.id == r.course.id } ?: r.course }
    return CourseGroups(listOfNotNull(playing) + personal.filter { it.id != playing?.id }, explore)
}

/** Move within the displayed group; other courses keep their saved slots. */
fun Book.movingCourse(group: List<String>, from: Int, to: Int): Book {
    val ids = group.filter { id -> courses.any { it.id == id } }
    if (from !in ids.indices || to !in ids.indices) return this
    val reordered = ids.moved(from, to).map { id -> courses.first { it.id == id } }.iterator()
    return copy(courses = courses.map { if (it.id in ids) reordered.next() else it })
}
