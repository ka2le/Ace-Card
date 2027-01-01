package dev.kalle.discgolf

import org.junit.Assert.*
import org.junit.Test

class CourseLocationRequestsTest {
    private var optedIn = false
    private var starts = 0
    private var active = false
    private val fixes = mutableListOf<Point>()
    private val requests = CourseLocationRequests({ optedIn }, { starts++; active = true }, { active = false })

    @Test fun automaticFixesRequireOptInAndAResumedConsumer() {
        requests.resume(automatic = true)
        assertEquals(0, starts)
        requests.pause()
        optedIn = true
        requests.resume(automatic = true)
        assertTrue(active)
        requests.pause()
        requests.leave()
        assertFalse(active)
        requests.refresh()
        requests.permissionReturned()
        assertEquals(1, starts)

        requests.resume(automatic = false) // An editor with an existing pin
        assertFalse(active)
        requests.pause()
        requests.leave()
        requests.resume(automatic = true)
        assertEquals(2, starts)
    }

    @Test fun permissionReturnStartsOnceOnEitherSideOfResume() {
        requests.resume(automatic = true)
        optedIn = true
        requests.requestingPermission()
        requests.pause()
        requests.permissionReturned()
        assertFalse(active)
        requests.resume(automatic = true)
        assertEquals(1, starts)
        requests.requestingPermission()
        requests.pause()
        requests.resume(automatic = true)
        assertFalse(active)
        requests.permissionReturned()
        requests.permissionReturned()
        assertEquals(2, starts)
    }

    @Test fun editorTargetSurvivesSettingsAndRetryUntilDeliveredOnce() {
        requests.resume(automatic = false)
        requests.result = { fixes.add(it) }
        requests.requestingPermission()
        requests.pause()
        requests.permissionReturned()
        requests.resume(automatic = false)
        assertEquals(1, starts)
        requests.pause()
        requests.resume(automatic = false)
        requests.refresh()
        assertEquals(3, starts)
        requests.deliver(Point(45.0, 10.0))
        requests.deliver(Point(44.0, 10.0))
        assertEquals(listOf(Point(45.0, 10.0)), fixes)
        assertNull(requests.result)
        requests.pause()
        requests.resume(automatic = false)
        assertEquals(3, starts)
    }

    @Test fun leavingCancelsPendingPermissionAndPreventsOldDraftEdits() {
        requests.resume(automatic = false)
        requests.result = { fixes.add(it) }
        requests.requestingPermission()
        requests.pause()
        requests.leave()
        requests.resume(automatic = false)
        requests.permissionReturned()
        requests.deliver(Point(45.0, 10.0))
        assertEquals(0, starts)
        assertTrue(fixes.isEmpty())
    }
}
