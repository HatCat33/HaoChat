package com.haochat.mobile.ui

import com.haochat.mobile.model.LoginPolicy
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class LoginChoicesTest {
    private val policy = LoginPolicy("team", "团队", false, false, false, true, false)

    @Test fun anotherEnterpriseNeverInheritsTheLastLoginMethod() {
        val sms = policy.copy(phoneCodeEnabled = true)
        assertEquals(listOf(LoginMethod.PHONE), sms.methodsFor(" team "))
        assertNull(sms.forTenant("another"))
        assertEquals(listOf(LoginMethod.PASSWORD), sms.methodsFor("another"))
        assertEquals(listOf(LoginMethod.PASSWORD), null.methodsFor("team"))
    }

    @Test fun allPolicyCombinationsOnlyExposeEnabledMethodsInOrder() {
        repeat(8) { mask ->
            val options = policy.copy(passwordEnabled = mask and 1 != 0, emailCodeEnabled = mask and 2 != 0,
                phoneCodeEnabled = mask and 4 != 0).methodsFor("team")
            assertEquals(LoginMethod.entries.filterIndexed { index, _ -> mask and (1 shl index) != 0 }, options)
        }
        assertEquals(emptyList(), policy.methodsFor("team"))
    }
}
