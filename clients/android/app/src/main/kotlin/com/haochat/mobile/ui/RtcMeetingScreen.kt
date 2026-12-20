package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class RtcMeetingParticipantUi(
    val userId: String, val displayName: String, val role: String, val joined: Boolean,
    val muted: Boolean, val speakingAllowed: Boolean, val cameraEnabled: Boolean,
    val screenSharing: Boolean, val activeSpeaker: Boolean = false,
)

data class RtcMeetingUiState(
    val id: String, val title: String, val state: String, val locked: Boolean,
    val myRole: String, val participants: List<RtcMeetingParticipantUi>,
    val screenShareAvailable: Boolean = false,
    val inLobby: Boolean = false,
    val recordingState: String = "DISABLED",
    val weakNetwork: Boolean = false,
    val message: String? = null,
    val requiresRefresh: Boolean = false,
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun RtcMeetingScreen(
    meeting: RtcMeetingUiState,
    onJoin: () -> Unit,
    onLeave: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onScreenShare: () -> Unit,
    onManage: (RtcMeetingParticipantUi, String) -> Unit,
    onBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    writing: Boolean = false,
    self: String? = null,
) {
    var leaving by remember(meeting.id) { mutableStateOf(false) }
    fun back() {
        if (!writing) {
            if (meeting.requiresRefresh || meeting.inLobby) onBack() else leaving = true
        }
    }
    androidx.activity.compose.BackHandler { back() }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("离开本次会议？") },
        text = { Text("仅关闭页面会保留服务端的参会状态。确认离开后，其他参会人仍可继续会议。") },
        confirmButton = { Button({ leaving = false; onLeave() }, enabled = !writing) { Text("离开会议") } },
        dismissButton = { TextButton(onBack, enabled = !writing) { Text("仅关闭页面") } })
    var grid by remember { mutableStateOf(true) }
    var manageTarget by remember(meeting, writing) { mutableStateOf<RtcMeetingParticipantUi?>(null) }
    var screenShareDialog by remember { mutableStateOf(false) }
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(meeting.title, fontWeight = FontWeight.Bold); Text(if (meeting.locked) "会议已锁定" else meetingStatusLabel(meeting),
            style = MaterialTheme.typography.labelMedium)
    } }, navigationIcon = { TextButton(::back, enabled = !writing) { Text("返回") } }, actions = {
        TextButton(onRefresh, enabled = !writing) { Text("会议列表") }
        if (!meeting.inLobby) IconButton({ grid = !grid }) {
            Icon(if (grid) Icons.Default.ViewAgenda else Icons.Default.GridView, if (grid) "切换列表" else "切换宫格")
        }
    }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (meeting.recordingState != "DISABLED") {
                HaoChatStatePanel(HaoChatStatePresentation(
                    "录制同意边界", "会议声明录制状态 ${meeting.recordingState}；移动端不提供云录制，继续前需确认企业告知与参与人同意。",
                    HaoChatStateTone.WARNING,
                ))
                Spacer(Modifier.height(8.dp))
            }
            if (meeting.weakNetwork) {
                HaoChatStatePanel(HaoChatStatePresentation("网络较弱", "已优先保障语音；断线后可从会议入口重新加入。", HaoChatStateTone.WARNING))
                Spacer(Modifier.height(8.dp))
            }
            meeting.message?.let {
                Text(it, color = if (meeting.requiresRefresh) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            if (grid && !meeting.inLobby) {
                LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    gridItems(meeting.participants, key = { it.userId }) { participant ->
                        MeetingParticipantCard(participant, true) {
                            if (!writing && !meeting.requiresRefresh && !meeting.inLobby && participant.userId != self &&
                                participant.role != "HOST" && meeting.myRole in setOf("HOST", "CO_HOST")) manageTarget = participant
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(meeting.participants, key = { it.userId }) { participant ->
                        MeetingParticipantCard(participant, false) {
                            if (!writing && !meeting.requiresRefresh && !meeting.inLobby && participant.userId != self &&
                                participant.role != "HOST" && meeting.myRole in setOf("HOST", "CO_HOST")) manageTarget = participant
                        }
                    }
                }
            }
            if (meeting.requiresRefresh) {
                Button(onRefresh, Modifier.fillMaxWidth(), enabled = !writing) { Text("刷新会议列表并核对") }
            } else if (meeting.inLobby) {
                HaoChatStatePanel(HaoChatStatePresentation(
                    "加入前大厅", "加入将启用会议控制面；麦克风保持静音，摄像头和屏幕共享不会自动开启。",
                    HaoChatStateTone.INFO,
                ))
                Button(onJoin, Modifier.fillMaxWidth().padding(top = 10.dp), enabled = !writing && !meeting.locked) { Text("加入会议") }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    FilledTonalIconButton(onClick = onToggleMute, enabled = false) { Icon(Icons.Default.MicOff, "静音") }
                    FilledTonalIconButton(onClick = onToggleVideo, enabled = false) { Icon(Icons.Default.Videocam, "视频") }
                    FilledTonalIconButton(onClick = { screenShareDialog = true }, enabled = meeting.screenShareAvailable) {
                        Icon(Icons.Default.PresentToAll, "共享屏幕")
                    }
                    FilledIconButton(onClick = { leaving = true }, enabled = !writing, colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error)) { Icon(Icons.Default.CallEnd, "离开会议") }
                }
                if (!meeting.screenShareAvailable) {
                    Text("屏幕共享当前不可用：需企业策略、经审计媒体适配器、MediaProjection 授权和前台服务。",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    manageTarget?.let { participant ->
        ParticipantGovernanceDialog(participant, { manageTarget = null }) { action ->
            manageTarget = null
            onManage(participant, action)
        }
    }
    if (screenShareDialog) {
        AlertDialog(
            onDismissRequest = { screenShareDialog = false },
            icon = { Icon(Icons.Default.Security, null) },
            title = { Text("共享屏幕隐私确认") },
            text = { Text("系统将另行请求 MediaProjection 权限并显示专用前台服务通知。请先关闭通知、密码和敏感文件；HaoChat 不会静默共享，也不会提供云录制。") },
            confirmButton = { Button({ screenShareDialog = false; onScreenShare() }) { Text("了解并继续") } },
            dismissButton = { TextButton({ screenShareDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun MeetingParticipantCard(participant: RtcMeetingParticipantUi, grid: Boolean, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick) {
        if (grid) {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(participant.displayName, size = 52)
                Text(participant.displayName, Modifier.padding(top = 8.dp),
                    fontWeight = if (participant.activeSpeaker) FontWeight.Bold else FontWeight.Normal)
                Text(participantSummary(participant), style = MaterialTheme.typography.labelSmall)
                Row { if (participant.muted) Icon(Icons.Default.MicOff, "已静音")
                    if (participant.cameraEnabled) Icon(Icons.Default.Videocam, "视频开启") }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(participant.displayName, size = 42)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(participant.displayName, fontWeight = if (participant.activeSpeaker) FontWeight.Bold else FontWeight.Normal)
                    Text(participantSummary(participant), style = MaterialTheme.typography.bodySmall)
                }
                if (participant.muted) Icon(Icons.Default.MicOff, "已静音")
                if (participant.cameraEnabled) Icon(Icons.Default.Videocam, "视频开启")
            }
        }
    }
}

@Composable
private fun ParticipantGovernanceDialog(
    participant: RtcMeetingParticipantUi, onDismiss: () -> Unit, onAction: (String) -> Unit,
) {
    val actions = buildList {
        if (!participant.muted) add("MUTE" to "静音")
        add(if (participant.speakingAllowed) "DENY_SPEAKING" to "禁止发言" else "ALLOW_SPEAKING" to "允许发言")
        if (participant.role == "MEMBER") add("MAKE_CO_HOST" to "设为联席主持人")
        add("REMOVE" to "移出会议")
    }
    var selected by remember(participant) { mutableStateOf<Pair<String, String>?>(null) }
    selected?.let { choice ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text("确认${choice.second}？") },
            text = { Text("操作对象  ${participant.displayName}\n成员编号  ${participant.userId}") },
            confirmButton = { Button({ onAction(choice.first) }) { Text("确认操作") } },
            dismissButton = { TextButton({ selected = null }) { Text("返回") } })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理 ${participant.displayName}") },
        text = { Column { actions.forEach { action ->
            ListItem(headlineContent = { Text(action.second) }, modifier = Modifier.fillMaxWidth().clickable { selected = action })
        } } },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

private fun participantSummary(participant: RtcMeetingParticipantUi): String = listOfNotNull(
    participant.role.takeIf { it != "MEMBER" },
    if (participant.joined) "已加入" else "大厅中",
    "禁止发言".takeIf { !participant.speakingAllowed },
).joinToString(" · ")

internal fun meetingStatusLabel(meeting: RtcMeetingUiState): String = when {
    meeting.inLobby -> "加入前大厅"
    meeting.weakNetwork -> "弱网模式"
    meeting.state == "RECONNECTING" -> "正在重新加入"
    else -> meeting.state
}
