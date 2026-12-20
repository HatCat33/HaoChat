package com.haochat.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ComposerEmojiPanel(
    canErase: Boolean, onEmoji: (String) -> Unit, onErase: () -> Unit, onKeyboard: () -> Unit,
) {
    var selected by remember { mutableStateOf(EmojiSection.ALL) }
    Column(Modifier.fillMaxWidth().heightIn(max = 248.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EmojiSection.entries.forEach { section ->
                    FilterChip(selected == section, { selected = section }, label = { Text(section.label) })
                }
            }
            IconButton(onKeyboard) { Icon(Icons.Default.Keyboard, "返回键盘") }
            IconButton(onErase, enabled = canErase) {
                Icon(Icons.AutoMirrored.Filled.Backspace, "删除选中内容或前一个字符")
            }
        }
        key(selected) {
            LazyVerticalGrid(columns = GridCells.Adaptive(50.dp), modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
                items(selected.items(), key = { it.first }) { (emoji, name) ->
                    IconButton({ onEmoji(emoji) }, Modifier.size(50.dp)) {
                        Text(emoji, Modifier.clearAndSetSemantics { contentDescription = "插入$name" }, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}
