package com.haochat.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.MessageConfirmation

@Composable
internal fun ChatMessageListItem(
    message: ChatMessage, presentation: MessageTimelinePresentation, mine: Boolean,
    directTitle: String?, currentUserId: String?, confirmation: MessageConfirmation?, favorite: Boolean,
    selecting: Boolean, checked: Boolean, focused: Boolean, onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val mode = bubbleInteraction(message, selecting)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = if (presentation.continuation) 0.dp else 6.dp)) {
        presentation.dateLabel?.let { label ->
            Row(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.width(28.dp))
                Text(label, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant)
                HorizontalDivider(Modifier.width(28.dp))
            }
        }
        if (mode == BubbleInteraction.RECALL_NOTICE) {
            val who = if (mine) "你" else message.senderDisplayName ?: directTitle ?: "群成员"
            Text("$who 撤回了一条消息  ${messageClock(message.createdAt)}",
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top) {
            if (!mine) {
                if (presentation.continuation) Spacer(Modifier.width(36.dp))
                else Avatar(directTitle ?: message.senderDisplayName ?: "群成员", size = 36)
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                if (directTitle == null && !mine && !presentation.continuation && !message.senderDisplayName.isNullOrBlank()) {
                    Text(message.senderDisplayName, Modifier.padding(start = 4.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = colors.onSurfaceVariant)
                }
                val container = when {
                    mine -> colors.primaryContainer
                    message.important -> colors.tertiaryContainer
                    else -> colors.surface
                }
                val label = if (selecting) "切换消息选择" else "查看消息操作"
                Surface(
                    color = container, contentColor = contentColorFor(container),
                    shape = chatBubbleShape(mine, presentation.continuation),
                    modifier = Modifier.widthIn(max = messageBubbleMaxWidth(currentContainerWidthDp(), !mine).dp)
                        .combinedClickable(onClickLabel = label, onClick = onClick, onLongClickLabel = label, onLongClick = onClick)
                        .semantics {
                            contentDescription = listOf(messageBubbleAccessibilityLabel(message, mine, currentUserId),
                                messageClock(message.createdAt)).filter(String::isNotBlank).joinToString("，")
                            if (selecting) selected = checked
                        },
                    border = when {
                        checked -> BorderStroke(2.dp, colors.primary)
                        focused || message.important -> BorderStroke(1.5.dp, if (mine) colors.primary.copy(alpha = .5f) else colors.tertiary)
                        !mine -> BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = .7f))
                        else -> null
                    },
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                        if (mode == BubbleInteraction.SELECT) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    null, Modifier.size(21.dp))
                                Text(selectionExcerpt(message), Modifier.padding(start = 8.dp), maxLines = 4,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            MessagePriority(message, currentUserId, confirmation, mine)
                            content()
                        }
                        if (presentation.showFooter(message, favorite)) {
                            MessageFooter(message, favorite, Modifier.align(Alignment.End).padding(top = 3.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessagePriority(message: ChatMessage, currentUserId: String?, confirmation: MessageConfirmation?, mine: Boolean) {
    if (message.important) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.PriorityHigh, null, Modifier.size(16.dp))
            Text(
                "重要消息",
                modifier = Modifier.padding(start = 4.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            confirmationProgress(confirmation)?.let { progress ->
                Text(
                    " · $progress",
                    fontSize = 10.sp,
                    color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .78f)
                    else MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = .78f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    messageMentionPresentation(message, currentUserId)?.let { mention ->
        Surface(
            color = if (mention.emphasized) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.padding(bottom = 7.dp),
        ) {
            Text(
                mention.label,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                fontSize = 11.sp,
                fontWeight = if (mention.emphasized) FontWeight.Bold else FontWeight.Medium,
                color = if (mention.emphasized) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
