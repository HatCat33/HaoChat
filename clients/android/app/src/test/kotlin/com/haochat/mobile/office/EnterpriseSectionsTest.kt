package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.AdminDashboard
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.LifecycleUser
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class EnterpriseSectionsTest {
    private val dashboard = AdminDashboard("ENTERPRISE", 1, 2, 0, 0, 0, 0, 0, "now")
    private val member = LifecycleUser("user", "member", "成员", "ACTIVE", "MEMBER", "now")

    @Test fun summaryMustAuthorizeBeforeAnyAdditionalCalls() = runBlocking {
        var called = false
        assertFailsWith<ApiException> {
            readEnterpriseSections({ throw ApiException(403, null, "denied") }) {
                called = true
                error("unauthorized read")
            }
        }
        assertFalse(called)
    }

    @Test fun networkAndServerErrorsDropOnlyAffectedSectionsAndDoNotLeakOldData() = runBlocking {
        var parallel = 0
        var maximum = 0
        val result = readEnterpriseSections({ dashboard }) { section ->
            parallel++
            maximum = maxOf(maximum, parallel)
            delay(10)
            parallel--
            when (section) {
                EnterpriseSection.MEMBERS -> throw IOException()
                EnterpriseSection.MEDIA -> throw ApiException(503, null, "unavailable")
                else -> fun MainUiState.() = this
            }
        }
        val merged = result.merge(MainUiState(adminLifecycleUsers = listOf(member), notice = "other"))
        assertEquals(4, maximum)
        assertEquals(setOf(EnterpriseSection.MEMBERS, EnterpriseSection.MEDIA), merged.adminUnavailable)
        assertTrue(merged.adminLifecycleUsers.isEmpty())
        assertEquals(dashboard, merged.enterpriseAdminDashboard)
        assertEquals("other", merged.notice)
        assertTrue(merged.withoutAdminData().adminUnavailable.isEmpty())
    }

    @Test fun lostAuthorizationAndUnexpectedErrorsAbortTheWholeResult() = runBlocking {
        for (status in listOf(401, 403, 404)) {
            val failure = assertFailsWith<ApiException> {
                readEnterpriseSections({ dashboard }) { throw ApiException(status, null, "denied") }
            }
            assertEquals(status, failure.status)
        }
        assertFailsWith<IllegalStateException> { readEnterpriseSections({ dashboard }) { error("bad payload") } }
        Unit
    }
}
