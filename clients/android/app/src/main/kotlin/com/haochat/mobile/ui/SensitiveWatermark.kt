package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val watermarkClock = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

internal fun sensitiveWatermarkText(state: MainUiState, now: LocalDateTime = LocalDateTime.now()): String {
    val tenant = state.identity?.tenantName ?: "HaoChat 企业"
    val member = state.identity?.displayName ?: state.session?.displayName ?: "当前成员"
    return "$tenant · $member · ${watermarkClock.format(now)}"
}

@Composable
internal fun SensitiveWatermark(state: MainUiState, modifier: Modifier = Modifier) {
    val text by produceState(initialValue = sensitiveWatermarkText(state), state.identity, state.session) {
        while (true) {
            value = sensitiveWatermarkText(state)
            delay(60_000)
        }
    }
    Box(modifier.fillMaxSize()) {
        listOf(80 to 120, 260 to 320, 40 to 540, 230 to 740).forEach { (x, y) ->
            Text(
                text,
                Modifier.offset(x.dp, y.dp).rotate(-24f),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
    }
}
