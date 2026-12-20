package com.haochat.mobile.notification

import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.NotificationPreference
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class DeliveryPolicyTest {
    private val saved = NotificationPreference(true, "22:00", "08:00:00", false, false,
        listOf("GROUP"), false, true, true)
    private fun item(id: String, type: String = "APPROVAL_REMINDER") =
        AppNotification(id, type, null, "MESSAGE", "resource", null, null, "now")

    @Test fun overnightDefersUntilExactLocalEnd() {
        for (time in listOf("22:00", "23:59:59", "00:00", "07:59:59")) {
            assertTrue(saved.quietNow(LocalTime.parse(time)))
        }
        for (time in listOf("08:00", "21:59:59")) assertFalse(saved.quietNow(LocalTime.parse(time)))
    }

    @Test fun daytimeAndInvalidSettingsFailQuietly() {
        val day = saved.copy(quietStart = "11:30", quietEnd = "13:00")
        assertTrue(day.quietNow(LocalTime.NOON))
        assertFalse(day.quietNow(LocalTime.of(13, 0)))
        assertFalse(day.quietNow(LocalTime.MIDNIGHT))
        for (start in listOf(null, "13:00", "25:00", "bad")) {
            assertTrue(day.copy(quietStart = start).quietNow(LocalTime.MIDNIGHT))
            assertFalse(day.copy(quietHoursEnabled = false, quietStart = start).quietNow(LocalTime.NOON))
        }
    }

    @Test fun silentCategoriesAndAlreadyReadDoNotUseQuota() {
        val rows = listOf(item("g", "GROUP_MENTION_ALL"), item("old").copy(readAt = "then"),
            item("a"), item("a")) + (1..9).map { item(it.toString()) }
        val plan = deliveryPlan(rows, setOf("g", "old", "2", "missing"), saved, LocalTime.NOON)
        assertEquals(setOf("g", "old", "missing"), plan.withdraw)
        assertEquals(setOf("2"), plan.retained)
        assertEquals(listOf("a", "1", "3", "4", "5"), plan.pending)
    }

    @Test fun stillUnreadRemindersSurviveQuietHoursWithoutRepeat() {
        val rows = listOf(item("1"), item("2"))
        val night = deliveryPlan(rows, setOf("1"), saved, LocalTime.MIDNIGHT)
        assertTrue(night.pending.isEmpty())
        assertTrue(night.withdraw.isEmpty())
        assertEquals(listOf("2"), deliveryPlan(rows, night.retained, saved, LocalTime.NOON).pending)
    }

    @Test fun serverTypeTakesPriorityOverTargetAndFallbackHandlesAnnouncements() {
        val rows = listOf(item("g", "GROUP_MENTION"), item("a", "CUSTOM").copy(resourceType = "ANNOUNCEMENT"),
            item("m", "MESSAGE_DIRECT"), item("a2"), item("f", "FILE_SHARED"), item("t", "ATTENDANCE"))
        assertEquals(listOf("m", "a2", "f", "t"), deliveryPlan(rows, emptySet(), saved, LocalTime.NOON).pending)
        assertEquals(listOf("g", "a"), deliveryPlan(rows, emptySet(),
            saved.copy(mutedCategories = listOf("FILE", "MESSAGE", "APPROVAL", "ATTENDANCE")), LocalTime.NOON).pending)
    }
}
