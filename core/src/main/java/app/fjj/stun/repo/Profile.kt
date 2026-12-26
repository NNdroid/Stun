package app.fjj.stun.repo

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.gson.annotations.SerializedName
import java.util.UUID

@Keep
@Entity(tableName = "profiles")
data class Profile(
    @PrimaryKey
    @SerializedName("id")
    var id: String = UUID.randomUUID().toString(),
    @SerializedName("name")
    var name: String = "Default config",
    @SerializedName("sshAddr")
    var sshAddr: String = "185.248.33.40:22",
    @SerializedName("user")
    var user: String = "default-username",
    @SerializedName("pass")
    var pass: String = "default-password",
    @SerializedName("authType")
    var authType: String = AUTH_TYPE_PASSWORD,
    @SerializedName("privateKey")
    var privateKey: String = "",
    @SerializedName("tunnelType")
    var tunnelType: String = TUNNEL_TYPE_RAW,
    @SerializedName("tunnelTlsEnabled")
    var tunnelTlsEnabled: Boolean = true,

    // ICMP Custom tunnel (SSH-over-ICMP)
    @SerializedName("icmpCustomPsk")
    var icmpCustomPsk: String = "",
    @SerializedName("icmpCustomMagic")
    var icmpCustomMagic: String = "",
    @SerializedName("icmpCustomPublicKey")
    var icmpCustomPublicKey: String = "",
    @SerializedName("icmpCustomMtuMode")
    var icmpCustomMtuMode: String = "",
    @SerializedName("icmpCustomMaxPayload")
    var icmpCustomMaxPayload: Int = 0,
    @SerializedName("icmpCustomPaceMS")
    var icmpCustomPaceMS: Int = 0,
    @SerializedName("icmpCustomIdRange")
    var icmpCustomIdRange: String = "",

    @SerializedName("proxyAddr")
    var proxyAddr: String = "185.248.33.40:443",
    @SerializedName("customHost")
    var customHost: String = "tunnel.stun.app",
    @SerializedName("serverName")
    var serverName: String = "tunnel.stun.app",
    @SerializedName("customPath")
    var customPath: String = "/path/to/custom/path",
    @SerializedName("enableCustomPath")
    var enableCustomPath: Boolean = false,
    @SerializedName("proxyAuthRequired")
    var proxyAuthRequired: Boolean = false,
    @SerializedName("proxyAuthToken")
    var proxyAuthToken: String = "",
    @SerializedName("proxyAuthUser")
    var proxyAuthUser: String = "",
    @SerializedName("proxyAuthPass")
    var proxyAuthPass: String = "",
    @SerializedName("httpPayload")
    var httpPayload: String = "CONNECT [host] HTTP/1.1[crlf]Host: [host][crlf][crlf]",
    @SerializedName("type")
    var type: String = "ssh",

    // DNS and Routing Overrides
    @SerializedName("dnsOverride")
    var dnsOverride: Boolean = false,
    @SerializedName("remoteDns")
    var remoteDns: String = SettingsManager.DEFAULT_REMOTE_DNS_SERVER,
    @SerializedName("localDns")
    var localDns: String = SettingsManager.DEFAULT_LOCAL_DNS_SERVER,
    @SerializedName("udpgwVersion")
    var udpgwVersion: String = SettingsManager.DEFAULT_UDPGW_VERSION,
    @SerializedName("udpgwAddr")
    var udpgwAddr: String = SettingsManager.DEFAULT_UDPGW_ADDR,
    @SerializedName("geositeDirect")
    var geositeDirect: String = SettingsManager.DEFAULT_GEOSITE_DIRECT_FLAGS,
    @SerializedName("geoipDirect")
    var geoipDirect: String = SettingsManager.DEFAULT_GEOIP_DIRECT_FLAGS,

    // App Filtering Overrides
    @SerializedName("appFilterOverride")
    var appFilterOverride: Boolean = false,
    @SerializedName("filterApps")
    var filterApps: String = "",
    @SerializedName("filterMode")
    var filterMode: Int = 0, // 0: Disallow, 1: Allow

    // HTTP specific options
    @SerializedName("disableStatusCheck")
    var disableStatusCheck: Boolean = false,

    // Server Fingerprint (SSH)
    @SerializedName("verifyFingerprint")
    var verifyFingerprint: Boolean = false,
    @SerializedName("serverFingerprint")
    var serverFingerprint: String = "",

    // Certificate Fingerprint (TLS/QUIC)
    @SerializedName("verifyCertFingerprint")
    var verifyCertFingerprint: Boolean = false,
    @SerializedName("serverCertFingerprint")
    var serverCertFingerprint: String = "",

    @SerializedName("alpn")
    var alpn: String = "h2,http/1.1",

    // Private key password (stored encrypted)
    @SerializedName("keyPass")
    var keyPass: String = "",

    // DNS Tunnel (SSH-over-DNS) options
    @SerializedName("dnsTunnelDomain")
    var dnsTunnelDomain: String = "",
    @SerializedName("dnsTunnelServers")
    var dnsTunnelServers: String = "",
    @SerializedName("dnsTunnelType")
    var dnsTunnelType: String = "txt",
    @SerializedName("dnsTunnelPublicKey")
    var dnsTunnelPublicKey: String = "",
    @SerializedName("dnsTunnelEDNS0")
    var dnsTunnelEDNS0: Boolean = false,
    // myssh ce76928: dns_custom PSK auth + custom marker (empty = anonymous / SDK default)
    @SerializedName("dnsTunnelPsk")
    var dnsTunnelPsk: String = "",
    @SerializedName("dnsTunnelMarker")
    var dnsTunnelMarker: String = "",

    // KCP (kcptun protocol) tunnel options
    @SerializedName("kcpPassword")
    var kcpPassword: String = "",
    @SerializedName("kcpCrypt")
    var kcpCrypt: String = "aes",
    @SerializedName("kcpMode")
    var kcpMode: String = "",
    @SerializedName("kcpDataShards")
    var kcpDataShards: Int = 10,
    @SerializedName("kcpParityShards")
    var kcpParityShards: Int = 3,
    @SerializedName("kcpSndWnd")
    var kcpSndWnd: Int = 0,
    @SerializedName("kcpRcvWnd")
    var kcpRcvWnd: Int = 0,
    @SerializedName("kcpMtu")
    var kcpMtu: Int = 0,
    @SerializedName("kcpNoComp")
    var kcpNoComp: Boolean = false,
    @SerializedName("kcpSmuxVer")
    var kcpSmuxVer: Int = 0,
    @SerializedName("kcpKeepAlive")
    var kcpKeepAlive: Int = 0,

    // UDP Custom options
    @SerializedName("udpCustomPsk")
    var udpCustomPsk: String = "",
    @SerializedName("udpCustomMagic")
    var udpCustomMagic: String = "UDPC",
    @SerializedName("udpCustomPublicKey")
    var udpCustomPublicKey: String = "",
    @SerializedName("udpCustomPaths")
    var udpCustomPaths: Int = 0,
    @SerializedName("udpCustomSockets")
    var udpCustomSockets: Int = 0,
    @SerializedName("udpCustomSendWindow")
    var udpCustomSendWindow: Int = 0,
    // myssh 152c556: UDP Custom path-MTU 探测 + 最大包长
    @SerializedName("udpCustomMaxPkt")
    var udpCustomMaxPkt: Int = 0,
    @SerializedName("udpCustomMtuProbe")
    var udpCustomMtuProbe: String = "",

    // Legacy shared Noise key retained for old profile/URI compatibility. New profiles
    // use the protocol-specific public-key fields above.
    @SerializedName("noisePublicKey")
    var noisePublicKey: String = "",

    // XHTTP options
    @SerializedName("xhttpChunkSizeKB")
    var xhttpChunkSizeKB: Int = 0,

    // XHTTP downlink transport: ""/auto (SDK adaptive, default), stream, poll
    @SerializedName("xhttpStreamMode")
    var xhttpStreamMode: String = "",

    // Outbound dialer network-interface binding (e.g. wlan0); empty = no binding
    @SerializedName("bindInterface")
    var bindInterface: String = "",

    // Last successful connect timestamp (epoch ms); 0 = never connected on this device
    @SerializedName("lastConnectedAt")
    var lastConnectedAt: Long = 0,

    // Stream heartbeat (h2 family tunnels); 0 = library default
    @SerializedName("heartbeatIntervalMs")
    var heartbeatIntervalMs: Int = 0,
    // myssh 152c556: h2tunnel 出站帧最小填充字节（流量混淆，负数=关闭）
    @SerializedName("paddingMinBytes")
    var paddingMinBytes: Int = 0,
    // myssh 152c556: masque 独有 ALPN 选择（h2/h3/auto）
    @SerializedName("masqueAlpn")
    var masqueAlpn: String = "",

    // Traffic statistics
    @SerializedName("totalTx")
    var totalTx: Long = 0,
    @SerializedName("totalRx")
    var totalRx: Long = 0,

    @SerializedName("sortIndex")
    var sortIndex: Int = 0,

    // 用户备注（连接详情面板「备注」行）。空串 = 未填写，UI 显示 “—”。
    @SerializedName("note")
    var note: String = "",

    // 星标收藏（连接详情面板右上角 ⭐）。纯展示状态，不参与连接/路由逻辑。
    @SerializedName("favorite")
    var favorite: Boolean = false,

    // 来源订阅的**本地 subId**（Subscription.subId）。手动添加的节点恒为空串；
    // 订阅同步导入/更新时盖戳。空串 = 手动节点。
    //
    // 为什么存 subId 而不是 URL：URL 是订阅表里的**可变字段**，换域名 / 服务商迁移时 URL 会变，
    // 用 URL 关联会让节点的"来源"在改 URL 的一瞬间全部失联 —— 来源徽标丢掉、删订阅时不再清理
    // 它们、订阅缩水时不再剔除。subId 创建后永不改变，所以关联不再随 URL 漂移。
    //
    // ⚠️ v25 迁移**不回填**本列（见 AppDatabase.MIGRATION_24_25）：老数据里只有 URL、没有 subId，
    // 而 Room 迁移读不到 SharedPreferences，所以历史订阅节点的 subId 一律置空串 = 暂时按手动节点对待。
    // 下一次同步会按节点 id 命中同一条记录并**重新盖戳**（syncSingle 的 update 分支同样写来源字段），
    // 归属自动恢复；只有"升级前就已从订阅下架、且未收藏"的节点会永久留在手动节点里。
    // 纯元数据，不参与 VpnConfigBuilder 的任何连接参数。
    @SerializedName("subId")
    var subId: String = "",

    // ── myssh 24195a2 新增的 xhttp 调优项 ──────────────────────────────
    // ⚠️ 必须留在实体末尾：AppDatabase.PROFILES_V26_COLUMN_DEFS 是
    // "v25 清单 + 这三列"，Room 的 createSql 按声明顺序生成。挪到中间会让
    // 迁移建表语句与 26.json 逐字不一致（SubscriptionSchemaPinTest 会红）。
    // xhttp 帧填充规则（"400-600" / "23:120-200,400:400-600" / "off"）；
    // 空串 = SDK 默认。进程级策略，每次 Start 由 myssh 重新声明。
    @SerializedName("xhttpPadding")
    var xhttpPadding: String = "",

    // 可靠发送窗口（MiB）；0 = SDK 默认 8，显式范围 1-64。
    @SerializedName("xhttpWindowSizeMB")
    var xhttpWindowSizeMB: Int = 0,

    // 并发会话上限；<=0 = SDK 默认 2000。
    @SerializedName("xhttpMaxConns")
    var xhttpMaxConns: Int = 0,

    // Presentation metadata only; image bytes are stored outside SQLite.
    @SerializedName("iconType")
    var iconType: String = ICON_TYPE_DEFAULT,
    @SerializedName(value = "iconValue", alternate = ["iconUrl"])
    var iconValue: String = "",

    // Per-node card appearance. Image bytes are stored in app-private content-addressed files.
    @SerializedName("backgroundType")
    var backgroundType: String = BACKGROUND_TYPE_DEFAULT,
    @SerializedName("backgroundColor")
    var backgroundColor: String = "#263449",
    @SerializedName("backgroundColorEnd")
    var backgroundColorEnd: String = "#111827",
    @SerializedName("backgroundGradientAngle")
    var backgroundGradientAngle: Int = 135,
    @SerializedName(value = "backgroundImageHash", alternate = ["backgroundImageUrl"])
    var backgroundImageHash: String = "",
    // Normalized image focal point; 0.5/0.5 keeps the historical centerCrop behavior.
    @SerializedName("backgroundFocusX")
    var backgroundFocusX: Float = 0.5f,
    @SerializedName("backgroundFocusY")
    var backgroundFocusY: Float = 0.5f,

    // Concurrent v6 Poll HTTP requests per session; 0 = SDK default (8), explicit range 1-32 (1 = serial).
    @SerializedName("xhttpMaxConcurrentPollRequests")
    var xhttpMaxConcurrentPollRequests: Int = 0,

    // Outbound network transport preference ("auto", "cellular", "wifi", "ethernet", "usb").
    // Non-"auto" values strictly lock outbound sockets to that transport with no silent fallback.
    @SerializedName("outboundNetworkMode")
    var outboundNetworkMode: String = OUTBOUND_NETWORK_AUTO,

    // ECMP TCP source-port racing count for TCP-based primary tunnels (0/1 = off, 2-16 = ports).
    @SerializedName("ecmpRaceCount")
    var ecmpRaceCount: Int = 0
) : java.io.Serializable {
    /** Whether this profile's primary tunnel connection uses TCP (and supports ECMP source-port racing). */
    fun isTcpTunnelType(): Boolean = isTcpTunnelType(tunnelType)

    companion object {
        // myssh 4735512：类型收敛为 13 个，TLS 由 tunnelTlsEnabled 开关控制。
        // 旧别名（base/tls/ws/wss/h2c/grpcc/xhttpc/wt）已从 myssh 删除，勿再使用。
        const val TUNNEL_TYPE_RAW = "raw"
        const val TUNNEL_TYPE_WEBSOCKET = "websocket"
        const val TUNNEL_TYPE_HTTP = "http"
        const val TUNNEL_TYPE_H2 = "h2"
        const val TUNNEL_TYPE_QUIC = "quic"
        const val TUNNEL_TYPE_GRPC = "grpc"
        const val TUNNEL_TYPE_H3 = "h3"
        const val TUNNEL_TYPE_MASQUE = "masque"
        const val TUNNEL_TYPE_WEBTRANSPORT = "webtransport"
        const val TUNNEL_TYPE_XHTTP = "xhttp"
        const val TUNNEL_TYPE_DNS = "dns_custom"
        const val TUNNEL_TYPE_KCP = "kcptun"
        const val TUNNEL_TYPE_UDP_CUSTOM = "udp_custom"
        const val TUNNEL_TYPE_ICMP_CUSTOM = "icmp_custom"

        const val ICON_TYPE_DEFAULT = "default"
        const val ICON_TYPE_EMOJI = "emoji"
        const val ICON_TYPE_IMAGE = "image"
        const val ICON_TYPE_URL = "url"

        const val BACKGROUND_TYPE_DEFAULT = "default"
        const val BACKGROUND_TYPE_SOLID = "solid"
        const val BACKGROUND_TYPE_GRADIENT = "gradient"
        const val BACKGROUND_TYPE_IMAGE = "image"
        const val BACKGROUND_TYPE_URL = "url"

        const val AUTH_TYPE_PASSWORD = "password"
        const val AUTH_TYPE_PRIVATEKEY = "privatekey"

        const val OUTBOUND_NETWORK_AUTO = "auto"
        const val OUTBOUND_NETWORK_CELLULAR = "cellular"
        const val OUTBOUND_NETWORK_WIFI = "wifi"
        const val OUTBOUND_NETWORK_ETHERNET = "ethernet"
        const val OUTBOUND_NETWORK_USB = "usb"

        fun getAllOutboundNetworkModes(): List<String> = listOf(
            OUTBOUND_NETWORK_AUTO,
            OUTBOUND_NETWORK_CELLULAR,
            OUTBOUND_NETWORK_WIFI,
            OUTBOUND_NETWORK_ETHERNET,
            OUTBOUND_NETWORK_USB,
        )

        fun normalizeOutboundNetworkMode(raw: String?): String =
            when (raw?.trim()?.lowercase()) {
                "", OUTBOUND_NETWORK_AUTO -> OUTBOUND_NETWORK_AUTO
                OUTBOUND_NETWORK_CELLULAR, "mobile", "data" -> OUTBOUND_NETWORK_CELLULAR
                OUTBOUND_NETWORK_WIFI, "wi-fi", "wlan" -> OUTBOUND_NETWORK_WIFI
                OUTBOUND_NETWORK_ETHERNET, "eth", "wired" -> OUTBOUND_NETWORK_ETHERNET
                OUTBOUND_NETWORK_USB -> OUTBOUND_NETWORK_USB
                else -> raw?.trim()?.lowercase().orEmpty()
            }

        fun isStrictOutboundNetworkMode(raw: String?): Boolean =
            normalizeOutboundNetworkMode(raw) != OUTBOUND_NETWORK_AUTO

        /**
         * masque 承载 ALPN 归一（含已废弃历史别名的平滑迁移）。
         *
         * myssh/h2tunnel SDK 侧只有 `""`(auto) / `"h3"` / `"h2"` 三个合法取值
         * （transport_masque_client.go 定义，client_api.go 按严格字符串相等校验，
         * 不做逗号拆分）。配置面历史上曾把 `"h3,h2"` / `"h2,h3"` 当作 auto 的别名，
         * 但这两个写法并不表达 SDK 支持的任何能力（不存在「优先级排序」这一语义），
         * 已从下拉选项、校验、错误文案与文档中一并移除。
         *
         * 此处负责把旧存档里残留的这两个值归一到 `"auto"`：既避免旧节点被 SDK 拒绝
         * 而连不上，也让下次保存把脏值写回干净值。空串/auto 同样返回 `"auto"`。
         *
         * 比较前先 trim + 转小写 + 去掉内部空格，与 Go 侧 normalizeMasqueALPN 的归一
         * 口径保持一致（否则 "H3, H2" 这类写法会漏判成"未知值"而透传给 SDK）。
         */
        fun normalizeMasqueAlpn(raw: String): String {
            val key = raw.trim().lowercase().replace(" ", "")
            return when (key) {
                "", "auto", "h3,h2", "h2,h3" -> "auto"
                else -> raw.trim()
            }
        }

        fun getAllTunnelTypes() = arrayOf(
            TUNNEL_TYPE_RAW,
            TUNNEL_TYPE_WEBSOCKET,
            TUNNEL_TYPE_HTTP,
            TUNNEL_TYPE_H2,
            TUNNEL_TYPE_QUIC,
            TUNNEL_TYPE_GRPC,
            TUNNEL_TYPE_H3,
            TUNNEL_TYPE_MASQUE,
            TUNNEL_TYPE_WEBTRANSPORT,
            TUNNEL_TYPE_XHTTP,
            TUNNEL_TYPE_DNS,
            TUNNEL_TYPE_KCP,
            TUNNEL_TYPE_UDP_CUSTOM,
            TUNNEL_TYPE_ICMP_CUSTOM
        )

        fun isTcpTunnelType(tunnelType: String?): Boolean = tunnelType in setOf(
            TUNNEL_TYPE_RAW,
            TUNNEL_TYPE_WEBSOCKET,
            TUNNEL_TYPE_HTTP,
            TUNNEL_TYPE_H2,
            TUNNEL_TYPE_GRPC,
            TUNNEL_TYPE_XHTTP,
        )
    }
}
