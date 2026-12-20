package com.haochat.mobile.media

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class PlaybackPosition(val millis: Int, val duration: Int) {
    val fraction get() = if (duration > 0) (millis.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val seconds get() = millis.coerceIn(0, duration.coerceAtLeast(0)) / 1000
}

internal data class VoiceProgress(
    val loading: String? = null,
    val playing: String? = null,
    val position: PlaybackPosition? = null,
)

/** Main dispatcher owns all player callbacks and lifecycle changes. */
internal class VoicePlayback(
    private val scope: CoroutineScope,
    private val stopPlayer: () -> Unit,
    private val position: () -> PlaybackPosition?,
    private val play: (File, () -> Unit, () -> Unit, (Throwable) -> Unit) -> Unit,
    private val publish: (VoiceProgress) -> Unit,
) {
    private var generation = 0L
    private var load: Job? = null
    private var progress: Job? = null
    private var owner: String? = null

    fun stop() {
        generation++
        owner = null
        load?.cancel()
        progress?.cancel()
        load = null
        progress = null
        stopPlayer()
        publish(VoiceProgress())
    }

    fun toggle(
        id: String, valid: () -> Boolean, resolve: suspend () -> File, started: () -> Unit,
        failed: (Throwable, File?) -> Unit,
    ) {
        if (owner == id) return stop()
        if (!valid()) return
        stop()
        val ticket = generation
        owner = id
        fun active(): Boolean {
            if (generation != ticket) return false
            if (valid()) return true
            stop()
            return false
        }
        fun fail(error: Throwable, file: File?) {
            if (!active()) return
            stop()
            failed(error, file)
        }
        publish(VoiceProgress(loading = id))
        load = scope.launch {
            try {
                val file = resolve()
                if (!active()) return@launch
                play(file, prepared@{
                    if (!active()) return@prepared
                    publish(VoiceProgress(playing = id, position = position()))
                    started()
                    if (active()) progress = scope.launch {
                        while (active()) {
                            delay(500)
                            if (active()) publish(VoiceProgress(playing = id, position = position()))
                        }
                    }
                }, { if (active()) stop() }, { error -> fail(error, file) })
            } catch (cancel: CancellationException) {
                if (ticket == generation) stop()
                throw cancel
            } catch (failure: Exception) {
                fail(failure, null)
            }
        }
    }
}
