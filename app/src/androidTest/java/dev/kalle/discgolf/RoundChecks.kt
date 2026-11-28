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

/** Uses the real rendered Compose app and isolated emulator data. No production demo records. */
class RoundChecks : Instrumentation() {
    private var passed = 0
    private var gallery = false
    override fun onCreate(arguments: Bundle?) { gallery = arguments?.getString("gallery") == "true"; super.onCreate(arguments); start() }
    override fun onStart() {
        try { checks(); finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "\n$passed native checks passed.\n") }) }
        catch (e: Throwable) { capture("failure"); finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream", "\nFAILED after $passed: ${e.stackTraceToString()}\n") }) }
    }
    private fun check(label: String, value: Boolean) { require(value) { label }; passed++; sendStatus(0, Bundle().apply { putString("stream", "PASS $label\n") }) }
    private fun await(label: String, predicate: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 12000
        while (SystemClock.uptimeMillis() < until) { if (predicate()) return; SystemClock.sleep(100) }
        error("Timed out: $label")
    }
    private fun find(text: String): AccessibilityNodeInfo? {
        fun walk(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == text || node.contentDescription?.toString() == text) return node
            for (i in 0 until node.childCount) walk(node.getChild(i))?.let { return it }
            return null
        }
        return walk(uiAutomation.rootInActiveWindow)
    }
    private fun tap(text: String) {
        await(text) { find(text) != null }
        var node = find(text)
        while (node != null && !node.isClickable) node = node.parent
        require(node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) { "Cannot click $text" }
        waitForIdleSync(); runCatching { uiAutomation.waitForIdle(400,3000) }
    }
    private fun text(label: String, value: String) {
        await(label) { find(label) != null }
        var node = find(label)
        if (node?.isEditable != true) {
            fun editable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                if (n?.isEditable == true) return n
                if (n != null) for (i in 0 until n.childCount) editable(n.getChild(i))?.let { return it }
                return null
            }
            node = editable(node)
        }
        require(node?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }) == true)
        waitForIdleSync()
    }
    private fun swipe(left: Boolean) {
        val r = Rect(); uiAutomation.rootInActiveWindow.getBoundsInScreen(r)
        val x1 = r.width() * if (left) .85f else .15f; val x2 = r.width() * if (left) .15f else .85f
        shell("input swipe ${x1.toInt()} ${(r.height() * .3f).toInt()} ${x2.toInt()} ${(r.height() * .3f).toInt()} 300")
        SystemClock.sleep(300); waitForIdleSync()
    }
    private fun shell(cmd: String) { uiAutomation.executeShellCommand(cmd).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() } }
    private fun capture(name: String) {
        SystemClock.sleep(250)
        val dir = File(targetContext.getExternalFilesDir(null), "verification").apply { mkdirs() }
        uiAutomation.takeScreenshot()?.let { bmp -> File(dir,"$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }; bmp.recycle() }
    }
    private fun launch(): MainActivity = startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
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
        store.change { Book(courses=listOf(course,other,third),players=listOf(a,b,c),rounds=listOf(history),lastCourse=course.id,lastPlayers=listOf("a","b")) }
        targetContext.getSharedPreferences("preferences",0).edit().putBoolean("asked-location",true).commit()
        var activity = launch()
        await("Overview") { find("Tap to start") != null }
        capture("01-courses")
        tap("Tap to start")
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
        tap("Change Alexander Longname"); tap("No player")
        check("No player removes that row",activity.store.book.active!!.players==listOf("a"))
        tap("Choose a player"); tap("Maja")
        check("Bottom row adds a saved player",activity.store.book.active!!.players==listOf("a","b"))
        tap("Next Hole")
        check("All-par next records both players",activity.store.book.active!!.hole==1 && activity.store.book.active!!.scores["a"]!![0]==3 && activity.store.book.active!!.scores["b"]!![0]==3)
        await("Roster controls hidden") { find("Clear players")==null }
        check("Roster locks after first recorded hole",!activity.store.book.active!!.rosterOpen && find("Clear players")==null)
        capture("03-hole-two")
        tap("More strokes for Kalle")
        check("Plus edits current hole and live total",activity.store.book.active!!.score("a")==5 && activity.store.book.active!!.total("a")==8)
        swipe(false)
        check("Swipe right returns to previous hole",activity.store.book.active!!.hole==0)
        tap("Fewer strokes for Kalle")
        swipe(true)
        check("Swipe left preserves corrections and later strokes",activity.store.book.active!!.hole==1 && activity.store.book.active!!.score("a",0)==2 && activity.store.book.active!!.score("a")==5)
        tap("Previous hole")
        check("Back button preserves records",activity.store.book.active!!.hole==0)
        tap("Next Hole")
        if (gallery) {
            tap("Round settings"); tap("Courses"); tap("Players"); tap("Kalle"); capture("04-player")
            runOnMainSync { activity.store.draft(course) }
            shell("input keyevent 4"); tap("Courses"); tap("Edit Lunsen"); capture("05-course-layout")
            return
        }
        runOnMainSync { activity.finish() }; waitForIdleSync()
        activity=launch(); tap("Continue round")
        check("Relaunch preserves hole and scores",activity.store.book.active!!.hole==1 && activity.store.book.active!!.score("a")==5)
        tap("Next Hole"); tap("Finish round")
        check("Finish saves round history",activity.store.book.active==null && activity.store.book.rounds.size==2)
        capture("04-finished")
        shell("input keyevent 4"); tap("Players"); tap("Kalle")
        await("Player profile") { find("Avg. strokes")!=null }
        check("Profile exposes finished history and averages",find("Avg. strokes")!=null && stats("a",activity.store.book.rounds).rounds==2)
        text("Player name","Kalle Updated")
        check("Profile name edits persist in place",activity.store.book.players.first { it.id=="a" }.name=="Kalle Updated")
        capture("05-player")
        shell("input keyevent 4"); tap("Courses")
        // First matching course edit is enough; course title is shared by two layouts.
        tap("Edit Stadsskogen")
        await("Course editor") { find("Course name")!=null }
        text("Course name","Stadsskogen Updated")
        check("Existing course edits save directly",activity.store.book.courses.first { it.id=="third" }.name=="Stadsskogen Updated")
        tap("Raise par for hole 1")
        check("Par changes save directly",activity.store.book.courses.first { it.id=="third" }.pars[0]==4)
        capture("06-course-editor")
        tap("Pick on map"); await("Map picker") { find("Use this location")!=null }; capture("07-map")
        tap("Back")
        check("Cancel map preserves coordinates",activity.store.book.draft!!.point==third.point)
        runOnMainSync { activity.finish() }
    }
}
