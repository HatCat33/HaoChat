package com.haochat.mobile.ui

import org.junit.Test
import kotlin.test.assertEquals

class GroupCollectionPresentationTest {
    @Test fun mapsCollectionStatusesForMobilePresentation() {
        assertEquals("收集中", collectionStatusLabel("OPEN"))
        assertEquals("已关闭", collectionStatusLabel("CLOSED"))
        assertEquals("已截止", collectionStatusLabel("EXPIRED"))
    }
}
