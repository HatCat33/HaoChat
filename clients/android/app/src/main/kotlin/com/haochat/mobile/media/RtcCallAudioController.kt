package com.haochat.mobile.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.os.Build

class RtcCallAudioController(context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    fun activate(speaker: Boolean): Boolean {
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        run { audio.isSpeakerphoneOn = speaker }
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setOnAudioFocusChangeListener { }
            .build()
        focusRequest = request
        if (audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return true
        release()
        return false
    }

    fun routeSpeaker(enabled: Boolean) {
        @Suppress("DEPRECATION")
        run { audio.isSpeakerphoneOn = enabled }
    }

    fun availableRoutes(): Set<RtcAudioRoute> = buildSet {
        add(RtcAudioRoute.EARPIECE)
        add(RtcAudioRoute.SPEAKER)
        val devices = communicationDevices()
        if (devices.any { it.type in wiredTypes }) add(RtcAudioRoute.WIRED)
        if (devices.any { it.type in bluetoothTypes() }) add(RtcAudioRoute.BLUETOOTH)
    }

    fun route(route: RtcAudioRoute): Boolean {
        if (Build.VERSION.SDK_INT >= 31) {
            val expectedTypes = when (route) {
                RtcAudioRoute.EARPIECE -> setOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
                RtcAudioRoute.SPEAKER -> setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                RtcAudioRoute.WIRED -> wiredTypes
                RtcAudioRoute.BLUETOOTH -> bluetoothTypes()
            }
            val target = communicationDevices().firstOrNull { it.type in expectedTypes }
                ?: return false
            return audio.setCommunicationDevice(target)
        }
        return when (route) {
            RtcAudioRoute.SPEAKER -> { routeSpeaker(true); true }
            RtcAudioRoute.EARPIECE -> { routeSpeaker(false); true }
            RtcAudioRoute.WIRED -> availableRoutes().contains(route)
            RtcAudioRoute.BLUETOOTH -> false
        }
    }

    fun release() {
        focusRequest?.let(audio::abandonAudioFocusRequest)
        focusRequest = null
        if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
        @Suppress("DEPRECATION")
        run { audio.isSpeakerphoneOn = false }
        audio.mode = AudioManager.MODE_NORMAL
    }

    private fun communicationDevices(): List<AudioDeviceInfo> = runCatching {
        if (Build.VERSION.SDK_INT >= 31) audio.availableCommunicationDevices
        else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }.getOrElse { emptyList() }

    private fun bluetoothTypes(): Set<Int> = buildSet {
        add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        if (Build.VERSION.SDK_INT >= 31) add(AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    private companion object {
        val wiredTypes = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)
    }
}
