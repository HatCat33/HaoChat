package com.haochat.mobile.location

/** Ephemeral coordinates, never persisted or included in diagnostics. */
internal data class LocationSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val elapsedNanos: Long,
) {
    fun issue(nowElapsedNanos: Long): LocationIssue? = when {
        !latitude.isFinite() || latitude !in -90.0..90.0 || !longitude.isFinite() || longitude !in -180.0..180.0 -> LocationIssue.INVALID
        !accuracyMeters.isFinite() || accuracyMeters < 0 || accuracyMeters > 100 -> LocationIssue.INACCURATE
        elapsedNanos <= 0 || nowElapsedNanos < elapsedNanos || nowElapsedNanos - elapsedNanos > 30_000_000_000L -> LocationIssue.STALE
        else -> null
    }
}

internal enum class LocationIssue(val hint: String) {
    PERMISSION("尚未获得定位权限，可以重新授权后再试。"),
    DISABLED("系统定位未开启，请在手机设置中开启后重试。"),
    UNAVAILABLE("暂时没有可用的定位服务，请稍后重试。"),
    INVALID("未能取得有效位置，请重新定位。"),
    INACCURATE("定位精度不足，请允许精确位置或移到信号更好的地方重试。"),
    STALE("暂未取得当前位置，旧定位不会用于签到，请重试。"),
    TIMEOUT("12 秒内未取得有效位置，请检查定位设置后重试。"),
}

internal class LocationUnavailable(val issue: LocationIssue) : Exception(issue.hint)
