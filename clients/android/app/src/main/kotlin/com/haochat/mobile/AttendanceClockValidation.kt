package com.haochat.mobile

internal fun validateAttendanceClock(
    clockType: String,
    method: String,
    wifiIdentifier: String?,
    latitude: Double?,
    longitude: Double?,
    locationLabel: String?,
    privacyAcknowledged: Boolean,
): String? = when {
    clockType !in setOf("IN", "OUT") -> "打卡类型无效"
    method !in setOf("WIFI", "FIELD") -> "打卡方式无效"
    method == "WIFI" && wifiIdentifier.isNullOrBlank() -> "请填写企业 Wi-Fi 标识"
    method == "WIFI" && (latitude != null || longitude != null || !locationLabel.isNullOrBlank()) ->
        "Wi-Fi 打卡不能携带外勤位置"
    method == "FIELD" && !wifiIdentifier.isNullOrBlank() -> "外勤打卡不能携带 Wi-Fi 标识"
    method == "FIELD" && !privacyAcknowledged -> "请确认一次性定位用途和保存范围"
    method == "FIELD" && (latitude == null || longitude == null) -> "请先获取当前位置"
    method == "FIELD" && (latitude?.let { it !in -90.0..90.0 } == true ||
        longitude?.let { it !in -180.0..180.0 } == true) -> "当前位置无效"
    method == "FIELD" && locationLabel.isNullOrBlank() -> "请填写外勤地点说明"
    else -> null
}
