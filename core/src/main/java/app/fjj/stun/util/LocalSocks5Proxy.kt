package app.fjj.stun.util

import android.content.Context
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.service.TProxyPorts
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy

/**
 * Creates an explicit loopback SOCKS5 proxy for app-owned requests.
 *
 * The Android VPN builder excludes this app to prevent VPN socket recursion. Features that
 * intentionally need the tunnel must therefore connect to the local myssh SOCKS listener.
 */
internal object LocalSocks5Proxy {
    private val lock = Any()
    @Volatile private var installed = false

    fun create(context: Context, port: Int): Proxy {
        installAuthenticator(context.applicationContext, port)
        return Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
    }

    private fun installAuthenticator(context: Context, port: Int) {
        if (!SettingsManager.isSocks5AuthEnabled(context) || installed) return
        synchronized(lock) {
            if (!SettingsManager.isSocks5AuthEnabled(context) || installed) return
            Authenticator.setDefault(object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication? {
                    val host = requestingHost ?: return null
                    val loopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
                    if (!loopback || (requestingPort != TProxyPorts.VPN.SOCKS && requestingPort != TProxyPorts.TProxy.SOCKS) ||
                        !SettingsManager.isSocks5AuthEnabled(context)
                    ) return null
                    return PasswordAuthentication(
                        SettingsManager.getSocks5AuthUser(context),
                        SettingsManager.getSocks5AuthPass(context).toCharArray()
                    )
                }
            })
            installed = true
        }
    }
}
