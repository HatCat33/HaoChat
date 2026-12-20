package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Domain
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Preview(name = "01 登录", group = "认证", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun LoginPreview() {
    PreviewTheme {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 8.dp,
            ) {
                Icon(Icons.Default.Domain, null, Modifier.padding(18.dp).size(42.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
            Text("HaoChat", modifier = Modifier.padding(top = 18.dp), fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(
                "安全、专注的企业协作空间",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 5.dp, bottom = 34.dp),
            )
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("账号登录", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = "admin-x",
                        onValueChange = {},
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("账号 / 手机号 / 邮箱") },
                        leadingIcon = { Icon(Icons.Default.PhoneAndroid, null) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = "••••••••",
                        onValueChange = {},
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("密码") },
                        leadingIcon = { Icon(Icons.Default.Lock, null) },
                        singleLine = true,
                    )
                    Button(onClick = {}, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("登录") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("验证码登录", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                        Text("加入企业", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text("登录即代表你同意服务协议与隐私政策", color = MaterialTheme.colorScheme.outline, fontSize = 11.sp)
        }
    }
}

@Preview(name = "02 验证码登录", group = "认证", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun VerificationCodePreview() {
    PreviewTheme {
        PreviewDetailPage(title = "验证码登录") {
            PreviewHero("免密登录", "验证你的身份", "验证码仅用于本次登录，十分钟内有效。")
            PreviewSegment("手机", "邮箱")
            OutlinedTextField(
                value = "138 0000 0000",
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                label = { Text("手机号") },
                leadingIcon = { Icon(Icons.Default.PhoneAndroid, null) },
            )
            OutlinedTextField(
                value = "357 914",
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                label = { Text("验证码") },
                leadingIcon = { Icon(Icons.Default.MarkEmailRead, null) },
                trailingIcon = { Text("重新获取 48s", color = MaterialTheme.colorScheme.outline, fontSize = 11.sp) },
            )
            PreviewPrimaryActions(primary = "安全登录", secondary = "密码登录")
            Text(
                "验证码不会通过聊天、电话或其他人员向你索取。",
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
            )
        }
    }
}

@Preview(name = "03 企业邀请", group = "认证", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun EnterpriseInvitationPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "加入企业") {
            PreviewHero("企业邀请码", "加入演示企业", "管理员提供的邀请码会将你的账号加入对应企业空间。")
            OutlinedTextField(
                value = "demo-1",
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                label = { Text("企业代码") },
                leadingIcon = { Icon(Icons.Default.Domain, null) },
            )
            PreviewSection("企业信息") {
                PreviewKeyValue("企业名称", "HaoChat 演示企业")
                PreviewKeyValue("你的身份", "企业成员")
                PreviewKeyValue("数据区域", "中国大陆")
            }
            PreviewSection("加入后可使用") {
                PreviewList(
                    listOf(
                        PreviewListEntry("企业通讯录", "查找同事、部门和外部联系人"),
                        PreviewListEntry("安全消息", "单聊、群聊与协作消息"),
                        PreviewListEntry("协作工作台", "审批、考勤、文件与公告"),
                    ),
                )
            }
            PreviewPrimaryActions(primary = "确认加入")
        }
    }
}
