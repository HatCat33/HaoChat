package com.haochat.mobile.ui

import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.adminDomainVisible
import com.haochat.mobile.lifecycleConfirmation
import com.haochat.mobile.model.AdminAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminWorkspacePresentationTest {
    @Test
    fun `ordinary members never receive an admin domain`() {
        val member = AdminAccess(false, false, false, false, false)

        assertTrue(visibleAdminDomains(member).isEmpty())
        AdminWorkspaceDomain.entries.forEach { assertFalse(adminDomainVisible(member, it)) }
    }

    @Test
    fun `tenant administration is independent from trusted operations device`() {
        val tenantAdmin = AdminAccess(true, false, false, false, false)

        assertEquals(listOf(AdminWorkspaceDomain.ENTERPRISE), visibleAdminDomains(tenantAdmin))
        assertTrue(adminDomainVisible(tenantAdmin, AdminWorkspaceDomain.ENTERPRISE))
    }

    @Test
    fun `platform operations and audit domains require trusted device`() {
        val untrusted = AdminAccess(false, true, true, true, false)
        val trusted = untrusted.copy(trustedDevice = true)

        assertTrue(visibleAdminDomains(untrusted).isEmpty())
        assertEquals(
            listOf(AdminWorkspaceDomain.PLATFORM, AdminWorkspaceDomain.OPERATIONS, AdminWorkspaceDomain.SECURITY),
            visibleAdminDomains(trusted),
        )
    }

    @Test
    fun `lifecycle actions expose exact server confirmation boundaries`() {
        assertEquals("FREEZE_ACCOUNT", lifecycleConfirmation("FREEZE"))
        assertEquals("DEACTIVATE_ACCOUNT", lifecycleConfirmation("DEACTIVATE"))
        assertEquals("RESTORE_ACCOUNT", lifecycleConfirmation("RESTORE"))
        assertEquals("TERMINATE_ACCOUNT", lifecycleConfirmation("TERMINATE"))
        assertEquals(listOf("RESTORE", "TERMINATE"), lifecycleActions("DEACTIVATED").map { it.first })
    }
}
