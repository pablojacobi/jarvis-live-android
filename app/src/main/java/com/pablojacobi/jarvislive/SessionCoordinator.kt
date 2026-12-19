package com.pablojacobi.jarvislive

/**
 * Serialises the wake-word session lifecycle so a session that is finishing
 * can never tear down a newer one, and so a restart can install a new session
 * while an old audio thread is still releasing its own objects.
 *
 * All transitions happen under one lock; callers do the slow teardown outside
 * it and then consult [isQuiescent] before stopping the foreground service.
 */
class SessionCoordinator<T> {
    private val lock = Any()
    private var current: T? = null

    @Volatile var isRunning: Boolean = false
        private set

    fun current(): T? = synchronized(lock) { current }

    /** Installs [session] only when no other session owns the slot. */
    fun tryInstall(session: T): Boolean = synchronized(lock) {
        if (current != null) return false
        current = session
        isRunning = true
        true
    }

    /**
     * Detaches [session] if it is still the active one and reports whether it
     * was. Returns false when a newer session has already replaced it.
     */
    fun detach(session: T): Boolean = synchronized(lock) {
        if (current !== session) return false
        current = null
        isRunning = false
        true
    }

    /** Detaches and returns the active session, if any. */
    fun stop(): T? = synchronized(lock) {
        val active = current
        current = null
        isRunning = false
        active
    }

    /** True only when no session is active and none is running. */
    fun isQuiescent(): Boolean = synchronized(lock) {
        current == null && !isRunning
    }

    /**
     * Runs [action] only while no session is active, atomically with session
     * installation: a teardown either happens before a new session can install
     * or is skipped because one already did.
     */
    fun runIfQuiescent(action: () -> Unit): Boolean = synchronized(lock) {
        if (current != null || isRunning) return false
        action()
        true
    }
}
