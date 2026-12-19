package com.pablojacobi.jarvislive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCoordinatorTest {
    /**
     * Reproduces the old "stale current flag" race: the dying session detaches
     * and starts its slow teardown, the user restarts, and only afterwards does
     * the old teardown decide whether to stop the foreground service. With the
     * old code the stale flag was true and it killed the fresh session; here the
     * quiescence check is false so the teardown stays out of the way.
     */
    @Test
    fun `a finishing session cannot tear down the session that replaced it`() {
        val coordinator = SessionCoordinator<String>()
        val old = "old"
        val fresh = "new"

        assertTrue(coordinator.tryInstall(old))
        assertTrue(coordinator.detach(old))

        // Restart during the old session's slow teardown.
        assertTrue(coordinator.tryInstall(fresh))
        assertFalse(coordinator.isQuiescent())
        assertTrue(coordinator.isRunning)

        // A stale finish for the old session must not touch the new one.
        assertFalse(coordinator.detach(old))
        assertEquals(fresh, coordinator.current())
        assertTrue(coordinator.isRunning)
    }

    /**
     * Reproduces the zombie-foreground race: stop() used to leave the session
     * attached when the audio thread did not join within its timeout, so the
     * next start returned early and the service stayed in the foreground with
     * no audio thread. Detaching up front lets the restart install cleanly even
     * before the old worker has finished.
     */
    @Test
    fun `stop detaches before the audio thread joins so a restart always installs`() {
        val coordinator = SessionCoordinator<String>()
        val old = "old"
        val fresh = "new"

        assertTrue(coordinator.tryInstall(old))
        assertEquals(old, coordinator.stop())
        assertNull(coordinator.current())
        assertFalse(coordinator.isRunning)

        // The old worker is still alive but the slot is free.
        assertTrue(coordinator.tryInstall(fresh))
        assertEquals(fresh, coordinator.current())
        assertTrue(coordinator.isRunning)

        // The old worker finishing later cannot affect the new session.
        assertFalse(coordinator.detach(old))
        assertTrue(coordinator.isRunning)
    }

    @Test
    fun `teardown action is skipped once a new session is installed`() {
        val coordinator = SessionCoordinator<String>()
        assertTrue(coordinator.tryInstall("old"))
        assertTrue(coordinator.detach("old"))
        assertTrue(coordinator.tryInstall("new"))

        var ran = false
        assertFalse(coordinator.runIfQuiescent { ran = true })
        assertFalse(ran)
    }

    @Test
    fun `teardown action runs when no session is active`() {
        val coordinator = SessionCoordinator<String>()
        var ran = false
        assertTrue(coordinator.runIfQuiescent { ran = true })
        assertTrue(ran)
    }

    @Test
    fun `a normal teardown leaves the coordinator quiescent`() {
        val coordinator = SessionCoordinator<String>()
        assertTrue(coordinator.tryInstall("only"))
        assertTrue(coordinator.detach("only"))
        assertTrue(coordinator.isQuiescent())
        assertNull(coordinator.current())
    }
}
