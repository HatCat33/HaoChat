package com.haochat.mobile.media

interface ScreenShareAdapter {
    val adapterName: String
    fun availability(): RtcMediaAvailability
    fun start(permissionGranted: Boolean, privacyAcknowledged: Boolean): RtcMediaResult
    fun stop(reason: String)
}

class DisabledScreenShareAdapter : ScreenShareAdapter {
    override val adapterName = "disabled"
    override fun availability() = RtcMediaAvailability(false, "屏幕共享引擎未配置")
    override fun start(permissionGranted: Boolean, privacyAcknowledged: Boolean): RtcMediaResult = when {
        !privacyAcknowledged -> RtcMediaResult(false, "SCREEN_SHARE_PRIVACY_REQUIRED", "请先确认共享范围和隐私提示")
        !permissionGranted -> RtcMediaResult(false, "SCREEN_SHARE_PERMISSION_DENIED", "系统未授予屏幕捕获权限")
        else -> RtcMediaResult(false, "SCREEN_SHARE_ENGINE_UNAVAILABLE", "未配置经审计的屏幕共享引擎")
    }
    override fun stop(reason: String) = Unit
}
