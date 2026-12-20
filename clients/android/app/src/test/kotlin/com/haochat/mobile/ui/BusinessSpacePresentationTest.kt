package com.haochat.mobile.ui

import com.haochat.mobile.model.BusinessSpace
import org.junit.Test
import kotlin.test.assertEquals

class BusinessSpacePresentationTest {
    @Test fun spaceLabelsAndWorkbenchSummaryAreStable() {
        assertEquals("待审批", businessSpaceMembershipLabel("PENDING"))
        assertEquals("仅邀请加入", businessSpaceJoinRuleLabel("INVITE_ONLY"))
        val space = BusinessSpace("s1", "华东", "", "TENANT", null, "APPROVAL", "ACTIVE", "NONE", null,
            emptyList(), emptyList())
        assertEquals("1 个可见空间", businessSpaceWorkbenchSubtitle(listOf(space)))
    }
}
