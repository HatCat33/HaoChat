package com.haochat.mobile.ui

enum class HomeNavigationMode { BOTTOM_BAR, NAVIGATION_RAIL }

internal const val minimumTouchTargetDp: Int = 48

internal fun homeNavigationMode(widthDp: Int): HomeNavigationMode =
    if (widthDp >= 600) HomeNavigationMode.NAVIGATION_RAIL else HomeNavigationMode.BOTTOM_BAR

internal fun conversationVisibleTagLimit(widthDp: Int): Int = if (widthDp >= 600) Int.MAX_VALUE else 2

internal fun minimumPrimaryActionHeight(fontScale: Float): Int = when {
    fontScale >= 1.8f -> 72
    fontScale >= 1.3f -> 64
    else -> 56
}

internal fun messageBubbleMaxWidth(widthDp: Int, groupMessageWithAvatar: Boolean): Int {
    val horizontalReserve = if (groupMessageWithAvatar) 86 else 48
    val available = (widthDp - horizontalReserve).coerceAtLeast(200)
    return minOf(420, available)
}
