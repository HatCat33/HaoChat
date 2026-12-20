package com.haochat.mobile.network

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.notification.deliveryBatch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SectionLoaderTest {
    @Test fun oneSlowOrFailedGroupDoesNotCancelOthers() = runBlocking {
        var running = 0
        var peak = 0
        var calls = 0
        val loader = AnnouncementLoader { id, _ ->
            calls++
            peak = maxOf(peak, ++running)
            delay(2)
            running--
            if (id == "2") throw ApiException(403, null, "restricted")
            null
        }
        val groups = (1..24).map { GroupConversation("$it", "Team", "MEMBER", 1, 0, 0, null, null, false, false, "") }
        assertEquals(1, loader.load(groups + groups.first()).failed)
        assertEquals(24, calls)
        assertTrue(peak in 2..4)
    }

    @Test(expected = ApiException::class) fun expiredSessionCannotBecomeEmptySection() {
        runBlocking { section<Unit> { throw ApiException(401, null, "expired") } }
    }

    @Test fun workerOnlySkipsDeliveredIdsAndRetainsBacklog() {
        val ids = (1..9).map(Int::toString)
        val first = deliveryBatch(ids, emptySet())
        assertEquals(ids.take(5), first)
        assertEquals(ids.drop(4), deliveryBatch(ids, first.take(4).toSet()))
        assertEquals(first, deliveryBatch(ids + ids, emptySet()))
    }
}
