package com.example.thesuzettetime.ui

/** Decision for the journal radio auto-start when the letter is opened (A-153). Pure, so it is testable on the JVM. */
object LetterAutoStart {
    /**
     * True when the journal radio must be started now: normal mode (the wake sequence runs its own radio),
     * radio enabled, not already requested for this opening (rotation, seal touch), and the player has
     * nothing queued (a paused or playing radio is never restarted by force).
     */
    fun shouldStart(wake: Boolean, radioEnabled: Boolean, alreadyRequested: Boolean, queuedItems: Int, playing: Boolean): Boolean =
        !wake && radioEnabled && !alreadyRequested && queuedItems == 0 && !playing

    /** Items that still count as a radio in progress: a finished playlist counts as empty (the wake radio of 7 a.m.
     *  stays loaded, the service does not stop at the end, and must not block the 10 a.m. journal). */
    fun activeItems(count: Int, ended: Boolean): Int = if (ended) 0 else count
}
