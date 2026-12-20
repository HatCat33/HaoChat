package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.media.MeetingController
import com.haochat.mobile.media.invitees

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MeetingDirectoryScreen(state: MainUiState, controller: MeetingController) {
    val directory = state.meetingDirectory ?: return
    val busy = state.meetingWriting
    var creating by remember(directory) { mutableStateOf(false) }
    var review by remember(directory) { mutableStateOf(false) }
    var title by remember(directory) { mutableStateOf("") }
    var query by remember(directory) { mutableStateOf("") }
    var selected by remember(directory) { mutableStateOf(emptySet<String>()) }
    val invitees = directory.invitees(state.session?.userId.orEmpty(), selected)
    fun back() {
        if (busy) return
        if (review) review = false else if (creating) creating = false else controller.close()
    }
    BackHandler { back() }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (creating) "邀请群成员" else "群会议") },
            navigationIcon = { TextButton(::back, enabled = !busy) { Text("返回") } },
            actions = {
                if (!creating) TextButton(controller::open, enabled = !directory.loading && !busy) { Text("刷新") }
            })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("当前仅支持会议管理。创建和加入不会启用音视频或屏幕共享。",
                style = MaterialTheme.typography.bodySmall)
            if (directory.loading || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            directory.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (directory.loading || directory.error != null) return@Column
            if (!creating) {
                Button({ creating = true }, Modifier.fillMaxWidth(), enabled = directory.members.isNotEmpty()) {
                    Text("新建会议")
                }
                Text("最近 20 场中可进入的会议", style = MaterialTheme.typography.titleSmall)
                LazyColumn {
                    if (state.rtcMeetings.isEmpty()) item { Text("暂无可进入的会议") }
                    items(state.rtcMeetings, key = { it.id }) { meeting ->
                        ListItem(headlineContent = { Text(meeting.title) },
                            supportingContent = { Text("${meeting.participants.count { it.status == "JOINED" }} 人加入" +
                                if (meeting.locked) " · 已锁定" else if (meeting.state == "LOBBY") " · 大厅" else " · 进行中") },
                            trailingContent = { Text("查看") },
                            modifier = Modifier.clickable { controller.choose(meeting) })
                        HorizontalDivider()
                    }
                }
            } else {
                OutlinedTextField(title, { title = it.take(160) }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("会议主题") }, singleLine = true)
                OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("搜索群成员姓名或账号") }, singleLine = true)
                Text("已选 ${selected.size} 人 · 本人自动列为主持人，人数以企业配额为准")
                val visible = remember(directory, query) { directory.members.filter {
                    it.displayName.contains(query.trim(), true) || it.username.contains(query.trim(), true)
                } }
                LazyColumn(Modifier.weight(1f)) {
                    if (visible.isEmpty()) item { Text("没有匹配的群成员") }
                    items(visible, key = { it.userId }) { member ->
                        val checked = member.userId in selected
                        val allowed = !busy && (checked || selected.size < 499)
                        ListItem(headlineContent = { Text(member.displayName) }, supportingContent = { Text(member.username) },
                            leadingContent = { Checkbox(checked, null, enabled = allowed) },
                            modifier = Modifier.clickable(enabled = allowed) {
                                selected = if (checked) selected - member.userId else selected + member.userId
                            })
                    }
                }
                Button({ review = true }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    enabled = !busy && title.isNotBlank() && invitees != null) { Text("核对邀请名单") }
            }
        }
    }
    if (review && invitees != null) AlertDialog(onDismissRequest = { review = false },
        title = { Text("确认创建会议？") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(title.trim(), style = MaterialTheme.typography.titleMedium) }
                item { Text("群聊  ${state.selectedChat?.title.orEmpty()} · 邀请 ${invitees.size} 人") }
                items(invitees) { Text("${it.displayName}（${it.username}）") }
                item { Text("确认后将创建并发出邀请，进入大厅后需另行加入。") }
            }
        },
        confirmButton = { Button({ if (review) { review = false; controller.schedule(directory, title, selected) } },
            enabled = !busy) { Text("创建会议") } },
        dismissButton = { TextButton({ review = false }) { Text("返回修改") } })
}
