// SPDX-License-Identifier: AGPL-3.0-or-later
package cn.tolike.watchmusic

import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

internal object LxNetwork {
    private val publicDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            Dns.SYSTEM.lookup(hostname).filter(::isPublic).ifEmpty {
                throw UnknownHostException("本地插件仅可访问公开音源")
            }
    }

    val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .dns(publicDns)
        .followSslRedirects(true)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            url(chain.request().url.toString())
            chain.proceed(chain.request())
        }
        .build()

    val withoutRedirects = client.newBuilder().followRedirects(false).build()

    fun url(value: String): HttpUrl {
        val url = value.takeIf { it.length <= 8192 }?.toHttpUrlOrNull()
        require(url != null && ((url.isHttps && url.port == 443) || (url.scheme == "http" && url.port == 80)) &&
            url.username.isEmpty() && url.password.isEmpty() &&
            url.host != "localhost" && !url.host.endsWith(".localhost") &&
            !url.host.endsWith(".local") && !DeviceIdentity.official(url)) {
            "插件地址必须是第三方公开 HTTP(S) 音源"
        }
        // OkHttp bypasses DNS for literal addresses, so check those here too.
        if (':' in url.host || url.host.all { it.isDigit() || it == '.' }) {
            require(isPublic(InetAddress.getByName(url.host))) { "音源地址不是公开网络" }
        }
        return url
    }

    private fun isPublic(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress) return false
        val bytes = address.address
        val first = bytes[0].toInt() and 255
        val second = bytes[1].toInt() and 255
        return if (bytes.size == 4) {
            first in 1..223 && !(first == 100 && second in 64..127) &&
                !(first == 192 && second in setOf(0, 88)) &&
                !(first == 198 && second in 18..19)
        } else {
            first in 0x20..0x3f && !(first == 0x20 && second == 0x02) &&
                !(first == 0x20 && second == 0x01 && bytes[2] == 0.toByte())
        }
    }
}
