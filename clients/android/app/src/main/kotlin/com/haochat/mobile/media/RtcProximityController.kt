package com.haochat.mobile.media

import android.content.Context
import android.os.PowerManager

/** Keeps the display off only for a real connected earpiece call; never used before media connection. */
class RtcProximityController(context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val lock = if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
        power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "HaoChat:RtcProximity")
    } else null

    fun update(enabled: Boolean) {
        val active = lock ?: return
        if (enabled && !active.isHeld) active.acquire(60 * 60 * 1000L)
        if (!enabled && active.isHeld) active.release()
    }

    fun release() {
        lock?.takeIf(PowerManager.WakeLock::isHeld)?.release()
    }
}
