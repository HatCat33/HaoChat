package com.haochat.mobile.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal data class RtcNetworkState(val type: RtcNetworkType, val validated: Boolean, val metered: Boolean) {
    val connected get() = type != RtcNetworkType.OFFLINE && validated
    val label: String get() {
        val medium = when (type) {
            RtcNetworkType.VPN -> "VPN 网络"
            RtcNetworkType.WIFI -> "Wi-Fi"
            RtcNetworkType.CELLULAR -> "移动网络"
            RtcNetworkType.ETHERNET -> "有线网络"
            RtcNetworkType.OFFLINE -> return "当前离线"
            RtcNetworkType.UNKNOWN -> "其他网络"
        }
        return when {
            !validated -> "$medium · 系统尚未验证互联网连接"
            metered -> "$medium · 可能产生流量费用"
            else -> medium
        }
    }
}

internal fun Context.rtcNetworkState(): RtcNetworkState {
    val manager = getSystemService(ConnectivityManager::class.java)
    val network = manager?.getNetworkCapabilities(manager.activeNetwork)
        ?: return RtcNetworkState(RtcNetworkType.OFFLINE, false, false)
    val type = when {
        network.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> RtcNetworkType.VPN
        network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> RtcNetworkType.WIFI
        network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> RtcNetworkType.CELLULAR
        network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> RtcNetworkType.ETHERNET
        else -> RtcNetworkType.UNKNOWN
    }
    return RtcNetworkState(type, network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        !network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
}

internal fun Context.rtcNetworkType(): RtcNetworkType = rtcNetworkState().let {
    if (it.connected) it.type else RtcNetworkType.OFFLINE
}

internal fun Context.rtcBlocker(mode: RtcMediaMode, engine: RtcMediaEngine): String? = mediaBlocker(
    mode, engine.availability().available,
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
    checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED, rtcNetworkType())
