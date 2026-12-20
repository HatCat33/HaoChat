package com.haochat.mobile.ui

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryFindTest {
    private val mark = SpanStyle(fontWeight = FontWeight.Bold)

    @Test fun multipleLiteralMatchesPreserveOriginalTextAndOffsets() {
        val text = "📌A.b a.B AxB"
        val result = markedHistoryText(text, " a.b ", mark)
        assertEquals(text, result.text)
        assertEquals(listOf(2 to 5, 6 to 9), result.spanStyles.map { it.start to it.end })
        assertTrue(result.spanStyles.all { it.item == mark })
    }

    @Test fun adjacentMatchesDoNotOverlap() {
        val result = markedHistoryText("哈哈哈哈哈", "哈哈", mark)
        assertEquals(listOf(0 to 2, 2 to 4), result.spanStyles.map { it.start to it.end })
    }

    @Test fun emptyAndAbsentTermsLeaveNoMarks() {
        for (term in listOf("", "  ", "缺失")) {
            assertTrue(markedHistoryText("内容", term, mark).spanStyles.isEmpty())
        }
    }

    @Test fun previousAndNextWrapOnlyWhenMatchesExist() {
        assertNull(historyHitStep(0, 0, -1))
        assertEquals(0, historyHitStep(0, 1, 1))
        assertEquals(2, historyHitStep(0, 3, -1))
        assertEquals(0, historyHitStep(2, 3, 1))
        assertEquals(1, historyHitStep(2, 3, -1))
    }
}
