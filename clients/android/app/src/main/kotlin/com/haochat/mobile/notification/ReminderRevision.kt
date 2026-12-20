package com.haochat.mobile.notification

/** Keep network calls outside the lock. Only local delivery and withdrawal share it. */
internal class ReminderRevision {
    private var revision = 0L

    @Synchronized fun snapshot() = revision

    @Synchronized fun publish(expected: Long, block: () -> Unit): Boolean {
        if (revision != expected) return false
        revision++
        block()
        return true
    }

    @Synchronized fun invalidate(block: () -> Unit) {
        revision++
        block()
    }

    @Synchronized fun <T> locked(block: () -> T): T = block()
}

internal fun reminderIds(known: Set<String>, id: String?): Set<String> =
    if (id == null) known else setOf(id)
