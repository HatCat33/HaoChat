package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage

internal data class VoiceMessagePresentation(
    val durationLabel: String,
    val statusLabel: String?,
    val actionLabel: String,
    val contentDescription: String,
)

internal fun voiceDurationLabel(seconds: Int?): String {
    val bounded = (seconds ?: 0).coerceIn(0, 60)
    return "${bounded}秒"
}

internal fun voiceMessagePresentation(
    message: ChatMessage,
    mine: Boolean,
    playing: Boolean,
    loading: Boolean = false,
    position: com.haochat.mobile.media.PlaybackPosition? = null,
): VoiceMessagePresentation {
    val duration = when {
        loading -> "加载中…"
        playing && position != null -> "${position.seconds}秒 / ${voiceDurationLabel(message.voiceDurationSeconds)}"
        else -> voiceDurationLabel(message.voiceDurationSeconds)
    }
    val status = if (!mine && !message.heardByMe) "未听" else null
    val action = if (loading) "取消加载" else if (playing) "停止播放" else "播放语音"
    return VoiceMessagePresentation(
        durationLabel = duration,
        statusLabel = status,
        actionLabel = action,
        contentDescription = buildString {
            append(if (mine) "我发送的语音" else "收到的语音")
            append("，").append(duration)
            status?.let { append("，").append(it) }
            append("，").append(action)
        },
    )
}

internal fun voicePermissionFeedback(granted: Boolean, canAskAgain: Boolean): String? = when {
    granted -> null
    canAskAgain -> "需要麦克风权限才能录制语音"
    else -> "麦克风权限已被永久拒绝，请在系统设置中允许后重试"
}
