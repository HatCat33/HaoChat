package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.media.RtcMediaMode

@Composable
internal fun ChatHeaderActions(
    chat: SelectedChat,
    onSearch: () -> Unit,
    onGroupInfo: () -> Unit,
    onHistory: () -> Unit,
    onCall: (RtcMediaMode) -> Unit,
    onMeeting: () -> Unit,
) {
    var expanded by remember(chat.id) { mutableStateOf(false) }
    val actions = chatTopBarActions(chat.group)
    if ("SEARCH" in actions) {
        IconButton(onSearch) { Icon(Icons.Default.Search, "查找当前聊天") }
    }
    Box {
        IconButton({ expanded = true }) {
            Icon(if (chat.group) Icons.Default.MoreHoriz else Icons.Default.Call,
                if (chat.group) "群详情与会议" else "通话与通话记录")
        }
        DropdownMenu(expanded, { expanded = false }) {
            if ("GROUP_INFO" in actions) {
                DropdownMenuItem(text = { Text("群详情") }, leadingIcon = { Icon(Icons.Default.Groups, null) },
                    onClick = { expanded = false; onGroupInfo() })
                DropdownMenuItem(text = { Text("群会议") }, leadingIcon = { Icon(Icons.Default.VideoCall, null) },
                    onClick = { expanded = false; onMeeting() })
            } else {
                DropdownMenuItem(text = { Text("语音通话") }, leadingIcon = { Icon(Icons.Default.Call, null) },
                    enabled = !chat.peerBlocked, onClick = { expanded = false; onCall(RtcMediaMode.AUDIO) })
                DropdownMenuItem(text = { Text("视频通话") }, leadingIcon = { Icon(Icons.Default.Videocam, null) },
                    enabled = !chat.peerBlocked, onClick = { expanded = false; onCall(RtcMediaMode.VIDEO) })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("通话记录") }, leadingIcon = { Icon(Icons.Default.History, null) },
                    onClick = { expanded = false; onHistory() })
            }
        }
    }
}
