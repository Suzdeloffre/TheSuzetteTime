package com.example.thesuzettetime.ui

/** Decision for the journal radio auto-start when the letter is opened (A-153). Pure, so it is testable on the JVM. */
object LetterAutoStart {
    /**
     * True when the journal radio must be started now: radio enabled, not already requested for this opening (rotation, seal touch), and the player has
     * nothing queued (a paused or playing radio is never restarted by force).
     */
    fun shouldStart(radioEnabled: Boolean, alreadyRequested: Boolean, queuedItems: Int, playing: Boolean): Boolean =
        radioEnabled && !alreadyRequested && queuedItems == 0 && !playing

    /** Items that still count as a radio in progress: a finished playlist counts as empty (the service does not stop at the end
     *  and the loaded queue must not block a new opening of the letter). */
    fun activeItems(count: Int, ended: Boolean): Int = if (ended) 0 else count
}
