package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter



@Composable
internal fun WorkbenchScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    val overview = workbenchOverview(
        pendingApprovals = actionableApprovalCount(state.approvalTasks),
        pendingAnnouncements = state.announcements.count { !it.confirmedByMe },
        availableFiles = state.fileLibrary.count { it.status == "AVAILABLE" },
        attendanceLabel = attendanceWorkbenchSubtitle(state.attendanceToday),
        attendanceAvailable = state.attendanceToday != null,
    )
    val primaryAction: () -> Unit = when (overview.primaryAction) {
        "APPROVAL" -> viewModel::openApprovals
        "ANNOUNCEMENT" -> viewModel::openAnnouncements
        "FILE" -> viewModel::openFileLibrary
        else -> viewModel::openAttendance
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HaoChatHeroCard(
                eyebrow = "今日工作",
                title = overview.headline,
                supportingText = overview.supportingText,
                icon = Icons.Default.AutoAwesome,
                onClick = primaryAction,
            ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(overview.primaryActionLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary)
                        Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary)
                    }
            }
        }
        item { WorkbenchSectionTitle("待处理", "优先处理与你相关的事项") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WorkCard(
                Icons.Default.Approval,
                "审批",
                approvalWorkbenchSubtitle(actionableApprovalCount(state.approvalTasks), state.approvalInstances.size),
                Modifier.weight(1f),
                emphasis = overview.pendingApprovals > 0,
                onClick = viewModel::openApprovals,
            )
            WorkCard(
                Icons.Default.Campaign,
                "公告",
                announcementWorkbenchSubtitle(state.announcements),
                Modifier.weight(1f),
                emphasis = overview.pendingAnnouncements > 0,
                onClick = viewModel::openAnnouncements,
            )
        } }
        item { WorkbenchSectionTitle("日常协作", "考勤与企业文件") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WorkCard(
                Icons.Default.CalendarMonth,
                "考勤",
                attendanceWorkbenchSubtitle(state.attendanceToday),
                Modifier.weight(1f),
                onClick = viewModel::openAttendance,
            )
            WorkCard(
                Icons.Default.Folder,
                "安全文件",
                fileLibrarySubtitle(state.fileLibrary),
                Modifier.weight(1f),
                onClick = viewModel::openFileLibrary,
            )
        } }
        item { Text("这里只汇总当前账号有权查看的数据；进入应用后仍由服务端校验具体操作权限。",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
@Composable
private fun WorkbenchSectionTitle(title: String, subtitle: String) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WorkCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier,
    emphasis: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Card(
        modifier.height(116.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
        colors = if (emphasis) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}
