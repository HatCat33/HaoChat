package com.haochat.mobile.media

/** Supplier-neutral media boundary. Implementations must be separately licensed and security reviewed. */
interface RtcMediaEngine {
    val engineName: String
    fun availability(): RtcMediaAvailability
    fun prepare(session: RtcMediaSessionConfig): RtcMediaResult
    fun start(): RtcMediaResult
    /** Positive only after a media path for this exact call is established, never from signaling alone. */
    fun connected(callId: String): Boolean = false
    fun setMicrophoneEnabled(enabled: Boolean): RtcMediaResult
    fun setCameraEnabled(enabled: Boolean): RtcMediaResult
    fun switchCamera(): RtcMediaResult
    fun setAudioRoute(route: RtcAudioRoute): RtcMediaResult
    fun onNetworkChanged(network: RtcNetworkType): RtcMediaResult
    fun sampleQuality(): RtcQualitySnapshot
    fun stop(reason: String)
}

enum class RtcMediaMode { AUDIO, VIDEO }
enum class RtcAudioRoute { EARPIECE, SPEAKER, WIRED, BLUETOOTH }
enum class RtcNetworkType { WIFI, CELLULAR, ETHERNET, VPN, OFFLINE, UNKNOWN }
enum class RtcQualityLevel { GOOD, FAIR, POOR, CRITICAL, UNKNOWN }

internal fun mediaBlocker(mode: RtcMediaMode, available: Boolean, microphone: Boolean, camera: Boolean,
    network: RtcNetworkType): String? = when {
    !available -> "当前版本尚未接入媒体服务，暂时无法通话"
    !microphone -> "通话需要麦克风权限"
    mode == RtcMediaMode.VIDEO && !camera -> "视频通话需要摄像头权限"
    network == RtcNetworkType.OFFLINE -> "网络不可用，请联网后重试"
    else -> null
}

data class RtcMediaAvailability(val available: Boolean, val reason: String? = null)
class RtcMediaSessionConfig(
    val callId: String,
    val mode: RtcMediaMode,
    val connectionReference: String,
    val iceServers: List<com.haochat.mobile.model.RtcIceServer> = emptyList(),
    val expiresAt: java.time.Instant? = null,
)
data class RtcMediaResult(val success: Boolean, val failureCode: String? = null, val message: String? = null)
data class RtcQualitySnapshot(
    val networkType: RtcNetworkType = RtcNetworkType.UNKNOWN,
    val level: RtcQualityLevel = RtcQualityLevel.UNKNOWN,
    val rttMs: Int? = null,
    val jitterMs: Int? = null,
    val packetLossPercent: Double? = null,
    val bitrateKbps: Int? = null,
    val frameRate: Int? = null,
    val degradationReason: String? = null,
    val failureCode: String? = null,
)

class DisabledRtcMediaEngine : RtcMediaEngine {
    override val engineName = "disabled"
    private fun unavailable() = RtcMediaResult(false, "RTC_MEDIA_ENGINE_UNAVAILABLE",
        "未配置经许可证和安全审查的媒体引擎")
    override fun availability() = RtcMediaAvailability(false, "媒体引擎未配置")
    override fun prepare(session: RtcMediaSessionConfig) = unavailable()
    override fun start() = unavailable()
    override fun setMicrophoneEnabled(enabled: Boolean) = unavailable()
    override fun setCameraEnabled(enabled: Boolean) = unavailable()
    override fun switchCamera() = unavailable()
    override fun setAudioRoute(route: RtcAudioRoute) = unavailable()
    override fun onNetworkChanged(network: RtcNetworkType) = unavailable()
    override fun sampleQuality() = RtcQualitySnapshot(failureCode = "RTC_MEDIA_ENGINE_UNAVAILABLE")
    override fun stop(reason: String) = Unit
}

data class RtcDegradationDecision(val disableVideo: Boolean, val message: String?)

fun decideRtcDegradation(mode: RtcMediaMode, level: RtcQualityLevel, audioFirst: Boolean): RtcDegradationDecision =
    if (mode == RtcMediaMode.VIDEO && audioFirst && level in setOf(RtcQualityLevel.POOR, RtcQualityLevel.CRITICAL))
        RtcDegradationDecision(true, "网络较弱，已优先保障语音")
    else RtcDegradationDecision(false, null)
