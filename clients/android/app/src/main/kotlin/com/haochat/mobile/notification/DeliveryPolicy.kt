package com.haochat.mobile.notification

import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.NotificationPreference
import com.haochat.mobile.notificationTime
import java.time.LocalTime

internal data class DeliveryPlan(
    val retained: Set<String>,
    val withdraw: Set<String>,
    val pending: List<String>,
)

internal fun NotificationPreference.quietNow(now: LocalTime): Boolean {
    if (!quietHoursEnabled) return false
    val start = quietStart?.let(::notificationTime) ?: return true
    val end = quietEnd?.let(::notificationTime) ?: return true
    return when {
        start == end -> true
        start < end -> now >= start && now < end
        else -> now >= start || now < end
    }
}

private fun AppNotification.category(): String = when (val prefix = type.substringBefore('_')) {
    "GROUP", "MESSAGE", "APPROVAL", "ATTENDANCE", "FILE" -> prefix
    else -> if (resourceType == "ANNOUNCEMENT") "GROUP" else resourceType
}

internal fun deliveryPlan(
    unread: List<AppNotification>,
    known: Set<String>,
    preference: NotificationPreference,
    now: LocalTime,
): DeliveryPlan {
    val eligible = unread.filter { it.readAt == null && it.category() !in preference.mutedCategories }
        .map { it.id }
    val retained = known.intersect(eligible.toSet())
    return DeliveryPlan(retained, known - retained,
        if (preference.quietNow(now)) emptyList() else deliveryBatch(eligible, known))
}
