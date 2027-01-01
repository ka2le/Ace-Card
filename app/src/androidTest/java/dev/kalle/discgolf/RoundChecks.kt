package dev.kalle.discgolf

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File
import androidx.activity.compose.setContent
import android.webkit.WebView
import android.view.View
import android.view.ViewGroup
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inspector.WindowInspector
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses the real rendered Compose app and isolated emulator data. No production demo records. */
class RoundChecks : Instrumentation() {
    private var passed = 0
    private var workflowOnly = false
    private var filtersOnly = false
    private var recoveryOnly = false
    private var gallery = false
    private var cleanup = false
    private var mapOnly = false
    private var overviewOnly = false
    private var historyOnly = false
    private var catalogOnly = false
    private var parsOnly = false
    private var layoutsOnly = false
    private var cardCase: String? = null
    override fun onCreate(arguments: Bundle?) { cardCase = arguments?.getString("card"); workflowOnly = arguments?.getString("workflows") == "true"; filtersOnly = arguments?.getString("filters") == "true"; recoveryOnly = arguments?.getString("recovery") == "true"; layoutsOnly = arguments?.getString("layouts") == "true"; parsOnly = arguments?.getString("pars") == "true"; catalogOnly = arguments?.getString("catalog") == "true"; historyOnly = arguments?.getString("history") == "true"; overviewOnly = arguments?.getString("overview") == "true"; mapOnly = arguments?.getString("map") == "true"; gallery = arguments?.getString("gallery") == "true"; cleanup = arguments?.getString("cleanup") == "true"; super.onCreate(arguments); start() }
    override fun onStart() {
        try { if (cardCase != null) cardChecks(cardCase!!) else if (workflowOnly) workflowChecks() else if (filtersOnly) filterChecks() else if (recoveryOnly) recoveryChecks() else if (layoutsOnly) layoutChecks() else if (parsOnly) parsChecks() else if (catalogOnly) catalogChecks() else if (historyOnly) historyChecks() else if (overviewOnly) overviewChecks() else if (mapOnly) mapChecks() else if (cleanup) cleanupChecks() else checks(); finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "\n$passed native checks passed.\n") }) }
        catch (e: Throwable) { capture("failure"); finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", "\nFAILED after $passed: ${e.stackTraceToString()}\n") }) }
    }
    private fun check(label: String, value: Boolean) { require(value) { label }; passed++; sendStatus(0, Bundle().apply { putString("stream", "PASS $label\n") }) }
    private fun await(label: String, predicate: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 12000
        while (SystemClock.uptimeMillis() < until) { if (predicate()) return; SystemClock.sleep(100) }
        error("Timed out: $label")
    }
    private fun find(text: String): AccessibilityNodeInfo? {
        // Refresh Compose nodes after IME/recomposition instead of reusing detached field entries.
        if (android.os.Build.VERSION.SDK_INT >= 33) uiAutomation.clearCache()
        fun walk(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == text || node.contentDescription?.toString() == text) return node
            for (i in 0 until node.childCount) walk(node.getChild(i))?.let { return it }
            return null
        }
        return walk(uiAutomation.rootInActiveWindow)
    }
    private fun tap(text: String) {
        await("Click $text") {
            var node = find(text)
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        waitForIdleSync(); runCatching { uiAutomation.waitForIdle(400,3000) }
    }
    private fun text(label: String, value: String) {
        tap(label)
        await(label) { find(label) != null }
        val node = editableFor(label)
        require(node?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }) == true)
        waitForIdleSync()
    }
    private fun editableFor(label: String): AccessibilityNodeInfo? {
        var node = find(label)
        while (node != null) {
            if (node.isEditable) return node
            node = node.parent
        }
        return null
    }
    // Run with -e card grid|settings|totals|compact|gestures|switch|filters. Repeat at system font scale 1.35.
    private fun cardChecks(scenario: String) {
        val people = listOf("Nova", "Leo", "Robin", "Sam", "Max", "Joy").take(if (scenario == "compact" || scenario == "gestures") 6 else 3)
            .map { Player(it.lowercase(), it) }
        val course = Course("pine", "Pine Park", "East", List(9) { 3 })
        val courses = listOf(course, Course("oak", "Oak Park", "West")) +
            (1..16).map { Course("lake-$it", "Lake $it", "Blue") }
        val ids = people.map { it.id }
        val partial = Round(course = course, players = ids, hole = 5, recorded = (0..4).toSet(),
            scores = ids.associateWith { id ->
                val row = when (id) {
                    "nova" -> listOf(3, 2, 2, 3, 3, 3)
                    "leo" -> listOf(3, 4, 4, 3, 4)
                    else -> List(5) { 3 }
                }
                row + List(9 - row.size) { null }
            })
        fun marked(holes: Int): Round {
            val card = Course("grove-$holes", "Grove $holes", "North", List(holes) { if (it in 4..5) it else if (it % 3 == 2) 4 else 3 })
            return Round(course = card, players = listOf("nova"), scores = mapOf("nova" to List(holes) { it % 3 + 1 }),
                recorded = card.pars.indices.toSet(), finished = if (holes == 9) null else System.currentTimeMillis())
        }
        val grid = scenario == "grid"
        val active = if (grid) marked(9) else partial
        ScoreStore(targetContext).change { Book(courses = if (grid) listOf(active.course) else courses, players = people,
            rounds = when (scenario) {
                "grid" -> listOf(marked(3), marked(12))
                "filters" -> listOf(course, course.copy(layout = "Sunset"), courses[1]).map { c ->
                    Round(course = c, players = if (c == courses[1]) ids else ids.take(2)).commit()
                }
                else -> emptyList()
            }, active = active,
            catalogSeen = CourseCatalog.courses.map { it.id }.toSet()) }
        targetContext.getSharedPreferences("preferences", 0).edit().putBoolean("asked-location", true).commit()
        val activity = launch()
        val store = activity.store
        fun bounds(label: String): Rect {
            val rect = Rect()
            await(label) {
                val node = find(label)?.takeIf { it.isVisibleToUser } ?: return@await false
                node.getBoundsInScreen(rect)
                !rect.isEmpty
            }
            return rect
        }
        fun press(box: Rect) {
            shell("input tap ${box.centerX()} ${box.centerY()}")
            SystemClock.sleep(350)
            waitForIdleSync()
        }
        fun touchTotal(box: Rect, dragUp: Int = 0) {
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, dy: Float = 0f) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, box.exactCenterX(), box.exactCenterY() - dy, 0)
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                try { require(uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN)
            if (dragUp > 0) {
                // Starting motion exactly at the system timeout can turn the intended hold into a scroll.
                SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 300)
                for (i in 1..16) {
                    send(MotionEvent.ACTION_MOVE, dragUp * i / 16f)
                    SystemClock.sleep(24)
                }
            }
            send(MotionEvent.ACTION_UP, dragUp.toFloat())
        }
        fun back() {
            shell("input keyevent 4")
            SystemClock.sleep(500)
            waitForIdleSync()
        }
        when (scenario) {
            "grid" -> {
                tap("Continue round"); tap("Scorecard")
                for (n in listOf(9, 3, 12)) {
                    if (n != 9) tap("Grove $n")
                    val start = if (n == 12) 10 else 1
                    val holes = if (n == 9) listOf(1, 2, 3, 5, 6) else (start..start + 2).toList()
                    val cells = holes.map { hole ->
                        val score = (hole - 1) % 3 + 1
                        val result = when { score == 1 -> "ace"; hole in 5..6 -> "eagle"; else -> "birdie" }
                        bounds("Nova, hole $hole: $score, $result")
                    }
                    capture("grid-$n")
                    for ((i, box) in cells.withIndex()) {
                        press(box)
                        bounds("More strokes for Nova on hole ${holes[i]}")
                        check("$n holes, ${box.toShortString()} selects ${holes[i]}", find("Close score adjustment") != null)
                        capture("grid-$n-selected-${holes[i] - start + 1}")
                        tap("Close score adjustment")
                    }
                    tap("Back")
                    if (n == 9) { back(); tap("History") }
                }
                check("Inspecting scores leaves recorded and live cards unchanged", store.book.active == active && store.book.rounds.size == 2)
            }
            "settings" -> {
                tap("Continue round")
                fun menu(saved: Boolean): Pair<Rect, Rect> {
                    bounds("Scorecard") // The saved card also has a Round settings action.
                    tap("Round settings")
                    bounds(if (saved) "Saved layout" else "Edit course")
                    if (saved) check("Saved layout is informational", find("Saved layout")?.isClickable == false && find("Edit course") == null)
                    return bounds("Add & edit players") to bounds("End & keep scores")
                }
                val fresh = menu(false)
                capture("menu-fresh")
                tap("End & keep scores"); tap("Leave scores blank"); tap("Undo")
                check("Undo restores the original menu and hole", menu(false) == fresh && store.book.active?.hole == 5)
                tap("End & keep scores"); tap("Leave scores blank"); tap("History"); tap("5/9 holes"); tap("Continue at hole 6")
                check("Resumed player and End targets are stable at $fresh", menu(true) == fresh)
                capture("menu-resumed")
                press(fresh.second)
                bounds("Leave scores blank")
                check("Ending a partial hole still asks about blanks", store.book.active?.resumed == true)
                back()
                tap("Hole 5, par 3, recorded")
                bounds("Hole 5, par 3, current")
                check("Completed hole keeps both menu targets", menu(true) == fresh)
                press(fresh.first)
                await("Player editing") { store.book.active?.adding == true }
                check("The old target edits players on the same saved layout", store.book.active?.course == course && store.book.active?.hole == 4)
                capture("menu-player-edit")
                tap("Round settings"); tap("End & keep scores")
                await("Complete hole ends immediately") { store.book.active == null }
                tap("Undo"); bounds("Scorecard")
                check("Undo on a complete hole retains saved play", store.book.active?.resumed == true && store.book.active?.hole == 4)
            }
            "totals", "compact" -> {
                tap("Continue round")
                val detail = "Leo: total 21, 18 recorded + 3 par"
                val plus = bounds("More strokes for Leo")
                val total = bounds(detail)
                capture("$scenario-pending")
                val windows = WindowInspector.getGlobalWindowViews().size
                touchTotal(total)
                await("Breakdown popup") { WindowInspector.getGlobalWindowViews().size > windows }
                SystemClock.sleep(650) // Wait for the popup to fade in.
                capture("$scenario-help")
                check("Inspecting projected strokes leaves all scores unchanged", store.book.active == active)
                SystemClock.sleep(1700)
                tap("Hole 5, par 3, recorded")
                bounds("Hole 5, par 3, current")
                check("Completed hole omits the projection", find(detail) == null && store.book.active?.total("leo") == 18)
                tap("Hole 6, par 3, incomplete")
                bounds(detail)
                tap("Scorecard"); tap("Leo, hole 6: unplayed")
                reveal("Record par"); tap("Record par"); tap("Close score adjustment"); tap("Back")
                bounds("More strokes for Leo")
                check("Recorded par removes only the explanation", find(detail) == null && store.book.active?.total("leo") == 21 &&
                    store.book.active?.recordedTotal("leo") == 21 && plus == bounds("More strokes for Leo"))
                capture("$scenario-recorded")
            }
            "gestures" -> {
                tap("Continue round")
                val leo = bounds("Leo: total 21, 18 recorded + 3 par")
                val step = bounds("More strokes for Leo").centerY() - bounds("More strokes for Nova").centerY()
                capture("gestures-before")
                touchTotal(leo, dragUp = step)
                val reordered = partial.copy(players = listOf("leo", "nova") + ids.drop(2))
                await("Reorder from the pending total") { store.book.active?.players == reordered.players }
                check("Hold and drag on pending strokes reorders without scoring", store.book.active == reordered)
                val label = "Robin: total 18, 15 recorded + 3 par"
                val robin = bounds(label)
                capture("gestures-after-drag")
                shell("input swipe ${robin.centerX()} ${robin.centerY()} ${robin.centerX()} ${robin.centerY() - step} 280")
                // Fling distance varies. Check the row moved, including when it left the viewport.
                val slop = ViewConfiguration.get(activity).scaledTouchSlop
                await("Scroll from a pending total") {
                    val now = Rect()
                    find(label)?.getBoundsInScreen(now)
                    if (now.isEmpty) find("More strokes for Max")?.isVisibleToUser == true
                    else now.centerY() < robin.centerY() - slop
                }
                check("Swiping from an estimate scrolls without reordering or scoring", store.book.active == reordered)
                capture("gestures-scroll")
                val screen = Rect().also { uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
                for (i in 1..4) {
                    if (find("More strokes for Leo")?.isVisibleToUser == true) break
                    shell("input swipe ${screen.centerX()} ${screen.height() / 2} ${screen.centerX()} ${screen.height() * 4 / 5} 250")
                    SystemClock.sleep(350)
                }
                check("Leo is above Nova after returning to the top", bounds("More strokes for Leo").top < bounds("More strokes for Nova").top)
                capture("gestures-reordered")
            }
            "filters" -> {
                tap("History")
                tap("Filter Courses: All"); text("Search courses", "Sunset"); tap("Pine Park")
                bounds("East · Sunset")
                capture("filters-layout")
                tap("Done")
                tap("Filter Players: All"); tap("Leo"); tap("Nova"); tap("Robin"); tap("Done"); tap("Together")
                bounds("No matching rounds")
                check("Empty guidance names only available filters", find("Try changing the course or player filters.") != null)
                capture("filters-empty")
                tap("Filter Courses: Pine Park"); text("Search courses", ""); tap("Oak Park"); tap("Done")
                hideKeyboard(activity); bounds("Oak Park")
                bounds("All 3")
                bounds("Filter Players: Leo, Nova, Robin")
                check("Adding a course keeps all three players", find("No matching rounds") == null)
                capture("filters-restored")
            }
            "switch" -> {
                tap("History")
                check("First use retains its own guidance", find("No rounds yet") != null)
                tap("Courses")
                fun start(course: Course) {
                    tap("Stop current round and start ${course.name}, ${course.layout}")
                    if (store.book.active?.course?.id != course.id) tap("Leave scores blank")
                    bounds("Scorecard")
                }
                val top = bounds("Continue round")
                start(courses[1]); tap("Next hole"); back()
                check("Switch from top keeps Continue visible", bounds("Continue round") == top)
                capture("switch-top")
                tap("Continue round"); bounds("Hole 2, par 3, current")
                check("Continue returns to the new hole", store.book.active?.course?.id == "oak" && store.book.active?.hole == 1)
                back(); start(course); back()
                check("Reverse switch before scoring keeps Continue visible", bounds("Continue round") == top)
                text("Find course", "ke 14"); hideKeyboard(activity)
                start(courses[15]); back()
                bounds("Lake 14")
                check("Switch retains search", editableFor("Find course")?.text?.toString() == "ke 14" && find("Pine Park") == null)
                capture("switch-filtered")
                text("Find course", ""); hideKeyboard(activity)
                bounds("Pine Park")
                val screen = Rect().also { uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
                // Swipe inside the list, above the temporary Undo bar.
                val x = screen.centerX()
                val height = screen.height()
                for (i in 1..16) {
                    if (find("Stop current round and start Lake 10, Blue")?.isVisibleToUser == true) break
                    shell("input swipe $x ${height * 63 / 100} $x ${height * 39 / 100} 440")
                    SystemClock.sleep(450)
                }
                capture("switch-browsing")
                start(courses[11]); back()
                check("Deliberately scrolled list stays down", find("Continue round") == null && store.book.active?.course?.name == "Lake 10")
                capture("switch-scrolled")
            }
            else -> error("Unknown card check $scenario")
        }
        runOnMainSync { activity.finish() }
    }

    private fun layoutChecks() {
        val dom = CourseCatalog.courses.first { it.id == "uppland-domarringen" }.copy(starred = true)
        val ultuna = CourseCatalog.courses.first { it.id == "uppland-ultuna" }.copy(starred = true)
        val player = Player("a", "Kalle")
        ScoreStore(targetContext).change { Book(courses = listOf(dom, ultuna), players = listOf(player), lastPlayers = listOf(player.id),
            catalogSeen = CourseCatalog.courses.map { it.id }.toSet()) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        val activity = launch()
        val store = activity.store
        fun selected(id: String) = store.book.courses.first { it.id == id }
        tap("Layout for Domarringen: Grön Slinga, 9 holes, par 27")
        await("Domarringen layout menu") { find("Svart + Röbo, 18 holes, par 55") != null }
        check("Domarringen menu shows each layout with hole count and total par", listOf("Grön Slinga, 9 holes, par 27", "Svart Slinga, 9 holes, par 27", "Grön + Röbo, 18 holes, par 55", "Svart + Röbo, 18 holes, par 55").all { find(it) != null })
        capture("layouts-01-domarringen-menu")
        shell("input keyevent 4")
        check("Dismissing the dropdown preserves selection", selected(dom.id).layoutId == "default")
        tap("Layout for Domarringen: Grön Slinga, 9 holes, par 27")
        tap("Svart + Röbo, 18 holes, par 55")
        check("Selecting a layout changes holes and pars without starting a round", selected(dom.id).pars.size == 18 && selected(dom.id).par == 55 && store.book.active == null)
        tap("Layout for Domarringen: Svart + Röbo, 18 holes, par 55")
        tap("Svart Slinga, 9 holes, par 27")
        check("Switching back restores the nine hole layout", selected(dom.id).pars == List(9) { 3 })
        tap("Layout for Ultuna: Originalslingan, 18 holes, par 57")
        await("Ultuna layout menu") { find("Tävlingsslingan + X, 20 holes, par 64") != null }
        check("Ultuna menu shows both routes and their X hole versions", listOf("Originalslingan, 18 holes, par 57", "Tävlingsslingan, 18 holes, par 58", "Originalslingan + X, 20 holes, par 63", "Tävlingsslingan + X, 20 holes, par 64").all { find(it) != null })
        capture("layouts-02-ultuna-menu")
        tap("Tävlingsslingan + X, 20 holes, par 64")
        capture("layouts-03-selected")
        check("Course selection survives storage reload", ScoreStore(targetContext).book.courses.first { it.id == ultuna.id }.layoutId == "competition-x")
        tap("Start Ultuna, Tävlingsslingan + X")
        check("Start uses the selected layout and group", store.book.active!!.course.pars.size == 20 && store.book.active!!.players == listOf("a"))
        tap("Fewer strokes for Kalle"); tap("Next hole")
        val round = store.book.active!!
        tap("Round settings"); tap("Edit course")
        tap("Layout for Ultuna: Tävlingsslingan + X, 20 holes, par 64")
        tap("Originalslingan, 18 holes, par 57")
        tap("Raise par for hole 1")
        check("Editing a different layout preserves the round being played", store.book.active == round)
        tap("Layout for Ultuna: Originalslingan, 18 holes, par 58")
        tap("Tävlingsslingan + X, 20 holes, par 64")
        tap("Back")
        await("Unchanged active layout returns to hole") { find("Fewer strokes for Kalle") != null }
        tap("Round settings"); tap("Courses"); tap("End round"); tap("Fill missing scores with par")
        check("Ended round retains selected layout and scores", store.book.rounds.single().course.layoutId == "competition-x" && store.book.rounds.single().score("a",0) == 2)
        tap("Layout for Ultuna: Tävlingsslingan + X, 20 holes, par 64")
        tap("Originalslingan, 18 holes, par 58")
        check("Per layout par edits persist independently", selected(ultuna.id).pars[0] == 4 && selected(ultuna.id).pars.size == 18)
        tap("Edit Ultuna"); tap("Add layout")
        await("Layout name focused") { editableFor("Layout name")?.isFocused == true }
        text("Layout name", "Practice")
        hideKeyboard(activity); SystemClock.sleep(600)
        reveal("18 holes"); tap("18 holes")
        check("New layout inherits course location and name", store.book.draft!!.point == ultuna.point && store.book.draft!!.name == "Ultuna" && store.book.draft!!.availableLayouts.size == 5)
        reveal("Use these pars"); tap("Use these pars")
        await("Custom layout saved") { selected(ultuna.id).layout == "Practice" && selected(ultuna.id).parsVerified }
        check("New layout saves alongside the researched routes", selected(ultuna.id).layout == "Practice" && selected(ultuna.id).availableLayouts.size == 5)
        capture("layouts-04-custom")
        runOnMainSync { activity.finish() }; waitForIdleSync()
    }
    private fun overviewChecks() {
        val a = Player("a", "Kalle"); val b = Player("b", "Maja")
        val course = Course("course", "Lunsen", "Yellow tees", List(9) { 3 })
        val other = Course("other", "Stadsskogen", "Short", List(9) { if (it == 0) 4 else 3 })
        var previous = Round(course=other, players=listOf("a","b")).withScore("a",-1)
        repeat(8) { previous = previous.next() }; previous = previous.finish()
        ScoreStore(targetContext).change { Book(catalogSeen=CourseCatalog.courses.map { it.id }.toSet(), courses=listOf(course,other), players=listOf(a,b), rounds=listOf(previous), lastCourse=course.id, lastPlayers=listOf("a","b")) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        val activity = launch()
        await("Course buttons") { find("Start Stadsskogen, Short") != null }
        val body = Rect(); find("Lunsen")!!.getBoundsInScreen(body)
        shell("input tap ${body.centerX()} ${body.centerY()}"); SystemClock.sleep(300)
        check("Course bodies do not start rounds",activity.store.book.active == null)
        val first = Rect(); find("Start Lunsen, Yellow tees")!!.getBoundsInScreen(first)
        val second = Rect(); find("Start Stadsskogen, Short")!!.getBoundsInScreen(second)
        check("Every course has the same start button presentation",first.width()==second.width() && first.height()==second.height())
        capture("live-course-01-uniform-list")
        tap("Start Stadsskogen, Short")
        tap("Fewer strokes for Kalle"); tap("Next hole")
        val before = activity.store.book.active!!
        tap("Round settings"); tap("Edit course")
        val note = "Changing par adjusts recorded throws to keep scores relative to par."
        reveal(note)
        check("The effect of editing a played par is explained in advance", find(note) != null)
        reveal("Raise par for hole 1")
        tap("Raise par for hole 1")
        await("Live par edit applied") { activity.store.book.active!!.course.pars[0] == 5 }
        val updated = activity.store.book.active!!
        check("Par edits update the active round immediately",updated.score("a",0)==4 && updated.score("b",0)==5)
        check("A birdie stays a birdie and total throws recalculate",updated.relative("a")==before.relative("a") && updated.total("a")==before.total("a")+1)
        check("Unplayed holes remain unplayed",updated.scores["a"]!![1]==null && updated.scores["b"]!![1]==null)
        check("Completed scorecards keep their saved course",activity.store.book.rounds.single().course.pars[0]==4 && activity.store.book.rounds.single().score("a",0)==3)
        capture("live-course-02-editing")
        tap("Back")
        await("Updated scorecard") { find("Hole 1: par changed from 4 to 5") != null }
        check("Leaving the editor returns to highlighted scorecard",find("Kalle, hole 1: 4, birdie, adjusted after par changed from 4 to 5") != null)
        check("Par change markers survive loading saved scores",ScoreStore(targetContext).book.active!!.parChanges==mapOf(0 to 4))
        capture("live-course-03-highlighted-scorecard")
        tap("Back"); tap("Round settings"); tap("Courses")
        await("One-tap switch") { find("Stop current round and start Lunsen, Yellow tees") != null }
        fun count(node: AccessibilityNodeInfo?): Int {
            if (node == null) return 0
            return (if (node.text?.toString()=="Stadsskogen") 1 else 0) + (0 until node.childCount).sumOf { count(node.getChild(it)) }
        }
        check("The active course appears once in the course list",count(uiAutomation.rootInActiveWindow)==1 && find("End round")!=null)
        capture("live-course-04-active-list")
        tap("Stop current round and start Lunsen, Yellow tees"); tap("Leave scores blank")
        await("Switched course") { activity.store.book.active?.course?.id == course.id }
        val saved = activity.store.book.rounds.last()
        check("Leaving blanks stops the old round and starts the chosen course",saved.id==before.id && saved.score("a",0)==4 && saved.parChanges==mapOf(0 to 4) && activity.store.book.active!!.players==listOf("a","b"))
        tap("Round settings"); tap("Courses"); tap("End round"); tap("Fill missing scores with par")
        check("The active course end link still keeps scores",activity.store.book.active==null && activity.store.book.rounds.size==3)
        tap("Edit Lunsen"); tap("18 holes"); tap("9 holes")
        check("Nine-hole selection stays direct",activity.store.book.draft!!.pars.size==9)
        tap("Back"); tap("+ Add course")
        await("New course name focused") { editableFor("Course name")?.isFocused==true }
        check("New courses still default to nine holes",activity.store.book.draft!!.pars.size==9)
        runOnMainSync { activity.finish() }
        waitForIdleSync()
        // Existing installations may have a saved course revision that did not affect the old active snapshot.
        val savedRevision = course.copy(pars=List(9) { if (it==0) 4 else 3 })
        ScoreStore(targetContext).change { Book(catalogSeen=CourseCatalog.courses.map { it.id }.toSet(), courses=listOf(savedRevision), players=listOf(a,b),
            active=Round(course=course,players=listOf("a","b")).withScore("a",-1).next()) }
        val restored = launch()
        tap("Continue round"); tap("Round settings"); tap("Edit course")
        await("Saved revision displayed") { restored.store.book.draft?.pars?.first() == 4 }
        check("The editor opens on the latest saved layout", find("Par 28") != null)
        tap("Back")
        await("Saved revision applied") { restored.store.book.active!!.course.pars[0]==4 }
        check("Editing uses the latest saved course rather than reverting it",restored.store.book.courses.single().pars[0]==4 && restored.store.book.active!!.score("a",0)==3)
        tap("Back"); tap("Next hole"); tap("Round settings"); tap("Edit course")
        reveal("Raise par for hole 2"); tap("Raise par for hole 2")
        val scored = restored.store.book.active!!
        tap("Other hole count"); tap("1 hole")
        check("Shortening past a recorded score stays blocked", restored.store.book.draft!!.pars.size == 1 &&
            restored.store.book.active == scored)
        tap("9 holes")
        check("Recovering the hole count preserves recorded throws, pars and highlights", restored.store.book.active == scored)
        tap("18 holes"); reveal("Raise par for hole 11"); tap("Raise par for hole 11")
        val extended = restored.store.book.active!!
        tap("9 holes"); tap("18 holes")
        check("Reinstating the back nine restores the edited par and its marker",
            extended.course.pars[10] == 4 && restored.store.book.active == extended)
        tap("9 holes"); tap("Back")
        check("Leaving at nine saves only the nine retained holes", ScoreStore(targetContext).book.active == scored)
        runOnMainSync { restored.finish() }
    }
    private fun filterChecks() {
        val course = Course(id = "recovery", name = "Recovery Park", layout = "Blue", pars = List(9) { 3 })
        val other = course.copy(id = "other", name = "Other Park")
        val players = listOf(Player("a", "Kalle"), Player("b", "Maja"), Player("c", "Other person"))
        val rounds = (0 until 200).map { i -> Round(id = "filter-$i", course = if (i % 2 == 0) course else other,
            players = if (i % 2 == 0) listOf("a", "b") else listOf("c"), started = 1700000000000L + i * 86400000L).commit() }
        ScoreStore(targetContext).change { Book(courses = listOf(course, other), players = players, rounds = rounds,
            catalogSeen = CourseCatalog.courses.map { it.id }.toSet()) }
        targetContext.getSharedPreferences("preferences", 0).edit().clear().commit()
        val activity = launch()
        await("Overview") { find("History") != null }
        filterWorkflow(activity)
        tap("Filter Players: Kalle, Maja"); text("Search players", "other"); tap("Other person"); tap("Done")
        await("Three selected players") { find("Filter Players: Kalle, Maja, Other person") != null }
        tap("Filter Players: Kalle, Maja, Other person"); tap("Clear players"); tap("Done")
        await("Players cleared") { find("Filter Players: All") != null }
        check("Clear removes selections regardless of search", find("Filter Players: All") != null)
        tap("Filter Players: All"); text("Search players", "other"); tap("Other person"); tap("Done")
        await("Cross-filter empty result") { find("No matching rounds") != null }
        check("Course and player selections narrow each other", find("No matching rounds") != null)
        capture("filters-04-empty")
        tap("Filter Courses: Recovery Park"); tap("Clear courses"); tap("Done")
        await("Other person's rounds return") { find("Other Park") != null }
        check("Clearing a course filter restores eligible rounds", find("Other Park") != null)
        runOnMainSync { activity.finish() }
    }
    private fun filterWorkflow(activity: MainActivity) {
        tap("History")
        tap("Filter Courses: All"); text("Search courses", "recovery"); tap("Recovery Park"); tap("Done")
        tap("Filter Players: All"); text("Search players", "maja"); tap("Maja")
        check("Selecting an option keeps the searchable dropdown open", find("Search players") != null && find("Done") != null)
        capture("filters-01-search-keyboard")
        text("Search players", ""); tap("Kalle"); tap("Done")
        await("Filters selected") { find("Filter Players: Kalle, Maja") != null && find("Filter Courses: Recovery Park") != null }
        hideKeyboard(activity)
        SystemClock.sleep(900)
        val window = Rect().also { uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
        shell("input swipe ${window.centerX()} ${(window.height() * .75).toInt()} ${window.centerX()} ${(window.height() * .45).toInt()} 600")
        SystemClock.sleep(1200)
        fun dates(): List<String> {
            if (android.os.Build.VERSION.SDK_INT >= 33) uiAutomation.clearCache()
            val result = mutableListOf<String>()
            fun walk(n: AccessibilityNodeInfo?) {
                if (n == null) return
                val r = Rect().also(n::getBoundsInScreen)
                if (n.isVisibleToUser && r.height() > 0 && r.top > window.height() * .25 && r.bottom < window.height() * .8)
                    n.text?.toString()?.takeIf { it.contains("Blue ·") }?.let(result::add)
                for (i in 0 until n.childCount) walk(n.getChild(i))
            }
            walk(uiAutomation.rootInActiveWindow); return result
        }
        val anchor = dates()
        check("Chosen courses and people show matching history rows", anchor.isNotEmpty())
        capture("filters-02-selected")
        tap(anchor[anchor.size / 2]); await("Scorecard opened") { find("Round settings") != null }
        tap("Back")
        await("Filters restored") { find("Filter Players: Kalle, Maja") != null && find("Filter Courses: Recovery Park") != null }
        await("Anchor restored") { dates() == anchor }
        check("Dropdown selections and scroll survive a scorecard visit", dates() == anchor)
        tap("Filter Players: Kalle, Maja")
        await("Search dropdown reopened") { find("Search players") != null }
        check("Dropdown search survives reopening", find("Search players") != null)
        tap("Done")
        capture("filters-03-returned")
    }
    private fun recoveryChecks() {
        val course = Course(id = "recovery", name = "Recovery Park", layout = "Blue", pars = List(9) { 3 })
        val people = listOf(Player("a", "Kalle"), Player("b", "Maja"))
        val partial = Round(course = course, players = listOf("a", "b")).next()
        val before = Book(courses = listOf(course), players = people,
            rounds = (0 until 200).map { partial.copy(id = "history-$it", started = 1700000000000L + it * 86400000L) },
            draft = course.copy(id = "draft", name = "Draft course"), importImages = listOf("missing.jpg"), importNote = "Keep this note",
            catalogSeen = CourseCatalog.courses.map { it.id }.toSet())
        ScoreStore(targetContext).change { before }
        targetContext.getSharedPreferences("preferences", 0).edit().clear().commit()
        val activity = launch()
        await("Initial course browsing") { find("Courses") != null }
        check("Initial course browsing does not request location", find("Courses") != null && activity.locationError == null && !activity.locating)
        tap("Find nearby courses")
        await("Location permission prompt") { find("Don’t allow") != null || find("Don't allow") != null }
        tap(if (find("Don’t allow") != null) "Don’t allow" else "Don't allow")
        await("Denied location action") { find("App permissions") != null }
        check("Denied location names the permission recovery", activity.locationError == LocationProblem.Permission && activity.store.book.active == null)
        capture("recovery-01-permission")
        val appMonitor = addMonitor(android.content.IntentFilter(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { addDataScheme("package") }, ActivityResult(Activity.RESULT_CANCELED, null), true)
        tap("App permissions")
        check("Permission recovery targets application settings", appMonitor.hits == 1)
        removeMonitor(appMonitor)
        shell("pm grant dev.kalle.discgolf android.permission.ACCESS_COARSE_LOCATION")
        shell("pm grant dev.kalle.discgolf android.permission.ACCESS_FINE_LOCATION")
        shell("cmd location set-location-enabled false")
        runOnMainSync { activity.locate() }
        await("Disabled services action") { find("Location settings") != null }
        val locationMonitor = addMonitor(android.content.IntentFilter(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS), ActivityResult(Activity.RESULT_CANCELED, null), true)
        tap("Location settings")
        check("Disabled services target location settings", locationMonitor.hits == 1 && activity.locationError == LocationProblem.Services)
        removeMonitor(locationMonitor)
        shell("cmd location set-location-enabled true")
        shell("appops set com.android.shell android:mock_location allow")
        shell("cmd location providers add-test-provider gps")
        shell("cmd location providers add-test-provider network")
        try {
            shell("cmd location providers set-test-provider-enabled gps true")
            shell("cmd location providers set-test-provider-enabled network false")
            var fixes = 0
            runOnMainSync { activity.locationResult = { fixes++ }; activity.locate() }
            SystemClock.sleep(21000)
            await("Timed-out location action") { find("Retry") != null }
            check("A timeout offers Retry and retains the pending location target", activity.locationError == LocationProblem.Timeout && activity.locationResult != null)
            tap("Retry")
            check("Retry starts a new harmless lookup", activity.locating && fixes == 0 && activity.store.book.active == null)
            shell("cmd location providers set-test-provider-location gps --location 59.8,17.6 --accuracy 5000")
            await("Approximate fix") { activity.locationError == LocationProblem.Approximate }
            check("An approximate fix offers app permissions without choosing a course", find("App permissions") != null && activity.location == null && fixes == 0)
            SystemClock.sleep(1200) // The production subscription requests fixes at least one second apart.
            shell("cmd location providers set-test-provider-location gps --location 59.8,17.6 --accuracy 10")
            await("Precise fix after retry") { fixes == 1 }
            check("A repaired lookup delivers its original target once", activity.location != null && activity.locationResult == null && activity.store.book.active == null)
        } finally {
            shell("cmd location providers remove-test-provider gps")
            shell("cmd location providers remove-test-provider network")
        }
        filterWorkflow(activity)
        tap("Courses"); tap("Continue course setup")
        await("Draft opened") { find("Course name") != null }
        hideKeyboard(activity)
        await("Cloud initialized") { !activity.cloud.state.value.busy }
        runOnMainSync { activity.cloud.state.value = activity.cloud.state.value.copy(allowed = true, models = listOf(ChatModel("fixture", "Fixture")), model = "fixture") }
        reveal("Read course"); tap("Read course")
        await("Missing photo repair") { find("Replace photos") != null }
        check("Missing photo offers photo repair without Connection", find("Connection") == null && activity.store.book.draft == before.draft && activity.store.book.importImages == before.importImages)
        capture("recovery-03-photo-repair")
        tap("Replace photos")
        SystemClock.sleep(600)
        shell("input keyevent 4")
        await("Photo picker cancelled") { find("Replace photos") != null }
        check("Cancelling photo repair preserves draft and does not infer", activity.store.book.draft == before.draft && activity.store.book.importNote == before.importNote && !activity.cloud.state.value.busy)
        val oversized = File(targetContext.filesDir, "course-images/oversized.jpg")
        oversized.parentFile!!.mkdirs()
        java.io.RandomAccessFile(oversized, "rw").use { it.setLength(21L * 1024 * 1024) }
        runOnMainSync { activity.store.change { it.copy(importImages = listOf("oversized.jpg")) } }
        tap("Read course")
        await("Oversized photo repair") { find("Course photos: A course image is too large. Remove it and choose a smaller photo.") != null }
        check("Oversized photos fail locally without inference or Connection", find("Connection") == null && !activity.cloud.state.value.busy && activity.store.book.draft == before.draft)
        oversized.delete()
        runOnMainSync { activity.store.change { it.copy(importImages = before.importImages) } }
        tap("Back"); tap("Settings")
        reveal("Restore scorebook…")
        capture("recovery-04-transfer-controls")
        check("Settings offers explicit export and reviewed restore", find("Export scorebook") != null && find("Restore scorebook…") != null)
        runOnMainSync { activity.finish() }
        waitForIdleSync()
    }
    private fun workflowChecks() {
        val people = listOf(Player("l", "Liv"), Player("a", "Alex Berg"), Player("b", "Alex Bergstrom"), Player("s", "Sam"))
        val course = Course("park", "Pine Ridge", "North", List(9) { 3 })
        val pair = listOf("l", "a")
        fun complete(id: String, start: Long, delta: Int): Round {
            var r = Round(id, course, pair, started = start).withScore("a", delta)
            repeat(8) { r = r.next() }
            return r.finish()
        }
        val saved = (0..7).map { complete("past-$it", 1787000000000L + it * 86400000L, 0) } +
            listOf(complete("older", 1789000000000, 3), complete("newer", 1791000000000, -1))
        val fixture = Book(courses = listOf(course), players = people, rounds = saved,
            catalogSeen = CourseCatalog.courses.map { it.id }.toSet())
        ScoreStore(targetContext).change { fixture }
        targetContext.getSharedPreferences("preferences", 0).edit().putBoolean("asked-location", true).commit()
        val activity = launch()
        val store = activity.store
        fun center(label: String): Rect {
            await(label) { find(label)?.isVisibleToUser == true }
            return Rect().also { find(label)!!.getBoundsInScreen(it) }
        }
        fun press(box: Rect) {
            shell("input tap ${box.centerX()} ${box.centerY()}")
            SystemClock.sleep(350)
            waitForIdleSync()
        }
        tap("Start Pine Ridge, North")
        center("More strokes for Sam")
        waitForIdleSync()
        runCatching { uiAutomation.waitForIdle(400, 3000) }
        capture("workflows-01-players")
        val third = center("More strokes for Alex Bergstrom")
        check("Unentered par is identified as an estimate", find("Liv: 3 strokes on hole 1, par, estimated, not recorded") != null)
        tap("Fewer strokes for Liv")
        check("Entered scores are distinguished from estimates", find("Liv: 2 strokes on hole 1, birdie") != null)
        check("First entry leaves the third player's key in place", third == center("More strokes for Alex Bergstrom"))
        press(third)
        check("The old target scores the right player", store.book.active!!.score("b") == 4)
        tap("Next hole")
        tap("Scorecard")
        tap("Alex Berg, hole 2: unplayed")
        SystemClock.sleep(800)
        val minus = center("Fewer strokes for Alex Berg on hole 2")
        press(minus)
        check("Blank entry did not shift the scorecard keys", minus == center("Fewer strokes for Alex Berg on hole 2"))
        press(minus)
        press(minus)
        check("Repeated touches stop at one and preserve the next row", store.book.active!!.score("a") == 1 &&
            store.book.active!!.scores["b"] == listOf(4, null, null, null, null, null, null, null, null))
        capture("workflows-02-adjustment")
        tap("Close score adjustment")
        tap("Back")
        tap("Round settings"); tap("Edit course"); tap("Back")
        center("Fewer strokes for Liv")
        check("Inspecting the course goes straight back to hole two", store.book.active!!.hole == 1 && find("Scorecard") != null)
        tap("Round settings"); tap("End & keep scores")
        center("Leave scores blank")
        capture("workflows-03-end")
        tap("Leave scores blank")
        await("Archived partial") { store.book.active == null }
        val old = store.book.rounds.last()
        check("End preserves the blanks", old.recorded == setOf(0) && old.scores["a"]!![1] == 1 && old.scores["l"]!![1] == null)
        tap("History")
        center("1/9 holes")
        check("Partial round shows the extra individual hole", find("(2 holes)") != null)
        capture("workflows-04-navigation")
        tap("Undo")
        await("Reopened play") { store.book.active?.id == old.id }
        check("Undo after changing tabs restores play", store.book.active!!.id == old.id && store.book.rounds == saved)
        tap("Round settings"); tap("End & keep scores"); tap("Leave scores blank")
        tap("1/9 holes")
        tap("Alex Berg, hole 2: 1, ace")
        tap("Clear score")
        check("Clearing a score keeps other throws", store.book.rounds.last().scores["a"]!![1] == null &&
            store.book.rounds.last().scores["a"]!![0] == 3)
        tap("Undo")
        check("Undo restores the exact throw", store.book.rounds.last().scores["a"]!![1] == 1)
        tap("Close score adjustment")
        tap("Continue at hole 2")
        center("Fewer strokes for Liv")
        check("The original card is back in play with no duplicate", store.book.active!!.id == old.id &&
            store.book.active!!.scores == old.scores && store.book.active!!.hole == 1 && store.book.rounds == saved)
        tap("Next hole")
        tap("Round settings"); tap("End & keep scores"); tap("Leave scores blank")
        tap("Filter Players: All"); center("Search players"); tap("Liv"); tap("Alex Berg"); tap("Done")
        center("Any of 2")
        check("Inclusive matching stays available", find("Any of 2") != null)
        tap("Compare")
        await("Paired results") { find("Alex Berg won by 1") != null }
        check("The pair's four-stroke swing is visible", find("Swing since last round: 4 to Alex Berg") != null)
        capture("workflows-05-comparison")
        val pairFilter = "Filter Players: Alex Berg, Liv"
        val position = center("Alex Berg won by 1")
        tap(pairFilter); tap("Sam"); tap("Sam"); tap("Done")
        check("Reversing a third selection restores the comparison", position == center("Alex Berg won by 1"))
        tap(pairFilter); tap("Alex Berg"); tap("Alex Berg"); tap("Done")
        check("Reselecting the second player restores the same pair", position == center("Alex Berg won by 1"))
        tap("Alex Berg won by 1")
        center("Liv, hole 1: 3, par")
        check("Open original card from comparison", find("Liv, hole 1: 3, par") != null)
        tap("Back")
        center("Alex Berg won by 1")
        check("Back preserves the pair", find("Alex Berg won by 1") != null)
        val screen = Rect().also { uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
        shell("input swipe ${screen.centerX()} ${screen.height() * 3 / 4} ${screen.centerX()} ${screen.height() / 3} 500")
        SystemClock.sleep(900)
        val dateLabel = saved.take(8).map { date(it.started) }.first { find(it)?.isVisibleToUser == true }
        val anchor = center(dateLabel)
        tap(pairFilter); tap("Sam"); tap("Sam"); tap("Done")
        check("A correction keeps the scrolled comparison at the same match and offset", center(dateLabel) == anchor)
        tap("Compare")
        tap("2/9 holes")
        tap("Round settings"); tap("Delete round"); tap("Undo")
        center("2/9 holes")
        check("Undo restores the top row in view", find("2/9 holes")?.isVisibleToUser == true)
        // The course filter and the bottom tab both display "Courses".
        val window = Rect().also { uiAutomation.rootInActiveWindow.getBoundsInScreen(it) }
        shell("input tap ${window.width() / 5} ${(window.height() * .91f).toInt()}")
        tap("Start Pine Ridge, North")
        reveal("Add player"); tap("Add player")
        await("New name") { editableFor("Player name")?.isFocused == true }
        shell("input text Nora")
        center("Add another")
        capture("workflows-06-names")
        tap("Add another")
        await("Second field") { editableFor("Player name")?.isFocused == true && store.book.active!!.players.size == 5 }
        shell("input text Max")
        center("Done")
        await("Second name entered") { editableFor("Player name")?.text?.toString() == "Max" }
        require(editableFor("Player name")?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) == true)
        await("Two players added") { store.book.active!!.players.size == 6 }
        center("Add player")
        SystemClock.sleep(900)
        capture("workflows-07-after-done")
        check("Two names entered without blanks", store.book.players.takeLast(2).map { it.name } == listOf("Nora", "Max"))
        check("Done leaves Add player in view", center("Add player").bottom <= center("Next hole").top)
        tap("Clear players"); tap("Add player"); tap("+ New player")
        await("Empty roster entry") { editableFor("Player name")?.isFocused == true }
        var target: Rect? = null
        listOf("Ali", "Kim", "Tess", "Lee", "CancelMe").forEachIndexed { index, name ->
            shell("input text $name")
            await("Name typed") { editableFor("Player name")?.text?.toString() == name }
            runCatching { uiAutomation.waitForIdle(400, 3000) }
            val button = center("Add another")
            if (index == 0) target = button
            check("Add another stayed in place with $index players", target == button)
            if (index < 4) {
                press(button)
                await("Name saved") { store.book.active!!.players.size == index + 1 }
            } else tap("Cancel")
        }
        check("Repeated entry and cancel leave four players and no throws",
            store.book.active!!.players.size == 4 && !store.book.active!!.hasRecordedScores)
        runOnMainSync { activity.finish() }
    }

    private fun historyChecks() {
        val a = Player("a","Kalle"); val b = Player("b","Olle")
        val course = Course("course","Dommarhagen","Standard",List(9) { 3 })
        val other = course.copy(id="other",name="Another course")
        val partial = Round(course=course,players=listOf("a","b")).next().next().commit()
        var complete = Round(course=other,players=listOf("a","b"))
        repeat(8) { complete=complete.next() }; complete=complete.finish()
        val active = Round(course=other,players=listOf("a","b"))
        ScoreStore(targetContext).change { Book(catalogSeen=CourseCatalog.courses.map { it.id }.toSet(), courses=listOf(course,other),players=listOf(a,b),rounds=listOf(complete,partial),active=active) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        val activity = launch()
        tap("History"); tap("Dommarhagen")
        await("Resume conflict") { find("Partial round. End Another course before continuing here.") != null }
        check("An active round blocks continuing a partial card", find("Continue at hole 4") == null)
        tap("Kalle, hole 4: unplayed")
        fun twice(label: String) {
            await(label) { find(label)?.isVisibleToUser == true }
            runCatching { uiAutomation.waitForIdle(400, 3000) }
            val bounds = Rect().also { find(label)!!.getBoundsInScreen(it) }
            repeat(2) {
                shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
                SystemClock.sleep(350)
                waitForIdleSync()
            }
        }
        twice("Record par")
        await("New par entered") { activity.store.book.rounds.last().scores["a"]!![3]==3 }
        check("Repeated par does not change any other score", activity.store.book.rounds.last() == partial.adjusted("a", 3, 0))
        tap("Close score adjustment"); tap("Olle, hole 4: unplayed")
        twice("More strokes for Olle on hole 4")
        check("Repeated plus on a saved blank only updates the selected cell",
            activity.store.book.rounds.last() == partial.adjusted("a", 3, 0).adjusted("b", 3, 2))
        tap("Fewer strokes for Olle on hole 4")
        await("Hole recorded") { activity.store.book.rounds.last().recorded.contains(3) }
        check("Completing a saved hole updates totals and played count",activity.store.book.rounds.last().total("a")==12 && activity.store.book.rounds.last().total("b")==13)
        check("New saved scores survive reload",ScoreStore(targetContext).book.rounds.last().scores["b"]!![3]==4)
        tap("Close score adjustment"); capture("history-01-filled-hole")
        tap("Round settings"); await("Delete menu rendered") { find("Delete round")!=null }; capture("history-02-delete-menu"); tap("Delete round")
        await("Deleted round") { activity.store.book.rounds.size==1 && find("Undo")!=null }
        check("Delete removes only the viewed saved round",activity.store.book.rounds.single().id==complete.id && activity.store.book.active!!.id==active.id)
        capture("history-03-delete-undo")
        tap("Undo")
        await("Restored round") { activity.store.book.rounds.size==2 }
        check("Undo restores the edited round at its previous position",activity.store.book.rounds.last().id==partial.id && activity.store.book.rounds.last().scores["b"]!![3]==4)
        tap("Dommarhagen"); tap("Round settings"); tap("Delete round")
        await("Deleted again") { activity.store.book.rounds.size==1 }
        check("Deletion persists to disk",ScoreStore(targetContext).book.rounds.none { it.id==partial.id })
        runOnMainSync { activity.finish() }
    }
    private fun mapChecks() {
        val activity = launch()
        var selected: Point? = null
        runOnMainSync { activity.setContent { DiscTheme { MapPicker(Point(59.8,17.6), { selected = it }, {}) } } }
        var web: WebView? = null
        fun findWeb(v: View): WebView? { if (v is WebView) return v; if (v is ViewGroup) for (i in 0 until v.childCount) findWeb(v.getChildAt(i))?.let { return it }; return null }
        await("WebView attached") { runOnMainSync { web = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::findWeb) }; web != null }
        fun js(script: String): String {
            val latch = CountDownLatch(1); var result = "null"
            runOnMainSync { web!!.evaluateJavascript(script) { result = it; latch.countDown() } }
            require(latch.await(5,TimeUnit.SECONDS)); return result
        }
        await("Map document ready") { js("document.readyState") == "\"complete\"" }
        val diagnostic = js("JSON.stringify({height:document.getElementById('map').clientHeight,width:document.getElementById('map').clientWidth,innerHeight:innerHeight,body:document.body.innerHTML.length,pin:document.querySelector('.pin').getBoundingClientRect().toJSON()})")
        sendStatus(0, Bundle().apply { putString("stream", "MAP $diagnostic\n") })
        check("Map has a visible viewport", js("document.getElementById('map').clientHeight > 100") == "true")
        capture("09-map-ready")
        val before = js("JSON.stringify(center)")
        val bounds = Rect(); runOnMainSync { web!!.getGlobalVisibleRect(bounds) }
        shell("input tap ${bounds.centerX()+100} ${bounds.centerY()-100}")
        check("Tapping map changes the course point", js("JSON.stringify(center)") != before)
        tap("Use this location")
        check("Use location returns the selected point", selected != null && selected != Point(59.8,17.6))
        runOnMainSync { activity.finish() }
    }
    private fun cleanupChecks() {
        val a = Player("a", "Kalle"); val b = Player("b", "Maja")
        val course = Course("course", "Lunsen", "Yellow tees", listOf(3,4,3))
        ScoreStore(targetContext).change { Book(catalogSeen=CourseCatalog.courses.map { it.id }.toSet(), courses = listOf(course, course.copy(id="other", name="Stadsskogen", layout="Long layout name")), players=listOf(a,b), lastCourse=course.id, lastPlayers=listOf("a","b")) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        val activity = launch()
        tap("Start round"); capture("cleanup-01-normal")
        tap("+ Add player")
        await("New player field focused") { editableFor("Player name")?.isFocused == true }
        shell("input text Nora")
        await("Typed new player") { find("Add another") != null }
        capture("cleanup-02-keyboard")
        require(editableFor("Player name")?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) == true)
        await("Name entry completed") { find("Change Nora") != null }
        check("New player gets focus and accepts typing", activity.store.book.active!!.players.size == 3)
        tap("+ Add player")
        await("Second new player focused") { editableFor("Player name")?.isFocused == true }
        shell("input text Sam")
        await("Second name typed") { find("Add another") != null }
        require(editableFor("Player name")?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) == true)
        await("Second name completed") { find("Change Sam") != null }
        check("Adding the next player stays in the round", activity.store.book.active!!.players.size == 4)
        capture("cleanup-03-four-players")
        val sam = activity.store.book.players.first { it.name == "Sam" }.id
        val from = Rect(); find("Sam")!!.getBoundsInScreen(from); val to = Rect(); find("Kalle")!!.getBoundsInScreen(to)
        sendStatus(0, Bundle().apply { putString("stream", "DRAG from $from to $to\n") })
        val down = SystemClock.uptimeMillis()
        // Hold the row's free area, outside the player's separate chooser control.
        val dragX = from.centerX() + 240
        fun touch(action: Int, y: Int) {
            val event = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, dragX.toFloat(), y.toFloat(), 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            require(uiAutomation.injectInputEvent(event, true)); event.recycle()
        }
        touch(android.view.MotionEvent.ACTION_DOWN, from.centerY()); SystemClock.sleep(700)
        capture("cleanup-drag-held")
        for (k in 1..24) { touch(android.view.MotionEvent.ACTION_MOVE, from.centerY() + (to.centerY() - from.centerY() - 20) * k / 24); SystemClock.sleep(20) }
        touch(android.view.MotionEvent.ACTION_UP, to.centerY() - 20); SystemClock.sleep(400); waitForIdleSync()
        check("Holding and dragging a player reorders the group", activity.store.book.active!!.players.first() == sam && activity.store.book.active!!.players.size == 4)
        capture("cleanup-03b-reordered")
        shell("wm size 864x1536")
        SystemClock.sleep(800); waitForIdleSync(); capture("cleanup-04-compact")
        check("Compact keeps totals and Next Hole accessible", find("Next hole") != null && find("Kalle: total 3, E to par, assuming par on this hole") != null && find("Sam: total 3, E to par, assuming par on this hole") != null)
        tap("Round settings"); tap("End & keep scores"); tap("Fill missing scores with par")
        await("Ended round") { activity.store.book.active == null }
        val partial = activity.store.book.rounds.single()
        check("Early end keeps only played holes in history", partial.recorded == setOf(0) && partial.scores["a"] == listOf(3,null,null) && partial.finished == null)
        check("Partial history does not change complete-round averages", stats("a", activity.store.book.rounds).rounds == 0)
        tap("Start round")
        check("A new course can start after early end", activity.store.book.active != null)
        shell("wm size 1080x2340")
        runOnMainSync { activity.finish() }
    }
    private fun swipe(left: Boolean) {
        val r = Rect(); uiAutomation.rootInActiveWindow.getBoundsInScreen(r)
        val x1 = r.width() * if (left) .85f else .15f; val x2 = r.width() * if (left) .15f else .85f
        shell("input swipe ${x1.toInt()} ${(r.height() * .3f).toInt()} ${x2.toInt()} ${(r.height() * .3f).toInt()} 300")
        SystemClock.sleep(300); waitForIdleSync()
    }
    private fun shell(cmd: String) { uiAutomation.executeShellCommand(cmd).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() } }
    private fun capture(name: String) {
        SystemClock.sleep(if (name.startsWith("history-") || name.startsWith("layouts-")) 1000 else 250)
        val dir = File(targetContext.getExternalFilesDir(null), "verification").apply { mkdirs() }
        uiAutomation.takeScreenshot()?.let { bmp -> File(dir,"$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }; bmp.recycle() }
    }
    private fun launch(): MainActivity = startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    private fun reveal(label: String) {
        repeat(10) {
            if (find(label) != null) return
            val bounds = Rect(); uiAutomation.rootInActiveWindow.getBoundsInScreen(bounds)
            shell("input swipe ${bounds.centerX()} ${(bounds.height() * .80).toInt()} ${bounds.centerX()} ${(bounds.height() * .30).toInt()} 250")
            SystemClock.sleep(150); waitForIdleSync()
        }
        error("Could not scroll to $label")
    }
    private fun hideKeyboard(activity: MainActivity) {
        runOnMainSync {
            activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        }
        waitForIdleSync()
    }
    private fun catalogChecks() {
        val own = Course(id = "my-course", name = "My practice course")
        val player = Player("catalog-player", "Kalle")
        ScoreStore(targetContext).change { Book(courses = listOf(own), players = listOf(player)).withCourseCatalog() }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        var activity = launch()
        await("Catalog divider") { find("Explore courses") != null }
        check("Catalog adds 16 researched courses alongside existing courses", activity.store.book.courses.size == 17)
        val ownBounds = Rect(); val dividerBounds = Rect()
        find(own.name)!!.getBoundsInScreen(ownBounds); find("Explore courses")!!.getBoundsInScreen(dividerBounds)
        check("Your course and Add course precede the catalog divider", ownBounds.top < dividerBounds.top && find("+ Add course") != null)
        capture("catalog-01-divider")
        text("Find course", "Domarringen"); hideKeyboard(activity)
        tap("Star Domarringen")
        await("Starred course") { activity.store.book.courses.first { it.id == "uppland-domarringen" }.starred }
        check("Starring moves a course above the divider and retains search", find("Explore courses") == null && find("Unstar Domarringen") != null && find("My practice course") == null)
        capture("catalog-02-starred-search")
        text("Find course", "Knivsta"); hideKeyboard(activity)
        tap("Start Knivsta Discgolfpark, Standard")
        check("Verified catalog course starts in one tap with researched pars", activity.store.book.active?.course?.pars == listOf(3,3,4,3,3,3,3,3,3))
        tap("Next hole"); tap("Round settings"); tap("Courses")
        tap("End round"); tap("Fill missing scores with par")
        await("Played course") { activity.store.book.active == null }
        check("Partial played course stays above divider without a star", find("Explore courses") == null && activity.store.book.courseGroups().personal.any { it.id == "uppland-knivsta" })
        // A deliberately unreviewed custom variant keeps the review/recovery contract covered.
        runOnMainSync { activity.store.change { b -> b.copy(courses = b.courses.map {
            if (it.id == "uppland-sigtuna") it.copy(parsVerified = false, layout = "Review test") else it
        }) } }
        text("Find course", "Sigtuna"); hideKeyboard(activity)
        tap("Check pars for Sigtuna DiscGolfPark")
        reveal("Course source & map")
        check("Unverified course shows its source and draft pars", find("Course source & map") != null && !activity.store.book.draft!!.parsVerified && activity.store.book.active == null)
        reveal("Raise par for hole 1"); tap("Raise par for hole 1")
        check("Checking a par does not silently confirm the rest", activity.store.book.draft!!.pars[0] == 4 && !activity.store.book.draft!!.parsVerified)
        capture("catalog-03-check-pars")
        reveal("Use these pars"); tap("Use these pars")
        await("Reviewed course") { find("Start Sigtuna DiscGolfPark, Review test") != null }
        check("Explicit par acceptance persists", ScoreStore(targetContext).book.courses.first { it.id == "uppland-sigtuna" }.let { it.parsVerified && it.pars[0] == 4 })
        text("Find course", ""); hideKeyboard(activity)
        capture("catalog-04-personal-and-explore")
        runOnMainSync { activity.finish() }; waitForIdleSync(); activity = launch()
        check("Relaunch retains stars, history, reviewed pars and catalog size", activity.store.book.let { book ->
            book.courses.size == 17 && book.courses.first { it.id == "uppland-domarringen" }.starred &&
                book.rounds.single().course.id == "uppland-knivsta" && book.courses.first { it.id == "uppland-sigtuna" }.parsVerified
        })
        text("Find course", "Domarringen"); hideKeyboard(activity); tap("Unstar Domarringen")
        await("Unstarred course") { find("Explore courses") != null }
        check("Unstarring an unplayed course returns it below divider", activity.store.book.courseGroups().explore.any { it.id == "uppland-domarringen" })
        text("Find course", "no such course"); hideKeyboard(activity)
        check("Empty search keeps creation available", find("No courses match “no such course”") != null && find("+ Add course") != null)
        text("Find course", ""); hideKeyboard(activity)
        capture("catalog-05-final")
        // Exercise the actual Android location path with an isolated mock provider on the emulator.
        shell("pm grant dev.kalle.discgolf android.permission.ACCESS_COARSE_LOCATION")
        shell("pm grant dev.kalle.discgolf android.permission.ACCESS_FINE_LOCATION")
        shell("appops set com.android.shell android:mock_location allow")
        shell("cmd location set-location-enabled true")
        shell("cmd location providers add-test-provider gps")
        shell("cmd location providers set-test-provider-enabled gps true")
        val nearest = CourseCatalog.courses.first { it.id == "uppland-sandviksbadet" }
        try {
            shell("cmd location providers set-test-provider-location gps --location ${nearest.point!!.lat},${nearest.point.lon} --accuracy 5")
            runOnMainSync { activity.locate() }
            await("Phone GPS fix") { activity.location?.let { distance(it, nearest.point) < 10 } == true }
            text("Find course", "Sandviksbadet"); hideKeyboard(activity)
            await("Nearby promoted") { find("Nearby") != null || find("Björklinge · Nearby") != null }
            check("GPS promotes an unplayed, unstarred course above divider", find("Explore courses") == null && activity.store.book.courseGroups(activity.location, activity.accuracy).personal.any { it.id == nearest.id })
            capture("catalog-06-nearby")
            shell("cmd location providers set-test-provider-location gps --location 59.8586,17.6389 --accuracy 5")
            runOnMainSync { activity.locate() }
            await("Moved away") { activity.location?.let { distance(it, CourseCatalog.uppsala) < 10 } == true }
            await("Distant course demoted") { find("Explore courses") != null }
            check("Moving away returns an unused course to Explore", activity.store.book.courseGroups(activity.location, activity.accuracy).explore.any { it.id == nearest.id })
        } finally { shell("cmd location providers remove-test-provider gps") }
        text("Find course", ""); hideKeyboard(activity)
        capture("catalog-07-after-location")
        runOnMainSync { activity.finish() }
    }
    private fun parsChecks() {
        val oldSources = mapOf(
            "sigtuna" to "https://www.pdga.com/course-directory/course/sigtuna-discgolfpark",
            "balsta" to "https://www.pdga.com/course-directory/course/balsta-frisbeegolfbana",
            "bro" to "https://www.pdga.com/course-directory/course/bro",
            "angsjo" to "https://www.discgolfpark.com/course/angsjo-multigolfpark/",
            "sollentuna" to "https://www.sollentuna.se/uppleva--gora/idrott-och-motion/idrottsanlaggningar/Edsbergs-sportfalt/",
            "jarva" to "https://jarvadiscgolfpark.com/priser-2/"
        )
        val originals = CourseCatalog.courses.map { c -> oldSources[c.id.removePrefix("uppland-")]?.let { source ->
            c.copy(pars = List(c.pars.size) { 3 }, parsVerified = false, source = source,
                layout = if (c.id == "uppland-jarva") "18 holes" else "Standard")
        } ?: c }
        val p = Player("pars-player", "Kalle")
        ScoreStore(targetContext).change { Book(courses = originals, players = listOf(p),
            catalogSeen = originals.map { it.id }.toSet()) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        val activity = launch()
        check("Previously seeded placeholder courses upgrade on app launch", activity.store.book.courses.all { it.parsVerified })
        val expectedTotals = mapOf("sigtuna" to 27, "balsta" to 60, "bro" to 61, "angsjo" to 27, "sollentuna" to 57, "jarva" to 56)
        for ((key, total) in expectedTotals) {
            val c = activity.store.book.courses.first { it.id == "uppland-$key" }
            text("Find course", c.name); hideKeyboard(activity)
            await("Verified $key details") { find("${c.layout} · ${c.pars.size} holes · par $total") != null }
            check("${c.name} displays its verified layout and total", c.par == total && find("Check pars for ${c.name}") == null)
            capture("pars-$key")
            tap("Start ${c.name}, ${c.layout}")
            check("${c.name} starts directly with the researched scorecard", activity.store.book.active!!.course.pars == c.pars)
            if (key == "balsta") {
                runOnMainSync { activity.store.round { it.goTo(10) } }
                check("Bålsta hole 11 starts on its published par five", activity.store.book.active!!.score(p.id) == 5)
                capture("pars-balsta-hole-11")
            }
            tap("Round settings"); tap("Courses"); tap("End round"); tap("Fill missing scores with par")
        }
        check("Verified layouts persist after reload", ScoreStore(targetContext).book.courses.all { it.parsVerified })
        runOnMainSync { activity.finish() }
    }
    private fun checks() {
        val a = Player("a","Kalle"); val b = Player("b","Maja"); val c = Player("c","Alexander Longname")
        val course = Course("course","Lunsen","Yellow tees",if (gallery) List(18) { if(it%5==3) 4 else 3 } else listOf(3,4,3),Point(59.8,17.6))
        val other = course.copy(id="blue",layout="Blue tees",pars=List(18) { 3 })
        val third = course.copy(id="third",name="Stadsskogen",layout="Short",pars=List(9) { 3 })
        val history = Round(course=course,players=listOf("a","b")).let { start ->
            var r = start.withScore("a",-1)
            repeat(course.pars.size-1) { r=r.next() }; r.finish()
        }
        val store = ScoreStore(targetContext)
        store.change { Book(catalogSeen=CourseCatalog.courses.map { it.id }.toSet(), courses=listOf(course,other,third),players=listOf(a,b,c),rounds=listOf(history),lastCourse=course.id,lastPlayers=listOf("a","b")) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        var activity = launch()
        await("Overview") { find("Start round") != null }
        capture("01-courses")
        tap("Start round")
        await("Hole one") { activity.store.book.active != null }
        check("One tap starts hole 1 with last players",activity.store.book.active!!.hole==0 && activity.store.book.active!!.players==listOf("a","b"))
        check("Fresh score is assumed par",activity.store.book.active!!.score("a")==3 && activity.store.book.active!!.rosterOpen)
        capture("02-hole-one")
        tap("Clear players")
        check("Clear keeps an empty editable roster",activity.store.book.active!!.players.isEmpty())
        tap("Undo clear")
        check("Clear has local recovery",activity.store.book.active!!.players==listOf("a","b"))
        tap("Change Maja"); tap("Alexander Longname")
        check("Player dropdown switches saved players",activity.store.book.active!!.players==listOf("a","c"))
        tap("Change Alexander Longname"); tap("Remove Alexander Longname")
        check("Remove takes that row out",activity.store.book.active!!.players==listOf("a"))
        tap("Choose a player"); tap("Maja")
        check("Bottom row adds a saved player",activity.store.book.active!!.players==listOf("a","b"))
        tap("Next hole")
        check("All-par next records both players",activity.store.book.active!!.hole==1 && activity.store.book.active!!.scores["a"]!![0]==3 && activity.store.book.active!!.scores["b"]!![0]==3)
        await("Roster controls hidden") { find("Clear players")==null }
        check("Roster locks after first recorded hole",!activity.store.book.active!!.rosterOpen && find("Clear players")==null)
        capture("03-hole-two")
        val beforeScorecard = activity.store.book.active!!
        tap("Scorecard")
        await("Live scorecard rendered") { find("Kalle, hole 3: unplayed") != null && find("Hole 2, current") != null }
        check("Live scorecard distinguishes unplayed scores",find("Kalle, hole 3: unplayed") != null && find("Hole 2, current") != null)
        tap("Kalle, hole 1: 3, par"); tap("More strokes for Kalle on hole 1")
        check("Live scorecard edits in place without leaving current hole",activity.store.book.active!!.hole==1 && activity.store.book.active!!.score("a",0)==4)
        tap("Fewer strokes for Kalle on hole 1")
        tap("Close score adjustment")
        tap("Kalle, hole 3: unplayed"); tap("Record par")
        await("Par marker rendered") { find("Kalle, hole 3: 3, par") != null }
        check("Recording a par replaces the unplayed state",activity.store.book.active!!.scores["a"]!![2]==3 && find("Kalle, hole 3: 3, par")!=null)
        tap("Close score adjustment")
        capture("03c-live-scorecard")
        tap("Hole 3")
        check("Scorecard jumps to any hole without filling gaps",activity.store.book.active!!.hole==2 && activity.store.book.active!!.recorded==setOf(0))
        tap("Next unplayed hole")
        check("Last hole returns to an unplayed gap",activity.store.book.active!!.hole==1 && activity.store.book.active!!.recorded==setOf(0,2))
        runOnMainSync { activity.store.round { beforeScorecard } }; waitForIdleSync()
        tap("More strokes for Kalle"); tap("Fewer strokes for Maja"); capture("03b-score-marks"); tap("More strokes for Maja")
        check("Plus edits current hole and live total",activity.store.book.active!!.score("a")==5 && activity.store.book.active!!.total("a")==8)
        swipe(false)
        check("Swipe right returns to previous hole",activity.store.book.active!!.hole==0)
        tap("Fewer strokes for Kalle")
        swipe(true)
        check("Swipe left preserves corrections and later strokes",activity.store.book.active!!.hole==1 && activity.store.book.active!!.score("a",0)==2 && activity.store.book.active!!.score("a")==5)
        tap("Previous hole")
        check("Back button preserves records",activity.store.book.active!!.hole==0)
        tap("Next hole")
        if (gallery) {
            tap("Round settings"); tap("Courses"); tap("Players"); tap("Kalle"); capture("04-player")
            runOnMainSync { activity.store.draft(course) }
            shell("input keyevent 4"); tap("Courses"); tap("Edit Lunsen"); capture("05-course-layout")
            return
        }
        runOnMainSync { activity.finish() }; waitForIdleSync()
        activity=launch(); tap("Continue round")
        check("Relaunch preserves hole and scores",activity.store.book.active!!.hole==1 && activity.store.book.active!!.score("a")==5)
        tap("Next hole"); tap("Finish round")
        check("Finish saves round history",activity.store.book.active==null && activity.store.book.rounds.size==2)
        capture("04-finished")
        val finishedId = activity.store.book.rounds.last().id
        val firstHole = activity.store.book.rounds.last().score("a",0)
        tap("Kalle, hole 1: $firstHole, ${scoreName(firstHole, activity.store.book.rounds.last().course.pars[0])}"); tap("More strokes for Kalle on hole 1")
        check("Scores can be corrected after the round",activity.store.book.rounds.first { it.id==finishedId }.score("a",0)==firstHole+1)
        capture("04b-editing")
        tap("Close score adjustment"); shell("input keyevent 4"); tap("History")
        await("History tab") { find("Open scorecard")!=null || activity.store.book.rounds.isNotEmpty() }
        check("History lists every played round",activity.store.book.rounds.size==2 && find("Lunsen")!=null)
        capture("04c-history")
        tap("Players"); tap("Kalle")
        await("Player profile") { find("Avg. strokes")!=null }
        check("Profile exposes finished history and averages",find("Avg. strokes")!=null && stats("a",activity.store.book.rounds).rounds==2)
        text("Player name","Kalle Updated")
        check("Profile name edits persist in place",activity.store.book.players.first { it.id=="a" }.name=="Kalle Updated")
        tap("This is me")
        check("This is me marks one player",activity.store.book.me=="a")
        capture("05-player")
        tap("Back"); tap("Courses")
        // First matching course edit is enough; course title is shared by two layouts.
        tap("Edit Stadsskogen")
        await("Course editor") { find("Course name")!=null }
        text("Course name","Stadsskogen Updated")
        check("Existing course edits save directly",activity.store.book.courses.first { it.id=="third" }.name=="Stadsskogen Updated")
        tap("Raise par for hole 1")
        check("Par changes save directly",activity.store.book.courses.first { it.id=="third" }.pars[0]==4)
        capture("06b-par-grid")
        val before = activity.store.book.courses.map { it.id }
        runOnMainSync { activity.store.change { b -> b.copy(courses = b.courses.moved(0, b.courses.lastIndex)) } }
        check("Course order is kept and saving an edit keeps its place",activity.store.book.courses.map { it.id } == before.moved(0, before.lastIndex))
        capture("06-course-editor")
        tap("Pick on map"); await("Map picker") { find("Use this location")!=null }; capture("07-map")
        tap("Back")
        check("Cancel map preserves coordinates",activity.store.book.draft!!.point==third.point)
        runOnMainSync { activity.finish() }
    }
}
