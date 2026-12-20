package com.haochat.mobile.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.util.UUID

data class VoiceRecordingResult(val file: File, val durationMillis: Long) {
    val durationSeconds: Int = ((durationMillis + 999L) / 1000L).toInt().coerceIn(1, 60)
}

class VoiceMessageMediaController(context: Context, serverSuffix: String = "") {
    private val applicationContext = context.applicationContext
    private val draftDirectory = File(applicationContext.filesDir, "voice-drafts$serverSuffix")
    private val messageCacheDirectory = File(applicationContext.cacheDir, "voice-messages$serverSuffix")
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartedAt: Long = 0L
    private var player: MediaPlayer? = null

    fun startRecording() {
        cancelRecording()
        draftDirectory.mkdirs()
        val file = File(draftDirectory, "voice-${UUID.randomUUID()}.m4a")
        val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(applicationContext)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            created.setAudioSource(MediaRecorder.AudioSource.MIC)
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            created.setAudioEncodingBitRate(64_000)
            created.setAudioSamplingRate(44_100)
            created.setOutputFile(file.absolutePath)
            created.prepare()
            created.start()
            recorder = created
            recordingFile = file
            recordingStartedAt = SystemClock.elapsedRealtime()
        } catch (failure: Exception) {
            runCatching { created.release() }
            file.delete()
            throw failure
        }
    }

    fun stopRecording(): VoiceRecordingResult {
        val active = recorder ?: error("当前没有正在进行的录音")
        val file = recordingFile ?: error("录音文件不可用")
        val duration = (SystemClock.elapsedRealtime() - recordingStartedAt).coerceAtLeast(0L)
        recorder = null
        recordingFile = null
        recordingStartedAt = 0L
        try {
            active.stop()
        } catch (failure: RuntimeException) {
            file.delete()
            throw IllegalStateException("录音时间过短或录音器被系统中断", failure)
        } finally {
            active.release()
        }
        if (!file.isFile || file.length() <= 0L) {
            file.delete()
            error("录音文件为空")
        }
        return VoiceRecordingResult(file, duration)
    }

    fun cancelRecording() {
        val active = recorder
        recorder = null
        recordingStartedAt = 0L
        runCatching { active?.stop() }
        runCatching { active?.release() }
        recordingFile?.delete()
        recordingFile = null
    }

    fun cacheFile(messageId: String): File {
        messageCacheDirectory.mkdirs()
        val safeId = messageId.replace(Regex("[^A-Za-z0-9-]"), "_")
        return File(messageCacheDirectory, "$safeId.m4a")
    }

    fun temporaryCacheFile(messageId: String): File =
        File(cacheFile(messageId).absolutePath + ".${java.util.UUID.randomUUID()}.part")

    fun playbackPosition(): PlaybackPosition? {
        val active = player ?: return null
        return runCatching {
            val duration = active.duration
            if (duration <= 0) null else PlaybackPosition(active.currentPosition.coerceIn(0, duration), duration)
        }.getOrNull()
    }

    fun stopPlayback() {
        val active = player
        player = null
        runCatching { active?.stop() }
        runCatching { active?.reset() }
        runCatching { active?.release() }
    }

    fun play(file: File, onStarted: () -> Unit, onCompleted: () -> Unit, onFailure: (Throwable) -> Unit) {
        stopPlayback()
        val created = MediaPlayer()
        player = created
        try {
            created.setDataSource(file.absolutePath)
            created.setOnCompletionListener {
                if (player !== created) return@setOnCompletionListener
                stopPlayback()
                onCompleted()
            }
            created.setOnErrorListener { _, _, _ ->
                if (player !== created) return@setOnErrorListener true
                stopPlayback()
                onFailure(IllegalStateException("音频损坏或播放器无法解码"))
                true
            }
            created.setOnPreparedListener {
                if (player !== created) return@setOnPreparedListener
                try {
                    created.start()
                    file.setLastModified(System.currentTimeMillis())
                    onStarted()
                } catch (failure: IllegalStateException) {
                    stopPlayback()
                    onFailure(failure)
                }
            }
            created.prepareAsync()
        } catch (failure: Exception) {
            stopPlayback()
            onFailure(failure)
        }
    }

    fun cleanupCache(maxAgeMillis: Long = 24L * 60L * 60L * 1000L, maxBytes: Long = 50L * 1024L * 1024L) {
        messageCacheDirectory.mkdirs()
        val now = System.currentTimeMillis()
        val files = messageCacheDirectory.listFiles().orEmpty().filter(File::isFile)
        val evicted = voiceCacheEvictionOrder(
            files.map { VoiceCacheEntry(it.name, it.length(), it.lastModified()) },
            now,
            maxAgeMillis,
            maxBytes,
        ).toSet()
        files.filter { it.name in evicted }.forEach(File::delete)
    }

    fun cleanupStaleDrafts(maxAgeMillis: Long = 24L * 60L * 60L * 1000L) {
        draftDirectory.mkdirs()
        val staleNames = staleVoiceDraftNames(
            draftDirectory.listFiles().orEmpty().filter(File::isFile).map {
                VoiceDraftEntry(it.name, it.lastModified())
            },
            System.currentTimeMillis(),
            maxAgeMillis,
        ).toSet()
        draftDirectory.listFiles().orEmpty().filter { it.name in staleNames }.forEach(File::delete)
    }

    fun release() {
        cancelRecording()
        stopPlayback()
    }
}

internal data class VoiceCacheEntry(val name: String, val sizeBytes: Long, val lastModified: Long)
internal data class VoiceDraftEntry(val name: String, val lastModified: Long)

internal fun staleVoiceDraftNames(
    entries: List<VoiceDraftEntry>,
    now: Long,
    maxAgeMillis: Long,
): List<String> = entries.filter { now - it.lastModified > maxAgeMillis }.map(VoiceDraftEntry::name)

internal fun voiceCacheEvictionOrder(
    entries: List<VoiceCacheEntry>,
    now: Long,
    maxAgeMillis: Long,
    maxBytes: Long,
): List<String> {
    val evicted = entries.filter { it.name.endsWith(".part") || now - it.lastModified > maxAgeMillis }
        .mapTo(linkedSetOf(), VoiceCacheEntry::name)
    var retainedBytes = entries.filterNot { it.name in evicted }.sumOf(VoiceCacheEntry::sizeBytes)
    if (retainedBytes > maxBytes) {
        entries.filterNot { it.name in evicted }.sortedBy(VoiceCacheEntry::lastModified).forEach {
            if (retainedBytes > maxBytes) {
                evicted += it.name
                retainedBytes -= it.sizeBytes
            }
        }
    }
    return evicted.toList()
}
