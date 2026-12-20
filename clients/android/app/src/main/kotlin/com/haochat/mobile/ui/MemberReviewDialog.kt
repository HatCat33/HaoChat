package com.haochat.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.model.LifecycleUser
import com.haochat.mobile.office.MemberCriteria
import com.haochat.mobile.office.MemberReview

@Composable
internal fun MemberFilters(
    users: List<LifecycleUser>, criteria: MemberCriteria, count: Int, change: (MemberCriteria) -> Unit,
) {
    Column {
        OutlinedTextField(criteria.query, { change(criteria.copy(query = it.take(80))) },
            Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("本页姓名或账号") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (criteria.query.isNotEmpty()) IconButton({ change(criteria.copy(query = "")) }) {
                    Icon(Icons.Default.Close, "清除搜索")
                }
            })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(criteria.status == null, { change(criteria.copy(status = null)) }, { Text("全部状态") })
            users.map { it.status }.distinct().sorted().forEach { code ->
                FilterChip(criteria.status == code, { change(criteria.copy(status = code)) },
                    { Text(statusLabel(code)) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(criteria.role == null, { change(criteria.copy(role = null)) }, { Text("全部角色") })
            users.map { it.role }.distinct().sorted().forEach { code ->
                FilterChip(criteria.role == code, { change(criteria.copy(role = code)) }, { Text(identityRoleLabel(code)) })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("匹配 $count / ${users.size} 人", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            if (criteria != MemberCriteria()) TextButton({ change(MemberCriteria()) }) { Text("清除条件") }
        }
    }
}

@Composable
internal fun MemberReviewDialog(review: MemberReview, close: () -> Unit, manage: () -> Unit) {
    val member = review.member
    AlertDialog(
        onDismissRequest = close,
        title = { Text("核对成员资料") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(member.displayName + if (review.self) "（本人）" else "", fontWeight = FontWeight.Bold)
                    Text("@${member.username}")
                    Text("${identityRoleLabel(member.role)} · ${statusLabel(member.status)}")
                    Text("最近更新 · ${EventTime.VERSION.display(member.updatedAt)}",
                        style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    Text("角色与数据范围", style = MaterialTheme.typography.titleSmall)
                }
                val scopes = review.scopes
                when {
                    scopes == null -> item { Text("授权信息暂不可用，请刷新管理数据后核对") }
                    scopes.isEmpty() -> item { Text("已加载数据中没有自定义角色授权") }
                    else -> items(scopes) { scope ->
                        Text(scope.role, fontWeight = FontWeight.Medium)
                        Text(scope.scope, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item { Text("这里只列出可见授权，实际操作权限仍由服务端核验。", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { if (review.mayChange) Button(manage) { Text("管理账号状态") } },
        dismissButton = { TextButton(close) { Text("关闭") } },
    )
}
