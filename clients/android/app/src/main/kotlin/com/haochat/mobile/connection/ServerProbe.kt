package com.haochat.mobile.connection

import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal enum class ProbeResult(val label: String) {
    OK("接口回显正常。请向管理员核对完整域名，这项检查无法证明企业身份。"),
    ADDRESS("只支持 HTTPS 域名根地址，可带端口。请去掉路径、参数和账号信息。"),
    TLS("证书验证或安全连接失败，请核对域名和证书。"),
    DNS("无法解析域名，请检查网络和隧道地址。"),
    TIMEOUT("连接超时，请确认服务和隧道运行正常。"),
    REDIRECT("服务要求重定向，请直接填写最终的 HTTPS 地址。"),
    UNEXPECTED("响应不符合 HaoChat 接口约定，请确认转发目标。"),
    UNAVAILABLE("服务不可用，请检查运行状态和入口访问规则。"),
}

/** Separate anonymous transport. Never share login headers, cookies, tickets or device IDs. */
internal object ServerProbe {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(8, TimeUnit.SECONDS).build()

    fun check(input: String): ProbeResult {
        val origin = testServerOrigin(input) ?: return ProbeResult.ADDRESS
        return echo(origin)
    }

    internal fun echo(origin: String): ProbeResult {
        val challenge = UUID.randomUUID().toString()
        val request = Request.Builder().url(origin + "api/v1/system/echo")
            .header("X-Request-Id", challenge)
            .post(JSONObject().put("message", challenge).toString().toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code in 300..399) return ProbeResult.REDIRECT
                if (response.code != 200) return ProbeResult.UNAVAILABLE
                val body = response.body ?: return ProbeResult.UNEXPECTED
                if (response.headers("X-Request-Id") != listOf(challenge) || response.headers("Content-Type").size != 1 ||
                    body.contentType()?.type != "application" ||
                    body.contentType()?.subtype != "json" || body.contentLength() > 2048 || body.source().request(2049)) {
                    return ProbeResult.UNEXPECTED
                }
                // This endpoint returns exactly one UUID field. Reject duplicate keys and trailing data.
                val echo = Regex("""\s*\{\s*"message"\s*:\s*"$challenge"\s*}\s*""")
                if (echo.matches(body.source().readUtf8())) ProbeResult.OK else ProbeResult.UNEXPECTED
            }
        } catch (_: SSLException) {
            ProbeResult.TLS
        } catch (_: UnknownHostException) {
            ProbeResult.DNS
        } catch (_: InterruptedIOException) {
            ProbeResult.TIMEOUT
        } catch (_: IOException) {
            ProbeResult.UNAVAILABLE
        }
    }
}
