package com.haochat.mobile.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class ChatComposerTest {
    @Test fun narrowOrLargeTypeKeepsTextAndActionsOnSeparateRows() {
        assertTrue(splitComposerActions(320, 1f))
        assertTrue(splitComposerActions(393, 1.5f))
        assertFalse(splitComposerActions(393, 1f))
        assertFalse(splitComposerActions(768, 2f))
        assertEquals(3, composerToolColumns(320, 1f))
        assertEquals(2, composerToolColumns(320, 2f))
        assertEquals(4, composerToolColumns(393, 1f))
        assertEquals(5, composerToolColumns(800, 1f))
    }

    @Test fun panelsAreExclusiveAndCancelDoesNotReopenAnotherPanel() {
        val emoji = ComposerPanel.NONE.togglePanel(ComposerPanel.EMOJI)
        assertEquals(ComposerPanel.EMOJI, emoji)
        assertEquals(ComposerPanel.TOOLS, emoji.togglePanel(ComposerPanel.TOOLS))
        assertEquals(ComposerPanel.NONE, emoji.togglePanel(ComposerPanel.EMOJI))
        ComposerPanel.entries.forEach { assertEquals(ComposerPanel.NONE, it.togglePanel(ComposerPanel.NONE)) }
    }

    @Test fun everyEmojiHasAnAccessibleCategoryAndCanBeRemovedAsOneUnit() {
        val grouped = EmojiSection.entries.filterNot { it == EmojiSection.ALL }.flatMap { it.items() }
        assertEquals(24, grouped.size)
        assertEquals(quickEmoji.toSet(), grouped.toSet())
        assertEquals(quickEmoji, EmojiSection.ALL.items())
        for ((emoji, _) in grouped) {
            val original = TextFieldValue("项目评审", TextRange(2))
            assertEquals(original, eraseAtSelection(requireNotNull(insertEmoji(original, emoji))))
        }
    }

    @Test fun erasingReversedSelectionAndCombiningCharacterPreservesSurroundingText() {
        assertEquals(TextFieldValue("计划", TextRange(1)),
            eraseAtSelection(TextFieldValue("计👍议划", TextRange(4, 1))))
        assertEquals(TextFieldValue("完成", TextRange(1)),
            eraseAtSelection(TextFieldValue("完e\u0301成", TextRange(3))))
        val atStart = TextFieldValue("收到", TextRange(0))
        assertSame(atStart, eraseAtSelection(atStart))
        val split = TextFieldValue("👍", TextRange(1))
        assertSame(split, eraseAtSelection(split))
    }

    @Test fun insertsAtCaretAndReplacesReversedSelection() {
        val atCaret = insertEmoji(TextFieldValue("收到", TextRange(1)), "👍")!!
        assertEquals("收👍到", atCaret.text)
        assertEquals(TextRange(3), atCaret.selection)
        val replaced = insertEmoji(TextFieldValue("好的收到", TextRange(4, 2)), "❤️")!!
        assertEquals("好的❤️", replaced.text)
        assertEquals(TextRange(replaced.text.length), replaced.selection)
    }

    @Test fun preservesWholeCodePointsAndEnforcesTheServerLimit() {
        assertNull(insertEmoji(TextFieldValue("😀", TextRange(1)), "😀"))
        val almostFull = "字".repeat(3999)
        assertNull(insertEmoji(TextFieldValue(almostFull, TextRange(3999)), "😀"))
        assertEquals(4000, insertEmoji(TextFieldValue(almostFull, TextRange(3998, 3999)), "😀")!!.text.length)
        assertEquals(quickEmoji.size, quickEmoji.distinctBy { it.first }.size)
        assertTrue(quickEmoji.all { it.second.isNotBlank() })
    }
}
