package app.fjj.stun.repo

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import android.content.SharedPreferences
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import app.fjj.stun.backup.SettingsBackupCodec
import app.fjj.stun.util.KeystoreUtils
import app.fjj.stun.util.StunHttpClient
import kotlin.concurrent.thread

object SettingsManager {
    private const val TAG = "SettingsManager"
    private const val PREF_NAME = "stun_settings"

    /**
     * 设备态库：**永不参与云备份**。
     * 把「只属于本机」的状态物理隔离在这里，备份链路就再也不用维护排除清单 ——
     * 以后新增设备态字段直接写这个库即可，零改动。
     */
    private const val DEVICE_PREF_NAME = "stun_device_state"
    private const val KEY_DEVICE_STATE_MIGRATED = "device_state_migrated_v1"

    /** [ensureWebDavScopeKeyMigrated] 的一次性标志位。 */
    private const val KEY_WEBDAV_SCOPE_KEY_MIGRATED = "webdav_scope_key_migrated_v1"

    private const val KEY_LOG_LEVEL = "log_level"
    private const val KEY_REMOTE_DNS_SERVER = "remote_dns_server"
    private const val KEY_LOCAL_DNS_SERVER = "local_dns_server"
    private const val KEY_UDPGW_VERSION = "udpgw_version"
    private const val KEY_UDPGW_ADDR = "udpgw_addr"
    private const val KEY_SELECTED_PROFILE_ID = "selected_profile_id"
    
    private const val KEY_GEOSITE_URL = "geosite_url"
    private const val KEY_GEOIP_URL = "geoip_url"

    // 地球（连接详情 3D 视图）用的 City 级地理库。
    // 与上面的 geoip.dat **不是一回事**：那份只给 Go 侧做分流（国家 + CIDR，无坐标），
    // 这份要带经纬度给 Kotlin 侧画点。两份文件、两套 URL，别互相顶掉。
    private const val KEY_GEO_CITY_IPV4_URL = "geo_city_ipv4_url"
    private const val KEY_GEO_CITY_IPV6_URL = "geo_city_ipv6_url"
    private const val KEY_GEO_ASN_IPV4_URL = "geo_asn_ipv4_url"
    private const val KEY_GEO_ASN_IPV6_URL = "geo_asn_ipv6_url"
    private const val KEY_UPDATE_INTERVAL = "update_interval"
    private const val KEY_GEOSITE_DIRECT = "geosite_direct"
    private const val KEY_GEOIP_DIRECT = "geoip_direct"
    // UDP 会话上限与空闲回收。SOCKS5 的直连/UDPGW 会话按「客户端四元组 → 目标」
    // 建，局域网组播发现、mDNS、NAT 打洞每换一个源端口就是一条新会话；上限与
    // 空闲窗口是压住连接数的唯一旋钮（引擎默认 1024 条 / 60s）。
    private const val KEY_UDP_MAX_SESSIONS = "udp_max_sessions"
    private const val KEY_UDP_IDLE_TIMEOUT_SEC = "udp_idle_timeout_sec"
    private const val KEY_LAST_UPDATE_TIME = "last_update_time"
    private const val KEY_FILTER_APPS = "filter_apps"
    private const val KEY_FILTER_MODE = "filter_mode"
    private const val KEY_SERVICE_MODE = "service_mode"
    private const val KEY_LANGUAGE = "language"

    // 桌面图标外观（设置页「图标外观」）。存通用库而不是设备态库：这是用户偏好，
    // 跨设备云备份有意义；在 [webDavSettingsSnapshot] 里它只是普通字符串，无需特判。
    private const val KEY_ICON_THEME = "icon_theme"
    const val ICON_THEME_DEFAULT = "default"
    const val ICON_THEME_AURORA = "aurora"
    const val ICON_THEME_OCEAN = "ocean"
    const val ICON_THEME_MINT = "mint"
    const val ICON_THEME_GRAPE = "grape"
    const val DEFAULT_ICON_THEME = ICON_THEME_DEFAULT

    /** 合法取值全集。云端快照可能带回不认识的值，读端一律兜回默认（见 [getIconTheme]）。 */
    val ICON_THEMES: Set<String> = setOf(
        ICON_THEME_DEFAULT,
        ICON_THEME_AURORA,
        ICON_THEME_OCEAN,
        ICON_THEME_MINT,
        ICON_THEME_GRAPE
    )

    private const val KEY_SHOW_NOTIFICATION_SPEED = "show_notification_speed"

    // 保活开关（Web 控制台「保活与后台」卡片）。默认关：两条路径都会在设备上动手脚
    // （service.d 往 /data/adb 写脚本 / Shizuku 反复改省电豁免），必须用户显式开。
    private const val KEY_MAGISK_SERVICE_D_ENABLED = "magisk_service_d_enabled"
    private const val KEY_SHIZUKU_KEEPALIVE_ENABLED = "shizuku_keepalive_enabled"

    // 「这台设备上 Web 控制台曾经成功启动过」的粘滞标记（**只置位，永不清除**）。
    // 保活 worker 靠它决定要不要把 WebServer 拉起来：电视端 MainActivity 每次都启 WebServer
    // ⇒ 标记为 true；而手机端从来不起 WebServer ⇒ 标记恒 false ⇒ 保活不会在手机上
    // 凭空开一个 5858 监听端口（那等于无端多暴露一个攻击面）。
    // 刻意不做成「当前是否在运行」：2026-10 起 TV/车机的 onDestroy **不再** stop WebServer
    //（界面关了，WebUI 与手机远控在进程存活期间仍要可访问），运行态会出现「刚启动还没
    // bind 完成」的空窗；若标记跟着运行态走，空窗里的一次误读就会让保活放弃把服务拉回来。
    // 粘滞标记表达的是这台设备的运维意图，而保活要的恰恰就是它。
    private const val KEY_WEB_CONSOLE_EVER_STARTED = "web_console_ever_started"
    // TV boot policy is device-local and must never be restored from a cloud backup.
    private const val KEY_WEB_CONSOLE_BOOT_AUTOSTART = "web_console_boot_autostart"
    private const val KEY_PROXY_BOOT_AUTO_START = "proxy_boot_auto_start"
    private const val KEY_PROXY_BOOT_AUTO_START_RESULT = "proxy_boot_auto_start_result"

    // ── 远程控制监听面（本机角色，两个都是设备态）──
    // 刻意放进 [DEVICE_PREF_NAME] 而不是 `stun_settings`：后者全量参与 WebDAV 云备份
    // （见 [webDavSettingsSnapshot]），而"这台设备要不要挂前台服务常驻""这台设备要不要
    // 对外开同步服务"都是设备本地的运维意图 —— 同步到另一台机器毫无意义，更糟的是
    // 可能在那边凭空多开监听端口。写进设备态库后由备份链路从结构上排除，不需要维护排除清单。
    // 默认都是 true：TV/Car 这类被控端的唯一价值就是常驻可连，关掉要用户显式表态。
    private const val KEY_REMOTE_CONTROL_KEEPALIVE = "remote_control_keepalive"
    private const val KEY_REMOTE_SYNC_ENABLED = "remote_sync_enabled"

    // 带宽测速（下行/上行）配置项：默认走 Cloudflare speed 端点，可在设置中覆盖
    private const val KEY_SPEED_TEST_DOWN_URL = "speed_test_down_url"
    private const val KEY_SPEED_TEST_UP_URL = "speed_test_up_url"
    private const val KEY_SPEED_TEST_DOWN_BYTES = "speed_test_down_bytes"
    private const val KEY_SPEED_TEST_UP_BYTES = "speed_test_up_bytes"
    private const val KEY_SPEED_TEST_TIMEOUT_MS = "speed_test_timeout_ms"

    // Web Console Authentication Modes
    const val WEB_AUTH_MODE_RANDOM = 0     // 每次启动随机生成 (Random on Start)
    const val WEB_AUTH_MODE_PERMANENT = 1  // 永久固定生成一次 (Permanent Token)
    const val WEB_AUTH_MODE_CUSTOM = 2     // 自定义密码 (Custom Token)
    const val WEB_AUTH_MODE_DISABLED = 3   // 关闭认证 (局域网免Token访问)

    private const val KEY_WEB_AUTH_MODE = "web_auth_mode"
    private const val KEY_WEB_PERMANENT_TOKEN = "web_permanent_token"
    private const val KEY_WEB_CUSTOM_TOKEN = "web_custom_token"

    const val SERVICE_MODE_VPN = 0
    const val SERVICE_MODE_TPROXY = 1

    private const val KEY_MCP_SERVER_ENABLED = "mcp_server_enabled"
    private const val KEY_MCP_SERVER_PORT = "mcp_server_port"
    const val DEFAULT_MCP_SERVER_PORT = 37180

    const val DEFAULT_LOG_LEVEL = "INFO"
    const val DEFAULT_REMOTE_DNS_SERVER = "doh://8.8.8.8/dns-query"
    const val DEFAULT_LOCAL_DNS_SERVER = "doh://223.5.5.5/dns-query"
    const val DEFAULT_UDPGW_VERSION = "tun2proxy"
    const val DEFAULT_UDPGW_ADDR = "127.0.0.1:7300"
    const val DEFAULT_GEOSITE_URL = "https://cdn.jsdelivr.net/gh/Loyalsoldier/v2ray-rules-dat@release/geosite.dat"
    const val DEFAULT_GEOIP_URL = "https://cdn.jsdelivr.net/gh/Loyalsoldier/v2ray-rules-dat@release/geoip.dat"

    // 地球离线地理库（sapics 的 City 级 mmdb，派生自 GeoLite2 → **CC BY-SA 4.0，展示处需署名**）。
    // 双栈各一份且互不通用（实测 IPv4 库查不了 IPv6 地址、反之也查不到），所以两份都要。
    // 默认走 GitHub Release：国内不通时在设置里换镜像即可（URL 可配就是为这个留的）。
    const val GEO_CITY_IPV4_FILE = "geoip-city-ipv4.mmdb"
    const val GEO_CITY_IPV6_FILE = "geoip-city-ipv6.mmdb"
    const val GEO_ASN_IPV4_FILE = "geoip-asn-ipv4.mmdb"
    const val GEO_ASN_IPV6_FILE = "geoip-asn-ipv6.mmdb"
    const val DEFAULT_GEO_CITY_IPV4_URL =
        "https://github.com/sapics/ip-location-db/releases/download/latest/geolite2-city-ipv4.mmdb"
    const val DEFAULT_GEO_CITY_IPV6_URL =
        "https://github.com/sapics/ip-location-db/releases/download/latest/geolite2-city-ipv6.mmdb"
    const val DEFAULT_GEO_ASN_IPV4_URL =
        "https://github.com/sapics/ip-location-db/releases/download/latest/dbip-asn-ipv4.mmdb"
    const val DEFAULT_GEO_ASN_IPV6_URL =
        "https://github.com/sapics/ip-location-db/releases/download/latest/dbip-asn-ipv6.mmdb"

    /** 地理库下载：几十兆的东西，连接卡住不能把界面永远挂在"下载中"。 */
    private const val DOWNLOAD_CONNECT_TIMEOUT_MS = 15_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 30_000

    /** 进度回调最小步长，避免每读 64KB 就发一次 UI 更新。 */
    private const val DOWNLOAD_PROGRESS_STEP_BYTES = 256L * 1024L

    /**
     * 规则文件摘要 sidecar 的后缀。规则重建时 sidecar 与文件一同发布，所以它是判断一次
     * 下载是否完整可信的权威依据（见 [downloadRuleFile]）。
     */
    private const val SHA256_SIDECAR_SUFFIX = ".sha256sum"

    /** sidecar 正文的上限：4 KiB 已是合理行数上限的 ~50 倍，多读只为防御性截断。 */
    private const val SHA256_SIDECAR_MAX_BYTES = 4096

    /** 校验和不匹配时的最大尝试次数（含首次），见 [downloadRuleFile] 里的说明。 */
    private const val RULE_DOWNLOAD_MAX_ATTEMPTS = 2

    const val DEFAULT_UPDATE_INTERVAL = 86400L // 24 hours
    const val DEFAULT_GEOSITE_DIRECT_FLAGS = "cn,apple"
    const val DEFAULT_GEOIP_DIRECT_FLAGS = "cn,private"

    // 0 = 交给 myssh 引擎内置默认（1024 条并发会话 / 60s 空闲）。留 0 而不是写死
    // 1024/60，是为了引擎改默认值时不用跟着改 App。
    const val DEFAULT_UDP_MAX_SESSIONS = 0
    const val DEFAULT_UDP_IDLE_TIMEOUT_SEC = 0

    // 与 myssh 的 validatePerformanceConfig 对齐：越界会让 proxy.start 直接失败，
    // 所以保存前先在 UI 层拦住，而不是等连接建立时报错。
    const val UDP_MAX_SESSIONS_MIN = 0
    const val UDP_MAX_SESSIONS_MAX = 65536
    const val UDP_IDLE_TIMEOUT_SEC_MIN = 0
    const val UDP_IDLE_TIMEOUT_SEC_MAX = 86400

    const val DEFAULT_SPEED_TEST_DOWN_URL = "https://speed.cloudflare.com/__down?bytes=10485760"
    const val DEFAULT_SPEED_TEST_UP_URL = "https://speed.cloudflare.com/__up"
    const val DEFAULT_SPEED_TEST_DOWN_BYTES = 10485760L // 10 MiB 下行样本，低速节点也能在阶段超时内完成
    const val DEFAULT_SPEED_TEST_UP_BYTES = 10485760L    // 10 MiB 上行样本
    const val DEFAULT_SPEED_TEST_TIMEOUT_MS = 30000L

    /** 可迁移设置库（全量参与云备份）。 */
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    /** 设备态库原始句柄（不触发迁移，避免自递归）。 */
    private fun getDevicePrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(DEVICE_PREF_NAME, Context.MODE_PRIVATE)
    }

    /**
     * 设备态读写的统一入口：保证一次性迁移已执行。
     * 迁移后这里只是「一次内存标记读」，几乎零成本；谁先碰设备态谁负责触发，
     * 因此不依赖 Application 在什么时机初始化。
     */
    private fun devicePrefs(context: Context): SharedPreferences {
        ensureDeviceStateMigrated(context)
        return getDevicePrefs(context)
    }

    /**
     * 设备态库的对外入口，供「只属于本机、绝不参与云备份」的状态使用
     * （例如出口 IP 探测结果：换机后毫无意义，且属于隐私数据）。
     *
     * 有意开放而不是让调用方各自 new 一个 prefs 文件：设备态写进这个库，
     * 备份链路从结构上就覆盖不到，永远不需要维护排除清单。
     */
    fun deviceState(context: Context): SharedPreferences = devicePrefs(context)

    /**
     * 一次性迁移清单：这几个键历史上存在 `stun_settings` 里，现已归属设备态库。
     *
     * 这是**冻结的迁移常量**，不是需要长期维护的分类清单 —— 迁移跑完后它不再变化。
     * 以后新增设备态字段请直接写 [getDevicePrefs]，**不要**往这里加。
     */
    private val LEGACY_DEVICE_LOCAL_KEYS = listOf(
        KEY_SELECTED_PROFILE_ID, KEY_LAST_UPDATE_TIME, KEY_WEBDAV_LAST, KEY_WEBDAV_PIN,
    )

    /**
     * 把历史遗留的设备态键从 `stun_settings` 搬到 `stun_device_state`。
     *
     * 幂等：首次之后只是一次内存读。顺序上先 `commit()` 新库、成功后再从旧库删除，
     * 保证任何时刻都不会出现「两处都没有」。若只需删除旧值而新库已有值，则跳过不覆盖。
     */
    private fun ensureDeviceStateMigrated(context: Context) {
        val device = getDevicePrefs(context)
        if (device.getBoolean(KEY_DEVICE_STATE_MIGRATED, false)) return

        val legacy = getPrefs(context)
        val legacyAll = legacy.all
        val editor = device.edit()
        LEGACY_DEVICE_LOCAL_KEYS.forEach { key ->
            if (device.contains(key)) return@forEach
            when (val value = legacyAll[key]) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                else -> Unit
            }
        }
        editor.putBoolean(KEY_DEVICE_STATE_MIGRATED, true)
        if (editor.commit()) {
            legacy.edit { LEGACY_DEVICE_LOCAL_KEYS.forEach { remove(it) } }
            StunLogger.i(TAG, "Device-scoped settings migrated to $DEVICE_PREF_NAME (removed from backup snapshot)")
        }
    }

    /**
     * 一次性迁移：同步范围键从可迁移库（`stun_settings`）搬进设备态库。
     *
     * 不并入 [ensureDeviceStateMigrated]：那个的标志位在存量机器上已置位、永远不会再跑，
     * 且 [LEGACY_DEVICE_LOCAL_KEYS] 是冻结的迁移常量。这个键是「设备态新增于迁移之后」的
     * 特例 —— 它随未提交的新功能上线，存量安装的旧值还在可迁移库里，会被自己的快照同步
     * 覆盖（见 [KEY_WEBDAV_SYNC_SECTIONS] 的自指论证），必须搬走并从导出里摘除。
     *
     * 幂等：标志位置位后只是一次内存读。旧库有值而新库已有值时，跳过不覆盖、只删旧值。
     */
    private fun ensureWebDavScopeKeyMigrated(context: Context) {
        val device = getDevicePrefs(context)
        if (device.getBoolean(KEY_WEBDAV_SCOPE_KEY_MIGRATED, false)) return

        val legacy = getPrefs(context)
        if (legacy.contains(KEY_WEBDAV_SYNC_SECTIONS)) {
            if (!device.contains(KEY_WEBDAV_SYNC_SECTIONS)) {
                device.edit {
                    putString(KEY_WEBDAV_SYNC_SECTIONS, legacy.getString(KEY_WEBDAV_SYNC_SECTIONS, "") ?: "")
                }
            }
            legacy.edit { remove(KEY_WEBDAV_SYNC_SECTIONS) }
            StunLogger.i(TAG, "WebDAV sync sections migrated to $DEVICE_PREF_NAME (excluded from snapshot)")
        }
        device.edit { putBoolean(KEY_WEBDAV_SCOPE_KEY_MIGRATED, true) }
    }

    fun getLogLevel(context: Context): String = getPrefs(context).getString(KEY_LOG_LEVEL, DEFAULT_LOG_LEVEL) ?: DEFAULT_LOG_LEVEL
    fun saveLogLevel(context: Context, level: String) {
        getPrefs(context).edit { putString(KEY_LOG_LEVEL, level) }
        StunLogger.setLogLevel(level)
    }

    // 用 isNullOrBlank 而不是 ?: 兜底。Settings 的 DNS 输入框带 clear_text，点一下清空
    // 再保存就会把空串写进 prefs；那时 key 已经存在，?: 只在 null 时生效，空串会一路
    // 透传进 global config——「remote_dns_server": ""，所有节点 DNS 直接废掉，
    // 而且没有任何报错。
    fun getRemoteDnsServer(context: Context): String {
        val v = getPrefs(context).getString(KEY_REMOTE_DNS_SERVER, DEFAULT_REMOTE_DNS_SERVER)
        return if (v.isNullOrBlank()) DEFAULT_REMOTE_DNS_SERVER else v
    }
    fun saveRemoteDnsServer(context: Context, dns: String) = getPrefs(context).edit { putString(KEY_REMOTE_DNS_SERVER, dns) }

    fun getLocalDnsServer(context: Context): String {
        val v = getPrefs(context).getString(KEY_LOCAL_DNS_SERVER, DEFAULT_LOCAL_DNS_SERVER)
        return if (v.isNullOrBlank()) DEFAULT_LOCAL_DNS_SERVER else v
    }
    fun saveLocalDnsServer(context: Context, dns: String) = getPrefs(context).edit { putString(KEY_LOCAL_DNS_SERVER, dns) }

    fun getUdpgwVersion(context: Context): String = getPrefs(context).getString(KEY_UDPGW_VERSION, DEFAULT_UDPGW_VERSION) ?: DEFAULT_UDPGW_VERSION
    fun saveUdpgwVersion(context: Context, version: String) = getPrefs(context).edit { putString(KEY_UDPGW_VERSION, version) }

    fun getUdpgwAddr(context: Context): String = getPrefs(context).getString(KEY_UDPGW_ADDR, DEFAULT_UDPGW_ADDR) ?: DEFAULT_UDPGW_ADDR
    fun saveUdpgwAddr(context: Context, addr: String) = getPrefs(context).edit { putString(KEY_UDPGW_ADDR, addr) }

    // 设备态：本机当前选中的节点，不参与云备份
    fun getSelectedProfileId(context: Context): String? = devicePrefs(context).getString(KEY_SELECTED_PROFILE_ID, null)
    fun setSelectedProfileId(context: Context, id: String): Boolean =
        devicePrefs(context).edit().putString(KEY_SELECTED_PROFILE_ID, id).commit().also { ok ->
            if (ok) publishSelectedProfileId(id)
        }
    fun clearSelectedProfileId(context: Context): Boolean =
        devicePrefs(context).edit().remove(KEY_SELECTED_PROFILE_ID).commit().also { ok ->
            if (ok) publishSelectedProfileId(null)
        }

    private fun publishSelectedProfileId(id: String?) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            StunRepository.selectedProfileId.value = id
        } else {
            StunRepository.selectedProfileId.postValue(id)
        }
    }

    fun isMcpServerEnabled(context: Context): Boolean = getPrefs(context).getBoolean(KEY_MCP_SERVER_ENABLED, false)
    fun setMcpServerEnabled(context: Context, enabled: Boolean) = getPrefs(context).edit { putBoolean(KEY_MCP_SERVER_ENABLED, enabled) }

    fun getMcpServerPort(context: Context): Int = getPrefs(context).getInt(KEY_MCP_SERVER_PORT, DEFAULT_MCP_SERVER_PORT)
    fun setMcpServerPort(context: Context, port: Int) = getPrefs(context).edit { putInt(KEY_MCP_SERVER_PORT, port) }

    // MCP Server Authentication Modes
    const val MCP_AUTH_MODE_NONE = 0       // 免认证 (Open / No Auth)
    const val MCP_AUTH_MODE_API_KEY = 1    // API Key / Bearer Token 静态密钥
    const val MCP_AUTH_MODE_BASIC = 2      // HTTP Basic 账号密码
    const val MCP_AUTH_MODE_OAUTH = 3      // OAuth 2.0 (Client Credentials / Authorization Code)

    private const val KEY_MCP_AUTH_MODE = "mcp_auth_mode"
    private const val KEY_MCP_API_KEY = "mcp_api_key"
    private const val KEY_MCP_BASIC_USER = "mcp_basic_user"
    private const val KEY_MCP_BASIC_PASS = "mcp_basic_pass"
    private const val KEY_MCP_OAUTH_CLIENT_ID = "mcp_oauth_client_id"
    private const val KEY_MCP_OAUTH_CLIENT_SECRET = "mcp_oauth_client_secret"

    fun getMcpAuthMode(context: Context): Int = getPrefs(context).getInt(KEY_MCP_AUTH_MODE, MCP_AUTH_MODE_NONE)
    fun setMcpAuthMode(context: Context, mode: Int) = getPrefs(context).edit { putInt(KEY_MCP_AUTH_MODE, mode) }

    fun getMcpApiKey(context: Context): String {
        val prefs = getPrefs(context)
        var key = prefs.getString(KEY_MCP_API_KEY, null)
        if (key.isNullOrBlank()) {
            key = "stun_key_" + java.util.UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit { putString(KEY_MCP_API_KEY, key) }
        }
        return key
    }
    fun setMcpApiKey(context: Context, key: String) = getPrefs(context).edit { putString(KEY_MCP_API_KEY, key.trim()) }

    fun getMcpBasicUser(context: Context): String = getPrefs(context).getString(KEY_MCP_BASIC_USER, "admin") ?: "admin"
    fun setMcpBasicUser(context: Context, user: String) = getPrefs(context).edit { putString(KEY_MCP_BASIC_USER, user.trim()) }

    fun getMcpBasicPass(context: Context): String {
        val prefs = getPrefs(context)
        var pass = prefs.getString(KEY_MCP_BASIC_PASS, null)
        if (pass.isNullOrBlank()) {
            pass = "stun_" + java.util.UUID.randomUUID().toString().replace("-", "").take(8)
            prefs.edit { putString(KEY_MCP_BASIC_PASS, pass) }
        }
        return pass
    }
    fun setMcpBasicPass(context: Context, pass: String) = getPrefs(context).edit { putString(KEY_MCP_BASIC_PASS, pass.trim()) }

    fun getMcpOAuthClientId(context: Context): String = getPrefs(context).getString(KEY_MCP_OAUTH_CLIENT_ID, "stun-client") ?: "stun-client"
    fun setMcpOAuthClientId(context: Context, id: String) = getPrefs(context).edit { putString(KEY_MCP_OAUTH_CLIENT_ID, id.trim()) }

    fun getMcpOAuthClientSecret(context: Context): String {
        val prefs = getPrefs(context)
        var secret = prefs.getString(KEY_MCP_OAUTH_CLIENT_SECRET, null)
        if (secret.isNullOrBlank()) {
            secret = "stun_sec_" + java.util.UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit { putString(KEY_MCP_OAUTH_CLIENT_SECRET, secret) }
        }
        return secret
    }
    fun setMcpOAuthClientSecret(context: Context, secret: String) = getPrefs(context).edit { putString(KEY_MCP_OAUTH_CLIENT_SECRET, secret.trim()) }

    // ── Database WebUI (:dbwebui module, standalone admin service on its own port) ──
    const val DEFAULT_DB_WEB_PORT = 38180
    private const val KEY_DB_WEB_ENABLED = "db_web_enabled"
    private const val KEY_DB_WEB_PORT = "db_web_port"
    private const val KEY_DB_WEB_USER = "db_web_user"
    private const val KEY_DB_WEB_PASS = "db_web_pass"   // Keystore-encrypted at rest

    fun isDbWebEnabled(context: Context): Boolean = getPrefs(context).getBoolean(KEY_DB_WEB_ENABLED, false)
    fun setDbWebEnabled(context: Context, enabled: Boolean) = getPrefs(context).edit { putBoolean(KEY_DB_WEB_ENABLED, enabled) }

    // ── 订阅后台自动同步开关（SubscriptionSyncWorker 每 15 分钟按此门控，默认开） ──
    private const val KEY_SUB_AUTO_SYNC = "subscription_auto_sync_enabled"
    fun isSubscriptionAutoSyncEnabled(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_SUB_AUTO_SYNC, true)
    fun setSubscriptionAutoSyncEnabled(context: Context, enabled: Boolean) =
        getPrefs(context).edit { putBoolean(KEY_SUB_AUTO_SYNC, enabled) }

    // ── 连接拓扑"星空模式"（默认关 = 现有扁平配色） ──
    private const val KEY_GLOBE_STARRY = "globe_starry_mode"
    fun isGlobeStarryMode(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_GLOBE_STARRY, false)
    fun setGlobeStarryMode(context: Context, enabled: Boolean) =
        getPrefs(context).edit { putBoolean(KEY_GLOBE_STARRY, enabled) }

    fun getDbWebPort(context: Context): Int = getPrefs(context).getInt(KEY_DB_WEB_PORT, DEFAULT_DB_WEB_PORT)
    fun setDbWebPort(context: Context, port: Int) = getPrefs(context).edit { putInt(KEY_DB_WEB_PORT, port) }

    fun getDbWebUser(context: Context): String = getPrefs(context).getString(KEY_DB_WEB_USER, "admin") ?: "admin"
    fun setDbWebUser(context: Context, user: String) = getPrefs(context).edit { putString(KEY_DB_WEB_USER, user.trim()) }

    // Login password is encrypted via Keystore (like the WebDAV pass). A random default
    // is generated on first read so the service is never exposed with an empty password.
    fun getDbWebPass(context: Context): String {
        val prefs = getPrefs(context)
        val stored = prefs.getString(KEY_DB_WEB_PASS, "") ?: ""
        if (stored.isNotEmpty()) {
            val decrypted = KeystoreUtils.decrypt(stored)
            if (decrypted.isNotEmpty()) return decrypted
        }
        val generated = "stun_" + java.util.UUID.randomUUID().toString().replace("-", "").take(10)
        prefs.edit { putString(KEY_DB_WEB_PASS, KeystoreUtils.encrypt(generated)) }
        return generated
    }
    fun setDbWebPass(context: Context, pass: String) =
        getPrefs(context).edit { putString(KEY_DB_WEB_PASS, KeystoreUtils.encrypt(pass.trim())) }

    // ── 本地 SOCKS5 入站认证（myssh 引擎 127.0.0.1 回环端口的 RFC 1929） ──
    // 首次初始化（ensureSocks5AuthCredentials，AppBootstrap 启动即调用）随机生成
    // user/pass 并落盘，默认启用认证。用户可改写、一键重生成；显式清空两项 =
    // 关闭认证（唯一关闭途径）。INITIALIZED 标记保证「清空」是粘性的：若靠
    // getter 惰性生成，清空后下一次读取会把凭据又生出来，关闭语义就失效了。
    private const val KEY_SOCKS5_AUTH_INITIALIZED = "socks5_auth_initialized"
    private const val KEY_SOCKS5_AUTH_USER = "socks5_auth_user"
    private const val KEY_SOCKS5_AUTH_PASS = "socks5_auth_pass"   // Keystore-encrypted at rest

    private fun randomSocks5Credential(len: Int): String =
        "stun_" + java.util.UUID.randomUUID().toString().replace("-", "").take(len)

    /**
     * 首次初始化时随机生成凭据；已初始化后为幂等 no-op（绝不覆盖用户清空/改写的结果）。
     * 在 [app.fjj.stun.util.AppBootstrap.start] 调用，保证任何读取方（配置下发、
     * 设置页、Web 控制台）看到的凭据在首次启动后就已经存在。
     */
    fun ensureSocks5AuthCredentials(context: Context) {
        val prefs = getPrefs(context)
        if (prefs.getBoolean(KEY_SOCKS5_AUTH_INITIALIZED, false)) return
        prefs.edit {
            putString(KEY_SOCKS5_AUTH_USER, randomSocks5Credential(8))
            putString(KEY_SOCKS5_AUTH_PASS, KeystoreUtils.encrypt(randomSocks5Credential(16)))
            putBoolean(KEY_SOCKS5_AUTH_INITIALIZED, true)
        }
    }

    /** 一键重生成（Web 控制台调用，立即落盘）；设置页用 [newSocks5CredentialPair] 走表单保存路径。 */
    fun regenerateSocks5AuthCredentials(context: Context) {
        getPrefs(context).edit {
            putString(KEY_SOCKS5_AUTH_USER, randomSocks5Credential(8))
            putString(KEY_SOCKS5_AUTH_PASS, KeystoreUtils.encrypt(randomSocks5Credential(16)))
            putBoolean(KEY_SOCKS5_AUTH_INITIALIZED, true)
        }
    }

    /** 生成一对新的随机凭据（**不落盘**）：设置页「重新生成」用它填表单，Save 时才持久化。 */
    fun newSocks5CredentialPair(): Pair<String, String> =
        randomSocks5Credential(8) to randomSocks5Credential(16)

    fun getSocks5AuthUser(context: Context): String =
        getPrefs(context).getString(KEY_SOCKS5_AUTH_USER, "") ?: ""

    // Password is encrypted via Keystore (like the DBWeb pass). A bare plaintext
    // (no ENC: prefix) should never exist — the setter always encrypts — but if it
    // does, use it as-is instead of failing: auth degrades gracefully, and tests
    // can seed prefs without booting a real Keystore (Robolectric can't).
    fun getSocks5AuthPass(context: Context): String {
        val stored = getPrefs(context).getString(KEY_SOCKS5_AUTH_PASS, "") ?: ""
        if (stored.isEmpty()) return ""
        if (!stored.startsWith(KeystoreUtils.ENC_PREFIX)) return stored
        return KeystoreUtils.decrypt(stored)
    }

    fun setSocks5AuthUser(context: Context, user: String) = getPrefs(context).edit {
        if (user.isBlank()) remove(KEY_SOCKS5_AUTH_USER) else putString(KEY_SOCKS5_AUTH_USER, user.trim())
        putBoolean(KEY_SOCKS5_AUTH_INITIALIZED, true)
    }

    fun setSocks5AuthPass(context: Context, pass: String) = getPrefs(context).edit {
        if (pass.isBlank()) remove(KEY_SOCKS5_AUTH_PASS)
        else putString(KEY_SOCKS5_AUTH_PASS, KeystoreUtils.encrypt(pass.trim()))
        putBoolean(KEY_SOCKS5_AUTH_INITIALIZED, true)
    }

    /** 两项皆非空才算启用；清空任一项即视为关闭（配置生成方据此决定是否下发凭据）。 */
    fun isSocks5AuthEnabled(context: Context): Boolean =
        getSocks5AuthUser(context).isNotEmpty() && getSocks5AuthPass(context).isNotEmpty()

    // GeoData Settings
    fun getGeositeUrl(context: Context): String = getPrefs(context).getString(KEY_GEOSITE_URL, DEFAULT_GEOSITE_URL) ?: DEFAULT_GEOSITE_URL
    fun saveGeositeUrl(context: Context, url: String) = getPrefs(context).edit { putString(KEY_GEOSITE_URL, url) }

    fun getGeoipUrl(context: Context): String = getPrefs(context).getString(KEY_GEOIP_URL, DEFAULT_GEOIP_URL) ?: DEFAULT_GEOIP_URL
    fun saveGeoipUrl(context: Context, url: String) = getPrefs(context).edit { putString(KEY_GEOIP_URL, url) }

    fun getUpdateInterval(context: Context): Long = getPrefs(context).getLong(KEY_UPDATE_INTERVAL, DEFAULT_UPDATE_INTERVAL)
    fun saveUpdateInterval(context: Context, interval: Long) = getPrefs(context).edit { putLong(KEY_UPDATE_INTERVAL, interval) }

    fun getGeositeDirect(context: Context): String = getPrefs(context).getString(KEY_GEOSITE_DIRECT, DEFAULT_GEOSITE_DIRECT_FLAGS) ?: DEFAULT_GEOSITE_DIRECT_FLAGS
    fun saveGeositeDirect(context: Context, flags: String) = getPrefs(context).edit { putString(KEY_GEOSITE_DIRECT, flags) }

    fun getGeoipDirect(context: Context): String = getPrefs(context).getString(KEY_GEOIP_DIRECT, DEFAULT_GEOIP_DIRECT_FLAGS) ?: DEFAULT_GEOIP_DIRECT_FLAGS
    fun saveGeoipDirect(context: Context, flags: String) = getPrefs(context).edit { putString(KEY_GEOIP_DIRECT, flags) }

    /** UDP 并发会话上限；0 = 引擎默认 1024。读时兜底钳位，防历史脏值。 */
    fun getUdpMaxSessions(context: Context): Int =
        getPrefs(context).getInt(KEY_UDP_MAX_SESSIONS, DEFAULT_UDP_MAX_SESSIONS)
            .coerceIn(UDP_MAX_SESSIONS_MIN, UDP_MAX_SESSIONS_MAX)

    /** UDP 会话空闲回收（秒）；0 = 引擎默认 60s。读时兜底钳位，防历史脏值。 */
    fun getUdpIdleTimeoutSec(context: Context): Int =
        getPrefs(context).getInt(KEY_UDP_IDLE_TIMEOUT_SEC, DEFAULT_UDP_IDLE_TIMEOUT_SEC)
            .coerceIn(UDP_IDLE_TIMEOUT_SEC_MIN, UDP_IDLE_TIMEOUT_SEC_MAX)

    fun saveUdpMaxSessions(context: Context, maxSessions: Int) =
        getPrefs(context).edit { putInt(KEY_UDP_MAX_SESSIONS, maxSessions.coerceIn(UDP_MAX_SESSIONS_MIN, UDP_MAX_SESSIONS_MAX)) }

    fun saveUdpIdleTimeoutSec(context: Context, timeoutSec: Int) =
        getPrefs(context).edit { putInt(KEY_UDP_IDLE_TIMEOUT_SEC, timeoutSec.coerceIn(UDP_IDLE_TIMEOUT_SEC_MIN, UDP_IDLE_TIMEOUT_SEC_MAX)) }

    // 设备态：本机上次 GeoData 更新时间，不参与云备份
    fun getLastUpdateTime(context: Context): Long = devicePrefs(context).getLong(KEY_LAST_UPDATE_TIME, 0L)
    fun saveLastUpdateTime(context: Context, time: Long) = devicePrefs(context).edit { putLong(KEY_LAST_UPDATE_TIME, time) }

    fun getFilterApps(context: Context): String = getPrefs(context).getString(KEY_FILTER_APPS, "") ?: ""
    fun saveFilterApps(context: Context, apps: String) = getPrefs(context).edit { putString(KEY_FILTER_APPS, apps) }

    fun getFilterMode(context: Context): Int = getPrefs(context).getInt(KEY_FILTER_MODE, 0)
    fun saveFilterMode(context: Context, mode: Int) = getPrefs(context).edit { putInt(KEY_FILTER_MODE, mode) }

    fun getServiceMode(context: Context): Int = getPrefs(context).getInt(KEY_SERVICE_MODE, SERVICE_MODE_VPN)
    fun saveServiceMode(context: Context, mode: Int) = getPrefs(context).edit { putInt(KEY_SERVICE_MODE, mode) }

    fun getLanguage(context: Context): String = getPrefs(context).getString(KEY_LANGUAGE, "auto") ?: "auto"
    fun saveLanguage(context: Context, lang: String) = getPrefs(context).edit { putString(KEY_LANGUAGE, lang) }

    // 读端兜底：云端快照回传、历史版本或误写入都可能带来不认识的值，一律当默认处理，
    // 避免 LauncherIconManager 拿着一份没有对应 alias 的字符串去改组件状态。
    fun getIconTheme(context: Context): String =
        getPrefs(context).getString(KEY_ICON_THEME, DEFAULT_ICON_THEME)
            ?.takeIf { it in ICON_THEMES }
            ?: DEFAULT_ICON_THEME

    fun saveIconTheme(context: Context, theme: String) =
        getPrefs(context).edit { putString(KEY_ICON_THEME, if (theme in ICON_THEMES) theme else DEFAULT_ICON_THEME) }

    fun getShowNotificationSpeed(context: Context): Boolean = getPrefs(context).getBoolean(KEY_SHOW_NOTIFICATION_SPEED, true)
    fun saveShowNotificationSpeed(context: Context, enabled: Boolean) = getPrefs(context).edit { putBoolean(KEY_SHOW_NOTIFICATION_SPEED, enabled) }

    // ── 保活开关 ──
    // ⚠️ 这两个 flag 只是「用户意图」。真实状态要看 KeepAliveManager：
    //    service.d 脚本可能因刷机/还原 /data/adb 而消失，Shizuku 也可能没在跑。
    //    所以读取设置的地方**不要**假设 flag 为 true 就等于保活真的在生效。
    fun isMagiskServiceDEnabled(context: Context): Boolean = getPrefs(context).getBoolean(KEY_MAGISK_SERVICE_D_ENABLED, false)
    fun saveMagiskServiceDEnabled(context: Context, enabled: Boolean) = getPrefs(context).edit { putBoolean(KEY_MAGISK_SERVICE_D_ENABLED, enabled) }

    fun isShizukuKeepAliveEnabled(context: Context): Boolean = getPrefs(context).getBoolean(KEY_SHIZUKU_KEEPALIVE_ENABLED, false)
    fun saveShizukuKeepAliveEnabled(context: Context, enabled: Boolean) = getPrefs(context).edit { putBoolean(KEY_SHIZUKU_KEEPALIVE_ENABLED, enabled) }

    fun isWebConsoleEverStarted(context: Context): Boolean = getPrefs(context).getBoolean(KEY_WEB_CONSOLE_EVER_STARTED, false)
    fun markWebConsoleEverStarted(context: Context) = getPrefs(context).edit { putBoolean(KEY_WEB_CONSOLE_EVER_STARTED, true) }

    /** Whether the TV should attempt to restore the Web console service after BOOT_COMPLETED. */
    private fun webConsoleBootReceiver(context: Context) =
        ComponentName(context, "app.fjj.stun.tv.BootAutoStartReceiver")

    /** True only in the TV APK, where the boot receiver is actually packaged. */
    fun isWebConsoleBootAutoStartAvailable(context: Context): Boolean = runCatching {
        context.packageManager.getReceiverInfo(
            webConsoleBootReceiver(context),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
    }.isSuccess

    fun isWebConsoleBootAutoStartEnabled(context: Context): Boolean =
        devicePrefs(context).getBoolean(KEY_WEB_CONSOLE_BOOT_AUTOSTART, false)

    /** Persist the opt-in and enable/disable the manifest receiver as one guarded operation. */
    fun saveWebConsoleBootAutoStartEnabled(context: Context, enabled: Boolean): Boolean {
        if (!isWebConsoleBootAutoStartAvailable(context)) return false
        val prefs = devicePrefs(context)
        val previous = prefs.getBoolean(KEY_WEB_CONSOLE_BOOT_AUTOSTART, false)
        if (!prefs.edit().putBoolean(KEY_WEB_CONSOLE_BOOT_AUTOSTART, enabled).commit()) return false
        return try {
            context.packageManager.setComponentEnabledSetting(
                webConsoleBootReceiver(context),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            true
        } catch (t: Throwable) {
            prefs.edit().putBoolean(KEY_WEB_CONSOLE_BOOT_AUTOSTART, previous).commit()
            Log.e(TAG, "Failed to update Web console boot receiver state", t)
            false
        }
    }

    /** Reconcile persisted intent with PackageManager after app upgrades or settings restore. */
    fun syncWebConsoleBootAutoStartReceiver(context: Context) {
        if (!isWebConsoleBootAutoStartAvailable(context)) return
        val enabled = isWebConsoleBootAutoStartEnabled(context)
        try {
            context.packageManager.setComponentEnabledSetting(
                webConsoleBootReceiver(context),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to synchronize Web console boot receiver state", t)
        }
    }

    /** Whether the TV proxy service should reconnect after BOOT_COMPLETED. */
    private fun proxyBootAutoStartReceiver(context: Context) =
        ComponentName(context, "app.fjj.stun.tv.ProxyBootAutoStartReceiver")

    /** True only in the TV APK, where the proxy service boot receiver is packaged. */
    fun isProxyBootAutoStartAvailable(context: Context): Boolean = runCatching {
        context.packageManager.getReceiverInfo(
            proxyBootAutoStartReceiver(context),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
    }.isSuccess

    fun isProxyBootAutoStartEnabled(context: Context): Boolean =
        devicePrefs(context).getBoolean(KEY_PROXY_BOOT_AUTO_START, false)

    /** Last boot-start stage, not a claim that the tunnel is connected. */
    fun getProxyBootAutoStartResult(context: Context): String =
        devicePrefs(context).getString(KEY_PROXY_BOOT_AUTO_START_RESULT, "never") ?: "never"

    fun saveProxyBootAutoStartResult(context: Context, result: String) {
        devicePrefs(context).edit().putString(KEY_PROXY_BOOT_AUTO_START_RESULT, result).apply()
    }

    /** Persist opt-in and receiver state atomically; this setting never syncs through WebDAV. */
    fun saveProxyBootAutoStartEnabled(context: Context, enabled: Boolean): Boolean {
        if (!isProxyBootAutoStartAvailable(context)) return false
        val prefs = devicePrefs(context)
        val previous = prefs.getBoolean(KEY_PROXY_BOOT_AUTO_START, false)
        val previousResult = prefs.getString(KEY_PROXY_BOOT_AUTO_START_RESULT, "never")
        if (!prefs.edit().putBoolean(KEY_PROXY_BOOT_AUTO_START, enabled).commit()) return false
        prefs.edit().putString(
            KEY_PROXY_BOOT_AUTO_START_RESULT,
            if (enabled) "waiting_for_boot" else "disabled",
        ).apply()
        return try {
            context.packageManager.setComponentEnabledSetting(
                proxyBootAutoStartReceiver(context),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            true
        } catch (t: Throwable) {
            prefs.edit()
                .putBoolean(KEY_PROXY_BOOT_AUTO_START, previous)
                .putString(KEY_PROXY_BOOT_AUTO_START_RESULT, previousResult)
                .commit()
            Log.e(TAG, "Failed to update Proxy service boot auto-start receiver state", t)
            false
        }
    }

    /** Reconcile the persisted preference with PackageManager after upgrades. */
    fun syncProxyBootAutoStartReceiver(context: Context) {
        if (!isProxyBootAutoStartAvailable(context)) return
        val enabled = isProxyBootAutoStartEnabled(context)
        try {
            context.packageManager.setComponentEnabledSetting(
                proxyBootAutoStartReceiver(context),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to synchronize Proxy service boot auto-start receiver state", t)
        }
    }

    // 远程控制保活：要不要挂前台保活服务把进程顶在 foreground 优先级，
    // 让 WebUI / 蓝牙 / 局域网远控在界面关闭、进程被回收后仍然可连。
    // 这是「保活的意图」；真实生效还要看 KeepAliveManager 两条路径的现实状态。
    fun isRemoteControlKeepAlive(context: Context): Boolean =
        devicePrefs(context).getBoolean(KEY_REMOTE_CONTROL_KEEPALIVE, true)
    fun saveRemoteControlKeepAlive(context: Context, enabled: Boolean) =
        devicePrefs(context).edit { putBoolean(KEY_REMOTE_CONTROL_KEEPALIVE, enabled) }

    // 被控端同步服务（局域网 HTTP + 蓝牙 RFCOMM）总开关：TV 界面上的"同步服务"按钮落在这里。
    // 冷启动（Application）与保活唤回都读它，所以用户关掉后重启不会再被自动拉起。
    fun isRemoteSyncEnabled(context: Context): Boolean =
        devicePrefs(context).getBoolean(KEY_REMOTE_SYNC_ENABLED, true)
    fun saveRemoteSyncEnabled(context: Context, enabled: Boolean) =
        devicePrefs(context).edit { putBoolean(KEY_REMOTE_SYNC_ENABLED, enabled) }

    // ── 带宽测速（下行/上行，经节点隧道真实吞吐）配置 ──
    fun getSpeedTestDownUrl(context: Context): String =
        getPrefs(context).getString(KEY_SPEED_TEST_DOWN_URL, DEFAULT_SPEED_TEST_DOWN_URL) ?: DEFAULT_SPEED_TEST_DOWN_URL
    fun saveSpeedTestDownUrl(context: Context, url: String) = getPrefs(context).edit { putString(KEY_SPEED_TEST_DOWN_URL, url) }

    fun getSpeedTestUpUrl(context: Context): String =
        getPrefs(context).getString(KEY_SPEED_TEST_UP_URL, DEFAULT_SPEED_TEST_UP_URL) ?: DEFAULT_SPEED_TEST_UP_URL
    fun saveSpeedTestUpUrl(context: Context, url: String) = getPrefs(context).edit { putString(KEY_SPEED_TEST_UP_URL, url) }

    fun getSpeedTestDownBytes(context: Context): Long =
        getPrefs(context).getLong(KEY_SPEED_TEST_DOWN_BYTES, DEFAULT_SPEED_TEST_DOWN_BYTES)
    fun saveSpeedTestDownBytes(context: Context, bytes: Long) = getPrefs(context).edit { putLong(KEY_SPEED_TEST_DOWN_BYTES, bytes) }

    fun getSpeedTestUpBytes(context: Context): Long =
        getPrefs(context).getLong(KEY_SPEED_TEST_UP_BYTES, DEFAULT_SPEED_TEST_UP_BYTES)
    fun saveSpeedTestUpBytes(context: Context, bytes: Long) = getPrefs(context).edit { putLong(KEY_SPEED_TEST_UP_BYTES, bytes) }

    fun getSpeedTestTimeoutMs(context: Context): Long =
        getPrefs(context).getLong(KEY_SPEED_TEST_TIMEOUT_MS, DEFAULT_SPEED_TEST_TIMEOUT_MS)
    fun saveSpeedTestTimeoutMs(context: Context, ms: Long) = getPrefs(context).edit { putLong(KEY_SPEED_TEST_TIMEOUT_MS, ms) }

    fun getWebAuthMode(context: Context): Int = getPrefs(context).getInt(KEY_WEB_AUTH_MODE, WEB_AUTH_MODE_RANDOM)
    fun saveWebAuthMode(context: Context, mode: Int) = getPrefs(context).edit { putInt(KEY_WEB_AUTH_MODE, mode) }

    // @Synchronized 不是白加的：读时发现为空就现造，两个调用方并发进入会各自造一个，
    // 后写的覆盖先写的——而先返回的那个调用方已经把它拼进分享链接，用户打开的是一个
    // 从未存在过的 token。double-check 让第二个进来的人直接拿到第一个的结果。
    @Synchronized
    fun getWebPermanentToken(context: Context): String {
        var token = getPrefs(context).getString(KEY_WEB_PERMANENT_TOKEN, "") ?: ""
        if (token.isBlank()) {
            // SecureRandom：这个 token 是控制台凭据之一，而且会挂在 ?token= 上传输
            // （进路由日志、HTTP 代理日志）。String.random() 走确定性 PRNG、种子取自
            // 粗粒度时钟，观测到一个 token 就能反推整条流。顺带从 8 位提到 16 位。
            val rng = java.security.SecureRandom()
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            token = (1..16).map { chars[rng.nextInt(chars.length)] }.joinToString("")
            getPrefs(context).edit { putString(KEY_WEB_PERMANENT_TOKEN, token) }
        }
        return token
    }

    fun getWebCustomToken(context: Context): String = getPrefs(context).getString(KEY_WEB_CUSTOM_TOKEN, "") ?: ""
    fun saveWebCustomToken(context: Context, token: String) = getPrefs(context).edit { putString(KEY_WEB_CUSTOM_TOKEN, token) }

    fun getGeositeCachePath(context: Context): String = File(context.cacheDir, "geosite.dat").absolutePath
    fun getGeoipCachePath(context: Context): String = File(context.cacheDir, "geoip.dat").absolutePath

    // ---- 地球离线地理库（mmdb）----
    //
    // 与上面那对 .dat 分开维护：那份是给 Go 侧分流的（只有国家 + CIDR），这份带经纬度、只给地球画点。
    // 两份都放 cacheDir：它们是**可重新下载**的数据，不该占 filesDir / 更不该进云备份。
    // 代价是系统清缓存会把它们清掉 —— 那时 [geoCityAllReady] 变 false，界面回到"未下载"状态，重新下即可。

    /** 地球需要的那两份库。 */
    enum class GeoCityDb(val fileName: String) {
        IPV4(GEO_CITY_IPV4_FILE),
        IPV6(GEO_CITY_IPV6_FILE),
    }

    fun geoCityFile(context: Context, db: GeoCityDb): File = File(context.cacheDir, db.fileName)

    fun getGeoCityUrl(context: Context, db: GeoCityDb): String {
        val (key, default) = when (db) {
            GeoCityDb.IPV4 -> KEY_GEO_CITY_IPV4_URL to DEFAULT_GEO_CITY_IPV4_URL
            GeoCityDb.IPV6 -> KEY_GEO_CITY_IPV6_URL to DEFAULT_GEO_CITY_IPV6_URL
        }
        return getPrefs(context).getString(key, default) ?: default
    }

    fun saveGeoCityUrl(context: Context, db: GeoCityDb, url: String) {
        val key = when (db) {
            GeoCityDb.IPV4 -> KEY_GEO_CITY_IPV4_URL
            GeoCityDb.IPV6 -> KEY_GEO_CITY_IPV6_URL
        }
        getPrefs(context).edit { putString(key, url) }
    }

    /** 这份库在本机是否可用（存在且非空）。 */
    fun geoCityReady(context: Context, db: GeoCityDb): Boolean =
        geoCityFile(context, db).let { it.isFile && it.length() > 0L }

    /** 两份都在。false ⇒ 地球点不出位置，界面该显示"下载地理库"。 */
    fun geoCityAllReady(context: Context): Boolean = GeoCityDb.entries.all { geoCityReady(context, it) }

    /** 还缺哪几份。 */
    fun missingGeoCityDbs(context: Context): List<GeoCityDb> =
        GeoCityDb.entries.filterNot { geoCityReady(context, it) }

    /**
     * 把 [dbs] 下到 cacheDir 并原子替换；默认只补**缺**的那几份（已下过 IPv4 就不会因为补 IPv6 而重下 26MB）。
     *
     * 每份都先落 `.tmp`、确认非空后再 `renameTo` —— 复用 geoip.dat 那套形状：
     * 下载中途断网时，旧文件必须原样可用，绝不能被写坏一半。
     *
     * ⚠️ **部分成功是允许的**：先下成功的几份已经落盘可用，后面某份失败才抛异常。
     * 调用方拿到异常时应该重新查 [missingGeoCityDbs]，而不是假定"全都没下成"。
     *
     * @param onProgress `(哪份库, 已读字节, 总字节)`；服务端没给 Content-Length 时总字节为 -1。
     *   回调在**调用线程**上执行 —— 会在界面里的话请自己切主线程。
     * @return 实际写入的库。
     */
    fun downloadGeoCitySync(
        context: Context,
        dbs: List<GeoCityDb> = missingGeoCityDbs(context),
        onProgress: ((GeoCityDb, Long, Long) -> Unit)? = null,
    ): List<GeoCityDb> {
        val written = mutableListOf<GeoCityDb>()
        for (db in dbs) {
            val target = geoCityFile(context, db)
            val temp = File(context.cacheDir, "${db.fileName}.tmp")
            try {
                downloadFile(getGeoCityUrl(context, db), temp.absolutePath) { read, total ->
                    onProgress?.invoke(db, read, total)
                }
                if (!temp.isFile || temp.length() <= 0L) {
                    throw IllegalStateException("downloaded ${db.fileName} is empty")
                }
                // renameTo 在目标已存在时行为依平台而异，先删掉再改名
                target.delete()
                if (!temp.renameTo(target)) {
                    throw IllegalStateException("cannot replace ${target.absolutePath}")
                }
                written += db
                StunLogger.i(TAG, "geo city db ready: ${db.fileName} (${target.length()} bytes)")
            } catch (e: Exception) {
                StunLogger.e(TAG, "download geo city db failed: ${db.fileName}", e)
                throw e
            } finally {
                temp.delete()
            }
        }
        return written
    }

    /** [downloadGeoCitySync] 的后台版本；[onComplete] 也在**后台线程**回调，入参为 null 表示成功。 */
    fun downloadGeoCity(
        context: Context,
        dbs: List<GeoCityDb> = missingGeoCityDbs(context),
        onProgress: ((GeoCityDb, Long, Long) -> Unit)? = null,
        onComplete: ((Throwable?) -> Unit)? = null,
    ) {
        thread {
            val error = runCatching { downloadGeoCitySync(context, dbs, onProgress) }.exceptionOrNull()
            onComplete?.invoke(error)
        }
    }

    /** Optional ASN database used for autonomous-system number and organization lookups. */
    enum class GeoAsnDb(val fileName: String) {
        IPV4(GEO_ASN_IPV4_FILE),
        IPV6(GEO_ASN_IPV6_FILE),
    }

    fun geoAsnFile(context: Context, db: GeoAsnDb): File = File(context.cacheDir, db.fileName)

    fun getGeoAsnUrl(context: Context, db: GeoAsnDb): String {
        val (key, default) = when (db) {
            GeoAsnDb.IPV4 -> KEY_GEO_ASN_IPV4_URL to DEFAULT_GEO_ASN_IPV4_URL
            GeoAsnDb.IPV6 -> KEY_GEO_ASN_IPV6_URL to DEFAULT_GEO_ASN_IPV6_URL
        }
        return getPrefs(context).getString(key, default) ?: default
    }

    fun geoAsnReady(context: Context, db: GeoAsnDb): Boolean =
        geoAsnFile(context, db).let { it.isFile && it.length() > 0L }

    fun missingGeoAsnDbs(context: Context): List<GeoAsnDb> =
        GeoAsnDb.entries.filterNot { geoAsnReady(context, it) }

    fun downloadGeoAsnSync(
        context: Context,
        dbs: List<GeoAsnDb> = missingGeoAsnDbs(context),
        onProgress: ((GeoAsnDb, Long, Long) -> Unit)? = null,
    ): List<GeoAsnDb> {
        val written = mutableListOf<GeoAsnDb>()
        for (db in dbs) {
            val target = geoAsnFile(context, db)
            val temp = File(context.cacheDir, "${db.fileName}.tmp")
            try {
                downloadFile(getGeoAsnUrl(context, db), temp.absolutePath) { read, total ->
                    onProgress?.invoke(db, read, total)
                }
                if (!temp.isFile || temp.length() <= 0L) {
                    throw IllegalStateException("downloaded ${db.fileName} is empty")
                }
                target.delete()
                if (!temp.renameTo(target)) {
                    throw IllegalStateException("cannot replace ${target.absolutePath}")
                }
                written += db
                StunLogger.i(TAG, "geo ASN db ready: ${db.fileName} (${target.length()} bytes)")
            } catch (e: Exception) {
                StunLogger.e(TAG, "download geo ASN db failed: ${db.fileName}", e)
                throw e
            } finally {
                temp.delete()
            }
        }
        return written
    }


    fun getGeositeDirectTags(context: Context) : List<String> {
        return getGeositeDirect(context).split(",")
    }

    fun getGeoipDirectTags(context: Context) : List<String> {
        return getGeoipDirect(context).split(",")
    }

    fun checkAndUpdateGeoData(context: Context) {
        if (!app.fjj.stun.util.UserUnlockState.isUserUnlocked(context)) {
            StunLogger.i(TAG, "Skipping GeoData WorkManager scheduling until ACTION_USER_UNLOCKED")
            return
        }

        val geositeFile = File(getGeositeCachePath(context))
        val geoipFile = File(getGeoipCachePath(context))

        // If files don't exist, run update immediately once
        if (!geositeFile.exists() || !geoipFile.exists()) {
            app.fjj.stun.worker.GeoDataWorker.runOnceNow(context)
        }

        // Schedule periodic updates
        app.fjj.stun.worker.GeoDataWorker.schedule(context)
    }

    fun updateGeoDataSync(context: Context) {
        val tempGeositePath = "${getGeositeCachePath(context)}.tmp"
        val tempGeoipPath = "${getGeoipCachePath(context)}.tmp"

        try {
            // 先下到临时文件、校验通过才留下，正式文件只有下面那两步 rename 才会被碰。
            // downloadRuleFile 自己在 destPath 旁再做一层 .tmp（见它自己的说明），所以这里
            // 是 temp.tmp → temp → 正式名；多一层是为了让「两份都通过才一起覆盖」和
            // 「任何一份失败都不动已有文件」同时成立。
            downloadRuleFile(getGeositeUrl(context), tempGeositePath)
            downloadRuleFile(getGeoipUrl(context), tempGeoipPath)

            val tempGeositeFile = File(tempGeositePath)
            val tempGeoipFile = File(tempGeoipPath)

            // Validate: Both files must exist and have content
            if (tempGeositeFile.exists() && tempGeositeFile.length() > 0 &&
                tempGeoipFile.exists() && tempGeoipFile.length() > 0) {

                // 两份都校验通过了，一起覆盖正式文件。替换失败就当作更新失败：老文件还在，
                // 不该记下「已更新」的时间戳。
                if (!replaceFile(tempGeositeFile, File(getGeositeCachePath(context))) ||
                    !replaceFile(tempGeoipFile, File(getGeoipCachePath(context)))
                ) {
                    throw IOException("failed to replace rule files in ${context.cacheDir}")
                }

                val currentTime = System.currentTimeMillis() / 1000
                saveLastUpdateTime(context, currentTime)
                StunLogger.i(TAG, "GeoData update completed and replaced successfully.")
            } else {
                throw RuntimeException("Downloaded GeoData files are empty or missing")
            }
        } catch (e: Exception) {
            StunLogger.e(TAG, "Update GeoData failed, keeping original files", e)
            throw e
        } finally {
            // Clean up temporary files if they still exist
            File(tempGeositePath).delete()
            File(tempGeoipPath).delete()
        }
    }

    fun updateGeoData(context: Context, onComplete: ((Throwable?) -> Unit)? = null) {
        thread {
            try {
                updateGeoDataSync(context)
                onComplete?.invoke(null)
            } catch (e: Exception) {
                // Already logged in updateGeoDataSync
                onComplete?.invoke(e)
            }
        }
    }

    /**
     * 下载到 [destPath]，返回写入的字节数。
     *
     * [onProgress] 以 `(已读字节, 总字节)` 回调，服务端没给 Content-Length 时总字节为 -1。
     * 带连接 / 读取超时：地理库动辄几十兆，卡住的连接不能把界面永远挂在"下载中"。
     * URL 为空时返回 0 —— 保持历史行为，让调用方按"空文件"报错，而不是在这里抛。
     */
    private fun downloadFile(
        urlStr: String,
        destPath: String,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Long {
        if (urlStr.isBlank()) return 0L
        val connection = StunHttpClient.openConnection(urlStr)
        connection.connectTimeout = DOWNLOAD_CONNECT_TIMEOUT_MS
        connection.readTimeout = DOWNLOAD_READ_TIMEOUT_MS
        connection.useCaches = false
        // GitHub Release 对没有 UA 的请求不太友好；顺手带上，对 jsDelivr 也无害
        connection.setRequestProperty("User-Agent", "Stun-Android")

        var read = 0L
        connection.getInputStream().use { input ->
            File(destPath).outputStream().use { output ->
                val total = connection.contentLengthLong
                val buffer = ByteArray(64 * 1024)
                var lastReported = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    output.write(buffer, 0, count)
                    read += count
                    if (onProgress != null && read - lastReported >= DOWNLOAD_PROGRESS_STEP_BYTES) {
                        lastReported = read
                        onProgress(read, total)
                    }
                }
                // 收尾补一次，让进度条能真正走到 100%
                if (onProgress != null && read > lastReported) onProgress(read, total)

                // 服务端声明了 Content-Length 却只发了这些字节：jsDelivr 这类 CDN 会正常
                // 返回 200 然后中途停发，流照常收尾时完全看不出来。不查的话截断的文件会
                // 通过下面的「非空」校验直接覆盖生效（Go 侧 downloadOnce 里是同一条判断）。
                // 没给 Content-Length（分块传输）时 total == -1，这条自动跳过。
                if (total > 0L && read != total) {
                    throw IOException("received $read of $total bytes from $urlStr")
                }
            }
        }
        return read
    }

    // ── 规则文件下载与校验 ──

    /**
     * 下载一份规则文件并通过 [destPath] 交付，返回写入的字节数。下载写的是 [destPath] 旁的
     * `.tmp`，三层校验全过才改名落定——所以任何一步失败，[destPath] 上原有的那份都原样保留。
     *
     * 校验分三层，对齐 myssh 的 geo_download.go：
     *
     *  1. 传输完整性 —— [downloadFile] 里的短读检测。
     *  2. 内容完整性 —— 与发布源随文件一起发布的 sha256 sidecar 比对。
     *  3. 结构完整性 —— [isBrokenRuleFile]，确认顶层 wire 流真的走到了文件末尾。
     *
     * sidecar 的 URL 直接由载荷 URL 派生（[SHA256_SIDECAR_SUFFIX]），不做成独立配置项：
     * 载荷源是用户可配的，而 Go 那边是四个写死的常量所以不需要派生。镜像不发布 sidecar
     * 时取不到就**降级**——只剩 1 和 3 两层——而不是拒绝更新，这与 Go 的
     * `expected == ""` 分支一致：sidecar 挂掉不代表载荷有问题，拒绝更新会让规则永久停更。
     *
     * 校验失败时**绝不**调用 Go 导出的 repairRuleFile（虽然它就在编译类路径上）：那个
     * 函数只用写死的 jsDelivr 源，而且会把 geoip.dat 和 geosite.dat **两份**都按默认源
     * 重写一遍——用户用自己镜像下的文件会被静默替换，而 sidecar 与载荷同源、校验根本
     * 发现不了这个替换。文件损坏的兜底仍然交给 Go 侧在 loadGlobalConfig 时自愈。
     *
     * 刻意与 Go 的一处不同：Go 里每份文件独立下载独立提交，一份失败不影响另一份；这里
     * 保持原有的「两份都通过才一起覆盖」，因为这两份本来就同源同发布，成对提交更省事。
     */
    internal fun downloadRuleFile(
        url: String,
        destPath: String,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Long {
        if (url.isBlank()) return 0L // 与 downloadFile 一致：交给调用方按「空文件」报错

        var expected = fetchExpectedSha256(sumUrlOf(url))
        if (expected.isEmpty()) {
            StunLogger.w(TAG, "no usable sha256 for $url, relying on length and structure checks only")
        }

        var lastError: IOException? = null
        for (attempt in 1..RULE_DOWNLOAD_MAX_ATTEMPTS) {
            try {
                return downloadOnceVerified(url, expected, destPath, onProgress)
            } catch (e: ChecksumMismatchException) {
                lastError = e
                if (attempt < RULE_DOWNLOAD_MAX_ATTEMPTS) {
                    // 唯一值得重试的情况：CDN 正在滚动发布。sidecar 与载荷是两个独立对象，
                    // 跨发布时刻的请求会合法地配上「新字节 + 旧摘要」。重取两边一次就能跨
                    // 过去；第二次还不一致就是真损坏。其它失败一律不重试——传输挂了、状态码
                    // 不对、文件截断，重试只会得到同一个答案。
                    StunLogger.w(TAG, "$url ${e.message}; re-fetching digest and payload once in case the CDN is mid-rollover")
                    expected = fetchExpectedSha256(sumUrlOf(url))
                }
            }
        }
        throw lastError ?: IOException("sha256 mismatch for $url")
    }

    /**
     * 单次下载 + 三层校验。先写 [destPath] 旁的临时文件，全部通过才改名到 [destPath]——
     * 和 Go 的 downloadOnce 同一个形状。这样失败路径上**不可能**碰到 [destPath] 已有内容，
     * 而「删掉未验证的文件」是这一族 bug 里最贵的一种：旧文件是唯一的可用副本。
     */
    private fun downloadOnceVerified(
        url: String,
        expected: String,
        destPath: String,
        onProgress: ((Long, Long) -> Unit)?,
    ): Long {
        val staging = File("$destPath.tmp")
        try {
            val written = downloadFile(url, staging.absolutePath, onProgress)
            if (written <= 0L) {
                throw IOException("downloaded file is empty: $url")
            }

            val data = staging.readBytes()

            if (expected.isNotEmpty()) {
                val actual = sha256Hex(data)
                if (!actual.equals(expected, ignoreCase = true)) {
                    throw ChecksumMismatchException(
                        "sha256 mismatch for $url (${written} bytes): got $actual, want $expected"
                    )
                }
                StunLogger.d(TAG, "sha256 verified for $url: $actual")
            }

            if (isBrokenRuleFile(data)) {
                throw IOException("downloaded file is not a usable rule file (${written} bytes)")
            }

            if (!replaceFile(staging, File(destPath))) {
                throw IOException("failed to replace $destPath with ${staging.absolutePath}")
            }
            return written
        } finally {
            staging.delete()
        }
    }

    /**
     * 把 [source] 落到已存在的 [dest] 上。Linux/Android 上一条 rename 就是原子替换，
     * Windows 的 MoveFile 会拒绝覆盖已存在的文件——那边得先删目标再改一次。
     */
    private fun replaceFile(source: File, dest: File): Boolean =
        source.renameTo(dest) || (dest.exists() && dest.delete() && source.renameTo(dest))

    /**
     * 取载荷 URL 对应 sidecar 里公布的 sha256，取不到返回空串。
     *
     * 任何失败都返回 "" 而不是抛：sidecar 与载荷是两个独立对象，它挂了不代表载荷有问题，
     * 而因此拒绝更新会让规则永久停更。降级后剩下的两层校验见 [downloadRuleFile]。
     */
    internal fun fetchExpectedSha256(sumUrl: String): String {
        if (sumUrl.isBlank()) return ""
        return try {
            val connection = StunHttpClient.openConnection(sumUrl)
            connection.connectTimeout = DOWNLOAD_CONNECT_TIMEOUT_MS
            connection.readTimeout = DOWNLOAD_READ_TIMEOUT_MS
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "Stun-Android")
            // getInputStream() 对非 2xx 会抛 IOException，由下面的 catch 统一处理。
            connection.getInputStream().use { input ->
                val buffer = ByteArray(SHA256_SIDECAR_MAX_BYTES)
                var total = 0
                while (total < SHA256_SIDECAR_MAX_BYTES) {
                    val count = input.read(buffer, total, SHA256_SIDECAR_MAX_BYTES - total)
                    if (count <= 0) break
                    total += count
                }
                parseSha256Sum(String(buffer, 0, total, Charsets.UTF_8)).ifEmpty {
                    StunLogger.w(TAG, "sha256 sidecar held no usable digest: $sumUrl")
                    ""
                }
            }
        } catch (e: IOException) {
            StunLogger.w(TAG, "sha256 sidecar unreachable ($sumUrl): ${e.message}")
            ""
        }
    }

    /**
     * 从 sha256sum 文件内容里取摘要。
     *
     * 规则照抄 Go 的 parseSHA256Sum：取每行第一个空白分隔字段，必须是 64 位十六进制，
     * 统一转小写。文件名 token 完全不看——所以 `hash  geoip.dat`、`hash *geoip.dat`
     * （GNU `--binary`）和 `hash some file.dat` 三种写法都接受；注释行和空行被静默跳过
     * 而不是判为错误。
     */
    internal fun parseSha256Sum(text: String): String {
        for (line in text.split("\n")) {
            val candidate = line.trim().split(Regex("\\s+")).firstOrNull() ?: continue
            if (candidate.length != 64) continue
            val lower = candidate.lowercase()
            if (lower.all { it in '0'..'9' || it in 'a'..'f' }) return lower
        }
        return ""
    }

    /**
     * 判断一份规则文件是否在结构上不可用。
     *
     * geosite.dat / geoip.dat 是 protobuf：顶层就是一串 `field 1, length-delimited` 的
     * entry，所以完整性判据只有一条——顶层流能不能一路走到文件末尾。
     *
     * 这个函数**只做可证明的判定**，其余一律放行：
     *
     *  - 返回 true 只出现在「varint 续位之后没有字节」「声明的长度越过文件末尾」
     *    「出现未知 wire type」这类已经确定的损坏上；
     *  - 没把握的情况（varint 超过 10 字节、field 0）一律返回 false。误判一次等于让所有
     *    规则更新从此失败；漏判一次最坏是 Go 侧下次 loadGlobalConfig 时再修一次。
     *
     * entry 内部结构异常不算截断——Go 的 extractGeoFileTags 对 entry 内部是「放弃该条、
     * 继续扫」，同样不设 truncated。entry 计数只用来挡掉「能解析完但一条规则都没有」的空壳。
     */
    internal fun isBrokenRuleFile(data: ByteArray): Boolean {
        var pos = 0
        var entries = 0
        while (pos < data.size) {
            val (key, consumed) = readVarint(data, pos) ?: return true // 续位之后没有字节 = 截断
            pos += consumed
            if (key < 1L) return false
            when (key and 0x7L) {
                0L -> { // varint：跳过值本身
                    val (value, valueConsumed) = readVarint(data, pos) ?: return true
                    if (valueConsumed < 0) return false
                    pos += valueConsumed
                }
                1L -> { // fixed64
                    if (pos + 8 > data.size) return true
                    pos += 8
                }
                2L -> { // length-delimited：唯一的 entry 形式
                    val (length, lengthConsumed) = readVarint(data, pos) ?: return true
                    if (lengthConsumed < 0) return false
                    pos += lengthConsumed
                    if (length < 0L) return false
                    if (pos + length > data.size) return true // 声明的长度越过文件末尾 = 截断
                    pos += length.toInt()
                    if ((key ushr 3) == 1L) entries++
                }
                5L -> { // fixed32
                    if (pos + 4 > data.size) return true
                    pos += 4
                }
                else -> return true // 未知 wire type：不是规则文件
            }
        }
        return entries == 0
    }

    /**
     * 读一个 protobuf varint，返回 `(值, 消耗的字节数)`。
     *
     * 返回 null 只有两种情况，调用方都按「可证明的截断」处理：续位之后没有字节；或者
     * 字节数超过 protobuf 规定的 10 字节上限。
     */
    private fun readVarint(data: ByteArray, from: Int): Pair<Long, Int>? {
        var value = 0L
        for (byteIndex in 0..9) {
            val index = from + byteIndex
            if (index >= data.size) return null
            val byte = data[index].toInt() and 0xFF
            value = value or ((byte and 0x7F).toLong() shl (7 * byteIndex))
            if (byte and 0x80 == 0) return value to (byteIndex + 1)
        }
        return null
    }

    private fun sumUrlOf(url: String) = url + SHA256_SIDECAR_SUFFIX

    /** 小写十六进制 SHA-256，与 sidecar 的格式一致。 */
    private fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /** 传输是好的、但字节和公布的摘要对不上。只有这种情况值得重下一次。 */
    private class ChecksumMismatchException(message: String) : IOException(message)

    // ── WebDAV 云备份配置（敏感值 Keystore 加密存储） ──
    private const val KEY_WEBDAV_URL = "webdav_url"
    private const val KEY_WEBDAV_USER = "webdav_user"
    private const val KEY_WEBDAV_PASS = "webdav_pass"
    private const val KEY_WEBDAV_PIN = "webdav_pin"
    private const val KEY_WEBDAV_AUTO = "webdav_auto"
    private const val KEY_WEBDAV_LAST = "webdav_last_backup"
    private const val KEY_WEBDAV_INTERVAL_H = "webdav_interval_hours"
    private const val KEY_WEBDAV_LAST_SYNC = "webdav_last_sync"

    /**
     * 备份前缀 —— 进**可迁移库**，和地址/账号/间隔同属"这条 WebDAV 链路怎么配"。
     *
     * 刻意不跟 [KEY_WEBDAV_SYNC_MODE] 放设备态：前缀描述的是"云端那份东西落哪"，
     * 换台机器装上，落的位置跟原来一致，跟着设置快照一起迁移才符合直觉。
     * 它与快照也有轻度自指（恢复会改写"下次同步看哪个目录"），但收敛方向与
     * 换机迁移的意图一致，可以留；同步范围则不行，见 [KEY_WEBDAV_SYNC_SECTIONS]。
     */
    private const val KEY_WEBDAV_PREFIX = "webdav_prefix"

    /**
     * 同步范围 —— 存**设备态**库，刻意不进云备份。
     *
     * 它决定"设置快照该包含什么"，而设置快照又是它要控制的内容 —— **自指**：
     * 放在可迁移库时，用户改完勾选，下一次带拉取的同步（手动或 worker）只要云端
     * 被判"更新"，整个设置分区连同这个键一起被云端旧值盖回，本机的勾选**永远无法
     * 在拉取中幸存**，表现成"勾选后无法保存，重开又是默认"。升级后首次同步时
     * 内容指纹空白（neverObserved，见 [app.fjj.stun.backup.WebDavBackupManager.exportParts]）
     * 云端无条件赢，症状必然复现。
     *
     * 与 [KEY_WEBDAV_SYNC_MODE] 同款论证："参与哪些分区"是本机对这条链路的运维意图，
     * 跨设备迁移毫无意义 —— 真要换机，重新勾一次是几秒钟的事，被云端悄悄改写才是事故。
     */
    private const val KEY_WEBDAV_SYNC_SECTIONS = "webdav_sync_sections"

    /**
     * 同步模式 —— 存**设备态**库，刻意不进云备份。
     *
     * 它决定「本机是否参与同步」，是本机策略：若能被云端恢复覆盖，就会出现自指
     * （恢复一次设置把本机模式改掉，下一轮同步行为突变）。同 [KEY_WEBDAV_PIN]，
     * 属于「钥匙类」设备态。取值见 [app.fjj.stun.backup.WebDavSyncMode]。
     */
    private const val KEY_WEBDAV_SYNC_MODE = "webdav_sync_mode"

    /**
     * 各分区「内容修改时间」与内容指纹 —— 同步时判断该拉还是该推的唯一依据，
     * 同样是设备态（描述的是**本机**这份数据的状态）。
     *
     * 键形如 `webdav_sync_mtime_<分区 id>` / `webdav_sync_hash_<分区 id>`。
     * "profiles"（节点）不是 [app.fjj.stun.backup.BackupSection]，但它同样参与同步，
     * 因此也用同一套键，只是它的 id 固定为 [app.fjj.stun.backup.WebDavBackupManager.PROFILES_SYNC_ID]。
     */
    private const val KEY_WEBDAV_SYNC_MTIME_PREFIX = "webdav_sync_mtime_"
    private const val KEY_WEBDAV_SYNC_HASH_PREFIX = "webdav_sync_hash_"

    /** 首次进入「仅下载/双向」时是否已经推过一份本机兜底快照。 */
    private const val KEY_WEBDAV_SYNC_BOOTSTRAPPED = "webdav_sync_bootstrapped"

    fun getWebDavUrl(context: Context): String = getPrefs(context).getString(KEY_WEBDAV_URL, "") ?: ""
    fun getWebDavUser(context: Context): String = getPrefs(context).getString(KEY_WEBDAV_USER, "") ?: ""
    /** Keystore 加密存储，读取时解密；密钥不可用（如异地恢复）返回空 */
    fun getWebDavPass(context: Context): String = KeystoreUtils.decrypt(getPrefs(context).getString(KEY_WEBDAV_PASS, "") ?: "")
    fun getWebDavPin(context: Context): String = KeystoreUtils.decrypt(devicePrefs(context).getString(KEY_WEBDAV_PIN, "") ?: "")
    fun isWebDavAutoBackupEnabled(context: Context): Boolean = getPrefs(context).getBoolean(KEY_WEBDAV_AUTO, false)
    // 设备态：上次备份时间，不参与云备份
    fun getWebDavLastBackupTime(context: Context): Long = devicePrefs(context).getLong(KEY_WEBDAV_LAST, 0L)

    /**
     * 服务器凭据进可迁移库（pass 密文经快照自动解密导出）；
     * 备份 PIN 进设备态库 —— 它是「备份文件的钥匙」，从结构上就进不了自己的备份。
     */
    fun saveWebDavConfig(context: Context, url: String, user: String, pass: String, pin: String) {
        getPrefs(context).edit {
            putString(KEY_WEBDAV_URL, url.trim())
            putString(KEY_WEBDAV_USER, user.trim())
            putString(KEY_WEBDAV_PASS, KeystoreUtils.encrypt(pass))
        }
        devicePrefs(context).edit { putString(KEY_WEBDAV_PIN, KeystoreUtils.encrypt(pin)) }
    }

    /**
     * 首启默认备份 PIN：从未配置过时生成随机 6 位「字母+数字」（大写、剔除
     * I/O/0/1 易混淆字符——它要在新设备上手工重输），Keystore 加密落盘 →
     * WebDAV 自动备份开箱即配（只差服务器凭据）。
     * 只认「存储值是否为空」：密文存在但解密失败（如 Keystore 重置）时**不**静默
     * 换新——云上的旧备份仍按旧 PIN 加密，覆盖生成会让用户对不上号；
     * 那种场景让用户手动重输旧 PIN 或显式改 PIN。
     * Keystore 不可用时 encrypt 返回 ""，此时不写入（避免存了个空 PIN 还以为成功）。
     */
    fun ensureWebDavPin(context: Context): String? {
        val prefs = devicePrefs(context)
        if (!prefs.getString(KEY_WEBDAV_PIN, "").isNullOrBlank()) return null
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // 无 I O 0 1
        val random = java.security.SecureRandom()
        val generated = (1..6).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
        val encrypted = KeystoreUtils.encrypt(generated)
        if (encrypted.isBlank()) return null
        prefs.edit { putString(KEY_WEBDAV_PIN, encrypted) }
        return generated
    }

    fun setWebDavAutoBackup(context: Context, enabled: Boolean) {
        getPrefs(context).edit { putBoolean(KEY_WEBDAV_AUTO, enabled) }
    }

    // 自动备份间隔（小时）。WorkManager 调度与列表状态点（绿/红）都以它为基准。
    fun getWebDavBackupIntervalHours(context: Context): Long =
        getPrefs(context).getLong(KEY_WEBDAV_INTERVAL_H, 24L)

    fun saveWebDavBackupIntervalHours(context: Context, hours: Long) {
        if (hours in 1..720) getPrefs(context).edit { putLong(KEY_WEBDAV_INTERVAL_H, hours) }
    }

    /**
     * 备份前缀（已归一化）；空串＝不启用，沿用历史路径。
     *
     * 写和读**都**过一遍归一化：它会原样拼进 WebDAV 路径段，而这个值会从 WebUI / MCP
     * 这些不受信任的入口进来 —— 只洗一次等于把另外几个入口留成裸的。
     */
    fun getWebDavPrefix(context: Context): String =
        app.fjj.stun.backup.WebDavBackupManager.sanitizePrefix(
            getPrefs(context).getString(KEY_WEBDAV_PREFIX, "") ?: ""
        )

    fun saveWebDavPrefix(context: Context, prefix: String) {
        getPrefs(context).edit {
            putString(KEY_WEBDAV_PREFIX, app.fjj.stun.backup.WebDavBackupManager.sanitizePrefix(prefix))
        }
    }

    /**
     * 参与这条 WebDAV 链路的分区 id。
     *
     * 必须区分「键不存在」与「显式空集」：
     * - 键不存在（旧版本 / 首次配置）→ 回落全量分区，老用户升级后分区不会静默地不备份；
     * - 显式空集 → 用户把三类分区全取消了，只想同步节点，不能回弹成全量。
     *
     * 所以这里**不用** [SharedPreferences.getStringSet]：AOSP 里 `putStringSet(key, emptySet())`
     * 会直接 `remove(key)`（Javadoc 明写 "If the set is empty the value is removed"），
     * 空集根本存不进去 —— 那种实现下"只备份节点"这个选择是不可达的。
     * 换成逗号串后，空串是合法值且能被持久化；判据用 [SharedPreferences.contains]，
     * 而不是默认值（`getString` 的默认值在"键不存在"和"值为空串"上分不出来）。
     * 节点（profiles）不是分区、恒定参与，不在这个集合里。
     */
    fun getWebDavSyncSections(context: Context): Set<String> {
        ensureWebDavScopeKeyMigrated(context)
        val prefs = getDevicePrefs(context)
        if (!prefs.contains(KEY_WEBDAV_SYNC_SECTIONS)) return allWebDavSectionIds().toSet()
        val raw = prefs.getString(KEY_WEBDAV_SYNC_SECTIONS, "") ?: ""
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /** 只保留已登记过的分区 id，过滤掉外部输入（WebUI / MCP）里可能塞进来的未知串。 */
    fun saveWebDavSyncSections(context: Context, sections: Set<String>) {
        val known = allWebDavSectionIds().toSet()
        val kept = sections.filter { it in known }.toSet()
        getDevicePrefs(context).edit { putString(KEY_WEBDAV_SYNC_SECTIONS, kept.joinToString(",")) }
    }

    /** 所有已登记分区的 id —— UI 渲染复选框用它，新增分区自动出现，不必改调用方。 */
    fun allWebDavSectionIds(): List<String> = app.fjj.stun.backup.BackupSections.all.map { it.id }

    // 设备态：上次备份时间，写路径同样落设备态库
    fun saveWebDavLastBackupTime(context: Context, time: Long) {
        devicePrefs(context).edit { putLong(KEY_WEBDAV_LAST, time) }
    }

    /**
     * 上次「跑完一次同步」的时间。与「上次备份」分开记：
     * 仅下载模式**根本不上传**，若共用同一个字段，UI 上的"上次备份"会永远停在很久以前，
     * 用户会以为同步坏了。
     */
    fun getWebDavLastSyncTime(context: Context): Long = devicePrefs(context).getLong(KEY_WEBDAV_LAST_SYNC, 0L)

    fun saveWebDavLastSyncTime(context: Context, time: Long) {
        devicePrefs(context).edit { putLong(KEY_WEBDAV_LAST_SYNC, time) }
    }

    // ── WebDAV 同步模式与分区同步指纹（均为设备态，结构上不进云备份） ──

    fun getWebDavSyncMode(context: Context): app.fjj.stun.backup.WebDavSyncMode =
        app.fjj.stun.backup.WebDavSyncMode.fromId(devicePrefs(context).getString(KEY_WEBDAV_SYNC_MODE, null))

    fun saveWebDavSyncMode(context: Context, mode: app.fjj.stun.backup.WebDavSyncMode) {
        devicePrefs(context).edit { putString(KEY_WEBDAV_SYNC_MODE, mode.id) }
    }

    /**
     * 一个分区的本地同步指纹：**内容修改时间** + 内容指纹。
     *
     * 为什么要两个：本机没有在每个设置写入点埋钩子（80+ 处，漏一个就是静默不同步），
     * 改为同步时用 [hash] 与上次记录的指纹比对来**推断**"本机这份内容被改过"，
     * 改过才把 [mtime] 抬到当前时间。两者必须成对使用，单独一个都判不出来。
     */
    data class SyncStamp(val mtime: Long, val hash: String)

    fun getWebDavSyncStamp(context: Context, sectionId: String): SyncStamp = devicePrefs(context).let { p ->
        SyncStamp(
            mtime = p.getLong(KEY_WEBDAV_SYNC_MTIME_PREFIX + sectionId, 0L),
            hash = p.getString(KEY_WEBDAV_SYNC_HASH_PREFIX + sectionId, "") ?: "",
        )
    }

    fun saveWebDavSyncStamp(context: Context, sectionId: String, mtime: Long, hash: String) {
        devicePrefs(context).edit {
            putLong(KEY_WEBDAV_SYNC_MTIME_PREFIX + sectionId, mtime)
            putString(KEY_WEBDAV_SYNC_HASH_PREFIX + sectionId, hash)
        }
    }

    /**
     * 首次进入「仅下载 / 双向」时是否已经推过一份**本机兜底快照**。
     *
     * 用户明确要求：先把本机现状留一份后路，再去拉云端。否则云端那份若本身不对，
     * 本机就只剩被覆盖后的样子，没有可退的副本。
     */
    fun isWebDavSyncBootstrapped(context: Context): Boolean =
        devicePrefs(context).getBoolean(KEY_WEBDAV_SYNC_BOOTSTRAPPED, false)

    fun setWebDavSyncBootstrapped(context: Context, value: Boolean) {
        devicePrefs(context).edit { putBoolean(KEY_WEBDAV_SYNC_BOOTSTRAPPED, value) }
    }

    // ── WebDAV 设置备份 ──

    /**
     * `stun_settings` 全量快照。
     *
     * **不需要任何「哪些键要备份」的清单**，这是本次改造的核心：
     * - 遍历全部键 ⇒ 新增普通设置字段**自动纳入**，零代码改动；
     * - 类型标签由 [SettingsBackupCodec] 从运行时值推导（防 Gson 把数字统一变 Double）；
     * - 密钥字段由 `ENC:` 前缀**自动识别**：解出明文导出，恢复时本机重新加密，
     *   因此新增密钥字段也不再需要特判；
     * - 设备态根本不在这个库里（见 [DEVICE_PREF_NAME]），从结构上就无法泄漏。
     *
     * 唯一无法分类的值会打告警，杜绝「将来某个字段静默漏备份」。
     */
    fun webDavSettingsSnapshot(context: Context): Map<String, Map<String, Any?>> {
        // 迁移未跑完前，设备态键还留在本库，必须先搬走再导出
        ensureDeviceStateMigrated(context)
        ensureWebDavScopeKeyMigrated(context)
        val out = LinkedHashMap<String, Map<String, Any?>>()
        getPrefs(context).all.forEach { (key, value) ->
            val entry = SettingsBackupCodec.encode(value) { KeystoreUtils.decrypt(it) }
            if (entry == null) {
                StunLogger.w(TAG, "Backup snapshot: unsupported value type for key=$key, skipped (check the new field's type)")
                return@forEach
            }
            if (SettingsBackupCodec.isKeystoreCipher(value as? String) &&
                !SettingsBackupCodec.isEncrypted(entry)
            ) {
                StunLogger.w(TAG, "Backup snapshot: key=$key is a secret field but cannot be decrypted on this device, exported as-is (may not restore on another device)")
            }
            out[key] = entry
        }
        return out
    }

    /**
     * 应用云端设置快照。
     *
     * 条目带 `enc` 标记时用本机 Keystore 重新加密后落盘；
     * 条目未标记、但本机该键**原本就是密文**时同样重新加密（兼容历史备份里
     * `webdav_pass` 以明文形态导出的旧格式）。加密失败宁可跳过，也不落明文。
     */
    fun applyWebDavSettingsSnapshot(context: Context, snapshot: Map<String, Map<String, Any?>>) {
        val prefs = getPrefs(context)
        val existing = prefs.all
        prefs.edit {
            snapshot.forEach { (key, entry) ->
                // 历史备份可能残留设备态键（旧版未排除 last_update_time 等；以及旧版曾把
                // 同步范围放本库 —— 云端快照里还会漂一段时间），一律不回流到可迁移库；
                // 新增设备态字段本就不会出现在新快照里。
                if (key in LEGACY_DEVICE_LOCAL_KEYS || key == KEY_WEBDAV_SYNC_SECTIONS) return@forEach
                val decoded = SettingsBackupCodec.decode(
                    entry = entry,
                    encryptSecret = { KeystoreUtils.encrypt(it) },
                    forceEncrypt = SettingsBackupCodec.isKeystoreCipher(existing[key] as? String),
                )
                if (decoded == null) {
                    StunLogger.w(TAG, "Restore settings: entry for key=$key corrupt/unknown type/encryption failed, skipped")
                    return@forEach
                }
                when (decoded.type) {
                    SettingsBackupCodec.STRING -> putString(key, decoded.value as String)
                    SettingsBackupCodec.BOOL -> putBoolean(key, decoded.value as Boolean)
                    SettingsBackupCodec.INT -> putInt(key, (decoded.value as Number).toInt())
                    SettingsBackupCodec.LONG -> putLong(key, (decoded.value as Number).toLong())
                    SettingsBackupCodec.FLOAT -> putFloat(key, (decoded.value as Number).toFloat())
                    SettingsBackupCodec.STRING_SET -> putStringSet(
                        key,
                        (decoded.value as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
                    )
                }
            }
        }
    }
}
