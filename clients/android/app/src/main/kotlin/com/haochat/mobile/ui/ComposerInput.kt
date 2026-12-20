package com.haochat.mobile.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.text.BreakIterator
import java.util.Locale

internal const val CHAT_TEXT_LIMIT = 4000

internal enum class EmojiSection(val label: String) { ALL("常用"), FACE("表情"), WORK("办公"), GESTURE("手势") }

private val emojiSections = mapOf(
    EmojiSection.FACE to listOf(
        "😀" to "开心", "😄" to "大笑", "😊" to "微笑", "😂" to "笑哭", "🥳" to "庆祝", "😎" to "酷",
        "🤔" to "思考", "😅" to "汗", "😮" to "惊讶",
    ),
    EmojiSection.GESTURE to listOf(
        "👍" to "赞", "👌" to "好的", "🤝" to "握手", "👏" to "鼓掌", "🙏" to "感谢", "💪" to "加油",
    ),
    EmojiSection.WORK to listOf(
        "✅" to "完成", "📌" to "标记", "📝" to "记录", "⏰" to "提醒", "💡" to "想法", "🎯" to "目标",
        "🌹" to "玫瑰", "❤️" to "爱心", "🎉" to "礼花",
    ),
)
internal val quickEmoji = emojiSections.values.flatten()
internal fun EmojiSection.items() = emojiSections[this] ?: quickEmoji

/** Preserve UTF-16 offsets used by Compose and the server, without splitting a surrogate pair. */
internal fun insertEmoji(value: TextFieldValue, emoji: String): TextFieldValue? {
    val start = value.selection.min
    val end = value.selection.max
    fun insidePair(offset: Int) = offset in 1 until value.text.length &&
        value.text[offset].isLowSurrogate() && value.text[offset - 1].isHighSurrogate()
    if (insidePair(start) || insidePair(end) || value.text.length - (end - start) + emoji.length > CHAT_TEXT_LIMIT) {
        return null
    }
    return TextFieldValue(value.text.replaceRange(start, end, emoji), TextRange(start + emoji.length))
}

internal enum class ComposerPanel { NONE, EMOJI, TOOLS }

internal fun ComposerPanel.togglePanel(next: ComposerPanel) = if (this == next) ComposerPanel.NONE else next

internal fun splitComposerActions(widthDp: Int, fontScale: Float): Boolean =
    widthDp < 184 + (160 * fontScale.coerceIn(1f, 2f)).toInt()

internal fun composerToolColumns(widthDp: Int, fontScale: Float): Int =
    ((widthDp - 16) / (78 * fontScale.coerceIn(1f, 2f))).toInt().coerceIn(2, 5)

/** A platform character boundary is required at both ends. Never split a UTF-16 pair. */
internal fun eraseAtSelection(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val end = value.selection.max
    if (end == 0) return value
    val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
    val start = if (value.selection.collapsed) characters.preceding(end) else value.selection.min
    if (start < 0 || !characters.isBoundary(start) || !characters.isBoundary(end)) return value
    return TextFieldValue(text.removeRange(start, end), TextRange(start))
}
