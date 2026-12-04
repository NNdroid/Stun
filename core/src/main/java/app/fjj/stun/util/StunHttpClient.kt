package app.fjj.stun.util

import android.content.Context
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.service.TProxyPorts
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * 应用内全局唯一 OkHttpClient —— WebDAV、订阅拉取等所有 HTTP 需要共用同一个实例。
 *
 * 配置刻意与历史 WebDavClient 保持一致（10s 连接 / 20s 读 / 跟随 3xx / 失败重试），
 * 并复用 WebDAV 的 debug 网络拦截器（release 变体为空列表，零开销），
 * 这样把 WebDavClient 也改指本实例后，行为与改动前完全一致，真正做到「应用内全局同一个」。
 *
 * UA 可由调用方经 [userAgent] 指定（订阅拉取用它；WebDAV 仍用自身 UA 常量）。
 */
object StunHttpClient {

    @Volatile private var appContext: Context? = null

    /**
     * 必须由各产品形态的 Application.onCreate 调用。保留 applicationContext，
     * 让共享 OkHttpClient 能按当前服务状态动态决定是否走本地 SOCKS5。
     */
    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * URLConnection companion for the GeoIP/GeoSite downloader. It uses the same live routing
     * decision as OkHttp, so sidecar and payload downloads cannot silently bypass the tunnel.
     */
    fun openConnection(url: String): java.net.URLConnection {
        val uri = URI(url)
        val proxy = tunnelProxySelector.select(uri).firstOrNull() ?: Proxy.NO_PROXY
        return if (proxy == Proxy.NO_PROXY) java.net.URL(url).openConnection()
        else java.net.URL(url).openConnection(proxy)
    }

    private val tunnelProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val target = uri ?: return listOf(Proxy.NO_PROXY)
            if (target.scheme != "http" && target.scheme != "https") return listOf(Proxy.NO_PROXY)
            val host = target.host?.trim('[', ']')?.lowercase() ?: return listOf(Proxy.NO_PROXY)
            if (isLocalOrPrivateHost(host)) return listOf(Proxy.NO_PROXY)

            val context = appContext ?: return listOf(Proxy.NO_PROXY)
            if (StunRepository.vpnState.value != VpnState.CONNECTED) return listOf(Proxy.NO_PROXY)

            val port = if (SettingsManager.getServiceMode(context) == SettingsManager.SERVICE_MODE_TPROXY) {
                TProxyPorts.TProxy.SOCKS
            } else {
                TProxyPorts.VPN.SOCKS
            }
            return listOf(LocalSocks5Proxy.create(context, port))
        }

        override fun connectFailed(uri: URI?, sa: java.net.SocketAddress?, ioe: java.io.IOException?) {
            // 不回退直连：代理已连接但 SOCKS 不可用时应显式失败，避免订阅/备份悄悄泄漏到物理网络。
        }
    }

    internal fun isLocalOrPrivateHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") ||
            host.endsWith(".local") || host.endsWith(".lan") ||
            host.endsWith(".home.arpa") || host.endsWith(".internal")
        ) return true

        // 只解析字面量 IP，绝不在 ProxySelector.select() 中触发阻塞 DNS 查询。
        val looksLikeIp = host.contains(':') || (
            host.matches(Regex("[0-9.]+")) && host.count { it == '.' } == 3
        )
        if (!looksLikeIp) return false
        return try {
            val address = InetAddress.getByName(host)
            val bytes = address.address
            val ipv6UniqueLocal = bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC
            address.isAnyLocalAddress || address.isLoopbackAddress ||
                address.isLinkLocalAddress || address.isSiteLocalAddress ||
                address.isMulticastAddress || ipv6UniqueLocal
        } catch (_: Exception) {
            false
        }
    }

    /** 可指定的 User-Agent；订阅拉取默认用它。 */
    @Volatile
    var userAgent: String = "Stun-Android/3.0.0"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .proxySelector(tunnelProxySelector)
            .apply { webDavNetworkInterceptors().forEach { addNetworkInterceptor(it) } }
            .build()
    }
}
