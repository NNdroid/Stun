let urlParams = new URLSearchParams(window.location.search);
let token = urlParams.get('token') || localStorage.getItem('web_auth_token') || '';
if (urlParams.get('token')) {
  localStorage.setItem('web_auth_token', urlParams.get('token'));
}

let currentLang = 'zh-CN';
let currentTheme = 'dark';
let currentTab = 'overview';
let autoScroll = true;
let allApps = [];
let allNodeApps = [];
let appIconCacheBuster = Date.now();
let allProfiles = [];
// 列表筛选 tab：'all' | 'fav' | 'recent'（与手机端 chip_group_node_tabs 同一套语义）。
let profileFilter = 'all';
let allConnections = [];
let connsCurrentPage = 1;
const CONNS_PAGE_SIZE = 25;
let currentVpnState = 'DISCONNECTED';
let profileDelays = {}; // map of profileId -> { ok, latencyMs, display, testing }

let settingsTokens = {
  randomToken: '',
  permanentToken: '',
  customToken: ''
};

// 当前 WebDAV 同步模式（upload / download / both）。只驱动前端文案与按钮行为，
// 真正落库在 /api/webdav/config。默认仅上传，与 Android 端一致。
let webdavSyncMode = 'upload';

const I18N = {
  'zh-CN': {
active_route_direct: "直连", active_route_proxy: "代理", active_route_direct_title: "直连连接", active_route_proxy_title: "代理转发连接",
    edit_sec_1_title: "🖥️ 基础连接与 SSH 认证",
    edit_profile_icon_label: "节点图标",
    edit_profile_icon_emoji_placeholder: "输入 Emoji",
    edit_profile_icon_choose_image: "选择图片",
    edit_profile_icon_default: "恢复默认",
    edit_profile_icon_uploading: "正在压缩并上传图标…",
    edit_profile_icon_upload_failed: "图标上传失败",
    edit_profile_icon_invalid_emoji: "请输入有效的 Emoji（最多 16 个字符）。",
    edit_profile_icon_image_too_large: "图片过大或无法处理。",
    edit_profile_background_label: "节点卡片背景",
    edit_profile_background_default: "跟随主题",
    edit_profile_background_solid: "纯色",
    edit_profile_background_gradient: "渐变",
    edit_profile_background_image: "图片",
    edit_profile_background_choose: "选择背景图片",
    edit_profile_background_reset: "恢复主题默认",
    edit_profile_background_start: "起始颜色",
    edit_profile_background_end: "结束颜色",
    edit_profile_background_angle: "渐变方向",
    edit_profile_background_focus_x: "水平焦点",
    edit_profile_background_focus_y: "垂直焦点",
    edit_profile_background_uploading: "正在压缩并上传背景图片…",
    edit_profile_background_upload_failed: "背景图片上传失败",
    edit_sec_2_title: "🚀 传输协议与专属配置",
    edit_sec_3_title: "🛡️ 安全加密与指纹校验",
    edit_sec_4_title: "🌐 节点独立分流与规则覆盖",
    edit_name_placeholder: "例如：东京高速节点",
    edit_ssh_addr_placeholder: "IP:Port 或 域名:端口",
    edit_user_placeholder: "例如：root",
    secret_saved_hint: "已保存 · 留空则不修改",
    secret_empty_hint: "未设置",
    edit_key_pass_placeholder: "无口令可留空",
    edit_proxy_addr_placeholder: "IP:Port 或 域名:端口",
    edit_custom_host_placeholder: "例如：cloudflare.com",
    edit_server_name_placeholder: "TLS 握手 SNI 域名",
    edit_custom_path_placeholder: "/path/to/stream",
    edit_udp_psk_placeholder: "预共享密钥",
    edit_noise_pk_placeholder: "Base64 或 Hex 格式公钥",
    edit_ssh_fp_placeholder: "SHA256:... 或 MD5:...",
    edit_cert_fp_placeholder: "AA:BB:CC:DD...",
    edit_auth_token_placeholder: "例如：Token_Secret_888",
    btn_fetch_ssh_fp_title: "一键查询服务器 SSH 主机公钥指纹并填入",
    btn_details_ssh_title: "查询 SSH 主机密钥详情",
    btn_fetch_cert_fp_title: "一键查询服务器 TLS 证书指纹并填入",
    btn_details_cert_title: "查询 TLS 证书详细信息",

    info_target_address: "目标地址",
    info_server_banner: "服务端 Banner",
    info_public_key_type: "公钥算法类型",
    info_handshake_latency: "握手耗时",
    info_sha256_fingerprint: "SHA-256 指纹",
    info_md5_fingerprint: "MD5 指纹",
    info_sha1_fingerprint: "SHA-1 指纹",
    info_sni: "SNI 域名",
    info_subject: "主题 (Subject)",
    info_issuer: "颁发者 (Issuer)",
    info_sans: "备用名称 (SANs)",
    info_cert_validity: "证书有效期",
    info_cert_expired: "❌ 已过期",
    info_days_remaining: "✓ 剩余 {days} 天",
    info_signature_alg: "签名算法",
    info_public_key_alg: "公钥算法",
    info_tls_version: "TLS 版本",
    info_alpn_negotiation: "ALPN 协商",
    info_duration_ms: "耗时 {ms} ms",

    opt_tunnel_tls: "TLS (标准 TLS 加密隧道)",
    opt_tunnel_ws: "WS (WebSocket 明文)",
    opt_tunnel_wss: "WSS (WebSocket over TLS)",
    opt_tunnel_h2: "H2 (HTTP/2 over TLS)",
    opt_tunnel_h2c: "H2C (HTTP/2 Cleartext)",
    opt_tunnel_http: "HTTP (HTTP 代理隧道)",
    opt_tunnel_base: "BASE (直连 TCP 纯净隧道)",
    opt_tunnel_quic: "QUIC (QUIC 快速数据报)",
    opt_tunnel_grpc: "gRPC (gRPC over TLS)",
    opt_tunnel_grpcc: "gRPCC (gRPC Cleartext)",
    opt_tunnel_h3: "H3 (HTTP/3 over QUIC)",
    opt_tunnel_wt: "WebTransport",
    opt_tunnel_masque: "MASQUE (HTTP/3 IP 代理)",
    opt_tunnel_xhttp: "XHTTP (流式多路复用 HTTP)",
    opt_tunnel_xhttpc: "XHTTPC (XHTTP Cleartext)",
    opt_tunnel_dns: "DNS Tunnel (SSH-over-DNS)",
    opt_tunnel_kcp: "KCP (SSH-over-KCP 抗丢包)",
    opt_tunnel_udpc: "UDP Custom (自定义混淆 UDP 隧道)",
    opt_alpn_h3_h2: "h3,h2 (H3 优先 / 自动回退)",
    opt_alpn_h2_h3: "h2,h3 (H2 优先 / 自动回退)",
    opt_alpn_h3: "h3 (仅 HTTP/3)",
    opt_alpn_h2: "h2 (仅 HTTP/2)",
    opt_dns_txt: "TXT (推荐)",
    details_modal_title: "ℹ️ 详细信息",
    btn_details_copy: "📋 复制详情",
    btn_details_apply: "✓ 应用指纹",
    btn_details_close: "关闭",
    label_edit_noise_public_key: "Noise 服务端公钥 (可选，Curve25519 Hex/Base64)：",

    label_edit_verify_ssh_fp: '🔑 校验 SSH 主机公钥指纹 (Verify Host Key)',
    error_invalid_address: "地址格式无效 (host:port 或 host:端口范围)",
    error_invalid_address_single_port: "地址格式无效 (host:port)。该协议不支持端口范围。",
    hint_proxy_range: "UDP Custom 可填写端口范围（如 1.1.1.1:1024-23000），每个包发往不同端口，规避单端口限速。",
    error_udp_psk_required: "UDP Custom 必须填写 PSK",
    error_udp_magic: "Magic 必须恰好为 4 个 UTF-8 字节，例如 UDPC",
    error_noise_public_key: "公钥必须是 64 位十六进制或 32 字节 Base64",
    error_dns_noise_record_type: "Noise 加密不能使用 A/AAAA 记录类型",
    error_xhttp_chunk_size: "分块大小只能为 0，或 16 到 900 KB",
    error_xhttp_padding: "填充规则请填 400-600、BELOW:MIN-MAX 分段、off，或留空",
    error_xhttp_window_size: "发送窗口只能是 0，或 1 到 64 MiB",
    error_xhttp_max_conns: "会话上限只能是 0 或正整数",
    error_xhttp_max_concurrent_poll_requests: "并发 Poll 请求数只能是 0（默认 8），或 1 到 32（1 = 串行）",
    error_ecmp_race_count: "ECMP 竞速端口数只能是 0/1（关闭），或 2 到 16",
    label_edit_xhttp_padding: "帧填充规则（留空 = 默认 400-600）：",
    label_edit_xhttp_window_size: "发送窗口 MiB (0 = 默认 8，范围 1-64)：",
    label_edit_xhttp_max_conns: "并发会话上限 (0 = 默认 2000)：",
    label_edit_xhttp_max_concurrent_poll_requests: "Poll 并发请求数 (0 = 默认 8，范围 1-32)：",
    label_edit_ecmp_race_count: "ECMP TCP 竞速端口数 (0 = 关闭，范围 2-16)：",
    note_edit_ecmp_race_count: "TCP 隧道建连时并发竞速不同源端口，择优走更快的 ECMP 路径。",
    note_edit_xhttp_padding: "例如 400-600、23:120-200,400:400-600、off",
    xhttp_psk_required: "XHTTP v6 始终需要 32 字节 PSK（64 位十六进制或 43 位无填充 Base64URL）",
    error_xhttp_psk_format: "请输入有效的 32 字节 PSK（64 位十六进制或 43 位无填充 Base64URL）",
    error_invalid_host_only: "请填写对端 IP（ICMP 无端口，格式如 1.1.1.1 或 IPv6）",
    error_invalid_dns_servers: "请填写至少一个 DNS 服务器（逗号或换行分隔，可用 udp/tcp/tls/dot/https:// 前缀）",
    error_invalid_path: "路径必须以 / 开头",
    error_invalid_number: "请输入合法的整数",
    error_invalid_mtu_probe: "MTU 探测只能留空、auto、on/true/1 或 off/false/0",
    error_invalid_masque_alpn: "Masque ALPN 只能是 auto、h3 或 h2",
    warn_psk_short: "PSK 少于 16 字符，安全性偏弱",
    warn_xhttp_no_fingerprint: "xHTTP 未校验证书指纹，存在中间人风险",
    label_edit_padding_min_bytes: "最小填充字节数 (0 = 默认 1420，负数关闭)：",
    label_edit_masque_alpn: "Masque ALPN（仅 masque）：",
    error_heartbeat_interval: "心跳间隔只能为 0，或 5000 到 300000 ms",
    label_edit_ssh_fp: 'SSH 公钥指纹 (SHA256 / MD5)：',
    btn_fetch_fp: '🔍 获取指纹',
    btn_details: 'ℹ️ 详情',
    ssh_details_title: 'ℹ️ SSH 服务器主机公钥详情',
    tls_details_title: 'ℹ️ TLS 服务器证书详细信息',
    toast_ssh_fp_success: '✓ 成功获取 SSH 主机指纹！',
    toast_cert_fp_success: '✓ 成功获取 TLS 证书指纹！',
    toast_missing_ssh_addr: '✕ 请先填写 SSH 服务器地址',
    toast_missing_proxy_addr: '✕ 请先填写代理目标地址或 SSH 地址',
    toast_fetch_failed: '✕ 获取信息失败: {msg}',
    toast_details_copied: '✓ 详细信息已复制到剪贴板！',
    toast_fp_applied: '✓ 已应用指纹到配置并开启校验！',

    page_title: '🦊 Stun · Web 控制台',
    theme_toggle_title: '切换亮暗主题',
    toast_vpn_connecting: '正在连接 VPN...',
    toast_vpn_disconnected: '已断开 VPN 连接',
    toast_switched_node: '✓ 已切换至节点 "{name}"',
    toast_deleted_node: '✓ 已删除节点 "{name}"',
    toast_enter_pin: '✕ 请输入 PIN 码',
    toast_export_failed: '✕ 导出失败，请重试',
    toast_logs_cleared: '✓ 已清空控制台日志',
    toast_profile_updated: '✓ 节点 "{name}" 配置已保存！',
    toast_profile_update_failed: '✕ 保存节点配置失败，请重试',
    file_loaded_toast: '✓ 已成功载入文件 "{name}"',
    btn_test_latency_all: '⚡ 测速全部',
    btn_ping: '⚡ 测速',
    toast_latency_tested: '✓ 节点 "{name}" 延迟测试: {delay}',
    toast_all_latency_tested: '✓ 已完成全部节点延迟测试！',
    toast_latency_failed: '✕ 测速失败，请检查网络',
    tab_overview: '📊 概览看板',
    tab_profiles: '🚀 节点管理',
    tab_conntrack: '🔍 连接跟踪',
    tab_settings: '⚙️ 系统设置',
    tab_mcp: '🌐 MCP 控制台',
    tab_logs: '📜 实时日志',
    tab_crashes: '💥 崩溃历史',
    crash_type_all: '全部',
    crash_type_jvm: 'JVM 崩溃',
    crash_type_go: '引擎 Panic',
    crash_count: '{count} / {total} 条',
    crash_empty: '✅ 暂无崩溃记录',
    crash_none_filtered: '🔍 该类型下没有记录',
    crash_loading: '⏳ 正在加载崩溃记录…',
    crash_load_failed: '崩溃记录加载失败：{error}',
    crash_show_detail: '▾ 展开完整堆栈',
    crash_hide_detail: '▴ 收起完整堆栈',
    crash_copied: '已复制完整崩溃报告',
    crash_deleted: '已删除该条记录',
    crash_delete_failed: '删除失败：{error}',
    crash_delete_confirm: '确认删除这条崩溃记录？',
    crash_cleared: '已清空 {count} 条崩溃记录',
    crash_clear_failed: '清空失败：{error}',
    crash_clear_confirm: '确认清空全部 {count} 条崩溃记录？此操作不可撤销。',
    crash_already_empty: '崩溃记录已经是空的',
    stat_selected: '🎯 当前选中节点',
    stat_speed: '⚡ 实时速率 (↑ / ↓)',
    stat_total: 'Σ 累计传输总量',
    stat_filter: '🔀 应用分流状态',
    quality_title: '📶 连接质量',
    quality_current: '当前 RTT',
    quality_average: '平均 RTT',
    quality_jitter: '抖动',
    quality_loss: '丢包率',
    quality_min: '最小 RTT',
    quality_max: '最大 RTT',
    quality_p95: 'P95 RTT',
    quality_samples: '样本',
    server_banner_title: '🖥️ 服务端 Banner',
    server_banner_version_label: 'SSH 服务器标识',
    stat_active_conns: '当前活跃连接数',
    stat_total_conns: '累计建立连接总数',
    stat_route_hit_rate: '路由缓存命中率',
    conntrack_title: '实时活跃连接跟踪',
    domain_ranking_title: '域名实时流量榜 (Top Domains)',
    search_conns_placeholder: '搜索连接目标、域名或端口...',
    no_active_conns: '当前暂无活跃的网络连接',
    no_domain_activity: '暂无活跃域名流量数据',
    pagination_info: '第 {page} / {totalPages} 页 (共 {total} 条连接)',
    btn_page_first: '⏮ 首页',
    btn_page_prev: '◀ 上一页',
    btn_page_next: '下一页 ▶',
    btn_page_last: '末页 ⏭',
    btn_refresh: '刷新',
    th_target: '目标地址 (Target)',
    conntrack_domain_note: "域名可能由应用请求提供或由流量嗅探恢复；当前数据不包含可验证的来源标记。",
    conntrack_geo_note: "GeoSite / GeoIP 标签仅显示当前已配置规则的实际命中；IP 定位为数据库估算，需要 City 数据库。",
    conntrack_geo_site: 'GeoSite',
    conntrack_geo_ip: 'GeoIP',
    conntrack_geo_approx: '估算位置',
    conntrack_geo_unavailable: 'IP 定位不可用',
    conntrack_geo_asn: 'ASN',
    conntrack_geo_asn_pending: 'ASN 数据库尚不可用。',
    conntrack_geo_asn_source: 'ASN 数据：DB-IP Lite · CC BY 4.0',
    conntrack_load_failed: "连接信息加载失败，请稍后重试。",
    app_inventory_consent_required: "请先在 Stun 的应用分流页面查看并接受应用清单说明。",
    th_proxy: '出站路由 (Outbound)',
    th_traffic: '传输流量 (↑ / ↓)',
    th_duration: '持续时间',
    stat_unselected: '未选择节点',
    stat_not_configured: '未配置',
    quick_profiles: '🚀 快捷节点列表',
    btn_manage_all: '管理全部',
    btn_export_backup: '📦 导出加密备份',
    btn_add_profile: '➕ 导入 / 添加节点',
    profiles_title: '🚀 已保存节点',
    no_profiles: '暂无节点，点击上方“导入 / 添加节点”导入',
    btn_select_this: '选用此节点',
    badge_selected: '✓ 当前选中',
    btn_edit_profile: '✏️ 编辑',
    btn_delete: '删除',
    confirm_delete: '确定要删除节点 "{name}" 吗？',
    modal_add_title: '➕ 导入 / 添加节点',
    file_drop_title: '点击选择或拖放配置文件到此处导入',
    file_drop_desc: '支持 .json, .txt, .bak 或加密备份文件',
    or_paste_text: '或者直接粘贴文本',
    import_placeholder: '粘贴手机端加密分享码、备份文本或JSON节点配置...',
    import_pin_label: '🔒 解密 PIN 码：',
    import_pin_placeholder: '若为加密分享码/备份，请输入 PIN（明文配置可留空）',
    pin_detected_badge: '✓ 检测到加密数据',
    btn_cancel: '取消',
    btn_import_now: '导入',
    import_success: '✓ 成功导入 {count} 个节点！',
    import_failed: '✕ 导入失败，请检查内容或 PIN 码',
    import_empty_error: '✕ 请粘贴或载入导入内容',
    modal_export_title: '📦 导出节点加密备份',
    export_pin_label: '设定加密保护 PIN（字母+数字，至少 4 位）：',
    export_pin_placeholder: '输入 PIN（字母+数字，至少 4 位）',
    btn_gen_pin: '🎲 随机生成',
    export_result_label: '加密备份数据（Base64）：',
    btn_export_cancel: '关闭',
    btn_export_exec: '立即生成加密备份',
    btn_export_copy: '📋 复制备份',
    export_success: '✓ 已成功生成加密备份！PIN 码为：{pin}',
    export_copied: '✓ 加密备份内容已复制到剪贴板！',
    modal_edit_title: '✏️ 编辑节点配置',
    label_edit_name: '节点名称：',
    label_edit_note: "备注：",
    label_edit_favorite: "⭐ 收藏此节点",
    edit_note_placeholder: "可选，仅本机显示",
    badge_from_subscription: "📡 订阅",
    filter_tab_all: "全部 ({count})",
    filter_tab_favorites: "收藏 ({count})",
    filter_tab_recent: "最近 ({count})",
    filter_empty: "当前筛选下没有节点",
    fav_add: "收藏",
    fav_remove: "取消收藏",
    label_edit_ssh_addr: 'SSH 服务器地址：',
    label_edit_auth_type: 'SSH 认证方式：',
    opt_auth_password: '密码认证 (Password)',
    opt_auth_key: '私钥认证 (Private Key)',
    label_edit_user: 'SSH 用户名：',
    label_edit_pass: 'SSH 密码：',
    label_edit_key_pass: '私钥口令 (Key Passphrase)：',
    label_edit_private_key: '私钥内容 (OpenSSH / RSA / Ed25519)：',
    label_edit_tunnel_type: '传输协议 (Tunnel Type)：',
    label_edit_proxy_addr: '代理目标地址 (Proxy Addr)：',
    label_edit_proxy_icmp: 'ICMP 对端 IP（无端口）：',
    label_edit_custom_host: '伪装域名 (Custom Host)：',
    label_edit_server_name: 'SNI 域名 (Server Name)：',
    label_edit_custom_path: '自定义路径 (Custom Path)：',
    label_edit_alpn: 'ALPN 协商 (ALPN)：',
    label_edit_http_payload: 'HTTP Payload (自定义请求头模版)：',
    label_edit_disable_status_check: '禁用 HTTP 200 响应状态码严格检查',
    label_edit_verify_cert: '🔒 校验服务器证书 SHA-256 指纹',
    label_edit_cert_fp: '证书 SHA-256 指纹 (Hex)：',
    label_edit_proxy_auth: '🔑 启用上游代理身份验证 (Proxy Auth)',
    label_edit_auth_token: 'Proxy Auth Token：',
    label_edit_auth_user: 'Proxy 用户名：',
    label_edit_auth_pass: 'Proxy 密码：',
    label_edit_dns_servers: 'DNS 服务器 (多个逗号分隔)：',
    label_edit_dns_domain: 'DNS 域名 (Tunnel Domain)：',
    label_edit_dns_type: 'DNS 记录类型 (Record Type)：',
    label_edit_dns_psk: 'DNS 隧道 PSK：',
    label_edit_dns_marker: '隧道标记 (Marker)：',
    error_field_required: '此项不能为空',
    error_invalid_server_name: 'SNI 不能包含空格',
    error_invalid_fingerprint: '无效的 SHA-256 指纹（64 位十六进制，可含冒号）',
    error_invalid_marker: '标记不能包含空格（最长 32 字符）',
    error_icmp_psk: 'ICMP PSK 必填（或填写 SSH 密码作为回退）',
    error_icmp_magic: '魔数需为 8 位十六进制或 0x 前缀',
    error_kcp_password: 'KCP 密码不能为空',
    label_edit_kcp_pass: 'KCP 密码 (Password)：',
    label_edit_kcp_crypt: 'KCP 加密方式：',
    label_edit_kcp_data_shards: 'Data Shards (数据分片)：',
    label_edit_kcp_parity_shards: 'Parity Shards (校验分片)：',
    label_edit_kcp_nodelay: '启用 KCP NoDelay 极速低延迟模式',
    label_kcp_mode: 'KCP 模式 (fast = 默认)：',
    label_edit_kcp_mode: 'KCP 模式 (fast = 默认)：',
    label_kcp_sndwnd: '发送窗口 (0 = 默认 128)：',
    label_kcp_rcvwnd: '接收窗口 (0 = 默认 512)：',
    label_kcp_mtu: 'MTU (0 = 默认 1350)：',
    label_kcp_nocomp: 'Snappy 压缩：',
    label_kcp_smuxver: 'SMUX 版本 (0 = 默认 2)：',
    label_kcp_keepalive: 'KeepAlive 秒 (0 = 默认 10)：',
    opt_kcp_mode_fast: 'Fast (默认)',
    opt_kcp_mode_normal: 'Normal',
    opt_kcp_mode_fast2: 'Fast2',
    opt_kcp_mode_fast3: 'Fast3',
    opt_kcp_nocomp_off: '启用压缩',
    opt_kcp_nocomp_on: '禁用压缩',
    label_edit_udp_custom_psk: 'UDP Custom PSK 密码：',
    label_edit_udp_custom_magic: 'Magic 识别码（4 个 UTF-8 字节）：',
    label_edit_dns_edns0: 'EDNS0 扩展（1232 字节应答，需与服务端一致）',
    label_edit_udp_custom_sockets: 'UDP 套接字数量 (0 = 默认 1)：',
    label_edit_udp_custom_paths: 'UDP 多路径并发数（随机目标端口，0 = 默认 32）：',
    label_edit_udp_custom_send_window: '发送窗口 (0 = 默认 256)：',
    label_edit_xhttp_chunk: '分块大小 KB (0 = 默认 256，范围 16-900)：',
    label_edit_xhttp_stream_mode: 'XHTTP 流模式：',
    label_edit_bind_interface: '绑定网络接口（如 wlan0，留空 = 默认）：',
    label_edit_outbound_network: '出站网络接口（严格锁定）：',
    note_edit_outbound_network: '自动模式跟随系统默认物理网络；选择具体接口后严格锁定出站，无匹配网络时不回落。',
    outbound_net_auto: '自动（跟随系统默认网络）',
    outbound_net_cellular: '移动数据',
    outbound_net_wifi: 'Wi-Fi',
    outbound_net_ethernet: '有线网口 / 以太网',
    outbound_net_usb: 'USB 网口',
    outbound_net_unsupported: '当前设备不支持',
    webdav_title: '☁️ WebDAV 云备份',
opt_tunnel_raw: 'RAW (直连 TCP，可开 TLS)',
opt_tunnel_websocket: 'WebSocket (可开 TLS)',
opt_tunnel_webtransport: 'WebTransport',
label_tunnel_tls: '🔒 TLS 加密',
    label_webdav_url: 'WebDAV 地址（备份自动存入其 Stun 目录）：',
    label_webdav_user: '账号：',
    label_webdav_pass: '密码 / 应用密码：',
    label_webdav_pin: '备份 PIN（字母+数字，至少 4 位）：',
    label_webdav_auto: '每日自动备份：',
    label_webdav_last: '上次备份：',
    label_webdav_last_sync: '上次同步：',
    label_webdav_interval: '自动备份间隔 (小时)：',
    label_webdav_sync_mode: '同步模式：',
    label_webdav_prefix: '备份前缀（可选）：',
    helper_webdav_prefix: '填 ht2 → 目录名为 ht2_20261006-173300；旧备份保留，但清除前缀前不再出现在列表中',
    label_webdav_sections: '同步内容：',
    webdav_section_profiles: '节点数据',
    webdav_section_settings: '全局设置',
    webdav_section_subscription: '订阅列表',
    webdav_section_subscription_usage: '订阅流量',
    webdav_section_locked: '（强制）',
    opt_webdav_auto_off: '关闭',
    opt_webdav_auto_on: '开启',
    opt_webdav_sync_upload: '仅上传',
    opt_webdav_sync_download: '仅下载',
    opt_webdav_sync_both: '双向',
    btn_webdav_backup: '☁️ 立即备份',
    btn_webdav_sync: '☁️ 立即同步',
    btn_webdav_save: '💾 保存配置',
    btn_webdav_restore: '📥 从云恢复',
    webdav_saved: '✓ WebDAV 配置已保存',
    webdav_sync_ok: '✓ 同步完成（{detail}）',
    webdav_sync_pulled: '拉取 {count} 项',
    webdav_sync_uptodate: '已是最新',
    webdav_sync_failed: '✕ 同步失败',
    webdav_backup_ok: '✓ WebDAV 备份完成（{count} 个节点；{sections}）',
    webdav_backup_ok_plain: '✓ WebDAV 备份完成（{count} 个节点）',
    webdav_pin_too_short: '备份 PIN 至少 4 位',
    webdav_restore_ok: '✓ 已从 WebDAV 恢复 {count} 个节点',
    webdav_restore_ok_full: '✓ 已从 WebDAV 恢复 {count} 个节点；{sections}',
    webdav_picker_title: '📥 选择要恢复的备份',
    webdav_no_backups: '服务器上没有找到备份',
    webdav_restore_confirm: '将从云端恢复节点（按 id 合并）与全局设置（不含备份 PIN），继续？',
    opt_tunnel_icmp: 'ICMP Custom (SSH-over-ICMP)',
    label_icmp_psk: 'PSK（预共享密钥）：',
    label_icmp_magic: 'Magic（8位十六进制，留空默认）：',
    ph_icmp_custom_magic: '留空=默认（8 位十六进制 或 0x）',
    label_icmp_family: 'IP 协议族：',
    label_icmp_mtu: 'MTU 模式：',
    label_icmp_max_payload: 'Max Payload (0 = 默认)：',
    label_icmp_pace: '发包间隔 ms (0 = 默认)：',
    label_icmp_id_range: 'Echo ID 池 (如 1000-1999)：',
    opt_icmp_family_auto: '自动',
    opt_icmp_family_v4: 'IPv4',
    opt_icmp_family_v6: 'IPv6',
    opt_icmp_mtu_probe: 'Probe（探测）',
    opt_icmp_mtu_auto: 'Auto',
    opt_icmp_mtu_fixed: 'Fixed（固定）',
    webdav_failed_generic: '✕ WebDAV 操作失败',
    opt_stream_auto: '自动（流式优先，轮询回退）',
    opt_stream_stream: '流式（强制流式下行）',
    opt_stream_poll: '轮询（强制轮询下行）',
    label_edit_heartbeat_interval: '心跳间隔 ms (0 = 默认 25000)：',
    label_edit_dns_override: '🌐 为此节点启用独立 DNS 与直连分流规则',
    label_edit_remote_dns: '节点专用远程 DNS：',
    label_edit_local_dns: '节点专用本地 DNS：',
    label_edit_udpgw_version: '节点专用 UDPGW 引擎：',
    label_edit_udpgw_addr: '节点专用 UDPGW 地址：',
    label_edit_geosite_direct: 'GeoSite 直连标签：',
    label_edit_geoip_direct: 'GeoIP 直连标签：',
    label_edit_app_override: '🔀 为此节点启用独立应用分流规则',
    node_mode_disallow: '🚫 <b>黑名单模式</b> (仅绕过勾选的应用)',
    node_mode_allow: '🚀 <b>白名单模式</b> (仅代理勾选的应用)',
    btn_save_node_edit: '💾 保存节点配置',
    filter_title: '🔀 全局已安装应用分流',
    btn_save_filter: '💾 仅保存应用分流',
    mode_disallow: '🚫 <b>黑名单模式</b> (仅绕过勾选的应用)',
    mode_allow: '🚀 <b>白名单模式</b> (仅代理勾选的应用)',
    search_placeholder: '搜索应用名称或包名...',
    btn_select_all: '全选 / 全不选',
    loading_apps: '加载已安装应用...',
    no_apps: '未找到已安装应用',
    filter_save_success: '✓ 应用分流设置已保存！',
    filter_save_failed: '✕ 保存失败，请重试',
    filter_status_allow: '白名单代理 ({count} 个)',
    filter_status_disallow: '黑名单绕过 ({count} 个)',
    btn_save_all_settings: '💾 保存全部设置',
    settings_core_title: '🚀 工作模式与网络核心',
    label_service_mode: '工作模式 (Service Mode)：',
    opt_mode_vpn: 'VPN 模式 (标准虚拟网卡)',
    opt_mode_tproxy: '透明代理模式 (TProxy 模式)',
    label_log_level: '日志等级 (Log Level)：',
    opt_log_debug: 'DEBUG (详细调试)',
    opt_log_info: 'INFO (常规运行 - 推荐)',
    opt_log_warn: 'WARN (警告提示)',
    opt_log_error: 'ERROR (仅错误)',
    label_remote_dns: '远程 DNS (Remote DNS)：',
    label_local_dns: '本地直连 DNS (Local DNS)：',
    settings_udpgw_title: '📡 UDP 网关设置 (UDPGW)',
    label_udpgw_version: 'UDP 网关引擎：',
    opt_udpgw_tun2proxy: 'tun2proxy (高性能 Rust 模块 - 默认)',
    opt_udpgw_badvpn: 'badvpn (传统兼容模式)',
    label_udpgw_addr: 'UDP 网关地址：',
    label_udpgw_max_sessions: 'UDP 会话上限：',
    helper_udpgw_max_sessions: '0 = 默认 1024',
    label_udpgw_idle_timeout: 'UDP 空闲超时（秒）：',
    helper_udpgw_idle_timeout: '0 = 默认 60 秒',
    settings_geodata_title: '🌐 地理数据与直连分流 (GeoData & Direct Routing)',
    btn_update_geodata: '🔄 立即更新 Geo 规则库',
    label_geosite_direct: 'GeoSite 直连域名标签：',
    label_geoip_direct: 'GeoIP 直连 IP 标签：',
    label_geosite_url: 'GeoSite 规则库下载地址：',
    label_geoip_url: 'GeoIP 规则库下载地址：',
    label_update_interval: '规则库自动更新周期 (秒)：',
    label_last_update: '上次更新时间：',
    never_updated: '从未更新',
    geodata_updating: '正在更新 Geo 规则库...',
    geodata_update_success: '✓ Geo 规则库更新成功！',
    geodata_update_failed: '✕ Geo 规则库更新失败，请检查网络',
    settings_system_title: '🔔 系统与状态通知',
    label_show_speed: '在系统通知栏中显示实时网速',
    settings_title: '🛡️ Web 控制台访问安全与 Token 认证',
    auth_mode_0_title: '<b>🎲 每次重启随机生成 (Random on Start)</b>',
    auth_mode_0_desc: '最高安全性。每次重启都会生成全新的 8 位随机 Token。',
    auth_mode_1_title: '<b>🔒 固定生成一次 / 永久保持 (Fixed Once / Permanent)</b>',
    auth_mode_1_desc: '生成后永久固定保存，适合加入手机/PC浏览器书签或桌面快捷方式，无需频繁扫码。',
    auth_mode_2_title: '<b>✏️ 自定义 Token 访问密码 (Custom Token)</b>',
    auth_mode_2_desc: '自行设定个性化访问口令（例如：foxvpn, 888888），方便记忆与多设备直接访问。',
    auth_mode_3_title: '<b>🌐 关闭认证 (免 Token 局域网直连)</b>',
    auth_mode_3_desc: '同 Wi-Fi 局域网内设备可直接输入 IP 与端口打开控制台，无需携带 ?token= 参数。',
    custom_token_label: '自定义访问密码 (Custom Token)：',
    custom_token_placeholder: '输入自定义 Token 口令，如 123456 或 mysecret',
    current_url_label: '🔗 当前生效访问完整地址 (Live Access URL)',
    btn_copy_url: '📋 复制链接',
    url_copied: '✓ 完整访问链接已复制到剪贴板！',
    settings_save_success: '✓ 全部设置已保存！',
    settings_group_save_success: '✓ 当前设置分组已保存！',
    btn_save_group: '保存此组',
    socks5_auth_pair_required: 'SOCKS5 用户名和密码必须同时填写，或同时留空。',
    settings_save_failed: '✕ 保存设置失败，请重试',
    btn_autoscroll_on: '⬇ 自动滚动: 开',
    btn_autoscroll_off: '⬇ 自动滚动: 关',
    btn_copy_logs: '📋 复制日志',
    btn_clear_logs: '🗑 清屏',
    logs_copied: '✓ 日志已复制到剪贴板！',
    vpn_connected: '✓ 已连接 (点击断开)',
    vpn_disconnected: '未连接 (点击连接)',
    vpn_connecting: '⚡ 连接中...',
    lines_unit: ' 行',
    toast_read_file_failed: '✕ 读取文件失败',
    badge_encrypted_detected: '🔒 检测到加密数据 (需输入PIN)',
    badge_plain_detected: '✓ 已载入明文配置 ({count} 个节点)',
    err_empty_content: '✕ 导入内容不能为空',
    err_pin_required: '✕ 检测到加密分享码/备份，请输入 PIN',
    err_invalid_pin: '✕ PIN 码错误或解密失败',
    err_invalid_format: '✕ 未能识别有效的节点配置格式',

    // MCP Settings & Dashboard
    settings_mcp_title: '🤖 Model Context Protocol (MCP) 智能体服务设置',
    label_mcp_enable: '启用 MCP 智能体服务 (Enable MCP Server)',
    desc_mcp_enable: '允许 Claude Desktop、Cursor、Gemini 等 AI 智能体通过标准 MCP 协议或 Gemini Function Calling 远程控制本设备',
    label_mcp_port: 'MCP 统一服务端口 (HTTP/HTTPS 共用)：',
    label_mcp_auth_mode: 'MCP 访问安全认证模式：',
    opt_mcp_auth_none: '🟢 免认证 (局域网免密直连)',
    opt_mcp_auth_apikey: '🔑 API Key (Bearer Token 密钥)',
    opt_mcp_auth_basic: '👤 HTTP Basic (账号密码验证)',
    opt_mcp_auth_oauth: '🛡️ OAuth 2.0 (Token / Code 授权)',
    label_mcp_secret: 'MCP 访问密钥 / 密码 (Secret / Key)：',
    mcp_secret_placeholder: '留空则免密或使用默认密钥',
    label_mcp_api_key: "API Key / Bearer Token：",
    label_mcp_basic_user: "HTTP Basic 用户名：",
    label_mcp_basic_pass: "HTTP Basic 密码：",
    label_mcp_oauth_client_id: "OAuth Client ID：",
    label_mcp_oauth_client_secret: "OAuth Client Secret：",
    mcp_api_key_placeholder: "输入 API Key",
    mcp_basic_user_placeholder: "admin",
    mcp_basic_pass_placeholder: "输入 HTTP Basic 密码",
    mcp_oauth_client_id_placeholder: "stun-client",
    mcp_oauth_client_secret_placeholder: "输入 OAuth Client Secret",

    show_password: "显示密码",
    hide_password: "隐藏密码",
        socks5_auth_reveal_failed: "查看 SOCKS5 密码失败，请检查认证状态后重试。",

    // 保活与后台（Keep-alive & background）
    // Web 控制台是跑在 app 进程里的 object，进程被回收就没了；这两个开关就是把它拉回来的手段。
    settings_keepalive_title: '🔋 保活与后台',
    label_ka_foreground: '远程控制常驻',
    desc_ka_foreground: '挂前台服务把进程顶在前台优先级：关闭应用界面后，Web 控制台 / 蓝牙 / 局域网远程控制仍然可连（通知常驻）。',
    label_ka_magisk: 'Magisk service.d 开机保活',
    desc_ka_magisk: '向 /data/adb/service.d 写入保活脚本：开机自动拉起 Stun，进程被杀后自动重启，控制台随时可访问。需要 root。',
    label_ka_shizuku: 'Shizuku 保活（免 root）',
    desc_ka_shizuku: '每 15 分钟巡检一次：进程被回收就重新拉起控制台，并借 Shizuku 反复确认电池白名单，避免 Doze 掐掉后台。需 Shizuku 正在运行。',
    label_ka_boot_autostart: '系统开机后台启动 WebUI',
    desc_ka_boot_autostart: '设备开机并完成用户解锁后，尝试在后台恢复 Web 控制台服务；不会打开 Stun TV 应用界面。是否成功仍受设备自启动策略限制。',
    ka_boot_autostart_active: '● 已启用；下次开机将尝试在后台启动 Web 控制台',
    ka_boot_autostart_pending: '● 已启用；首次启动 Web 控制台后生效',
    ka_boot_autostart_off: '○ 已关闭',
    label_ka_proxy_boot_autostart: "代理服务开机自动启动",
    desc_ka_proxy_boot_autostart: "设备启动并完成用户解锁后，按上次选择的节点和当前服务模式启动代理；VPN 模式需已获得 VPN 授权，TProxy 模式需可用的 Root 权限。不会打开应用界面。",
    ka_proxy_boot_autostart_on: "● 已启用；下次开机将尝试启动代理服务",
    ka_proxy_boot_autostart_off: "○ 已关闭",
    ka_proxy_boot_result_never: "尚未尝试开机启动",
    ka_proxy_boot_result_waiting_for_boot: "等待下次开机启动",
    ka_proxy_boot_result_waiting_for_unlock: "等待用户解锁后重试",
    ka_proxy_boot_result_no_node_selected: "未选择节点",
    ka_proxy_boot_result_vpn_consent_required: "VPN 授权已失效，请在设备上重新授权",
    ka_proxy_boot_result_unsupported_mode: "当前代理模式不支持开机启动",
    ka_proxy_boot_result_requested: "已提交启动请求，等待系统启动服务",
    ka_proxy_boot_result_start_rejected: "系统拒绝启动服务，请检查系统后台启动限制",
    ka_proxy_boot_result_foreground_failed: "前台服务无法进入前台，请检查 Android 系统日志",
    ka_proxy_boot_result_foreground_started: "前台服务已启动；请确认隧道连接状态",
    ka_proxy_boot_result_root_unavailable: "未获得 Root 权限，TProxy 无法启动",
    ka_enabled: '保活已开启',
    ka_disabled: '保活已关闭',
    ka_fail_generic: '操作失败，设备状态未改变',
    ka_fail_no_root: '未获取 root 权限，无法写入 service.d',
    ka_fail_script_write_failed: '保活脚本写入失败（可能被 SELinux 或 Root 策略拦截）',
    ka_fail_shizuku_not_running: 'Shizuku 未在运行，请先启动 Shizuku',
    ka_fail_shizuku_no_permission: '未获得 Shizuku 授权，请在设备上打开 Stun 授予权限',
    ka_foreground_active: '● 前台保活中，远程控制保持可连',
    ka_foreground_off: '○ 未开启（应用关闭后远程控制会随进程消失）',
    ka_magisk_active: '● 保活脚本已安装，开机自动拉起',
    ka_magisk_off: '○ 未开启',
    ka_magisk_script_lost: '⚠ 开关是开的，但脚本已不存在（刷机或还原 /data/adb 会清掉它），请关掉再打开以重装',
    ka_no_root: '○ 未获取 root，无法开启',
    ka_shizuku_active: '● 保活已开启',
    ka_shizuku_ready: 'Shizuku 已就绪',
    ka_shizuku_no_perm: 'Shizuku 未授权',
    ka_shizuku_stopped: 'Shizuku 未运行',
    subscription_title: '📡 订阅管理',
    subscription_url_placeholder: 'https://example.com/sub 或订阅链接',
    btn_sub_sync: '🔄 立即同步',
    label_sub_last_sync: '上次同步：',
    sub_never_synced: '从未同步',
    subscription_syncing: '同步中...',
    subscription_sync_success: '✓ 订阅同步成功，导入 {count} 个节点',
    subscription_sync_error: '✕ 订阅同步失败：{msg}',
    subscription_url_empty: '✕ 请输入订阅链接',
    subscription_pin_hint: 'PIN（可选，加密订阅用）',
    subscription_pin_short: 'PIN',
    subscription_pin_required: '✕ 该订阅为 PIN 加密内容，请输入 PIN',
    subscription_pin_invalid: '✕ PIN 错误或解密失败',
    subscription_add: '➕ 添加订阅',
    subscription_sync_partial: '✓ 已同步 {ok}/{total} 个订阅，导入 {count} 个节点',

    socks5_auth_title: "🔐 本地 SOCKS5 认证",
    socks5_auth_desc: "保护设备本地 SOCKS5 代理：凭据首次启动时随机生成，隧道引擎与出口探测自动携带。清空两项并保存 = 关闭认证；密码显示 ***** 表示保持原值不变。",
    socks5_auth_user_label: "用户名：",
    socks5_auth_pass_label: "密码：",
    socks5_auth_user_placeholder: "用户名（清空两项 = 关闭认证）",
    socks5_auth_pass_placeholder: "***** = 保持原值",
    btn_socks5_auth_regen: "🎲 重新生成凭据",
    edit_dns_psk_placeholder: "留空=匿名；须与服务端一致",
    edit_dns_marker_placeholder: "留空=默认；两端须一致",
    opt_udp_mtu_auto: "auto（默认）",
    opt_udp_mtu_on: "on（强制开启）",
    opt_udp_mtu_off: "off（关闭，固定 MaxPkt）",
    opt_log_all: "ALL（全部日志）",
  },
  'zh-TW': {
active_route_direct: "直連", active_route_proxy: "代理", active_route_direct_title: "直連連線", active_route_proxy_title: "代理轉發連線",
    edit_sec_1_title: "🖥️ 基礎連線與 SSH 認證",
    edit_profile_icon_label: "節點圖示",
    edit_profile_icon_emoji_placeholder: "輸入 Emoji",
    edit_profile_icon_choose_image: "選擇圖片",
    edit_profile_icon_default: "還原預設",
    edit_profile_icon_uploading: "正在壓縮並上傳圖示…",
    edit_profile_icon_upload_failed: "圖示上傳失敗",
    edit_profile_icon_invalid_emoji: "請輸入有效的 Emoji（最多 16 個字元）。",
    edit_profile_icon_image_too_large: "圖片過大或無法處理。",
    edit_profile_background_label: "節點卡片背景",
    edit_profile_background_default: "跟隨主題",
    edit_profile_background_solid: "純色",
    edit_profile_background_gradient: "漸層",
    edit_profile_background_image: "圖片",
    edit_profile_background_choose: "選擇背景圖片",
    edit_profile_background_reset: "還原主題預設",
    edit_profile_background_start: "起始顏色",
    edit_profile_background_end: "結束顏色",
    edit_profile_background_angle: "漸層方向",
    edit_profile_background_focus_x: "水平焦點",
    edit_profile_background_focus_y: "垂直焦點",
    edit_profile_background_uploading: "正在壓縮並上傳背景圖片…",
    edit_profile_background_upload_failed: "背景圖片上傳失敗",
    edit_sec_2_title: "🚀 傳輸協議與專屬配置",
    edit_sec_3_title: "🛡️ 安全加密與指紋校驗",
    edit_sec_4_title: "🌐 節點獨立分流與規則覆蓋",
    edit_name_placeholder: "例如：東京高速節點",
    edit_ssh_addr_placeholder: "IP:Port 或 網域名稱:連接埠",
    edit_user_placeholder: "例如：root",
    secret_saved_hint: "已儲存 · 留空則不修改",
    secret_empty_hint: "未設定",
    edit_key_pass_placeholder: "無口令可留空",
    edit_proxy_addr_placeholder: "IP:Port 或 網域名稱:連接埠",
    edit_custom_host_placeholder: "例如：cloudflare.com",
    edit_server_name_placeholder: "TLS 交握 SNI 網域名稱",
    edit_custom_path_placeholder: "/path/to/stream",
    edit_udp_psk_placeholder: "預先共用金鑰",
    edit_noise_pk_placeholder: "Base64 或 Hex 格式公鑰",
    edit_ssh_fp_placeholder: "SHA256:... 或 MD5:...",
    edit_cert_fp_placeholder: "AA:BB:CC:DD...",
    edit_auth_token_placeholder: "例如：Token_Secret_888",
    btn_fetch_ssh_fp_title: "一鍵查詢伺服器 SSH 主機公鑰指紋並填入",
    btn_details_ssh_title: "查詢 SSH 主機密鑰詳情",
    btn_fetch_cert_fp_title: "一鍵查詢伺服器 TLS 憑證指紋並填入",
    btn_details_cert_title: "查詢 TLS 憑證詳細資訊",

    info_target_address: "目標位址",
    info_server_banner: "伺服端 Banner",
    info_public_key_type: "公鑰演算法類型",
    info_handshake_latency: "交握耗時",
    info_sha256_fingerprint: "SHA-256 指紋",
    info_md5_fingerprint: "MD5 指紋",
    info_sha1_fingerprint: "SHA-1 指紋",
    info_sni: "SNI 網域名稱",
    info_subject: "主體 (Subject)",
    info_issuer: "發行者 (Issuer)",
    info_sans: "主體備用名稱 (SANs)",
    info_cert_validity: "憑證有效期限",
    info_cert_expired: "❌ 已過期",
    info_days_remaining: "✓ 剩餘 {days} 天",
    info_signature_alg: "簽章演算法",
    info_public_key_alg: "公鑰演算法",
    info_tls_version: "TLS 版本",
    info_alpn_negotiation: "ALPN 協商",
    info_duration_ms: "耗時 {ms} ms",

    opt_tunnel_tls: "TLS (標準 TLS 加密隧道)",
    opt_tunnel_ws: "WS (WebSocket 明文)",
    opt_tunnel_wss: "WSS (WebSocket over TLS)",
    opt_tunnel_h2: "H2 (HTTP/2 over TLS)",
    opt_tunnel_h2c: "H2C (HTTP/2 Cleartext)",
    opt_tunnel_http: "HTTP (HTTP 代理隧道)",
    opt_tunnel_base: "BASE (直連 TCP 純淨隧道)",
    opt_tunnel_quic: "QUIC (QUIC 快速數據報)",
    opt_tunnel_grpc: "gRPC (gRPC over TLS)",
    opt_tunnel_grpcc: "gRPCC (gRPC Cleartext)",
    opt_tunnel_h3: "H3 (HTTP/3 over QUIC)",
    opt_tunnel_wt: "WebTransport",
    opt_tunnel_masque: "MASQUE (HTTP/3 IP 代理)",
    opt_tunnel_xhttp: "XHTTP (流式多路複用 HTTP)",
    opt_tunnel_xhttpc: "XHTTPC (XHTTP Cleartext)",
    opt_tunnel_dns: "DNS Tunnel (SSH-over-DNS)",
    opt_tunnel_kcp: "KCP (SSH-over-KCP 抗丟包)",
    opt_tunnel_udpc: "UDP Custom (自定義混淆 UDP 隧道)",
    opt_alpn_h3_h2: "h3,h2 (H3 優先 / 自動回退)",
    opt_alpn_h2_h3: "h2,h3 (H2 優先 / 自動回退)",
    opt_alpn_h3: "h3 (僅 HTTP/3)",
    opt_alpn_h2: "h2 (僅 HTTP/2)",
    opt_dns_txt: "TXT (推薦)",
    details_modal_title: "ℹ️ 詳細資訊",
    btn_details_copy: "📋 複製詳情",
    btn_details_apply: "✓ 應用指紋",
    btn_details_close: "關閉",
    label_edit_noise_public_key: "Noise 伺服器公鑰 (可選，Curve25519 Hex/Base64)：",

    label_edit_verify_ssh_fp: '🔑 校驗 SSH 主機公鑰指紋 (Verify Host Key)',
    error_invalid_address: "位址格式無效 (host:port 或 host:連接埠範圍)",
    error_invalid_address_single_port: "位址格式無效 (host:port)。該協定不支援連接埠範圍。",
    hint_proxy_range: "UDP Custom 可填寫連接埠範圍（如 1.1.1.1:1024-23000），每個封包送往不同連接埠，規避單連接埠限速。",
    error_udp_psk_required: "UDP Custom 必須填寫 PSK",
    error_udp_magic: "Magic 必須恰好為 4 個 UTF-8 位元組，例如 UDPC",
    error_noise_public_key: "公鑰必須是 64 位十六進位或 32 位元組 Base64",
    error_dns_noise_record_type: "Noise 加密不能使用 A/AAAA 記錄類型",
    error_xhttp_chunk_size: "分塊大小只能為 0，或 16 到 900 KB",
    error_xhttp_padding: "填充規則請填 400-600、BELOW:MIN-MAX 分段、off，或留空",
    error_xhttp_window_size: "傳送視窗只能是 0，或 1 到 64 MiB",
    error_xhttp_max_conns: "工作階段上限只能是 0 或正整數",
    error_xhttp_max_concurrent_poll_requests: "並行 Poll 請求數只能是 0（預設 8），或 1 到 32（1 = 串行）",
    error_ecmp_race_count: "ECMP 競速連接埠數只能是 0/1（關閉），或 2 到 16",
    label_edit_xhttp_padding: "訊框填充規則（留空 = 預設 400-600）：",
    label_edit_xhttp_window_size: "傳送視窗 MiB (0 = 預設 8，範圍 1-64)：",
    label_edit_xhttp_max_conns: "並行工作階段上限 (0 = 預設 2000)：",
    label_edit_xhttp_max_concurrent_poll_requests: "Poll 並行請求數 (0 = 預設 8，範圍 1-32)：",
    label_edit_ecmp_race_count: "ECMP TCP 競速連接埠數 (0 = 關閉，範圍 2-16)：",
    note_edit_ecmp_race_count: "TCP 隧道連線時並行競速不同來源連接埠，優先採用較快的 ECMP 路徑。",
    note_edit_xhttp_padding: "例如 400-600、23:120-200,400:400-600、off",
    xhttp_psk_required: "XHTTP v6 一律需要 32 位元組 PSK（64 位十六進位或 43 位無填充 Base64URL）",
    error_xhttp_psk_format: "請輸入有效的 32 位元組 PSK（64 位十六進位或 43 位無填充 Base64URL）",
    error_invalid_host_only: "請填寫對端 IP（ICMP 無連接埠，格式如 1.1.1.1 或 IPv6）",
    error_invalid_dns_servers: "請填寫至少一個 DNS 伺服器（逗號或換行分隔，可用 udp/tcp/tls/dot/https:// 前綴）",
    error_invalid_path: "路徑必須以 / 開頭",
    error_invalid_number: "請輸入合法的整數",
    error_invalid_mtu_probe: "MTU 探測只能留空、auto、on/true/1 或 off/false/0",
    error_invalid_masque_alpn: "Masque ALPN 只能是 auto、h3 或 h2",
    warn_psk_short: "PSK 少於 16 字元，安全性偏弱",
    warn_xhttp_no_fingerprint: "xHTTP 未校驗憑證指紋，存在中介人風險",
    label_edit_padding_min_bytes: "最小填充位元組數 (0 = 預設 1420，負數關閉)：",
    label_edit_masque_alpn: "Masque ALPN（僅 masque）：",
    error_heartbeat_interval: "心跳間隔只能為 0，或 5000 到 300000 ms",
    label_edit_ssh_fp: 'SSH 公鑰指紋 (SHA256 / MD5)：',
    btn_fetch_fp: '🔍 獲取指紋',
    btn_details: 'ℹ️ 詳情',
    ssh_details_title: 'ℹ️ SSH 伺服器主機公鑰詳情',
    tls_details_title: 'ℹ️ TLS 伺服器證書詳細資訊',
    toast_ssh_fp_success: '✓ 成功獲取 SSH 主機指紋！',
    toast_cert_fp_success: '✓ 成功獲取 TLS 證書指紋！',
    toast_missing_ssh_addr: '✕ 請先填寫 SSH 伺服器位址',
    toast_missing_proxy_addr: '✕ 請先填寫代理目標位址或 SSH 位址',
    toast_fetch_failed: '✕ 獲取資訊失敗: {msg}',
    toast_details_copied: '✓ 詳細資訊已複製到剪貼簿！',
    toast_fp_applied: '✓ 已應用指紋到配置並開啟校驗！',

    page_title: '🦊 Stun · Web 控制台',
    theme_toggle_title: '切換亮暗主題',
    toast_vpn_connecting: '正在連線 VPN...',
    toast_vpn_disconnected: '已中斷 VPN 連線',
    toast_switched_node: '✓ 已切換至節點 "{name}"',
    toast_deleted_node: '✓ 已刪除節點 "{name}"',
    toast_enter_pin: '✕ 請輸入 PIN 碼',
    toast_export_failed: '✕ 匯出失敗，請重試',
    toast_logs_cleared: '✓ 已清除控制台日誌',
    toast_profile_updated: '✓ 節點 "{name}" 設定已儲存！',
    toast_profile_update_failed: '✕ 儲存節點設定失敗，請重試',
    file_loaded_toast: '✓ 已成功載入檔案 "{name}"',
    btn_test_latency_all: '⚡ 測速全部',
    btn_ping: '⚡ 測速',
    toast_latency_tested: '✓ 節點 "{name}" 延遲測試: {delay}',
    toast_all_latency_tested: '✓ 已完成全部節點延遲測試！',
    toast_latency_failed: '✕ 測速失敗，請檢查網路',
    tab_overview: '📊 概覽看板',
    tab_profiles: '🚀 節點管理',
    tab_conntrack: '🔍 連線追蹤',
    tab_settings: '⚙️ 系統設定',
    tab_mcp: '🌐 MCP 控制台',
    tab_logs: '📜 即時日誌',
    tab_crashes: '💥 崩潰歷史',
    crash_type_all: '全部',
    crash_type_jvm: 'JVM 崩潰',
    crash_type_go: '引擎 Panic',
    crash_count: '{count} / {total} 條',
    crash_empty: '✅ 暫無崩潰記錄',
    crash_none_filtered: '🔍 該類型下沒有記錄',
    crash_loading: '⏳ 正在載入崩潰記錄…',
    crash_load_failed: '崩潰記錄載入失敗：{error}',
    crash_show_detail: '▾ 展開完整堆疊',
    crash_hide_detail: '▴ 收起完整堆疊',
    crash_copied: '已複製完整崩潰報告',
    crash_deleted: '已刪除該條記錄',
    crash_delete_failed: '刪除失敗：{error}',
    crash_delete_confirm: '確認刪除這條崩潰記錄？',
    crash_cleared: '已清空 {count} 條崩潰記錄',
    crash_clear_failed: '清空失敗：{error}',
    crash_clear_confirm: '確認清空全部 {count} 條崩潰記錄？此操作不可撤銷。',
    crash_already_empty: '崩潰記錄已經是空的',
    stat_selected: '🎯 當前選中節點',
    stat_speed: '⚡ 即時速率 (↑ / ↓)',
    stat_total: 'Σ 累計傳輸總量',
    stat_filter: '🔀 應用分流狀態',
    quality_title: '📶 連線品質',
    quality_current: '目前 RTT',
    quality_average: '平均 RTT',
    quality_jitter: '抖動',
    quality_loss: '丟包率',
    quality_min: '最小 RTT',
    quality_max: '最大 RTT',
    quality_p95: 'P95 RTT',
    quality_samples: '樣本',
    server_banner_title: '🖥️ 伺服端 Banner',
    server_banner_version_label: 'SSH 伺服器識別',
    stat_active_conns: '當前活躍連線數',
    stat_total_conns: '累計建立連線總數',
    stat_route_hit_rate: '路由快取命中率',
    conntrack_title: '即時活躍連線追蹤',
    domain_ranking_title: '網域名稱即時流量榜 (Top Domains)',
    search_conns_placeholder: '搜尋連線目標、網域名稱或連接埠...',
    no_active_conns: '目前暫無活躍的網路連線',
    no_domain_activity: '暫無活躍網域名稱流量資料',
    pagination_info: '第 {page} / {totalPages} 頁 (共 {total} 條連線)',
    btn_page_first: '⏮ 首頁',
    btn_page_prev: '◀ 上一頁',
    btn_page_next: '下一頁 ▶',
    btn_page_last: '末頁 ⏭',
    btn_refresh: '重新整理',
    th_target: '目標位址 (Target)',
    conntrack_domain_note: "網域可能由應用程式請求提供或由流量嗅探還原；目前資料不包含可驗證的來源標記。",
    conntrack_geo_note: "GeoSite / GeoIP 標籤僅顯示目前已設定規則的實際命中；IP 定位為資料庫估算，需要 City 資料庫。",
    conntrack_geo_site: 'GeoSite',
    conntrack_geo_ip: 'GeoIP',
    conntrack_geo_approx: '估算位置',
    conntrack_geo_unavailable: 'IP 定位無法使用',
    conntrack_geo_asn: 'ASN',
    conntrack_geo_asn_pending: 'ASN 資料庫尚不可用。',
    conntrack_geo_asn_source: 'ASN 資料：DB-IP Lite · CC BY 4.0',
    conntrack_load_failed: "連線資訊載入失敗，請稍後再試。",
    app_inventory_consent_required: "請先在 Stun 的應用程式分流頁面檢視並接受應用程式清單說明。",
    th_proxy: '出站路由 (Outbound)',
    th_traffic: '傳輸流量 (↑ / ↓)',
    th_duration: '持續時間',
    stat_unselected: '未選擇節點',
    stat_not_configured: '未配置',
    quick_profiles: '🚀 快捷節點列表',
    btn_manage_all: '管理全部',
    btn_export_backup: '📦 匯出加密備份',
    btn_add_profile: '➕ 匯入 / 新增節點',
    profiles_title: '🚀 已儲存節點',
    no_profiles: '暫無節點，點擊上方“匯入 / 新增節點”匯入',
    btn_select_this: '選用此節點',
    badge_selected: '✓ 當前選中',
    btn_edit_profile: '✏️ 編輯',
    btn_delete: '刪除',
    confirm_delete: '確定要刪除節點 "{name}" 嗎？',
    modal_add_title: '➕ 匯入 / 新增節點',
    file_drop_title: '點擊選擇或拖放設定檔至此處匯入',
    file_drop_desc: '支援 .json, .txt, .bak 或加密備份檔案',
    or_paste_text: '或者直接貼上文字',
    import_placeholder: '貼上手機端加密分享碼、備份文字或JSON節點設定...',
    import_pin_label: '🔒 解密 PIN 碼：',
    import_pin_placeholder: '若為加密分享碼/備份，請輸入 PIN（明文設定可留空）',
    pin_detected_badge: '✓ 偵測到加密資料',
    btn_cancel: '取消',
    btn_import_now: '匯入',
    import_success: '✓ 成功匯入 {count} 個節點！',
    import_failed: '✕ 匯入失敗，請檢查內容或 PIN 碼',
    import_empty_error: '✕ 請貼上或載入匯入內容',
    modal_export_title: '📦 匯出節點加密備份',
    export_pin_label: '設定加密保護 PIN（字母+數字，至少 4 位）：',
    export_pin_placeholder: '輸入 PIN（字母+數字，至少 4 位）',
    btn_gen_pin: '🎲 隨機生成',
    export_result_label: '加密備份資料（Base64）：',
    btn_export_cancel: '關閉',
    btn_export_exec: '立即生成加密備份',
    btn_export_copy: '📋 複製備份',
    export_success: '✓ 已成功生成加密備份！PIN 碼為：{pin}',
    export_copied: '✓ 加密備份內容已複製到剪貼簿！',
    modal_edit_title: '✏️ 編輯節點設定',
    label_edit_name: '節點名稱：',
    label_edit_note: "備註：",
    label_edit_favorite: "⭐ 收藏此節點",
    edit_note_placeholder: "可選，僅本機顯示",
    badge_from_subscription: "📡 訂閱",
    filter_tab_all: "全部 ({count})",
    filter_tab_favorites: "收藏 ({count})",
    filter_tab_recent: "最近 ({count})",
    filter_empty: "目前篩選下沒有節點",
    fav_add: "收藏",
    fav_remove: "取消收藏",
    label_edit_ssh_addr: 'SSH 伺服器位址：',
    label_edit_auth_type: 'SSH 認證方式：',
    opt_auth_password: '密碼認證 (Password)',
    opt_auth_key: '私鑰認證 (Private Key)',
    label_edit_user: 'SSH 使用者名稱：',
    label_edit_pass: 'SSH 密碼：',
    label_edit_key_pass: '私鑰口令 (Key Passphrase)：',
    label_edit_private_key: '私鑰內容 (OpenSSH / RSA / Ed25519)：',
    label_edit_tunnel_type: '傳輸協定 (Tunnel Type)：',
    label_edit_proxy_addr: '代理目標位址 (Proxy Addr)：',
    label_edit_proxy_icmp: 'ICMP 對端 IP（無連接埠）：',
    label_edit_custom_host: '偽裝網域名稱 (Custom Host)：',
    label_edit_server_name: 'SNI 網域名稱 (Server Name)：',
    label_edit_custom_path: '自訂路徑 (Custom Path)：',
    label_edit_alpn: 'ALPN 協商 (ALPN)：',
    label_edit_http_payload: 'HTTP Payload (自訂請求標頭範本)：',
    label_edit_disable_status_check: '停用 HTTP 200 回應狀態碼嚴格檢查',
    label_edit_verify_cert: '🔒 驗證伺服器憑證 SHA-256 指紋',
    label_edit_cert_fp: '憑證 SHA-256 指紋 (Hex)：',
    label_edit_proxy_auth: '🔑 啟用上游代理身份驗證 (Proxy Auth)',
    label_edit_auth_token: 'Proxy Auth Token：',
    label_edit_auth_user: 'Proxy 使用者名稱：',
    label_edit_auth_pass: 'Proxy 密碼：',
    label_edit_dns_servers: 'DNS 伺服器 (多個逗號分隔)：',
    label_edit_dns_domain: 'DNS 網域名稱 (Tunnel Domain)：',
    label_edit_dns_type: 'DNS 記錄類型 (Record Type)：',
    label_edit_dns_psk: 'DNS 隧道 PSK：',
    label_edit_dns_marker: '隧道標記 (Marker)：',
    error_field_required: '此項不能為空',
    error_invalid_server_name: 'SNI 不能包含空格',
    error_invalid_fingerprint: '無效的 SHA-256 指紋（64 位十六進位，可含冒號）',
    error_invalid_marker: '標記不能包含空格（最長 32 字元）',
    error_icmp_psk: 'ICMP PSK 必填（或填寫 SSH 密碼作為回退）',
    error_icmp_magic: '魔數需為 8 位十六進位或 0x 前綴',
    error_kcp_password: 'KCP 密碼不能為空',
    label_edit_kcp_pass: 'KCP 密碼 (Password)：',
    label_edit_kcp_crypt: 'KCP 加密方式：',
    label_edit_kcp_data_shards: 'Data Shards (資料分片)：',
    label_edit_kcp_parity_shards: 'Parity Shards (校驗分片)：',
    label_edit_kcp_nodelay: '啟用 KCP NoDelay 極速低延遲模式',
    label_kcp_mode: 'KCP 模式 (fast = 預設)：',
    label_edit_kcp_mode: 'KCP 模式 (fast = 預設)：',
    label_kcp_sndwnd: '傳送視窗 (0 = 預設 128)：',
    label_kcp_rcvwnd: '接收視窗 (0 = 預設 512)：',
    label_kcp_mtu: 'MTU (0 = 預設 1350)：',
    label_kcp_nocomp: 'Snappy 壓縮：',
    label_kcp_smuxver: 'SMUX 版本 (0 = 預設 2)：',
    label_kcp_keepalive: 'KeepAlive 秒 (0 = 預設 10)：',
    opt_kcp_mode_fast: 'Fast (預設)',
    opt_kcp_mode_normal: 'Normal',
    opt_kcp_mode_fast2: 'Fast2',
    opt_kcp_mode_fast3: 'Fast3',
    opt_kcp_nocomp_off: '啟用壓縮',
    opt_kcp_nocomp_on: '停用壓縮',
    label_edit_udp_custom_psk: 'UDP Custom PSK 密碼：',
    label_edit_udp_custom_magic: 'Magic 識別碼（4 個 UTF-8 位元組）：',
    label_edit_dns_edns0: 'EDNS0 擴充（1232 位元組應答，需與服務端一致）',
    label_edit_udp_custom_sockets: 'UDP 插槽數量 (0 = 預設 1)：',
    label_edit_udp_custom_paths: 'UDP 多路徑並行數（隨機目標連接埠，0 = 預設 32）：',
    label_edit_udp_custom_send_window: '發送視窗 (0 = 預設 256)：',
    label_edit_xhttp_chunk: '分塊大小 KB (0 = 預設 256，範圍 16-900)：',
    label_edit_xhttp_stream_mode: 'XHTTP 串流模式：',
    label_edit_bind_interface: '綁定網路介面（如 wlan0，留空 = 預設）：',
    label_edit_outbound_network: '出站網路介面（嚴格鎖定）：',
    note_edit_outbound_network: '自動模式跟隨系統預設實體網路；選擇具體介面後嚴格鎖定出站，無符合網路時不回落。',
    outbound_net_auto: '自動（跟隨系統預設網路）',
    outbound_net_cellular: '行動數據',
    outbound_net_wifi: 'Wi-Fi',
    outbound_net_ethernet: '有線網口 / 乙太網路',
    outbound_net_usb: 'USB 網口',
    outbound_net_unsupported: '目前裝置不支援',
    webdav_title: '☁️ WebDAV 雲端備份',
opt_tunnel_raw: 'RAW (直連 TCP，可開 TLS)',
opt_tunnel_websocket: 'WebSocket (可開 TLS)',
opt_tunnel_webtransport: 'WebTransport',
label_tunnel_tls: '🔒 TLS 加密',
    label_webdav_url: 'WebDAV 位址（備份會自動存入其 Stun 目錄）：',
    label_webdav_user: '帳號：',
    label_webdav_pass: '密碼 / 應用程式密碼：',
    label_webdav_pin: '備份 PIN（字母+數字，至少 4 位）：',
    label_webdav_auto: '每日自動備份：',
    label_webdav_last: '上次備份：',
    label_webdav_last_sync: '上次同步：',
    label_webdav_interval: '自動備份間隔 (小時)：',
    label_webdav_sync_mode: '同步模式：',
    label_webdav_prefix: '備份前綴（可選）：',
    helper_webdav_prefix: '填 ht2 → 目錄名為 ht2_20261006-173300；舊備份保留，但在清除前綴前不再出現在列表中',
    label_webdav_sections: '同步內容：',
    webdav_section_profiles: '節點資料',
    webdav_section_settings: '全域設定',
    webdav_section_subscription: '訂閱清單',
    webdav_section_subscription_usage: '訂閱流量',
    webdav_section_locked: '（強制）',
    opt_webdav_auto_off: '關閉',
    opt_webdav_auto_on: '開啟',
    opt_webdav_sync_upload: '僅上傳',
    opt_webdav_sync_download: '僅下載',
    opt_webdav_sync_both: '雙向',
    btn_webdav_backup: '☁️ 立即備份',
    btn_webdav_sync: '☁️ 立即同步',
    btn_webdav_save: '💾 儲存設定',
    btn_webdav_restore: '📥 從雲還原',
    webdav_saved: '✓ WebDAV 設定已儲存',
    webdav_sync_ok: '✓ 同步完成（{detail}）',
    webdav_sync_pulled: '拉取 {count} 項',
    webdav_sync_uptodate: '已是最新',
    webdav_sync_failed: '✕ 同步失敗',
    webdav_backup_ok: '✓ WebDAV 備份完成（{count} 個節點；{sections}）',
    webdav_backup_ok_plain: '✓ WebDAV 備份完成（{count} 個節點）',
    webdav_pin_too_short: '備份 PIN 至少 4 位',
    webdav_restore_ok: '✓ 已從 WebDAV 還原 {count} 個節點',
    webdav_restore_ok_full: '✓ 已從 WebDAV 還原 {count} 個節點；{sections}',
    webdav_picker_title: '📥 選擇要還原的備份',
    webdav_no_backups: '伺服器上找不到備份',
    webdav_restore_confirm: '將從雲端還原節點（依 id 合併）與全域設定（不含備份 PIN），繼續？',
    opt_tunnel_icmp: 'ICMP Custom (SSH-over-ICMP)',
    label_icmp_psk: 'PSK（預共用金鑰）：',
    label_icmp_magic: 'Magic（8位十六進位，留空預設）：',
    ph_icmp_custom_magic: '留空=預設（8 位十六進位 或 0x）',
    label_icmp_family: 'IP 協議族：',
    label_icmp_mtu: 'MTU 模式：',
    label_icmp_max_payload: 'Max Payload (0 = 預設)：',
    label_icmp_pace: '發包間隔 ms (0 = 預設)：',
    label_icmp_id_range: 'Echo ID 池 (如 1000-1999)：',
    opt_icmp_family_auto: '自動',
    opt_icmp_family_v4: 'IPv4',
    opt_icmp_family_v6: 'IPv6',
    opt_icmp_mtu_probe: 'Probe（探測）',
    opt_icmp_mtu_auto: 'Auto',
    opt_icmp_mtu_fixed: 'Fixed（固定）',
    webdav_failed_generic: '✕ WebDAV 操作失敗',
    opt_stream_auto: '自動（串流優先，輪詢回退）',
    opt_stream_stream: '串流（強制串流下行）',
    opt_stream_poll: '輪詢（強制輪詢下行）',
    label_edit_heartbeat_interval: '心跳間隔 ms (0 = 預設 25000)：',
    label_edit_dns_override: '🌐 為此節點啟用獨立 DNS 與直連分流規則',
    label_edit_remote_dns: '節點專用遠端 DNS：',
    label_edit_local_dns: '節點專用本地 DNS：',
    label_edit_udpgw_version: '節點專用 UDPGW 引擎：',
    label_edit_udpgw_addr: '節點專用 UDPGW 位址：',
    label_edit_geosite_direct: 'GeoSite 直連標籤：',
    label_edit_geoip_direct: 'GeoIP 直連標籤：',
    label_edit_app_override: '🔀 為此節點啟用獨立應用分流規則',
    node_mode_disallow: '🚫 <b>黑名單模式</b> (僅繞過勾選的應用)',
    node_mode_allow: '🚀 <b>白名單模式</b> (僅代理勾選的應用)',
    btn_save_node_edit: '💾 儲存節點設定',
    filter_title: '🔀 全局已安裝應用分流',
    btn_save_filter: '💾 僅儲存應用分流',
    mode_disallow: '🚫 <b>黑名單模式</b> (僅繞過勾選的應用)',
    mode_allow: '🚀 <b>白名單模式</b> (僅代理勾選的應用)',
    search_placeholder: '搜尋應用名稱或套件名稱...',
    btn_select_all: '全選 / 全不選',
    loading_apps: '載入已安裝應用...',
    no_apps: '未找到已安裝應用',
    filter_save_success: '✓ 應用分流設定已儲存！',
    filter_save_failed: '✕ 儲存失敗，請重試',
    filter_status_allow: '白名單代理 ({count} 個)',
    filter_status_disallow: '黑名單繞過 ({count} 個)',
    btn_save_all_settings: '💾 儲存全部設定',
    settings_core_title: '🚀 工作模式與網路核心',
    label_service_mode: '工作模式 (Service Mode)：',
    opt_mode_vpn: 'VPN 模式 (標準虛擬網卡)',
    opt_mode_tproxy: '透明代理模式 (TProxy 模式)',
    label_log_level: '日誌等級 (Log Level)：',
    opt_log_debug: 'DEBUG (詳細偵錯)',
    opt_log_info: 'INFO (常規運行 - 推薦)',
    opt_log_warn: 'WARN (警告提示)',
    opt_log_error: 'ERROR (僅錯誤)',
    label_remote_dns: '遠端 DNS (Remote DNS)：',
    label_local_dns: '本地直連 DNS (Local DNS)：',
    settings_udpgw_title: '📡 UDP 閘道設定 (UDPGW)',
    label_udpgw_version: 'UDP 閘道引擎：',
    opt_udpgw_tun2proxy: 'tun2proxy (高性能 Rust 引擎 - 預設)',
    opt_udpgw_badvpn: 'badvpn (傳統相容模式)',
    label_udpgw_addr: 'UDP 閘道位址：',
    label_udpgw_max_sessions: 'UDP 會話上限：',
    helper_udpgw_max_sessions: '0 = 預設 1024',
    label_udpgw_idle_timeout: 'UDP 閒置逾時（秒）：',
    helper_udpgw_idle_timeout: '0 = 預設 60 秒',
    settings_geodata_title: '🌐 地理資料與直連分流 (GeoData & Direct Routing)',
    btn_update_geodata: '🔄 立即更新 Geo 規則庫',
    label_geosite_direct: 'GeoSite 直連網域名稱標籤：',
    label_geoip_direct: 'GeoIP 直連 IP 標籤：',
    label_geosite_url: 'GeoSite 規則庫下載網址：',
    label_geoip_url: 'GeoIP 規則庫下載網址：',
    label_update_interval: '規則庫自動更新週期 (秒)：',
    label_last_update: '上次更新時間：',
    never_updated: '從未更新',
    geodata_updating: '正在更新 Geo 規則庫...',
    geodata_update_success: '✓ Geo 規則庫更新成功！',
    geodata_update_failed: '✕ Geo 規則庫更新失敗，請檢查網路',
    settings_system_title: '🔔 系統與狀態通知',
    label_show_speed: '在系統通知欄中顯示即時網速',
    settings_title: '🛡️ Web 控制台安全與 Token 認證',
    auth_mode_0_title: '<b>🎲 每次重啟隨機生成 (Random on Start)</b>',
    auth_mode_0_desc: '最高安全性。每次重啟都會生成全新的 8 位隨機 Token。',
    auth_mode_1_title: '<b>🔒 固定生成一次 / 永久保持 (Fixed Once / Permanent)</b>',
    auth_mode_1_desc: '生成後永久固定儲存，適合加入手機/PC瀏覽器書籤或桌面捷徑，無需頻繁掃碼。',
    auth_mode_2_title: '<b>✏️ 自訂 Token 訪問密碼 (Custom Token)</b>',
    auth_mode_2_desc: '自行設定個性化訪問密碼（例如：foxvpn, 888888），方便記憶與多裝置直接連線。',
    auth_mode_3_title: '<b>🌐 關閉認證 (免 Token 區域網路直連)</b>',
    auth_mode_3_desc: '同 Wi-Fi 區域網路內裝置可直接輸入 IP 與連接埠開啟控制台，無需攜帶 ?token= 參數。',
    custom_token_label: '自訂訪問密碼 (Custom Token)：',
    custom_token_placeholder: '輸入自訂 Token 密碼，如 123456 或 mysecret',
    current_url_label: '🔗 當前生效訪問完整網址 (Live Access URL)',
    btn_copy_url: '📋 複製連結',
    url_copied: '✓ 完整訪問連結已複製到剪貼簿！',
    settings_save_success: '✓ 全部設定已儲存！',
    settings_group_save_success: '✓ 目前設定分組已儲存！',
    btn_save_group: '儲存此組',
    socks5_auth_pair_required: 'SOCKS5 使用者名稱和密碼必須同時填寫，或同時留空。',
    settings_save_failed: '✕ 儲存設定失敗，請重試',
    btn_autoscroll_on: '⬇ 自動捲動: 開',
    btn_autoscroll_off: '⬇ 自動捲動: 關',
    btn_copy_logs: '📋 複製日誌',
    btn_clear_logs: '🗑 清除',
    logs_copied: '✓ 日誌已複製到剪貼簿！',
    vpn_connected: '✓ 已連線 (點擊中斷)',
    vpn_disconnected: '未連線 (點擊連線)',
    vpn_connecting: '⚡ 連線中...',
    lines_unit: ' 行',
    toast_read_file_failed: '✕ 讀取檔案失敗',
    badge_encrypted_detected: '🔒 檢測到加密數據 (需輸入PIN)',
    badge_plain_detected: '✓ 已載入明文設定 ({count} 個節點)',
    err_empty_content: '✕ 匯入內容不能為空',
    err_pin_required: '✕ 檢測到加密分享碼/備份，請輸入 PIN',
    err_invalid_pin: '✕ PIN 碼錯誤或解密失敗',
    err_invalid_format: '✕ 未能識別有效的節點設定格式',

    // MCP 設定與看板
    settings_mcp_title: '🤖 Model Context Protocol (MCP) 智慧體服務設定',
    label_mcp_enable: '啟用 MCP 智慧體服務 (Enable MCP Server)',
    desc_mcp_enable: '允許 Claude Desktop、Cursor、Gemini 等 AI 智慧體透過標準 MCP 協議或 Gemini Function Calling 遠端控制本裝置',
    label_mcp_port: 'MCP 統一服務連接埠 (HTTP/HTTPS 共用)：',
    label_mcp_auth_mode: 'MCP 存取安全認證模式：',
    opt_mcp_auth_none: '🟢 免認證 (區域網路免密直連)',
    opt_mcp_auth_apikey: '🔑 API Key (Bearer Token 金鑰)',
    opt_mcp_auth_basic: '👤 HTTP Basic (帳號密碼驗證)',
    opt_mcp_auth_oauth: '🛡️ OAuth 2.0 (Token / Code 授權)',
    label_mcp_secret: 'MCP 存取金鑰 / 密碼 (Secret / Key)：',
    mcp_secret_placeholder: '留空則免密或使用預設金鑰',
    label_mcp_api_key: "API Key / Bearer Token：",
    label_mcp_basic_user: "HTTP Basic 使用者名稱：",
    label_mcp_basic_pass: "HTTP Basic 密碼：",
    label_mcp_oauth_client_id: "OAuth Client ID：",
    label_mcp_oauth_client_secret: "OAuth Client Secret：",
    mcp_api_key_placeholder: "輸入 API Key",
    mcp_basic_user_placeholder: "admin",
    mcp_basic_pass_placeholder: "輸入 HTTP Basic 密碼",
    mcp_oauth_client_id_placeholder: "stun-client",
    mcp_oauth_client_secret_placeholder: "輸入 OAuth Client Secret",

    show_password: "顯示密碼",
    hide_password: "隱藏密碼",
        socks5_auth_reveal_failed: "無法查看 SOCKS5 密碼，請檢查認證狀態後重試。",

    // 保活與背景（Keep-alive & background）
    settings_keepalive_title: '🔋 保活與背景',
    label_ka_foreground: '遠端控制常駐',
    desc_ka_foreground: '掛前台服務把進程頂在前台優先級：關閉應用介面後，Web 主控台 / 藍牙 / 區域網路遠端控制仍可連線（通知常駐）。',
    label_ka_magisk: 'Magisk service.d 開機保活',
    desc_ka_magisk: '向 /data/adb/service.d 寫入保活腳本：開機自動拉起 Stun，進程被殺後自動重啟，主控台隨時可存取。需要 root。',
    label_ka_shizuku: 'Shizuku 保活（免 root）',
    desc_ka_shizuku: '每 15 分鐘巡檢一次：進程被回收就重新拉起主控台，並藉 Shizuku 反覆確認電池白名單，避免 Doze 掐掉背景。需 Shizuku 正在執行。',
    label_ka_boot_autostart: '系統開機背景啟動 WebUI',
    desc_ka_boot_autostart: '裝置開機並完成使用者解鎖後，嘗試在背景恢復 Web 控制台服務；不會開啟 Stun TV 應用介面。是否成功仍受裝置自啟動策略限制。',
    ka_boot_autostart_active: '● 已啟用；下次開機將嘗試在背景啟動 Web 控制台',
    ka_boot_autostart_pending: '● 已啟用；首次啟動 Web 控制台後生效',
    ka_boot_autostart_off: '○ 已關閉',
    label_ka_proxy_boot_autostart: "代理服務開機自動啟動",
    desc_ka_proxy_boot_autostart: "裝置啟動並完成使用者解鎖後，依上次選取的節點和目前服務模式啟動代理；VPN 模式需已取得 VPN 授權，TProxy 模式需可用的 Root 權限。不會開啟應用程式介面。",
    ka_proxy_boot_autostart_on: "● 已啟用；下次開機將嘗試啟動代理服務",
    ka_proxy_boot_autostart_off: "○ 已關閉",
    ka_proxy_boot_result_never: "尚未嘗試開機啟動",
    ka_proxy_boot_result_waiting_for_boot: "等待下次開機啟動",
    ka_proxy_boot_result_waiting_for_unlock: "等待使用者解鎖後重試",
    ka_proxy_boot_result_no_node_selected: "未選取節點",
    ka_proxy_boot_result_vpn_consent_required: "VPN 授權已失效，請在裝置上重新授權",
    ka_proxy_boot_result_unsupported_mode: "目前代理模式不支援開機啟動",
    ka_proxy_boot_result_requested: "已送出啟動要求，等待系統啟動服務",
    ka_proxy_boot_result_start_rejected: "系統拒絕啟動服務，請檢查系統背景啟動限制",
    ka_proxy_boot_result_foreground_failed: "前景服務無法進入前台，請檢查 Android 系統記錄",
    ka_proxy_boot_result_foreground_started: "前景服務已啟動；請確認通道連線狀態",
    ka_proxy_boot_result_root_unavailable: "未取得 Root 權限，TProxy 無法啟動",
    ka_enabled: '保活已開啟',
    ka_disabled: '保活已關閉',
    ka_fail_generic: '操作失敗，裝置狀態未改變',
    ka_fail_no_root: '未取得 root 權限，無法寫入 service.d',
    ka_fail_script_write_failed: '保活腳本寫入失敗（可能被 SELinux 或 Root 策略攔截）',
    ka_fail_shizuku_not_running: 'Shizuku 未在執行，請先啟動 Shizuku',
    ka_fail_shizuku_no_permission: '未取得 Shizuku 授權，請在裝置上開啟 Stun 授予權限',
    ka_foreground_active: '● 前台保活中，遠端控制保持可連線',
    ka_foreground_off: '○ 未開啟（應用關閉後遠端控制會隨進程消失）',
    ka_magisk_active: '● 保活腳本已安裝，開機自動拉起',
    ka_magisk_off: '○ 未開啟',
    ka_magisk_script_lost: '⚠ 開關是開的，但腳本已不存在（刷機或還原 /data/adb 會清掉它），請關掉再打開以重裝',
    ka_no_root: '○ 未取得 root，無法開啟',
    ka_shizuku_active: '● 保活已開啟',
    ka_shizuku_ready: 'Shizuku 已就緒',
    ka_shizuku_no_perm: 'Shizuku 未授權',
    ka_shizuku_stopped: 'Shizuku 未執行',
    subscription_title: '📡 訂閱管理',
    subscription_url_placeholder: 'https://example.com/sub 或訂閱連結',
    btn_sub_sync: '🔄 立即同步',
    label_sub_last_sync: '上次同步：',
    sub_never_synced: '從未同步',
    subscription_syncing: '同步中...',
    subscription_sync_success: '✓ 訂閱同步成功，匯入 {count} 個節點',
    subscription_sync_error: '✕ 訂閱同步失敗：{msg}',
    subscription_url_empty: '✕ 請輸入訂閱連結',
    subscription_pin_hint: 'PIN（選填，加密訂閱用）',
    subscription_pin_short: 'PIN',
    subscription_pin_required: '✕ 該訂閱為 PIN 加密內容，請輸入 PIN',
    subscription_pin_invalid: '✕ PIN 錯誤或解密失敗',
    subscription_add: '➕ 新增訂閱',
    subscription_sync_partial: '✓ 已同步 {ok}/{total} 個訂閱，匯入 {count} 個節點',

    socks5_auth_title: "🔐 本機 SOCKS5 認證",
    socks5_auth_desc: "保護設備本機 SOCKS5 代理：憑據首次啟動時隨機產生，隧道引擎與出口探測會自動攜帶。清空兩項並儲存 = 關閉認證；密碼顯示 ***** 代表保持原值不變。",
    socks5_auth_user_label: "使用者名稱：",
    socks5_auth_pass_label: "密碼：",
    socks5_auth_user_placeholder: "使用者名稱（清空兩項 = 關閉認證）",
    socks5_auth_pass_placeholder: "***** = 保持原值",
    btn_socks5_auth_regen: "🎲 重新產生憑據",
    edit_dns_psk_placeholder: "留空=匿名；須與伺服器一致",
    edit_dns_marker_placeholder: "留空=預設；兩端須一致",
    opt_udp_mtu_auto: "auto（預設）",
    opt_udp_mtu_on: "on（強制啟用）",
    opt_udp_mtu_off: "off（關閉，固定 MaxPkt）",
    opt_log_all: "ALL（全部日誌）",
  },
  'en': {
active_route_direct: "DIRECT", active_route_proxy: "PROXY", active_route_direct_title: "Direct connection", active_route_proxy_title: "Proxied connection",
    edit_sec_1_title: "🖥️ Basic Connection & SSH Auth",
    edit_profile_icon_label: "Node icon",
    edit_profile_icon_emoji_placeholder: "Enter an emoji",
    edit_profile_icon_choose_image: "Choose image",
    edit_profile_icon_default: "Restore default",
    edit_profile_icon_uploading: "Compressing and uploading icon…",
    edit_profile_icon_upload_failed: "Icon upload failed",
    edit_profile_icon_invalid_emoji: "Enter a valid emoji (up to 16 code points).",
    edit_profile_icon_image_too_large: "Image is too large or unsupported.",
    edit_profile_background_label: "Node card background",
    edit_profile_background_default: "Theme",
    edit_profile_background_solid: "Solid",
    edit_profile_background_gradient: "Gradient",
    edit_profile_background_image: "Image",
    edit_profile_background_choose: "Choose background image",
    edit_profile_background_reset: "Restore theme default",
    edit_profile_background_start: "Start color",
    edit_profile_background_end: "End color",
    edit_profile_background_angle: "Gradient direction",
    edit_profile_background_focus_x: "Horizontal focus",
    edit_profile_background_focus_y: "Vertical focus",
    edit_profile_background_uploading: "Compressing and uploading background…",
    edit_profile_background_upload_failed: "Background upload failed",
    edit_sec_2_title: "🚀 Transport Protocol & Parameters",
    edit_sec_3_title: "🛡️ Security & Fingerprint Verification",
    edit_sec_4_title: "🌐 Routing & App Filter Overrides",
    edit_name_placeholder: "e.g. Tokyo Fast Node",
    edit_ssh_addr_placeholder: "IP:Port or Domain:Port",
    edit_user_placeholder: "e.g. root",
    secret_saved_hint: "Saved · leave empty to keep",
    secret_empty_hint: "Not set",
    edit_key_pass_placeholder: "Leave empty if unencrypted",
    edit_proxy_addr_placeholder: "IP:Port or Domain:Port",
    edit_custom_host_placeholder: "e.g. cloudflare.com",
    edit_server_name_placeholder: "TLS Handshake SNI Domain",
    edit_custom_path_placeholder: "/path/to/stream",
    edit_udp_psk_placeholder: "Pre-Shared Key",
    edit_noise_pk_placeholder: "Base64 or Hex public key",
    edit_ssh_fp_placeholder: "SHA256:... or MD5:...",
    edit_cert_fp_placeholder: "AA:BB:CC:DD...",
    edit_auth_token_placeholder: "e.g. Token_Secret_888",
    btn_fetch_ssh_fp_title: "Query SSH host key fingerprint and auto-fill",
    btn_details_ssh_title: "View detailed SSH host key information",
    btn_fetch_cert_fp_title: "Query TLS cert fingerprint and auto-fill",
    btn_details_cert_title: "View detailed TLS certificate information",

    info_target_address: "Target Address",
    info_server_banner: "Server Banner",
    info_public_key_type: "Public Key Type",
    info_handshake_latency: "Handshake Latency",
    info_sha256_fingerprint: "SHA-256 Fingerprint",
    info_md5_fingerprint: "MD5 Fingerprint",
    info_sha1_fingerprint: "SHA-1 Fingerprint",
    info_sni: "SNI Domain",
    info_subject: "Subject",
    info_issuer: "Issuer",
    info_sans: "SANs (Alt Names)",
    info_cert_validity: "Certificate Validity",
    info_cert_expired: "❌ Expired",
    info_days_remaining: "✓ {days} days remaining",
    info_signature_alg: "Signature Algorithm",
    info_public_key_alg: "Public Key Algorithm",
    info_tls_version: "TLS Version",
    info_alpn_negotiation: "ALPN Protocol",
    info_duration_ms: "Duration: {ms} ms",

    opt_tunnel_tls: "TLS (Standard TLS Encrypted Tunnel)",
    opt_tunnel_ws: "WS (WebSocket Plaintext)",
    opt_tunnel_wss: "WSS (WebSocket over TLS)",
    opt_tunnel_h2: "H2 (HTTP/2 over TLS)",
    opt_tunnel_h2c: "H2C (HTTP/2 Cleartext)",
    opt_tunnel_http: "HTTP (HTTP Proxy Tunnel)",
    opt_tunnel_base: "BASE (Direct TCP Pure Tunnel)",
    opt_tunnel_quic: "QUIC (QUIC Datagram Tunnel)",
    opt_tunnel_grpc: "gRPC (gRPC over TLS)",
    opt_tunnel_grpcc: "gRPCC (gRPC Cleartext)",
    opt_tunnel_h3: "H3 (HTTP/3 over QUIC)",
    opt_tunnel_wt: "WebTransport",
    opt_tunnel_masque: "MASQUE (HTTP/3 IP Proxy)",
    opt_tunnel_xhttp: "XHTTP (Streaming Multiplexed HTTP)",
    opt_tunnel_xhttpc: "XHTTPC (XHTTP Cleartext)",
    opt_tunnel_dns: "DNS Tunnel (SSH-over-DNS)",
    opt_tunnel_kcp: "KCP (SSH-over-KCP Anti-Packet Loss)",
    opt_tunnel_udpc: "UDP Custom (Custom Obfuscated UDP Tunnel)",
    opt_alpn_h3_h2: "h3,h2 (H3 Preferred / Auto Fallback)",
    opt_alpn_h2_h3: "h2,h3 (H2 Preferred / Auto Fallback)",
    opt_alpn_h3: "h3 (HTTP/3 Only)",
    opt_alpn_h2: "h2 (HTTP/2 Only)",
    opt_dns_txt: "TXT (Recommended)",
    details_modal_title: "ℹ️ Detailed Information",
    btn_details_copy: "📋 Copy Details",
    btn_details_apply: "✓ Apply Fingerprint",
    btn_details_close: "Close",
    label_edit_noise_public_key: "Noise Server Public Key (Optional, Curve25519 Hex/Base64):",

    label_edit_verify_ssh_fp: '🔑 Verify SSH Host Key Fingerprint',
    error_invalid_address: "Invalid address format (host:port or host:port-range)",
    error_invalid_address_single_port: "Invalid address format (host:port). Port range not supported for this protocol.",
    hint_proxy_range: "UDP Custom supports port ranges (e.g. 1.1.1.1:1024-23000). Each packet is sent to a different port to bypass per-port rate limits.",
    error_udp_psk_required: "UDP Custom PSK is required",
    error_udp_magic: "Magic must be exactly 4 UTF-8 bytes, for example UDPC",
    error_noise_public_key: "Public key must be 64 hex characters or 32-byte Base64",
    error_dns_noise_record_type: "Noise encryption cannot use A or AAAA records",
    error_xhttp_chunk_size: "Chunk size must be 0, or from 16 to 900 KB",
    error_xhttp_padding: "Use 400-600, BELOW:MIN-MAX bands, off, or leave blank",
    error_xhttp_window_size: "Window must be 0, or from 1 to 64 MiB",
    error_xhttp_max_conns: "Session cap must be 0 or a positive number",
    error_xhttp_max_concurrent_poll_requests: "Concurrent Poll requests must be 0 (default 8), or 1 to 32 (1 = serial)",
    error_ecmp_race_count: "ECMP TCP race ports must be 0/1 (off), or 2 to 16",
    label_edit_xhttp_padding: "Frame Padding (blank = default 400-600):",
    label_edit_xhttp_window_size: "Send Window MiB (0 = default 8, range 1-64):",
    label_edit_xhttp_max_conns: "Max Sessions (0 = default 2000):",
    label_edit_xhttp_max_concurrent_poll_requests: "Max Concurrent Poll Requests (0 = default 8, range 1-32):",
    label_edit_ecmp_race_count: "ECMP TCP Race Ports (0 = off, range 2-16):",
    note_edit_ecmp_race_count: "Races TCP source ports on tunnel connect to pick the fastest ECMP path.",
    note_edit_xhttp_padding: "e.g. 400-600, 23:120-200,400:400-600, off",
    xhttp_psk_required: "XHTTP v6 always requires a 32-byte PSK (64 hex chars or 43-char Base64URL)",
    error_xhttp_psk_format: "XHTTP v6 requires a 32-byte PSK (64 hex chars or 43-char unpadded Base64URL)",
    error_invalid_host_only: "Enter the peer IP (ICMP has no port, e.g. 1.1.1.1 or IPv6)",
    error_invalid_dns_servers: "Enter at least one DNS server (comma or newline separated; udp/tcp/tls/dot/https:// prefixes allowed)",
    error_invalid_path: "Path must start with /",
    error_invalid_number: "Enter a valid integer",
    error_invalid_mtu_probe: "MTU probe must be empty, auto, on/true/1, or off/false/0",
    error_invalid_masque_alpn: "Masque ALPN must be auto, h3 or h2",
    warn_psk_short: "PSK is shorter than 16 characters - weaker security",
    warn_xhttp_no_fingerprint: "xHTTP has no certificate fingerprint pinned - MITM risk",
    label_edit_padding_min_bytes: "Min Padding Bytes (0 = default 1420, negative = off):",
    label_edit_masque_alpn: "Masque ALPN (masque only):",
    error_heartbeat_interval: "Heartbeat must be 0, or from 5000 to 300000 ms",
    label_edit_ssh_fp: 'SSH Host Key Fingerprint (SHA256 / MD5):',
    btn_fetch_fp: '🔍 Fetch Fingerprint',
    btn_details: 'ℹ️ Details',
    ssh_details_title: 'ℹ️ SSH Server Host Key Details',
    tls_details_title: 'ℹ️ TLS Server Certificate Details',
    toast_ssh_fp_success: '✓ SSH host fingerprint fetched successfully!',
    toast_cert_fp_success: '✓ TLS certificate fingerprint fetched successfully!',
    toast_missing_ssh_addr: '✕ Please provide SSH Server Address first',
    toast_missing_proxy_addr: '✕ Please provide Proxy Target Address or SSH Address first',
    toast_fetch_failed: '✕ Failed to fetch info: {msg}',
    toast_details_copied: '✓ Details copied to clipboard!',
    toast_fp_applied: '✓ Fingerprint applied and verification enabled!',

    page_title: '🦊 Stun · Web Console',
    theme_toggle_title: 'Toggle Theme',
    toast_vpn_connecting: 'Connecting to VPN...',
    toast_vpn_disconnected: 'VPN disconnected',
    toast_switched_node: '✓ Switched to node "{name}"',
    toast_deleted_node: '✓ Deleted node "{name}"',
    toast_enter_pin: '✕ Please enter PIN code',
    toast_export_failed: '✕ Export failed, please try again',
    toast_logs_cleared: '✓ Console logs cleared',
    toast_profile_updated: '✓ Node "{name}" configuration saved!',
    toast_profile_update_failed: '✕ Failed to save node configuration.',
    file_loaded_toast: '✓ Loaded file "{name}" successfully',
    btn_test_latency_all: '⚡ Test Latency All',
    btn_ping: '⚡ Ping',
    toast_latency_tested: '✓ Node "{name}" latency: {delay}',
    toast_all_latency_tested: '✓ All node latency tests completed!',
    toast_latency_failed: '✕ Latency test failed, please check network.',
    tab_overview: '📊 Dashboard',
    tab_profiles: '🚀 Nodes',
    tab_conntrack: '🔍 Connections',
    tab_settings: '⚙️ Settings',
    tab_mcp: '🌐 MCP Console',
    tab_logs: '📜 Live Logs',
    tab_crashes: '💥 Crash History',
    crash_type_all: 'All',
    crash_type_jvm: 'JVM Crash',
    crash_type_go: 'Engine Panic',
    crash_count: '{count} / {total}',
    crash_empty: '✅ No crashes recorded',
    crash_none_filtered: '🔍 No records of this type',
    crash_loading: '⏳ Loading crash history…',
    crash_load_failed: 'Failed to load crash history: {error}',
    crash_show_detail: '▾ Expand full stack trace',
    crash_hide_detail: '▴ Collapse stack trace',
    crash_copied: 'Full crash report copied',
    crash_deleted: 'Record deleted',
    crash_delete_failed: 'Delete failed: {error}',
    crash_delete_confirm: 'Delete this crash record?',
    crash_cleared: 'Cleared {count} crash records',
    crash_clear_failed: 'Clear failed: {error}',
    crash_clear_confirm: 'Clear all {count} crash records? This cannot be undone.',
    crash_already_empty: 'Crash history is already empty',
    stat_selected: '🎯 Active Node',
    stat_speed: '⚡ Live Speed (↑ / ↓)',
    stat_total: 'Σ Total Traffic',
    stat_filter: '🔀 App Routing',
    quality_title: '📶 Connection Quality',
    quality_current: 'Current RTT',
    quality_average: 'Average RTT',
    quality_jitter: 'Jitter',
    quality_loss: 'Packet Loss',
    quality_min: 'Min RTT',
    quality_max: 'Max RTT',
    quality_p95: 'P95 RTT',
    quality_samples: 'Samples',
    server_banner_title: '🖥️ Server Banner',
    server_banner_version_label: 'SSH Server Identity',
    stat_active_conns: 'Active Conns',
    stat_total_conns: 'Total Conns',
    stat_route_hit_rate: 'Route Cache Hit',
    conntrack_title: 'Live Active Connections',
    domain_ranking_title: 'Top Domain Activity',
    search_conns_placeholder: 'Search target domain, IP or port...',
    no_active_conns: 'No active network connections currently',
    no_domain_activity: 'No active domain traffic data',
    pagination_info: 'Page {page} of {totalPages} ({total} connections)',
    btn_page_first: '⏮ First',
    btn_page_prev: '◀ Prev',
    btn_page_next: 'Next ▶',
    btn_page_last: 'Last ⏭',
    btn_refresh: 'Refresh',
    th_target: 'Target Address',
    conntrack_domain_note: "A hostname may come from the app request or traffic sniffing; the current data does not identify a verifiable source.",
    conntrack_geo_note: "GeoSite / GeoIP labels show actual matches among configured routing tags only. IP location is database-estimated and requires the City database.",
    conntrack_geo_site: 'GeoSite',
    conntrack_geo_ip: 'GeoIP',
    conntrack_geo_approx: 'Approximate',
    conntrack_geo_unavailable: 'IP location unavailable',
    conntrack_geo_asn: 'ASN',
    conntrack_geo_asn_pending: 'ASN database is not available yet.',
    conntrack_geo_asn_source: 'ASN data: DB-IP Lite · CC BY 4.0',
    conntrack_load_failed: "Failed to load connection details. Please try again.",
    app_inventory_consent_required: "Review and accept the app inventory disclosure in Stun's per-app routing screen first.",
    th_proxy: 'Outbound Route',
    th_traffic: 'Traffic (↑ / ↓)',
    th_duration: 'Duration',
    stat_unselected: 'None selected',
    stat_not_configured: 'Not configured',
    quick_profiles: '🚀 Quick Nodes',
    btn_manage_all: 'Manage All',
    btn_export_backup: '📦 Export Encrypted Backup',
    btn_add_profile: '➕ Add / Import Node',
    profiles_title: '🚀 Saved Nodes',
    no_profiles: 'No nodes found. Click "Add / Import Node" above.',
    btn_select_this: 'Use This Node',
    badge_selected: '✓ Active',
    btn_edit_profile: '✏️ Edit',
    btn_delete: 'Delete',
    confirm_delete: 'Are you sure you want to delete node "{name}"?',
    modal_add_title: '➕ Import / Add Node',
    file_drop_title: 'Click to select or drop config file here to import',
    file_drop_desc: 'Supports .json, .txt, .bak or encrypted backup files',
    or_paste_text: 'Or paste raw text directly',
    import_placeholder: 'Paste mobile encrypted share code, backup text or JSON node config...',
    import_pin_label: '🔒 Decryption PIN:',
    import_pin_placeholder: 'Enter the PIN if encrypted (leave empty for plain JSON)',
    pin_detected_badge: '✓ Encrypted data detected',
    btn_cancel: 'Cancel',
    btn_import_now: 'Import',
    import_success: '✓ Successfully imported {count} node(s)!',
    import_failed: '✕ Import failed, please verify content or PIN code.',
    import_empty_error: '✕ Please paste or load import payload.',
    modal_export_title: '📦 Export Encrypted Backup',
    export_pin_label: 'Set an encryption PIN (letters/digits, min 4):',
    export_pin_placeholder: 'Enter PIN (letters/digits, min 4)',
    btn_gen_pin: '🎲 Random PIN',
    export_result_label: 'Encrypted Payload (Base64):',
    btn_export_cancel: 'Close',
    btn_export_exec: 'Generate Encrypted Backup',
    btn_export_copy: '📋 Copy Backup',
    export_success: '✓ Encrypted backup generated! PIN is: {pin}',
    export_copied: '✓ Encrypted backup copied to clipboard!',
    modal_edit_title: '✏️ Edit Node Configuration',
    label_edit_name: 'Node Name:',
    label_edit_note: "Note:",
    label_edit_favorite: "⭐ Favorite this node",
    edit_note_placeholder: "Optional, shown only on this device",
    badge_from_subscription: "📡 Sub",
    filter_tab_all: "All ({count})",
    filter_tab_favorites: "Favorites ({count})",
    filter_tab_recent: "Recent ({count})",
    filter_empty: "No nodes match this filter",
    fav_add: "Favorite",
    fav_remove: "Unfavorite",
    label_edit_ssh_addr: 'SSH Server Address:',
    label_edit_auth_type: 'SSH Auth Type:',
    opt_auth_password: 'Password Authentication',
    opt_auth_key: 'Private Key Authentication',
    label_edit_user: 'SSH Username:',
    label_edit_pass: 'SSH Password:',
    label_edit_key_pass: 'Key Passphrase:',
    label_edit_private_key: 'Private Key (OpenSSH / RSA / Ed25519):',
    label_edit_tunnel_type: 'Tunnel Type:',
    label_edit_proxy_addr: 'Proxy Address (Proxy Addr):',
    label_edit_proxy_icmp: 'ICMP Peer IP (no port):',
    label_edit_custom_host: 'Custom Host:',
    label_edit_server_name: 'SNI Domain (Server Name):',
    label_edit_custom_path: 'Custom Path:',
    label_edit_alpn: 'ALPN Negotiation (ALPN):',
    label_edit_http_payload: 'HTTP Payload (Custom Request Template):',
    label_edit_disable_status_check: 'Disable Strict HTTP 200 Status Check',
    label_edit_verify_cert: '🔒 Verify Server Certificate SHA-256 Fingerprint',
    label_edit_cert_fp: 'Certificate SHA-256 Fingerprint (Hex):',
    label_edit_proxy_auth: '🔑 Enable Upstream Proxy Authentication',
    label_edit_auth_token: 'Proxy Auth Token:',
    label_edit_auth_user: 'Proxy Username:',
    label_edit_auth_pass: 'Proxy Password:',
    label_edit_dns_servers: 'DNS Servers (comma separated):',
    label_edit_dns_domain: 'DNS Domain (Tunnel Domain):',
    label_edit_dns_type: 'DNS Record Type:',
    label_edit_dns_psk: 'DNS tunnel PSK:',
    label_edit_dns_marker: 'Tunnel marker:',
    error_field_required: 'This field is required',
    error_invalid_server_name: 'Server name cannot contain whitespace',
    error_invalid_fingerprint: 'Invalid SHA-256 fingerprint (64 hex digits, colons optional)',
    error_invalid_marker: 'Marker cannot contain whitespace (max 32 characters)',
    error_icmp_psk: 'ICMP PSK is required (or keep the SSH password as fallback)',
    error_icmp_magic: 'Magic must be 8 hex digits or 0x-prefixed hex',
    error_kcp_password: 'KCP password is required',
    label_edit_kcp_pass: 'KCP Password:',
    label_edit_kcp_crypt: 'KCP Encryption:',
    label_edit_kcp_data_shards: 'Data Shards:',
    label_edit_kcp_parity_shards: 'Parity Shards:',
    label_edit_kcp_nodelay: 'Enable KCP NoDelay Fast Low-latency Mode',
    label_kcp_mode: 'KCP mode (fast = default):',
    label_edit_kcp_mode: 'KCP mode (fast = default):',
    label_kcp_sndwnd: 'Send window (0 = default 128):',
    label_kcp_rcvwnd: 'Receive window (0 = default 512):',
    label_kcp_mtu: 'MTU (0 = default 1350):',
    label_kcp_nocomp: 'Snappy compression:',
    label_kcp_smuxver: 'SMUX version (0 = default 2):',
    label_kcp_keepalive: 'KeepAlive seconds (0 = default 10):',
    opt_kcp_mode_fast: 'Fast (default)',
    opt_kcp_mode_normal: 'Normal',
    opt_kcp_mode_fast2: 'Fast2',
    opt_kcp_mode_fast3: 'Fast3',
    opt_kcp_nocomp_off: 'Compression on',
    opt_kcp_nocomp_on: 'Compression off',
    label_edit_udp_custom_psk: 'UDP Custom PSK:',
    label_edit_udp_custom_magic: 'Magic Header (exactly 4 UTF-8 bytes):',
    label_edit_dns_edns0: 'EDNS0 (1232-byte answers, server must match)',
    label_edit_udp_custom_sockets: 'UDP Sockets (0 = default 1):',
    label_edit_udp_custom_paths: 'UDP Multipath Concurrency (random destination ports, 0 = default 32):',
    label_edit_udp_custom_send_window: 'Send Window (0 = default 256):',
    label_edit_xhttp_chunk: 'Chunk Size KB (0 = default 256, range 16-900):',
    label_edit_xhttp_stream_mode: 'XHTTP Stream Mode:',
    label_edit_bind_interface: 'Bind Interface (e.g. wlan0, blank = default):',
    label_edit_outbound_network: 'Outbound Network Interface (Strict Lock):',
    note_edit_outbound_network: 'Auto follows the system default physical network; specific options strictly lock outbound traffic with no fallback.',
    outbound_net_auto: 'Auto (Follow system default network)',
    outbound_net_cellular: 'Mobile Data',
    outbound_net_wifi: 'Wi-Fi',
    outbound_net_ethernet: 'Ethernet / Wired',
    outbound_net_usb: 'USB Network',
    outbound_net_unsupported: 'Not supported on this device',
    webdav_title: '☁️ WebDAV Cloud Backup',
opt_tunnel_raw: 'RAW (direct TCP, TLS optional)',
opt_tunnel_websocket: 'WebSocket (TLS optional)',
opt_tunnel_webtransport: 'WebTransport',
label_tunnel_tls: '🔒 TLS encryption',
    label_webdav_url: 'WebDAV URL (backups go into its Stun folder):',
    label_webdav_user: 'Account:',
    label_webdav_pass: 'Password / app password:',
    label_webdav_pin: 'Backup PIN (letters/digits, min 4):',
    label_webdav_auto: 'Daily auto backup:',
    label_webdav_last: 'Last backup:',
    label_webdav_last_sync: 'Last sync:',
    label_webdav_interval: 'Auto backup interval (hours):',
    label_webdav_sync_mode: 'Sync mode:',
    label_webdav_prefix: 'Backup prefix (optional):',
    helper_webdav_prefix: 'With ht2 → folders are named ht2_20261006-173300; older backups are kept but stay out of the list until the prefix is cleared',
    label_webdav_sections: 'What to back up:',
    webdav_section_profiles: 'Node data',
    webdav_section_settings: 'Global settings',
    webdav_section_subscription: 'Subscriptions',
    webdav_section_subscription_usage: 'Subscription traffic',
    webdav_section_locked: '(always)',
    opt_webdav_auto_off: 'Off',
    opt_webdav_auto_on: 'On',
    opt_webdav_sync_upload: 'Upload only',
    opt_webdav_sync_download: 'Download only',
    opt_webdav_sync_both: 'Two-way',
    btn_webdav_backup: '☁️ Back up now',
    btn_webdav_sync: '☁️ Sync now',
    btn_webdav_save: '💾 Save config',
    btn_webdav_restore: '📥 Restore from cloud',
    webdav_saved: '✓ WebDAV config saved',
    webdav_sync_ok: '✓ Sync complete ({detail})',
    webdav_sync_pulled: '{count} item(s) pulled',
    webdav_sync_uptodate: 'already up to date',
    webdav_sync_failed: '✕ Sync failed',
    webdav_backup_ok: '✓ WebDAV backup complete ({count} nodes; {sections})',
    webdav_backup_ok_plain: '✓ WebDAV backup complete ({count} nodes)',
    webdav_pin_too_short: 'Backup PIN must be at least 4 characters',
    webdav_restore_ok: '✓ Restored {count} nodes from WebDAV',
    webdav_restore_ok_full: '✓ Restored {count} nodes and {sections} from WebDAV',
    webdav_picker_title: '📥 Select a backup to restore',
    webdav_no_backups: 'No backups found on the server',
    webdav_restore_confirm: 'Restore nodes (merged by id) and global settings (except the backup PIN) from the cloud? Continue?',
    opt_tunnel_icmp: 'ICMP Custom (SSH-over-ICMP)',
    label_icmp_psk: 'PSK (pre-shared key):',
    label_icmp_magic: 'Magic (8 hex chars, blank = default):',
    ph_icmp_custom_magic: 'empty = default (8 hex or 0x)',
    label_icmp_family: 'IP family:',
    label_icmp_mtu: 'MTU mode:',
    label_icmp_max_payload: 'Max payload (0 = default):',
    label_icmp_pace: 'Packet pace ms (0 = default):',
    label_icmp_id_range: 'Echo ID pool (e.g. 1000-1999):',
    opt_icmp_family_auto: 'Auto',
    opt_icmp_family_v4: 'IPv4',
    opt_icmp_family_v6: 'IPv6',
    opt_icmp_mtu_probe: 'Probe',
    opt_icmp_mtu_auto: 'Auto',
    opt_icmp_mtu_fixed: 'Fixed',
    webdav_failed_generic: '✕ WebDAV operation failed',
    opt_stream_auto: 'Auto (streaming with polling fallback)',
    opt_stream_stream: 'Stream (forced streaming downlink)',
    opt_stream_poll: 'Poll (forced polling downlink)',
    label_edit_heartbeat_interval: 'Heartbeat Interval ms (0 = default 25000):',
    label_edit_dns_override: '🌐 Enable Custom DNS & Direct Routing for this Node',
    label_edit_remote_dns: 'Node Remote DNS:',
    label_edit_local_dns: 'Node Local DNS:',
    label_edit_udpgw_version: 'Node UDPGW Engine:',
    label_edit_udpgw_addr: 'Node UDPGW Address:',
    label_edit_geosite_direct: 'GeoSite Direct Tags:',
    label_edit_geoip_direct: 'GeoIP Direct Tags:',
    label_edit_app_override: '🔀 Enable Custom App Split Tunneling for this Node',
    node_mode_disallow: '🚫 <b>Bypass Mode</b> (Bypass selected apps)',
    node_mode_allow: '🚀 <b>Proxy Mode</b> (Only proxy selected apps)',
    btn_save_node_edit: '💾 Save Node Config',
    filter_title: '🔀 Global App Split Tunneling',
    btn_save_filter: '💾 Save App Filter Only',
    mode_disallow: '🚫 <b>Bypass Mode</b> (Bypass selected apps)',
    mode_allow: '🚀 <b>Proxy Mode</b> (Only proxy selected apps)',
    search_placeholder: 'Search app name or package...',
    btn_select_all: 'Select / Deselect All',
    loading_apps: 'Loading installed apps...',
    no_apps: 'No installed apps found',
    filter_save_success: '✓ Split tunneling settings saved!',
    filter_save_failed: '✕ Save failed, please try again.',
    filter_status_allow: 'Proxy Mode ({count} apps)',
    filter_status_disallow: 'Bypass Mode ({count} apps)',
    btn_save_all_settings: '💾 Save All Settings',
    settings_core_title: '🚀 Service Mode & Core Network',
    label_service_mode: 'Service Mode:',
    opt_mode_vpn: 'VPN Mode (Standard VpnService)',
    opt_mode_tproxy: 'Transparent Proxy Mode (TProxy)',
    label_log_level: 'Log Level:',
    opt_log_debug: 'DEBUG (Verbose Debug)',
    opt_log_info: 'INFO (Normal - Recommended)',
    opt_log_warn: 'WARN (Warnings Only)',
    opt_log_error: 'ERROR (Errors Only)',
    label_remote_dns: 'Remote DNS Server:',
    label_local_dns: 'Local Direct DNS Server:',
    settings_udpgw_title: '📡 UDP Gateway (UDPGW)',
    label_udpgw_version: 'UDPGW Engine:',
    opt_udpgw_tun2proxy: 'tun2proxy (High Performance Rust - Default)',
    opt_udpgw_badvpn: 'badvpn (Legacy Compatibility)',
    label_udpgw_addr: 'UDPGW Address:',
    label_udpgw_max_sessions: 'UDP Max Sessions:',
    helper_udpgw_max_sessions: '0 = default 1024',
    label_udpgw_idle_timeout: 'UDP Idle Timeout (sec):',
    helper_udpgw_idle_timeout: '0 = default 60s',
    settings_geodata_title: '🌐 GeoData & Direct Routing Rules',
    btn_update_geodata: '🔄 Update GeoData Now',
    label_geosite_direct: 'GeoSite Direct Domain Tags:',
    label_geoip_direct: 'GeoIP Direct IP Tags:',
    label_geosite_url: 'GeoSite Rule Database URL:',
    label_geoip_url: 'GeoIP Rule Database URL:',
    label_update_interval: 'Auto-update Interval (seconds):',
    label_last_update: 'Last Updated:',
    never_updated: 'Never updated',
    geodata_updating: 'Updating GeoData rules...',
    geodata_update_success: '✓ GeoData updated successfully!',
    geodata_update_failed: '✕ Failed to update GeoData. Check network.',
    settings_system_title: '🔔 System & Notifications',
    label_show_speed: 'Show live network speed in system notification',
    settings_title: '🛡️ Web Console Security & Token Authentication',
    auth_mode_0_title: '<b>🎲 Random on Every Restart (Recommended)</b>',
    auth_mode_0_desc: 'Maximum security. Generates a new 8-character random token on each restart.',
    auth_mode_1_title: '<b>🔒 Fixed Once / Permanent Token</b>',
    auth_mode_1_desc: 'Permanent token saved across reboots. Great for browser bookmarks & home screen shortcuts.',
    auth_mode_2_title: '<b>✏️ Custom Access Token / Password</b>',
    auth_mode_2_desc: 'Define your own memorable access password (e.g. foxvpn, 888888).',
    auth_mode_3_title: '<b>🌐 Disable Authentication (Open LAN)</b>',
    auth_mode_3_desc: 'Anyone on your local Wi-Fi can directly open http://IP:PORT without ?token= parameter.',
    custom_token_label: 'Custom Access Token:',
    custom_token_placeholder: 'Enter custom token password (e.g. 123456 or mysecret)',
    current_url_label: '🔗 Live Web Access URL',
    btn_copy_url: '📋 Copy URL',
    url_copied: '✓ Full access URL copied to clipboard!',
    settings_save_success: '✓ All settings saved!',
    settings_group_save_success: '✓ This settings group was saved.',
    btn_save_group: 'Save group',
    socks5_auth_pair_required: 'Enter both the SOCKS5 username and password, or leave both empty.',
    settings_save_failed: '✕ Failed to save settings.',
    btn_autoscroll_on: '⬇ Auto-scroll: ON',
    btn_autoscroll_off: '⬇ Auto-scroll: OFF',
    btn_copy_logs: '📋 Copy Logs',
    btn_clear_logs: '🗑 Clear',
    logs_copied: '✓ Logs copied to clipboard!',
    vpn_connected: '✓ Connected (Tap to disconnect)',
    vpn_disconnected: 'Disconnected (Tap to connect)',
    vpn_connecting: '⚡ Connecting...',
    lines_unit: ' lines',
    toast_read_file_failed: '✕ Failed to read file',
    badge_encrypted_detected: '🔒 Encrypted payload detected (PIN required)',
    badge_plain_detected: '✓ Plain config loaded ({count} node(s))',
    err_empty_content: '✕ Import content cannot be empty',
    err_pin_required: '✕ Encrypted payload detected, please enter the PIN',
    err_invalid_pin: '✕ Invalid PIN code or decryption failed',
    err_invalid_format: '✕ Unrecognized node configuration format',

    // MCP Settings & Dashboard
    settings_mcp_title: '🤖 Model Context Protocol (MCP) AI Agent Server',
    label_mcp_enable: 'Enable MCP AI Agent Server',
    desc_mcp_enable: 'Allow Claude Desktop, Cursor, Gemini and other AI agents to remotely control this device via MCP protocol or Gemini Function Calling',
    label_mcp_port: 'MCP Unified Service Port (HTTP/HTTPS):',
    label_mcp_auth_mode: 'MCP Access Authentication Mode:',
    opt_mcp_auth_none: '🟢 No Auth (LAN open access)',
    opt_mcp_auth_apikey: '🔑 API Key (Bearer Token)',
    opt_mcp_auth_basic: '👤 HTTP Basic (Username & Password)',
    opt_mcp_auth_oauth: '🛡️ OAuth 2.0 (Token / Code grant)',
    label_mcp_secret: 'MCP Access Secret / Key:',
    mcp_secret_placeholder: 'Leave empty for no auth or default key',
    label_mcp_api_key: "API Key / Bearer Token:",
    label_mcp_basic_user: "HTTP Basic username:",
    label_mcp_basic_pass: "HTTP Basic password:",
    label_mcp_oauth_client_id: "OAuth Client ID:",
    label_mcp_oauth_client_secret: "OAuth Client Secret:",
    mcp_api_key_placeholder: "Enter API key",
    mcp_basic_user_placeholder: "admin",
    mcp_basic_pass_placeholder: "Enter HTTP Basic password",
    mcp_oauth_client_id_placeholder: "stun-client",
    mcp_oauth_client_secret_placeholder: "Enter OAuth client secret",

    show_password: "Show password",
    hide_password: "Hide password",
        socks5_auth_reveal_failed: "Failed to reveal the SOCKS5 password. Check authentication and try again.",

    // Keep-alive & background
    // The web console is a plain object living in the app process: when the process is
    // reclaimed it is simply gone. These two switches are the ways to bring it back.
    settings_keepalive_title: '🔋 Keep-alive & background',
    label_ka_foreground: 'Keep remote control alive',
    desc_ka_foreground: 'Runs a foreground service to pin the process at foreground priority: after closing the app UI, the web console, Bluetooth and LAN remote control stay reachable (persistent notification).',
    label_ka_magisk: 'Magisk service.d keep-alive on boot',
    desc_ka_magisk: 'Writes a keep-alive script into /data/adb/service.d: launches Stun at boot and restarts it if the process is killed, so the console stays reachable. Requires root.',
    label_ka_shizuku: 'Shizuku keep-alive (no root)',
    desc_ka_shizuku: 'Checks every 15 minutes: brings the console back if the process was reclaimed, and re-asserts the battery whitelist through Shizuku so Doze cannot throttle it. Requires Shizuku running.',
    label_ka_boot_autostart: 'Start Web console in background on boot',
    desc_ka_boot_autostart: 'After the device boots and the user unlocks it, attempt to restore the Web console service in the background. The Stun TV app screen will not open. Device auto-start policies may still block it.',
    ka_boot_autostart_active: '● Enabled; the Web console will be attempted in the background after the next boot',
    ka_boot_autostart_pending: '● Enabled; takes effect after the Web console has been started once',
    ka_boot_autostart_off: '○ Disabled',
    label_ka_proxy_boot_autostart: "Start proxy service on boot",
    desc_ka_proxy_boot_autostart: "After boot and user unlock, start the proxy using the last selected node and current service mode. VPN requires prior consent; TProxy requires working root access. The app screen will not open.",
    ka_proxy_boot_autostart_on: "● Enabled; proxy service will be attempted after the next boot",
    ka_proxy_boot_autostart_off: "○ Disabled",
    ka_proxy_boot_result_never: "Not attempted yet",
    ka_proxy_boot_result_waiting_for_boot: "Waiting for the next boot",
    ka_proxy_boot_result_waiting_for_unlock: "Waiting for the user to unlock the device",
    ka_proxy_boot_result_no_node_selected: "No node selected",
    ka_proxy_boot_result_vpn_consent_required: "VPN consent is missing; authorize it on the device",
    ka_proxy_boot_result_unsupported_mode: "The selected proxy mode cannot auto-start",
    ka_proxy_boot_result_requested: "Start request submitted; waiting for the service",
    ka_proxy_boot_result_start_rejected: "The system rejected the start request; check background-start restrictions",
    ka_proxy_boot_result_foreground_failed: "Foreground promotion failed; inspect Android system logs",
    ka_proxy_boot_result_foreground_started: "Foreground service started; verify tunnel connectivity",
    ka_proxy_boot_result_root_unavailable: "Root permission unavailable; TProxy cannot start",
    ka_enabled: 'Keep-alive enabled',
    ka_disabled: 'Keep-alive disabled',
    ka_fail_generic: 'Operation failed; device state unchanged',
    ka_fail_no_root: 'No root permission, cannot write to service.d',
    ka_fail_script_write_failed: 'Failed to write the keep-alive script (SELinux or a root policy may have blocked it)',
    ka_fail_shizuku_not_running: 'Shizuku is not running — start it first',
    ka_fail_shizuku_no_permission: 'Shizuku permission not granted — open Stun on the device to grant it',
    ka_foreground_active: '● Keep-alive running, remote control stays reachable',
    ka_foreground_off: '○ Off (remote control disappears with the process when the app closes)',
    ka_magisk_active: '● Script installed, launches automatically at boot',
    ka_magisk_off: '○ Off',
    ka_magisk_script_lost: '⚠ Switch is on but the script is gone (a flash or restore wipes /data/adb) — turn it off then on to reinstall',
    ka_no_root: '○ No root, cannot enable',
    ka_shizuku_active: '● Keep-alive enabled',
    ka_shizuku_ready: 'Shizuku ready',
    ka_shizuku_no_perm: 'Shizuku not authorized',
    ka_shizuku_stopped: 'Shizuku not running',
    subscription_title: '📡 Subscription',
    subscription_url_placeholder: 'https://example.com/sub or subscription link',
    btn_sub_sync: '🔄 Sync Now',
    label_sub_last_sync: 'Last sync: ',
    sub_never_synced: 'Never synced',
    subscription_syncing: 'Syncing...',
    subscription_sync_success: '✓ Subscription synced, {count} node(s) imported',
    subscription_sync_error: '✕ Subscription sync failed: {msg}',
    subscription_url_empty: '✕ Please enter a subscription URL',
    subscription_pin_hint: 'PIN (optional, for encrypted subscription)',
    subscription_pin_short: 'PIN',
    subscription_pin_required: '✕ This subscription is PIN-encrypted. Enter the PIN',
    subscription_pin_invalid: '✕ Wrong PIN or decryption failed',
    subscription_add: '➕ Add Subscription',
    subscription_sync_partial: '✓ Synced {ok}/{total} subscription(s), {count} node(s) imported',

    socks5_auth_title: "🔐 Local SOCKS5 Authentication",
    socks5_auth_desc: "Protect the device's local SOCKS5 proxy. Credentials are generated randomly on first launch and supplied automatically by the tunnel engine and egress probes. Clear both fields and save to disable authentication; ***** means keep the existing password.",
    socks5_auth_user_label: "Username:",
    socks5_auth_pass_label: "Password:",
    socks5_auth_user_placeholder: "Username (clear both fields to disable authentication)",
    socks5_auth_pass_placeholder: "***** = Keep existing value",
    btn_socks5_auth_regen: "🎲 Regenerate Credentials",
    edit_dns_psk_placeholder: "Leave blank for anonymous; must match the server",
    edit_dns_marker_placeholder: "Leave blank for default; must match both ends",
    opt_udp_mtu_auto: "Auto (default)",
    opt_udp_mtu_on: "On (force enabled)",
    opt_udp_mtu_off: "Off (disabled; fixed MaxPkt)",
    opt_log_all: "ALL (all logs)",
  },
  'ja': {
active_route_direct: "直接", active_route_proxy: "プロキシ", active_route_direct_title: "直接接続", active_route_proxy_title: "プロキシ経由の接続",
    edit_sec_1_title: "🖥️ 基本接続 & SSH 認証",
    edit_profile_icon_label: "ノードアイコン",
    edit_profile_icon_emoji_placeholder: "絵文字を入力",
    edit_profile_icon_choose_image: "画像を選択",
    edit_profile_icon_default: "デフォルトに戻す",
    edit_profile_icon_uploading: "アイコンを圧縮してアップロード中…",
    edit_profile_icon_upload_failed: "アイコンのアップロードに失敗しました",
    edit_profile_icon_invalid_emoji: "有効な絵文字を入力してください（最大16コードポイント）。",
    edit_profile_icon_image_too_large: "画像が大きすぎるか、対応していません。",
    edit_profile_background_label: "ノードカードの背景",
    edit_profile_background_default: "テーマに合わせる",
    edit_profile_background_solid: "単色",
    edit_profile_background_gradient: "グラデーション",
    edit_profile_background_image: "画像",
    edit_profile_background_choose: "背景画像を選択",
    edit_profile_background_reset: "テーマの既定に戻す",
    edit_profile_background_start: "開始色",
    edit_profile_background_end: "終了色",
    edit_profile_background_angle: "グラデーション方向",
    edit_profile_background_focus_x: "水平フォーカス",
    edit_profile_background_focus_y: "垂直フォーカス",
    edit_profile_background_uploading: "背景画像を圧縮してアップロード中…",
    edit_profile_background_upload_failed: "背景画像のアップロードに失敗しました",
    edit_sec_2_title: "🚀 トランスポート & プロトコル設定",
    edit_sec_3_title: "🛡️ セキュリティ & フィンガープリント検証",
    edit_sec_4_title: "🌐 ルーティング & アプリ分離オーバーライド",
    edit_name_placeholder: "例: 東京高速ノード",
    edit_ssh_addr_placeholder: "IP:ポート または ドメイン:ポート",
    edit_user_placeholder: "例: root",
    secret_saved_hint: "保存済み · 空欄なら変更しません",
    secret_empty_hint: "未設定",
    edit_key_pass_placeholder: "パスフレーズがない場合は空欄",
    edit_proxy_addr_placeholder: "IP:ポート または ドメイン:ポート",
    edit_custom_host_placeholder: "例: cloudflare.com",
    edit_server_name_placeholder: "TLS SNI ドメイン名",
    edit_custom_path_placeholder: "/path/to/stream",
    edit_udp_psk_placeholder: "事前共有キー (PSK)",
    edit_noise_pk_placeholder: "Base64 または Hex 形式の公開鍵",
    edit_ssh_fp_placeholder: "SHA256:... または MD5:...",
    edit_cert_fp_placeholder: "AA:BB:CC:DD...",
    edit_auth_token_placeholder: "例: Token_Secret_888",
    btn_fetch_ssh_fp_title: "SSH ホスト鍵フィンガープリントを取得して自動入力",
    btn_details_ssh_title: "SSH ホスト鍵の詳細情報を表示",
    btn_fetch_cert_fp_title: "TLS 証明書フィンガープリントを取得して自動入力",
    btn_details_cert_title: "TLS 証明書の詳細情報を表示",

    info_target_address: "ターゲットアドレス",
    info_server_banner: "サーバー Banner",
    info_public_key_type: "公開鍵アルゴリズム",
    info_handshake_latency: "ハンドシェイク所要時間",
    info_sha256_fingerprint: "SHA-256 フィンガープリント",
    info_md5_fingerprint: "MD5 フィンガープリント",
    info_sha1_fingerprint: "SHA-1 フィンガープリント",
    info_sni: "SNI ドメイン",
    info_subject: "サブジェクト (Subject)",
    info_issuer: "発行者 (Issuer)",
    info_sans: "サブジェクト別名 (SANs)",
    info_cert_validity: "証明書の有効性",
    info_cert_expired: "❌ 期限切れ",
    info_days_remaining: "✓ 残り {days} 日",
    info_signature_alg: "署名アルゴリズム",
    info_public_key_alg: "公開鍵アルゴリズム",
    info_tls_version: "TLS バージョン",
    info_alpn_negotiation: "ALPN ネゴシエーション",
    info_duration_ms: "所要時間: {ms} ms",

    opt_tunnel_tls: "TLS (標準 TLS 暗号化トンネル)",
    opt_tunnel_ws: "WS (WebSocket 平文)",
    opt_tunnel_wss: "WSS (WebSocket over TLS)",
    opt_tunnel_h2: "H2 (HTTP/2 over TLS)",
    opt_tunnel_h2c: "H2C (HTTP/2 Cleartext)",
    opt_tunnel_http: "HTTP (HTTP プロキシトンネル)",
    opt_tunnel_base: "BASE (直接 TCP トンネル)",
    opt_tunnel_quic: "QUIC (QUIC データグラム)",
    opt_tunnel_grpc: "gRPC (gRPC over TLS)",
    opt_tunnel_grpcc: "gRPCC (gRPC Cleartext)",
    opt_tunnel_h3: "H3 (HTTP/3 over QUIC)",
    opt_tunnel_wt: "WebTransport",
    opt_tunnel_masque: "MASQUE (HTTP/3 IP プロキシ)",
    opt_tunnel_xhttp: "XHTTP (ストリーミング多重化 HTTP)",
    opt_tunnel_xhttpc: "XHTTPC (XHTTP Cleartext)",
    opt_tunnel_dns: "DNS Tunnel (SSH-over-DNS)",
    opt_tunnel_kcp: "KCP (SSH-over-KCP パケットロス防止)",
    opt_tunnel_udpc: "UDP Custom (カスタム難読化 UDP トンネル)",
    opt_alpn_h3_h2: "h3,h2 (H3 優先 / 自動フォールバック)",
    opt_alpn_h2_h3: "h2,h3 (H2 優先 / 自動フォールバック)",
    opt_alpn_h3: "h3 (HTTP/3 のみ)",
    opt_alpn_h2: "h2 (HTTP/2 のみ)",
    opt_dns_txt: "TXT (推奨)",
    details_modal_title: "ℹ️ 詳細情報",
    btn_details_copy: "📋 コピー",
    btn_details_apply: "✓ 適用",
    btn_details_close: "閉じる",
    label_edit_noise_public_key: "Noise サーバー公開鍵 (任意、Curve25519 Hex/Base64):",

    label_edit_verify_ssh_fp: '🔑 SSH ホスト公開鍵フィンガープリントを検証',
    error_invalid_address: "無効なアドレス形式です (ホスト:ポート または ホスト:ポート範囲)",
    error_invalid_address_single_port: "無効なアドレス形式です (ホスト:ポート)。このプロトコルではポート範囲はサポートされていません。",
    hint_proxy_range: "UDP Custom ではポート範囲を指定できます（例: 1.1.1.1:1024-23000）。パケットごとに異なるポートへ送信し、単一ポートのレート制限を回避します。",
    label_edit_ssh_fp: 'SSH 公開鍵フィンガープリント (SHA256 / MD5):',
    btn_fetch_fp: '🔍 取得',
    btn_details: 'ℹ️ 詳細',
    ssh_details_title: 'ℹ️ SSH ホスト鍵の詳細情報',
    tls_details_title: 'ℹ️ TLS 証明書の詳細情報',
    toast_ssh_fp_success: '✓ SSH ホスト鍵を取得しました！',
    toast_cert_fp_success: '✓ TLS 証明書フィンガープリントを取得しました！',
    toast_missing_ssh_addr: '✕ SSH サーバーアドレスを入力してください',
    toast_missing_proxy_addr: '✕ プロキシアドレスまたは SSH アドレスを入力してください',
    toast_fetch_failed: '✕ 取得に失敗しました: {msg}',
    toast_details_copied: '✓ 詳細情報をクリップボードにコピーしました！',
    toast_fp_applied: '✓ フィンガープリントを適用し検証を有効化しました！',

    page_title: '🦊 Stun · Web コンソール',
    theme_toggle_title: 'テーマ切り替え',
    toast_vpn_connecting: 'VPNに接続中...',
    toast_vpn_disconnected: 'VPNを切断しました',
    toast_switched_node: '✓ ノード「{name}」に切り替えました',
    toast_deleted_node: '✓ ノード「{name}」を削除しました',
    toast_enter_pin: '✕ PINコードを入力してください',
    toast_export_failed: '✕ エクスポートに失敗しました。再試行してください',
    toast_logs_cleared: '✓ ログをクリアしました',
    toast_profile_updated: '✓ ノード「{name}」の設定を保存しました！',
    toast_profile_update_failed: '✕ ノード設定の保存に失敗しました。',
    error_udp_psk_required: "UDP Custom には PSK が必要です",
    error_udp_magic: "Magic は 4 UTF-8 バイトちょうどである必要があります（例：UDPC）",
    error_noise_public_key: "公開鍵は 64 文字の 16 進数または 32 バイト Base64 である必要があります",
    error_dns_noise_record_type: "Noise 暗号化では A/AAAA レコードを使用できません",
    error_xhttp_chunk_size: "チャンクサイズは 0、または 16〜900 KB である必要があります",
    error_xhttp_padding: "400-600、BELOW:MIN-MAX 形式、off、または空欄にしてください",
    error_xhttp_window_size: "送信ウィンドウは 0、または 1〜64 MiB にしてください",
    error_xhttp_max_conns: "最大セッション数は 0 または正の整数にしてください",
    error_xhttp_max_concurrent_poll_requests: "最大同時 Poll リクエスト数は 0（既定 8）、または 1〜32（1 = 直列）にしてください",
    error_ecmp_race_count: "ECMP TCP 競合ポート数は 0/1（無効）、または 2〜16 にしてください",
    label_edit_xhttp_padding: "フレームパディング (空 = 既定 400-600)：",
    label_edit_xhttp_window_size: "送信ウィンドウ MiB (0 = 既定 8、範囲 1-64)：",
    label_edit_xhttp_max_conns: "最大セッション数 (0 = 既定 2000)：",
    label_edit_xhttp_max_concurrent_poll_requests: "最大同時 Poll リクエスト数 (0 = 既定 8、範囲 1-32)：",
    label_edit_ecmp_race_count: "ECMP TCP 競合ポート数 (0 = 無効、範囲 2-16)：",
    note_edit_ecmp_race_count: "TCP トンネル接続時に複数の送信元ポートで同時競合し、最速の ECMP 経路を選択します。",
    note_edit_xhttp_padding: "例: 400-600, 23:120-200,400:400-600, off",
    xhttp_psk_required: "XHTTP v6 には常に 32 バイト PSK（64 文字の hex または 43 文字の Base64URL）が必要です",
    error_xhttp_psk_format: "有効な 32 バイト PSK（64 文字の hex または 43 文字のパディングなし Base64URL）を入力してください",
    error_invalid_host_only: "対向 IP を入力してください（ICMP にポートはありません。例: 1.1.1.1 または IPv6）",
    error_invalid_dns_servers: "DNS サーバーを 1 つ以上入力してください（カンマまたは改行区切り、udp/tcp/tls/dot/https:// 接頭辞可）",
    error_invalid_path: "パスは / で始める必要があります",
    error_invalid_number: "有効な整数を入力してください",
    error_invalid_mtu_probe: "MTU プロブは空、auto、on/true/1、または off/false/0 のみ可能です",
    error_invalid_masque_alpn: "Masque ALPN は auto、h3、h2 のみ可能です",
    warn_psk_short: "PSK が 16 文字未満のため、セキュリティが弱くなります",
    warn_xhttp_no_fingerprint: "xHTTP は証明書フィンガープリント未検証のため、MITM のリスクがあります",
    label_edit_padding_min_bytes: "最小填充バイト数 (0 = 既定 1420、負数で無効)：",
    label_edit_masque_alpn: "Masque ALPN（masque のみ）：",
    error_heartbeat_interval: "ハートビートは 0、または 5000〜300000 ms である必要があります",
    file_loaded_toast: '✓ ファイル「{name}」を読み込みました',
    btn_test_latency_all: '⚡ 一括速度測定',
    btn_ping: '⚡ 測定',
    toast_latency_tested: '✓ ノード「{name}」の遅延: {delay}',
    toast_all_latency_tested: '✓ 全ノードの速度測定が完了しました！',
    toast_latency_failed: '✕ 速度測定に失敗しました',
    tab_overview: '📊 概要',
    tab_profiles: '🚀 ノード管理',
    tab_conntrack: '🔍 接続追跡',
    tab_settings: '⚙️ 設定',
    tab_mcp: '🌐 MCP コンソール',
    tab_logs: '📜 リアルタイムログ',
    tab_crashes: '💥 クラッシュ履歴',
    crash_type_all: 'すべて',
    crash_type_jvm: 'JVM クラッシュ',
    crash_type_go: 'エンジン Panic',
    crash_count: '{count} / {total}',
    crash_empty: '✅ クラッシュ履歴なし',
    crash_none_filtered: '🔍 この種別の記録がありません',
    crash_loading: '⏳ クラッシュ履歴を読み込んでいます…',
    crash_load_failed: 'クラッシュ履歴の読み込みに失敗しました：{error}',
    crash_show_detail: '▾ スタックトレースを展開',
    crash_hide_detail: '▴ スタックトレースを折りたたむ',
    crash_copied: 'クラッシュレポート全体をコピーしました',
    crash_deleted: '記録を削除しました',
    crash_delete_failed: '削除に失敗しました：{error}',
    crash_delete_confirm: 'このクラッシュ記録を削除しますか？',
    crash_cleared: '{count} 件のクラッシュ記録を削除しました',
    crash_clear_failed: '全削除に失敗しました：{error}',
    crash_clear_confirm: '全 {count} 件のクラッシュ記録を削除しますか？元に戻せません。',
    crash_already_empty: 'クラッシュ履歴は既に空です',
    stat_selected: '🎯 選択中ノード',
    stat_speed: '⚡ リアルタイム速度',
    stat_total: 'Σ 総通信量',
    stat_filter: '🔀 分割トンネル状態',
    quality_title: '📶 接続品質',
    quality_current: '現在の RTT',
    quality_average: '平均 RTT',
    quality_jitter: 'ジッター',
    quality_loss: 'パケット損失',
    quality_min: '最小 RTT',
    quality_max: '最大 RTT',
    quality_p95: 'P95 RTT',
    quality_samples: 'サンプル',
    server_banner_title: '🖥️ サーバー Banner',
    server_banner_version_label: 'SSH サーバー識別子',
    stat_active_conns: 'アクティブ接続',
    stat_total_conns: '累計接続数',
    stat_route_hit_rate: 'ルートキャッシュ率',
    conntrack_title: 'リアルタイムアクティブ接続',
    domain_ranking_title: 'リアルタイムドメインランキング',
    search_conns_placeholder: '接続先、ドメイン、ポートを検索...',
    no_active_conns: '現在アクティブな接続はありません',
    no_domain_activity: 'ドメインアクティビティデータはありません',
    pagination_info: 'ページ {page} / {totalPages} (全 {total} 件)',
    btn_page_first: '⏮ 最初',
    btn_page_prev: '◀ 前へ',
    btn_page_next: '次へ ▶',
    btn_page_last: '最後 ⏭',
    btn_refresh: '更新',
    th_target: '接続先アドレス',
    conntrack_domain_note: "ホスト名はアプリの要求または通信のスニッフィングから取得される場合があります。現在のデータでは出所を検証できません。",
    conntrack_geo_note: "GeoSite / GeoIP は設定済みルーティングタグの実際の一致のみ表示します。IP 位置は City データベースによる推定です。",
    conntrack_geo_site: 'GeoSite',
    conntrack_geo_ip: 'GeoIP',
    conntrack_geo_approx: '推定位置',
    conntrack_geo_unavailable: 'IP 位置情報を利用できません',
    conntrack_geo_asn: 'ASN',
    conntrack_geo_asn_pending: 'ASN データベースを利用できません。',
    conntrack_geo_asn_source: 'ASN データ：DB-IP Lite · CC BY 4.0',
    conntrack_load_failed: "接続情報を読み込めませんでした。しばらくしてから再試行してください。",
    app_inventory_consent_required: "先に Stun のアプリ別ルーティング画面でアプリ一覧の説明を確認し、同意してください。",
    th_proxy: '送信プロキシ',
    th_traffic: '通信量 (↑ / ↓)',
    th_duration: '接続時間',
    stat_unselected: '未選択',
    stat_not_configured: '未設定',
    quick_profiles: '🚀 クイックノード',
    btn_manage_all: 'すべて管理',
    btn_export_backup: '📦 暗号化バックアップ出力',
    btn_add_profile: '➕ ノード追加 / インポート',
    profiles_title: '🚀 保存済みノード',
    no_profiles: 'ノードがありません。「ノード追加」をクリックしてください。',
    btn_select_this: 'このノードを使用',
    badge_selected: '✓ 選択中',
    btn_edit_profile: '✏️ 編集',
    btn_delete: '削除',
    confirm_delete: 'ノード「{name}」を削除してもよろしいですか？',
    modal_add_title: '➕ ノード追加 / インポート',
    file_drop_title: 'クリックして選択またはファイルをドロップ',
    file_drop_desc: '.json, .txt, .bak または暗号化バックアップに対応',
    or_paste_text: 'またはテキストを直接貼り付け',
    import_placeholder: 'スマホの暗号化共有コード、バックアップ、またはJSON設定を貼り付け...',
    import_pin_label: '🔒 復号PINコード：',
    import_pin_placeholder: '暗号化データの場合はPINを入力（平文は空欄可）',
    pin_detected_badge: '✓ 暗号化データを検出',
    btn_cancel: 'キャンセル',
    btn_import_now: 'インポート',
    import_success: '✓ {count} 個のノードをインポートしました！',
    import_failed: '✕ インポートに失敗しました。PINまたは内容を確認してください。',
    import_empty_error: '✕ インポート内容を貼り付けまたは読み込んでください',
    modal_export_title: '📦 暗号化バックアップのエクスポート',
    export_pin_label: '保護PIN（英数字・4文字以上）を設定：',
    export_pin_placeholder: 'PINを入力（英数字4文字以上）',
    btn_gen_pin: '🎲 ランダムPIN',
    export_result_label: '暗号化バックアップ（Base64）：',
    btn_export_cancel: '閉じる',
    btn_export_exec: 'バックアップを生成',
    btn_export_copy: '📋 コピー',
    export_success: '✓ 暗号化バックアップを生成しました！PIN: {pin}',
    export_copied: '✓ クリップボードにコピーしました！',
    modal_edit_title: '✏️ ノード設定の編集',
    label_edit_name: 'ノード名：',
    label_edit_note: "備考：",
    label_edit_favorite: "⭐ このノードをお気に入りに追加",
    edit_note_placeholder: "任意、この端末にのみ表示",
    badge_from_subscription: "📡 サブスク",
    filter_tab_all: "すべて ({count})",
    filter_tab_favorites: "お気に入り ({count})",
    filter_tab_recent: "最近 ({count})",
    filter_empty: "この条件に一致するノードはありません",
    fav_add: "お気に入り",
    fav_remove: "解除",
    label_edit_ssh_addr: 'SSH サーバーアドレス：',
    label_edit_auth_type: 'SSH 認証方式：',
    opt_auth_password: 'パスワード認証 (Password)',
    opt_auth_key: '公開鍵認証 (Private Key)',
    label_edit_user: 'SSH ユーザー名：',
    label_edit_pass: 'SSH パスワード：',
    label_edit_key_pass: '秘密鍵パスフレーズ：',
    label_edit_private_key: '秘密鍵 (OpenSSH / RSA / Ed25519)：',
    label_edit_tunnel_type: '通信プロトコル (Tunnel Type)：',
    label_edit_proxy_addr: 'プロキシアドレス (Proxy Addr)：',
    label_edit_proxy_icmp: 'ICMP 接続先 IP（ポート不要）：',
    label_edit_custom_host: '偽装ドメイン (Custom Host)：',
    label_edit_server_name: 'SNI ドメイン (Server Name)：',
    label_edit_custom_path: 'カスタムパス (Custom Path)：',
    label_edit_alpn: 'ALPN 協商 (ALPN)：',
    label_edit_http_payload: 'HTTP Payload (リクエストヘッダー)：',
    label_edit_disable_status_check: 'HTTP 200 応答チェックを無効化',
    label_edit_verify_cert: '🔒 サーバー証明書 SHA-256 フィンガープリント検証',
    label_edit_cert_fp: '証明書 SHA-256 フィンガープリント：',
    label_edit_proxy_auth: '🔑 プロキシ認証を有効化 (Proxy Auth)',
    label_edit_auth_token: 'Proxy Auth Token：',
    label_edit_auth_user: 'Proxy ユーザー名：',
    label_edit_auth_pass: 'Proxy パスワード：',
    label_edit_dns_servers: 'DNS サーバー (カンマ区切り)：',
    label_edit_dns_domain: 'DNS ドメイン (Tunnel Domain)：',
    label_edit_dns_type: 'DNS レコードタイプ：',
    label_edit_dns_psk: 'DNS トンネル PSK：',
    label_edit_dns_marker: 'トンネルマーカー：',
    error_field_required: 'この項目は必須です',
    error_invalid_server_name: 'SNI に空白は使えません',
    error_invalid_fingerprint: '無効な SHA-256 フィンガープリント（16 進 64 桁、コロン可）',
    error_invalid_marker: 'マーカーに空白は使えません（最大 32 文字）',
    error_icmp_psk: 'ICMP PSK は必須です（SSH パスワードでの代替も可）',
    error_icmp_magic: 'マジックは 16 進 8 桁または 0x 接頭辞で入力',
    error_kcp_password: 'KCP パスワードは必須です',
    label_edit_kcp_pass: 'KCP パスワード：',
    label_edit_kcp_crypt: 'KCP 暗号化方式：',
    label_edit_kcp_data_shards: 'Data Shards (データ分割)：',
    label_edit_kcp_parity_shards: 'Parity Shards (パリティ分割)：',
    label_edit_kcp_nodelay: 'KCP NoDelay 低遅延モードを有効化',
    label_kcp_mode: 'KCP モード (fast = デフォルト)：',
    label_edit_kcp_mode: 'KCP モード (fast = デフォルト)：',
    label_kcp_sndwnd: '送信ウィンドウ (0 = デフォルト 128)：',
    label_kcp_rcvwnd: '受信ウィンドウ (0 = デフォルト 512)：',
    label_kcp_mtu: 'MTU (0 = デフォルト 1350)：',
    label_kcp_nocomp: 'Snappy 圧縮：',
    label_kcp_smuxver: 'SMUX バージョン (0 = デフォルト 2)：',
    label_kcp_keepalive: 'KeepAlive 秒 (0 = デフォルト 10)：',
    opt_kcp_mode_fast: 'Fast (デフォルト)',
    opt_kcp_mode_normal: 'Normal',
    opt_kcp_mode_fast2: 'Fast2',
    opt_kcp_mode_fast3: 'Fast3',
    opt_kcp_nocomp_off: '圧縮オン',
    opt_kcp_nocomp_on: '圧縮オフ',
    label_edit_udp_custom_psk: 'UDP Custom PSK：',
    label_edit_udp_custom_magic: 'Magic ヘッダー（UTF-8 で正確に4バイト）：',
    label_edit_dns_edns0: 'EDNS0（1232バイト応答、サーバー側と一致が必要）',
    label_edit_udp_custom_sockets: 'UDPソケット数 (0 = デフォルト 1)：',
    label_edit_udp_custom_paths: 'リモート UDP パス数 (0 = デフォルト 32)：',
    label_edit_udp_custom_send_window: '送信ウィンドウ (0 = デフォルト 256)：',
    label_edit_xhttp_chunk: 'チャンクサイズ KB (0 = デフォルト 256、範囲 16-900)：',
    label_edit_xhttp_stream_mode: 'XHTTP ストリームモード：',
    label_edit_bind_interface: 'インターフェースバインド（例：wlan0、空 = デフォルト）：',
    label_edit_outbound_network: '出力ネットワーク（厳格固定）：',
    note_edit_outbound_network: '自動はシステムの既定ネットワークに追従します。特定オプションを選択するとフォールバックなしで厳格に固定します。',
    outbound_net_auto: '自動（システムの既定ネットワークに追従）',
    outbound_net_cellular: 'モバイルデータ通信',
    outbound_net_wifi: 'Wi-Fi',
    outbound_net_ethernet: '有線イーサネット',
    outbound_net_usb: 'USB ネットワーク',
    outbound_net_unsupported: 'このデバイスでは非対応',
    webdav_title: '☁️ WebDAV クラウドバックアップ',
opt_tunnel_raw: 'RAW (直接 TCP、TLS 切替可)',
opt_tunnel_websocket: 'WebSocket (TLS 切替可)',
opt_tunnel_webtransport: 'WebTransport',
label_tunnel_tls: '🔒 TLS 暗号化',
    label_webdav_url: 'WebDAV URL（バックアップは Stun フォルダに保存）：',
    label_webdav_user: 'アカウント：',
    label_webdav_pass: 'パスワード / アプリパスワード：',
    label_webdav_pin: 'バックアップ PIN（英数字4文字以上）：',
    label_webdav_auto: '毎日自動バックアップ：',
    label_webdav_last: '前回のバックアップ：',
    label_webdav_last_sync: '前回の同期：',
    label_webdav_interval: '自動バックアップ間隔 (時間)：',
    label_webdav_sync_mode: '同期モード：',
    label_webdav_prefix: 'バックアップ接頭辞（任意）：',
    helper_webdav_prefix: 'ht2 → 保存先が ht2_20261006-173300；既存のバックアップは残りますが、接頭辞を戻すまで一覧に表示されません',
    label_webdav_sections: '同期対象：',
    webdav_section_profiles: 'ノードデータ',
    webdav_section_settings: '全体設定',
    webdav_section_subscription: '購読リスト',
    webdav_section_subscription_usage: '購読の通信量',
    webdav_section_locked: '（常時）',
    opt_webdav_auto_off: 'オフ',
    opt_webdav_auto_on: 'オン',
    opt_webdav_sync_upload: 'アップロードのみ',
    opt_webdav_sync_download: 'ダウンロードのみ',
    opt_webdav_sync_both: '双方向',
    btn_webdav_backup: '☁️ 今すぐバックアップ',
    btn_webdav_sync: '☁️ 今すぐ同期',
    btn_webdav_save: '💾 設定を保存',
    btn_webdav_restore: '📥 クラウドから復元',
    webdav_saved: '✓ WebDAV 設定を保存しました',
    webdav_sync_ok: '✓ 同期完了（{detail}）',
    webdav_sync_pulled: '{count} 件を取得',
    webdav_sync_uptodate: '最新です',
    webdav_sync_failed: '✕ 同期に失敗しました',
    webdav_backup_ok: '✓ WebDAV バックアップ完了（{count} ノード；{sections}）',
    webdav_backup_ok_plain: '✓ WebDAV バックアップ完了（{count} ノード）',
    webdav_pin_too_short: 'バックアップ PIN は 4 文字以上必要です',
    webdav_restore_ok: '✓ WebDAV から {count} ノードを復元しました',
    webdav_restore_ok_full: '✓ WebDAV から {count} ノードと {sections} を復元しました',
    webdav_picker_title: '📥 復元するバックアップを選択',
    webdav_no_backups: 'サーバー上にバックアップがありません',
    webdav_restore_confirm: 'クラウドからノード（ID でマージ）と全局設定（バックアップ PIN を除く）を復元します。続行しますか？',
    opt_tunnel_icmp: 'ICMP Custom (SSH-over-ICMP)',
    label_icmp_psk: 'PSK（事前共有キー）：',
    label_icmp_magic: 'Magic（8桁の16進数、空 = デフォルト）：',
    ph_icmp_custom_magic: '空 = デフォルト（8桁16進 または 0x）',
    label_icmp_family: 'IP ファミリー：',
    label_icmp_mtu: 'MTU モード：',
    label_icmp_max_payload: '最大ペイロード (0 = デフォルト)：',
    label_icmp_pace: '送信間隔 ms (0 = デフォルト)：',
    label_icmp_id_range: 'Echo ID プール (例: 1000-1999)：',
    opt_icmp_family_auto: '自動',
    opt_icmp_family_v4: 'IPv4',
    opt_icmp_family_v6: 'IPv6',
    opt_icmp_mtu_probe: 'Probe（探索）',
    opt_icmp_mtu_auto: 'Auto',
    opt_icmp_mtu_fixed: 'Fixed（固定）',
    webdav_failed_generic: '✕ WebDAV 操作に失敗しました',
    opt_stream_auto: '自動（ストリーミング＋ポーリングフォールバック）',
    opt_stream_stream: 'Stream（ストリーミング強制）',
    opt_stream_poll: 'Poll（ポーリング強制）',
    label_edit_heartbeat_interval: 'ハートビート間隔 ms (0 = デフォルト 25000)：',
    label_edit_dns_override: '🌐 このノード専用の DNS & 直接ルーティングを有効化',
    label_edit_remote_dns: '専用リモート DNS：',
    label_edit_local_dns: '専用ローカル DNS：',
    label_edit_udpgw_version: '専用 UDPGW エンジン：',
    label_edit_udpgw_addr: '専用 UDPGW アドレス：',
    label_edit_geosite_direct: 'GeoSite 直接タグ：',
    label_edit_geoip_direct: 'GeoIP 直接 IP タグ：',
    label_edit_app_override: '🔀 このノード専用のアプリ分割トンネルを有効化',
    node_mode_disallow: '🚫 <b>バイパスモード</b> (選択アプリをバイパス)',
    node_mode_allow: '🚀 <b>プロキシモード</b> (選択アプリのみプロキシ)',
    btn_save_node_edit: '💾 ノード設定を保存',
    filter_title: '🔀 全体アプリ分割トンネル',
    btn_save_filter: '💾 アプリ設定のみ保存',
    mode_disallow: '🚫 <b>バイパスモード</b> (選択アプリをバイパス)',
    mode_allow: '🚀 <b>プロキシモード</b> (選択アプリのみプロキシ)',
    search_placeholder: 'アプリ名またはパッケージ名を検索...',
    btn_select_all: '全選択 / 全解除',
    loading_apps: 'アプリ一覧を読み込み中...',
    no_apps: 'アプリが見つかりません',
    filter_save_success: '✓ 分割トンネル設定を保存しました！',
    filter_save_failed: '✕ 保存に失敗しました。再試行してください。',
    filter_status_allow: 'プロキシモード ({count} 件)',
    filter_status_disallow: 'バイパスモード ({count} 件)',
    btn_save_all_settings: '💾 すべての設定を保存',
    settings_core_title: '🚀 動作モードとコアネットワーク',
    label_service_mode: '動作モード (Service Mode)：',
    opt_mode_vpn: 'VPNモード (標準)',
    opt_mode_tproxy: '透明プロキシモード (TProxy)',
    label_log_level: 'ログレベル (Log Level)：',
    opt_log_debug: 'DEBUG (詳細デバッグ)',
    opt_log_info: 'INFO (通常 - 推奨)',
    opt_log_warn: 'WARN (警告のみ)',
    opt_log_error: 'ERROR (エラーのみ)',
    label_remote_dns: 'リモート DNS：',
    label_local_dns: 'ローカル直接 DNS：',
    settings_udpgw_title: '📡 UDP ゲートウェイ設定 (UDPGW)',
    label_udpgw_version: 'UDPGW エンジン：',
    opt_udpgw_tun2proxy: 'tun2proxy (高性能 Rust エンジン - デフォルト)',
    opt_udpgw_badvpn: 'badvpn (従来互換モード)',
    label_udpgw_addr: 'UDPGW アドレス：',
    label_udpgw_max_sessions: 'UDP セッション上限：',
    helper_udpgw_max_sessions: '0 = 既定値 1024',
    label_udpgw_idle_timeout: 'UDP アイドルタイムアウト（秒）：',
    helper_udpgw_idle_timeout: '0 = 既定値 60 秒',
    settings_geodata_title: '🌐 地理データと直接ルーティング',
    btn_update_geodata: '🔄 Geoルールを今すぐ更新',
    label_geosite_direct: 'GeoSite 直接ドメインタグ：',
    label_geoip_direct: 'GeoIP 直接 IP タグ：',
    label_geosite_url: 'GeoSite データベースURL：',
    label_geoip_url: 'GeoIP データベースURL：',
    label_update_interval: '自動更新間隔 (秒)：',
    label_last_update: '最終更新日時：',
    never_updated: '未更新',
    geodata_updating: 'Geoルールを更新中...',
    geodata_update_success: '✓ Geoルールを更新しました！',
    geodata_update_failed: '✕ Geoルールの更新に失敗しました',
    settings_system_title: '🔔 システムと通知',
    label_show_speed: 'システム通知にリアルタイム速度を表示',
    settings_title: '🛡️ Webコンソール認証とToken設定',
    auth_mode_0_title: '<b>🎲 起動毎にランダム生成 (Random on Start)</b>',
    auth_mode_0_desc: '最高レベルのセキュリティ。起動毎に新しい8桁Tokenを生成します。',
    auth_mode_1_title: '<b>🔒 固定Token / 永続保持 (Fixed Once / Permanent)</b>',
    auth_mode_1_desc: '一度生成したTokenを永続保存します。ブックマークやホーム画面追加に最適です。',
    auth_mode_2_title: '<b>✏️ カスタムTokenパスワード (Custom Token)</b>',
    auth_mode_2_desc: '任意のアクセスパスワードを設定できます（例: 123456, foxvpn）。',
    auth_mode_3_title: '<b>🌐 認証無効 (Token不要 LAN直接接続)</b>',
    auth_mode_3_desc: '同一Wi-Fi LAN内の端末からTokenなしで直接アクセスできます。',
    custom_token_label: 'カスタムアクセスToken：',
    custom_token_placeholder: 'パスワードを入力（例: 123456）',
    current_url_label: '🔗 現在のアクセスURL',
    btn_copy_url: '📋 URLをコピー',
    url_copied: '✓ URLをクリップボードにコピーしました！',
    settings_save_success: '✓ すべての設定を保存しました！',
    settings_group_save_success: '✓ この設定グループを保存しました。',
    btn_save_group: 'このグループを保存',
    socks5_auth_pair_required: 'SOCKS5 のユーザー名とパスワードを両方入力するか、両方空欄にしてください。',
    settings_save_failed: '✕ 設定の保存に失敗しました。',
    btn_autoscroll_on: '⬇ 自動スクロール: ON',
    btn_autoscroll_off: '⬇ 自動スクロール: OFF',
    btn_copy_logs: '📋 ログをコピー',
    btn_clear_logs: '🗑 クリア',
    logs_copied: '✓ ログをクリップボードにコピーしました！',
    vpn_connected: '✓ 接続中 (タップで切断)',
    vpn_disconnected: '未接続 (タップで接続)',
    vpn_connecting: '⚡ 接続中...',
    lines_unit: ' 行',
    toast_read_file_failed: '✕ ファイルの読み込みに失敗しました',
    badge_encrypted_detected: '🔒 暗号化データを検出（PINが必要）',
    badge_plain_detected: '✓ 平文設定を読み込みました（{count} 個のノード）',
    err_empty_content: '✕ インポート内容を入力してください',
    err_pin_required: '✕ 暗号化データを検出しました。PINを入力してください',
    err_invalid_pin: '✕ PINコードが正しくないか復号に失敗しました',
    err_invalid_format: '✕ 有効なノード設定フォーマットを認識できませんでした',

    // MCP 設定とダッシュボード
    settings_mcp_title: '🤖 Model Context Protocol (MCP) AI エージェントサーバー',
    label_mcp_enable: 'MCP AI エージェントサーバーを有効化',
    desc_mcp_enable: 'Claude Desktop、Cursor、Gemini などの AI エージェントが MCP プロトコルまたは Gemini Function Calling でデバイスをリモート制御できます',
    label_mcp_port: 'MCP 統合サービスポート (HTTP/HTTPS 共用)：',
    label_mcp_auth_mode: 'MCP アクセス認証モード：',
    opt_mcp_auth_none: '🟢 認証なし (LAN 直接アクセス)',
    opt_mcp_auth_apikey: '🔑 API Key (Bearer Token)',
    opt_mcp_auth_basic: '👤 HTTP Basic (ユーザー名 & パスワード)',
    opt_mcp_auth_oauth: '🛡️ OAuth 2.0 (Token / Code 認可)',
    label_mcp_secret: 'MCP アクセスキー / シークレット：',
    mcp_secret_placeholder: '空欄でパスワードなし・デフォルトキー使用',
    label_mcp_api_key: "API Key / Bearer Token：",
    label_mcp_basic_user: "HTTP Basic ユーザー名：",
    label_mcp_basic_pass: "HTTP Basic パスワード：",
    label_mcp_oauth_client_id: "OAuth Client ID：",
    label_mcp_oauth_client_secret: "OAuth Client Secret：",
    mcp_api_key_placeholder: "API Key を入力",
    mcp_basic_user_placeholder: "admin",
    mcp_basic_pass_placeholder: "HTTP Basic パスワードを入力",
    mcp_oauth_client_id_placeholder: "stun-client",
    mcp_oauth_client_secret_placeholder: "OAuth Client Secret を入力",

    show_password: "パスワードを表示",
    hide_password: "パスワードを非表示",
        socks5_auth_reveal_failed: "SOCKS5 パスワードを表示できません。認証状態を確認して再試行してください。",

    // 自動復旧とバックグラウンド（Keep-alive & background）
    settings_keepalive_title: '🔋 自動復旧とバックグラウンド',
    label_ka_foreground: 'リモートコントロール常駐',
    desc_ka_foreground: 'フォアグラウンドサービスでプロセスをフォアグラウンド優先度に固定します。アプリ画面を閉じても Web コンソール・Bluetooth・LAN のリモートコントロールに接続できます（通知は常駐します）。',
    label_ka_magisk: 'Magisk service.d による自動復旧',
    desc_ka_magisk: '/data/adb/service.d に自動復旧スクリプトを書き込み、起動時に Stun を自動で立ち上げます。プロセスが終了しても再起動するため、コンソールにいつでもアクセスできます。root 権限が必要です。',
    label_ka_shizuku: 'Shizuku による自動復旧（root 不要）',
    desc_ka_shizuku: '15 分ごとに確認し、プロセスが回収された場合はコンソールを再起動します。Shizuku 経由でバッテリー除外を毎回再適用するため、Doze に扼止されません。Shizuku の起動が必要です。',
    label_ka_boot_autostart: '起動時に Web コンソールをバックグラウンドで開始',
    desc_ka_boot_autostart: '端末の起動とユーザーのロック解除後、Web コンソールサービスのバックグラウンドでの復元を試みます。Stun TV のアプリ画面は開きません。端末の自動起動制限により失敗する場合があります。',
    ka_boot_autostart_active: '● 有効：次回起動時に Web コンソールをバックグラウンドで開始します',
    ka_boot_autostart_pending: '● 有効：Web コンソールを一度起動すると有効になります',
    ka_boot_autostart_off: '○ 無効',
    label_ka_proxy_boot_autostart: "起動時にプロキシサービスを自動起動",
    desc_ka_proxy_boot_autostart: "起動してユーザーのロック解除後、前回選択したノードと現在のサービスモードでプロキシを起動します。VPN は事前の許可、TProxy は有効な root 権限が必要です。アプリ画面は開きません。",
    ka_proxy_boot_autostart_on: "● 有効：次回起動時にプロキシサービスの起動を試みます",
    ka_proxy_boot_autostart_off: "○ 無効",
    ka_proxy_boot_result_never: "起動時の自動起動は未試行です",
    ka_proxy_boot_result_waiting_for_boot: "次回起動を待っています",
    ka_proxy_boot_result_waiting_for_unlock: "ユーザーのロック解除待ちです",
    ka_proxy_boot_result_no_node_selected: "ノードが選択されていません",
    ka_proxy_boot_result_vpn_consent_required: "VPN の許可がありません。端末で再許可してください",
    ka_proxy_boot_result_unsupported_mode: "選択中のプロキシモードは自動起動に対応していません",
    ka_proxy_boot_result_requested: "起動要求を送信しました。サービスの開始を待っています",
    ka_proxy_boot_result_start_rejected: "システムに起動を拒否されました。バックグラウンド起動制限を確認してください",
    ka_proxy_boot_result_foreground_failed: "フォアグラウンドサービスを開始できませんでした。Android のシステムログを確認してください",
    ka_proxy_boot_result_foreground_started: "フォアグラウンドサービスが起動しました。トンネル接続を確認してください",
    ka_proxy_boot_result_root_unavailable: "Root 権限がないため TProxy を起動できません",
    ka_enabled: '自動復旧を有効にしました',
    ka_disabled: '自動復旧を無効にしました',
    ka_fail_generic: '操作に失敗しました。デバイスの状態は変更されていません',
    ka_fail_no_root: 'root 権限がないため service.d に書き込めません',
    ka_fail_script_write_failed: 'スクリプトの書き込みに失敗しました（SELinux または root ポリシーにブロックされた可能性があります）',
    ka_fail_shizuku_not_running: 'Shizuku が起動していません。先に Shizuku を起動してください',
    ka_fail_shizuku_no_permission: 'Shizuku の権限が許可されていません。デバイスで Stun を開いて権限を許可してください',
    ka_foreground_active: '● 保活実行中、リモートコントロールは接続可能です',
    ka_foreground_off: '○ 無効（アプリ終了でリモートコントロールはプロセスとともに失われます）',
    ka_magisk_active: '● スクリプトは導入済み。起動時に自動で立ち上がります',
    ka_magisk_off: '○ 無効',
    ka_magisk_script_lost: '⚠ スイッチはオンですがスクリプトが存在しません（ファクトリーリセットや /data/adb の復元で消えます）。オフにしてからオンにして再インストールしてください',
    ka_no_root: '○ root 権限がないため有効にできません',
    ka_shizuku_active: '● 自動復旧は有効です',
    ka_shizuku_ready: 'Shizuku は利用可能です',
    ka_shizuku_no_perm: 'Shizuku の権限が許可されていません',
    ka_shizuku_stopped: 'Shizuku が起動していません',
    subscription_title: '📡 購読管理',
    subscription_url_placeholder: 'https://example.com/sub または購読リンク',
    btn_sub_sync: '🔄 今すぐ同期',
    label_sub_last_sync: '前回の同期：',
    sub_never_synced: '未同期',
    subscription_syncing: '同期中...',
    subscription_sync_success: '✓ 購読を同期しました、{count} ノードをインポート',
    subscription_sync_error: '✕ 購読の同期に失敗しました：{msg}',
    subscription_url_empty: '✕ 購読リンクを入力してください',
    subscription_pin_hint: 'PIN（任意、暗号化された購読用）',
    subscription_pin_short: 'PIN',
    subscription_pin_required: '✕ この購読はPINで暗号化されています。PINを入力してください',
    subscription_pin_invalid: '✕ PINが違うか、復号に失敗しました',
    subscription_add: '➕ 購読を追加',
    subscription_sync_partial: '✓ {ok}/{total} 件の購読を同期、{count} ノードをインポート',

    socks5_auth_title: "🔐 ローカル SOCKS5 認証",
    socks5_auth_desc: "デバイスのローカル SOCKS5 プロキシを保護します。認証情報は初回起動時にランダム生成され、トンネルエンジンと出口プローブで自動的に使用されます。両方を空にして保存すると認証が無効になります。***** は既存パスワードを保持することを示します。",
    socks5_auth_user_label: "ユーザー名：",
    socks5_auth_pass_label: "パスワード：",
    socks5_auth_user_placeholder: "ユーザー名（両方を空にして保存すると認証を無効化）",
    socks5_auth_pass_placeholder: "***** = 既存の値を保持",
    btn_socks5_auth_regen: "🎲 認証情報を再生成",
    edit_dns_psk_placeholder: "空欄で匿名接続；サーバー側と一致させてください",
    edit_dns_marker_placeholder: "空欄でデフォルト；両端で一致させてください",
    opt_udp_mtu_auto: "Auto（デフォルト）",
    opt_udp_mtu_on: "On（強制有効）",
    opt_udp_mtu_off: "Off（無効、MaxPkt 固定）",
    opt_log_all: "ALL（すべてのログ）",
  },
  'de': {
active_route_direct: "Direkt", active_route_proxy: "Proxy", active_route_direct_title: "Direkte Verbindung", active_route_proxy_title: "Über Proxy geleitete Verbindung",
    edit_sec_1_title: "🖥️ Grundverbindung & SSH-Authentifizierung",
    edit_profile_icon_label: "Knotensymbol",
    edit_profile_icon_emoji_placeholder: "Emoji eingeben",
    edit_profile_icon_choose_image: "Bild auswählen",
    edit_profile_icon_default: "Standard wiederherstellen",
    edit_profile_icon_uploading: "Symbol wird komprimiert und hochgeladen…",
    edit_profile_icon_upload_failed: "Symbol konnte nicht hochgeladen werden",
    edit_profile_icon_invalid_emoji: "Gültiges Emoji eingeben (maximal 16 Codepoints).",
    edit_profile_icon_image_too_large: "Bild ist zu groß oder wird nicht unterstützt.",
    edit_profile_background_label: "Kartenhintergrund des Knotens",
    edit_profile_background_default: "Design",
    edit_profile_background_solid: "Einfarbig",
    edit_profile_background_gradient: "Verlauf",
    edit_profile_background_image: "Bild",
    edit_profile_background_choose: "Hintergrundbild auswählen",
    edit_profile_background_reset: "Designstandard wiederherstellen",
    edit_profile_background_start: "Startfarbe",
    edit_profile_background_end: "Endfarbe",
    edit_profile_background_angle: "Verlaufsrichtung",
    edit_profile_background_focus_x: "Horizontaler Fokus",
    edit_profile_background_focus_y: "Vertikaler Fokus",
    edit_profile_background_uploading: "Hintergrund wird komprimiert und hochgeladen…",
    edit_profile_background_upload_failed: "Hintergrund-Upload fehlgeschlagen",
    edit_sec_2_title: "🚀 Transportprotokoll & Parameter",
    edit_sec_3_title: "🛡️ Sicherheit & Fingerabdruckprüfung",
    edit_sec_4_title: "🌐 Routing- & App-Filter-Überschreibungen",
    edit_name_placeholder: "z.B. Tokio Highspeed-Knoten",
    edit_ssh_addr_placeholder: "IP:Port oder Domain:Port",
    edit_user_placeholder: "z.B. root",
    secret_saved_hint: "Gespeichert · leer lassen = unverändert",
    secret_empty_hint: "Nicht gesetzt",
    edit_key_pass_placeholder: "Leer lassen wenn unverschlüsselt",
    edit_proxy_addr_placeholder: "IP:Port oder Domain:Port",
    edit_custom_host_placeholder: "z.B. cloudflare.com",
    edit_server_name_placeholder: "TLS-Handshake SNI-Domain",
    edit_custom_path_placeholder: "/pfad/zum/stream",
    edit_udp_psk_placeholder: "Vorinstallierter Schlüssel (PSK)",
    edit_noise_pk_placeholder: "Base64 oder Hex Öffentlicher Schlüssel",
    edit_ssh_fp_placeholder: "SHA256:... oder MD5:...",
    edit_cert_fp_placeholder: "AA:BB:CC:DD...",
    edit_auth_token_placeholder: "z.B. Token_Secret_888",
    btn_fetch_ssh_fp_title: "SSH-Fingerabdruck abrufen und automatisch eintragen",
    btn_details_ssh_title: "Detaillierte SSH-Hostschlüssel-Informationen anzeigen",
    btn_fetch_cert_fp_title: "TLS-Zertifikatsfingerabdruck abrufen und eintragen",
    btn_details_cert_title: "Detaillierte TLS-Zertifikatsinformationen anzeigen",

    info_target_address: "Zieladresse",
    info_server_banner: "Server-Banner",
    info_public_key_type: "Öffentlicher Schlüsseltyp",
    info_handshake_latency: "Handshake-Latenz",
    info_sha256_fingerprint: "SHA-256-Fingerabdruck",
    info_md5_fingerprint: "MD5-Fingerabdruck",
    info_sha1_fingerprint: "SHA-1-Fingerabdruck",
    info_sni: "SNI-Domain",
    info_subject: "Betreff (Subject)",
    info_issuer: "Aussteller (Issuer)",
    info_sans: "Alternative Namen (SANs)",
    info_cert_validity: "Zertifikatsgültigkeit",
    info_cert_expired: "❌ Abgelaufen",
    info_days_remaining: "✓ {days} Tage verbleibend",
    info_signature_alg: "Signaturalgorithmus",
    info_public_key_alg: "Schlüsselalgorithmus",
    info_tls_version: "TLS-Version",
    info_alpn_negotiation: "ALPN-Aushandlung",
    info_duration_ms: "Dauer: {ms} ms",

    opt_tunnel_tls: "TLS (Standard-TLS-Verschlüsselungstunnel)",
    opt_tunnel_ws: "WS (WebSocket-Klartext)",
    opt_tunnel_wss: "WSS (WebSocket über TLS)",
    opt_tunnel_h2: "H2 (HTTP/2 über TLS)",
    opt_tunnel_h2c: "H2C (HTTP/2 Klartext)",
    opt_tunnel_http: "HTTP (HTTP-Proxy-Tunnel)",
    opt_tunnel_base: "BASE (Direkter TCP-Tunnel)",
    opt_tunnel_quic: "QUIC (QUIC-Datagramm)",
    opt_tunnel_grpc: "gRPC (gRPC über TLS)",
    opt_tunnel_grpcc: "gRPCC (gRPC Klartext)",
    opt_tunnel_h3: "H3 (HTTP/3 über QUIC)",
    opt_tunnel_wt: "WebTransport",
    opt_tunnel_masque: "MASQUE (HTTP/3 IP-Proxy)",
    opt_tunnel_xhttp: "XHTTP (Streaming-gemultiplextes HTTP)",
    opt_tunnel_xhttpc: "XHTTPC (XHTTP Klartext)",
    opt_tunnel_dns: "DNS Tunnel (SSH-über-DNS)",
    opt_tunnel_kcp: "KCP (SSH-über-KCP Paketverlustschutz)",
    opt_tunnel_udpc: "UDP Custom (Benutzerdefinierter verschleierter UDP-Tunnel)",
    opt_alpn_h3_h2: "h3,h2 (H3 bevorzugt / Automatischer Fallback)",
    opt_alpn_h2_h3: "h2,h3 (H2 bevorzugt / Automatischer Fallback)",
    opt_alpn_h3: "h3 (Nur HTTP/3)",
    opt_alpn_h2: "h2 (Nur HTTP/2)",
    opt_dns_txt: "TXT (Empfohlen)",
    details_modal_title: "ℹ️ Detaillierte Informationen",
    btn_details_copy: "📋 Kopieren",
    btn_details_apply: "✓ Anwenden",
    btn_details_close: "Schließen",
    label_edit_noise_public_key: "Noise-Server-Öffentlicher-Schlüssel (Optional, Curve25519 Hex/Base64):",

    label_edit_verify_ssh_fp: '🔑 SSH-Hostschlüssel-Fingerabdruck verifizieren',
    label_edit_ssh_fp: 'SSH-Fingerabdruck (SHA256 / MD5):',
    btn_fetch_fp: '🔍 Abrufen',
    btn_details: 'ℹ️ Details',
    ssh_details_title: 'ℹ️ SSH-Server-Hostschlüssel-Details',
    tls_details_title: 'ℹ️ TLS-Serverzertifikat-Details',
    toast_ssh_fp_success: '✓ SSH-Host-Fingerabdruck erfolgreich abgerufen!',
    toast_cert_fp_success: '✓ TLS-Zertifikat-Fingerabdruck erfolgreich abgerufen!',
    toast_missing_ssh_addr: '✕ Bitte geben Sie zuerst die SSH-Serveradresse an',
    toast_missing_proxy_addr: '✕ Bitte geben Sie zuerst die Proxy- oder SSH-Adresse an',
    toast_fetch_failed: '✕ Abruf fehlgeschlagen: {msg}',
    toast_details_copied: '✓ Details in die Zwischenablage kopiert!',
    toast_fp_applied: '✓ Fingerabdruck angewendet und Prüfung aktiviert!',

    page_title: '🦊 Stun · Web-Konsole',
    theme_toggle_title: 'Thema wechseln',
    toast_vpn_connecting: 'Verbindung zu VPN wird hergestellt...',
    toast_vpn_disconnected: 'VPN-Verbindung getrennt',
    toast_switched_node: '✓ Zu Knoten "{name}" gewechselt',
    toast_deleted_node: '✓ Knoten "{name}" gelöscht',
    toast_enter_pin: '✕ Bitte PIN-Code eingeben',
    toast_export_failed: '✕ Export fehlgeschlagen, bitte erneut versuchen',
    toast_logs_cleared: '✓ Protokolle gelöscht',
    toast_profile_updated: '✓ Knotenkonfiguration "{name}" gespeichert!',
    error_invalid_address: "Ungültiges Adressformat (Host:Port oder Host:Portbereich)",
    error_invalid_address_single_port: "Ungültiges Adressformat (Host:Port). Portbereich wird für dieses Protokoll nicht unterstützt.",
    hint_proxy_range: "UDP Custom unterstützt Portbereiche (z. B. 1.1.1.1:1024-23000). Jedes Paket wird an einen anderen Port gesendet, um Einzel-Port-Ratenbegrenzungen zu umgehen.",
    toast_profile_update_failed: '✕ Speichern des Knotens fehlgeschlagen.',
    error_udp_psk_required: "UDP Custom PSK ist erforderlich",
    error_udp_magic: "Magic muss genau 4 UTF-8-Bytes enthalten, z. B. UDPC",
    error_noise_public_key: "Der Public Key muss 64 Hex-Zeichen oder 32-Byte-Base64 sein",
    error_dns_noise_record_type: "Noise-Verschlüsselung kann keine A-/AAAA-Records nutzen",
    error_xhttp_chunk_size: "Chunk-Größe muss 0 oder zwischen 16 und 900 KB liegen",
    error_xhttp_padding: "400-600, BELOW:MIN-MAX-Bänder, off oder leer eingeben",
    error_xhttp_window_size: "Fenster muss 0 oder zwischen 1 und 64 MiB liegen",
    error_xhttp_max_conns: "Obergrenze muss 0 oder eine positive Zahl sein",
    error_xhttp_max_concurrent_poll_requests: "Gleichzeitige Poll-Anfragen müssen 0 (Standard 8) oder 1 bis 32 (1 = seriell) sein",
    error_ecmp_race_count: "ECMP-TCP-Race-Ports müssen 0/1 (aus) oder 2 bis 16 sein",
    label_edit_xhttp_padding: "Frame-Padding (leer = Standard 400-600):",
    label_edit_xhttp_window_size: "Sendefenster MiB (0 = Standard 8, Bereich 1-64):",
    label_edit_xhttp_max_conns: "Max. Sitzungen (0 = Standard 2000):",
    label_edit_xhttp_max_concurrent_poll_requests: "Max. gleichzeitige Poll-Anfragen (0 = Standard 8, Bereich 1-32):",
    label_edit_ecmp_race_count: "ECMP-TCP-Race-Ports (0 = aus, Bereich 2-16):",
    note_edit_ecmp_race_count: "Testet beim TCP-Verbindungsaufbau mehrere Quellports parallel für den schnellsten ECMP-Pfad.",
    note_edit_xhttp_padding: "z. B. 400-600, 23:120-200,400:400-600, off",
    xhttp_psk_required: "XHTTP v6 benötigt immer einen 32-Byte-PSK (64 Hex-Zeichen oder 43-stelliges Base64URL)",
    error_xhttp_psk_format: "Gültigen 32-Byte-PSK eingeben (64 Hex-Zeichen oder 43-stelliges Base64URL ohne Padding)",
    error_invalid_host_only: "Gegenüber-IP eingeben (ICMP hat keinen Port, z. B. 1.1.1.1 oder IPv6)",
    error_invalid_dns_servers: "Mindestens einen DNS-Server eingeben (durch Komma oder Zeilenumbruch getrennt; Präfixe udp/tcp/tls/dot/https:// erlaubt)",
    error_invalid_path: "Pfad muss mit / beginnen",
    error_invalid_number: "Gültige Ganzzahl eingeben",
    error_invalid_mtu_probe: "MTU-Erkennung muss leer, auto, on/true/1 oder off/false/0 sein",
    error_invalid_masque_alpn: "Masque-ALPN muss auto, h3 oder h2 sein",
    warn_psk_short: "PSK kürzer als 16 Zeichen - schwächere Sicherheit",
    warn_xhttp_no_fingerprint: "xHTTP hat keinen gepinnten Zertifikats-Fingerabdruck - MITM-Risiko",
    label_edit_padding_min_bytes: "Min. Füllbytes (0 = Standard 1420, negativ = aus):",
    label_edit_masque_alpn: "Masque-ALPN (nur masque):",
    error_heartbeat_interval: "Heartbeat muss 0 oder zwischen 5000 und 300000 ms liegen",
    file_loaded_toast: '✓ Datei "{name}" erfolgreich geladen',
    btn_test_latency_all: '⚡ Alle Latenzen testen',
    btn_ping: '⚡ Ping',
    toast_latency_tested: '✓ Knoten "{name}" Latenz: {delay}',
    toast_all_latency_tested: '✓ Alle Latenztests abgeschlossen!',
    toast_latency_failed: '✕ Latenztest fehlgeschlagen.',
    tab_overview: '📊 Übersicht',
    tab_profiles: '🚀 Knoten',
    tab_conntrack: '🔍 Verbindungen',
    tab_settings: '⚙️ Einstellungen',
    tab_mcp: '🌐 MCP-Konsole',
    tab_logs: '📜 Live-Protokolle',
    tab_crashes: '💥 Absturzverlauf',
    crash_type_all: 'Alle',
    crash_type_jvm: 'JVM-Absturz',
    crash_type_go: 'Engine-Panic',
    crash_count: '{count} / {total}',
    crash_empty: '✅ Keine Abstürze aufgezeichnet',
    crash_none_filtered: '🔍 Keine Einträge dieser Art',
    crash_loading: '⏳ Absturzverlauf wird geladen…',
    crash_load_failed: 'Absturzverlauf konnte nicht geladen werden: {error}',
    crash_show_detail: '▾ Vollständigen Stacktrace anzeigen',
    crash_hide_detail: '▴ Stacktrace ausblenden',
    crash_copied: 'Vollständiger Absturzbericht kopiert',
    crash_deleted: 'Eintrag gelöscht',
    crash_delete_failed: 'Löschen fehlgeschlagen: {error}',
    crash_delete_confirm: 'Diesen Absturzeintrag löschen?',
    crash_cleared: '{count} Absturzeinträge gelöscht',
    crash_clear_failed: 'Leeren fehlgeschlagen: {error}',
    crash_clear_confirm: 'Alle {count} Absturzeinträge löschen? Dies kann nicht rückgängig gemacht werden.',
    crash_already_empty: 'Der Absturzverlauf ist bereits leer',
    stat_selected: '🎯 Aktiver Knoten',
    stat_speed: '⚡ Live-Geschwindigkeit',
    stat_total: 'Σ Gesamtverkehr',
    stat_filter: '🔀 App-Routing',
    quality_title: '📶 Verbindungsqualität',
    quality_current: 'Aktuelle RTT',
    quality_average: 'Durchschnittliche RTT',
    quality_jitter: 'Jitter',
    quality_loss: 'Paketverlust',
    quality_min: 'Min. RTT',
    quality_max: 'Max. RTT',
    quality_p95: 'P95 RTT',
    quality_samples: 'Messwerte',
    server_banner_title: '🖥️ Server-Banner',
    server_banner_version_label: 'SSH-Server-Kennung',
    stat_active_conns: 'Aktive Verbindungen',
    stat_total_conns: 'Gesamtverbindungen',
    stat_route_hit_rate: 'Routing-Trefferrate',
    conntrack_title: 'Aktive Verbindungsüberwachung',
    domain_ranking_title: 'Top-Domain-Aktivität',
    search_conns_placeholder: 'Nach Ziel, Domain oder Port suchen...',
    no_active_conns: 'Derzeit keine aktiven Verbindungen',
    no_domain_activity: 'Keine Domain-Aktivitätsdaten',
    pagination_info: 'Seite {page} von {totalPages} (Gesamt {total})',
    btn_page_first: '⏮ Erste',
    btn_page_prev: '◀ Zurück',
    btn_page_next: 'Weiter ▶',
    btn_page_last: 'Letzte ⏭',
    btn_refresh: 'Aktualisieren',
    th_target: 'Zieladresse',
    conntrack_domain_note: "Ein Hostname kann aus der App-Anfrage oder durch Traffic-Sniffing stammen; die aktuellen Daten weisen keine überprüfbare Quelle aus.",
    conntrack_geo_note: "GeoSite / GeoIP zeigen nur tatsächliche Treffer der konfigurierten Routing-Tags. Die IP-Position ist eine Schätzung aus der City-Datenbank.",
    conntrack_geo_site: 'GeoSite',
    conntrack_geo_ip: 'GeoIP',
    conntrack_geo_approx: 'Geschätzt',
    conntrack_geo_unavailable: 'IP-Standort nicht verfügbar',
    conntrack_geo_asn: 'ASN',
    conntrack_geo_asn_pending: 'ASN-Datenbank ist noch nicht verfügbar.',
    conntrack_geo_asn_source: 'ASN-Daten: DB-IP Lite · CC BY 4.0',
    conntrack_load_failed: "Verbindungsdaten konnten nicht geladen werden. Bitte erneut versuchen.",
    app_inventory_consent_required: "Bitte lesen und akzeptieren Sie zuerst den Hinweis zur App-Liste in Stuns App-Routing-Bildschirm.",
    th_proxy: 'Ausgangs-Proxy',
    th_traffic: 'Verkehr (↑ / ↓)',
    th_duration: 'Dauer',
    stat_unselected: 'Keiner ausgewählt',
    stat_not_configured: 'Nicht konfiguriert',
    quick_profiles: '🚀 Schnellknoten',
    btn_manage_all: 'Alle verwalten',
    btn_export_backup: '📦 Verschlüsseltes Backup',
    btn_add_profile: '➕ Knoten hinzufügen',
    profiles_title: '🚀 Gespeicherte Knoten',
    no_profiles: 'Keine Knoten gefunden. Klicken Sie auf "Knoten hinzufügen".',
    btn_select_this: 'Knoten verwenden',
    badge_selected: '✓ Aktiv',
    btn_edit_profile: '✏️ Bearbeiten',
    btn_delete: 'Löschen',
    confirm_delete: 'Knoten "{name}" wirklich löschen?',
    modal_add_title: '➕ Knoten hinzufügen / importieren',
    file_drop_title: 'Klicken zum Auswählen oder Datei hierher ziehen',
    file_drop_desc: 'Unterstützt .json, .txt, .bak oder verschlüsselte Backups',
    or_paste_text: 'Oder Text direkt einfügen',
    import_placeholder: 'Verschlüsselten Freigabecode, Backup-Text oder JSON-Konfiguration einfügen...',
    import_pin_label: '🔒 Entschlüsselungs-PIN:',
    import_pin_placeholder: 'PIN bei verschlüsselten Daten eingeben',
    pin_detected_badge: '✓ Verschlüsselte Daten erkannt',
    btn_cancel: 'Abbrechen',
    btn_import_now: 'Importieren',
    import_success: '✓ {count} Knoten erfolgreich importiert!',
    import_failed: '✕ Import fehlgeschlagen. Bitte PIN oder Inhalt prüfen.',
    import_empty_error: '✕ Bitte Daten einfügen oder Datei laden.',
    modal_export_title: '📦 Verschlüsseltes Backup exportieren',
    export_pin_label: 'Verschlüsselungs-PIN festlegen (Buchstaben/Ziffern, min. 4):',
    export_pin_placeholder: 'PIN eingeben (Buchstaben/Ziffern, min. 4)',
    btn_gen_pin: '🎲 Zufällige PIN',
    export_result_label: 'Verschlüsselte Daten (Base64):',
    btn_export_cancel: 'Schließen',
    btn_export_exec: 'Backup erstellen',
    btn_export_copy: '📋 Kopieren',
    export_success: '✓ Backup erstellt! PIN: {pin}',
    export_copied: '✓ In Zwischenablage kopiert!',
    modal_edit_title: '✏️ Knotenkonfiguration bearbeiten',
    label_edit_name: 'Knotenname:',
    label_edit_note: "Notiz:",
    label_edit_favorite: "⭐ Diesen Knoten favorisieren",
    edit_note_placeholder: "Optional, nur auf diesem Gerät sichtbar",
    badge_from_subscription: "📡 Abo",
    filter_tab_all: "Alle ({count})",
    filter_tab_favorites: "Favoriten ({count})",
    filter_tab_recent: "Zuletzt ({count})",
    filter_empty: "Keine Knoten für diesen Filter",
    fav_add: "Favorisieren",
    fav_remove: "Aus Favoriten entfernen",
    label_edit_ssh_addr: 'SSH-Serveradresse:',
    label_edit_auth_type: 'SSH-Authentifizierung:',
    opt_auth_password: 'Passwort-Authentifizierung',
    opt_auth_key: 'Schlüssel-Authentifizierung (Private Key)',
    label_edit_user: 'SSH-Benutzername:',
    label_edit_pass: 'SSH-Passwort:',
    label_edit_key_pass: 'Schlüssel-Passphrase:',
    label_edit_private_key: 'Privater Schlüssel (OpenSSH / RSA / Ed25519):',
    label_edit_tunnel_type: 'Tunnelprotokoll (Tunnel Type):',
    label_edit_proxy_addr: 'Proxy-Adresse (Proxy Addr):',
    label_edit_proxy_icmp: 'ICMP-Peer-IP (ohne Port):',
    label_edit_custom_host: 'Benutzerdefinierter Host:',
    label_edit_server_name: 'SNI-Domain (Server Name):',
    label_edit_custom_path: 'Benutzerdefinierter Pfad (Custom Path):',
    label_edit_alpn: 'ALPN-Verhandlung (ALPN):',
    label_edit_http_payload: 'HTTP-Payload (Anfrage-Template):',
    label_edit_disable_status_check: 'Strenge HTTP 200 Prüfung deaktivieren',
    label_edit_verify_cert: '🔒 Server-Zertifikat SHA-256 Fingerabdruck prüfen',
    label_edit_cert_fp: 'Zertifikat SHA-256 Fingerabdruck:',
    label_edit_proxy_auth: '🔑 Proxy-Authentifizierung aktivieren',
    label_edit_auth_token: 'Proxy-Auth-Token:',
    label_edit_auth_user: 'Proxy-Benutzername:',
    label_edit_auth_pass: 'Proxy-Passwort:',
    label_edit_dns_servers: 'DNS-Server (kommagetrennt):',
    label_edit_dns_domain: 'DNS-Domain (Tunnel-Domain):',
    label_edit_dns_type: 'DNS-Eintragstyp (Record Type):',
    label_edit_dns_psk: 'DNS-Tunnel-PSK:',
    label_edit_dns_marker: 'Tunnel-Marker:',
    error_field_required: 'Pflichtfeld',
    error_invalid_server_name: 'Servername darf keine Leerzeichen enthalten',
    error_invalid_fingerprint: 'Ungültiger SHA-256-Fingerabdruck (64 Hex-Zeichen, Doppelpunkte optional)',
    error_invalid_marker: 'Marker darf keine Leerzeichen enthalten (max. 32 Zeichen)',
    error_icmp_psk: 'ICMP-PSK erforderlich (oder SSH-Passwort als Ersatz)',
    error_icmp_magic: 'Magic muss 8 Hex-Ziffern oder 0x-Präfix sein',
    error_kcp_password: 'KCP-Passwort ist erforderlich',
    label_edit_kcp_pass: 'KCP-Passwort:',
    label_edit_kcp_crypt: 'KCP-Verschlüsselung:',
    label_edit_kcp_data_shards: 'Data Shards (Daten-Shards):',
    label_edit_kcp_parity_shards: 'Parity Shards (Paritäts-Shards):',
    label_edit_kcp_nodelay: 'KCP NoDelay Schnellmodus aktivieren',
    label_kcp_mode: 'KCP-Modus (fast = Standard):',
    label_edit_kcp_mode: 'KCP-Modus (fast = Standard):',
    label_kcp_sndwnd: 'Sendefenster (0 = Standard 128):',
    label_kcp_rcvwnd: 'Empfangsfenster (0 = Standard 512):',
    label_kcp_mtu: 'MTU (0 = Standard 1350):',
    label_kcp_nocomp: 'Snappy-Kompression:',
    label_kcp_smuxver: 'SMUX-Version (0 = Standard 2):',
    label_kcp_keepalive: 'KeepAlive Sekunden (0 = Standard 10):',
    opt_kcp_mode_fast: 'Fast (Standard)',
    opt_kcp_mode_normal: 'Normal',
    opt_kcp_mode_fast2: 'Fast2',
    opt_kcp_mode_fast3: 'Fast3',
    opt_kcp_nocomp_off: 'Kompression an',
    opt_kcp_nocomp_on: 'Kompression aus',
    label_edit_udp_custom_psk: 'UDP Custom PSK:',
    label_edit_udp_custom_magic: 'Magic-Header (genau 4 UTF-8-Bytes):',
    label_edit_dns_edns0: 'EDNS0 (1232-Byte-Antworten, muss zum Server passen)',
    label_edit_udp_custom_sockets: 'UDP-Sockets (0 = Standard 1):',
    label_edit_udp_custom_paths: 'Remote-UDP-Pfade (0 = Standard 32):',
    label_edit_udp_custom_send_window: 'Sendefenster (0 = Standard 256):',
    label_edit_xhttp_chunk: 'Chunk-Größe KB (0 = Standard 256, Bereich 16-900):',
    label_edit_xhttp_stream_mode: 'XHTTP-Stream-Modus:',
    label_edit_bind_interface: 'Interface-Bindung (z. B. wlan0, leer = Standard):',
    label_edit_outbound_network: 'Ausgehendes Netzwerk (Strikte Sperre):',
    note_edit_outbound_network: 'Automatisch folgt dem Standardnetz; spezifische Optionen sperren den Datenverkehr strikt ohne Fallback.',
    outbound_net_auto: 'Automatisch (Systemstandard folgen)',
    outbound_net_cellular: 'Mobilfunkdaten',
    outbound_net_wifi: 'WLAN',
    outbound_net_ethernet: 'Ethernet / Kabelgebunden',
    outbound_net_usb: 'USB-Netzwerk',
    outbound_net_unsupported: 'Auf diesem Gerät nicht unterstützt',
    webdav_title: '☁️ WebDAV-Cloud-Backup',
opt_tunnel_raw: 'RAW (direktes TCP, TLS optional)',
opt_tunnel_websocket: 'WebSocket (TLS optional)',
opt_tunnel_webtransport: 'WebTransport',
label_tunnel_tls: '🔒 TLS-Verschlüsselung',
    label_webdav_url: 'WebDAV-URL (Sicherungen im Ordner Stun):',
    label_webdav_user: 'Konto:',
    label_webdav_pass: 'Passwort / App-Passwort:',
    label_webdav_pin: 'Backup-PIN (Buchstaben/Ziffern, min. 4):',
    label_webdav_auto: 'Tägliche automatische Sicherung:',
    label_webdav_last: 'Letztes Backup:',
    label_webdav_last_sync: 'Letzte Synchronisierung:',
    label_webdav_interval: 'Auto-Backup-Intervall (Stunden):',
    label_webdav_sync_mode: 'Synchronisierungsmodus:',
    label_webdav_prefix: 'Backup-Präfix (optional):',
    helper_webdav_prefix: 'Mit ht2 → Ordner heißen ht2_20261006-173300; ältere Backups bleiben erhalten, erscheinen aber erst wieder in der Liste nach Entfernung des Präfixes',
    label_webdav_sections: 'Was gesichert wird:',
    webdav_section_profiles: 'Knotendaten',
    webdav_section_settings: 'Globale Einstellungen',
    webdav_section_subscription: 'Abos',
    webdav_section_subscription_usage: 'Abo-Verkehrsdaten',
    webdav_section_locked: '(immer)',
    opt_webdav_auto_off: 'Aus',
    opt_webdav_auto_on: 'Ein',
    opt_webdav_sync_upload: 'Nur hochladen',
    opt_webdav_sync_download: 'Nur herunterladen',
    opt_webdav_sync_both: 'Beidseitig',
    btn_webdav_backup: '☁️ Jetzt sichern',
    btn_webdav_sync: '☁️ Jetzt synchronisieren',
    btn_webdav_save: '💾 Konfiguration speichern',
    btn_webdav_restore: '📥 Aus der Cloud wiederherstellen',
    webdav_saved: '✓ WebDAV-Konfiguration gespeichert',
    webdav_sync_ok: '✓ Synchronisierung abgeschlossen ({detail})',
    webdav_sync_pulled: '{count} Elemente geladen',
    webdav_sync_uptodate: 'Auf dem neuesten Stand',
    webdav_sync_failed: '✕ Synchronisierung fehlgeschlagen',
    webdav_backup_ok: '✓ WebDAV-Backup abgeschlossen ({count} Knoten; {sections})',
    webdav_backup_ok_plain: '✓ WebDAV-Backup abgeschlossen ({count} Knoten)',
    webdav_pin_too_short: 'Der Backup-PIN muss mindestens 4 Zeichen lang sein',
    webdav_restore_ok: '✓ {count} Knoten aus WebDAV wiederhergestellt',
    webdav_restore_ok_full: '✓ {count} Knoten und {sections} aus WebDAV wiederhergestellt',
    webdav_picker_title: '📥 Sicherung zum Wiederherstellen auswählen',
    webdav_no_backups: 'Keine Sicherungen auf dem Server gefunden',
    webdav_restore_confirm: 'Knoten (nach ID zusammengeführt) und globale Einstellungen (ohne Backup-PIN) aus der Cloud wiederherstellen? Fortfahren?',
    opt_tunnel_icmp: 'ICMP Custom (SSH-over-ICMP)',
    label_icmp_psk: 'PSK (Pre-Shared Key):',
    label_icmp_magic: 'Magic (8 Hex-Zeichen, leer = Standard):',
    ph_icmp_custom_magic: 'leer = Standard (8 Hex oder 0x)',
    label_icmp_family: 'IP-Familie:',
    label_icmp_mtu: 'MTU-Modus:',
    label_icmp_max_payload: 'Max. Payload (0 = Standard):',
    label_icmp_pace: 'Sendepause ms (0 = Standard):',
    label_icmp_id_range: 'Echo-ID-Pool (z. B. 1000-1999):',
    opt_icmp_family_auto: 'Auto',
    opt_icmp_family_v4: 'IPv4',
    opt_icmp_family_v6: 'IPv6',
    opt_icmp_mtu_probe: 'Probe',
    opt_icmp_mtu_auto: 'Auto',
    opt_icmp_mtu_fixed: 'Fixed',
    webdav_failed_generic: '✕ WebDAV-Vorgang fehlgeschlagen',
    opt_stream_auto: 'Auto (Streaming mit Polling-Fallback)',
    opt_stream_stream: 'Stream (erzwungenes Streaming)',
    opt_stream_poll: 'Poll (erzwungenes Polling)',
    label_edit_heartbeat_interval: 'Heartbeat-Intervall ms (0 = Standard 25000):',
    label_edit_dns_override: '🌐 Eigenes DNS & Direktes Routing für diesen Knoten',
    label_edit_remote_dns: 'Eigener Remote-DNS:',
    label_edit_local_dns: 'Eigener lokaler DNS:',
    label_edit_udpgw_version: 'Eigene UDPGW-Engine:',
    label_edit_udpgw_addr: 'Eigene UDPGW-Adresse:',
    label_edit_geosite_direct: 'GeoSite Direkt-Tags:',
    label_edit_geoip_direct: 'GeoIP Direkt-Tags:',
    label_edit_app_override: '🔀 Eigenes App-Split-Tunneling für diesen Knoten',
    node_mode_disallow: '🚫 <b>Bypass-Modus</b> (Ausgewählte Apps umgehen)',
    node_mode_allow: '🚀 <b>Proxy-Modus</b> (Nur ausgewählte Apps weiterleiten)',
    btn_save_node_edit: '💾 Knoten speichern',
    filter_title: '🔀 Globales App-Split-Tunneling',
    btn_save_filter: '💾 Nur App-Filter speichern',
    mode_disallow: '🚫 <b>Bypass-Modus</b> (Ausgewählte Apps umgehen)',
    mode_allow: '🚀 <b>Proxy-Modus</b> (Nur ausgewählte Apps weiterleiten)',
    search_placeholder: 'App-Name oder Paket suchen...',
    btn_select_all: 'Alle auswählen / abwählen',
    loading_apps: 'Installierte Apps laden...',
    no_apps: 'Keine Apps gefunden',
    filter_save_success: '✓ Split-Tunneling-Einstellungen gespeichert!',
    filter_save_failed: '✕ Speichern fehlgeschlagen, bitte erneut versuchen.',
    filter_status_allow: 'Proxy-Modus ({count} Apps)',
    filter_status_disallow: 'Bypass-Modus ({count} Apps)',
    btn_save_all_settings: '💾 Alle Einstellungen speichern',
    settings_core_title: '🚀 Betriebsmodus & Kernnetzwerk',
    label_service_mode: 'Betriebsmodus:',
    opt_mode_vpn: 'VPN-Modus (Standard)',
    opt_mode_tproxy: 'Transparenter Proxy-Modus (TProxy)',
    label_log_level: 'Protokollstufe:',
    opt_log_debug: 'DEBUG (Ausführlich)',
    opt_log_info: 'INFO (Normal - Empfohlen)',
    opt_log_warn: 'WARN (Nur Warnungen)',
    opt_log_error: 'ERROR (Nur Fehler)',
    label_remote_dns: 'Remote-DNS-Server:',
    label_local_dns: 'Lokaler DNS-Server:',
    settings_udpgw_title: '📡 UDP-Gateway-Einstellungen',
    label_udpgw_version: 'UDPGW-Engine:',
    opt_udpgw_tun2proxy: 'tun2proxy (Hochleistungs-Rust - Standard)',
    opt_udpgw_badvpn: 'badvpn (Legacy-Kompatibilität)',
    label_udpgw_addr: 'UDPGW-Adresse:',
    label_udpgw_max_sessions: 'Max. UDP-Sitzungen:',
    helper_udpgw_max_sessions: '0 = Standard 1024',
    label_udpgw_idle_timeout: 'UDP-Leerlaufzeit (Sek.):',
    helper_udpgw_idle_timeout: '0 = Standard 60 s',
    settings_geodata_title: '🌐 GeoData & Direktes Routing',
    btn_update_geodata: '🔄 GeoData jetzt aktualisieren',
    label_geosite_direct: 'GeoSite Direkt-Tags:',
    label_geoip_direct: 'GeoIP Direkt-Tags:',
    label_geosite_url: 'GeoSite-Datenbank-URL:',
    label_geoip_url: 'GeoIP-Datenbank-URL:',
    label_update_interval: 'Aktualisierungsintervall (Sekunden):',
    label_last_update: 'Zuletzt aktualisiert:',
    never_updated: 'Nie aktualisiert',
    geodata_updating: 'GeoData wird aktualisiert...',
    geodata_update_success: '✓ GeoData erfolgreich aktualisiert!',
    geodata_update_failed: '✕ GeoData-Aktualisierung fehlgeschlagen.',
    settings_system_title: '🔔 System & Benachrichtigungen',
    label_show_speed: 'Live-Geschwindigkeit in Benachrichtigung anzeigen',
    settings_title: '🛡️ Web-Konsole Sicherheit & Token-Authentifizierung',
    auth_mode_0_title: '<b>🎲 Zufällig bei jedem Neustart (Random on Start)</b>',
    auth_mode_0_desc: 'Höchste Sicherheit. Erzeugt bei jedem Start ein neues 8-stelliges Token.',
    auth_mode_1_title: '<b>🔒 Fester Token / Dauerhaft (Fixed Once / Permanent)</b>',
    auth_mode_1_desc: 'Dauerhaft gespeichertes Token, ideal für Lesezeichen und Startbildschirm-Verknüpfungen.',
    auth_mode_2_title: '<b>✏️ Benutzerdefinierter Token (Custom Token)</b>',
    auth_mode_2_desc: 'Eigenes Passwort festlegen (z. B. foxvpn, 888888).',
    auth_mode_3_title: '<b>🌐 Authentifizierung deaktivieren (Offenes WLAN)</b>',
    auth_mode_3_desc: 'Zugriff im lokalen WLAN ohne ?token= Parameter möglich.',
    custom_token_label: 'Benutzerdefiniertes Token:',
    custom_token_placeholder: 'Passwort eingeben (z. B. 123456)',
    current_url_label: '🔗 Aktuelle Web-Zugriffs-URL',
    btn_copy_url: '📋 URL kopieren',
    url_copied: '✓ URL in die Zwischenablage kopiert!',
    settings_save_success: '✓ Alle Einstellungen wurden gespeichert!',
    settings_group_save_success: '✓ Diese Einstellungsgruppe wurde gespeichert.',
    btn_save_group: 'Gruppe speichern',
    socks5_auth_pair_required: 'Geben Sie SOCKS5-Benutzername und Passwort beide ein oder lassen Sie beide leer.',
    settings_save_failed: '✕ Speichern fehlgeschlagen.',
    btn_autoscroll_on: '⬇ Auto-Scroll: AN',
    btn_autoscroll_off: '⬇ Auto-Scroll: AUS',
    btn_copy_logs: '📋 Protokolle kopieren',
    btn_clear_logs: '🗑 Leeren',
    logs_copied: '✓ Protokolle in Zwischenablage kopiert!',
    vpn_connected: '✓ Verbunden (Tippen zum Trennen)',
    vpn_disconnected: 'Getrennt (Tippen zum Verbinden)',
    vpn_connecting: '⚡ Verbinde...',
    lines_unit: ' Zeilen',
    toast_read_file_failed: '✕ Fehler beim Lesen der Datei',
    badge_encrypted_detected: '🔒 Verschlüsselte Daten erkannt (PIN erforderlich)',
    badge_plain_detected: '✓ Klartext-Konfiguration geladen ({count} Knoten)',
    err_empty_content: '✕ Import-Inhalt darf nicht leer sein',
    err_pin_required: '✕ Verschlüsselte Daten erkannt. Bitte PIN eingeben',
    err_invalid_pin: '✕ Ungültige PIN oder Entschlüsselung fehlgeschlagen',
    err_invalid_format: '✕ Ungültiges Knotenkonfigurationsformat',

    // MCP-Einstellungen & Dashboard
    settings_mcp_title: '🤖 Model Context Protocol (MCP) KI-Agenten-Server',
    label_mcp_enable: 'MCP KI-Agenten-Server aktivieren',
    desc_mcp_enable: 'Erlaubt Claude Desktop, Cursor, Gemini und anderen KI-Agenten, dieses Gerät über MCP oder Gemini Function Calling fernzusteuern',
    label_mcp_port: 'MCP Dienstport (HTTP/HTTPS gemeinsam):',
    label_mcp_auth_mode: 'MCP Zugriffsauthentifizierungsmodus:',
    opt_mcp_auth_none: '🟢 Keine Authentifizierung (LAN offener Zugang)',
    opt_mcp_auth_apikey: '🔑 API-Schlüssel (Bearer Token)',
    opt_mcp_auth_basic: '👤 HTTP Basic (Benutzername & Passwort)',
    opt_mcp_auth_oauth: '🛡️ OAuth 2.0 (Token / Code-Autorisierung)',
    label_mcp_secret: 'MCP Zugriffsschlüssel / Geheimnis:',
    mcp_secret_placeholder: 'Leer lassen für keinen Auth oder Standardschlüssel',
    label_mcp_api_key: "API-Key / Bearer-Token:",
    label_mcp_basic_user: "HTTP-Basic-Benutzername:",
    label_mcp_basic_pass: "HTTP-Basic-Passwort:",
    label_mcp_oauth_client_id: "OAuth-Client-ID:",
    label_mcp_oauth_client_secret: "OAuth-Client-Secret:",
    mcp_api_key_placeholder: "API-Key eingeben",
    mcp_basic_user_placeholder: "admin",
    mcp_basic_pass_placeholder: "HTTP-Basic-Passwort eingeben",
    mcp_oauth_client_id_placeholder: "stun-client",
    mcp_oauth_client_secret_placeholder: "OAuth-Client-Secret eingeben",

    show_password: "Passwort anzeigen",
    hide_password: "Passwort ausblenden",
        socks5_auth_reveal_failed: "Das SOCKS5-Passwort konnte nicht angezeigt werden. Prüfen Sie die Authentifizierung und versuchen Sie es erneut.",

    // Keep-alive & Hintergrund
    // Die Web-Konsole ist ein einfaches Objekt im App-Prozess: Wird der Prozess beendet,
    // ist sie einfach weg. Diese beiden Schalter holen sie zurück.
    settings_keepalive_title: '🔋 Keep-alive & Hintergrund',
    label_ka_foreground: 'Fernbedienung aktiv halten',
    desc_ka_foreground: 'Führt einen Vordergrund-Dienst aus, um den Prozess auf Vordergrund-Priorität zu halten: Nach dem Schließen der App-Oberfläche bleiben Web-Konsole, Bluetooth und LAN-Fernbedienung erreichbar (dauerhafte Benachrichtigung).',
    label_ka_magisk: 'Magisk service.d Keep-alive beim Booten',
    desc_ka_magisk: 'Schreibt ein Keep-alive-Skript nach /data/adb/service.d: Startet Stun beim Booten und startet es neu, wenn der Prozess beendet wird – die Konsole bleibt so erreichbar. Erfordert root.',
    label_ka_shizuku: 'Shizuku Keep-alive (ohne root)',
    desc_ka_shizuku: 'Prüft alle 15 Minuten: Startet die Konsole neu, wenn der Prozess beendet wurde, und setzt über Shizuku die Batterie-Ausnahmeliste erneut, damit Doze sie nicht drosselt. Erfordert laufendes Shizuku.',
    label_ka_boot_autostart: 'Web-Konsole beim Start im Hintergrund starten',
    desc_ka_boot_autostart: 'Nach dem Gerätestart und dem Entsperren wird versucht, den Web-Konsolendienst im Hintergrund wiederherzustellen. Die Stun-TV-App-Oberfläche wird nicht geöffnet. Gerätebeschränkungen für Autostarts können dies verhindern.',
    ka_boot_autostart_active: '● Aktiviert; die Web-Konsole wird beim nächsten Start im Hintergrund gestartet',
    ka_boot_autostart_pending: '● Aktiviert; wird wirksam, sobald die Web-Konsole einmal gestartet wurde',
    ka_boot_autostart_off: '○ Deaktiviert',
    label_ka_proxy_boot_autostart: "Proxy-Dienst beim Booten starten",
    desc_ka_proxy_boot_autostart: "Nach dem Start und Entsperren wird der Proxy mit dem zuletzt ausgewählten Knoten und dem aktuellen Dienstmodus gestartet. VPN benötigt eine vorherige Zustimmung; TProxy benötigt funktionierenden Root-Zugriff. Die App-Oberfläche wird nicht geöffnet.",
    ka_proxy_boot_autostart_on: "● Aktiviert; der Proxy-Dienst wird beim nächsten Start gestartet",
    ka_proxy_boot_autostart_off: "○ Deaktiviert",
    ka_proxy_boot_result_never: "Noch nicht beim Booten versucht",
    ka_proxy_boot_result_waiting_for_boot: "Wartet auf den nächsten Neustart",
    ka_proxy_boot_result_waiting_for_unlock: "Wartet auf die Geräteentsperrung",
    ka_proxy_boot_result_no_node_selected: "Kein Knoten ausgewählt",
    ka_proxy_boot_result_vpn_consent_required: "VPN-Zustimmung fehlt; bitte auf dem Gerät erneut erlauben",
    ka_proxy_boot_result_unsupported_mode: "Der ausgewählte Proxy-Modus unterstützt keinen Autostart",
    ka_proxy_boot_result_requested: "Start angefordert; warte auf den Dienst",
    ka_proxy_boot_result_start_rejected: "System hat den Start abgelehnt; Hintergrundstartbeschränkungen prüfen",
    ka_proxy_boot_result_foreground_failed: "Foreground-Dienst konnte nicht in den Vordergrund wechseln; Android-Systemprotokoll prüfen",
    ka_proxy_boot_result_foreground_started: "Foreground-Dienst gestartet; Tunnelverbindung prüfen",
    ka_proxy_boot_result_root_unavailable: "Root-Berechtigung fehlt; TProxy kann nicht starten",
    ka_enabled: 'Keep-alive aktiviert',
    ka_disabled: 'Keep-alive deaktiviert',
    ka_fail_generic: 'Vorgang fehlgeschlagen, Gerätezustand unverändert',
    ka_fail_no_root: 'Keine root-Berechtigung, kann nicht in service.d schreiben',
    ka_fail_script_write_failed: 'Keep-alive-Skript konnte nicht geschrieben werden (möglicherweise durch SELinux oder eine root-Richtlinie blockiert)',
    ka_fail_shizuku_not_running: 'Shizuku läuft nicht – bitte zuerst Shizuku starten',
    ka_fail_shizuku_no_permission: 'Keine Shizuku-Berechtigung – bitte Stun auf dem Gerät öffnen und die Berechtigung erteilen',
    ka_foreground_active: '● Keep-alive läuft, Fernbedienung bleibt erreichbar',
    ka_foreground_off: '○ Aus (Fernbedienung verschwindet mit dem Prozess, wenn die App geschlossen wird)',
    ka_magisk_active: '● Skript installiert, startet beim Booten automatisch',
    ka_magisk_off: '○ Aus',
    ka_magisk_script_lost: '⚠ Schalter ist an, aber das Skript fehlt (Flash oder Wiederherstellung löscht /data/adb) – zum Neuinstallieren aus- und wieder einschalten',
    ka_no_root: '○ Kein root, kann nicht aktiviert werden',
    ka_shizuku_active: '● Keep-alive aktiv',
    ka_shizuku_ready: 'Shizuku bereit',
    ka_shizuku_no_perm: 'Shizuku nicht autorisiert',
    ka_shizuku_stopped: 'Shizuku läuft nicht',
    subscription_title: '📡 Abonnement',
    subscription_url_placeholder: 'https://example.com/sub oder Abonnement-Link',
    btn_sub_sync: '🔄 Jetzt synchronisieren',
    label_sub_last_sync: 'Letzte Synchronisierung: ',
    sub_never_synced: 'Nie synchronisiert',
    subscription_syncing: 'Synchronisiere...',
    subscription_sync_success: '✓ Abonnement synchronisiert, {count} Knoten importiert',
    subscription_sync_error: '✕ Synchronisierung fehlgeschlagen: {msg}',
    subscription_url_empty: '✕ Bitte Abonnement-Link eingeben',
    subscription_pin_hint: 'PIN (optional, für verschlüsseltes Abonnement)',
    subscription_pin_short: 'PIN',
    subscription_pin_required: '✕ Dieses Abonnement ist PIN-verschlüsselt. Bitte PIN eingeben',
    subscription_pin_invalid: '✕ Falscher PIN oder Entschlüsselung fehlgeschlagen',
    subscription_add: '➕ Abonnement hinzufügen',
    subscription_sync_partial: '✓ {ok}/{total} Abonnements synchronisiert, {count} Knoten importiert',

    socks5_auth_title: "🔐 Lokale SOCKS5-Authentifizierung",
    socks5_auth_desc: "Schützt den lokalen SOCKS5-Proxy des Geräts. Zugangsdaten werden beim ersten Start zufällig erzeugt und automatisch vom Tunnel-Engine sowie von Egress-Prüfungen verwendet. Beide Felder leeren und speichern, um die Authentifizierung zu deaktivieren; ***** bedeutet, das vorhandene Passwort beizubehalten.",
    socks5_auth_user_label: "Benutzername:",
    socks5_auth_pass_label: "Passwort:",
    socks5_auth_user_placeholder: "Benutzername (beide Felder leeren, um Authentifizierung zu deaktivieren)",
    socks5_auth_pass_placeholder: "***** = Vorhandenes Passwort beibehalten",
    btn_socks5_auth_regen: "🎲 Zugangsdaten neu generieren",
    edit_dns_psk_placeholder: "Leer lassen = anonym; muss mit dem Server übereinstimmen",
    edit_dns_marker_placeholder: "Leer lassen = Standard; muss auf beiden Seiten übereinstimmen",
    opt_udp_mtu_auto: "Auto (Standard)",
    opt_udp_mtu_on: "Ein (erzwingen)",
    opt_udp_mtu_off: "Aus (deaktiviert, MaxPkt fest)",
    opt_log_all: "ALL (alle Protokolle)",
  },
  'fr': {
active_route_direct: "Direct", active_route_proxy: "Proxy", active_route_direct_title: "Connexion directe", active_route_proxy_title: "Connexion via proxy",
    edit_sec_1_title: "🖥️ Connexion de base & Authentification SSH",
    edit_profile_icon_label: "Icône du nœud",
    edit_profile_icon_emoji_placeholder: "Saisir un emoji",
    edit_profile_icon_choose_image: "Choisir une image",
    edit_profile_icon_default: "Rétablir par défaut",
    edit_profile_icon_uploading: "Compression et envoi de l’icône…",
    edit_profile_icon_upload_failed: "Échec de l’envoi de l’icône",
    edit_profile_icon_invalid_emoji: "Saisissez un emoji valide (16 points de code maximum).",
    edit_profile_icon_image_too_large: "Image trop volumineuse ou non prise en charge.",
    edit_profile_background_label: "Arrière-plan de la carte du nœud",
    edit_profile_background_default: "Thème",
    edit_profile_background_solid: "Uni",
    edit_profile_background_gradient: "Dégradé",
    edit_profile_background_image: "Image",
    edit_profile_background_choose: "Choisir une image de fond",
    edit_profile_background_reset: "Rétablir le thème par défaut",
    edit_profile_background_start: "Couleur de début",
    edit_profile_background_end: "Couleur de fin",
    edit_profile_background_angle: "Direction du dégradé",
    edit_profile_background_focus_x: "Focus horizontal",
    edit_profile_background_focus_y: "Focus vertical",
    edit_profile_background_uploading: "Compression et envoi du fond…",
    edit_profile_background_upload_failed: "Échec de l’envoi du fond",
    edit_sec_2_title: "🚀 Protocole de transport & Paramètres",
    edit_sec_3_title: "🛡️ Sécurité & Vérification d'empreinte",
    edit_sec_4_title: "🌐 Routage & Remplacement de filtre d'app",
    edit_name_placeholder: "Ex: Nœud haut débit Tokyo",
    edit_ssh_addr_placeholder: "IP:Port ou Domaine:Port",
    edit_user_placeholder: "Ex: root",
    secret_saved_hint: "Enregistré · laisser vide pour conserver",
    secret_empty_hint: "Non défini",
    edit_key_pass_placeholder: "Laisser vide si non chiffré",
    edit_proxy_addr_placeholder: "IP:Port ou Domaine:Port",
    edit_custom_host_placeholder: "Ex: cloudflare.com",
    edit_server_name_placeholder: "Domaine SNI TLS",
    edit_custom_path_placeholder: "/chemin/du/flux",
    edit_udp_psk_placeholder: "Clé pré-partagée (PSK)",
    edit_noise_pk_placeholder: "Clé publique Base64 ou Hex",
    edit_ssh_fp_placeholder: "SHA256:... ou MD5:...",
    edit_cert_fp_placeholder: "AA:BB:CC:DD...",
    edit_auth_token_placeholder: "Ex: Token_Secret_888",
    btn_fetch_ssh_fp_title: "Récupérer et renseigner automatiquement l'empreinte SSH",
    btn_details_ssh_title: "Afficher les détails de la clé d'hôte SSH",
    btn_fetch_cert_fp_title: "Récupérer et renseigner l'empreinte du certificat TLS",
    btn_details_cert_title: "Afficher les détails du certificat TLS",

    info_target_address: "Adresse cible",
    info_server_banner: "Bannière du serveur",
    info_public_key_type: "Type de clé publique",
    info_handshake_latency: "Latence de négociation",
    info_sha256_fingerprint: "Empreinte SHA-256",
    info_md5_fingerprint: "Empreinte MD5",
    info_sha1_fingerprint: "Empreinte SHA-1",
    info_sni: "Domaine SNI",
    info_subject: "Sujet (Subject)",
    info_issuer: "Émetteur (Issuer)",
    info_sans: "Noms alternatifs (SANs)",
    info_cert_validity: "Validité du certificat",
    info_cert_expired: "❌ Expiré",
    info_days_remaining: "✓ {days} jours restants",
    info_signature_alg: "Algorithme de signature",
    info_public_key_alg: "Algorithme de clé publique",
    info_tls_version: "Version TLS",
    info_alpn_negotiation: "Négociation ALPN",
    info_duration_ms: "Durée: {ms} ms",

    opt_tunnel_tls: "TLS (Tunnel chiffré TLS standard)",
    opt_tunnel_ws: "WS (WebSocket en texte clair)",
    opt_tunnel_wss: "WSS (WebSocket sur TLS)",
    opt_tunnel_h2: "H2 (HTTP/2 sur TLS)",
    opt_tunnel_h2c: "H2C (HTTP/2 Texte clair)",
    opt_tunnel_http: "HTTP (Tunnel proxy HTTP)",
    opt_tunnel_base: "BASE (Tunnel TCP direct épuré)",
    opt_tunnel_quic: "QUIC (Datagramme QUIC)",
    opt_tunnel_grpc: "gRPC (gRPC sur TLS)",
    opt_tunnel_grpcc: "gRPCC (gRPC Texte clair)",
    opt_tunnel_h3: "H3 (HTTP/3 sur QUIC)",
    opt_tunnel_wt: "WebTransport",
    opt_tunnel_masque: "MASQUE (Proxy IP HTTP/3)",
    opt_tunnel_xhttp: "XHTTP (HTTP multiplexé en continu)",
    opt_tunnel_xhttpc: "XHTTPC (XHTTP Texte clair)",
    opt_tunnel_dns: "DNS Tunnel (SSH-sur-DNS)",
    opt_tunnel_kcp: "KCP (SSH-sur-KCP anti-perte de paquets)",
    opt_tunnel_udpc: "UDP Custom (Tunnel UDP personnalisé et obfusqué)",
    opt_alpn_h3_h2: "h3,h2 (H3 préféré / Repli automatique)",
    opt_alpn_h2_h3: "h2,h3 (H2 préféré / Repli automatique)",
    opt_alpn_h3: "h3 (HTTP/3 uniquement)",
    opt_alpn_h2: "h2 (HTTP/2 uniquement)",
    opt_dns_txt: "TXT (Recommandé)",
    details_modal_title: "ℹ️ Informations détaillées",
    btn_details_copy: "📋 Copier",
    btn_details_apply: "✓ Appliquer",
    btn_details_close: "Fermer",
    label_edit_noise_public_key: "Clé publique du serveur Noise (Optionnelle, Curve25519 Hex/Base64):",

    label_edit_verify_ssh_fp: "🔑 Vérifier l'empreinte de clé d'hôte SSH",
    label_edit_ssh_fp: 'Empreinte de clé SSH (SHA256 / MD5):',
    btn_fetch_fp: '🔍 Récupérer',
    btn_details: 'ℹ️ Détails',
    ssh_details_title: "ℹ️ Détails de la clé d'hôte du serveur SSH",
    tls_details_title: 'ℹ️ Détails du certificat de serveur TLS',
    toast_ssh_fp_success: "✓ Empreinte d'hôte SSH récupérée avec succès!",
    toast_cert_fp_success: "✓ Empreinte du certificat TLS récupérée avec succès!",
    toast_missing_ssh_addr: "✕ Veuillez d'abord fournir l'adresse du serveur SSH",
    toast_missing_proxy_addr: "✕ Veuillez d'abord fournir l'adresse du proxy ou SSH",
    toast_fetch_failed: '✕ Échec de la récupération: {msg}',
    toast_details_copied: "✓ Détails copiés dans le presse-papiers!",
    toast_fp_applied: "✓ Empreinte appliquée et vérification activée!",

    page_title: '🦊 Stun · Console Web',
    theme_toggle_title: 'Changer de thème',
    toast_vpn_connecting: 'Connexion au VPN...',
    toast_vpn_disconnected: 'VPN déconnecté',
    toast_switched_node: '✓ Basculé sur le nœud "{name}"',
    toast_deleted_node: '✓ Nœud "{name}" supprimé',
    toast_enter_pin: '✕ Veuillez entrer le code PIN',
    toast_export_failed: "✕ Échec de l\'exportation, veuillez réessayer",
    toast_logs_cleared: '✓ Journaux de console effacés',
    toast_profile_updated: '✓ Configuration du nœud "{name}" enregistrée !',
    toast_profile_update_failed: "✕ Échec de l\'enregistrement du nœud.",
    error_invalid_address: "Format d\'adresse invalide (hôte:port ou hôte:plage-de-ports)",
    error_invalid_address_single_port: "Format d\'adresse invalide (hôte:port). La plage de ports n\'est pas prise en charge pour ce protocole.",
    hint_proxy_range: "UDP Custom prend en charge les plages de ports (ex. 1.1.1.1:1024-23000). Chaque paquet est envoyé vers un port différent pour contourner les limites de débit par port.",
    error_udp_psk_required: "Le PSK UDP Custom est requis",
    error_udp_magic: "Magic doit contenir exactement 4 octets UTF-8, par ex. UDPC",
    error_noise_public_key: "La clé publique doit être 64 caractères hex ou Base64 de 32 octets",
    error_dns_noise_record_type: "Le chiffrement Noise ne peut pas utiliser d\'enregistrements A ou AAAA",
    error_xhttp_chunk_size: "La taille de chunk doit être 0, ou entre 16 et 900 Ko",
    error_xhttp_padding: "Utiliser 400-600, des bandes BELOW:MIN-MAX, off, ou laisser vide",
    error_xhttp_window_size: "La fenêtre doit être 0, ou entre 1 et 64 Mio",
    error_xhttp_max_conns: "La limite doit être 0 ou un nombre positif",
    error_xhttp_max_concurrent_poll_requests: "Les requêtes Poll simultanées doivent être 0 (défaut 8), ou 1 à 32 (1 = séquentiel)",
    error_ecmp_race_count: "Les ports TCP ECMP doivent être 0/1 (désactivé) ou 2 à 16",
    label_edit_xhttp_padding: "Remplissage de trame (vide = défaut 400-600) :",
    label_edit_xhttp_window_size: "Fenêtre d'envoi Mio (0 = défaut 8, plage 1-64) :",
    label_edit_xhttp_max_conns: "Sessions max. (0 = défaut 2000) :",
    label_edit_xhttp_max_concurrent_poll_requests: "Requêtes Poll simultanées max. (0 = défaut 8, plage 1-32) :",
    label_edit_ecmp_race_count: "Ports TCP ECMP en course (0 = désactivé, plage 2-16) :",
    note_edit_ecmp_race_count: "Met en concurrence plusieurs ports source TCP à la connexion pour choisir le chemin ECMP le plus rapide.",
    note_edit_xhttp_padding: "ex. 400-600, 23:120-200,400:400-600, off",
    xhttp_psk_required: "XHTTP v6 requiert toujours une PSK de 32 octets (64 caractères hexadécimaux ou 43 Base64URL)",
    error_xhttp_psk_format: "Saisir une PSK de 32 octets valide (64 caractères hexadécimaux ou 43 Base64URL sans remplissage)",
    error_invalid_host_only: "Saisissez l\'IP de la passerelle (ICMP n\'a pas de port, ex. 1.1.1.1 ou IPv6)",
    error_invalid_dns_servers: "Saisissez au moins un serveur DNS (séparés par virgule ou saut de ligne ; préfixes udp/tcp/tls/dot/https:// admis)",
    error_invalid_path: "Le chemin doit commencer par /",
    error_invalid_number: "Saisissez un entier valide",
    error_invalid_mtu_probe: "La sonde MTU doit être vide, auto, on/true/1 ou off/false/0",
    error_invalid_masque_alpn: "ALPN Masque doit être auto, h3 ou h2",
    warn_psk_short: "PSK de moins de 16 caractères - sécurité affaiblie",
    warn_xhttp_no_fingerprint: "xHTTP sans empreinte de certificat épinglée - risque d\'interception (MITM)",
    label_edit_padding_min_bytes: "Octets de remplissage min (0 = 1420 par défaut, négatif = désactivé) :",
    label_edit_masque_alpn: "ALPN Masque (masque uniquement) :",
    error_heartbeat_interval: "Le heartbeat doit être 0, ou entre 5000 et 300000 ms",
    file_loaded_toast: '✓ Fichier "{name}" chargé avec succès',
    btn_test_latency_all: '⚡ Tester toutes les latences',
    btn_ping: '⚡ Ping',
    toast_latency_tested: '✓ Nœud "{name}" latence : {delay}',
    toast_all_latency_tested: '✓ Test de latence terminé pour tous les nœuds !',
    toast_latency_failed: '✕ Échec du test de latence.',
    tab_overview: '📊 Tableau de bord',
    tab_profiles: '🚀 Nœuds',
    tab_conntrack: '🔍 Connexions',
    tab_settings: '⚙️ Paramètres',
    tab_mcp: '🌐 Console MCP',
    tab_logs: '📜 Journaux en direct',
    tab_crashes: '💥 Historique des plantages',
    crash_type_all: 'Tous',
    crash_type_jvm: 'Plantage JVM',
    crash_type_go: 'Panic moteur',
    crash_count: '{count} / {total}',
    crash_empty: '✅ Aucun plantage enregistré',
    crash_none_filtered: '🔍 Aucune entrée de ce type',
    crash_loading: '⏳ Chargement de l\'historique des plantages…',
    crash_load_failed: 'Échec du chargement de l\'historique : {error}',
    crash_show_detail: '▾ Déployer la pile complète',
    crash_hide_detail: '▴ Replier la pile',
    crash_copied: 'Rapport de plantage complet copié',
    crash_deleted: 'Entrée supprimée',
    crash_delete_failed: 'Échec de la suppression : {error}',
    crash_delete_confirm: 'Supprimer cette entrée de plantage ?',
    crash_cleared: '{count} entrées de plantage supprimées',
    crash_clear_failed: 'Échec de la remise à zéro : {error}',
    crash_clear_confirm: 'Supprimer les {count} entrées de plantage ? Irréversible.',
    crash_already_empty: 'L\'historique des plantages est déjà vide',
    stat_selected: '🎯 Nœud actif',
    stat_speed: '⚡ Débit en direct',
    stat_total: 'Σ Trafic total',
    stat_filter: '🔀 Routage des applications',
    quality_title: '📶 Qualité de connexion',
    quality_current: 'RTT actuel',
    quality_average: 'RTT moyen',
    quality_jitter: 'Gigue',
    quality_loss: 'Perte de paquets',
    quality_min: 'RTT min.',
    quality_max: 'RTT max.',
    quality_p95: 'RTT P95',
    quality_samples: 'Échantillons',
    server_banner_title: '🖥️ Bannière du serveur',
    server_banner_version_label: 'Identité du serveur SSH',
    stat_active_conns: 'Connexions actives',
    stat_total_conns: 'Total connexions',
    stat_route_hit_rate: 'Taux de cache de routage',
    conntrack_title: 'Suivi des connexions actives',
    domain_ranking_title: 'Activité des domaines',
    search_conns_placeholder: 'Rechercher domaine, IP ou port...',
    no_active_conns: 'Aucune connexion active pour le moment',
    no_domain_activity: 'Aucune donnée d\'activité de domaine',
    pagination_info: 'Page {page} sur {totalPages} ({total} connexions)',
    btn_page_first: '⏮ Première',
    btn_page_prev: '◀ Précédent',
    btn_page_next: 'Suivant ▶',
    btn_page_last: 'Dernière ⏭',
    btn_refresh: 'Actualiser',
    th_target: 'Adresse cible',
    conntrack_domain_note: "Un nom d’hôte peut provenir de la requête de l’application ou du sniffing du trafic ; les données actuelles ne permettent pas d’en vérifier la source.",
    conntrack_geo_note: "GeoSite / GeoIP affichent uniquement les correspondances réelles des règles configurées. La localisation IP est estimée par la base City.",
    conntrack_geo_site: 'GeoSite',
    conntrack_geo_ip: 'GeoIP',
    conntrack_geo_approx: 'Approximatif',
    conntrack_geo_unavailable: 'Localisation IP indisponible',
    conntrack_geo_asn: 'ASN',
    conntrack_geo_asn_pending: 'Base ASN indisponible pour le moment.',
    conntrack_geo_asn_source: 'Données ASN : DB-IP Lite · CC BY 4.0',
    conntrack_load_failed: "Échec du chargement des informations de connexion. Veuillez réessayer.",
    app_inventory_consent_required: "Veuillez d’abord consulter et accepter l’avis sur l’inventaire des applications dans l’écran de routage par application de Stun.",
    th_proxy: 'Proxy sortant',
    th_traffic: 'Trafic (↑ / ↓)',
    th_duration: 'Durée',
    stat_unselected: 'Aucun sélectionné',
    stat_not_configured: 'Non configuré',
    quick_profiles: '🚀 Nœuds rapides',
    btn_manage_all: 'Tout gérer',
    btn_export_backup: '📦 Sauvegarde chiffrée',
    btn_add_profile: '➕ Ajouter / Importer',
    profiles_title: '🚀 Nœuds enregistrés',
    no_profiles: 'Aucun nœud trouvé. Cliquez sur "Ajouter / Importer" ci-dessus.',
    btn_select_this: 'Utiliser ce nœud',
    badge_selected: '✓ Actif',
    btn_edit_profile: '✏️ Modifier',
    btn_delete: 'Supprimer',
    confirm_delete: 'Supprimer le nœud "{name}" ?',
    modal_add_title: '➕ Ajouter / Importer un nœud',
    file_drop_title: 'Cliquer pour sélectionner ou déposer le fichier ici',
    file_drop_desc: 'Prend en charge .json, .txt, .bak ou sauvegarde chiffrée',
    or_paste_text: 'Ou coller le texte directement',
    import_placeholder: 'Coller le code partagé chiffré, le texte de sauvegarde ou la config JSON...',
    import_pin_label: '🔒 Code PIN de déchiffrement :',
    import_pin_placeholder: 'Entrez le PIN pour les données chiffrées',
    pin_detected_badge: '✓ Données chiffrées détectées',
    btn_cancel: 'Annuler',
    btn_import_now: 'Importer',
    import_success: '✓ {count} nœud(s) importé(s) avec succès !',
    import_failed: '✕ Échec de l\'importation. Vérifiez le contenu ou le PIN.',
    import_empty_error: '✕ Veuillez coller ou charger le contenu à importer.',
    modal_export_title: '📦 Exporter la sauvegarde chiffrée',
    export_pin_label: 'Définir un code PIN de chiffrement (lettres/chiffres, 4 min.) :',
    export_pin_placeholder: 'Saisissez le code PIN (lettres/chiffres, 4 min.)',
    btn_gen_pin: '🎲 PIN aléatoire',
    export_result_label: 'Données chiffrées (Base64) :',
    btn_export_cancel: 'Fermer',
    btn_export_exec: 'Générer la sauvegarde',
    btn_export_copy: '📋 Copier',
    export_success: '✓ Sauvegarde générée ! PIN : {pin}',
    export_copied: '✓ Copié dans le presse-papiers !',
    modal_edit_title: '✏️ Modifier la configuration du nœud',
    label_edit_name: 'Nom du nœud :',
    label_edit_note: "Remarque :",
    label_edit_favorite: "⭐ Mettre ce nœud en favori",
    edit_note_placeholder: "Facultatif, affiché uniquement sur cet appareil",
    badge_from_subscription: "📡 Abonnement",
    filter_tab_all: "Tous ({count})",
    filter_tab_favorites: "Favoris ({count})",
    filter_tab_recent: "Récents ({count})",
    filter_empty: "Aucun nœud pour ce filtre",
    fav_add: "Mettre en favori",
    fav_remove: "Retirer des favoris",
    label_edit_ssh_addr: 'Adresse du serveur SSH :',
    label_edit_auth_type: "Type d\'authentification SSH :",
    opt_auth_password: 'Authentification par mot de passe',
    opt_auth_key: 'Authentification par clé privée',
    label_edit_user: "Nom d\'utilisateur SSH :",
    label_edit_pass: 'Mot de passe SSH :',
    label_edit_key_pass: 'Phrase secrète de la clé :',
    label_edit_private_key: 'Clé privée (OpenSSH / RSA / Ed25519) :',
    label_edit_tunnel_type: 'Protocole de tunnel (Tunnel Type) :',
    label_edit_proxy_addr: 'Adresse proxy (Proxy Addr) :',
    label_edit_proxy_icmp: 'IP distante ICMP (sans port) :',
    label_edit_custom_host: 'Hôte personnalisé (Custom Host) :',
    label_edit_server_name: 'Domaine SNI (Server Name) :',
    label_edit_custom_path: 'Chemin personnalisé (Custom Path) :',
    label_edit_alpn: 'Négociation ALPN (ALPN) :',
    label_edit_http_payload: 'HTTP Payload (Modèle de requête) :',
    label_edit_disable_status_check: 'Désactiver la vérification stricte du code HTTP 200',
    label_edit_verify_cert: "🔒 Vérifier l\'empreinte SHA-256 du certificat",
    label_edit_cert_fp: 'Empreinte SHA-256 du certificat :',
    label_edit_proxy_auth: "🔑 Activer l\'authentification proxy",
    label_edit_auth_token: 'Token Auth Proxy :',
    label_edit_auth_user: "Nom d\'utilisateur Proxy :",
    label_edit_auth_pass: 'Mot de passe Proxy :',
    label_edit_dns_servers: 'Serveurs DNS (séparés par des virgules) :',
    label_edit_dns_domain: 'Domaine DNS (Tunnel Domain) :',
    label_edit_dns_type: "Type d\'enregistrement DNS :",
    label_edit_dns_psk: 'PSK du tunnel DNS :',
    label_edit_dns_marker: 'Marqueur de tunnel :',
    error_field_required: 'Champ obligatoire',
    error_invalid_server_name: 'Le nom du serveur ne peut pas contenir d\'espaces',
    error_invalid_fingerprint: 'Empreinte SHA-256 invalide (64 caractères hex, deux-points optionnels)',
    error_invalid_marker: 'Le marqueur ne peut pas contenir d\'espaces (32 caractères max)',
    error_icmp_psk: 'PSK ICMP requis (ou mot de passe SSH en secours)',
    error_icmp_magic: 'Le nombre magique doit être 8 chiffres hex ou préfixé 0x',
    error_kcp_password: 'Le mot de passe KCP est obligatoire',
    label_edit_kcp_pass: 'Mot de passe KCP :',
    label_edit_kcp_crypt: 'Chiffrement KCP :',
    label_edit_kcp_data_shards: 'Data Shards (Fragments de données) :',
    label_edit_kcp_parity_shards: 'Parity Shards (Fragments de parité) :',
    label_edit_kcp_nodelay: 'Activer le mode KCP NoDelay à faible latence',
    label_kcp_mode: 'Mode KCP (fast = défaut) :',
    label_edit_kcp_mode: 'Mode KCP (fast = défaut) :',
    label_kcp_sndwnd: "Fenêtre d'émission (0 = 128 défaut) :",
    label_kcp_rcvwnd: 'Fenêtre de réception (0 = 512 défaut) :',
    label_kcp_mtu: 'MTU (0 = 1350 défaut) :',
    label_kcp_nocomp: 'Compression Snappy :',
    label_kcp_smuxver: 'Version SMUX (0 = 2 défaut) :',
    label_kcp_keepalive: 'KeepAlive secondes (0 = 10 défaut) :',
    opt_kcp_mode_fast: 'Fast (défaut)',
    opt_kcp_mode_normal: 'Normal',
    opt_kcp_mode_fast2: 'Fast2',
    opt_kcp_mode_fast3: 'Fast3',
    opt_kcp_nocomp_off: 'Compression activée',
    opt_kcp_nocomp_on: 'Compression désactivée',
    label_edit_udp_custom_psk: 'UDP Custom PSK :',
    label_edit_udp_custom_magic: 'En-tête Magic (exactement 4 octets UTF-8) :',
    label_edit_dns_edns0: 'EDNS0 (réponses 1232 octets, doit correspondre au serveur)',
    label_edit_udp_custom_sockets: 'Sockets UDP (0 = par défaut 1) :',
    label_edit_udp_custom_paths: 'Chemins UDP distants (0 = 32 par défaut) :',
    label_edit_udp_custom_send_window: 'Fenêtre d\'envoi (0 = par défaut 256) :',
    label_edit_xhttp_chunk: 'Taille de chunk Ko (0 = par défaut 256, plage 16-900) :',
    label_edit_xhttp_stream_mode: 'Mode de flux XHTTP :',
    label_edit_bind_interface: 'Interface liée (ex. wlan0, vide = par défaut) :',
    label_edit_outbound_network: 'Interface réseau sortante (Verrouillage strict) :',
    note_edit_outbound_network: 'Auto suit le réseau physique par défaut ; les options spécifiques verrouillent strictement le trafic sans repli.',
    outbound_net_auto: 'Auto (suivre le réseau par défaut)',
    outbound_net_cellular: 'Données mobiles',
    outbound_net_wifi: 'Wi-Fi',
    outbound_net_ethernet: 'Ethernet / Filaire',
    outbound_net_usb: 'Réseau USB',
    outbound_net_unsupported: 'Non pris en charge sur cet appareil',
    webdav_title: '☁️ Sauvegarde cloud WebDAV',
opt_tunnel_raw: 'RAW (TCP direct, TLS optionnel)',
opt_tunnel_websocket: 'WebSocket (TLS optionnel)',
opt_tunnel_webtransport: 'WebTransport',
label_tunnel_tls: '🔒 Chiffrement TLS',
    label_webdav_url: 'URL WebDAV (sauvegardes dans le dossier Stun) :',
    label_webdav_user: 'Compte :',
    label_webdav_pass: 'Mot de passe / mot de passe applicatif :',
    label_webdav_pin: 'Code PIN de sauvegarde (lettres/chiffres, 4 min.) :',
    label_webdav_auto: 'Sauvegarde auto quotidienne :',
    label_webdav_last: 'Dernière sauvegarde :',
    label_webdav_last_sync: 'Dernière synchronisation :',
    label_webdav_interval: 'Intervalle de sauvegarde auto (heures) :',
    label_webdav_sync_mode: 'Mode de synchronisation :',
    label_webdav_prefix: 'Préfixe de sauvegarde (facultatif) :',
    helper_webdav_prefix: 'Avec ht2 → dossiers nommés ht2_20261006-173300 ; les anciennes sauvegardes restent en place mais sont masquées tant que le préfixe est défini',
    label_webdav_sections: 'Contenu synchronisé :',
    webdav_section_profiles: 'Données des nœuds',
    webdav_section_settings: 'Réglages globaux',
    webdav_section_subscription: 'Abonnements',
    webdav_section_subscription_usage: 'Trafic des abonnements',
    webdav_section_locked: '(toujours)',
    opt_webdav_auto_off: 'Désactivé',
    opt_webdav_auto_on: 'Activé',
    opt_webdav_sync_upload: 'Envoi uniquement',
    opt_webdav_sync_download: 'Réception uniquement',
    opt_webdav_sync_both: 'Bidirectionnel',
    btn_webdav_backup: '☁️ Sauvegarder maintenant',
    btn_webdav_sync: '☁️ Synchroniser maintenant',
    btn_webdav_save: '💾 Enregistrer la config',
    btn_webdav_restore: '📥 Restaurer depuis le cloud',
    webdav_saved: '✓ Configuration WebDAV enregistrée',
    webdav_sync_ok: '✓ Synchronisation terminée ({detail})',
    webdav_sync_pulled: '{count} éléments récupérés',
    webdav_sync_uptodate: 'À jour',
    webdav_sync_failed: '✕ Échec de la synchronisation',
    webdav_backup_ok: '✓ Sauvegarde WebDAV terminée ({count} nœuds ; {sections})',
    webdav_backup_ok_plain: '✓ Sauvegarde WebDAV terminée ({count} nœuds)',
    webdav_pin_too_short: 'Le PIN de sauvegarde doit contenir au moins 4 caractères',
    webdav_restore_ok: '✓ {count} nœuds restaurés depuis WebDAV',
    webdav_restore_ok_full: '✓ {count} nœuds et {sections} restaurés depuis WebDAV',
    webdav_picker_title: '📥 Choisir une sauvegarde à restaurer',
    webdav_no_backups: 'Aucune sauvegarde sur ce serveur',
    webdav_restore_confirm: 'Restaurer depuis le cloud les nœuds (fusion par id) et les réglages globaux (hors code PIN de sauvegarde) ? Continuer ?',
    opt_tunnel_icmp: 'ICMP Custom (SSH-over-ICMP)',
    label_icmp_psk: 'PSK (clé pré-partagée) :',
    label_icmp_magic: 'Magic (8 caractères hex, vide = défaut) :',
    ph_icmp_custom_magic: 'vide = valeur par défaut (8 hex ou 0x)',
    label_icmp_family: 'Famille IP :',
    label_icmp_mtu: 'Mode MTU :',
    label_icmp_max_payload: 'Charge utile max (0 = défaut) :',
    label_icmp_pace: 'Interval d\'émission ms (0 = défaut) :',
    label_icmp_id_range: 'Pool d\'ID echo (ex. 1000-1999) :',
    opt_icmp_family_auto: 'Auto',
    opt_icmp_family_v4: 'IPv4',
    opt_icmp_family_v6: 'IPv6',
    opt_icmp_mtu_probe: 'Probe',
    opt_icmp_mtu_auto: 'Auto',
    opt_icmp_mtu_fixed: 'Fixe',
    webdav_failed_generic: '✕ Échec de l\'opération WebDAV',
    opt_stream_auto: 'Auto (streaming avec repli par polling)',
    opt_stream_stream: 'Stream (streaming forcé)',
    opt_stream_poll: 'Poll (polling forcé)',
    label_edit_heartbeat_interval: 'Intervalle de heartbeat ms (0 = par défaut 25000) :',
    label_edit_dns_override: '🌐 Activer le DNS et le routage dédiés pour ce nœud',
    label_edit_remote_dns: 'DNS distant dédié :',
    label_edit_local_dns: 'DNS local dédié :',
    label_edit_udpgw_version: 'Moteur UDPGW dédié :',
    label_edit_udpgw_addr: 'Adresse UDPGW dédiée :',
    label_edit_geosite_direct: 'Balises directes GeoSite :',
    label_edit_geoip_direct: 'Balises directes GeoIP :',
    label_edit_app_override: "🔀 Activer le tunneling d\'application dédié pour ce nœud",
    node_mode_disallow: '🚫 <b>Mode Contournement</b> (Contourner les applications sélectionnées)',
    node_mode_allow: '🚀 <b>Mode Proxy</b> (Uniquement pour les applications sélectionnées)',
    btn_save_node_edit: '💾 Enregistrer le nœud',
    filter_title: '🔀 Tunneling d\'applications global',
    btn_save_filter: '💾 Enregistrer uniquement le filtrage',
    mode_disallow: '🚫 <b>Mode Contournement</b> (Contourner les applications sélectionnées)',
    mode_allow: '🚀 <b>Mode Proxy</b> (Uniquement pour les applications sélectionnées)',
    search_placeholder: 'Rechercher une application ou un package...',
    btn_select_all: 'Tout sélectionner / désélectionner',
    loading_apps: 'Chargement des applications...',
    no_apps: 'Aucune application trouvée',
    filter_save_success: '✓ Paramètres de tunneling enregistrés !',
    filter_save_failed: '✕ Échec de l\'enregistrement, veuillez réessayer.',
    filter_status_allow: 'Mode Proxy ({count} apps)',
    filter_status_disallow: 'Mode Contournement ({count} apps)',
    btn_save_all_settings: '💾 Enregistrer tous les paramètres',
    settings_core_title: '🚀 Mode de service et réseau principal',
    label_service_mode: 'Mode de service :',
    opt_mode_vpn: 'Mode VPN (Standard)',
    opt_mode_tproxy: 'Mode Proxy transparent (TProxy)',
    label_log_level: 'Niveau de journal :',
    opt_log_debug: 'DEBUG (Débogage détaillé)',
    opt_log_info: 'INFO (Normal - Recommandé)',
    opt_log_warn: 'WARN (Avertissements uniquement)',
    opt_log_error: 'ERROR (Erreurs uniquement)',
    label_remote_dns: 'Serveur DNS distant :',
    label_local_dns: 'Serveur DNS local :',
    settings_udpgw_title: '📡 Passerelle UDP (UDPGW)',
    label_udpgw_version: 'Moteur UDPGW :',
    opt_udpgw_tun2proxy: 'tun2proxy (Rust haute performance - Par défaut)',
    opt_udpgw_badvpn: 'badvpn (Compatibilité héritée)',
    label_udpgw_addr: 'Adresse UDPGW :',
    label_udpgw_max_sessions: 'Sessions UDP max. :',
    helper_udpgw_max_sessions: '0 = 1024 par défaut',
    label_udpgw_idle_timeout: 'Inactivité UDP (s) :',
    helper_udpgw_idle_timeout: '0 = 60 s par défaut',
    settings_geodata_title: '🌐 Données géographiques et routage direct',
    btn_update_geodata: '🔄 Mettre à jour GeoData',
    label_geosite_direct: 'Balises directes GeoSite :',
    label_geoip_direct: 'Balises directes GeoIP :',
    label_geosite_url: 'URL de la base GeoSite :',
    label_geoip_url: 'URL de la base GeoIP :',
    label_update_interval: 'Intervalle de mise à jour (secondes) :',
    label_last_update: 'Dernière mise à jour :',
    never_updated: 'Jamais mis à jour',
    geodata_updating: 'Mise à jour de GeoData...',
    geodata_update_success: '✓ GeoData mis à jour avec succès !',
    geodata_update_failed: '✕ Échec de la mise à jour de GeoData.',
    settings_system_title: '🔔 Système et notifications',
    label_show_speed: 'Afficher la vitesse en direct dans la notification',
    settings_title: '🛡️ Sécurité de la console Web et Token',
    auth_mode_0_title: '<b>🎲 Aléatoire à chaque démarrage (Random on Start)</b>',
    auth_mode_0_desc: 'Sécurité maximale. Génère un nouveau token à chaque redémarrage.',
    auth_mode_1_title: '<b>🔒 Token fixe / Permanent (Fixed Once / Permanent)</b>',
    auth_mode_1_desc: 'Token permanent, idéal pour les favoris et raccourcis d\'écran d\'accueil.',
    auth_mode_2_title: '<b>✏️ Mot de passe personnalisé (Custom Token)</b>',
    auth_mode_2_desc: 'Définissez votre propre mot de passe (ex. foxvpn, 888888).',
    auth_mode_3_title: '<b>🌐 Désactiver l\'authentification (LAN ouvert)</b>',
    auth_mode_3_desc: 'Accès direct sans paramètre ?token= sur le réseau Wi-Fi local.',
    custom_token_label: 'Token personnalisé :',
    custom_token_placeholder: 'Entrez un mot de passe (ex. 123456)',
    current_url_label: '🔗 URL d\'accès Web active',
    btn_copy_url: "📋 Copier l\'URL",
    url_copied: '✓ URL copiée dans le presse-papiers !',
    settings_save_success: '✓ Tous les paramètres ont été enregistrés !',
    settings_group_save_success: '✓ Ce groupe de paramètres a été enregistré.',
    btn_save_group: 'Enregistrer le groupe',
    socks5_auth_pair_required: 'Renseignez le nom d’utilisateur et le mot de passe SOCKS5, ou laissez les deux champs vides.',
    settings_save_failed: '✕ Échec de l\'enregistrement.',
    btn_autoscroll_on: '⬇ Défilement auto : OUI',
    btn_autoscroll_off: '⬇ Défilement auto : NON',
    btn_copy_logs: '📋 Copier les journaux',
    btn_clear_logs: '🗑 Effacer',
    logs_copied: '✓ Journaux copiés dans le presse-papiers !',
    vpn_connected: '✓ Connecté (Appuyer pour déconnecter)',
    vpn_disconnected: 'Déconnecté (Appuyer pour connecter)',
    vpn_connecting: '⚡ Connexion...',
    lines_unit: ' lignes',
    toast_read_file_failed: '✕ Échec de la lecture du fichier',
    badge_encrypted_detected: '🔒 Données chiffrées détectées (PIN requis)',
    badge_plain_detected: '✓ Configuration en texte clair chargée ({count} nœud(s))',
    err_empty_content: '✕ Le contenu de l\'importation ne peut pas être vide',
    err_pin_required: '✕ Données chiffrées détectées, veuillez saisir le code PIN',
    err_invalid_pin: '✕ Code PIN invalide ou échec du déchiffrement',
    err_invalid_format: '✕ Format de configuration de nœud non reconnu',

    // Paramètres MCP & Tableau de bord
    settings_mcp_title: '🤖 Model Context Protocol (MCP) Serveur agent IA',
    label_mcp_enable: 'Activer le serveur agent MCP IA',
    desc_mcp_enable: 'Permet à Claude Desktop, Cursor, Gemini et d\'autres agents IA de contrôler à distance cet appareil via MCP ou Gemini Function Calling',
    label_mcp_port: 'Port du service MCP unifié (HTTP/HTTPS) :',
    label_mcp_auth_mode: 'Mode d\'authentification d\'accès MCP :',
    opt_mcp_auth_none: '🟢 Sans auth (accès LAN ouvert)',
    opt_mcp_auth_apikey: '🔑 Clé API (Bearer Token)',
    opt_mcp_auth_basic: '👤 HTTP Basic (identifiant & mot de passe)',
    opt_mcp_auth_oauth: '🛡️ OAuth 2.0 (Token / Code grant)',
    label_mcp_secret: 'Clé secrète / accès MCP :',
    mcp_secret_placeholder: "Laisser vide pour sans auth ou clé par défaut",
    label_mcp_api_key: "Clé API / jeton Bearer :",
    label_mcp_basic_user: "Nom d’utilisateur HTTP Basic :",
    label_mcp_basic_pass: "Mot de passe HTTP Basic :",
    label_mcp_oauth_client_id: "ID client OAuth :",
    label_mcp_oauth_client_secret: "Secret client OAuth :",
    mcp_api_key_placeholder: "Saisir la clé API",
    mcp_basic_user_placeholder: "admin",
    mcp_basic_pass_placeholder: "Saisir le mot de passe HTTP Basic",
    mcp_oauth_client_id_placeholder: "stun-client",
    mcp_oauth_client_secret_placeholder: "Saisir le secret client OAuth",

    show_password: "Afficher le mot de passe",
    hide_password: "Masquer le mot de passe",
        socks5_auth_reveal_failed: "Impossible d’afficher le mot de passe SOCKS5. Vérifiez l’authentification et réessayez.",

    // Maintien actif & arrière-plan
    // La console web est un simple objet dans le processus applicatif : si le processus est
    // tué, elle disparaît. Ces deux interrupteurs sont les moyens de la ramener.
    settings_keepalive_title: '🔋 Maintien actif & arrière-plan',
    label_ka_foreground: 'Télécommande en permanence',
    desc_ka_foreground: "Démarre un service en premier plan pour maintenir le processus en priorité avant-plan : après la fermeture de l'interface, la console web ainsi que la télécommande Bluetooth et LAN restent accessibles (notification permanente).",
    label_ka_magisk: 'Maintien au démarrage Magisk service.d',
    desc_ka_magisk: "Écrit un script de maintien dans /data/adb/service.d : lance Stun au démarrage et le relance si le processus est tué, afin que la console reste toujours accessible. Nécessite root.",
    label_ka_shizuku: 'Maintien via Shizuku (sans root)',
    desc_ka_shizuku: "Vérifie toutes les 15 minutes : relance la console si le processus a été tué et réaffirme via Shizuku la liste d'exemption de batterie pour éviter que Doze ne la bride. Nécessite Shizuku en cours d'exécution.",
    label_ka_boot_autostart: 'Démarrer la console Web en arrière-plan au démarrage',
    desc_ka_boot_autostart: 'Après le démarrage de l’appareil et le déverrouillage, le service de la console Web sera relancé en arrière-plan. L’interface de Stun TV ne sera pas ouverte. Les restrictions de démarrage automatique de l’appareil peuvent bloquer cette tentative.',
    ka_boot_autostart_active: '● Activé ; la console Web sera relancée en arrière-plan au prochain démarrage',
    ka_boot_autostart_pending: '● Activé ; prend effet après un premier démarrage de la console Web',
    ka_boot_autostart_off: '○ Désactivé',
    label_ka_proxy_boot_autostart: "Démarrer le service proxy au démarrage",
    desc_ka_proxy_boot_autostart: "Après le démarrage et le déverrouillage, lancer le proxy avec le dernier nœud sélectionné et le mode de service actuel. Le VPN nécessite une autorisation préalable ; TProxy nécessite un accès root fonctionnel. L’interface de l’application ne s’ouvrira pas.",
    ka_proxy_boot_autostart_on: "● Activé ; le service proxy sera lancé au prochain démarrage",
    ka_proxy_boot_autostart_off: "○ Désactivé",
    ka_proxy_boot_result_never: "Pas encore tenté au démarrage",
    ka_proxy_boot_result_waiting_for_boot: "En attente du prochain démarrage",
    ka_proxy_boot_result_waiting_for_unlock: "En attente du déverrouillage de l’appareil",
    ka_proxy_boot_result_no_node_selected: "Aucun nœud sélectionné",
    ka_proxy_boot_result_vpn_consent_required: "Autorisation VPN absente ; réautorisez-la sur l’appareil",
    ka_proxy_boot_result_unsupported_mode: "Le mode proxy sélectionné ne prend pas en charge le démarrage automatique",
    ka_proxy_boot_result_requested: "Demande envoyée ; en attente du démarrage du service",
    ka_proxy_boot_result_start_rejected: "Le système a refusé le démarrage ; vérifiez les restrictions en arrière-plan",
    ka_proxy_boot_result_foreground_failed: "Impossible de promouvoir le service au premier plan ; consultez les journaux système Android",
    ka_proxy_boot_result_foreground_started: "Service de premier plan démarré ; vérifiez la connexion du tunnel",
    ka_proxy_boot_result_root_unavailable: "Accès root indisponible ; TProxy ne peut pas démarrer",
    ka_enabled: 'Maintien activé',
    ka_disabled: 'Maintien désactivé',
    ka_fail_generic: "Échec de l'opération, état de l'appareil inchangé",
    ka_fail_no_root: 'Aucune permission root, impossible d’écrire dans service.d',
    ka_fail_script_write_failed: "Échec de l'écriture du script de maintien (SELinux ou une politique root l'a peut-être bloqué)",
    ka_fail_shizuku_not_running: "Shizuku n'est pas démarré — lancez d'abord Shizuku",
    ka_fail_shizuku_no_permission: "Permission Shizuku non accordée — ouvrez Stun sur l'appareil pour l'accorder",
    ka_foreground_active: '● Maintien en cours, la télécommande reste accessible',
    ka_foreground_off: "○ Désactivé (la télécommande disparaît avec le processus quand l'interface est fermée)",
    ka_magisk_active: '● Script installé, lancement automatique au démarrage',
    ka_magisk_off: '○ Désactivé',
    ka_magisk_script_lost: "⚠ L'interrupteur est activé mais le script a disparu (un flash ou une restauration efface /data/adb) — désactivez puis réactivez pour réinstaller",
    ka_no_root: '○ Pas de root, activation impossible',
    ka_shizuku_active: '● Maintien activé',
    ka_shizuku_ready: 'Shizuku prêt',
    ka_shizuku_no_perm: 'Shizuku non autorisé',
    ka_shizuku_stopped: "Shizuku n'est pas démarré",
    subscription_title: '📡 Abonnement',
    subscription_url_placeholder: 'https://example.com/sub ou lien d\'abonnement',
    btn_sub_sync: '🔄 Synchroniser maintenant',
    label_sub_last_sync: 'Dernière synchro : ',
    sub_never_synced: 'Jamais synchronisé',
    subscription_syncing: 'Synchronisation...',
    subscription_sync_success: '✓ Abonnement synchronisé, {count} nœuds importés',
    subscription_sync_error: '✕ Échec de la synchronisation : {msg}',
    subscription_url_empty: '✕ Veuillez saisir un lien d\'abonnement',
    subscription_pin_hint: 'PIN (optionnel, pour abonnement chiffré)',
    subscription_pin_short: 'PIN',
    subscription_pin_required: '✕ Cet abonnement est chiffré par PIN. Saisissez le PIN',
    subscription_pin_invalid: '✕ PIN incorrect ou échec du déchiffrement',
    subscription_add: '➕ Ajouter un abonnement',
    subscription_sync_partial: '✓ {ok}/{total} abonnements synchronisés, {count} nœuds importés',

    socks5_auth_title: "🔐 Authentification SOCKS5 locale",
    socks5_auth_desc: "Protège le proxy SOCKS5 local de l'appareil. Les identifiants sont générés aléatoirement au premier démarrage et utilisés automatiquement par le moteur de tunnel et les sondes de sortie. Videz les deux champs et enregistrez pour désactiver l'authentification ; ***** signifie conserver le mot de passe actuel.",
    socks5_auth_user_label: "Nom d'utilisateur :",
    socks5_auth_pass_label: "Mot de passe :",
    socks5_auth_user_placeholder: "Nom d'utilisateur (vider les deux champs pour désactiver l'authentification)",
    socks5_auth_pass_placeholder: "***** = Conserver le mot de passe actuel",
    btn_socks5_auth_regen: "🎲 Régénérer les identifiants",
    edit_dns_psk_placeholder: "Laisser vide = anonyme ; doit correspondre au serveur",
    edit_dns_marker_placeholder: "Laisser vide = valeur par défaut ; doit correspondre aux deux côtés",
    opt_udp_mtu_auto: "Auto (par défaut)",
    opt_udp_mtu_on: "Activé (forcé)",
    opt_udp_mtu_off: "Désactivé (MaxPkt fixe)",
    opt_log_all: "ALL (tous les journaux)",
  }
};

function t(key, params = {}) {
  const dict = I18N[currentLang] || I18N['en'] || I18N['zh-CN'];
  let str = dict[key] || (I18N['en'] && I18N['en'][key]) || key;
  for (const [k, v] of Object.entries(params)) {
    str = str.replace(new RegExp('\\{' + k + '\\}', 'g'), v);
  }
  return str;
}

function showToast(msg) {
  const box = document.getElementById('toast-box');
  const toast = document.createElement('div');
  toast.className = 'toast-item';
  toast.textContent = msg;
  box.appendChild(toast);
  setTimeout(() => {
    toast.style.transition = 'opacity .3s, transform .3s';
    toast.style.opacity = '0';
    toast.style.transform = 'translateY(10px)';
    setTimeout(() => {
      if (box.contains(toast)) box.removeChild(toast);
    }, 300);
  }, 2800);
}

function copyToClipboard(text) {
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(text);
  } else {
    const textArea = document.createElement("textarea");
    textArea.value = text;
    textArea.style.position = "fixed";
    textArea.style.left = "-9999px";
    textArea.style.top = "0";
    document.body.appendChild(textArea);
    textArea.focus();
    textArea.select();
    try {
      document.execCommand('copy');
    } catch (err) {
      console.error('Fallback copy failed', err);
    }
    document.body.removeChild(textArea);
  }
}

const CONNECTION_ICON_PATHS = {
  globe: '<circle cx="12" cy="12" r="9"></circle><path d="M3 12h18M12 3a15 15 0 0 1 0 18M12 3a15 15 0 0 0 0 18"></path>',
  route: '<path d="M4 6h5l3 6h8M4 18h5l3-6"></path><circle cx="4" cy="6" r="1.5"></circle><circle cx="20" cy="12" r="1.5"></circle><circle cx="4" cy="18" r="1.5"></circle>',
  upload: '<path d="M12 16V4m-5 5 5-5 5 5M5 20h14"></path>',
  download: '<path d="M12 4v12m-5-5 5 5 5-5M5 20h14"></path>',
  clock: '<circle cx="12" cy="12" r="9"></circle><path d="M12 7v5l3 2"></path>',
  building: '<rect x="4" y="3" width="16" height="18" rx="1"></rect><path d="M8 7h2m4 0h2M8 11h2m4 0h2M8 15h2m4 0h2M10 21v-3h4v3"></path>',
  warning: '<path d="M12 3 2.8 20h18.4L12 3Z"></path><path d="M12 9v4m0 3h.01"></path>',
  database: '<ellipse cx="12" cy="5" rx="8" ry="3"></ellipse><path d="M4 5v14c0 1.7 3.6 3 8 3s8-1.3 8-3V5M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3"></path>',
  pin: '<path d="M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 1 1 16 0Z"></path><circle cx="12" cy="10" r="2.5"></circle>',
  traffic: '<path d="M4 20V11m5 9V5m6 15V8m5 12V3"></path>',
  refresh: '<path d="M20 7v5h-5M4 17v-5h5"></path><path d="M5.5 9A7 7 0 0 1 18 6l2 2M4 16l2 2a7 7 0 0 0 12.5-3"></path>',
  first: '<path d="M5 5v14M19 5l-9 7 9 7z"></path>',
  previous: '<path d="m15 5-7 7 7 7"></path>',
  next: '<path d="m9 5 7 7-7 7"></path>',
  last: '<path d="M19 5v14M5 5l9 7-9 7z"></path>'
};
function connectionIconSvg(name) {
  const paths = CONNECTION_ICON_PATHS[name];
  return paths ? '<svg class="connection-icon-svg" viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">' + paths + '</svg>' : '';
}

function setConnectionLabel(id, key, iconName) {
  const element = document.getElementById(id);
  if (!element) return;
  const icon = document.createElement('span');
  icon.className = 'conntrack-label-icon';
  icon.innerHTML = connectionIconSvg(iconName);
  const label = document.createElement('span');
  label.textContent = t(key);
  element.textContent = '';
  element.appendChild(icon);
  element.appendChild(label);
}

function applyI18n() {
  document.title = t('page_title');
  document.getElementById('theme-btn').title = t('theme_toggle_title');
  const initialVpnText = document.getElementById('vpn-text');
  if (initialVpnText) initialVpnText.textContent = t('vpn_disconnected');
  const initialSelectedNode = document.getElementById('stat-selected-node');
  if (initialSelectedNode) initialSelectedNode.textContent = t('stat_unselected');
  const initialFilterStatus = document.getElementById('stat-filter');
  if (initialFilterStatus) initialFilterStatus.textContent = t('stat_not_configured');
  const initialPageInfo = document.getElementById('conns-page-info');
  if (initialPageInfo) initialPageInfo.textContent = t('pagination_info', {page: 1, totalPages: 1, total: 0});
  const initialLastUpdate = document.getElementById('display-last-update');
  if (initialLastUpdate) initialLastUpdate.textContent = t('never_updated');

  document.getElementById('t-tab-overview').textContent = t('tab_overview');
  document.getElementById('t-tab-profiles').textContent = t('tab_profiles');
  document.getElementById('t-tab-conntrack').textContent = t('tab_conntrack');
  document.getElementById('t-tab-settings').textContent = t('tab_settings');
  if (document.getElementById('t-tab-mcp')) document.getElementById('t-tab-mcp').textContent = t('tab_mcp');
  document.getElementById('t-tab-logs').textContent = t('tab_logs');
  if (document.getElementById('t-tab-crashes')) document.getElementById('t-tab-crashes').textContent = t('tab_crashes');
  const crashTypeSel = document.getElementById('select-crash-type');
  if (crashTypeSel) {
    for (const opt of crashTypeSel.options) {
      const key = opt.value === 'jvm' ? 'crash_type_jvm'
        : opt.value === 'go_panic' ? 'crash_type_go' : 'crash_type_all';
      opt.textContent = t(key);
    }
    // 语言切换发生在崩溃列表已渲染之后时，重画一次让类型标签同步（数据不变，纯重渲染）。
    if (currentTab === 'crashes') renderCrashes();
  }

  document.getElementById('t-stat-selected').textContent = t('stat_selected');
  document.getElementById('t-stat-speed').textContent = t('stat_speed');
  document.getElementById('t-stat-total').textContent = t('stat_total');
  document.getElementById('t-stat-filter').textContent = t('stat_filter');

  // 服务端 Banner 卡片
  const bannerTitleEl = document.getElementById('t-server-banner-title');
  if (bannerTitleEl) bannerTitleEl.textContent = t('server_banner_title');
  const bannerVerEl = document.getElementById('server-banner-version');
  if (bannerVerEl) bannerVerEl.title = t('server_banner_version_label');

  setConnectionLabel('t-stat-active-conns', 'stat_active_conns', 'globe');
  setConnectionLabel('t-stat-total-conns', 'stat_total_conns', 'traffic');
  setConnectionLabel('t-stat-route-hit-rate', 'stat_route_hit_rate', 'route');
  setConnectionLabel('t-conntrack-title', 'conntrack_title', 'route');
  setConnectionLabel('t-domain-ranking-title', 'domain_ranking_title', 'globe');
  document.getElementById('conns-search').placeholder = t('search_conns_placeholder');
  setConnectionLabel('t-btn-refresh-conns', 'btn_refresh', 'refresh');
  setConnectionLabel('t-btn-page-first', 'btn_page_first', 'first');
  setConnectionLabel('t-btn-page-prev', 'btn_page_prev', 'previous');
  setConnectionLabel('t-btn-page-next', 'btn_page_next', 'next');
  setConnectionLabel('t-btn-page-last', 'btn_page_last', 'last');
  document.getElementById('th-target').textContent = t('th_target');
  const conntrackDomainNote = document.getElementById('t-conntrack-domain-note');
  if (conntrackDomainNote) conntrackDomainNote.textContent = t('conntrack_domain_note');
  const conntrackGeoNote = document.getElementById('t-conntrack-geo-note');
  if (conntrackGeoNote) conntrackGeoNote.textContent = t('conntrack_geo_note');
  document.getElementById('th-proxy').textContent = t('th_proxy');
  document.getElementById('th-traffic').textContent = t('th_traffic');
  document.getElementById('th-duration').textContent = t('th_duration');

  document.getElementById('t-btn-page-first').textContent = t('btn_page_first');
  document.getElementById('t-btn-page-prev').textContent = t('btn_page_prev');
  document.getElementById('t-btn-page-next').textContent = t('btn_page_next');
  document.getElementById('t-btn-page-last').textContent = t('btn_page_last');

  document.getElementById('t-quick-profiles').textContent = t('quick_profiles');
  document.getElementById('t-btn-manage-all').textContent = t('btn_manage_all');
  const btnQuickTest = document.getElementById('t-btn-quick-test-latency');
  if (btnQuickTest) btnQuickTest.textContent = t('btn_test_latency_all');
  
  document.getElementById('t-profiles-title').textContent = t('profiles_title');
  const btnTestAll = document.getElementById('t-btn-test-latency-all');
  if (btnTestAll) btnTestAll.textContent = t('btn_test_latency_all');
  document.getElementById('t-btn-add-profile').textContent = t('btn_add_profile');
  document.getElementById('t-btn-export-backup').textContent = t('btn_export_backup');

  // Subscription
  const subTitle = document.getElementById('t-subscription-title');
  if (subTitle) subTitle.textContent = t('subscription_title');
  const subSyncBtn = document.getElementById('t-btn-sub-sync');
  if (subSyncBtn) subSyncBtn.textContent = t('btn_sub_sync');
  document.querySelectorAll('#subscription-list .sub-row-url').forEach(el => { el.placeholder = t('subscription_url_placeholder'); });
  document.querySelectorAll('#subscription-list .sub-row-pin').forEach(el => { el.placeholder = t('subscription_pin_short'); el.title = t('subscription_pin_hint'); });
  const subAddBtn = document.getElementById('t-btn-sub-add');
  if (subAddBtn) subAddBtn.textContent = t('subscription_add');

  const tlsToggleLabel = document.getElementById('t-label-edit-tls');
  if (tlsToggleLabel) tlsToggleLabel.textContent = t('label_tunnel_tls');

  // WebDAV
  const wdTitle = document.getElementById('t-webdav-title');
  if (wdTitle) wdTitle.textContent = t('webdav_title');
  // 「上次备份/上次同步」与主按钮文案跟模式走，不在这张静态表里 —— 由 renderWebDavModeTexts() 画
  [['t-label-webdav-url','label_webdav_url'],['t-label-webdav-user','label_webdav_user'],
   ['t-label-webdav-pass','label_webdav_pass'],['t-label-webdav-pin','label_webdav_pin'],
   ['t-label-webdav-auto','label_webdav_auto'],
   ['t-label-webdav-interval','label_webdav_interval'],
   ['t-label-webdav-sync-mode','label_webdav_sync_mode'],
   ['t-label-webdav-prefix','label_webdav_prefix'],
   ['t-helper-webdav-prefix','helper_webdav_prefix'],
   ['t-label-webdav-sections','label_webdav_sections'],
   ['t-webdav-section-profiles','webdav_section_profiles'],
   ['t-webdav-section-settings','webdav_section_settings'],
   ['t-webdav-section-subscription','webdav_section_subscription'],
   ['t-webdav-section-usage','webdav_section_subscription_usage'],
   ['t-webdav-section-locked','webdav_section_locked'],
   ['t-btn-webdav-save','btn_webdav_save'],
   ['t-btn-webdav-restore','btn_webdav_restore']].forEach(([id, key]) => {
    const el = document.getElementById(id);
    if (el) el.textContent = t(key);
  });
  const autoOff = document.getElementById('opt-webdav-auto-off');
  if (autoOff) autoOff.textContent = t('opt_webdav_auto_off');
  const autoOn = document.getElementById('opt-webdav-auto-on');
  if (autoOn) autoOn.textContent = t('opt_webdav_auto_on');
  renderWebDavModeTexts();
  const subLastSyncLabel = document.getElementById('t-label-sub-last-sync');
  if (subLastSyncLabel) subLastSyncLabel.textContent = t('label_sub_last_sync');
  updateSubscriptionLastSyncDisplay(null);

  // Settings
  document.getElementById('t-btn-save-all-settings').textContent = t('btn_save_all_settings');
  document.querySelectorAll('[data-settings-save-group]').forEach(btn => { btn.textContent = '💾 ' + t('btn_save_group'); });
  document.getElementById('t-settings-core-title').textContent = t('settings_core_title');
  document.getElementById('t-label-service-mode').textContent = t('label_service_mode');
  document.getElementById('opt-mode-vpn').textContent = t('opt_mode_vpn');
  document.getElementById('opt-mode-tproxy').textContent = t('opt_mode_tproxy');
  document.getElementById('t-label-log-level').textContent = t('label_log_level');
  document.getElementById('opt-log-debug').textContent = t('opt_log_debug');
  document.getElementById('opt-log-info').textContent = t('opt_log_info');
  document.getElementById('opt-log-warn').textContent = t('opt_log_warn');
  document.getElementById('opt-log-error').textContent = t('opt_log_error');
  document.getElementById('t-label-remote-dns').textContent = t('label_remote_dns');
  document.getElementById('t-label-local-dns').textContent = t('label_local_dns');

  document.getElementById('t-settings-udpgw-title').textContent = t('settings_udpgw_title');
  document.getElementById('t-label-udpgw-version').textContent = t('label_udpgw_version');
  document.getElementById('opt-udpgw-tun2proxy').textContent = t('opt_udpgw_tun2proxy');
  document.getElementById('opt-udpgw-badvpn').textContent = t('opt_udpgw_badvpn');
  document.getElementById('t-label-udpgw-addr').textContent = t('label_udpgw_addr');
  document.getElementById('t-label-udpgw-max-sessions').textContent = t('label_udpgw_max_sessions');
  document.getElementById('t-label-udpgw-idle-timeout').textContent = t('label_udpgw_idle_timeout');
  // 「0 = 引擎默认」的口径随语言变化，占位符也要走 i18n
  document.getElementById('input-udpgw-max-sessions').placeholder = t('helper_udpgw_max_sessions');
  document.getElementById('input-udpgw-idle-timeout').placeholder = t('helper_udpgw_idle_timeout');

  document.getElementById('t-settings-geodata-title').textContent = t('settings_geodata_title');
  document.getElementById('t-btn-update-geodata').textContent = t('btn_update_geodata');
  document.getElementById('t-label-geosite-direct').textContent = t('label_geosite_direct');
  document.getElementById('t-label-geoip-direct').textContent = t('label_geoip_direct');
  document.getElementById('t-label-geosite-url').textContent = t('label_geosite_url');
  document.getElementById('t-label-geoip-url').textContent = t('label_geoip_url');
  document.getElementById('t-label-update-interval').textContent = t('label_update_interval');
  document.getElementById('t-label-last-update').textContent = t('label_last_update');

  document.getElementById('t-filter-title').textContent = t('filter_title');
  document.getElementById('t-btn-save-filter').textContent = t('btn_save_filter');
  document.getElementById('t-mode-disallow').innerHTML = t('mode_disallow');
  document.getElementById('t-mode-allow').innerHTML = t('mode_allow');
  document.getElementById('app-search').placeholder = t('search_placeholder');
  document.getElementById('t-btn-select-all').textContent = t('btn_select_all');
  const appsRefreshBtn = document.getElementById('t-btn-apps-refresh');
  if (appsRefreshBtn) appsRefreshBtn.textContent = t('btn_refresh');
  document.getElementById('t-settings-system-title').textContent = t('settings_system_title');
  document.getElementById('t-label-show-speed').textContent = t('label_show_speed');

  document.getElementById('t-settings-title').textContent = t('settings_title');
  document.getElementById('t-auth-mode-0-title').innerHTML = t('auth_mode_0_title');
  document.getElementById('t-auth-mode-0-desc').textContent = t('auth_mode_0_desc');
  document.getElementById('t-auth-mode-1-title').innerHTML = t('auth_mode_1_title');
  document.getElementById('t-auth-mode-1-desc').textContent = t('auth_mode_1_desc');
  document.getElementById('t-auth-mode-2-title').innerHTML = t('auth_mode_2_title');
  document.getElementById('t-auth-mode-2-desc').textContent = t('auth_mode_2_desc');
  document.getElementById('t-auth-mode-3-title').innerHTML = t('auth_mode_3_title');
  document.getElementById('t-auth-mode-3-desc').textContent = t('auth_mode_3_desc');
  document.getElementById('t-custom-token-label').textContent = t('custom_token_label');
  document.getElementById('input-custom-token').placeholder = t('custom_token_placeholder');
  document.getElementById('t-current-url-label').textContent = t('current_url_label');
  document.getElementById('t-btn-copy-url').textContent = t('btn_copy_url');

  // Modals
  document.getElementById('t-modal-add-title').textContent = t('modal_add_title');
  document.getElementById('t-file-drop-title').textContent = t('file_drop_title');
  document.getElementById('t-file-drop-desc').textContent = t('file_drop_desc');
  document.getElementById('t-or-paste-text').textContent = t('or_paste_text');
  document.getElementById('profile-json-input').placeholder = t('import_placeholder');
  document.getElementById('t-import-pin-label').textContent = t('import_pin_label');
  document.getElementById('input-import-pin').placeholder = t('import_pin_placeholder');
  document.getElementById('pin-detected-badge').textContent = t('pin_detected_badge');
  document.getElementById('t-btn-cancel').textContent = t('btn_cancel');
  document.getElementById('t-btn-import-now').textContent = t('btn_import_now');

  const dpTitle = document.getElementById('t-webdav-picker-title');
  if (dpTitle) dpTitle.textContent = t('webdav_picker_title');
  const dpCancel = document.getElementById('t-btn-webdav-picker-cancel');
  if (dpCancel) dpCancel.textContent = t('btn_cancel');

  document.getElementById('t-modal-export-title').textContent = t('modal_export_title');
  document.getElementById('t-export-pin-label').textContent = t('export_pin_label');
  document.getElementById('input-export-pin').placeholder = t('export_pin_placeholder');
  document.getElementById('t-btn-gen-pin').textContent = t('btn_gen_pin');
  document.getElementById('t-export-result-label').textContent = t('export_result_label');
  document.getElementById('t-btn-export-cancel').textContent = t('btn_export_cancel');
  document.getElementById('t-btn-export-exec').textContent = t('btn_export_exec');
  document.getElementById('t-btn-export-copy').textContent = t('btn_export_copy');

  // Edit Modal
  document.getElementById('t-modal-edit-title').textContent = t('modal_edit_title');
  document.getElementById('t-label-edit-name').textContent = t('label_edit_name');
  document.getElementById('t-label-edit-ssh-addr').textContent = t('label_edit_ssh_addr');
  document.getElementById('t-label-edit-note').textContent = t('label_edit_note');
  document.getElementById('t-label-edit-favorite').textContent = t('label_edit_favorite');
  document.getElementById('t-label-edit-auth-type').textContent = t('label_edit_auth_type');
  document.getElementById('opt-auth-password').textContent = t('opt_auth_password');
  document.getElementById('opt-auth-key').textContent = t('opt_auth_key');
  document.getElementById('t-label-edit-user').textContent = t('label_edit_user');
  document.getElementById('t-label-edit-pass').textContent = t('label_edit_pass');
  document.getElementById('t-label-edit-key-pass').textContent = t('label_edit_key_pass');
  document.getElementById('t-label-edit-private-key').textContent = t('label_edit_private_key');
  document.getElementById('t-label-edit-tunnel-type').textContent = t('label_edit_tunnel_type');
  document.getElementById('t-label-edit-proxy-addr').textContent = t('label_edit_proxy_addr');
  document.getElementById('t-label-edit-custom-host').textContent = t('label_edit_custom_host');
  document.getElementById('t-label-edit-server-name').textContent = t('label_edit_server_name');
  document.getElementById('t-label-edit-custom-path').textContent = t('label_edit_custom_path');
  document.getElementById('t-label-edit-alpn').textContent = t('label_edit_alpn');
  document.getElementById('t-label-edit-http-payload').textContent = t('label_edit_http_payload');
  document.getElementById('t-label-edit-disable-status-check').textContent = t('label_edit_disable_status_check');
  document.getElementById('t-label-edit-verify-cert').textContent = t('label_edit_verify_cert');
  document.getElementById('t-label-edit-cert-fp').textContent = t('label_edit_cert_fp');
  document.getElementById('t-label-edit-proxy-auth').textContent = t('label_edit_proxy_auth');
  document.getElementById('t-label-edit-auth-token').textContent = t('label_edit_auth_token');
  document.getElementById('t-label-edit-auth-user').textContent = t('label_edit_auth_user');
  document.getElementById('t-label-edit-auth-pass').textContent = t('label_edit_auth_pass');
  document.getElementById('t-label-edit-dns-servers').textContent = t('label_edit_dns_servers');
  document.getElementById('t-label-edit-dns-domain').textContent = t('label_edit_dns_domain');
  document.getElementById('t-label-edit-dns-type').textContent = t('label_edit_dns_type');
  document.getElementById('t-label-edit-dns-psk').textContent = t('label_edit_dns_psk');
  document.getElementById('t-label-edit-dns-marker').textContent = t('label_edit_dns_marker');
  // ICMP labels
  const lblIcmpPsk = document.getElementById('t-label-icmp-psk');
  if (lblIcmpPsk) lblIcmpPsk.textContent = t('label_icmp_psk');
  const lblIcmpMagic = document.getElementById('t-label-icmp-magic');
  if (lblIcmpMagic) lblIcmpMagic.textContent = t('label_icmp_magic');
  const lblIcmpMtu = document.getElementById('t-label-icmp-mtu');
  if (lblIcmpMtu) lblIcmpMtu.textContent = t('label_icmp_mtu');
  const lblIcmpMaxPayload = document.getElementById('t-label-icmp-max-payload');
  if (lblIcmpMaxPayload) lblIcmpMaxPayload.textContent = t('label_icmp_max_payload');
  const lblIcmpPace = document.getElementById('t-label-icmp-pace');
  if (lblIcmpPace) lblIcmpPace.textContent = t('label_icmp_pace');
  const lblIcmpIdRange = document.getElementById('t-label-icmp-id-range');
  if (lblIcmpIdRange) lblIcmpIdRange.textContent = t('label_icmp_id_range');
  const icmpMagicInput = document.getElementById('edit-node-icmp-magic');
  if (icmpMagicInput) icmpMagicInput.placeholder = t('ph_icmp_custom_magic');
  document.getElementById('t-label-edit-kcp-pass').textContent = t('label_edit_kcp_pass');
  document.getElementById('t-label-edit-kcp-crypt').textContent = t('label_edit_kcp_crypt');
  document.getElementById('t-label-edit-kcp-data-shards').textContent = t('label_edit_kcp_data_shards');
  document.getElementById('t-label-edit-kcp-parity-shards').textContent = t('label_edit_kcp_parity_shards');
  document.getElementById('t-label-kcp-mode').textContent = t('label_edit_kcp_mode');
  document.getElementById('t-label-edit-udp-custom-psk').textContent = t('label_edit_udp_custom_psk');
  document.getElementById('t-label-edit-udp-custom-magic').textContent = t('label_edit_udp_custom_magic');
  document.getElementById('t-label-edit-udp-custom-paths').textContent = t('label_edit_udp_custom_paths');
  document.getElementById('t-label-edit-dns-edns0').textContent = t('label_edit_dns_edns0');
  document.getElementById('t-label-edit-udp-custom-sockets').textContent = t('label_edit_udp_custom_sockets');
  document.getElementById('t-label-edit-udp-custom-send-window').textContent = t('label_edit_udp_custom_send_window');
  document.getElementById('t-label-edit-xhttp-chunk').textContent = t('label_edit_xhttp_chunk');
  const xhttpStreamLabel = document.getElementById('t-label-edit-xhttp-stream-mode');
  if (xhttpStreamLabel) xhttpStreamLabel.textContent = t('label_edit_xhttp_stream_mode');
  // myssh 24195a2 的三个 xhttp 调优项 + PSK 说明
  const padLabel = document.getElementById('t-label-edit-xhttp-padding');
  if (padLabel) padLabel.textContent = t('label_edit_xhttp_padding');
  const padNote = document.getElementById('t-note-xhttp-padding');
  if (padNote) padNote.textContent = t('note_edit_xhttp_padding');
  const winLabel = document.getElementById('t-label-edit-xhttp-window-size-mb');
  if (winLabel) winLabel.textContent = t('label_edit_xhttp_window_size');
  const connsLabel = document.getElementById('t-label-edit-xhttp-max-conns');
  if (connsLabel) connsLabel.textContent = t('label_edit_xhttp_max_conns');
  const pollReqsLabel = document.getElementById('t-label-edit-xhttp-max-concurrent-poll-requests');
  if (pollReqsLabel) pollReqsLabel.textContent = t('label_edit_xhttp_max_concurrent_poll_requests');
  const pskNote = document.getElementById('t-note-xhttp-psk');
  if (pskNote) pskNote.textContent = t('xhttp_psk_required');
  const bindIfaceLabel = document.getElementById('t-label-edit-bind-interface');
  if (bindIfaceLabel) bindIfaceLabel.textContent = t('label_edit_bind_interface');
  const ecmpRaceLabel = document.getElementById('t-label-edit-ecmp-race-count');
  if (ecmpRaceLabel) ecmpRaceLabel.textContent = t('label_edit_ecmp_race_count');
  const ecmpRaceNote = document.getElementById('t-note-ecmp-race-count');
  if (ecmpRaceNote) ecmpRaceNote.textContent = t('note_edit_ecmp_race_count');
  const outboundNetLabel = document.getElementById('t-label-edit-outbound-network');
  if (outboundNetLabel) outboundNetLabel.textContent = t('label_edit_outbound_network');
  const outboundNetNote = document.getElementById('t-note-outbound-network');
  if (outboundNetNote) outboundNetNote.textContent = t('note_edit_outbound_network');
  document.getElementById('t-label-edit-heartbeat-interval').textContent = t('label_edit_heartbeat_interval');
  const lblPadMin = document.getElementById('t-label-edit-padding-min-bytes');
  if (lblPadMin) lblPadMin.textContent = t('label_edit_padding_min_bytes');
  const lblMasqueAlpn = document.getElementById('t-label-edit-masque-alpn');
  if (lblMasqueAlpn) lblMasqueAlpn.textContent = t('label_edit_masque_alpn');
  document.getElementById('t-label-edit-dns-override').textContent = t('label_edit_dns_override');
  document.getElementById('t-label-edit-remote-dns').textContent = t('label_edit_remote_dns');
  document.getElementById('t-label-edit-local-dns').textContent = t('label_edit_local_dns');
  document.getElementById('t-label-edit-udpgw-version').textContent = t('label_edit_udpgw_version');
  document.getElementById('t-label-edit-udpgw-addr').textContent = t('label_edit_udpgw_addr');
  document.getElementById('t-label-edit-geosite-direct').textContent = t('label_edit_geosite_direct');
  document.getElementById('t-label-edit-geoip-direct').textContent = t('label_edit_geoip_direct');
  document.getElementById('t-label-edit-app-override').textContent = t('label_edit_app_override');
  document.getElementById('t-node-mode-disallow').innerHTML = t('node_mode_disallow');
  document.getElementById('t-node-mode-allow').innerHTML = t('node_mode_allow');
  document.getElementById('node-app-search').placeholder = t('search_placeholder');
  document.getElementById('t-btn-node-select-all').textContent = t('btn_select_all');
  document.getElementById('t-btn-edit-cancel').textContent = t('btn_cancel');
  document.getElementById('t-btn-save-node-edit').textContent = t('btn_save_node_edit');

  document.getElementById('btn-autoscroll').textContent = autoScroll ? t('btn_autoscroll_on') : t('btn_autoscroll_off');
  document.getElementById('t-btn-copy-logs').textContent = t('btn_copy_logs');
  document.getElementById('t-btn-clear-logs').textContent = t('btn_clear_logs');

  // Tunnel & Security & Diagnostic Elements
  const elemTitle = document.getElementById('t-page-title');
  if (elemTitle) elemTitle.textContent = t('page_title');
  const elemVerifySshFp = document.getElementById('t-label-edit-verify-ssh-fp');
  if (elemVerifySshFp) elemVerifySshFp.textContent = t('label_edit_verify_ssh_fp');
  const elemEditSshFp = document.getElementById('t-label-edit-ssh-fp');
  if (elemEditSshFp) elemEditSshFp.textContent = t('label_edit_ssh_fp');
  const btnFetchSshFp = document.getElementById('t-btn-fetch-ssh-fp');
  if (btnFetchSshFp) btnFetchSshFp.textContent = t('btn_fetch_fp');
  const btnDetailsSsh = document.getElementById('t-btn-details-ssh');
  if (btnDetailsSsh) btnDetailsSsh.textContent = t('btn_details');

  const btnFetchCertFp = document.getElementById('t-btn-fetch-cert-fp');
  if (btnFetchCertFp) btnFetchCertFp.textContent = t('btn_fetch_fp');
  const btnDetailsCert = document.getElementById('t-btn-details-cert');
  if (btnDetailsCert) btnDetailsCert.textContent = t('btn_details');

  const elemNoisePk = document.getElementById('t-label-edit-noise-public-key');
  if (elemNoisePk) elemNoisePk.textContent = t('label_edit_noise_public_key');

  const modalDetailsTitle = document.getElementById('details-modal-title');
  if (modalDetailsTitle) modalDetailsTitle.textContent = t('details_modal_title');
  const btnDetailsCopy = document.getElementById('t-btn-details-copy');
  if (btnDetailsCopy) btnDetailsCopy.textContent = t('btn_details_copy');
  const btnDetailsApply = document.getElementById('t-btn-details-apply');
  if (btnDetailsApply) btnDetailsApply.textContent = t('btn_details_apply');
  const btnDetailsClose = document.getElementById('t-btn-details-close');
  if (btnDetailsClose) btnDetailsClose.textContent = t('btn_details_close');

  // Option text translations
  const optionIds = [
    'opt-tunnel-raw', 'opt-tunnel-websocket', 'opt-tunnel-http', 'opt-tunnel-h2',
    'opt-tunnel-quic', 'opt-tunnel-grpc', 'opt-tunnel-h3', 'opt-tunnel-masque',
    'opt-tunnel-webtransport', 'opt-tunnel-xhttp', 'opt-tunnel-icmp',
    'opt-tunnel-dns', 'opt-tunnel-kcp', 'opt-tunnel-udpc',
    'opt-alpn-h3-h2', 'opt-alpn-h2-h3', 'opt-alpn-h3', 'opt-alpn-h2', 'opt-dns-txt',
    'opt-stream-auto', 'opt-stream-stream', 'opt-stream-poll',
    'opt-webdav-auto-off', 'opt-webdav-auto-on',
    'opt-webdav-sync-upload', 'opt-webdav-sync-download', 'opt-webdav-sync-both',
    'opt-kcp-mode-fast', 'opt-kcp-mode-normal', 'opt-kcp-mode-fast2', 'opt-kcp-mode-fast3',
    'opt-kcp-nocomp-off', 'opt-kcp-nocomp-on', 'opt-log-all',
    'opt-icmp-family-auto', 'opt-icmp-family-v4', 'opt-icmp-family-v6',
    'opt-icmp-mtu-probe', 'opt-icmp-mtu-auto', 'opt-icmp-mtu-fixed',
    'opt-udp-mtu-auto', 'opt-udp-mtu-on', 'opt-udp-mtu-off'
  ];
  optionIds.forEach(id => {
    const el = document.getElementById(id);
    const key = id.replace(/-/g, '_');
    if (el && I18N[currentLang] && I18N[currentLang][key]) {
      el.textContent = t(key);
    }
  });


  // Section Headers
  const sec1 = document.getElementById('t-edit-sec-1-title');
  if (sec1) sec1.textContent = t('edit_sec_1_title');
  const iconLabel = document.getElementById('t-edit-icon-label');
  if (iconLabel) iconLabel.textContent = t('edit_profile_icon_label');
  const iconImageButton = document.getElementById('t-edit-icon-image');
  if (iconImageButton) iconImageButton.textContent = t('edit_profile_icon_choose_image');
  const iconDefaultButton = document.getElementById('t-edit-icon-default');
  if (iconDefaultButton) iconDefaultButton.textContent = t('edit_profile_icon_default');
  const iconEmojiInput = document.getElementById('edit-node-icon-emoji');
  if (iconEmojiInput) iconEmojiInput.placeholder = t('edit_profile_icon_emoji_placeholder');
  const bgLabel = document.getElementById('t-edit-background-label');
  if (bgLabel) bgLabel.textContent = t('edit_profile_background_label');
  const bgButtons = [
    ['opt-background-default', 'edit_profile_background_default'],
    ['opt-background-solid', 'edit_profile_background_solid'],
    ['opt-background-gradient', 'edit_profile_background_gradient'],
    ['opt-background-image', 'edit_profile_background_image'],
    ['t-edit-background-image', 'edit_profile_background_choose'],
    ['t-edit-background-default', 'edit_profile_background_reset'],
    ['t-edit-background-start', 'edit_profile_background_start'],
    ['t-edit-background-end', 'edit_profile_background_end'],
    ['t-edit-background-angle', 'edit_profile_background_angle']
  ];
  bgButtons.forEach(([id, key]) => { const el = document.getElementById(id); if (el) el.textContent = t(key); });
  const sec2 = document.getElementById('t-edit-sec-2-title');
  if (sec2) sec2.textContent = t('edit_sec_2_title');
  const sec3 = document.getElementById('t-edit-sec-3-title');
  if (sec3) sec3.textContent = t('edit_sec_3_title');
  const sec4 = document.getElementById('t-edit-sec-4-title');
  if (sec4) sec4.textContent = t('edit_sec_4_title');

  // Placeholders
  const phMap = {
    'edit-node-name': 'edit_name_placeholder',
    'edit-node-ssh-addr': 'edit_ssh_addr_placeholder',
    'edit-node-note': 'edit_note_placeholder',
    'edit-node-user': 'edit_user_placeholder',
    'edit-node-pass': 'secret_empty_hint',
    'edit-node-key-pass': 'edit_key_pass_placeholder',
    'edit-node-proxy-addr': 'edit_proxy_addr_placeholder',
    'edit-node-custom-host': 'edit_custom_host_placeholder',
    'edit-node-server-name': 'edit_server_name_placeholder',
    'edit-node-custom-path': 'edit_custom_path_placeholder',
    'edit-node-dns-psk': 'edit_dns_psk_placeholder',
    'edit-node-dns-marker': 'edit_dns_marker_placeholder',
    'edit-node-udp-custom-psk': 'edit_udp_psk_placeholder',
    'edit-node-icmp-psk': 'secret_empty_hint',
    'edit-node-noise-public-key': 'edit_noise_pk_placeholder',
    'edit-node-ssh-fingerprint': 'edit_ssh_fp_placeholder',
    'edit-node-cert-fingerprint': 'edit_cert_fp_placeholder',
    'edit-node-auth-token': 'edit_auth_token_placeholder',
    'edit-node-auth-pass': 'secret_empty_hint',
    'edit-node-kcp-pass': 'secret_empty_hint',
    'node-app-search': 'search_placeholder',
    'input-custom-token': 'custom_token_placeholder',
    'profile-json-input': 'import_placeholder',
    'input-import-pin': 'import_pin_placeholder',
    'input-export-pin': 'export_pin_placeholder',
    'conns-search': 'search_conns_placeholder',
    'app-search': 'search_placeholder'
  };
  for (const [id, key] of Object.entries(phMap)) {
    const el = document.getElementById(id);
    if (el) el.placeholder = t(key);
  }

  // 凭据框：phMap 刚设完「无值态」placeholder，正好在这里收快照。已经带 dataset.secret 的
  // 框此刻挂的是 hint，不能当快照（语言切换时弹窗恰好开着的边缘情况，跳过即可）。
  for (const id of SECRET_INPUT_IDS) {
    const el = document.getElementById(id);
    if (el && !el.dataset.secret) SECRET_BASE_PH[id] = el.placeholder || '';
  }
  refreshSecretDisplay();

  // Button Titles & Tooltips
  const btnFetchSsh = document.getElementById('t-btn-fetch-ssh-fp');
  if (btnFetchSsh) btnFetchSsh.title = t('btn_fetch_ssh_fp_title');
  const btnDetSsh = document.getElementById('t-btn-details-ssh');
  if (btnDetSsh) btnDetSsh.title = t('btn_details_ssh_title');
  const btnFetchCert = document.getElementById('t-btn-fetch-cert-fp');
  if (btnFetchCert) btnFetchCert.title = t('btn_fetch_cert_fp_title');
  const btnDetCert = document.getElementById('t-btn-details-cert');
  if (btnDetCert) btnDetCert.title = t('btn_details_cert_title');

  // MCP Settings Card
  const elMcpSettingsTitle = document.getElementById('t-settings-mcp-title');
  if (elMcpSettingsTitle) elMcpSettingsTitle.textContent = t('settings_mcp_title');
  const elMcpLabelEnable = document.getElementById('t-label-mcp-enable');
  if (elMcpLabelEnable) elMcpLabelEnable.textContent = t('label_mcp_enable');
  const elMcpDescEnable = document.getElementById('t-desc-mcp-enable');
  if (elMcpDescEnable) elMcpDescEnable.textContent = t('desc_mcp_enable');
  const elMcpLabelPort = document.getElementById('t-label-mcp-port');
  if (elMcpLabelPort) elMcpLabelPort.textContent = t('label_mcp_port');
  const elMcpLabelAuthMode = document.getElementById('t-label-mcp-auth-mode');
  if (elMcpLabelAuthMode) elMcpLabelAuthMode.textContent = t('label_mcp_auth_mode');
  const mcpLabels = {
    't-label-mcp-api-key': 'label_mcp_api_key',
    't-label-mcp-basic-user': 'label_mcp_basic_user',
    't-label-mcp-basic-pass': 'label_mcp_basic_pass',
    't-label-mcp-oauth-client-id': 'label_mcp_oauth_client_id',
    't-label-mcp-oauth-client-secret': 'label_mcp_oauth_client_secret'
  };
  Object.entries(mcpLabels).forEach(([id, key]) => {
    const el = document.getElementById(id);
    if (el) el.textContent = t(key);
  });
  const mcpPlaceholders = {
    'input-mcp-api-key': 'mcp_api_key_placeholder',
    'input-mcp-basic-user': 'mcp_basic_user_placeholder',
    'input-mcp-basic-pass': 'mcp_basic_pass_placeholder',
    'input-mcp-oauth-client-id': 'mcp_oauth_client_id_placeholder',
    'input-mcp-oauth-client-secret': 'mcp_oauth_client_secret_placeholder'
  };
  Object.entries(mcpPlaceholders).forEach(([id, key]) => {
    const el = document.getElementById(id);
    if (el) el.placeholder = t(key);
  });

  // MCP Auth Mode Options
  const mcpAuthOptIds = ['opt-mcp-auth-none', 'opt-mcp-auth-apikey', 'opt-mcp-auth-basic', 'opt-mcp-auth-oauth'];
  const mcpAuthOptKeys = ['opt_mcp_auth_none', 'opt_mcp_auth_apikey', 'opt_mcp_auth_basic', 'opt_mcp_auth_oauth'];
  mcpAuthOptIds.forEach((id, i) => {
    const el = document.getElementById(id);
    if (el) el.textContent = t(mcpAuthOptKeys[i]);
  });

  // Local SOCKS5 Authentication
  const socks5Title = document.getElementById('t-settings-socks5-title');
  if (socks5Title) socks5Title.textContent = t('socks5_auth_title');
  const socks5Desc = document.getElementById('t-desc-socks5-auth');
  if (socks5Desc) socks5Desc.textContent = t('socks5_auth_desc');
  const socks5UserLabel = document.getElementById('t-label-socks5-user');
  if (socks5UserLabel) socks5UserLabel.textContent = t('socks5_auth_user_label');
  const socks5PassLabel = document.getElementById('t-label-socks5-pass');
  if (socks5PassLabel) socks5PassLabel.textContent = t('socks5_auth_pass_label');
  const socks5UserInput = document.getElementById('input-socks5-auth-user');
  if (socks5UserInput) socks5UserInput.placeholder = t('socks5_auth_user_placeholder');
  const socks5PassInput = document.getElementById('input-socks5-auth-pass');
  if (socks5PassInput) socks5PassInput.placeholder = t('socks5_auth_pass_placeholder');
  updateSocks5PasswordVisibility();
  const socks5RegenButton = document.getElementById('btn-socks5-auth-regen');
  if (socks5RegenButton) socks5RegenButton.textContent = t('btn_socks5_auth_regen');

  // Keep-alive Card (Magisk service.d / Shizuku)
  // 全用带守卫的写法：本卡是后加的，别让缺节点把整个 applyI18n 带崩。
  // 这行注释是 KeepAliveSettingsParityTest 的切分锚点，改文字前先看测试。
  ['t-settings-keepalive-title|settings_keepalive_title',
   't-label-ka-foreground|label_ka_foreground',
   't-desc-ka-foreground|desc_ka_foreground',
   't-label-ka-magisk|label_ka_magisk',
   't-desc-ka-magisk|desc_ka_magisk',
   't-label-ka-shizuku|label_ka_shizuku',
   't-desc-ka-shizuku|desc_ka_shizuku',
   't-label-ka-boot-autostart|label_ka_boot_autostart',
   't-desc-ka-boot-autostart|desc_ka_boot_autostart',
   't-label-ka-proxy-boot-autostart|label_ka_proxy_boot_autostart',
   't-desc-ka-proxy-boot-autostart|desc_ka_proxy_boot_autostart'].forEach(pair => {
    const [id, key] = pair.split('|');
    const el = document.getElementById(id);
    if (el) el.textContent = t(key);
  });
  // 两条状态行**故意不在这里写死**：它们要同时反映「开关意图」和「设备真实状态」
  // （例如脚本已被刷机冲掉），只能由 renderKeepAliveStatus 用最新状态重绘。
  if (lastKeepAliveStatus) renderKeepAliveStatus(lastKeepAliveStatus);

  if (currentTab === 'conntrack') renderConnections();
  renderProfiles(allProfiles);
}

function changeLang(lang) {
  currentLang = lang;
  localStorage.setItem('preferred_lang', lang);
  applyI18n();
  fetchStatus();
  loadProfiles();
  if (currentTab === 'conntrack') loadConntrack();
  if (currentTab === 'settings') { loadSettings(); loadWebDav(); }
}

function initLang() {
  const saved = localStorage.getItem('preferred_lang');
  if (saved && I18N[saved]) {
    currentLang = saved;
  } else {
    const navLang = (navigator.language || navigator.userLanguage || 'zh-CN');
    if (navLang.startsWith('zh-TW') || navLang.startsWith('zh-HK')) currentLang = 'zh-TW';
    else if (navLang.startsWith('zh')) currentLang = 'zh-CN';
    else if (navLang.startsWith('ja')) currentLang = 'ja';
    else if (navLang.startsWith('de')) currentLang = 'de';
    else if (navLang.startsWith('fr')) currentLang = 'fr';
    else currentLang = 'en';
  }
  document.getElementById('lang-select').value = currentLang;
  applyI18n();
}

function initTheme() {
  const saved = localStorage.getItem('preferred_theme');
  if (saved) {
    currentTheme = saved;
  } else {
    currentTheme = (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) ? 'light' : 'dark';
  }
  applyTheme();
}

function toggleTheme() {
  currentTheme = currentTheme === 'dark' ? 'light' : 'dark';
  localStorage.setItem('preferred_theme', currentTheme);
  applyTheme();
}

function applyTheme() {
  document.documentElement.setAttribute('data-theme', currentTheme);
  const btn = document.getElementById('theme-btn');
  if (btn) btn.textContent = currentTheme === 'dark' ? '🌙' : '☀️';
}

function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(1024));
  return (bytes / Math.pow(1024, i)).toFixed(1) + ' ' + units[i];
}

function escapeHtml(str) {
  if (!str) return '';
  return String(str).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

// 内联事件里的 JS 字符串实参专用。这里有**两层**解析：HTML 先解码实体，然后 JS 才看到
// 得到的源码。所以单引号必须转成 \'（HTML 不解码反斜杠，JS 会把它当成转义引号），
// 而**不能**用 escapeHtml 的 &#39;——&#39; 在 HTML 解码后变回裸 '，正好把引号闭合掉，
// 等于转义完全失效。双引号仍要用 &quot;，因为属性本身是用 " 包住的。
function jsArg(value) {
  if (value === null || value === undefined) return '';
  return String(value)
    .replace(/\\/g, '\\\\')
    .replace(/&/g, '&amp;')
    .replace(/"/g, '&quot;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/'/g, "\\'");
}

function switchTab(tabId) {
  currentTab = tabId;
  document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
  document.querySelectorAll('.tab-content').forEach(c => c.classList.remove('active'));
  
  event?.target?.classList.add('active');
  document.getElementById('tab-' + tabId)?.classList.add('active');

  if (tabId === 'profiles') { loadProfiles(); loadSubscription(); }
  if (tabId === 'conntrack') loadConntrack();
  if (tabId === 'crashes') loadCrashes();
  if (tabId === 'settings') {
    loadSettings();
    loadApps();
    // WebDAV 表单必须用已保存的配置回填（pass/pin 恒显示空框+掩码占位符，
    // url/user 也要回填真实值）——不加载的话表单停在空默认值：
    // ① 用户看到的永远是"没保存"的样子；② 后续 立即备份/同步/恢复 都会先把
    // 表单当前值 POST 回 /api/webdav/config，等于拿空配置覆盖已保存的配置。
    loadWebDav();
  }
}

// ── 服务端 Banner 渲染 ──
// 握手 banner（RFC 4252 §5.4）本质是无格式 UTF-8 文本，颜色/HTML 由客户端自行决定。
// 管线：① 清洗控制序列 → ② 按 HTML 解析 → ③ 遍历 DOM 重建：标签走白名单、属性只回填
// 校验过的 href 与 style、文本节点内的 ANSI SGR 拆成 <span style>。
// 注意：不能先把整段文本转义再解析（那样 HTML 永远不渲染），必须让解析器先认出标签。
// 背景：WebUI 的 URL 携带可控制 VPN 的 token，innerHTML 直接注入等于 token 泄露。
const BANNER_ALLOWED_TAGS = new Set(['B','STRONG','I','EM','U','S','STRIKE','DEL','BR','SPAN','A','CODE','PRE','SMALL','SUB','SUP','P','DIV','UL','OL','LI']);
const BANNER_ALLOWED_STYLES = new Set(['color','background-color','font-weight','font-style','text-decoration']);
const BANNER_DROP_TAGS = new Set(['SCRIPT','IFRAME','OBJECT','EMBED','FORM','INPUT','BUTTON','TEXTAREA','SELECT','OPTION','STYLE','LINK','META','BASE','SVG','MATH','AUDIO','VIDEO','IMG','PICTURE','SOURCE','TRACK','TEMPLATE','NOSCRIPT','CANVAS','DIALOG','FRAME','FRAMESET','APPLET']);
const ANSI_COLORS = {
  30:'#5c6b7a', 31:'#e74c3c', 32:'#2ecc71', 33:'#f1c40f', 34:'#3498db', 35:'#9b59b6', 36:'#1abc9c', 37:'#bdc3c7',
  90:'#7f8c8d', 91:'#ff6b6b', 92:'#58d68d', 93:'#ffd93d', 94:'#5dade2', 95:'#c39bd3', 96:'#48c9b0', 97:'#f4f6f7'
};
let lastBannerKey = '';

// 预处理：去掉 OSC、非 SGR 的 CSI、字符集指定与控制字符；保留 \t \n 以及 SGR 的 ESC（供拆色）
function preCleanBanner(raw) {
  return String(raw)
    .replace(/\x1b\][^\x07\x1b]*(?:\x07|\x1b\\)/g, '')
    .replace(/\x1b\[[0-9;?]*[ -\/]*[@-ln-~]/g, '')
    .replace(/\x1b[()*+\/.,-][0-9A-Za-z]?/g, '')
    .replace(/[\x00-\x08\x0b-\x1a\x1c-\x1f\x7f]/g, '');
}

function filterBannerStyle(raw) {
  if (!raw) return '';
  const out = [];
  for (const decl of String(raw).split(';')) {
    const i = decl.indexOf(':');
    if (i < 0) continue;
    const prop = decl.slice(0, i).trim().toLowerCase();
    const val = decl.slice(i + 1).trim();
    if (!BANNER_ALLOWED_STYLES.has(prop)) continue;
    if (!val || /url\s*\(|expression|javascript:|@import|[<>{}]/i.test(val)) continue;
    out.push(prop + ':' + val);
  }
  return out.join(';');
}

// 把一段纯文本按 ANSI SGR 切段；initial 为进入该文本节点时已生效的样式声明。
// 返回 { runs, styles }：styles 是走完这段后的 ANSI 状态，供后续兄弟/子节点继承
// （使 "\x1b[31m<a>L</a>" 这种「色码在标签外、内容在标签内」也能正确着色）。
function ansiRunsFrom(raw, initial) {
  const re = /\x1b\[([0-9;]*)m/g;
  const runs = [];
  let styles = initial.slice(), last = 0, m;
  const flush = s => {
    const txt = s.replace(/\x1b/g, '');        // 残留的裸 ESC 一并抹掉
    if (txt) runs.push({ text: txt, styles: styles.slice() });
  };
  while ((m = re.exec(raw)) !== null) {
    flush(raw.slice(last, m.index));
    last = re.lastIndex;
    const codes = m[1] === '' ? [0] : m[1].split(';').map(c => parseInt(c, 10) || 0);
    for (const c of codes) {
      if (c === 0) styles = [];
      else if (c === 1) styles.push('font-weight:bold');
      else if (c === 3) styles.push('font-style:italic');
      else if (c === 4) styles.push('text-decoration:underline');
      else if (ANSI_COLORS[c]) styles.push('color:' + ANSI_COLORS[c]);
    }
  }
  flush(raw.slice(last));
  return { runs, styles };
}

function appendAnsiText(frag, text, styles) {
  if (!text) return;
  const st = filterBannerStyle(styles.join(';'));
  if (!st) { frag.appendChild(document.createTextNode(text)); return; }
  const sp = document.createElement('span');
  sp.setAttribute('style', st);
  sp.appendChild(document.createTextNode(text));
  frag.appendChild(sp);
}

// 递归重建：白名单标签用新元素重建（属性全部丢弃，只回填校验过的 href/style），
// 危险标签整棵丢弃，其余未知标签丢壳留内容。ansi 为当前继承中的 ANSI 样式声明。
function sanitizeBannerNode(src, ansi) {
  const frag = document.createDocumentFragment();
  for (const child of src.childNodes) {
    if (child.nodeType === 3) {                        // TEXT_NODE
      const val = child.nodeValue || '';
      if (val.indexOf('\x1b') >= 0) {
        const r = ansiRunsFrom(val, ansi);
        ansi = r.styles;
        for (const run of r.runs) appendAnsiText(frag, run.text, run.styles);
      } else {
        appendAnsiText(frag, val, ansi);
      }
      continue;
    }
    if (child.nodeType !== 1) continue;                // 注释 / PI 等一律丢弃
    const tag = child.tagName;
    if (BANNER_DROP_TAGS.has(tag)) continue;
    if (BANNER_ALLOWED_TAGS.has(tag)) {
      const el = document.createElement(tag.toLowerCase());
      if (tag === 'A') {
        const href = (child.getAttribute('href') || '').trim();
        if (/^https?:\/\//i.test(href) || /^\/\//.test(href) || href.startsWith('#')) {
          el.setAttribute('href', href);
          el.setAttribute('rel', 'noopener noreferrer');
          el.setAttribute('target', '_blank');
        }
      }
      const style = filterBannerStyle(child.getAttribute('style'));
      if (style) el.setAttribute('style', style);
      el.appendChild(sanitizeBannerNode(child, ansi));
      frag.appendChild(el);
    } else {
      frag.appendChild(sanitizeBannerNode(child, ansi));   // 未知标签：丢壳留内容
    }
  }
  return frag;
}

function sanitizeBannerHtml(raw) {
  if (!raw) return '';
  const tpl = document.createElement('template');   // template 内容惰性：脚本不执行、资源不加载
  tpl.innerHTML = preCleanBanner(raw);
  const box = document.createElement('div');
  box.appendChild(sanitizeBannerNode(tpl.content, []));
  return box.innerHTML;
}

function drawQualityTrend(values) {
  const canvas = document.getElementById('quality-trend');
  if (!canvas) return;
  const samples = Array.isArray(values) ? values.map(Number).filter(v => Number.isFinite(v) && v > 0) : [];
  const rect = canvas.getBoundingClientRect();
  const width = Math.max(1, Math.floor(rect.width));
  const height = Math.max(1, Math.floor(rect.height));
  const dpr = Math.max(1, window.devicePixelRatio || 1);
  canvas.width = width * dpr;
  canvas.height = height * dpr;
  const ctx = canvas.getContext('2d');
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, width, height);

  const rootStyle = getComputedStyle(document.documentElement);
  const borderColor = rootStyle.getPropertyValue('--border-hover').trim() || '#64748B';
  const mutedColor = rootStyle.getPropertyValue('--text-muted').trim() || '#94A3B8';
  const surfaceColor = rootStyle.getPropertyValue('--bg-card').trim() || '#0F172A';
  const successColor = rootStyle.getPropertyValue('--success').trim() || '#10B981';
  const warningColor = rootStyle.getPropertyValue('--warning').trim() || '#F59E0B';
  const dangerColor = rootStyle.getPropertyValue('--danger').trim() || '#EF4444';

  const colorWithAlpha = (hexOrColor, alpha) => {
    const c = hexOrColor.trim();
    if (/^#[0-9a-fA-F]{6}$/.test(c)) {
      const r = parseInt(c.slice(1, 3), 16);
      const g = parseInt(c.slice(3, 5), 16);
      const b = parseInt(c.slice(5, 7), 16);
      return `rgba(${r}, ${g}, ${b}, ${alpha})`;
    }
    return c;
  };

  if (samples.length === 0) {
    ctx.strokeStyle = colorWithAlpha(borderColor, 0.35);
    ctx.lineWidth = 1;
    for (let i = 1; i <= 2; i++) {
      const y = height * i / 3;
      ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(width, y); ctx.stroke();
    }
    return;
  }

  const minRaw = Math.min(...samples);
  const maxRaw = Math.max(...samples);
  const avgRaw = Math.round(samples.reduce((sum, v) => sum + v, 0) / samples.length);
  const latest = samples[samples.length - 1];
  const accent = latest < 200 ? successColor : (latest < 500 ? warningColor : dangerColor);

  const rawSpan = Math.max(12, maxRaw - minRaw);
  const pad = Math.max(4, Math.round(rawSpan * 0.18));
  const axisMin = Math.max(0, minRaw - pad);
  const axisMax = Math.max(axisMin + 8, maxRaw + pad);
  const axisRange = Math.max(1, axisMax - axisMin);

  ctx.font = '10px ui-monospace, SFMono-Regular, Menlo, monospace';
  const maxLabel = `${axisMax} ms`;
  const minLabel = `${axisMin} ms`;
  const leftReserve = Math.ceil(Math.max(ctx.measureText(maxLabel).width, ctx.measureText(minLabel).width)) + 10;
  const plotLeft = Math.min(width * 0.35, leftReserve);
  const plotRight = Math.max(plotLeft + 1, width - 6);
  const plotTop = 20;
  const plotBottom = Math.max(plotTop + 1, height - 8);
  const plotWidth = plotRight - plotLeft;
  const plotHeight = plotBottom - plotTop;

  ctx.strokeStyle = colorWithAlpha(borderColor, 0.35);
  ctx.lineWidth = 1;
  for (let i = 0; i <= 2; i++) {
    const y = plotTop + (plotHeight * i) / 2;
    ctx.beginPath(); ctx.moveTo(plotLeft, y); ctx.lineTo(plotRight, y); ctx.stroke();
  }

  ctx.fillStyle = mutedColor;
  ctx.textAlign = 'right';
  ctx.textBaseline = 'top';
  ctx.fillText(maxLabel, plotLeft - 6, plotTop);
  ctx.textBaseline = 'bottom';
  ctx.fillText(minLabel, plotLeft - 6, plotBottom);

  const mapY = (v) => {
    const norm = Math.max(0, Math.min(1, (v - axisMin) / axisRange));
    return plotBottom - norm * plotHeight;
  };

  const avgY = mapY(avgRaw);
  ctx.save();
  ctx.strokeStyle = colorWithAlpha(accent, 0.45);
  ctx.lineWidth = 1;
  ctx.setLineDash([4, 4]);
  ctx.beginPath();
  ctx.moveTo(plotLeft, avgY);
  ctx.lineTo(plotRight, avgY);
  ctx.stroke();
  ctx.restore();

  const pts = samples.length === 1
    ? [{ x: plotLeft + plotWidth / 2, y: mapY(samples[0]) }]
    : samples.map((v, i) => ({
        x: plotLeft + (plotWidth * i) / (samples.length - 1),
        y: mapY(v),
      }));

  if (pts.length === 1) {
    ctx.strokeStyle = accent;
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    ctx.moveTo(plotLeft, pts[0].y);
    ctx.lineTo(plotRight, pts[0].y);
    ctx.stroke();
  } else {
    const n = pts.length;
    const dx = new Array(n - 1);
    const slope = new Array(n - 1);
    for (let i = 0; i < n - 1; i++) {
      dx[i] = Math.max(0.001, pts[i + 1].x - pts[i].x);
      slope[i] = (pts[i + 1].y - pts[i].y) / dx[i];
    }
    const tangents = new Array(n).fill(0);
    tangents[0] = slope[0];
    tangents[n - 1] = slope[n - 2];
    for (let i = 1; i < n - 1; i++) {
      tangents[i] = slope[i - 1] * slope[i] <= 0 ? 0 : (slope[i - 1] + slope[i]) / 2;
    }
    for (let i = 0; i < n - 1; i++) {
      if (slope[i] === 0) {
        tangents[i] = 0;
        tangents[i + 1] = 0;
      } else {
        const a = tangents[i] / slope[i];
        const b = tangents[i + 1] / slope[i];
        const sumSq = a * a + b * b;
        if (sumSq > 9) {
          const scale = 3 / Math.sqrt(sumSq);
          tangents[i] = scale * a * slope[i];
          tangents[i + 1] = scale * b * slope[i];
        }
      }
    }

    const traceCurve = () => {
      ctx.beginPath();
      ctx.moveTo(pts[0].x, pts[0].y);
      for (let i = 0; i < n - 1; i++) {
        const third = dx[i] / 3;
        const c1x = pts[i].x + third;
        const c1y = Math.max(plotTop, Math.min(plotBottom, pts[i].y + tangents[i] * third));
        const c2x = pts[i + 1].x - third;
        const c2y = Math.max(plotTop, Math.min(plotBottom, pts[i + 1].y - tangents[i + 1] * third));
        ctx.bezierCurveTo(c1x, c1y, c2x, c2y, pts[i + 1].x, pts[i + 1].y);
      }
    };

    traceCurve();
    ctx.lineTo(pts[n - 1].x, plotBottom);
    ctx.lineTo(pts[0].x, plotBottom);
    ctx.closePath();
    const grad = ctx.createLinearGradient(0, plotTop, 0, plotBottom);
    grad.addColorStop(0, colorWithAlpha(accent, 0.28));
    grad.addColorStop(1, colorWithAlpha(accent, 0.02));
    ctx.fillStyle = grad;
    ctx.fill();

    traceCurve();
    ctx.strokeStyle = accent;
    ctx.lineWidth = 2.2;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';
    ctx.stroke();
  }

  const last = pts[pts.length - 1];
  ctx.fillStyle = colorWithAlpha(accent, 0.24);
  ctx.beginPath(); ctx.arc(last.x, last.y, 6.5, 0, Math.PI * 2); ctx.fill();
  ctx.fillStyle = accent;
  ctx.beginPath(); ctx.arc(last.x, last.y, 3.2, 0, Math.PI * 2); ctx.fill();
  ctx.fillStyle = surfaceColor;
  ctx.beginPath(); ctx.arc(last.x, last.y, 1.4, 0, Math.PI * 2); ctx.fill();

  const badgeText = samples.length === 1 ? `${latest} ms` : `avg ${avgRaw} · ${latest} ms`;
  ctx.font = '600 10px ui-monospace, SFMono-Regular, Menlo, monospace';
  const badgeW = ctx.measureText(badgeText).width + 14;
  const badgeH = 15;
  const bx = Math.max(plotLeft, plotRight - badgeW);
  const by = 1;
  ctx.fillStyle = colorWithAlpha(accent, 0.14);
  ctx.strokeStyle = colorWithAlpha(accent, 0.42);
  ctx.lineWidth = 1;
  ctx.beginPath();
  if (typeof ctx.roundRect === 'function') {
    ctx.roundRect(bx, by, badgeW, badgeH, badgeH / 2);
  } else {
    ctx.rect(bx, by, badgeW, badgeH);
  }
  ctx.fill();
  ctx.stroke();
  ctx.fillStyle = accent;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(badgeText, bx + badgeW / 2, by + badgeH / 2 + 0.5);
}

async function fetchStatus() {
  try {
    const res = await fetch('/api/status?token=' + token);
    if (!res.ok) return;
    const data = await res.json();
    currentVpnState = data.vpnState;
    
    document.getElementById('tv-device-name').textContent = data.deviceName || 'Stun Client';
    
    const vpnPill = document.getElementById('vpn-pill');
    const vpnText = document.getElementById('vpn-text');
    if (data.vpnState === 'CONNECTED') {
      vpnPill.className = 'vpn-pill connected';
      vpnText.textContent = t('vpn_connected');
    } else if (data.vpnState === 'CONNECTING' || data.vpnState === 'RECONNECTING') {
      vpnPill.className = 'vpn-pill connecting';
      vpnText.textContent = t('vpn_connecting');
    } else {
      vpnPill.className = 'vpn-pill disconnected';
      vpnText.textContent = t('vpn_disconnected');
    }

    document.getElementById('stat-selected-node').textContent = data.selectedProfileName || t('stat_unselected');
    document.getElementById('stat-speed').textContent = '↑ ' + formatBytes(data.txRate) + '/s   ↓ ' + formatBytes(data.rxRate) + '/s';
    document.getElementById('stat-total').textContent = '↑ ' + formatBytes(data.txTotal) + '   ↓ ' + formatBytes(data.rxTotal);
    document.getElementById('stat-filter').textContent = data.filterMode === 1 ? t('filter_status_allow', {count: data.filterAppsCount}) : t('filter_status_disallow', {count: data.filterAppsCount});
    // Keep the editor aligned with the persisted global mode, but never overwrite an unsaved choice.
    if (!appsDirty) {
      const allowMode = document.getElementById('mode-allow');
      const disallowMode = document.getElementById('mode-disallow');
      if (allowMode) allowMode.checked = Number(data.filterMode) === 1;
      if (disallowMode) disallowMode.checked = Number(data.filterMode) !== 1;
      updateAppFilterStatus();
    }

    const quality = data.qualityStats || {};
    const qualitySamples = Number(quality.totalSamples) || 0;
    const formatQualityMs = value => Number.isFinite(Number(value)) && Number(value) >= 0
      ? Math.round(Number(value)) + ' ms' : '—';
    const qualityCard = document.getElementById('quality-card');
    if (qualityCard) qualityCard.style.display = qualitySamples > 0 ? 'flex' : 'none';
    document.getElementById('quality-current').textContent = formatQualityMs(quality.currentMs);
    document.getElementById('quality-average').textContent = formatQualityMs(quality.averageMs);
    document.getElementById('quality-jitter').textContent = formatQualityMs(quality.jitterMs);
    document.getElementById('quality-loss').textContent =
      Number.isFinite(Number(quality.lossPercent)) ? Number(quality.lossPercent).toFixed(1) + '%' : '—';
    document.getElementById('quality-min').textContent = formatQualityMs(quality.minMs);
    document.getElementById('quality-max').textContent = formatQualityMs(quality.maxMs);
    document.getElementById('quality-p95').textContent = formatQualityMs(quality.p95Ms);
    document.getElementById('quality-samples').textContent =
      t('quality_samples') + ' ' + (Number(quality.successfulSamples) || 0) + '/' + qualitySamples;
    drawQualityTrend(data.latencyTrend || []);

    // 服务端 Banner：SSH 标识 + 认证 banner，两者皆空则隐藏整卡
    const bannerCard = document.getElementById('server-banner-card');
    if (bannerCard) {
      const bVer = (data.sshServerVersion || '').trim();
      const bMsg = (data.sshBanner || '').trim();
      if (!bVer && !bMsg) {
        bannerCard.style.display = 'none';
        lastBannerKey = '';
      } else {
        bannerCard.style.display = '';
        const bKey = bVer + '\u0000' + bMsg;
        if (bKey !== lastBannerKey) {   // 仅在内容变化时重建，避免 2s 轮询打断文本选中/引发闪烁
          lastBannerKey = bKey;
          const verEl = document.getElementById('server-banner-version');
          if (verEl) { verEl.textContent = bVer; verEl.style.display = bVer ? '' : 'none'; }
          const bodyEl = document.getElementById('server-banner-content');
          if (bodyEl) {
            const safe = sanitizeBannerHtml(bMsg);
            bodyEl.innerHTML = safe;
            bodyEl.style.display = safe ? '' : 'none';
          }
        }
      }
    }
  } catch (_) {}
}

async function toggleVpn() {
  const action = currentVpnState === 'CONNECTED' ? 'stop' : 'start';
  await fetch('/api/vpn/toggle?token=' + token, {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({action})
  });
  showToast(t(action === 'start' ? 'toast_vpn_connecting' : 'toast_vpn_disconnected'));
  setTimeout(fetchStatus, 500);
}

// ── 连接跟踪 Conntrack 逻辑与分页 ──
async function loadConntrack() {
  // Avoid overlapping 2-second polls; late responses can otherwise overwrite newer snapshots.
  if (loadConntrack.inFlight) return;
  loadConntrack.inFlight = true;
  const tbody = document.getElementById('conns-table-body');
  try {
    const res = await fetch('/api/conntrack?token=' + token);
    if (!res.ok) throw new Error('HTTP ' + res.status);
    const data = await res.json();

    document.getElementById('stat-active-conns').textContent = data.activeConns || 0;
    document.getElementById('stat-total-conns').textContent = data.totalConns || 0;
    document.getElementById('stat-route-hit-rate').textContent = (data.routeHitRate || 0).toFixed(1) + '%';

    allConnections = Array.isArray(data.connections) ? data.connections : [];
    renderConnections();
    renderDomainActivity(Array.isArray(data.domains) ? data.domains : []);
  } catch (error) {
    console.warn('Failed to load connection tracking data:', error);
    if (tbody) tbody.innerHTML = '<tr><td colspan="4" style="text-align:center;color:var(--danger);padding:24px">' + escapeHtml(t('conntrack_load_failed')) + '</td></tr>';
    const domains = document.getElementById('domain-ranking-list');
    if (domains) domains.textContent = t('conntrack_load_failed');
  } finally {
    loadConntrack.inFlight = false;
  }
}

function connectionTargetHost(connection) {
  const explicit = connection.target_host || connection.TargetHost || '';
  if (explicit) return String(explicit);
  const raw = String(connection.target_addr || connection.TargetAddr || '');
  if (raw.startsWith('[')) {
    const end = raw.indexOf(']');
    return end > 1 ? raw.slice(1, end) : raw;
  }
  return raw.split(':').length === 2 ? raw.slice(0, raw.lastIndexOf(':')) : raw;
}

function isDomainTarget(host) {
  const value = String(host || '').trim();
  // IPv4 literals contain only digits/dots; IPv6 literals contain colons.
  // Do not trigger DNS or label an IP address as a sniffed domain.
  return !!value && !value.includes(':') && /[a-z]/i.test(value);
}

function onConnsSearchChange() {
  connsCurrentPage = 1;
  renderConnections();
}

function gotoConnsPage(page) {
  connsCurrentPage = page;
  renderConnections();
}

function prevConnsPage() {
  if (connsCurrentPage > 1) {
    connsCurrentPage--;
    renderConnections();
  }
}

function nextConnsPage() {
  connsCurrentPage++;
  renderConnections();
}

function gotoConnsLastPage() {
  const q = (document.getElementById('conns-search')?.value || '').toLowerCase().trim();
  const filtered = allConnections.filter(c => {
    const target = String(c.target_addr || c.TargetAddr || '').toLowerCase();
    const host = connectionTargetHost(c).toLowerCase();
    const proxy = String(c.proxy_addr || c.ProxyAddr || '').toLowerCase();
    const protocol = String(c.protocol || c.Protocol || '').toLowerCase();
    const route = String(c.route || c.Route || '').toLowerCase();
    const geo = c.geo || {};
    const geoTags = [...(geo.geoSiteTags || geo.geo_site_tags || []), ...(geo.geoIpTags || geo.geo_ip_tags || [])].join(' ').toLowerCase();
    const geoLocation = String(geo.resolvedIp || geo.resolved_ip || '') + ' ' + String(geo.location?.city || '') + ' ' + String(geo.location?.countryCode || geo.location?.country_code || '') + ' ' + String(geo.asnNumber || geo.asn_number || geo.location?.asnNumber || geo.location?.asn_number || '') + ' ' + String(geo.asnOrganization || geo.asn_organization || geo.location?.asnOrganization || geo.location?.asn_organization || '');
    return !q || target.includes(q) || host.includes(q) || proxy.includes(q) || protocol.includes(q) || route.includes(q) || geoTags.includes(q) || geoLocation.toLowerCase().includes(q);
  });
  const totalPages = Math.max(1, Math.ceil(filtered.length / CONNS_PAGE_SIZE));
  connsCurrentPage = totalPages;
  renderConnections();
}

function connectionStableKey(connection, duplicateIndex = 0) {
  const id = connection.id ?? connection.ID ?? connection.conn_id ?? connection.ConnID ??
    connection.connection_id ?? connection.ConnectionID;
  if (id !== undefined && id !== null && String(id) !== '') return 'id:' + String(id);
  const protocol = String(connection.protocol || connection.Protocol || '').toLowerCase();
  const target = String(connection.target_addr || connection.TargetAddr || '');
  const proxy = String(connection.proxy_addr || connection.ProxyAddr || '');
  const started = String(connection.start_time || connection.StartTime || '');
  return [protocol, target, proxy, started, duplicateIndex].join('|');
}

function patchLiveConnectionRows(tbody, incomingRows) {
  const existing = new Map(
    Array.from(tbody.querySelectorAll('tr[data-connection-key]'))
      .map(row => [row.dataset.connectionKey, row])
  );
  const ordered = [];

  for (const nextRow of incomingRows) {
    const key = nextRow.dataset.connectionKey;
    const current = existing.get(key);
    if (!current) {
      ordered.push(nextRow);
      continue;
    }
    existing.delete(key);

    const staticMarkup = row => {
      const clone = row.cloneNode(true);
      clone.querySelectorAll('[data-live-value]').forEach(node => { node.textContent = ''; });
      return clone.innerHTML;
    };

    if (staticMarkup(current) !== staticMarkup(nextRow)) {
      current.replaceWith(nextRow);
      ordered.push(nextRow);
      continue;
    }

    // Update only changing counters/timers; preserve the row and all of its subtrees.
    nextRow.querySelectorAll('[data-live-value]').forEach(nextValue => {
      const name = nextValue.dataset.liveValue;
      const currentValue = current.querySelector('[data-live-value="' + name + '"]');
      if (currentValue && currentValue.textContent !== nextValue.textContent) {
        currentValue.textContent = nextValue.textContent;
      }
    });
    ordered.push(current);
  }

  // Move only rows whose order actually changed; unchanged rows remain attached.
  let cursor = tbody.firstElementChild;
  for (const row of ordered) {
    if (row !== cursor) tbody.insertBefore(row, cursor);
    cursor = row.nextElementSibling;
  }
  while (cursor) {
    const next = cursor.nextElementSibling;
    cursor.remove();
    cursor = next;
  }
  existing.forEach(row => row.remove());
}

function renderConnections() {
  const tbody = document.getElementById('conns-table-body');
  if (!tbody) return;
  const q = (document.getElementById('conns-search')?.value || '').toLowerCase().trim();
  const filtered = allConnections.filter(c => {
    const target = String(c.target_addr || c.TargetAddr || '').toLowerCase();
    const host = connectionTargetHost(c).toLowerCase();
    const proxy = String(c.proxy_addr || c.ProxyAddr || '').toLowerCase();
    const protocol = String(c.protocol || c.Protocol || '').toLowerCase();
    const route = String(c.route || c.Route || '').toLowerCase();
    const geo = c.geo || {};
    const geoTags = [...(geo.geoSiteTags || geo.geo_site_tags || []), ...(geo.geoIpTags || geo.geo_ip_tags || [])].join(' ').toLowerCase();
    const geoLocation = String(geo.resolvedIp || geo.resolved_ip || '') + ' ' + String(geo.location?.city || '') + ' ' + String(geo.location?.countryCode || geo.location?.country_code || '') + ' ' + String(geo.location?.asnNumber || geo.location?.asn_number || '') + ' ' + String(geo.location?.asnOrganization || geo.location?.asn_organization || '');
    return !q || target.includes(q) || host.includes(q) || proxy.includes(q) || protocol.includes(q) || route.includes(q) || geoTags.includes(q) || geoLocation.toLowerCase().includes(q);
  });

  const total = filtered.length;
  const totalPages = Math.max(1, Math.ceil(total / CONNS_PAGE_SIZE));
  if (connsCurrentPage > totalPages) connsCurrentPage = totalPages;
  if (connsCurrentPage < 1) connsCurrentPage = 1;

  const pageInfo = document.getElementById('conns-page-info');
  if (pageInfo) {
    pageInfo.textContent = t('pagination_info', {
      page: connsCurrentPage,
      totalPages: totalPages,
      total: total
    });
  }

  const btnFirst = document.getElementById('t-btn-page-first');
  const btnPrev = document.getElementById('t-btn-page-prev');
  const btnNext = document.getElementById('t-btn-page-next');
  const btnLast = document.getElementById('t-btn-page-last');

  if (btnFirst) btnFirst.disabled = (connsCurrentPage <= 1);
  if (btnPrev) btnPrev.disabled = (connsCurrentPage <= 1);
  if (btnNext) btnNext.disabled = (connsCurrentPage >= totalPages);
  if (btnLast) btnLast.disabled = (connsCurrentPage >= totalPages);

  if (!filtered.length) {
    if (tbody.dataset.emptyState !== 'true') {
      tbody.innerHTML = '<tr><td colspan="4" style="text-align:center;color:var(--text-muted);padding:24px">' + escapeHtml(t('no_active_conns')) + '</td></tr>';
      tbody.dataset.emptyState = 'true';
    }
    return;
  }

  const startIdx = (connsCurrentPage - 1) * CONNS_PAGE_SIZE;
  const pageItems = filtered.slice(startIdx, startIdx + CONNS_PAGE_SIZE);
  const now = Math.floor(Date.now() / 1000);
  const duplicateKeyCounts = new Map();
  const html = pageItems.map(c => {
    const baseKey = connectionStableKey(c);
    const duplicateIndex = duplicateKeyCounts.get(baseKey) || 0;
    duplicateKeyCounts.set(baseKey, duplicateIndex + 1);
    const stableKey = connectionStableKey(c, duplicateIndex);
    const rawTarget = String(c.target_addr || c.TargetAddr || '');
    const protocol = String(c.protocol || c.Protocol || '').toLowerCase();
    const route = String(c.route || c.Route || '').toLowerCase();
    const protocolBadge = protocol === 'tcp' || protocol === 'udp'
      ? '<span class="connection-protocol-badge connection-protocol-' + protocol + '" title="' + protocol.toUpperCase() + ' transport">' + protocol.toUpperCase() + '</span>'
      : '';
    const routeBadge = route === 'direct' || route === 'proxy'
      ? '<span class="connection-route-badge connection-route-' + route + '" title="' + t(route === 'direct' ? 'active_route_direct_title' : 'active_route_proxy_title') + '">' + t(route === 'direct' ? 'active_route_direct' : 'active_route_proxy') + '</span>'
      : '';
    const host = connectionTargetHost(c);
    const domain = isDomainTarget(host) ? host : '';
    const target = escapeHtml(domain || host || rawTarget || '-');
    const address = rawTarget && rawTarget !== host && rawTarget !== domain
      ? '<div class="connection-target-address">' + escapeHtml(rawTarget) + '</div>' : '';
    const proxy = escapeHtml(c.proxy_addr || c.ProxyAddr || 'Direct');
    const geo = c.geo || {};
    const siteTags = geo.geoSiteTags || geo.geo_site_tags || [];
    const ipTags = geo.geoIpTags || geo.geo_ip_tags || [];
    const location = geo.location || {};
    const countryCode = location.countryCode || location.country_code || '';
    let country = countryCode;
    try {
      if (countryCode && typeof Intl.DisplayNames === 'function') {
        country = new Intl.DisplayNames([document.documentElement.lang || 'en'], { type: 'region' }).of(countryCode) || countryCode;
      }
    } catch (_) {}
    const place = [location.city || '', country].filter(Boolean).join(', ');
    const resolvedIp = geo.resolvedIp || geo.resolved_ip || '';
    const countryLabel = /^[A-Za-z]{2}$/.test(countryCode) ? countryCode.toUpperCase() : '';
    const countryFlag = countryLabel
      ? String.fromCodePoint(
          0x1F1E6 + countryLabel.charCodeAt(0) - 65,
          0x1F1E6 + countryLabel.charCodeAt(1) - 65
        )
      : '';
    const locationText = [resolvedIp, place].filter(Boolean).join(' · ');
    const asnNumber = geo.asnNumber || geo.asn_number || location.asnNumber || location.asn_number || '';
    const asnOrganization = geo.asnOrganization || geo.asn_organization || location.asnOrganization || location.asn_organization || '';
    const asnText = [asnNumber ? 'AS' + asnNumber : '', asnOrganization].filter(Boolean).join(' · ');
    const asnPending = !(geo.asnDatabaseAvailable || geo.asn_database_available);
    const asnHtml = (asnText
      ? '<div class="connection-geo-asn">' + connectionIconSvg('building') + ' ' + escapeHtml(t('conntrack_geo_asn')) + ': ' + escapeHtml(asnText) + '</div>'
      : (asnPending ? '<div class="connection-geo-asn">' + connectionIconSvg('warning') + ' ' + escapeHtml(t('conntrack_geo_asn_pending')) + '</div>' : '')) +
      '<div class="connection-geo-source">' + connectionIconSvg('database') + ' <a href="https://db-ip.com/" target="_blank" rel="noopener">' + escapeHtml(t('conntrack_geo_asn_source')) + '</a></div> ';
    const locationHtml = '<div class="connection-geo-location">' + connectionIconSvg('pin') + ' ' +
      (countryFlag ? '<span class="connection-country-flag" role="img" aria-label="' + escapeHtml(countryLabel) + '">' + countryFlag + '</span> ' : '') +
      escapeHtml(locationText || t('conntrack_geo_unavailable')) +
      (location.approximate ? ' <span class="geo-approx">· ' + escapeHtml(t('conntrack_geo_approx')) + '</span>' : '') + '</div>';
    const siteHtml = siteTags.length ? '<div class="connection-geo-tags"><span class="geo-kind geosite">' + connectionIconSvg('globe') + ' ' + escapeHtml(t('conntrack_geo_site')) + '</span>' +
      siteTags.map(tag => '<span class="geo-chip geosite">' + escapeHtml(tag) + '</span>').join('') + '</div>' : '';
    const ipHtml = ipTags.length ? '<div class="connection-geo-tags"><span class="geo-kind geoip">' + connectionIconSvg('globe') + ' ' + escapeHtml(t('conntrack_geo_ip')) + '</span>' +
      ipTags.map(tag => '<span class="geo-chip geoip">' + escapeHtml(tag) + '</span>').join('') + '</div>' : '';
    const geoHtml = '<div class="connection-geo">' + locationHtml + asnHtml + siteHtml + ipHtml + '</div>';
    const rb = c.read_bytes || c.ReadBytes || 0;
    const wb = c.write_bytes || c.WriteBytes || 0;

    let durationStr = '&lt; 1s';
    const startTime = c.start_time || c.StartTime;
    if (startTime) {
      const startSec = typeof startTime === 'number' ? startTime : Math.floor(new Date(startTime).getTime() / 1000);
      if (Number.isFinite(startSec)) {
        const diff = Math.max(0, now - startSec);
        const m = Math.floor(diff / 60);
        const sec = diff % 60;
        durationStr = (m > 0 ? m + 'm ' : '') + sec + 's';
      }
    }

    return `
      <tr data-connection-key="${escapeHtml(stableKey)}">
        <td>
          <div class="connection-target-line">${protocolBadge}${routeBadge}<span style="color:var(--text);font-weight:700">${connectionIconSvg('globe')} ${target}</span></div>
          ${address}
          ${geoHtml}
        </td>
        <td><span style="color:var(--text-muted);font-size:0.75rem">${connectionIconSvg('route')} ${proxy}</span></td>
        <td><span style="color:var(--primary)">${connectionIconSvg('upload')} <span data-live-value="upload">${formatBytes(wb)}</span></span>  <span style="color:var(--success)">${connectionIconSvg('download')} <span data-live-value="download">${formatBytes(rb)}</span></span></td>
        <td><span style="color:var(--accent);font-size:0.75rem">${connectionIconSvg('clock')} <span data-live-value="duration">${durationStr.replace(/&lt;/g, '<').replace(/&gt;/g, '>')}</span></span></td>
      </tr>
    `;
  }).join('');

  const template = document.createElement('template');
  template.innerHTML = html.trim();
  patchLiveConnectionRows(tbody, Array.from(template.content.querySelectorAll('tr')));
  tbody.dataset.emptyState = 'false';
}

function renderDomainActivity(domains) {
  const list = document.getElementById('domain-ranking-list');
  if (!list) return;

  if (!domains.length) {
    if (list.dataset.emptyState !== 'true') {
      list.innerHTML = '<div style="color:var(--text-muted);font-size:0.85rem;padding:8px">' + escapeHtml(t('no_domain_activity')) + '</div>';
      list.dataset.emptyState = 'true';
    }
    return;
  }

  const existing = new Map(
    Array.from(list.querySelectorAll('.domain-rank-item[data-domain-key]'))
      .map(item => [item.dataset.domainKey, item])
  );
  const ordered = [];

  domains.forEach((domain, index) => {
    const name = String(domain.domain || domain.Domain || '-');
    const key = name;
    const tx = domain.tx_rate || domain.TxRate || 0;
    const rx = domain.rx_rate || domain.RxRate || 0;
    let item = existing.get(key);

    if (!item) {
      item = document.createElement('div');
      item.className = 'domain-rank-item';
      item.dataset.domainKey = key;
      const iconNode = document.createElement('span');
      iconNode.className = 'domain-name-icon';
      iconNode.innerHTML = connectionIconSvg('globe');
      const nameNode = document.createElement('span');
      nameNode.className = 'domain-name';
      nameNode.textContent = name;
      const ratesNode = document.createElement('span');
      ratesNode.className = 'domain-rates';
      item.append(iconNode, nameNode, ratesNode);
    } else {
      existing.delete(key);
    }

    const rates = '↑ ' + formatBytes(tx) + '/s   ↓ ' + formatBytes(rx) + '/s';
    const ratesNode = item.querySelector('.domain-rates');
    if (ratesNode && ratesNode.textContent !== rates) ratesNode.textContent = rates;
    ordered.push(item);
  });

  let cursor = list.firstElementChild;
  for (const item of ordered) {
    if (item !== cursor) list.insertBefore(item, cursor);
    cursor = item.nextElementSibling;
  }
  while (cursor) {
    const next = cursor.nextElementSibling;
    cursor.remove();
    cursor = next;
  }
  existing.forEach(item => item.remove());
  list.dataset.emptyState = 'false';
}

async function loadProfiles() {
  try {
    const res = await fetch('/api/profiles?token=' + token);
    if (!res.ok) return;
    allProfiles = await res.json();
    renderProfiles(allProfiles);
  } catch (_) {}
}

// ── 订阅管理 (Subscription Management, 多订阅) ──
let subLastSync = 0;

function updateSubscriptionLastSyncDisplay(lastSync) {
  // lastSync 为 null 时沿用已缓存的时间戳（语言切换时保持显示）
  if (lastSync !== null) subLastSync = lastSync || 0;
  const el = document.getElementById('display-sub-last-sync');
  if (!el) return;
  el.textContent = (subLastSync > 0) ? new Date(subLastSync).toLocaleString() : t('sub_never_synced');
}

function addSubscriptionRow(url = '', pin = '', subId = '') {
  const list = document.getElementById('subscription-list');
  if (!list) return;
  const row = document.createElement('div');
  row.style.cssText = 'display:flex;gap:8px;align-items:center;flex-wrap:wrap';
  // 订阅的本地 id：**必须原样带回服务端**（save / sync）。服务端的关联键是它而不是 URL，
  // 所以「在控制台里改订阅链接」不会断掉用量历史 / 同步计时 / 节点归属；
  // 丢了它，服务端只能当"新增了一条订阅"处理 —— 那正是这次要消灭的漂移。
  // 新建的行没有 subId（服务端在保存时分配），提交时留空即可。
  if (subId) row.dataset.subId = subId;

  const urlInput = document.createElement('input');
  urlInput.type = 'text';
  urlInput.className = 'text-input sub-row-url';
  urlInput.placeholder = t('subscription_url_placeholder');
  urlInput.style.cssText = 'flex:1;min-width:240px';
  urlInput.value = url || '';

  const pinInput = document.createElement('input');
  pinInput.type = 'text';
  pinInput.className = 'text-input sub-row-pin';
  pinInput.maxLength = 6;
  pinInput.placeholder = t('subscription_pin_short');
  pinInput.title = t('subscription_pin_hint');
  pinInput.style.cssText = 'width:170px';
  pinInput.value = pin || '';

  const delBtn = document.createElement('button');
  delBtn.type = 'button';
  delBtn.className = 'btn btn-sm';
  delBtn.textContent = '🗑';
  delBtn.title = t('btn_delete');
  delBtn.onclick = () => { row.remove(); if (!document.querySelector('#subscription-list > div')) addSubscriptionRow(); };

  row.append(urlInput, pinInput, delBtn);
  list.appendChild(row);
}

function collectSubscriptions() {
  return Array.from(document.querySelectorAll('#subscription-list > div')).map(row => ({
    // 新增行没有 subId（dataset 里没有该键）→ 空串，由服务端分配。
    subId: row.dataset.subId || '',
    url: (row.querySelector('.sub-row-url')?.value || '').trim(),
    pin: (row.querySelector('.sub-row-pin')?.value || '').trim()
  })).filter(s => s.url);
}

async function loadSubscription() {
  try {
    const res = await fetch('/api/subscription?token=' + token);
    if (!res.ok) return;
    const data = await res.json();
    const subs = data.subscriptions || [];
    const list = document.getElementById('subscription-list');
    if (list) {
      list.innerHTML = '';
      subs.forEach(s => addSubscriptionRow(s.url || '', s.pin || '', s.subId || ''));
      if (!subs.length) addSubscriptionRow();
    }
    updateSubscriptionLastSyncDisplay(data.lastSync);
  } catch (_) {}
}

async function syncSubscriptionNow() {
  const btn = document.getElementById('t-btn-sub-sync');
  const subs = collectSubscriptions();
  if (!subs.length) {
    showToast(t('subscription_url_empty'));
    return;
  }

  const originalText = btn ? btn.textContent : '';
  if (btn) {
    btn.disabled = true;
    btn.textContent = t('subscription_syncing');
  }

  try {
    const res = await fetch('/api/subscription/sync?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({subscriptions: subs})
    });
    const data = await res.json().catch(() => ({}));
    if (res.ok && data.status === 'success') {
      updateSubscriptionLastSyncDisplay(data.lastSync);
      const total = (data.importedCount || 0) + (data.updatedCount || 0);
      if ((data.failedCount || 0) > 0) {
        showToast(t('subscription_sync_partial', {ok: data.okCount || 0, total: (data.okCount || 0) + (data.failedCount || 0), count: total}));
        // 逐条 errorCode 里挑一个可本地化的失败原因提示（pin_required/pin_invalid 最常见）。
        const failed = (data.results || []).find(r => !r.ok && r.errorCode);
        if (failed && (failed.errorCode === 'pin_required' || failed.errorCode === 'pin_invalid')) {
          showToast(t(failed.errorCode));
        }
      } else {
        showToast(t('subscription_sync_success', {count: total}));
      }
      loadProfiles();
      loadSubscription();
    } else if (data.error === 'pin_required') {
      showToast(t('subscription_pin_required'));
    } else if (data.error === 'pin_invalid') {
      showToast(t('subscription_pin_invalid'));
    } else {
      showToast(t('subscription_sync_error', {msg: data.message || ('HTTP ' + res.status)}));
    }
  } catch (_) {
    showToast(t('subscription_sync_error', {msg: 'network error'}));
  } finally {
    if (btn) {
      btn.disabled = false;
      btn.textContent = originalText;
    }
  }
}

function getProfileBackgroundTextColor(startHex, endHex = startHex, gradient = false) {
  const toLinear = value => {
    const channel = parseInt(value, 16) / 255;
    return channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
  };
  const luminance = hex => 0.2126 * toLinear(hex.slice(1, 3)) +
    0.7152 * toLinear(hex.slice(3, 5)) + 0.0722 * toLinear(hex.slice(5, 7));
  const samples = gradient ? Array.from({length: 9}, (_, index) => {
    const ratio = index / 8;
    return '#' + [1, 3, 5].map(offset => {
      const start = parseInt(startHex.slice(offset, offset + 2), 16);
      const end = parseInt(endHex.slice(offset, offset + 2), 16);
      return Math.round(start + (end - start) * ratio).toString(16).padStart(2, '0');
    }).join('');
  }) : [startHex];
  const values = samples.map(luminance);
  const worstWhite = Math.min(...values.map(value => 1.05 / (value + 0.05)));
  const worstBlack = Math.min(...values.map(value => (value + 0.05) / 0.05));
  return worstWhite >= worstBlack ? '#fff' : '#111';
}

function getLatencyBadgeHtml(id) {
  const d = profileDelays[id];
  // id 会进 DOM 属性和内联事件，同样按不可信处理。
  const safeId = escapeHtml(id);
  if (!d) return `<span class="latency-badge" id="delay-badge-${safeId}">—</span>`;
  if (d.testing) return `<span class="latency-badge testing" id="delay-badge-${safeId}">...</span>`;

  // Failed, missing, and invalid measurements stay neutral; only a valid
  // positive latency receives a quality color.
  let cls = 'unknown';
  const latencyMs = Number(d.latencyMs);
  if (d.ok && Number.isFinite(latencyMs) && latencyMs > 0) {
    if (latencyMs < 200) cls = 'good';
    else if (latencyMs < 500) cls = 'mid';
    else cls = 'bad';
  }
  return `<span class="latency-badge ${cls}" id="delay-badge-${safeId}">⚡ ${escapeHtml(d.display || '—')}</span>`;
}

function applyFocalCoverPosition(element, imageUrl, focusX, focusY) {
  if (!element || !imageUrl) return;
  const x = Math.max(0, Math.min(1, Number(focusX ?? 0.5)));
  const y = Math.max(0, Math.min(1, Number(focusY ?? 0.5)));
  const image = new Image();
  element._focalCoverImage = image;
  const update = () => {
    if (element._focalCoverImage !== image || !image.naturalWidth || !image.naturalHeight) return;
    const width = element.clientWidth;
    const height = element.clientHeight;
    if (!width || !height) return;
    const scale = Math.max(width / image.naturalWidth, height / image.naturalHeight);
    const scaledWidth = image.naturalWidth * scale;
    const scaledHeight = image.naturalHeight * scale;
    const overflowX = Math.max(0, scaledWidth - width);
    const overflowY = Math.max(0, scaledHeight - height);
    // CSS background-position is an alignment percentage, not a focal coordinate.
    // Convert the normalized focal point so it lands at the center whenever possible.
    const positionX = overflowX ? Math.max(0, Math.min(1, (x * scaledWidth - width / 2) / overflowX)) * 100 : 50;
    const positionY = overflowY ? Math.max(0, Math.min(1, (y * scaledHeight - height / 2) / overflowY)) * 100 : 50;
    element.style.backgroundPosition = positionX + '% ' + positionY + '%';
  };
  image.onload = update;
  image.src = imageUrl;
  if (image.complete) update();
}

function refreshProfileFocalCoverPositions() {
  document.querySelectorAll('.profile-card[data-background-image-url]').forEach(card => {
    const imageUrl = card.dataset.backgroundImageUrl;
    if (imageUrl) {
      if (!card._focalCoverImage || card._focalCoverImage.src !== new URL(imageUrl, window.location.href).href) {
        applyFocalCoverPosition(card, imageUrl, card.dataset.backgroundFocusX, card.dataset.backgroundFocusY);
      } else if (card._focalCoverImage.complete) {
        card._focalCoverImage.onload?.();
      }
    }
  });
  const preview = document.getElementById('edit-node-background-preview');
  if (preview?._focalCoverImage?.complete) preview._focalCoverImage.onload?.();
}

window.addEventListener('resize', refreshProfileFocalCoverPositions, {passive: true});

function renderProfiles(profiles) {
  updateProfileFilterLabels();
  const container = document.getElementById('profiles-list');
  const quickContainer = document.getElementById('quick-profiles');
  if (!profiles.length) {
    const emptyHtml = '<div style="color:var(--text-muted);font-size:0.85rem">' + t('no_profiles') + '</div>';
    container.innerHTML = emptyHtml;
    quickContainer.innerHTML = emptyHtml;
    return;
  }
  const shown = profileFilter === 'fav' ? profiles.filter(p => p.favorite)
    : profileFilter === 'recent' ? profiles.filter(p => (p.lastConnectedAt || 0) > 0)
        .sort((a, b) => (b.lastConnectedAt || 0) - (a.lastConnectedAt || 0))
    : profiles;
  if (!shown.length) {
    const emptyHtml = '<div style="color:var(--text-muted);font-size:0.85rem">' + t('filter_empty') + '</div>';
    container.innerHTML = emptyHtml;
    quickContainer.innerHTML = emptyHtml;
    return;
  }

  const html = shown.map(p => {
    // 节点名/id 都是用户输入，且同时出现在 HTML 属性和内联事件的 JS 字符串里，
    // 两处要用不同的转义（见 jsArg 的说明）。
    const pid = jsArg(p.id);
    const pname = jsArg(p.name);
    const badge = escapeHtml((p.tunnelType === 'kcptun' ? 'KCP' : (p.tunnelType || 'TLS')).toUpperCase());
    const iconStyle = 'width:30px;height:30px;display:inline-flex;align-items:center;justify-content:center;flex:0 0 30px;border-radius:50%;overflow:hidden;font-size:21px;vertical-align:middle';
    const profileIcon = p.iconType === 'emoji' && p.iconValue
      ? `<span class="profile-icon" style="${iconStyle}">${escapeHtml(p.iconValue)}</span>`
      : (p.iconType === 'image' || p.iconType === 'url') && p.iconUrl
        ? `<img class="profile-icon" src="${escapeHtml(p.iconUrl)}?token=${encodeURIComponent(token)}" alt="" loading="lazy" style="${iconStyle};object-fit:contain">`
        : `<span class="profile-icon" style="${iconStyle}">🌐</span>`;
    const bgColor = /^#[0-9a-fA-F]{6}$/.test(p.backgroundColor || '') ? p.backgroundColor : '';
    const bgEnd = /^#[0-9a-fA-F]{6}$/.test(p.backgroundColorEnd || '') ? p.backgroundColorEnd : '';
    const bgAngle = Math.max(0, Math.min(360, Number(p.backgroundGradientAngle) || 135));
    let cardBackgroundStyle = '';
    let cardTextColor = '';
    if (p.backgroundType === 'solid' && bgColor) {
      cardTextColor = getProfileBackgroundTextColor(bgColor);
      cardBackgroundStyle = `background:${bgColor};color:${cardTextColor};`;
    } else if (p.backgroundType === 'gradient' && bgColor && bgEnd) {
      cardTextColor = getProfileBackgroundTextColor(bgColor, bgEnd, true);
      cardBackgroundStyle = `background:linear-gradient(${bgAngle}deg,${bgColor},${bgEnd});color:${cardTextColor};`;
    } else if ((p.backgroundType === 'image' || p.backgroundType === 'url') && p.backgroundImageUrl) {
      const imageUrl = `${p.backgroundImageUrl}?token=${encodeURIComponent(token)}`;
      cardTextColor = '#fff';
      cardBackgroundStyle = `background-image:linear-gradient(rgba(0,0,0,.58),rgba(0,0,0,.58)),url('${escapeHtml(imageUrl)}');background-size:cover;background-position:center;color:#fff;`;
    }
    const customBackgroundClass = cardBackgroundStyle ? 'custom-bg' : '';
    const hasBgImage = (p.backgroundType === 'image' || p.backgroundType === 'url') && p.backgroundImageUrl;
    return `
    <div class="profile-card ${p.isSelected ? 'selected' : ''} ${customBackgroundClass}" ${hasBgImage ? `data-background-image-url="${escapeHtml(p.backgroundImageUrl + '?token=' + encodeURIComponent(token))}" data-background-focus-x="${Math.max(0, Math.min(1, Number(p.backgroundFocusX ?? 0.5)))}" data-background-focus-y="${Math.max(0, Math.min(1, Number(p.backgroundFocusY ?? 0.5)))}"` : ''} style="${cardBackgroundStyle}">
      <div class="profile-header">
        ${profileIcon}
        <button class="fav-star ${p.favorite ? 'on' : ''}" onclick="toggleFavorite('${pid}')" title="${t(p.favorite ? 'fav_remove' : 'fav_add')}">${p.favorite ? '⭐' : '☆'}</button>
        <span class="profile-name">${escapeHtml(p.name)}</span>
        <span class="profile-badge">${badge}</span>
        ${(Number(p.ecmpRaceCount) >= 2 && ['raw', 'http', 'websocket', 'h2', 'grpc', 'xhttp'].includes(p.tunnelType || 'raw')) ? `<span class="profile-badge">ECMP×${Number(p.ecmpRaceCount)}</span>` : ''}
        ${p.subName ? `<span class="profile-badge" title="${escapeHtml(p.subName)}">${t('badge_from_subscription')}</span>` : ''}
      </div>
      <div class="profile-addr">🌐 ${escapeHtml(p.sshAddr)}</div>
      ${p.note ? `<div class="profile-addr" style="color:var(--text-muted)">📝 ${escapeHtml(p.note)}</div>` : ''}
      <div class="profile-meta">
        <span class="profile-traffic">↑ ${formatBytes(p.totalTx)}  ↓ ${formatBytes(p.totalRx)}</span>
        ${getLatencyBadgeHtml(p.id)}
      </div>
      <div class="profile-actions">
        ${p.isSelected ? '<span style="color:var(--primary);font-size:0.82rem;font-weight:800">' + t('badge_selected') + '</span>' : `<button class="btn btn-sm btn-primary" onclick="selectProfile('${pid}', '${pname}')">${t('btn_select_this')}</button>`}
        <button class="btn btn-sm" id="btn-ping-${escapeHtml(p.id)}" onclick="testSingleProfileLatency('${pid}', '${pname}')">${t('btn_ping')}</button>
        <button class="btn btn-sm" onclick="openEditModal('${pid}')">${t('btn_edit_profile')}</button>
        <button class="btn btn-sm btn-danger" onclick="deleteProfile('${pid}', '${pname}')">${t('btn_delete')}</button>
      </div>
    </div>
  `;
  }).join('');

  container.innerHTML = html;
  quickContainer.innerHTML = html;
  refreshProfileFocalCoverPositions();
}

function setProfileFilter(f) {
  profileFilter = f;
  renderProfiles(allProfiles);
}

/** 三个筛选 tab 的文案（带计数）与选中态。计数口径与手机端 updateNodeTabCounts 一致。 */
function updateProfileFilterLabels() {
  const all = allProfiles.length;
  const fav = allProfiles.filter(p => p.favorite).length;
  const recent = allProfiles.filter(p => (p.lastConnectedAt || 0) > 0).length;
  const set = (id, text, active) => {
    const el = document.getElementById(id);
    if (!el) return;
    el.textContent = text;
    el.classList.toggle('active', active);
  };
  set('pfilter-all', t('filter_tab_all', {count: all}), profileFilter === 'all');
  set('pfilter-fav', '⭐ ' + t('filter_tab_favorites', {count: fav}), profileFilter === 'fav');
  set('pfilter-recent', '🕐 ' + t('filter_tab_recent', {count: recent}), profileFilter === 'recent');
}

/** 列表级收藏切换：只发 {id, favorite}，服务端 copy(...) 其余字段原样保留。 */
async function toggleFavorite(id) {
  const p = allProfiles.find(item => item.id === id);
  if (!p) return;
  try {
    const res = await fetch('/api/profiles/update?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({id: id, favorite: !p.favorite})
    });
    if (res.ok) { loadProfiles(); } else { showToast(t('toast_profile_update_failed')); }
  } catch (_) { showToast(t('toast_profile_update_failed')); }
}

// ── 测速逻辑 (Ping / Latency Test) ──
async function testAllProfilesLatency() {
  if (!allProfiles.length) return;
  allProfiles.forEach(p => {
    profileDelays[p.id] = { testing: true, display: '...' };
    const badge = document.getElementById('delay-badge-' + p.id);
    if (badge) {
      badge.className = 'latency-badge testing';
      badge.textContent = '...';
    }
  });

  const btnAll = document.getElementById('t-btn-test-latency-all');
  const btnQuick = document.getElementById('t-btn-quick-test-latency');
  if (btnAll) btnAll.disabled = true;
  if (btnQuick) btnQuick.disabled = true;

  try {
    const res = await fetch('/api/profiles/ping?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({})
    });
    const data = await res.json();
    if (res.ok && data.status === 'success' && data.results) {
      for (const [id, r] of Object.entries(data.results)) {
        profileDelays[id] = {
          ok: r.ok,
          latencyMs: r.latencyMs,
          display: r.display,
          testing: false
        };
      }
      showToast(t('toast_all_latency_tested'));
    } else {
      showToast(t('toast_latency_failed'));
    }
  } catch (_) {
    showToast(t('toast_latency_failed'));
  } finally {
    if (btnAll) btnAll.disabled = false;
    if (btnQuick) btnQuick.disabled = false;
    renderProfiles(allProfiles);
  }
}

async function testSingleProfileLatency(id, name) {
  profileDelays[id] = { testing: true, display: '...' };
  const badge = document.getElementById('delay-badge-' + id);
  if (badge) {
    badge.className = 'latency-badge testing';
    badge.textContent = '...';
  }
  const btn = document.getElementById('btn-ping-' + id);
  if (btn) btn.disabled = true;

  try {
    const res = await fetch('/api/profiles/ping?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({id: id})
    });
    const data = await res.json();
    if (res.ok && data.status === 'success' && data.results && data.results[id]) {
      const r = data.results[id];
      profileDelays[id] = {
        ok: r.ok,
        latencyMs: r.latencyMs,
        display: r.display,
        testing: false
      };
      if (r.ok) {
        showToast(t('toast_latency_tested', {name: name, delay: r.display}));
      } else {
        showToast((name || 'Node') + ': ' + (r.error ? r.error : r.display));
      }
    } else {
      profileDelays[id] = { ok: false, latencyMs: -1, display: 'Error', testing: false };
      showToast(t('toast_latency_failed'));
    }
  } catch (_) {
    profileDelays[id] = { ok: false, latencyMs: -1, display: 'Error', testing: false };
    showToast(t('toast_latency_failed'));
  } finally {
    if (btn) btn.disabled = false;
    renderProfiles(allProfiles);
  }
}

async function selectProfile(id, name) {
  await fetch('/api/profiles/select?token=' + token, {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({id})
  });
  showToast(t('toast_switched_node', {name: name}));
  loadProfiles();
  fetchStatus();
}

async function deleteProfile(id, name) {
  if (!confirm(t('confirm_delete', {name}))) return;
  await fetch('/api/profiles/delete?token=' + token, {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({id})
  });
  showToast(t('toast_deleted_node', {name: name}));
  loadProfiles();
  fetchStatus();
}

// ── 编辑节点 Edit Modal 逻辑 (与 Android 手机端完全一致的动态条件显示) ──
// 字段显隐唯一来源：docs/transports.md 的字段消费矩阵。
// 与 app 端 TunnelFieldSpec.kt 必须同步维护——过去各处手写 if 导致 wss/h2-TLS 等
// 场景下"字段该显示没显示"的漂移，勿再新增散落的类型判断。
function tunnelFieldSpec(type) {
  const base = {
    proxyAddr: 'host',      // host | range | bare | hidden
    customHost: false, customPath: false,
    proxyAuth: 'none',      // none | userpass | bearer
    tlsCapable: false, tlsFixed: false,
    alpn: false, httpPayload: false, statusCheck: false,
    dnsOptions: false, noise: false, heartbeat: false, xhttpOptions: false,
    kcpOptions: false, udpOptions: false, icmpOptions: false,
    paddingOptions: false, masqueAlpnOptions: false, proxyAddrWhenTlsOnly: false,
    ecmpRace: false,
    // myssh 24195a2：xhttp 无条件读取 proxy_auth_token 作为 PSK，忽略开关
    proxyAuthAlwaysRequired: false
  };
  const t = (o) => Object.assign({}, base, o);
  switch (type) {
    case 'raw': return t({ tlsCapable: true, proxyAddrWhenTlsOnly: true, ecmpRace: true });
    case 'websocket': return t({ customHost: true, customPath: true, proxyAuth: 'userpass', tlsCapable: true, ecmpRace: true });
    case 'http': return t({ customHost: true, httpPayload: true, proxyAuth: 'userpass', statusCheck: true, ecmpRace: true });
    case 'h2': case 'grpc': return t({ customHost: true, customPath: true, proxyAuth: 'bearer', tlsCapable: true, heartbeat: true, paddingOptions: true, ecmpRace: true });
    case 'h3': case 'webtransport': return t({ customHost: true, customPath: true, proxyAuth: 'bearer', tlsFixed: true, heartbeat: true, paddingOptions: true });
    case 'masque': return t({ customHost: true, customPath: true, proxyAuth: 'bearer', tlsFixed: true, heartbeat: true, paddingOptions: true, masqueAlpnOptions: true });
    case 'quic': return t({ tlsFixed: true });
    case 'xhttp': return t({ customHost: true, customPath: true, proxyAuth: 'bearer', tlsCapable: true, alpn: true, xhttpOptions: true, proxyAuthAlwaysRequired: true, ecmpRace: true });
    case 'kcptun': return t({ kcpOptions: true });
    case 'udp_custom': return t({ proxyAddr: 'range', udpOptions: true, noise: true });
    case 'dns_custom': return t({ proxyAddr: 'hidden', dnsOptions: true, noise: true });
    case 'icmp_custom': return t({ proxyAddr: 'bare', icmpOptions: true, noise: true });
    default: return t();
  }
}

function onEditAuthTypeChange() {
  const isKey = document.getElementById('edit-node-auth-type').value === 'privatekey';
  document.getElementById('edit-group-pass').style.display = isKey ? 'none' : 'flex';
  document.getElementById('edit-group-key-pass').style.display = isKey ? 'flex' : 'none';
  document.getElementById('edit-group-private-key').style.display = isKey ? 'flex' : 'none';
}

// ── 节点编辑统一校验（镜像 native FieldRules.compute，勿在此之外再写类型分支）──
// 单一事实来源：谓词 + computeFieldVerdict。输入变化只刷新已触碰字段，保存时全量刷新
// 并聚焦首个错误；warn 级（短 PSK、xhttp 无指纹）不阻断，保存后以 toast 呈现。
let LV_TOUCHED = new Set();
let lvWired = false;

const LV_KEY_TO_ID = {
  SSH_ADDR: 'edit-node-ssh-addr', PROXY_ADDR: 'edit-node-proxy-addr',
  SERVER_NAME: 'edit-node-server-name', CUSTOM_PATH: 'edit-node-custom-path',
  DNS_SERVERS: 'edit-node-dns-servers', DNS_DOMAIN: 'edit-node-dns-domain',
  DNS_RECORD_TYPE: 'edit-node-dns-type', DNS_PSK: 'edit-node-dns-psk', DNS_MARKER: 'edit-node-dns-marker',
  NOISE_KEY: 'edit-node-noise-public-key',
  UDP_PSK: 'edit-node-udp-custom-psk', UDP_MAGIC: 'edit-node-udp-custom-magic',
  UDP_MAX_PKT: 'edit-node-udp-custom-max-pkt', UDP_MTU_PROBE: 'edit-node-udp-custom-mtu-probe',
  ICMP_PSK: 'edit-node-icmp-psk', ICMP_MAGIC: 'edit-node-icmp-magic',
  KCP_PASSWORD: 'edit-node-kcp-pass', KCP_SNDWND: 'edit-node-kcp-sndwnd', KCP_RCVWND: 'edit-node-kcp-rcvwnd',
  KCP_MTU: 'edit-node-kcp-mtu', KCP_SMUXVER: 'edit-node-kcp-smuxver', KCP_KEEPALIVE: 'edit-node-kcp-keepalive',
  KCP_DATA_SHARDS: 'edit-node-kcp-data-shards', KCP_PARITY_SHARDS: 'edit-node-kcp-parity-shards',
  HTTP_PAYLOAD: 'edit-node-http-payload',
  AUTH_USER: 'edit-node-auth-user', AUTH_PASS: 'edit-node-auth-pass', AUTH_TOKEN: 'edit-node-auth-token',
  SSH_FINGERPRINT: 'edit-node-ssh-fingerprint', CERT_FINGERPRINT: 'edit-node-cert-fingerprint',
  CHUNK_SIZE: 'edit-node-xhttp-chunk-size', HEARTBEAT: 'edit-node-heartbeat-interval',
  PADDING_MIN_BYTES: 'edit-node-padding-min-bytes', MASQUE_ALPN: 'edit-node-masque-alpn',
  XHTTP_PADDING: 'edit-node-xhttp-padding',
  XHTTP_WINDOW_SIZE: 'edit-node-xhttp-window-size-mb',
  XHTTP_MAX_CONNS: 'edit-node-xhttp-max-conns',
  XHTTP_MAX_CONCURRENT_POLL_REQUESTS: 'edit-node-xhttp-max-concurrent-poll-requests',
  ECMP_RACE_COUNT: 'edit-node-ecmp-race-count'
};

// 凭据框（见 SECRET_INPUT_IDS）在**显示态**是「空框 + hint」，服务端给的哨兵暂存在 `dataset.secret`。
// 但校验读的是「这个字段有没有值」：空框 ≠ 没有凭据，否则已存密码的节点会被 `computeFieldVerdict`
// 误报「必填」（AUTH_PASS / AUTH_TOKEN / KCP_PASSWORD，以及依赖 sshPassFallbackAvailable 的
// UDP_PSK / ICMP_PSK）。所以空框时回落到哨兵，语义与本改动之前「框里就是 *****」完全一致 ——
// 4220/4226/4233 那三处 `!isSecretMask(...)` 旁路正是为此而写。非凭据字段没有 dataset.secret，不受影响。
// ⚠️ 提交用的 payload 不读本函数（submitEditProfileImpl 直接读 .value），所以这里回落到哨兵不会污染请求体。
const lvVal = id => {
  const e = document.getElementById(id);
  if (!e) return '';
  return (e.value || e.dataset.secret || '').trim();
};

// 谓词（逐条对应 native）
function isHostPortJP(v){ const m=/^([^\s:/]+|\[[0-9a-fA-F:.]+\]):(\d{1,5})$/.exec(v); return !!m && +m[2]>=1 && +m[2]<=65535; }
function isHostPortRangeJP(v){ const m=/^([^\s:/]+|\[[0-9a-fA-F:.]+\]):(\d{1,5}(?:-\d{1,5})?(?:,\d{1,5}(?:-\d{1,5})?)*)$/.exec(v); if(!m) return false; return m[2].split(',').every(part=>{ const b=part.split('-').map(Number); return b.every(n=>n>=1&&n<=65535) && (b.length===1 || b[0]<=b[1]); }); }
function isBareHostJP(v){ return /^(\[[0-9a-fA-F:.]+\]|[A-Za-z0-9][A-Za-z0-9._\-]*)$/.test(v); }
function isFingerprintJP(v){ const s=v.replace(/[:\s]/g,''); return s.length===64 && /^[0-9a-fA-F]+$/.test(s); }
// SSH 主机指纹：64-hex 或 OpenSSH 的 SHA256:<unpadded-base64>（与 Kotlin isSshFingerprint 一致）。
// 43 位 base64（可选补位 =）恰好解码 32 字节，与 App 的解码长度校验等价。
function isSshFingerprintJP(v){
  const s=v.trim();
  if(isFingerprintJP(s)) return true;
  if(!s.startsWith('SHA256:')) return false;
  return /^[A-Za-z0-9+/]{43}=?$/.test(s.slice(7));
}
function isNoisePublicKeyJP(v){ if(!v) return true; if(/^[0-9a-fA-F]{64}$/.test(v)) return true; if(!/^[A-Za-z0-9+/]+={0,2}$/.test(v)) return false; try { return atob(v+'='.repeat((4-v.length%4)%4)).length===32; } catch(_){ return false; } }
function isHexMagicJP(v){ const d=/^0x/i.test(v)?v.slice(2):v; return d.length>0 && d.length<=8 && /^[0-9a-fA-F]+$/.test(d); }
function isUdpMagicJP(v){ return v==='' || isHexMagicJP(v) || new TextEncoder().encode(v).length===4; }
function isIcmpMagicJP(v){ return v==='' || isHexMagicJP(v); }
function isUdpMtuProbeJP(v){ return v==='' || ['auto','on','true','1','off','false','0'].includes(v.toLowerCase()); }
// masque ALPN：SDK 只有 ""(auto)/"h3"/"h2" 三个取值（client_api.go 严格相等，不拆逗号）。
// 历史别名 h3,h2 / h2,h3 已移除（行为与 auto 完全相同，不表达任何 SDK 能力）。
function isMasqueAlpnJP(v){ const s=v.toLowerCase().replace(/\s/g,''); return s==='' || ['auto','h3','h2'].includes(s); }
function isIntJP(v){ return /^[+-]?\d+$/.test(v); }
function intOrBlankInRangeJP(v,min,max){ return v==='' || (isIntJP(v) && +v>=min && +v<=max); }
function intOrBlankOrZeroInJP(v,min,max){ return v==='' || (isIntJP(v) && (+v===0 || (+v>=min && +v<=max))); }
function isChunkSizeJP(v){ return v==='' || (isIntJP(v) && (+v===0 || (+v>=16 && +v<=900))); }
// XHTTP field rules mirror core/repo/ProfileValidation.kt — the single source of truth.
// Both runtimes are checked against the same case table by
// scripts/check-xhttp-validation-parity.mjs (core/src/test/resources/xhttp-validation-cases.json).
// int32MaxJP: Kotlin's toIntOrNull() is 32-bit. Without this bound JS would accept
// oversized digit strings (1e30, "99999999999999999999") that Kotlin rejects.
function int32MaxJP(){ return 2147483647; }
function isInt32JP(v){ return isIntJP(v) && Number.isSafeInteger(+v) && +v<=int32MaxJP(); }
function isXhttpPaddingJP(v){
  const spec=v.trim().toLowerCase();
  if(['','auto','default','off','none'].includes(spec)) return true;
  const parts=spec.split(',');
  if(parts.length>8) return false;
  const size=s=>{ const q=s.trim(); if(!/^\d+$/.test(q)) return null; const n=Number(q); return (Number.isSafeInteger(n)&&n<=int32MaxJP())?n:null; };
  let prev=-1;
  for(const raw of parts){
    const part=raw.trim(); if(!part) return false;
    let below=null, range=part;
    const colon=part.indexOf(':');
    if(colon>=0){ below=size(part.slice(0,colon)); if(below===null) return false; range=part.slice(colon+1); }
    const dash=range.indexOf('-'); if(dash<0) return false;
    const lo=size(range.slice(0,dash)), hi=size(range.slice(dash+1));
    if(lo===null||hi===null||lo<1||lo>hi||hi>65535) return false;
    const b=below===null?lo:below;
    if(b<1||lo<b-1||b<=prev) return false;
    prev=b;
  }
  return true;
}
function isXhttpWindowSizeJP(v){ return v==='' || (isInt32JP(v) && +v>=0 && +v<=64); }
function isXhttpMaxConnsJP(v){ return v==='' || (isInt32JP(v) && +v>=0); }
function isXhttpMaxConcurrentPollRequestsJP(v){ return v==='' || (isInt32JP(v) && +v>=0 && +v<=32); }
function isEcmpRaceCountJP(v){ return v==='' || (isInt32JP(v) && +v>=0 && +v<=16); }
function isXhttpPskJP(v){ return /^[0-9a-fA-F]{64}$/.test(v) || /^[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$/.test(v); }
// DNS 上游列表：与 Kotlin isDnsServerList 一致 —— 除了要有条目，
// 每条在 scheme（udp/tcp/tls/dot/https）前缀之后还必须有 host（udp:// 会放行到 host 为空）
function isDnsServerListJP(v){
  const items=v.split(/[,\s]+/).filter(Boolean);
  if(items.length===0) return false;
  return items.every(e=>{
    const i=e.indexOf('://');
    const host=i>=0?e.slice(i+3):e;
    return host.length>0;
  });
}

function readEditorSnapshot(){
  const type = lvVal('edit-node-tunnel-type');
  const spec = tunnelFieldSpec(type);
  let proxyAddr = lvVal('edit-node-proxy-addr');
  if (spec.proxyAddr === 'bare') proxyAddr = proxyAddr.replace(/:\d+$/, ''); // ICMP 无端口：剥掉误输的 :port
  return {
    spec, tlsActive: spec.tlsFixed || (spec.tlsCapable && document.getElementById('edit-node-tls').checked),
    sshAddr: lvVal('edit-node-ssh-addr'), proxyAddr,
    serverName: lvVal('edit-node-server-name'), customPath: lvVal('edit-node-custom-path'),
    dnsServers: lvVal('edit-node-dns-servers'), dnsDomain: lvVal('edit-node-dns-domain'),
    dnsRecordType: lvVal('edit-node-dns-type'), dnsPsk: lvVal('edit-node-dns-psk'), dnsMarker: lvVal('edit-node-dns-marker'),
    noisePublicKey: lvVal('edit-node-noise-public-key'),
    udpPsk: lvVal('edit-node-udp-custom-psk'), udpMagic: lvVal('edit-node-udp-custom-magic'),
    udpMaxPkt: lvVal('edit-node-udp-custom-max-pkt'), udpMtuProbe: lvVal('edit-node-udp-custom-mtu-probe'),
    icmpPsk: lvVal('edit-node-icmp-psk'), icmpMagic: lvVal('edit-node-icmp-magic'),
    kcpPassword: lvVal('edit-node-kcp-pass'), kcpSndwnd: lvVal('edit-node-kcp-sndwnd'), kcpRcvwnd: lvVal('edit-node-kcp-rcvwnd'),
    kcpMtu: lvVal('edit-node-kcp-mtu'), kcpSmuxver: lvVal('edit-node-kcp-smuxver'), kcpKeepalive: lvVal('edit-node-kcp-keepalive'),
    kcpDataShards: lvVal('edit-node-kcp-data-shards'), kcpParityShards: lvVal('edit-node-kcp-parity-shards'),
    httpPayload: lvVal('edit-node-http-payload'),
    authEnabled: document.getElementById('edit-node-proxy-auth').checked,
    authUser: lvVal('edit-node-auth-user'), authPass: lvVal('edit-node-auth-pass'), authToken: lvVal('edit-node-auth-token'),
    verifySshFp: document.getElementById('edit-node-verify-ssh-fp').checked, sshFingerprint: lvVal('edit-node-ssh-fingerprint'),
    verifyCertFp: document.getElementById('edit-node-verify-cert').checked, certFingerprint: lvVal('edit-node-cert-fingerprint'),
    chunkSize: lvVal('edit-node-xhttp-chunk-size'), heartbeat: lvVal('edit-node-heartbeat-interval'),
    paddingMinBytes: lvVal('edit-node-padding-min-bytes'), masqueAlpn: lvVal('edit-node-masque-alpn'),
    xhttpPadding: lvVal('edit-node-xhttp-padding'),
    xhttpWindowSizeMB: lvVal('edit-node-xhttp-window-size-mb'),
    xhttpMaxConns: lvVal('edit-node-xhttp-max-conns'),
    xhttpMaxConcurrentPollRequests: lvVal('edit-node-xhttp-max-concurrent-poll-requests'),
    ecmpRaceCount: lvVal('edit-node-ecmp-race-count'),
    sshPassFallbackAvailable: lvVal('edit-node-pass') !== ''
  };
}

// 后端对凭据字段（ProfileSecrets.SECRET_FIELDS）一律返回这个掩码，必须与 Kotlin 侧
// ProfileSecrets.MASK 保持一致。它在表单里代表"已保存的凭据"：用户不动就原样提交回去，
// 服务端识别成"保持原值"。所以它要和真实输入区分开 —— 否则会在长度校验上误报"PSK 太短"。
const SECRET_MASK = '*****';
function isSecretMask(v) { return v === SECRET_MASK; }

// 凭据框的 DOM id —— 必须与 Kotlin 侧 ProfileSecrets.SECRET_FIELDS 一一对应（9 个）。
// 加凭据字段时三处要同改：ProfileSecrets.SECRET_FIELDS、ProfileManager.SECRET_IO_FIELDS、这里。
const SECRET_INPUT_IDS = [
  'edit-node-pass', 'edit-node-key-pass', 'edit-node-private-key',
  'edit-node-auth-token', 'edit-node-auth-pass',
  'edit-node-icmp-psk', 'edit-node-udp-custom-psk', 'edit-node-dns-psk', 'edit-node-kcp-pass'
];

// 「无值态」的 placeholder 快照（由 applyI18n 拍），有已保存值时要拿 hint 顶掉它。
const SECRET_BASE_PH = Object.create(null);

// 凭据框的显示规则：**框里不放值**，只放 hint；真值（掩码）暂存到 `dataset.secret`。
//   · 未动过 + 框为空 → 提交前把哨兵还原回框里 → 服务端识别成「保持原值」
//   · 用户输入了      → 提交用户输入的明文
//   · 点了「删除」    → dataset.secret 被删掉 → 提交空串 → 服务端清空该凭据
//
// 为什么不让掩码直接占着 value：用户看到的会是一坨 `*****`（`privateKey` textarea、
// `dnsTunnelPsk`、`proxyAuthToken` 这 3 个是 type=text，字面可见），而不是
// 「这个节点已经配了密码」这个真正有用的信息。
//
// 「空 / 有值」这一态**不需要协议层新增字段**：服务端 maskInPlace 刻意保留空串
// （`''` = 未设置，`*****` = 已设置），前端经 applySecretMaskDisplay 落到
// `dataset.secret` 的有无，refreshSecretDisplay 据此二分渲染：
//   · 有值 → `secret_saved_hint`（已保存 · 留空则不修改）+ 「删除」按钮
//   · 无值 → 该字段的格式提示，没有提示的字段用 `secret_empty_hint`（未设置）
// 两个分支都必须是**描述该状态本身**的句子，不能互相借用（曾经无值态借用
// 「留空则保持原密码不变」，对没设过密码的节点就是在撒谎）。
//
// ⚠️ 别改成"让接口直接返回 ENC: 密文"：KeystoreUtils 的 AAD 是固定包名，密文
// 可重放、可跨字段贴，拿到它就等于拿到能兑换明文的钥匙；且写入侧一旦比对不中
// 会把密文再加密一层（ENC:ENC:），解密只剥一层 ⇒ 密码变成字面量，节点静默连不上。
function secretGroupOf(el) { return el.closest('.form-group') || el.parentElement; }

function secretClearButton(el) {
  const group = secretGroupOf(el);
  if (!group) return null;
  let btn = group.querySelector('.secret-clear');
  if (!btn) {
    btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'secret-clear';
    btn.onclick = () => {
      delete el.dataset.secret;
      el.value = '';
      refreshSecretDisplay();
      el.focus();
    };
    group.appendChild(btn);
  }
  btn.textContent = t('btn_delete');
  btn.title = t('btn_delete');
  return btn;
}

// 只刷新显示（placeholder / 删除按钮），**不动** `dataset.secret`。
// i18n 重跑、提交结束后的恢复都走它 —— 那时框里的值已不代表"服务端给了掩码"。
function refreshSecretDisplay() {
  for (const id of SECRET_INPUT_IDS) {
    const el = document.getElementById(id);
    if (!el) continue;
    const group = secretGroupOf(el);
    const hasSecret = !!el.dataset.secret;
    // 无值态：优先用该字段自己的格式提示（例如 auth-token 的「例如：Token_Secret_888」、
    // dns-psk 的「留空=匿名；须与服务端一致」），没有提示的字段回落到统一的「未设置」。
    // ⚠️ 这里绝不能借用一个为"有值"语境写的句子：未设置时框里说「留空则保持原密码不变」
    // 会让用户以为已经存过一个密码 —— 那正是「分不清是空还是有值」的来源。
    el.placeholder = hasSecret ? t('secret_saved_hint') : (SECRET_BASE_PH[id] || t('secret_empty_hint'));
    el.classList.toggle('has-secret', hasSecret);
    if (group) group.classList.toggle('has-secret', hasSecret);
    secretClearButton(el);
  }
}

// 由 openEditModal 在回填完（此刻框里是服务端给的掩码）之后调用**一次**：
// 把掩码从框里挪进 `dataset.secret`。此后只能再用 refreshSecretDisplay()。
function applySecretMaskDisplay() {
  for (const id of SECRET_INPUT_IDS) {
    const el = document.getElementById(id);
    if (!el) continue;
    if (el.value) el.dataset.secret = el.value; else delete el.dataset.secret;
    el.value = '';
  }
  refreshSecretDisplay();
}

// 提交前：把未被用户改动的框还原成掩码，让下游既有的 9 处 value 读取逻辑原样工作。
function revealSecretSentinels() {
  for (const id of SECRET_INPUT_IDS) {
    const el = document.getElementById(id);
    if (el && el.value === '' && el.dataset.secret) el.value = el.dataset.secret;
  }
}

// 提交后（保存成功、或校验失败提前 return）：把还原进去的哨兵收回来，恢复「空框 + hint」。
function hideSecretSentinels() {
  for (const id of SECRET_INPUT_IDS) {
    const el = document.getElementById(id);
    if (el && el.dataset.secret && el.value === el.dataset.secret) el.value = '';
  }
  refreshSecretDisplay();
}

function computeFieldVerdict(s){
  const errors = {}, warnings = {};
  const req = 'error_field_required';
  const need = (k,cond,res)=>{ if(!cond) errors[k]=res||req; };
  const warn = (k,cond,res)=>{ if(cond) warnings[k]=res; };
  need('SSH_ADDR', !!s.sshAddr && isHostPortJP(s.sshAddr), 'error_invalid_address_single_port');
  // raw 关 TLS → 直连 ssh_addr，proxy_addr 不校验（与显隐一致）
  if (!(s.spec.proxyAddrWhenTlsOnly && !s.tlsActive)) {
    if(s.spec.proxyAddr==='host') need('PROXY_ADDR', !!s.proxyAddr && isHostPortJP(s.proxyAddr), 'error_invalid_address_single_port');
    else if(s.spec.proxyAddr==='range') need('PROXY_ADDR', !!s.proxyAddr && isHostPortRangeJP(s.proxyAddr), 'error_invalid_address');
    else if(s.spec.proxyAddr==='bare') need('PROXY_ADDR', !!s.proxyAddr && isBareHostJP(s.proxyAddr), 'error_invalid_host_only');
  }
  if(s.tlsActive && s.serverName && /\s/.test(s.serverName)) errors.SERVER_NAME='error_invalid_server_name';
  if(s.spec.customPath && s.customPath && !s.customPath.startsWith('/')) errors.CUSTOM_PATH='error_invalid_path';
  if(s.verifySshFp) need('SSH_FINGERPRINT', !!s.sshFingerprint && isSshFingerprintJP(s.sshFingerprint), 'error_invalid_fingerprint');
  if(s.tlsActive && s.verifyCertFp) need('CERT_FINGERPRINT', !!s.certFingerprint && isFingerprintJP(s.certFingerprint), 'error_invalid_fingerprint');
  warn('CERT_FINGERPRINT', s.spec.xhttpOptions && s.tlsActive && !s.verifyCertFp, 'warn_xhttp_no_fingerprint');
  // ⚠️ myssh 24195a2 取消 xhttp open mode：token 恒被当 PSK 读取，忽略 proxyAuthRequired 开关。
  const authRequired = s.authEnabled || s.spec.proxyAuthAlwaysRequired;
  if(s.spec.proxyAuth!=='none' && authRequired){
    if(s.spec.proxyAuth==='userpass'){ need('AUTH_USER', !!s.authUser); need('AUTH_PASS', !!s.authPass); }
    else if(s.spec.proxyAuthAlwaysRequired){
      if(!s.authToken) errors.AUTH_TOKEN=req;
      else if(!isSecretMask(s.authToken) && !isXhttpPskJP(s.authToken)) errors.AUTH_TOKEN='error_xhttp_psk_format';
    } else need('AUTH_TOKEN', !!s.authToken);
  }
  if(s.spec.httpPayload) need('HTTP_PAYLOAD', !!s.httpPayload);
  if(s.spec.dnsOptions){
    need('DNS_SERVERS', !!s.dnsServers && isDnsServerListJP(s.dnsServers), 'error_invalid_dns_servers');
    need('DNS_DOMAIN', !!s.dnsDomain);
    if(s.noisePublicKey && ['a','aaaa'].includes(s.dnsRecordType.toLowerCase())) errors.DNS_RECORD_TYPE='error_dns_noise_record_type';
    warn('DNS_PSK', s.dnsPsk && !isSecretMask(s.dnsPsk) && s.dnsPsk.length<16, 'warn_psk_short');
    if(s.dnsMarker && (/\s/.test(s.dnsMarker) || s.dnsMarker.length>32)) errors.DNS_MARKER='error_invalid_marker';
  }
  if(s.spec.noise && s.noisePublicKey) need('NOISE_KEY', isNoisePublicKeyJP(s.noisePublicKey), 'error_noise_public_key');
  if(s.spec.udpOptions){
    need('UDP_PSK', !!s.udpPsk || s.sshPassFallbackAvailable, 'error_udp_psk_required');
    warn('UDP_PSK', s.udpPsk && !isSecretMask(s.udpPsk) && s.udpPsk.length<16, 'warn_psk_short');
    need('UDP_MAGIC', isUdpMagicJP(s.udpMagic), 'error_udp_magic');
    need('UDP_MAX_PKT', intOrBlankInRangeJP(s.udpMaxPkt,0,65535), 'error_invalid_number');
    need('UDP_MTU_PROBE', isUdpMtuProbeJP(s.udpMtuProbe), 'error_invalid_mtu_probe');
  }
  if(s.spec.icmpOptions){
    need('ICMP_PSK', !!s.icmpPsk || s.sshPassFallbackAvailable, 'error_icmp_psk');
    warn('ICMP_PSK', s.icmpPsk && !isSecretMask(s.icmpPsk) && s.icmpPsk.length<16, 'warn_psk_short');
    need('ICMP_MAGIC', isIcmpMagicJP(s.icmpMagic), 'error_icmp_magic');
  }
  if(s.spec.kcpOptions){
    need('KCP_PASSWORD', !!s.kcpPassword, 'error_kcp_password');
    need('KCP_SNDWND', intOrBlankInRangeJP(s.kcpSndwnd,0,65535), 'error_invalid_number');
    need('KCP_RCVWND', intOrBlankInRangeJP(s.kcpRcvwnd,0,65535), 'error_invalid_number');
    need('KCP_MTU', intOrBlankInRangeJP(s.kcpMtu,0,65535), 'error_invalid_number');
    need('KCP_SMUXVER', intOrBlankInRangeJP(s.kcpSmuxver,0,2), 'error_invalid_number');
    need('KCP_KEEPALIVE', intOrBlankInRangeJP(s.kcpKeepalive,0,86400), 'error_invalid_number');
    need('KCP_DATA_SHARDS', intOrBlankInRangeJP(s.kcpDataShards,0,255), 'error_invalid_number');
    need('KCP_PARITY_SHARDS', intOrBlankInRangeJP(s.kcpParityShards,0,255), 'error_invalid_number');
  }
  if(s.spec.xhttpOptions){
    need('CHUNK_SIZE', isChunkSizeJP(s.chunkSize), 'error_xhttp_chunk_size');
    need('XHTTP_PADDING', isXhttpPaddingJP(s.xhttpPadding), 'error_xhttp_padding');
    need('XHTTP_WINDOW_SIZE', isXhttpWindowSizeJP(s.xhttpWindowSizeMB), 'error_xhttp_window_size');
    need('XHTTP_MAX_CONNS', isXhttpMaxConnsJP(s.xhttpMaxConns), 'error_xhttp_max_conns');
    need('XHTTP_MAX_CONCURRENT_POLL_REQUESTS', isXhttpMaxConcurrentPollRequestsJP(s.xhttpMaxConcurrentPollRequests), 'error_xhttp_max_concurrent_poll_requests');
  }
  if(s.spec.heartbeat) need('HEARTBEAT', intOrBlankOrZeroInJP(s.heartbeat,5000,300000), 'error_heartbeat_interval');
  if(s.spec.paddingOptions) need('PADDING_MIN_BYTES', intOrBlankInRangeJP(s.paddingMinBytes,-1,65535), 'error_invalid_number');
  if(s.spec.masqueAlpnOptions) need('MASQUE_ALPN', isMasqueAlpnJP(s.masqueAlpn), 'error_invalid_masque_alpn');
  if(s.spec.ecmpRace) need('ECMP_RACE_COUNT', isEcmpRaceCountJP(s.ecmpRaceCount), 'error_ecmp_race_count');
  return {errors, warnings};
}

// ── 字段级 DOM 渲染 ──
function lvGroupFor(key){ const id=LV_KEY_TO_ID[key]; const el=id&&document.getElementById(id); return el?el.closest('.form-group'):null; }
function lvIsVisible(el){ return !!el && el.offsetParent!==null; }
function lvEnsureNodes(g){
  let err=g.querySelector(':scope > .field-error');
  if(!err){ err=document.createElement('span'); err.className='field-error'; g.appendChild(err); }
  let wr=g.querySelector(':scope > .field-warn');
  if(!wr){ wr=document.createElement('span'); wr.className='field-warn'; g.appendChild(wr); }
  return {err,wr};
}
function lvPaint(key, force, verdict){
  const g=lvGroupFor(key); if(!g) return;
  const el=document.getElementById(LV_KEY_TO_ID[key]);
  if(!lvIsVisible(el)){ g.classList.remove('is-invalid','is-warn'); return; } // 隐藏字段：顺带清错误
  const {err,wr}=lvEnsureNodes(g);
  const ekey=verdict.errors[key], wkey=verdict.warnings[key];
  const show=force || LV_TOUCHED.has(key);
  const showErr=!!ekey && show;
  g.classList.toggle('is-invalid', showErr);
  if(showErr) err.textContent=t(ekey);
  if(!showErr && wkey && show){ g.classList.add('is-warn'); wr.textContent=t(wkey); }
  else g.classList.remove('is-warn');
}
function lvPaintAll(keys, force){
  const v=computeFieldVerdict(readEditorSnapshot());
  const target=keys?Array.from(keys):Object.keys(LV_KEY_TO_ID);
  for(const k of target) lvPaint(k, force, v);
  return v;
}
function wireLiveValidation(){
  if(lvWired) return; lvWired=true;
  for(const [key,id] of Object.entries(LV_KEY_TO_ID)){
    const el=document.getElementById(id); if(!el) continue;
    const evt=(el.tagName==='SELECT'||el.type==='checkbox')?'change':'input';
    el.addEventListener(evt, ()=>{ LV_TOUCHED.add(key); lvPaint(key,false); });
  }
  const structural=[['edit-node-tunnel-type',null],['edit-node-tls',null],
    ['edit-node-proxy-auth',null],['edit-node-verify-ssh-fp',null],
    ['edit-node-verify-cert',null],['edit-node-dns-type','DNS_RECORD_TYPE']];
  for(const [id,key] of structural){
    const el=document.getElementById(id); if(!el) continue;
    el.addEventListener('change', ()=>{ if(key) LV_TOUCHED.add(key); lvPaintAll(null,false); });
  }
}
function lvResetTouched(){ LV_TOUCHED=new Set(); lvPaintAll(null,false); }

function editAlpnOptions() {
  // 仅 xhttp 会用到（updateEditModalTunnelFields 按 spec.alpn 门控）。
  // docs/transports.md §5：raw/ws/quic/masque 的 ALPN 均固定不可配。
  return [['h3,h2,http/1.1', null], ['h3,h2', 'opt_alpn_h3_h2'], ['h2,h3', 'opt_alpn_h2_h3'],
    ['h3', 'opt_alpn_h3'], ['h2', 'opt_alpn_h2'], ['http/1.1', null], ['h2,http/1.1', null]];
}

function tlsActiveOf(spec, tunnelTlsEnabled) {
  return spec.tlsFixed || (spec.tlsCapable && tunnelTlsEnabled);
}

function updateEditModalTunnelFields() {
  const selected = document.getElementById('edit-node-tunnel-type').value;
  const spec = tunnelFieldSpec(selected);
  const tlsToggle = document.getElementById('edit-group-tls-toggle');
  if (tlsToggle) tlsToggle.style.display = spec.tlsCapable ? 'flex' : 'none';
  const tlsOn = spec.tlsFixed || (spec.tlsCapable && document.getElementById('edit-node-tls').checked);

  // 1. Proxy Addr（ICMP 对端只有 IP；DNS 隧道不消费此字段）
  // raw 关 TLS → myssh 直连 ssh_addr（纯 SSH，无隧道），proxy_addr 不再使用 → 隐藏
  const proxyAddrVisible = spec.proxyAddr !== 'hidden' && (!spec.proxyAddrWhenTlsOnly || tlsOn);
  document.getElementById('edit-group-proxy-addr').style.display = proxyAddrVisible ? 'flex' : 'none';
  const proxyLabel = document.getElementById('t-label-edit-proxy-addr');
  if (proxyLabel) proxyLabel.textContent = spec.proxyAddr === 'bare' ? t('label_edit_proxy_icmp') : t('label_edit_proxy_addr');
  // Show port-range helper hint only for range-capable types (udp_custom)
  const rangeHint = document.getElementById('t-hint-proxy-range');
  if (rangeHint) {
    rangeHint.textContent = t('hint_proxy_range');
    rangeHint.style.display = spec.proxyAddr === 'range' ? 'block' : 'none';
  }

  // 2. Custom Host（按消费矩阵；与 TLS 无关——tunnel_ws.go/tunnel_h2.go 公共路径）
  document.getElementById('edit-group-custom-host').style.display = spec.customHost ? 'flex' : 'none';

  // 3. Server Name（仅 TLS 生效时）
  document.getElementById('edit-group-server-name').style.display = tlsOn ? 'flex' : 'none';

  // 4. Custom Path（webui 无 masque 启用开关；保存时非空即启用 enableCustomPath）
  document.getElementById('edit-group-custom-path').style.display = spec.customPath ? 'flex' : 'none';

  // 5. ALPN：仅 xhttp 消费（docs §5：raw/ws/quic/masque 全部固定不可配）
  const alpnEl = document.getElementById('edit-node-alpn');
  const prevAlpn = alpnEl.value;
  alpnEl.innerHTML = spec.alpn ? editAlpnOptions().map(o =>
    `<option value="${o[0]}">${o[1] ? t(o[1]) : o[0]}</option>`).join('') : '';
  if ([...alpnEl.options].some(opt => opt.value === prevAlpn)) alpnEl.value = prevAlpn;
  document.getElementById('edit-group-alpn').style.display = spec.alpn ? 'flex' : 'none';

  // 6. HTTP Payload
  document.getElementById('edit-group-http-payload-container').style.display = spec.httpPayload ? 'flex' : 'none';

  // 7. Certificate Fingerprint（TLS 生效时）
  document.getElementById('edit-group-cert-fingerprint-row').style.display = tlsOn ? 'flex' : 'none';
  toggleCertFingerprintInput();

  // 8. Proxy Auth（凭据注入在公共路径，与 TLS 无关）
  document.getElementById('edit-group-proxy-auth-container').style.display = spec.proxyAuth !== 'none' ? 'flex' : 'none';
  // xhttp 的开关已被 SDK 忽略（token 恒为 PSK），隐藏避免误导
  const authSwitchRow = document.getElementById('edit-proxy-auth-switch-row');
  if (authSwitchRow) authSwitchRow.style.display = spec.proxyAuthAlwaysRequired ? 'none' : 'flex';
  toggleProxyAuthInputs();

  // 9. DNS Container
  document.getElementById('edit-group-dns-container').style.display = spec.dnsOptions ? 'grid' : 'none';

  // 10. KCP Container
  document.getElementById('edit-group-kcp-container').style.display = spec.kcpOptions ? 'grid' : 'none';

  // 11. UDP Custom Container
  document.getElementById('edit-group-udp-custom-container').style.display = spec.udpOptions ? 'grid' : 'none';

  // 12. Noise Public Key Container (DNS & UDP Custom & ICMP Custom)
  document.getElementById('edit-group-noise-container').style.display = spec.noise ? 'flex' : 'none';

  // 12b. ICMP Custom Container (SSH-over-ICMP)
  document.getElementById('edit-group-icmp-container').style.display = spec.icmpOptions ? 'grid' : 'none';

  // 13. XHTTP Chunk Size Container (XHTTP)
  document.getElementById('edit-group-xhttp-chunk-container').style.display = spec.xhttpOptions ? 'grid' : 'none';

  // 14. Stream Heartbeat Container (h2 family tunnels)
  document.getElementById('edit-group-heartbeat-container').style.display = spec.heartbeat ? 'grid' : 'none';

  // 14a. Padding Min Bytes (h2 family tunnels + masque)；与 heartbeat 解耦，按 spec.paddingOptions 显隐
  const paddingGroup = document.getElementById('edit-group-padding-min-bytes');
  if (paddingGroup) paddingGroup.style.display = spec.paddingOptions ? 'grid' : 'none';

  // 14b. Masque ALPN selector (masque only)
  const masqueAlpnGroup = document.getElementById('edit-group-masque-alpn');
  if (masqueAlpnGroup) masqueAlpnGroup.style.display = spec.masqueAlpnOptions ? 'grid' : 'none';

  // 15. HTTP 状态检测开关（仅 http）
  const statusRow = document.getElementById('edit-group-disable-status-check');
  if (statusRow) statusRow.style.display = spec.statusCheck ? 'flex' : 'none';

  // 15b. ECMP TCP 源端口竞速（TCP 类隧道）
  const ecmpGroup = document.getElementById('edit-group-ecmp-race-count');
  if (ecmpGroup) ecmpGroup.style.display = spec.ecmpRace ? 'block' : 'none';

  // 16. 显隐变化后刷新已触碰字段的校验（隐藏字段顺带清除错误）
  lvPaintAll(null, false);}


function toggleSSHFingerprintInput() {
  const checked = document.getElementById('edit-node-verify-ssh-fp').checked;
  document.getElementById('edit-group-ssh-fingerprint').style.display = checked ? 'block' : 'none';
}

let currentDetailsApplyFp = '';
let currentDetailsTargetId = '';
let currentDetailsCheckboxId = '';

// 探测要与隧道走同一条出口：绑了网卡（wlan0/rmnet0）的节点如果从默认出口探测，
// 拿到的是另一台机器的主机密钥/证书，写下的 pin 会在真连接时校验失败。
function editBindInterface() {
  const el = document.getElementById('edit-node-bind-interface');
  return el ? el.value.trim() : '';
}

async function fetchSSHFingerprint() {
  const sshAddr = document.getElementById('edit-node-ssh-addr').value.trim();
  if (!sshAddr) {
    showToast(t('toast_missing_ssh_addr'));
    document.getElementById('edit-node-ssh-addr').focus();
    return;
  }
  const btn = document.getElementById('t-btn-fetch-ssh-fp');
  if (btn) btn.disabled = true;
  try {
    const res = await fetch('/api/diagnostics/ssh-fingerprint?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ sshAddr, bindInterface: editBindInterface() })
    });
    const data = await res.json();
    if (res.ok && data.status === 'success' && data.fingerprint) {
      document.getElementById('edit-node-ssh-fingerprint').value = data.fingerprint;
      document.getElementById('edit-node-verify-ssh-fp').checked = true;
      document.getElementById('edit-group-ssh-fingerprint').style.display = 'block';
      showToast(t('toast_ssh_fp_success'));
    } else {
      showToast(t('toast_fetch_failed', { msg: data.error || 'Unknown error' }));
    }
  } catch (e) {
    showToast(t('toast_fetch_failed', { msg: e.message }));
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function fetchSSHDetails() {
  const sshAddr = document.getElementById('edit-node-ssh-addr').value.trim();
  if (!sshAddr) {
    showToast(t('toast_missing_ssh_addr'));
    document.getElementById('edit-node-ssh-addr').focus();
    return;
  }
  const btn = document.getElementById('t-btn-details-ssh');
  if (btn) btn.disabled = true;
  try {
    const res = await fetch('/api/diagnostics/ssh-fingerprint?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ sshAddr, bindInterface: editBindInterface() })
    });
    const data = await res.json();
    if (res.ok && data.status === 'success' && data.detailsJson) {
      const d = JSON.parse(data.detailsJson);
      const text = `🌐 ${t('info_target_address')}: ${d.address || sshAddr}\n` +
        `🏷️ ${t('info_server_banner')}: ${d.banner || 'N/A'}\n` +
        `🔑 ${t('info_public_key_type')}: ${d.key_type || 'N/A'}\n` +
        `⚡ ${t('info_handshake_latency')}: ${d.latency_ms || 0} ms\n\n` +
        `🛡️ ${t('info_sha256_fingerprint')}:\n${d.fingerprint_sha256 || 'N/A'}\n\n` +
        `🔒 ${t('info_md5_fingerprint')}:\n${d.fingerprint_md5 || 'N/A'}`;
      openDetailsModal(t('ssh_details_title'), text, d.fingerprint_sha256 || data.fingerprint, 'edit-node-ssh-fingerprint', 'edit-node-verify-ssh-fp');
    } else {
      showToast(t('toast_fetch_failed', { msg: data.error || 'Unknown error' }));
    }
  } catch (e) {
    showToast(t('toast_fetch_failed', { msg: e.message }));
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function fetchCertFingerprint() {
  let target = document.getElementById('edit-node-proxy-addr').value.trim();
  if (!target) target = document.getElementById('edit-node-ssh-addr').value.trim();
  if (!target) {
    showToast(t('toast_missing_proxy_addr'));
    document.getElementById('edit-node-proxy-addr').focus();
    return;
  }
  // SNI 只取 server-name，不回落 custom-host：后者在 myssh 里只作 HTTP Host 头，
  // 从不作为 SNI。留空合法（校验不要求非空），空即不发 SNI，与隧道握手一致。
  const serverName = document.getElementById('edit-node-server-name').value.trim();

  const btn = document.getElementById('t-btn-fetch-cert-fp');
  if (btn) btn.disabled = true;
  try {
    const res = await fetch('/api/diagnostics/tls-fingerprint?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ target, serverName, bindInterface: editBindInterface() })
    });
    const data = await res.json();
    if (res.ok && data.status === 'success' && data.fingerprint) {
      document.getElementById('edit-node-cert-fingerprint').value = data.fingerprint;
      document.getElementById('edit-node-verify-cert').checked = true;
      document.getElementById('edit-group-cert-fingerprint').style.display = 'block';
      showToast(t('toast_cert_fp_success'));
    } else {
      showToast(t('toast_fetch_failed', { msg: data.error || 'Unknown error' }));
    }
  } catch (e) {
    showToast(t('toast_fetch_failed', { msg: e.message }));
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function fetchCertDetails() {
  let target = document.getElementById('edit-node-proxy-addr').value.trim();
  if (!target) target = document.getElementById('edit-node-ssh-addr').value.trim();
  if (!target) {
    showToast(t('toast_missing_proxy_addr'));
    document.getElementById('edit-node-proxy-addr').focus();
    return;
  }
  // 同 fetchCertFingerprint：SNI 只取 server-name，不回落 custom-host。
  const serverName = document.getElementById('edit-node-server-name').value.trim();

  const btn = document.getElementById('t-btn-details-cert');
  if (btn) btn.disabled = true;
  try {
    const res = await fetch('/api/diagnostics/tls-fingerprint?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ target, serverName, bindInterface: editBindInterface() })
    });
    const data = await res.json();
    if (res.ok && data.status === 'success' && data.detailsJson) {
      const d = JSON.parse(data.detailsJson);
      const sans = (d.dns_names && d.dns_names.length) ? d.dns_names.join(', ') : 'N/A';
      const expireStatus = d.is_expired ? t('info_cert_expired') : t('info_days_remaining', {days: d.days_remaining});
      const durationStr = t('info_duration_ms', {ms: d.latency_ms || 0});
      const text = `🌐 ${t('info_target_address')}: ${d.target || target}\n` +
        `🏷️ ${t('info_sni')}: ${d.sni || 'N/A'}\n` +
        `📜 ${t('info_subject')}: ${d.subject || 'N/A'}\n` +
        `🏢 ${t('info_issuer')}: ${d.issuer || 'N/A'}\n` +
        `🌍 ${t('info_sans')}: ${sans}\n` +
        `⏳ ${t('info_cert_validity')}: ${expireStatus}\n` +
        `🔒 ${t('info_signature_alg')}: ${d.signature_algorithm || 'N/A'}\n` +
        `🔑 ${t('info_public_key_alg')}: ${d.public_key_algorithm || 'N/A'}\n` +
        `🛡️ ${t('info_tls_version')}: ${d.tls_version || 'N/A'}\n` +
        `⚡ ${t('info_alpn_negotiation')}: ${d.negotiated_protocol || 'N/A'} (${durationStr})\n\n` +
        `🛡️ ${t('info_sha256_fingerprint')}:\n${d.fingerprint_sha256 || 'N/A'}\n\n` +
        `🔒 ${t('info_sha1_fingerprint')}:\n${d.fingerprint_sha1 || 'N/A'}`;
      openDetailsModal(t('tls_details_title'), text, d.fingerprint_sha256 || data.fingerprint, 'edit-node-cert-fingerprint', 'edit-node-verify-cert');
    } else {
      showToast(t('toast_fetch_failed', { msg: data.error || 'Unknown error' }));
    }
  } catch (e) {
    showToast(t('toast_fetch_failed', { msg: e.message }));
  } finally {
    if (btn) btn.disabled = false;
  }
}

function openDetailsModal(title, content, applyFp, targetInputId, targetCheckboxId) {
  currentDetailsApplyFp = applyFp;
  currentDetailsTargetId = targetInputId;
  currentDetailsCheckboxId = targetCheckboxId;
  document.getElementById('details-modal-title').textContent = title;
  document.getElementById('details-modal-content').textContent = content;
  document.getElementById('details-modal').classList.add('active');
}

function closeDetailsModal() {
  document.getElementById('details-modal').classList.remove('active');
}

function copyDetailsContent() {
  const text = document.getElementById('details-modal-content').textContent;
  copyToClipboard(text);
  showToast(t('toast_details_copied'));
}

function applyDetailsFingerprint() {
  if (currentDetailsApplyFp && currentDetailsTargetId) {
    document.getElementById(currentDetailsTargetId).value = currentDetailsApplyFp;
    if (currentDetailsCheckboxId) {
      document.getElementById(currentDetailsCheckboxId).checked = true;
      if (currentDetailsCheckboxId === 'edit-node-verify-ssh-fp') {
        document.getElementById('edit-group-ssh-fingerprint').style.display = 'block';
      } else if (currentDetailsCheckboxId === 'edit-node-verify-cert') {
        document.getElementById('edit-group-cert-fingerprint').style.display = 'block';
      }
    }
    showToast(t('toast_fp_applied'));
    closeDetailsModal();
  }
}

function toggleCertFingerprintInput() {
  const isChecked = document.getElementById('edit-node-verify-cert').checked;
  const isRowVisible = document.getElementById('edit-group-cert-fingerprint-row').style.display !== 'none';
  document.getElementById('edit-group-cert-fingerprint').style.display = (isChecked && isRowVisible) ? 'flex' : 'none';
}

function toggleProxyAuthInputs() {
  const spec = tunnelFieldSpec(document.getElementById('edit-node-tunnel-type').value);
  const isContainerVisible = document.getElementById('edit-group-proxy-auth-container').style.display !== 'none';
  // myssh 24195a2：xhttp 忽略开关，token 输入框必须始终可见
  const always = spec.proxyAuthAlwaysRequired;
  const isAuthEnabled = always || (document.getElementById('edit-node-proxy-auth').checked && isContainerVisible);

  // 凭据形态由消费矩阵决定（tunnel_ws.go/h2/xhttp），与 TLS 开关无关
  document.getElementById('edit-group-auth-token').style.display = (isAuthEnabled && spec.proxyAuth === 'bearer') ? 'flex' : 'none';
  document.getElementById('edit-group-auth-userpass').style.display = (!always && isAuthEnabled && spec.proxyAuth === 'userpass') ? 'grid' : 'none';
  const pskNote = document.getElementById('t-note-xhttp-psk');
  if (pskNote) pskNote.style.display = always ? 'inline' : 'none';
}

async function loadOutboundNetworkOptions(selectedMode) {
  const selectEl = document.getElementById('edit-node-outbound-network');
  if (!selectEl) return;
  const normalized = ['auto', 'cellular', 'wifi', 'ethernet', 'usb'].includes((selectedMode || '').trim().toLowerCase())
    ? selectedMode.trim().toLowerCase()
    : 'auto';

  let options = [
    { id: 'auto', supported: true, active: false, interfaceNames: [], ipv4Addresses: [], ipv6Addresses: [] },
    { id: 'cellular', supported: true, active: false, interfaceNames: [], ipv4Addresses: [], ipv6Addresses: [] },
    { id: 'wifi', supported: true, active: false, interfaceNames: [], ipv4Addresses: [], ipv6Addresses: [] },
    { id: 'ethernet', supported: true, active: false, interfaceNames: [], ipv4Addresses: [], ipv6Addresses: [] },
    { id: 'usb', supported: true, active: false, interfaceNames: [], ipv4Addresses: [], ipv6Addresses: [] }
  ];
  try {
    const res = await fetch('/api/network/capabilities?token=' + encodeURIComponent(token));
    if (res.ok) {
      const data = await res.json();
      if (Array.isArray(data.options) && data.options.length > 0) {
        options = data.options;
      }
    }
  } catch (_) {}

  const labelKeyMap = {
    auto: 'outbound_net_auto',
    cellular: 'outbound_net_cellular',
    wifi: 'outbound_net_wifi',
    ethernet: 'outbound_net_ethernet',
    usb: 'outbound_net_usb'
  };

  const compressIpv6 = (addr) => {
    const s = String(addr || '').trim();
    if (s.length <= 28) return s;
    const parts = s.split(':');
    if (parts.length < 4) return s;
    return parts.slice(0, 2).join(':') + ':…:' + parts.slice(-2).join(':');
  };
  const visible = options.filter(opt => opt.supported || opt.id === normalized);
  selectEl.innerHTML = '';
  visible.forEach(opt => {
    const item = document.createElement('option');
    item.value = opt.id;
    let label = t(labelKeyMap[opt.id] || opt.id) || opt.id;
    if (!opt.supported) {
      label += ' (' + t('outbound_net_unsupported') + ')';
    } else {
      const details = [];
      if (opt.active && Array.isArray(opt.interfaceNames) && opt.interfaceNames.length > 0) {
        details.push(opt.interfaceNames.join(', '));
      }
      if (Array.isArray(opt.ipv4Addresses)) details.push(...opt.ipv4Addresses);
      if (Array.isArray(opt.ipv6Addresses)) details.push(...opt.ipv6Addresses.map(compressIpv6));
      if (details.length > 0) label += ' (' + details.join(' · ') + ')';
    }
    item.textContent = label;
    selectEl.appendChild(item);
  });
  selectEl.value = normalized;
}

async function openEditModal(id) {
  const p = allProfiles.find(item => item.id === id);
  if (!p) return;

  // Re-check the shared consent on every editor open; native-app revocation must not leave
  // a stale app list in the node-level override editor.
  await loadApps(false);

  // 1. Basic SSH
  document.getElementById('edit-profile-id').value = p.id;
  document.getElementById('edit-node-name').value = p.name || '';
  document.getElementById('edit-node-ssh-addr').value = p.sshAddr || '';
  document.getElementById('edit-node-note').value = p.note || '';
  document.getElementById('edit-node-favorite').checked = !!p.favorite;
  document.getElementById('edit-node-icon-type').value = p.iconType || 'default';
  document.getElementById('edit-node-icon-value').value = p.iconValue || '';
  document.getElementById('edit-node-icon-emoji').value = p.iconType === 'emoji' ? (p.iconValue || '') : '';
  document.getElementById('edit-node-background-type').value = p.backgroundType || 'default';
  document.getElementById('edit-node-background-color').value = /^#[0-9a-fA-F]{6}$/.test(p.backgroundColor || '') ? p.backgroundColor : '#263449';
  document.getElementById('edit-node-background-color-end').value = /^#[0-9a-fA-F]{6}$/.test(p.backgroundColorEnd || '') ? p.backgroundColorEnd : '#111827';
  document.getElementById('edit-node-background-angle').value = Math.max(0, Math.min(360, Number(p.backgroundGradientAngle) || 135));
  document.getElementById('edit-node-background-image-hash').value = p.backgroundImageHash || '';
  document.getElementById('edit-node-background-focus-x').value = String(Math.round(Math.max(0, Math.min(1, Number(p.backgroundFocusX ?? 0.5))) * 100));
  document.getElementById('edit-node-background-focus-y').value = String(Math.round(Math.max(0, Math.min(1, Number(p.backgroundFocusY ?? 0.5))) * 100));
  document.getElementById('edit-node-background-preview-name').textContent = p.name || 'Node';
  document.getElementById('edit-node-background-preview-address').textContent = p.sshAddr || '';
  document.getElementById('edit-node-name').oninput = updateEditProfileBackgroundPreview;
  document.getElementById('edit-node-ssh-addr').oninput = updateEditProfileBackgroundPreview;
  renderEditProfileIconPreview();
  updateEditProfileBackgroundPreview();
  document.getElementById('edit-node-auth-type').value = p.authType || 'password';
  document.getElementById('edit-node-user').value = p.user || '';
  document.getElementById('edit-node-pass').value = p.pass || '';
  document.getElementById('edit-node-key-pass').value = p.keyPass || '';
  document.getElementById('edit-node-private-key').value = p.privateKey || '';
  onEditAuthTypeChange();

  // 2. Tunnel Type & Dynamic Fields
  document.getElementById('edit-node-tunnel-type').value = p.tunnelType || 'raw';
  document.getElementById('edit-node-proxy-addr').value = p.proxyAddr || '';
  document.getElementById('edit-node-custom-host').value = p.customHost || '';
  document.getElementById('edit-node-server-name').value = p.serverName || '';
  document.getElementById('edit-node-custom-path').value = p.customPath || '';
  const tlsCb = document.getElementById('edit-node-tls');
  if (tlsCb) tlsCb.checked = !!p.tunnelTlsEnabled;
  // ALPN 目标值先暂存，等 updateEditModalTunnelFields 重建完候选项再赋值
  const alpnFill = p.tunnelType === 'raw'
    ? (['h1', 'h2'].includes(p.alpn) ? p.alpn : 'auto')
    : (p.alpn || 'h2,http/1.1');
  document.getElementById('edit-node-icmp-psk').value = p.icmpCustomPsk || '';
  document.getElementById('edit-node-icmp-magic').value = p.icmpCustomMagic || '';
  // icmpCustomFamily removed in myssh 152c556; select hidden, always empty.
  document.getElementById('edit-node-icmp-mtu').value = ['', 'probe', 'auto', 'fixed'].includes(p.icmpCustomMtuMode) ? p.icmpCustomMtuMode : '';
  document.getElementById('edit-node-icmp-max-payload').value = p.icmpCustomMaxPayload || '';
  document.getElementById('edit-node-icmp-pace').value = p.icmpCustomPaceMS || '';
  document.getElementById('edit-node-icmp-id-range').value = p.icmpCustomIdRange || '';
  document.getElementById('edit-node-http-payload').value = p.httpPayload || '';
  document.getElementById('edit-node-disable-status-check').checked = !!p.disableStatusCheck;

  // 3. Cert Fingerprint & Proxy Auth
  document.getElementById('edit-node-verify-cert').checked = !!p.verifyCertFingerprint;
  document.getElementById('edit-node-cert-fingerprint').value = p.serverCertFingerprint || '';

  document.getElementById('edit-node-proxy-auth').checked = !!p.proxyAuthRequired;
  document.getElementById('edit-node-auth-token').value = p.proxyAuthToken || '';
  document.getElementById('edit-node-auth-user').value = p.proxyAuthUser || '';
  document.getElementById('edit-node-auth-pass').value = p.proxyAuthPass || '';

  // 4. DNS, KCP, UDP Custom
  document.getElementById('edit-node-dns-servers').value = p.dnsTunnelServers || '';
  document.getElementById('edit-node-dns-domain').value = p.dnsTunnelDomain || '';
  document.getElementById('edit-node-dns-type').value = p.dnsTunnelType || 'txt';
  document.getElementById('edit-node-dns-edns0').checked = !!p.dnsTunnelEDNS0;
  document.getElementById('edit-node-dns-psk').value = p.dnsTunnelPsk || '';
  document.getElementById('edit-node-dns-marker').value = p.dnsTunnelMarker || '';

  document.getElementById('edit-node-kcp-pass').value = p.kcpPassword || '';
  document.getElementById('edit-node-kcp-crypt').value = p.kcpCrypt || 'none';
  document.getElementById('edit-node-kcp-data-shards').value = p.kcpDataShards ?? 10;
  document.getElementById('edit-node-kcp-mode').value = ['fast', 'normal', 'fast2', 'fast3'].includes(p.kcpMode) ? p.kcpMode : 'fast';
  document.getElementById('edit-node-kcp-sndwnd').value = p.kcpSndWnd || '';
  document.getElementById('edit-node-kcp-rcvwnd').value = p.kcpRcvWnd || '';
  document.getElementById('edit-node-kcp-mtu').value = p.kcpMtu || '';
  document.getElementById('edit-node-kcp-nocomp').value = p.kcpNoComp ? '1' : '0';
  document.getElementById('edit-node-kcp-smuxver').value = p.kcpSmuxVer || '';
  document.getElementById('edit-node-kcp-keepalive').value = p.kcpKeepAlive || '';
  document.getElementById('edit-node-kcp-parity-shards').value = p.kcpParityShards ?? 3;

  document.getElementById('edit-node-udp-custom-psk').value = p.udpCustomPsk || '';
  document.getElementById('edit-node-udp-custom-magic').value = p.udpCustomMagic || '';
  document.getElementById('edit-node-udp-custom-paths').value = p.udpCustomPaths || '';
  document.getElementById('edit-node-udp-custom-sockets').value = p.udpCustomSockets || '';
  document.getElementById('edit-node-udp-custom-send-window').value = p.udpCustomSendWindow || '';
  document.getElementById('edit-node-udp-custom-max-pkt').value = p.udpCustomMaxPkt || '';
  document.getElementById('edit-node-udp-custom-mtu-probe').value = ['auto', 'on', 'off'].includes(p.udpCustomMtuProbe) ? p.udpCustomMtuProbe : 'auto';
  // Noise 公钥有三个隧道专属字段 + 一个遗留字段，必须按隧道对号入座。
  // 旧写法把 icmp_custom 也回落到 udpCustomPublicKey：打开一个 ICMP 节点会读到
  // UDP 节点的公钥，保存时再被写回 icmpCustomPublicKey，把 ICMP 自己的密钥覆盖掉。
  // （保存侧已按隧道三选一写入，只有加载侧漏了 icmp。）
  const noiseKeyField = p.tunnelType === 'dns_custom' ? 'dnsTunnelPublicKey'
    : p.tunnelType === 'udp_custom' ? 'udpCustomPublicKey'
    : p.tunnelType === 'icmp_custom' ? 'icmpCustomPublicKey'
    : null;
  document.getElementById('edit-node-noise-public-key').value =
    (noiseKeyField && p[noiseKeyField]) || p.noisePublicKey || '';
  document.getElementById('edit-node-xhttp-chunk-size').value = p.xhttpChunkSizeKB || '';
  document.getElementById('edit-node-xhttp-stream-mode').value = ['auto', 'stream', 'poll'].includes(p.xhttpStreamMode) ? p.xhttpStreamMode : 'auto';
  // myssh 24195a2：空串 / 0 = SDK 默认，编辑时留空
  document.getElementById('edit-node-xhttp-padding').value = p.xhttpPadding || '';
  document.getElementById('edit-node-xhttp-window-size-mb').value = p.xhttpWindowSizeMB || '';
  document.getElementById('edit-node-xhttp-max-conns').value = p.xhttpMaxConns || '';
  document.getElementById('edit-node-xhttp-max-concurrent-poll-requests').value = p.xhttpMaxConcurrentPollRequests || '';
  document.getElementById('edit-node-bind-interface').value = p.bindInterface || '';
  document.getElementById('edit-node-ecmp-race-count').value = p.ecmpRaceCount || '';
  await loadOutboundNetworkOptions(p.outboundNetworkMode || 'auto');
  document.getElementById('edit-node-heartbeat-interval').value = p.heartbeatIntervalMs || '';
  document.getElementById('edit-node-padding-min-bytes').value = p.paddingMinBytes || '';
  // 旧存档可能残留已废弃的 h3,h2 / h2,h3（曾是 auto 的别名）：不在候选集内 => 归一到 auto
  const _mav = (p.masqueAlpn || '').trim().toLowerCase();
  document.getElementById('edit-node-masque-alpn').value =
      (['h3', 'h2'].includes(_mav)) ? _mav : 'auto';

  updateEditModalTunnelFields();
  // 重建完成后再落 ALPN 目标值；不在候选集中则回退到首项
  const alpnEl = document.getElementById('edit-node-alpn');
  alpnEl.value = alpnFill;
  if (alpnEl.value !== alpnFill) alpnEl.selectedIndex = 0;

  // 5. DNS Override
  const dnsOverride = !!p.dnsOverride;
  document.getElementById('edit-node-dns-override').checked = dnsOverride;
  document.getElementById('edit-node-remote-dns').value = p.remoteDns || '';
  document.getElementById('edit-node-local-dns').value = p.localDns || '';
  document.getElementById('edit-node-udpgw-version').value = p.udpgwVersion || 'tun2proxy';
  document.getElementById('edit-node-udpgw-addr').value = p.udpgwAddr || '127.0.0.1:7300';
  document.getElementById('edit-node-geosite-direct').value = p.geositeDirect || '';
  document.getElementById('edit-node-geoip-direct').value = p.geoipDirect || '';
  toggleNodeDnsOverrideGroup();

  // 6. App Filter Override
  const appOverride = !!p.appFilterOverride;
  document.getElementById('edit-node-app-override').checked = appOverride;
  const isAllow = (p.filterMode === 1);
  document.getElementById('mode-node-allow').checked = isAllow;
  document.getElementById('mode-node-disallow').checked = !isAllow;

  const selectedPkgs = new Set((p.filterApps || '').split(',').map(s => s.trim()).filter(Boolean));
  allNodeApps = allApps.map(a => ({
    ...a,
    isSelected: selectedPkgs.has(a.packageName)
  }));
  renderNodeApps(allNodeApps);
  const canEditNodeApps = !!appInventoryConsent?.accepted && appInventoryLoaded;
  [
    document.getElementById('edit-node-app-override'),
    document.getElementById('mode-node-disallow'),
    document.getElementById('mode-node-allow'),
    document.getElementById('node-app-search'),
    document.getElementById('t-btn-node-select-all')
  ].forEach(el => { if (el) el.disabled = !canEditNodeApps; });
  toggleNodeAppOverrideGroup();

  document.getElementById('edit-modal').classList.add('active');

  // 初始化实时校验：首次打开挂载监听，重开清空已触碰标记与既有错误
  wireLiveValidation();
  lvResetTouched();

  // 凭据框：把服务端给的掩码从框里挪进 dataset.secret（显示成「空框 + hint」）。
  // 必须排在上面那批回填之后 —— 它读的就是那些赋值留下的 value。
  applySecretMaskDisplay();
}

function closeEditModal() {
  document.getElementById('edit-modal').classList.remove('active');
}

function toggleNodeDnsOverrideGroup() {
  const isChecked = document.getElementById('edit-node-dns-override').checked;
  document.getElementById('node-dns-override-group').style.display = isChecked ? 'grid' : 'none';
}

function toggleNodeAppOverrideGroup() {
  const isChecked = document.getElementById('edit-node-app-override').checked;
  document.getElementById('node-app-override-group').style.display = isChecked ? 'flex' : 'none';
}

function renderNodeApps(apps) {
  const container = document.getElementById('node-app-list-container');
  if (!container) return;
  if (!appInventoryConsent?.accepted || !appInventoryLoaded) {
    container.innerHTML = '<div class="app-access-empty">节点级应用分流需要先授权应用清单。<button class="btn btn-sm btn-secondary" type="button" onclick="closeEditModal(); switchTab(\'settings\')">前往系统设置授权</button></div>';
    return;
  }
  if (!apps.length) {
    container.innerHTML = '<div style="color:var(--text-muted);font-size:0.85rem;padding:12px">' + escapeHtml(t('no_apps')) + '</div>';
    return;
  }
  container.innerHTML = apps.map(a => {
    const pkg = escapeHtml(a.packageName);
    const versionStr = a.versionName ? 'v' + escapeHtml(a.versionName) : '';
    const subText = [pkg, versionStr].filter(Boolean).join(' • ');
    return `
    <div class="app-item ${a.isSelected ? 'selected' : ''}" data-package="${pkg}" onclick="toggleNodeAppSelection(this.dataset.package)">
      <img class="app-icon" src="/api/app-icon?pkg=${encodeURIComponent(a.packageName)}&token=${encodeURIComponent(token)}&v=${appIconCacheBuster}" loading="lazy" alt="" onerror="this.style.opacity='0.2'" />
      <div class="app-info">
        <div class="app-header">
          <span class="app-name">${escapeHtml(a.appName)}</span>
          ${a.isSystem ? '<span class="app-badge-sys">SYSTEM</span>' : ''}
        </div>
        <span class="app-sub">${subText}</span>
      </div>
      <input type="checkbox" aria-label="${escapeHtml(a.appName)}" ${a.isSelected ? 'checked' : ''} onclick="event.stopPropagation(); toggleNodeAppSelection(this.closest('.app-item').dataset.package)">
    </div>
  `}).join('');
}

function toggleNodeAppSelection(pkg) {
  if (!appInventoryConsent?.accepted || !appInventoryLoaded) return;
  const item = allNodeApps.find(a => a.packageName === pkg);
  if (item) {
    item.isSelected = !item.isSelected;
    filterNodeAppList();
  }
}

function filterNodeAppList() {
  const q = (document.getElementById('node-app-search')?.value || '').toLowerCase();
  const filtered = allNodeApps.filter(a => a.appName.toLowerCase().includes(q) || a.packageName.toLowerCase().includes(q));
  renderNodeApps(filtered);
}

function toggleSelectAllNodeApps() {
  if (!appInventoryConsent?.accepted || !appInventoryLoaded) return;
  const anyUnselected = allNodeApps.some(a => !a.isSelected);
  allNodeApps.forEach(a => a.isSelected = anyUnselected);
  filterNodeAppList();
}

let profileIconUploadInProgress = false;
let profileBackgroundUploadInProgress = false;

function updateEditProfileBackgroundPreview() {
  const preview = document.getElementById('edit-node-background-preview');
  if (!preview) return;
  const type = document.getElementById('edit-node-background-type')?.value || 'default';
  const previewName = document.getElementById('edit-node-background-preview-name');
  const previewAddress = document.getElementById('edit-node-background-preview-address');
  if (previewName) previewName.textContent = document.getElementById('edit-node-name')?.value || 'Node';
  if (previewAddress) previewAddress.textContent = document.getElementById('edit-node-ssh-addr')?.value || '';
  const start = document.getElementById('edit-node-background-color')?.value || '#263449';
  const end = document.getElementById('edit-node-background-color-end')?.value || '#111827';
  const angle = Math.max(0, Math.min(360, Number(document.getElementById('edit-node-background-angle')?.value) || 135));
  const hash = document.getElementById('edit-node-background-image-hash')?.value || '';
  const endWrap = document.getElementById('edit-node-background-end-wrap');
  const angleWrap = document.getElementById('edit-node-background-angle-wrap');
  const focusWrap = document.getElementById('edit-node-background-focus-wrap');
  const focusX = Math.max(0, Math.min(100, Number(document.getElementById('edit-node-background-focus-x')?.value ?? 50)));
  const focusY = Math.max(0, Math.min(100, Number(document.getElementById('edit-node-background-focus-y')?.value ?? 50)));
  if (endWrap) endWrap.style.display = type === 'gradient' ? '' : 'none';
  if (angleWrap) angleWrap.style.display = type === 'gradient' ? '' : 'none';
  if (focusWrap) focusWrap.style.display = type === 'image' ? '' : 'none';
  preview.style.background = '';
  preview.style.backgroundImage = '';
  preview.style.backgroundSize = '';
  preview.style.backgroundPosition = '';
  preview.classList.toggle('has-custom-background', type !== 'default');
  if (type === 'solid') preview.style.background = start;
  else if (type === 'gradient') preview.style.background = `linear-gradient(${angle}deg,${start},${end})`;
  else if (type === 'image' && /^[0-9a-f]{64}$/.test(hash)) {
    preview.style.backgroundImage = `linear-gradient(rgba(0,0,0,.58),rgba(0,0,0,.58)),url("/api/profile-backgrounds/${hash}?token=${encodeURIComponent(token)}")`;
    preview.style.backgroundSize = 'cover';
    preview.style.backgroundPosition = 'center';
    applyFocalCoverPosition(
      preview,
      `/api/profile-backgrounds/${hash}?token=${encodeURIComponent(token)}`,
      focusX / 100,
      focusY / 100
    );
  }
  preview.style.color = type === 'default' ? 'var(--text)'
    : type === 'image' ? '#fff'
      : getProfileBackgroundTextColor(start, end, type === 'gradient');
}

function resetEditProfileBackground() {
  document.getElementById('edit-node-background-type').value = 'default';
  document.getElementById('edit-node-background-image-hash').value = '';
  document.getElementById('edit-node-background-file').value = '';
  document.getElementById('edit-node-background-focus-x').value = '50';
  document.getElementById('edit-node-background-focus-y').value = '50';
  updateEditProfileBackgroundPreview();
}

async function uploadEditProfileBackground(event) {
  const input = event?.target;
  const file = input?.files?.[0];
  if (!file) return;
  if (file.size > 20 * 1024 * 1024) {
    showToast(t('edit_profile_icon_image_too_large'));
    input.value = '';
    return;
  }
  profileBackgroundUploadInProgress = true;
  const objectUrl = URL.createObjectURL(file);
  const image = new Image();
  image.onload = async () => {
    try {
      if (!image.width || !image.height || image.width * image.height > 80000000) throw new Error('image dimensions exceed limit');
      let dataUrl = '';
      // Crop once to the shared 16:9 card viewport, then reduce resolution before
      // spending more quality. The server repeats this normalization as the authority.
      const targetRatio = 16 / 9;
      const sourceRatio = image.width / image.height;
      const cropWidth = sourceRatio > targetRatio ? image.height * targetRatio : image.width;
      const cropHeight = sourceRatio > targetRatio ? image.height : image.width / targetRatio;
      const cropX = (image.width - cropWidth) / 2;
      const cropY = (image.height - cropHeight) / 2;
      const maxDataUrlLength = 'data:image/webp;base64,'.length + Math.ceil(16 * 1024 / 3) * 4;
      for (const width of [320, 288, 256, 224, 192, 160, 128, 96]) {
        if (width > cropWidth && width !== 96) continue;
        const height = width * 9 / 16;
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        if (!ctx) throw new Error('canvas unavailable');
        ctx.drawImage(image, cropX, cropY, cropWidth, cropHeight, 0, 0, width, height);
        for (const quality of [.86, .78, .70, .62, .54, .46, .38, .32, .26]) {
          const candidate = canvas.toDataURL('image/webp', quality);
          if (!candidate.startsWith('data:image/webp;base64,')) throw new Error('WebP encoding unavailable');
          if (candidate.length <= maxDataUrlLength) { dataUrl = candidate; break; }
        }
        if (dataUrl) break;
      }
      if (!dataUrl) throw new Error('compressed background exceeds 16 KiB');
      showToast(t('edit_profile_background_uploading'));
      const response = await fetch('/api/profile-backgrounds/upload?token=' + encodeURIComponent(token), {
        method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify({data: dataUrl})
      });
      const result = await response.json();
      if (!response.ok || !result.digest) throw new Error(result.error || 'upload failed');
      document.getElementById('edit-node-background-type').value = 'image';
      document.getElementById('edit-node-background-image-hash').value = result.digest;
      document.getElementById('edit-node-background-focus-x').value = '50';
      document.getElementById('edit-node-background-focus-y').value = '50';
      updateEditProfileBackgroundPreview();
    } catch (error) {
      showToast(t('edit_profile_background_upload_failed') + ': ' + (error.message || ''));
    } finally {
      profileBackgroundUploadInProgress = false;
      URL.revokeObjectURL(objectUrl);
      if (input) input.value = '';
    }
  };
  image.onerror = () => {
    profileBackgroundUploadInProgress = false;
    URL.revokeObjectURL(objectUrl);
    input.value = '';
    showToast(t('edit_profile_background_upload_failed'));
  };
  image.src = objectUrl;
}



function renderEditProfileIconPreview() {
  const type = document.getElementById('edit-node-icon-type')?.value || 'default';
  const value = document.getElementById('edit-node-icon-value')?.value || '';
  const emoji = document.getElementById('edit-node-icon-emoji-preview');
  const image = document.getElementById('edit-node-icon-image-preview');
  if (!emoji || !image) return;
  image.onerror = () => {
    image.style.display = 'none';
    emoji.style.display = 'inline-flex';
    emoji.textContent = '🌐';
  };
  if (type === 'image' && /^[0-9a-f]{64}$/.test(value)) {
    image.style.objectFit = 'contain';
    image.src = '/api/profile-icons/' + value + '?token=' + encodeURIComponent(token);
    image.style.display = 'inline-block';
    emoji.style.display = 'none';
  } else {
    image.removeAttribute('src');
    image.style.display = 'none';
    emoji.style.display = 'inline-flex';
    emoji.textContent = type === 'emoji' && value ? value : '🌐';
  }
}

function updateEditProfileEmoji() {
  const value = document.getElementById('edit-node-icon-emoji').value;
  document.getElementById('edit-node-icon-type').value = value ? 'emoji' : 'default';
  document.getElementById('edit-node-icon-value').value = value;
  document.getElementById('edit-node-icon-file').value = '';
  renderEditProfileIconPreview();
}

function resetEditProfileIcon() {
  document.getElementById('edit-node-icon-type').value = 'default';
  document.getElementById('edit-node-icon-value').value = '';
  document.getElementById('edit-node-icon-emoji').value = '';
  document.getElementById('edit-node-icon-file').value = '';
  renderEditProfileIconPreview();
}

async function uploadEditProfileIcon(event) {
  const input = event?.target;
  const file = input?.files?.[0];
  if (!file) return;
  if (file.size > 20 * 1024 * 1024) {
    showToast(t('edit_profile_icon_image_too_large'));
    input.value = '';
    return;
  }

  profileIconUploadInProgress = true;
  const objectUrl = URL.createObjectURL(file);
  const image = new Image();
  image.onload = async () => {
    try {
      if (!image.width || !image.height || image.width * image.height > 100000000) {
        throw new Error('image dimensions exceed limit');
      }
      const probe = document.createElement('canvas');
      probe.width = 32;
      probe.height = 32;
      const probeContext = probe.getContext('2d', { willReadFrequently: true });
      if (!probeContext) throw new Error('canvas unavailable');
      probeContext.drawImage(image, 0, 0, 32, 32);
      const probePixels = probeContext.getImageData(0, 0, 32, 32).data;
      let hasTransparency = false;
      for (let alpha = 3; alpha < probePixels.length; alpha += 4) {
        if (probePixels[alpha] < 255) { hasTransparency = true; break; }
      }

      let dataUrl = '';
      const maxDataUrlLength = 'data:image/webp;base64,'.length + Math.ceil(16 * 1024 / 3) * 4;
      for (const dimension of [96, 88, 80, 72, 64, 56, 48, 40, 32]) {
        const canvas = document.createElement('canvas');
        canvas.width = dimension;
        canvas.height = dimension;
        const ctx = canvas.getContext('2d');
        if (!ctx) throw new Error('canvas unavailable');
        if (hasTransparency) {
          // Preserve the transparent artwork canvas and its circular-avatar inset.
          const scale = dimension * 0.70 / Math.max(image.width, image.height);
          const width = image.width * scale;
          const height = image.height * scale;
          ctx.drawImage(image, (dimension - width) / 2, (dimension - height) / 2, width, height);
        } else {
          const side = Math.min(image.width, image.height);
          const left = Math.floor((image.width - side) / 2);
          const top = Math.floor((image.height - side) / 2);
          ctx.drawImage(image, left, top, side, side, 0, 0, dimension, dimension);
        }
        for (const quality of [0.90, 0.84, 0.78, 0.72, 0.66, 0.60, 0.54, 0.48, 0.42, 0.36, 0.30, 0.24]) {
          const candidate = canvas.toDataURL('image/webp', quality);
          if (!candidate.startsWith('data:image/webp;base64,')) {
            throw new Error('WebP encoding is not supported by this browser');
          }
          if (candidate.length <= maxDataUrlLength) { dataUrl = candidate; break; }
        }
        if (dataUrl) break;
      }
      if (!dataUrl) throw new Error('compressed image exceeds 16 KiB');

      showToast(t('edit_profile_icon_uploading'));
      const response = await fetch('/api/profile-icons/upload?token=' + encodeURIComponent(token), {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({data: dataUrl})
      });
      const result = await response.json();
      if (!response.ok || !result.digest) throw new Error(result.error || 'upload failed');

      document.getElementById('edit-node-icon-type').value = 'image';
      document.getElementById('edit-node-icon-value').value = result.digest;
      document.getElementById('edit-node-icon-emoji').value = '';
      renderEditProfileIconPreview();
    } catch (error) {
      showToast(t('edit_profile_icon_upload_failed') + ': ' + (error.message || ''));
    } finally {
      profileIconUploadInProgress = false;
      URL.revokeObjectURL(objectUrl);
      if (input) input.value = '';
    }
  };
  image.onerror = () => {
    profileIconUploadInProgress = false;
    URL.revokeObjectURL(objectUrl);
    input.value = '';
    showToast(t('edit_profile_icon_image_too_large'));
  };
  image.src = objectUrl;
}

async function submitEditProfile() {
  // 凭据框的语义是「空 = 未修改」（见 SECRET_INPUT_IDS 上方的注释）。提交前先把哨兵还原回
  // 框里，下游那 9 处 `document.getElementById(...).value` 一字不用改；无论保存成功、
  // 还是实时校验失败提前 return，退出时都恢复成「空框 + hint」的显示形态。
  revealSecretSentinels();
  try {
    await submitEditProfileImpl();
  } finally {
    hideSecretSentinels();
  }
}

async function submitEditProfileImpl() {
  if (profileBackgroundUploadInProgress) {
    showToast(t('edit_profile_background_uploading'));
    return;
  }
  if (profileIconUploadInProgress) {
    showToast(t('edit_profile_icon_uploading'));
    return;
  }
  const id = document.getElementById('edit-profile-id').value;
  const name = document.getElementById('edit-node-name').value.trim();
  const sshAddr = document.getElementById('edit-node-ssh-addr').value.trim();
  const note = document.getElementById('edit-node-note').value.trim();
  const favorite = document.getElementById('edit-node-favorite').checked;
  const iconType = document.getElementById('edit-node-icon-type').value || 'default';
  const iconValue = document.getElementById('edit-node-icon-value').value || '';
  const backgroundType = document.getElementById('edit-node-background-type').value || 'default';
  const backgroundColor = document.getElementById('edit-node-background-color').value || '#263449';
  const backgroundColorEnd = document.getElementById('edit-node-background-color-end').value || '#111827';
  const backgroundGradientAngle = Math.max(0, Math.min(360, Number(document.getElementById('edit-node-background-angle').value) || 135));
  const backgroundImageHash = document.getElementById('edit-node-background-image-hash').value || '';
  if (['solid', 'gradient'].includes(backgroundType) &&
      (!/^#[0-9a-fA-F]{6}$/.test(backgroundColor) ||
       (backgroundType === 'gradient' && !/^#[0-9a-fA-F]{6}$/.test(backgroundColorEnd)))) {
    showToast(t('edit_profile_background_upload_failed'));
    return;
  }
  if (backgroundType === 'image' && !/^[0-9a-f]{64}$/.test(backgroundImageHash)) {
    showToast(t('edit_profile_background_upload_failed'));
    return;
  }
  if (iconType === 'emoji' && (!iconValue || [...iconValue].length > 16 || /[\u0000-\u001f\u007f]/.test(iconValue))) {
    showToast(t('edit_profile_icon_invalid_emoji'));
    return;
  }
  if (iconType === 'image' && !/^[0-9a-f]{64}$/.test(iconValue)) {
    showToast(t('edit_profile_icon_upload_failed'));
    return;
  }
  const authType = document.getElementById('edit-node-auth-type').value;
  const user = document.getElementById('edit-node-user').value.trim();
  const pass = document.getElementById('edit-node-pass').value;
  const keyPass = document.getElementById('edit-node-key-pass').value;
  const privateKey = document.getElementById('edit-node-private-key').value;

  const tunnelType = document.getElementById('edit-node-tunnel-type').value;
  const spec = tunnelFieldSpec(tunnelType);
  let proxyAddr = document.getElementById('edit-node-proxy-addr').value.trim();
  const customHost = document.getElementById('edit-node-custom-host').value.trim();
  const serverName = document.getElementById('edit-node-server-name').value.trim();
  const customPath = document.getElementById('edit-node-custom-path').value.trim();
  // MASQUE has a built-in SDK path: an empty value keeps that default, while a
  // non-empty value explicitly overrides it. Other path-based tunnels always
  // consume customPath directly and have no enable/disable switch.
  const enableCustomPath = tunnelType === 'masque' ? customPath.length > 0 : undefined;
  const tunnelTlsEnabled = document.getElementById('edit-node-tls').checked;
  // ALPN 仅 xhttp 消费（docs §5）；其他类型恒清空
  const alpn = spec.alpn ? document.getElementById('edit-node-alpn').value : '';
  const httpPayload = document.getElementById('edit-node-http-payload').value.trim();
  const disableStatusCheck = document.getElementById('edit-node-disable-status-check').checked;

  const verifyFingerprint = document.getElementById('edit-node-verify-ssh-fp').checked;
  const serverFingerprint = document.getElementById('edit-node-ssh-fingerprint').value.trim();
  const verifyCertFingerprint = document.getElementById('edit-node-verify-cert').checked;
  const serverCertFingerprint = document.getElementById('edit-node-cert-fingerprint').value.trim();

  // ⚠️ 提交 payload 里凭据一律**不 trim**（与后端 `?: existing` 的"空串=显式清空"语义配套）：
  // 首尾空白是密码/PSK 语义的一部分，trim 会把"只输入空格"变成空串 ⇒ 后端当成"清空"写入，
  // 用户以为改了值、实际把凭据删了却看不出原因。校验侧（lvVal / readEditorSnapshot）仍照常
  // trim —— 那是刻意的"空白=未填"守卫，两条路径分工不同，见 SECRET_BASE_PH 下方的显示规则注释。
  const proxyAuthRequired = document.getElementById('edit-node-proxy-auth').checked;
  const proxyAuthToken = document.getElementById('edit-node-auth-token').value;
  const proxyAuthUser = document.getElementById('edit-node-auth-user').value.trim();
  const proxyAuthPass = document.getElementById('edit-node-auth-pass').value;

  // ── 统一校验（与实时校验同源：computeFieldVerdict）──
  // 全量强制渲染每个字段的红字，聚焦并阻断首个错误；告警（warn 级）收集后在保存成功后提示。
  if (spec.proxyAddr === 'bare') proxyAddr = proxyAddr.replace(/:\d+$/, ''); // ICMP 无端口：剥掉误输的 :port
  const verdict = lvPaintAll(null, true);
  // 告警：可见字段已用 field-warn 实时呈现，无需重复；仅对无法在字段上呈现的告警（如
  // 关闭证书固定时的 CERT_FINGERPRINT，其输入框隐藏）在保存成功后以 toast 兜底。
  const warnMsgs = Object.entries(verdict.warnings)
      .filter(([k]) => !lvIsVisible(document.getElementById(LV_KEY_TO_ID[k])))
      .map(([, v]) => v);
  const firstErr = Object.keys(LV_KEY_TO_ID).find(k => verdict.errors[k]);
  if (firstErr) {
    const fel = document.getElementById(LV_KEY_TO_ID[firstErr]);
    if (fel) { fel.focus(); fel.scrollIntoView({ behavior: 'smooth', block: 'center' }); }
    showToast(t(verdict.errors[firstErr]));
    return;
  }

  const dnsTunnelServers = document.getElementById('edit-node-dns-servers').value.trim();
  const dnsTunnelDomain = document.getElementById('edit-node-dns-domain').value.trim();
  const dnsTunnelType = document.getElementById('edit-node-dns-type').value;
  const dnsTunnelEDNS0 = document.getElementById('edit-node-dns-edns0').checked;

  const kcpPassword = document.getElementById('edit-node-kcp-pass').value;
  const kcpCrypt = document.getElementById('edit-node-kcp-crypt').value;
  const kcpDataShards = parseInt(document.getElementById('edit-node-kcp-data-shards').value) || 10;
  const kcpParityShards = parseInt(document.getElementById('edit-node-kcp-parity-shards').value) || 3;
  const kcpMode = document.getElementById('edit-node-kcp-mode').value;
  const kcpSndWnd = Math.max(0, parseInt(document.getElementById('edit-node-kcp-sndwnd').value) || 0);
  const kcpRcvWnd = Math.max(0, parseInt(document.getElementById('edit-node-kcp-rcvwnd').value) || 0);
  const kcpMtu = Math.max(0, parseInt(document.getElementById('edit-node-kcp-mtu').value) || 0);
  const kcpNoComp = document.getElementById('edit-node-kcp-nocomp').value === '1';
  const kcpSmuxVer = Math.max(0, parseInt(document.getElementById('edit-node-kcp-smuxver').value) || 0);
  const kcpKeepAlive = Math.max(0, parseInt(document.getElementById('edit-node-kcp-keepalive').value) || 0);

  const udpCustomPsk = document.getElementById('edit-node-udp-custom-psk').value;
  const udpCustomMagic = document.getElementById('edit-node-udp-custom-magic').value.trim();
  const udpCustomPaths = Math.max(0, parseInt(document.getElementById('edit-node-udp-custom-paths').value) || 0);
  const udpCustomSockets = Math.max(0, parseInt(document.getElementById('edit-node-udp-custom-sockets').value) || 0);
  const udpCustomSendWindow = Math.max(0, parseInt(document.getElementById('edit-node-udp-custom-send-window').value) || 0);
  const udpCustomMaxPkt = Math.max(0, parseInt(document.getElementById('edit-node-udp-custom-max-pkt').value) || 0);
  const udpCustomMtuProbe = document.getElementById('edit-node-udp-custom-mtu-probe').value;

  // ICMP Custom（此前 payload 引用了未声明变量 → 所有 webui 保存 ReferenceError）
  const icmpCustomPsk = document.getElementById('edit-node-icmp-psk').value;
  const icmpCustomMagicRaw = document.getElementById('edit-node-icmp-magic').value.trim();
  const icmpCustomMagic = icmpCustomMagicRaw;
  // icmpCustomFamily removed in myssh 152c556
  const icmpCustomMtuMode = document.getElementById('edit-node-icmp-mtu').value;
  const icmpCustomMaxPayload = Math.max(0, parseInt(document.getElementById('edit-node-icmp-max-payload').value) || 0);
  const icmpCustomPaceMS = Math.max(0, parseInt(document.getElementById('edit-node-icmp-pace').value) || 0);
  const icmpCustomIdRange = document.getElementById('edit-node-icmp-id-range').value.trim();

  const dnsTunnelPsk = document.getElementById('edit-node-dns-psk').value;
  const dnsTunnelMarker = document.getElementById('edit-node-dns-marker').value.trim();

  const noisePublicKey = document.getElementById('edit-node-noise-public-key').value.trim();
  const dnsTunnelPublicKey = tunnelType === 'dns_custom' ? noisePublicKey : undefined;
  const udpCustomPublicKey = tunnelType === 'udp_custom' ? noisePublicKey : undefined;
  const icmpCustomPublicKey = tunnelType === 'icmp_custom' ? noisePublicKey : undefined;
  const xhttpChunkRaw = document.getElementById('edit-node-xhttp-chunk-size').value.trim();
  const xhttpStreamMode = document.getElementById('edit-node-xhttp-stream-mode').value;
  const bindInterface = document.getElementById('edit-node-bind-interface').value.trim();
  const outboundNetworkEl = document.getElementById('edit-node-outbound-network');
  const outboundNetworkMode = outboundNetworkEl ? (outboundNetworkEl.value || 'auto') : 'auto';
  const heartbeatRaw = document.getElementById('edit-node-heartbeat-interval').value.trim();
  const xhttpChunkSizeKB = xhttpChunkRaw === '' ? 0 : Number(xhttpChunkRaw);
  // myssh 24195a2：空串/0 = SDK 默认；负数在 computeFieldVerdict 已被拦下，这里再夹一次保底
  const xhttpPadding = document.getElementById('edit-node-xhttp-padding').value.trim();
  const xhttpWindowRaw = document.getElementById('edit-node-xhttp-window-size-mb').value.trim();
  const xhttpConnsRaw = document.getElementById('edit-node-xhttp-max-conns').value.trim();
  const xhttpPollReqsRaw = document.getElementById('edit-node-xhttp-max-concurrent-poll-requests').value.trim();
  const ecmpRaceRaw = document.getElementById('edit-node-ecmp-race-count').value.trim();
  const xhttpWindowSizeMB = xhttpWindowRaw === '' ? 0 : (Math.max(0, Number(xhttpWindowRaw)) || 0);
  const xhttpMaxConns = xhttpConnsRaw === '' ? 0 : (Math.max(0, Number(xhttpConnsRaw)) || 0);
  const xhttpMaxConcurrentPollRequests = xhttpPollReqsRaw === '' ? 0 : (Math.max(0, Number(xhttpPollReqsRaw)) || 0);
  const ecmpRaceCount = ecmpRaceRaw === '' ? 0 : (Math.max(0, Number(ecmpRaceRaw)) || 0);
  const heartbeatIntervalMs = heartbeatRaw === '' ? 0 : Number(heartbeatRaw);
  const paddingMinBytes = parseInt(document.getElementById('edit-node-padding-min-bytes').value) || 0;
  const masqueAlpn = document.getElementById('edit-node-masque-alpn').value.trim();

  const dnsOverride = document.getElementById('edit-node-dns-override').checked;
  const remoteDns = document.getElementById('edit-node-remote-dns').value.trim();
  const localDns = document.getElementById('edit-node-local-dns').value.trim();
  const udpgwVersion = document.getElementById('edit-node-udpgw-version').value;
  const udpgwAddr = document.getElementById('edit-node-udpgw-addr').value.trim();
  const geositeDirect = document.getElementById('edit-node-geosite-direct').value.trim();
  const geoipDirect = document.getElementById('edit-node-geoip-direct').value.trim();

  const canEditAppFilter = !!appInventoryConsent?.accepted && appInventoryLoaded;
  const originalProfile = allProfiles.find(profile => profile.id === id);
  const appFilterOverride = canEditAppFilter
    ? document.getElementById('edit-node-app-override').checked
    : !!originalProfile?.appFilterOverride;
  const filterMode = canEditAppFilter
    ? (document.getElementById('mode-node-allow').checked ? 1 : 0)
    : (originalProfile?.filterMode ?? 0);
  const filterApps = canEditAppFilter
    ? allNodeApps.filter(a => a.isSelected).map(a => a.packageName).join(',')
    : (originalProfile?.filterApps || '');
  const backgroundFocusX = Math.max(0, Math.min(100, Number(document.getElementById('edit-node-background-focus-x').value))) / 100;
  const backgroundFocusY = Math.max(0, Math.min(100, Number(document.getElementById('edit-node-background-focus-y').value))) / 100;

  const payload = {
    id, name, sshAddr, note, favorite, iconType, iconValue, backgroundType, backgroundColor, backgroundColorEnd, backgroundGradientAngle,
    backgroundImageHash: backgroundType === 'image' ? backgroundImageHash : '',
    backgroundFocusX, backgroundFocusY,
    authType, user, pass, keyPass, privateKey,
    tunnelType, tunnelTlsEnabled, proxyAddr, customHost, serverName, customPath, enableCustomPath, alpn, httpPayload, disableStatusCheck,
    verifyFingerprint, serverFingerprint,
    verifyCertFingerprint, serverCertFingerprint,
    proxyAuthRequired, proxyAuthToken, proxyAuthUser, proxyAuthPass,
    dnsTunnelServers, dnsTunnelDomain, dnsTunnelType, dnsTunnelPublicKey, dnsTunnelEDNS0,
    dnsTunnelPsk, dnsTunnelMarker,
    kcpPassword, kcpCrypt, kcpMode, kcpDataShards, kcpParityShards, kcpSndWnd, kcpRcvWnd, kcpMtu, kcpNoComp, kcpSmuxVer, kcpKeepAlive,
    udpCustomPsk, udpCustomMagic, udpCustomPublicKey, udpCustomPaths, udpCustomSockets, udpCustomSendWindow, udpCustomMaxPkt, udpCustomMtuProbe,
    icmpCustomPsk, icmpCustomMagic, icmpCustomPublicKey, icmpCustomMtuMode,
    icmpCustomMaxPayload, icmpCustomPaceMS, icmpCustomIdRange,
    xhttpChunkSizeKB, xhttpStreamMode, xhttpPadding, xhttpWindowSizeMB, xhttpMaxConns, xhttpMaxConcurrentPollRequests,
    bindInterface, outboundNetworkMode, ecmpRaceCount, heartbeatIntervalMs, paddingMinBytes, masqueAlpn,
    dnsOverride, remoteDns, localDns, udpgwVersion, udpgwAddr, geositeDirect, geoipDirect,
    appFilterOverride, filterMode, filterApps
  };

  try {
    const res = await fetch('/api/profiles/update?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify(payload)
    });
    if (res.ok) {
      showToast(t('toast_profile_updated', {name: name || 'Node'}));
      if (warnMsgs.length) setTimeout(() => showToast(t(warnMsgs[0])), 900);
      closeEditModal();
      loadProfiles();
      fetchStatus();
    } else {
      showToast(t('toast_profile_update_failed'));
    }
  } catch (_) {
    showToast(t('toast_profile_update_failed'));
  }
}

let loadedFilePayload = '';

// ── 导入 Modal 逻辑 (支持文件直接选择与拖放) ──
function openAddModal() {
  loadedFilePayload = '';
  document.getElementById('add-modal').classList.add('active');
  document.getElementById('profile-json-input').value = '';
  document.getElementById('input-import-pin').value = '';
  const badge = document.getElementById('pin-detected-badge');
  if (badge) {
    badge.style.display = 'none';
    badge.style.color = 'var(--primary)';
    badge.textContent = t('pin_detected_badge');
  }
  const dropTitle = document.getElementById('t-file-drop-title');
  if (dropTitle) dropTitle.textContent = t('file_drop_title');
  const fileInput = document.getElementById('file-import-input');
  if (fileInput) fileInput.value = '';
}
function closeAddModal() {
  document.getElementById('add-modal').classList.remove('active');
  loadedFilePayload = '';
  const fileInput = document.getElementById('file-import-input');
  if (fileInput) fileInput.value = '';
}

function onFileDragOver(e) {
  e.preventDefault();
  e.stopPropagation();
  if (e.dataTransfer) e.dataTransfer.dropEffect = 'copy';
  document.getElementById('file-drop-zone')?.classList.add('dragover');
}

function onFileDragLeave(e) {
  e.preventDefault();
  e.stopPropagation();
  document.getElementById('file-drop-zone')?.classList.remove('dragover');
}

function onFileDrop(e) {
  e.preventDefault();
  e.stopPropagation();
  document.getElementById('file-drop-zone')?.classList.remove('dragover');
  const files = e.dataTransfer?.files;
  if (files && files.length > 0) {
    readFileContent(files[0]);
  }
}

function handleFileSelect(input) {
  const files = input.files;
  if (files && files.length > 0) {
    readFileContent(files[0], input);
  }
}

function readFileContent(file, inputElement) {
  if (!file) return;
  const reader = new FileReader();
  reader.onload = function(e) {
    let content = (e.target && e.target.result) ? e.target.result : '';
    if (content.charCodeAt(0) === 0xFEFF) {
      content = content.slice(1);
    }
    loadedFilePayload = content;
    const textarea = document.getElementById('profile-json-input');
    if (textarea) textarea.value = content;

    const dropTitle = document.getElementById('t-file-drop-title');
    if (dropTitle) {
      dropTitle.innerHTML = `✓ <b>${escapeHtml(file.name)}</b> (${formatBytes(file.size)})`;
    }

    checkPayloadEncryption();
    showToast(t('file_loaded_toast', {name: file.name}));
    if (inputElement) inputElement.value = '';
  };
  reader.onerror = function() {
    showToast(t('toast_read_file_failed'));
    if (inputElement) inputElement.value = '';
  };
  reader.readAsText(file, 'UTF-8');
}

function checkPayloadEncryption() {
  const text = (document.getElementById('profile-json-input')?.value || loadedFilePayload || '').trim();
  const badge = document.getElementById('pin-detected-badge');
  const pinInput = document.getElementById('input-import-pin');
  if (!badge) return;

  if (!text) {
    badge.style.display = 'none';
    return;
  }

  try {
    const clean = text.replace(/^stun:\/\//i, '').replace(/[\r\n\s]/g, '');
    const decoded = atob(clean);
    const json = JSON.parse(decoded);
    if (json.v && json.s && json.i && json.c) {
      badge.style.display = 'inline';
      badge.style.color = 'var(--primary)';
      badge.textContent = t('badge_encrypted_detected');
      if (pinInput && !pinInput.value) {
        pinInput.focus();
      }
      return;
    }
  } catch (_) {}

  try {
    const parsed = JSON.parse(text);
    const count = Array.isArray(parsed) ? parsed.length : (parsed.profiles && Array.isArray(parsed.profiles)) ? parsed.profiles.length : 1;
    badge.style.display = 'inline';
    badge.style.color = '#4caf50';
    badge.textContent = t('badge_plain_detected', {count});
    return;
  } catch (_) {}

  badge.style.display = 'none';
}

async function submitImportProfile() {
  const text = (document.getElementById('profile-json-input')?.value || loadedFilePayload || '').trim();
  if (!text) return showToast(t('import_empty_error'));
  const pin = document.getElementById('input-import-pin').value.trim();

  const btn = document.getElementById('t-btn-import-now');
  const originalText = btn ? btn.textContent : '';
  if (btn) {
    btn.disabled = true;
    btn.textContent = '...';
  }

  try {
    const res = await fetch('/api/profiles/import?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({content: text, pin: pin})
    });
    
    let data = {};
    try {
      data = await res.json();
    } catch (_) {}

    if (res.ok && data.status === 'success') {
      showToast(t('import_success', {count: data.importedCount || 1}));
      closeAddModal();
      loadProfiles();
      fetchStatus();
    } else {
      const errKey = data.error ? ('err_' + data.error) : '';
      const localizedErr = (errKey && I18N[currentLang] && I18N[currentLang][errKey]) ? t(errKey) : '';
      showToast(localizedErr || data.message || t('import_failed'));
    }
  } catch (e) {
    showToast(t('import_failed'));
  } finally {
    if (btn) {
      btn.disabled = false;
      btn.textContent = originalText;
    }
  }
}

// ── 导出 Modal 逻辑 ──
function openExportModal() {
  document.getElementById('export-modal').classList.add('active');
  generateRandomExportPin();
  document.getElementById('export-result-group').style.display = 'none';
  document.getElementById('t-btn-export-copy').style.display = 'none';
  document.getElementById('t-btn-export-exec').style.display = 'inline-flex';
}
function closeExportModal() {
  document.getElementById('export-modal').classList.remove('active');
}

function generateRandomExportPin() {
  const pin = String(Math.floor(100000 + Math.random() * 900000));
  document.getElementById('input-export-pin').value = pin;
}

async function submitExportProfiles() {
  const pin = document.getElementById('input-export-pin').value.trim();
  if (!pin) return showToast(t('toast_enter_pin'));

  try {
    const res = await fetch('/api/profiles/export?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({pin: pin})
    });
    const data = await res.json();
    if (res.ok && data.status === 'success') {
      document.getElementById('export-payload-output').value = data.payload;
      document.getElementById('export-result-group').style.display = 'flex';
      document.getElementById('t-btn-export-exec').style.display = 'none';
      document.getElementById('t-btn-export-copy').style.display = 'inline-flex';
      showToast(t('export_success', {pin: data.pin}));
    } else {
      showToast(data.error || t('toast_export_failed'));
    }
  } catch (_) {
    showToast(t('toast_export_failed'));
  }
}

function copyExportPayload() {
  const text = document.getElementById('export-payload-output').value;
  copyToClipboard(text);
  showToast(t('export_copied'));
}

// ── 设置页签数据缓存 ──
// 打开「系统设置」要拉 /api/settings，还要拉 /api/apps（后端需枚举全部已安装应用，前端再为每个应用各发一次图标请求）。
// 原实现每次切回该页签都重来一遍，卡片要等数据齐才可用，是明显的卡顿点。这里做三层改进：
//   ① 启动后在空闲时段预取 → 首次打开即命中缓存；
//   ② 打开时先用内存缓存即时渲染，再按 TTL 决定是否后台静默重取；
//   ③ 用户尚未保存的勾选改动不会被后台重取覆盖。
const SETTINGS_TTL_MS = 5 * 60 * 1000;
const APPS_TTL_MS = 5 * 60 * 1000;

const settingsCache = { data: null, at: 0, inflight: null };
const appsCache = { data: null, at: 0, inflight: null };
let appsDirty = false;            // 应用勾选存在未保存改动
let appsRenderedSig = null;       // 当前已渲染列表的指纹，用于跳过无意义重绘
let settingsPrefetched = false;
let settingsApplied = false;      // /api/settings 已回填过设置表单（区别于 appsDirty 的「未保存改动」）

// 带缓存与并发去重的 GET（同一资源同时只允许一个请求在飞）。
// force=true 时附加 refresh=1，让后端丢掉自己的清单缓存一起重建。
async function fetchCached(cache, path, ttlMs, force) {
  if (!force && cache.data != null && (Date.now() - cache.at) < ttlMs) return cache.data;
  if (cache.inflight) return cache.inflight;
  const inventoryGeneration = cache === appsCache ? appInventoryRequestGeneration : null;
  cache.inflight = (async () => {
    try {
      const res = await fetch(path + '?token=' + token + (force ? '&refresh=1' : ''));
      if (!res.ok) {
        if (res.status === 403) {
          const error = await res.clone().json().catch(() => null);
          if (error?.error === 'app_inventory_consent_required') {
            cache.data = null;
            cache.at = 0;
            if (cache === appsCache) {
              allApps = [];
              appsRenderedSig = null;
            }
            return null;
          }
        }
        return cache.data;
      }
      const data = await res.json();
      if (cache === appsCache && inventoryGeneration !== appInventoryRequestGeneration) return null;
      if (data != null) { cache.data = data; cache.at = Date.now(); }
      return cache.data;
    } catch (_) {
      return cache.data;          // 失败退回旧数据，别把页面搞空
    } finally {
      cache.inflight = null;
    }
  })();
  return cache.inflight;
}

function appsSignature(apps) {
  return apps.map(a => a.packageName + (a.isSelected ? '1' : '0')).join(',');
}

// 有未保存改动时，把本地勾选状态叠加回服务端数据上，避免刷新/切页丢用户操作
function mergeLocalSelections(apps) {
  if (!appsDirty) return apps;
  const sel = new Map(allApps.map(a => [a.packageName, a.isSelected]));
  return apps.map(a => sel.has(a.packageName) ? Object.assign({}, a, { isSelected: sel.get(a.packageName) }) : a);
}

function applyApps(apps) {
  allApps = apps;
  appsRenderedSig = appsSignature(apps);
  // 尊重用户当前的搜索词，重取数据后不要把筛选结果刷掉
  const search = document.getElementById('app-search');
  if (search && search.value.trim()) filterAppList(); else renderApps(allApps);
}

async function loadApps(force) {
  const generation = appInventoryRequestGeneration;
  const consent = await loadAppInventoryConsent();
  if (generation !== appInventoryRequestGeneration) return;
  appInventoryConsent = consent;
  if (!consent || !consent.accepted) {
    appInventoryRequestGeneration++;
    appsCache.inflight = null;
    appInventoryLoaded = false;
    appsDirty = false;
    appsCache.data = null;
    appsCache.at = 0;
    allApps = [];
    appsRenderedSig = null;
    renderAppInventoryConsent(false, !consent);
    return;
  }
  renderAppInventoryConsent(true);
  const cached = appsCache.data;
  if (!cached) {
    const list = document.getElementById('app-list-container');
    if (list) list.innerHTML = '<div class="app-access-empty">正在读取应用清单…</div>';
  }
  if (cached) {
    appInventoryLoaded = true;
    applyApps(mergeLocalSelections(cached));
  }
  if (!force && cached && (Date.now() - appsCache.at) < APPS_TTL_MS) {
    updateAppFilterStatus();
    return;
  }
  const fetched = await fetchCached(appsCache, '/api/apps', APPS_TTL_MS, force);
  if (generation !== appInventoryRequestGeneration) return;
  if (!fetched) {
    const latestConsent = await loadAppInventoryConsent();
    if (generation !== appInventoryRequestGeneration) return;
    appInventoryConsent = latestConsent;
    appInventoryLoaded = false;
    if (latestConsent?.accepted) {
      renderAppInventoryConsent(true);
      const list = document.getElementById('app-list-container');
      if (list) list.innerHTML = '<div class="app-access-empty">应用清单加载失败，请点击“刷新”重试。</div>';
    } else {
      appInventoryRequestGeneration++;
      appsCache.inflight = null;
      appsDirty = false;
      allApps = [];
      renderAppInventoryConsent(false);
    }
    return;
  }
  const data = mergeLocalSelections(fetched);
  appInventoryLoaded = true;
  if (!force && cached && appsSignature(data) === appsRenderedSig) {
    updateAppFilterStatus();
    return;
  }
  applyApps(data);
  updateAppFilterStatus();
}

function renderApps(apps) {
  const container = document.getElementById('app-list-container');
  if (!container) return;
  if (!apps.length) {
    container.innerHTML = '<div style="color:var(--text-muted);font-size:0.85rem;padding:12px">' + escapeHtml(t('no_apps')) + '</div>';
    updateAppFilterStatus();
    return;
  }
  container.innerHTML = apps.map(a => {
    const pkg = escapeHtml(a.packageName);
    const versionStr = a.versionName ? 'v' + escapeHtml(a.versionName) : '';
    const subText = [pkg, versionStr].filter(Boolean).join(' • ');
    return `
    <div class="app-item ${a.isSelected ? 'selected' : ''}" data-package="${pkg}" onclick="toggleAppSelection(this.dataset.package)">
      <img class="app-icon" src="/api/app-icon?pkg=${encodeURIComponent(a.packageName)}&token=${encodeURIComponent(token)}&v=${appIconCacheBuster}" loading="lazy" alt="" onerror="this.style.opacity='0.2'" />
      <div class="app-info">
        <div class="app-header">
          <span class="app-name">${escapeHtml(a.appName)}</span>
          ${a.isSystem ? '<span class="app-badge-sys">SYSTEM</span>' : ''}
        </div>
        <span class="app-sub">${subText}</span>
      </div>
      <input type="checkbox" aria-label="${escapeHtml(a.appName)}" ${a.isSelected ? 'checked' : ''} onclick="event.stopPropagation(); toggleAppSelection(this.closest('.app-item').dataset.package)">
    </div>
  `}).join('');
  updateAppFilterStatus();
}

// 应用清单强制重取（跳过 TTL，并让后端一起失效自己的清单缓存）
async function refreshApps() {
  if (appFilterSaving) return;
  const button = document.getElementById('t-btn-apps-refresh');
  if (button) button.disabled = true;
  try {
    await loadApps(true);
  } finally {
    if (button) button.disabled = !appInventoryConsent?.accepted;
  }
}

function toggleAppSelection(pkg) {
  if (appFilterSaving || !appInventoryConsent?.accepted || !appInventoryLoaded) return;
  const item = allApps.find(a => a.packageName === pkg);
  if (item) {
    item.isSelected = !item.isSelected;
    appsDirty = true;
    filterAppList();
  }
}

function filterAppList() {
  const q = document.getElementById('app-search').value.toLowerCase();
  const filtered = allApps.filter(a => a.appName.toLowerCase().includes(q) || a.packageName.toLowerCase().includes(q));
  renderApps(filtered);
}

function toggleSelectAllApps() {
  if (appFilterSaving || !appInventoryConsent?.accepted || !appInventoryLoaded) return;
  const anyUnselected = allApps.some(a => !a.isSelected);
  allApps.forEach(a => a.isSelected = anyUnselected);
  appsDirty = true;
  filterAppList();
}

let appInventoryConsent = null;
let appInventoryLoaded = false;
let appInventoryRequestGeneration = 0;
let appFilterSaving = false;

async function loadAppInventoryConsent() {
  try {
    const res = await fetch('/api/apps/consent?token=' + encodeURIComponent(token), { cache: 'no-store' });
    if (!res.ok) return null;
    return await res.json();
  } catch (_) {
    return null;
  }
}

function renderAppInventoryConsent(accepted, unavailable) {
  const panel = document.getElementById('app-inventory-consent');
  const acceptedBar = document.getElementById('app-inventory-accepted');
  const list = document.getElementById('app-list-container');
  if (panel) panel.hidden = !!accepted;
  if (acceptedBar) acceptedBar.hidden = !accepted;
  if (list && !accepted) {
    list.innerHTML = '<div class="app-access-empty">' +
      (unavailable ? '无法读取授权状态，请检查 WebUI 连接和访问令牌后重试。' : '应用清单尚未启用。请先阅读上方说明并明确选择是否同意。') +
      '</div>';
  }
  const save = document.getElementById('t-btn-save-filter');
  const refresh = document.getElementById('t-btn-apps-refresh');
  const selectAll = document.getElementById('t-btn-select-all');
  const modes = [document.getElementById('mode-disallow'), document.getElementById('mode-allow')];
  if (refresh) refresh.disabled = !accepted || appFilterSaving;
  if (selectAll) selectAll.disabled = !accepted || !appInventoryLoaded || appFilterSaving;
  modes.forEach(el => { if (el) el.disabled = !accepted || !appInventoryLoaded || appFilterSaving; });
  updateAppFilterStatus();
}

async function acceptAppInventoryConsent() {
  const button = document.getElementById('app-inventory-accept');
  if (button) button.disabled = true;
  try {
    const res = await fetch('/api/apps/consent?token=' + encodeURIComponent(token), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      cache: 'no-store',
      body: JSON.stringify({ action: 'accept' })
    });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    appInventoryConsent = await res.json();
    appIconCacheBuster++;
    appsCache.data = null;
    appsCache.at = 0;
    await loadApps(true);
  } catch (_) {
    showToast('授权保存失败，请检查 WebUI 连接后重试。');
    if (button) button.disabled = false;
  }
}

function declineAppInventoryConsent() {
  appInventoryRequestGeneration++;
  appsCache.inflight = null;
  appInventoryLoaded = false;
  appsDirty = false;
  allApps = [];
  appsCache.data = null;
  appsCache.at = 0;
  renderAppInventoryConsent(false, false);
  const list = document.getElementById('app-list-container');
  if (list) list.innerHTML = '<div class="app-access-empty">你选择暂不同意。应用清单保持隐藏；稍后仍可重新同意。</div>';
}

async function revokeAppInventoryConsent() {
  if (!confirm('撤回后，原生 App、WebUI 和 MCP 都将无法读取应用清单，直到重新同意。确定撤回吗？')) return;
  try {
    const res = await fetch('/api/apps/consent?token=' + encodeURIComponent(token), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      cache: 'no-store',
      body: JSON.stringify({ action: 'revoke' })
    });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    appInventoryConsent = await res.json();
    appInventoryRequestGeneration++;
    appIconCacheBuster++;
    appsCache.inflight = null;
    appsCache.data = null;
    appsCache.at = 0;
    appsDirty = false;
    appInventoryLoaded = false;
    allApps = [];
    appsRenderedSig = null;
    renderAppInventoryConsent(false, false);
    showToast('应用清单访问授权已撤回。');
  } catch (_) {
    showToast('撤回授权失败，请重试。');
  }
}

function markAppFilterDirty() {
  if (appFilterSaving || !appInventoryConsent?.accepted || !appInventoryLoaded) return;
  appsDirty = true;
  updateAppFilterStatus();
}

function updateAppFilterStatus() {
  const status = document.getElementById('app-filter-status');
  const save = document.getElementById('t-btn-save-filter');
  const selected = allApps.filter(a => a.isSelected).length;
  const mode = document.getElementById('mode-allow')?.checked ? 1 : 0;
  if (status) {
    status.textContent = (appsDirty ? '● 有未保存修改 · ' : '✓ 已同步 · ') +
      '已选择 ' + selected + ' / ' + allApps.length + ' 个应用' +
      (mode === 1 ? ' · 白名单' : ' · 黑名单');
    status.classList.toggle('is-dirty', appsDirty);
  }
  if (save) save.disabled = !appInventoryConsent?.accepted || !appInventoryLoaded || appFilterSaving || !appsDirty;
  const refresh = document.getElementById('t-btn-apps-refresh');
  const selectAll = document.getElementById('t-btn-select-all');
  const modes = [document.getElementById('mode-disallow'), document.getElementById('mode-allow')];
  if (refresh) refresh.disabled = !appInventoryConsent?.accepted || appFilterSaving;
  if (selectAll) selectAll.disabled = !appInventoryConsent?.accepted || !appInventoryLoaded || appFilterSaving;
  modes.forEach(el => { if (el) el.disabled = !appInventoryConsent?.accepted || !appInventoryLoaded || appFilterSaving; });
}

async function saveAppFilter() {
  if (!appInventoryConsent?.accepted || !appInventoryLoaded || appFilterSaving) return;
  const mode = document.getElementById('mode-allow').checked ? 1 : 0;
  const selectedPkgs = allApps.filter(a => a.isSelected).map(a => a.packageName).join(',');
  const button = document.getElementById('t-btn-save-filter');
  const originalButtonText = button?.textContent;
  appFilterSaving = true;
  updateAppFilterStatus();
  if (button) button.textContent = '保存中…';
  try {
    const res = await fetch('/api/apps/save?token=' + encodeURIComponent(token), {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({filterMode: mode, filterApps: selectedPkgs})
    });
    if (res.status === 403) {
      const error = await res.json().catch(() => null);
      if (error?.error === 'app_inventory_consent_required') {
        appInventoryRequestGeneration++;
        appsCache.inflight = null;
        appIconCacheBuster++;
        appsCache.data = null;
        appsCache.at = 0;
        appInventoryConsent = Object.assign({}, appInventoryConsent, { accepted: false });
        appInventoryLoaded = false;
        allApps = [];
        renderAppInventoryConsent(false, false);
        return;
      }
    }
    if (!res.ok) throw new Error('HTTP ' + res.status);
    showToast(t('filter_save_success'));
    appsDirty = false;
    appsRenderedSig = appsSignature(allApps);
    if (appsCache.data) appsCache.data = allApps.map(a => Object.assign({}, a));
    fetchStatus();
  } catch (_) {
    showToast(t('filter_save_failed'));
  } finally {
    appFilterSaving = false;
    if (button) button.textContent = originalButtonText;
    updateAppFilterStatus();
  }
}

// ── 全局综合设置 (Settings) 逻辑 ──
// ── WebDAV 云备份 (WebDAV Cloud Backup) ──
// 表单是否已被服务端数据回填过。pass/pin 恒为空框（掩码占位符），url/user 靠回填
// 才有真实值 —— 没回填就提交 = 把空配置覆盖到已保存的配置上，所以保存前先确保加载。
let webdavConfigLoaded = false;

// 三个「可选」分区：[分区 id, 复选框 id]。节点（profiles）恒定勾选、不可取消，
// 不参与读写 —— 它是必需载荷，取消会导致恢复侧直接报"备份里没有必需载荷"。
const WEBDAV_OPTIONAL_SECTIONS = [
  ['settings', 'cb-webdav-section-settings'],
  ['subscription', 'cb-webdav-section-subscription'],
  ['subscription_usage', 'cb-webdav-section-usage']
];

// 按后端回传的分区 id 数组刷新复选框。后端不回这个字段（旧版本服务端）时传入空数组，
// 全勾的 HTML 默认值就会保留 —— 等价于"全量同步"，与后端 activeSections 的回落一致。
function renderWebDavSections(sections) {
  WEBDAV_OPTIONAL_SECTIONS.forEach(([id, elId]) => {
    const cb = document.getElementById(elId);
    if (cb) cb.checked = sections.indexOf(id) >= 0;
  });
}

// 读当前勾选状态，返回要同步的分区 id 数组；空数组是有效的"只同步节点"。
function webdavSectionSelection() {
  return WEBDAV_OPTIONAL_SECTIONS
    .map(([id, elId]) => [id, document.getElementById(elId)])
    .filter(([, cb]) => cb && cb.checked)
    .map(([id]) => id);
}

async function loadWebDav() {
  try {
    const res = await fetch('/api/webdav?token=' + token);
    if (!res.ok) return;
    const d = await res.json();
    document.getElementById('input-webdav-url').value = d.url || '';
    document.getElementById('input-webdav-user').value = d.user || '';
    document.getElementById('input-webdav-pass').value = '';
    document.getElementById('input-webdav-pass').placeholder = d.hasPass ? '••••••••' : '';
    document.getElementById('input-webdav-pin').value = '';
    document.getElementById('input-webdav-pin').placeholder = d.hasPin ? '••••••' : '';
    document.getElementById('input-webdav-auto').value = d.auto ? '1' : '0';
    document.getElementById('input-webdav-interval').value = d.intervalHours || 24;
    // 备份前缀：空串＝未启用，沿用历史目录名
    document.getElementById('input-webdav-prefix').value = d.prefix || '';
    // 同步内容：后端回分区 id 数组（旧版本不回该字段 → 全勾默认值）
    if (Array.isArray(d.sections)) renderWebDavSections(d.sections);
    // 同步模式：后端只回 id（upload/download/both），文案由前端自己映射，不去比本地化标签串
    webdavSyncMode = (d.syncMode === 'download' || d.syncMode === 'both') ? d.syncMode : 'upload';
    const modeSel = document.getElementById('input-webdav-sync-mode');
    if (modeSel) modeSel.value = webdavSyncMode;
    renderWebDavModeTexts();
    // 仅上传看「上次备份」；会拉取的模式看「上次同步」（两者都在后端落库）
    const stamp = webdavSyncMode === 'upload' ? (d.lastBackup || 0) : (d.lastSync || 0);
    const last = document.getElementById('display-webdav-last');
    if (last) last.textContent = stamp > 0 ? new Date(stamp).toLocaleString() : t('never_updated');
    webdavConfigLoaded = true;
  } catch (_) {}
}

async function webdavSaveConfig() {
  // 表单还没被服务端数据回填过（进页签后的首次加载失败/未跑完）就先拉一次，
  // 避免"立即备份/从云恢复"前置保存时把空表单当成用户输入落库。
  if (!webdavConfigLoaded) await loadWebDav();
  const pin = document.getElementById('input-webdav-pin').value.trim();
  // 与 Android 侧对齐：PIN 太短就拦住。输入框标签早就写着"至少 4 位"，这里把它落实
  // （空 PIN 不在此列 —— 那是"配置没填完"，由备份/恢复动作各自的配置校验去报）
  if (pin && pin.length < 4) {
    showToast(t('webdav_pin_too_short'));
    return false;
  }
  try {
    const res = await fetch('/api/webdav/config?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({
        url: document.getElementById('input-webdav-url').value.trim(),
        user: document.getElementById('input-webdav-user').value.trim(),
        pass: document.getElementById('input-webdav-pass').value,
        pin: pin,
        auto: document.getElementById('input-webdav-auto').value === '1',
        intervalHours: parseInt(document.getElementById('input-webdav-interval').value) || 24,
        prefix: document.getElementById('input-webdav-prefix').value.trim(),
        sections: webdavSectionSelection(),
        syncMode: webdavSyncMode
      })
    });
    // 响应体提到分支外：成功分支回填数据，失败分支还要用它取 400 带回的原因
    const d = await res.json().catch(() => ({}));
    if (res.ok) {
      // 后端会回一份"落库后的模式"：若它被规范化（比如非法值落回 upload），前端跟着回填
      if (d.syncMode === 'upload' || d.syncMode === 'download' || d.syncMode === 'both') {
        webdavSyncMode = d.syncMode;
        const modeSel = document.getElementById('input-webdav-sync-mode');
        if (modeSel) modeSel.value = webdavSyncMode;
        renderWebDavModeTexts();
      }
      // 前缀会被后端归一化（丢非法字符、截断长度），拿落库后的值回填显示
      if (typeof d.prefix === 'string') {
        document.getElementById('input-webdav-prefix').value = d.prefix;
      }
      if (Array.isArray(d.sections)) renderWebDavSections(d.sections);
      showToast(t('webdav_saved'));
    } else {
      // 失败要把后端带回的原因带上：只弹"操作失败"用户无从判断，也没法报出
      // 可复现的信息 —— 下面的同步/恢复按钮本来就是这么做的，这里补齐
      showToast(t('webdav_failed_generic') + (d.error ? (': ' + d.error) : ''));
    }
  } catch (e) {
    // 走到这通常是网络层问题（断连、超时），带上原始消息才有排查价值
    showToast(t('webdav_failed_generic') + (e && e.message ? (': ' + e.message) : ''));
  }
  // 保存请求本身失败不拦住后续动作（旧行为就是继续跑），只有 PIN 不合规才 return false
  return true;
}

// 主按钮文案 key：仅上传 = 「立即备份」；会拉取的模式 = 「立即同步」
function webdavPrimaryLabelKey() {
  return webdavSyncMode === 'upload' ? 'btn_webdav_backup' : 'btn_webdav_sync';
}

// 同步模式相关的两处文案：主按钮 + 「上次备份/上次同步」标签。
// 语言切换时 applyI18n 会重调本函数，所以这里不缓存、每次都按当前语言重取。
function renderWebDavModeTexts() {
  const btn = document.getElementById('t-btn-webdav-backup');
  if (btn) btn.textContent = t(webdavPrimaryLabelKey());
  const lastLabel = document.getElementById('t-label-webdav-last');
  if (lastLabel) {
    lastLabel.textContent = t(webdavSyncMode === 'upload' ? 'label_webdav_last' : 'label_webdav_last_sync');
  }
}

// 下拉框 onchange：只切前端方向感（文案 + 显示的时间戳），落库交给「保存配置」/主按钮
function onWebDavSyncModeChange() {
  const sel = document.getElementById('input-webdav-sync-mode');
  if (sel) webdavSyncMode = sel.value === 'download' || sel.value === 'both' ? sel.value : 'upload';
  renderWebDavModeTexts();
  loadWebDavLastStamp();
}

// 单独取一次「上次备份/上次同步」时间戳（切模式后立刻刷新，不等整份配置重拉）
async function loadWebDavLastStamp() {
  try {
    const res = await fetch('/api/webdav?token=' + token);
    if (!res.ok) return;
    const d = await res.json();
    const stamp = webdavSyncMode === 'upload' ? (d.lastBackup || 0) : (d.lastSync || 0);
    const last = document.getElementById('display-webdav-last');
    if (last) last.textContent = stamp > 0 ? new Date(stamp).toLocaleString() : t('never_updated');
  } catch (_) {}
}

// 主按钮：先存配置，再按模式分发到「备份」或「同步」
async function webdavPrimaryNow() {
  if (!await webdavSaveConfig()) return;
  if (webdavSyncMode === 'upload') {
    await webdavAction('/api/webdav/backup', 'webdav_backup_ok', {count: 0});
  } else {
    await webdavSyncAction();
  }
}

// 走 /api/webdav/sync：后端按 mtime 决胜负后可能拉也可能推，这里只负责把结果讲清楚
async function webdavSyncAction() {
  try {
    const res = await fetch('/api/webdav/sync?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({mode: webdavSyncMode})
    });
    const d = await res.json().catch(() => ({}));
    if (res.ok && d.status === 'success') {
      // 优先用后端本地化好的分区名（pulledText）；没有再退回“拉取 N 项”
      const detail = d.pulled > 0
        ? (d.pulledText || t('webdav_sync_pulled', {count: d.pulled}))
        : t('webdav_sync_uptodate');
      showToast(t('webdav_sync_ok', {detail: detail}));
      if (d.pulled > 0) {
        // 拉取可能覆盖了节点与全局设置，两边都重拉
        loadProfiles();
        loadSettings(true);
      }
      loadWebDav();
    } else {
      showToast(t('webdav_sync_failed') + (d.error ? (': ' + d.error) : ''));
    }
  } catch (_) {
    showToast(t('webdav_sync_failed'));
  }
}

async function webdavRestoreNow() {
  if (!await webdavSaveConfig()) return;
  // 拉取服务器上的备份列表 → 弹窗选择 → 二次确认 → 恢复所选
  try {
    const res = await fetch('/api/webdav/backups?token=' + token);
    const d = await res.json().catch(() => ({}));
    if (!res.ok) {
      showToast(t('webdav_failed_generic') + (d.error ? (': ' + d.error) : ''));
      return;
    }
    const backups = d.backups || [];
    if (!backups.length) { showToast(t('webdav_no_backups')); return; }
    openWebDavPicker(backups);
  } catch (_) {
    showToast(t('webdav_failed_generic'));
  }
}

function openWebDavPicker(backups) {
  const list = document.getElementById('webdav-picker-list');
  // 目录名来自远端 WebDAV 服务器，完全不可信（服务端可命名为 '); alert(1) //），
  // 而 formatBackupDir 在时间戳正则不匹配时会原样回显入参。
  list.innerHTML = backups.map(b =>
    `<button class="btn" style="text-align:left" onclick="webdavPickRestore('${jsArg(b)}')">📦 ${escapeHtml(formatBackupDir(b))}</button>`
  ).join('');
  document.getElementById('webdav-picker-modal').classList.add('active');
}

function closeWebDavPicker() {
  document.getElementById('webdav-picker-modal').classList.remove('active');
}

// 备份目录名是 UTC 时间戳 yyyyMMdd-HHmmss，按本机时区展示
function formatBackupDir(name) {
  const m = /^(\d{4})(\d{2})(\d{2})-(\d{2})(\d{2})(\d{2})$/.exec(name);
  if (!m) return name;
  const dt = new Date(Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +m[6]));
  const p = (n) => String(n).padStart(2, '0');
  return dt.getFullYear() + '-' + p(dt.getMonth() + 1) + '-' + p(dt.getDate()) +
    ' ' + p(dt.getHours()) + ':' + p(dt.getMinutes());
}

async function webdavPickRestore(dir) {
  // 恢复会合并节点并覆盖设置 —— 必须二次确认
  if (!confirm(t('webdav_restore_confirm'))) return;
  closeWebDavPicker();
  await webdavAction('/api/webdav/restore', 'webdav_restore_ok', {count: 0}, {dir: dir});
}

async function webdavAction(path, okKey, okParams, body = {}) {
  try {
    const res = await fetch(path + '?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify(body)
    });
    const d = await res.json().catch(() => ({}));
    if (res.ok && d.status === 'success') {
      okParams.count = d.count || 0;
      // 分区名由后端本地化后回传：前端不再自己维护一份"备份都包含什么"的翻译，
      // 免得后端加了新分区、前端的提示语还停在"节点 + 设置"。
      okParams.sections = d.sectionsText || '';
      let key = okKey;
      if (okParams.sections) {
        if (path.includes('restore')) key = 'webdav_restore_ok_full';
      } else if (path.includes('backup')) {
        key = 'webdav_backup_ok_plain';
      }
      showToast(t(key, okParams));
      if (path.includes('backup')) loadWebDav();
      if (path.includes('restore')) { loadProfiles(); loadWebDav(); }
    } else {
      showToast(t('webdav_failed_generic') + (d.error ? (': ' + d.error) : ''));
    }
  } catch (_) {
    showToast(t('webdav_failed_generic'));
  }
}

async function loadSettings(force) {
  const data = await fetchCached(settingsCache, '/api/settings', SETTINGS_TTL_MS, force);
  if (data) applySettingsFields(data);
  // 保活状态走独立端点（要起 root shell 核实脚本还在不在，不该塞进批量设置里）
  loadKeepAliveStatus();
}

function applySettingsFields(data) {
  try {
    
    // 1. Core & DNS
    document.getElementById('select-service-mode').value = String(data.serviceMode ?? 0);
    document.getElementById('select-log-level').value = data.logLevel || 'INFO';
    document.getElementById('input-remote-dns').value = data.remoteDns || '';
    document.getElementById('input-local-dns').value = data.localDns || '';

    // 2. UDPGW
    document.getElementById('select-udpgw-version').value = data.udpgwVersion || 'tun2proxy';
    document.getElementById('input-udpgw-addr').value = data.udpgwAddr || '127.0.0.1:7300';
    // UDP 会话限制：0 = 引擎默认（1024 会话 / 60 秒），与手机端设置页同一口径
    document.getElementById('input-udpgw-max-sessions').value = data.udpMaxSessions ?? 0;
    document.getElementById('input-udpgw-idle-timeout').value = data.udpIdleTimeoutSec ?? 0;

    // 3. GeoData & Direct Rules
    document.getElementById('input-geosite-direct').value = data.geositeDirect || '';
    document.getElementById('input-geoip-direct').value = data.geoipDirect || '';
    document.getElementById('input-geosite-url').value = data.geositeUrl || '';
    document.getElementById('input-geoip-url').value = data.geoipUrl || '';
    document.getElementById('input-update-interval').value = data.updateInterval || 86400;
    
    if (data.lastUpdateTime && data.lastUpdateTime > 0) {
      const d = new Date(data.lastUpdateTime * 1000);
      document.getElementById('display-last-update').textContent = d.toLocaleString();
    } else {
      document.getElementById('display-last-update').textContent = t('never_updated');
    }

    // 4. System
    document.getElementById('switch-show-speed').checked = (data.showNotificationSpeed !== false);

    // 5. MCP Server
    if (document.getElementById('switch-mcp-enabled')) {
      document.getElementById('switch-mcp-enabled').checked = (data.mcpServerEnabled !== false);
    }
    if (document.getElementById('input-mcp-port')) {
      document.getElementById('input-mcp-port').value = data.mcpServerPort || 37180;
      // 端口输入框从此持有后端设置值。mcpConsoleUrl 靠这个标志决定要不要信它——
      // 在此之前读到的只是 HTML 写死的 value="37180"，不等于用户配置的端口。
      settingsApplied = true;
    }
    if (document.getElementById('select-mcp-auth-mode')) {
      document.getElementById('select-mcp-auth-mode').value = String(data.mcpAuthMode ?? 0);
      updateMcpAuthFields();
    }
    document.getElementById('input-mcp-api-key').value = data.mcpApiKey || data.mcpAuthSecret || '';
    document.getElementById('input-mcp-basic-user').value = data.mcpBasicUser || 'admin';
    document.getElementById('input-mcp-basic-pass').value = data.mcpBasicPass || '';
    document.getElementById('input-mcp-oauth-client-id').value = data.mcpOAuthClientId || 'stun-client';
    document.getElementById('input-mcp-oauth-client-secret').value = data.mcpOAuthClientSecret || '';
    // 5.5 本地 SOCKS5 认证：密码是掩码哨兵（***** = 保持原值），原样回传即可
    if (document.getElementById('input-socks5-auth-user')) {
      document.getElementById('input-socks5-auth-user').value = data.socks5AuthUser || '';
      document.getElementById('input-socks5-auth-pass').value = data.socks5AuthPass || '';
    }
    updateMcpTabVisibility(data);

    // 6. Auth Token
    settingsTokens.randomToken = data.randomToken || token;
    settingsTokens.permanentToken = data.permanentToken || '';
    settingsTokens.customToken = data.customToken || '';
    if (data.effectiveToken) {
      token = data.effectiveToken;
      localStorage.setItem('web_auth_token', token);
    }

    const mode = data.authMode ?? 0;
    const modeRadio = document.getElementById('auth-mode-' + mode);
    if (modeRadio) modeRadio.checked = true;

    if (data.customToken) {
      document.getElementById('input-custom-token').value = data.customToken;
    }

    onAuthModeChange(mode);
  } catch (_) {}
}

// ── MCP 控制台入口 ──
// 「MCP 控制台」不是页签而是外链：MCP Server 自带独立 Dashboard，这里只负责跳转，
// 页签显隐跟随设置里的 mcpServerEnabled（见 updateMcpTabVisibility），关着就整条隐藏。

// 控制台地址跟 MCP 监听端口走。WebUI 经常是跨设备/经端口转发访问的，所以不能沿用
// 早期硬编码的 http://127.0.0.1:37180：host 取当前 WebUI 主机，port 按优先级取。
function mcpConsoleUrl() {
  const host = window.location.hostname || '127.0.0.1';

  // 优先级：设置页渲染后的实时输入框（含用户尚未点保存的改动）→ 预取的设置缓存 → 默认值。
  // 不能拿「输入框非空」当判据：input-mcp-port 自带 value="37180"，首次进页面时它非空但
  // 不是用户设的端口，直接读会跳到错的端口。settingsApplied 由 applySettingsFields 置位，
  // 标志这个输入框已被后端设置填充过。
  const portInput = document.getElementById('input-mcp-port');
  let port = (portInput && settingsApplied) ? parseInt(portInput.value) : NaN;
  if (!port) port = parseInt(settingsCache.data?.mcpServerPort);
  if (!port) port = 37180;

  return 'http://' + host + ':' + port + '/';
}

function openMcpDashboard() {
  window.open(mcpConsoleUrl(), '_blank', 'noopener,noreferrer');
}

// Each MCP authentication mode has its own independent credential fields.
function updateMcpAuthFields() {
  const mode = Number(document.getElementById('select-mcp-auth-mode')?.value ?? 0);
  const groups = [
    ['mcp-auth-api-key-group', 1],
    ['mcp-auth-basic-group', 2],
    ['mcp-auth-oauth-group', 3]
  ];
  groups.forEach(([id, expectedMode]) => {
    const group = document.getElementById(id);
    if (!group) return;
    const visible = mode === expectedMode;
    group.hidden = !visible;
    group.style.display = visible ? (id === 'mcp-auth-api-key-group' ? 'flex' : 'grid') : 'none';
  });
}

// Keep the password value in-place; only change the input presentation.
function updateSocks5PasswordVisibility() {
  const input = document.getElementById('input-socks5-auth-pass');
  const button = document.getElementById('btn-socks5-auth-toggle');
  if (!input || !button) return;
  const visible = input.type === 'text';
  const label = t(visible ? 'hide_password' : 'show_password');
  button.setAttribute('aria-label', label);
  button.title = label;
  button.textContent = visible ? '🙈' : '👁';
}

async function toggleSocks5PasswordVisibility() {
  const input = document.getElementById('input-socks5-auth-pass');
  if (!input) return;

  // Settings intentionally return ***** instead of the stored secret. Fetch plaintext
  // only after an explicit reveal click and only through the authenticated no-store API.
  if (input.type === 'password' && input.value === '*****') {
    try {
      const response = await fetch('/api/settings/socks5-auth/reveal?token=' + encodeURIComponent(token), {
        method: 'GET',
        cache: 'no-store'
      });
      if (!response.ok) throw new Error('Password reveal request failed');
      const data = await response.json();
      if (typeof data.password !== 'string') throw new Error('Password reveal response is invalid');
      input.value = data.password;
    } catch (_) {
      showToast(t('socks5_auth_reveal_failed'));
      return;
    }
  }

  input.type = input.type === 'password' ? 'text' : 'password';
  updateSocks5PasswordVisibility();
}

// 页签在 index.html 里默认 display:none，首次拿到设置数据再按开关决定。
// 判定口径与设置页开关一致：mcpServerEnabled !== false 即视为开启。
function updateMcpTabVisibility(data) {
  const tab = document.getElementById('t-tab-mcp');
  if (!tab) return;
  tab.style.display = (data && data.mcpServerEnabled !== false) ? '' : 'none';
}

function onAuthModeChange(mode) {
  const customGroup = document.getElementById('custom-token-group');
  if (customGroup) customGroup.style.display = (mode === 2) ? 'flex' : 'none';
  updateAccessUrlPreview();
}

function updateAccessUrlPreview() {
  const host = window.location.host;
  const protocol = window.location.protocol;
  const pathname = window.location.pathname;
  const base = `${protocol}//${host}${pathname}`;

  let selectedMode = 0;
  for (let i = 0; i <= 3; i++) {
    if (document.getElementById('auth-mode-' + i)?.checked) {
      selectedMode = i;
      break;
    }
  }

  let activeToken = '';
  if (selectedMode === 0) {
    activeToken = settingsTokens.randomToken || token;
  } else if (selectedMode === 1) {
    activeToken = settingsTokens.permanentToken || token;
  } else if (selectedMode === 2) {
    const inputVal = document.getElementById('input-custom-token')?.value?.trim();
    activeToken = inputVal || settingsTokens.customToken || settingsTokens.permanentToken || token;
  } else if (selectedMode === 3) {
    activeToken = '';
  }

  const liveUrl = activeToken ? `${base}?token=${encodeURIComponent(activeToken)}` : base;
  const urlDisplay = document.getElementById('display-access-url');
  if (urlDisplay) {
    urlDisplay.value = liveUrl;
  }
}

function buildSettingsPayload() {
  let mode = 0;
  for (let i = 0; i <= 3; i++) {
    if (document.getElementById('auth-mode-' + i)?.checked) {
      mode = i;
      break;
    }
  }
  const customToken = document.getElementById('input-custom-token').value.trim();

  return {
    serviceMode: parseInt(document.getElementById('select-service-mode').value) || 0,
    logLevel: document.getElementById('select-log-level').value,
    remoteDns: document.getElementById('input-remote-dns').value.trim(),
    localDns: document.getElementById('input-local-dns').value.trim(),
    udpgwVersion: document.getElementById('select-udpgw-version').value,
    udpgwAddr: document.getElementById('input-udpgw-addr').value.trim(),
    udpMaxSessions: parseInt(document.getElementById('input-udpgw-max-sessions').value) || 0,
    udpIdleTimeoutSec: parseInt(document.getElementById('input-udpgw-idle-timeout').value) || 0,
    geositeDirect: document.getElementById('input-geosite-direct').value.trim(),
    geoipDirect: document.getElementById('input-geoip-direct').value.trim(),
    geositeUrl: document.getElementById('input-geosite-url').value.trim(),
    geoipUrl: document.getElementById('input-geoip-url').value.trim(),
    updateInterval: parseInt(document.getElementById('input-update-interval').value) || 86400,
    showNotificationSpeed: document.getElementById('switch-show-speed').checked,
    mcpServerEnabled: document.getElementById('switch-mcp-enabled') ? document.getElementById('switch-mcp-enabled').checked : true,
    mcpServerPort: parseInt(document.getElementById('input-mcp-port')?.value) || 37180,
    mcpAuthMode: parseInt(document.getElementById('select-mcp-auth-mode')?.value) || 0,
    mcpApiKey: document.getElementById('input-mcp-api-key')?.value?.trim() || '',
    // Backward-compatible alias for older grouped-save clients and regression contracts.
    mcpAuthSecret: document.getElementById('input-mcp-api-key')?.value?.trim() || '',
    mcpBasicUser: document.getElementById('input-mcp-basic-user')?.value?.trim() || '',
    mcpBasicPass: document.getElementById('input-mcp-basic-pass')?.value || '',
    mcpOAuthClientId: document.getElementById('input-mcp-oauth-client-id')?.value?.trim() || '',
    mcpOAuthClientSecret: document.getElementById('input-mcp-oauth-client-secret')?.value || '',
    // 本地 SOCKS5 认证：元素不存在时不发键，避免被服务端当成「清空两项」误关认证
    ...(document.getElementById('input-socks5-auth-user') ? {
      socks5AuthUser: document.getElementById('input-socks5-auth-user').value.trim(),
      socks5AuthPass: document.getElementById('input-socks5-auth-pass').value
    } : {}),
    authMode: mode,
    customToken: customToken
  };

}

const SETTINGS_GROUP_FIELDS = {
  core: ['serviceMode', 'logLevel', 'remoteDns', 'localDns'],
  udpgw: ['udpgwVersion', 'udpgwAddr', 'udpMaxSessions', 'udpIdleTimeoutSec'],
  geodata: ['geositeDirect', 'geoipDirect', 'geositeUrl', 'geoipUrl', 'updateInterval'],
  notifications: ['showNotificationSpeed'],
  auth: ['authMode', 'customToken'],
  mcp: ['mcpServerEnabled', 'mcpServerPort', 'mcpAuthMode', 'mcpAuthSecret', 'mcpApiKey', 'mcpBasicUser', 'mcpBasicPass', 'mcpOAuthClientId', 'mcpOAuthClientSecret'],
  socks5: ['socks5AuthUser', 'socks5AuthPass']
};

async function submitSettingsPayload(payload, successKey = 'settings_save_success') {
  try {
    const res = await fetch('/api/settings/save?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify(payload)
    });
    if (res.ok) {
      const data = await res.json();
      token = data.effectiveToken || '';
      localStorage.setItem('web_auth_token', token);
      settingsTokens.randomToken = data.randomToken || token;
      settingsTokens.permanentToken = data.permanentToken || '';
      settingsTokens.customToken = data.customToken || '';
      settingsCache.data = null;
      settingsCache.at = 0;
      updateAccessUrlPreview();
      updateMcpTabVisibility(data);
      if (data.socks5AuthRegenerated && document.getElementById('input-socks5-auth-user')) {
        document.getElementById('input-socks5-auth-user').value = data.socks5AuthUser || '';
        document.getElementById('input-socks5-auth-pass').value = data.socks5AuthPass || '';
      }
      showToast(t(successKey));
      try {
        const newUrlObj = new URL(data.effectiveUrl || document.getElementById('display-access-url').value);
        window.history.replaceState({}, '', newUrlObj.pathname + newUrlObj.search);
      } catch (_) {}
      fetchStatus();
      return true;
    }
    showToast(t('settings_save_failed'));
  } catch (_) {
    showToast(t('settings_save_failed'));
  }
  return false;
}

async function saveAllSettings() {
  return submitSettingsPayload(buildSettingsPayload());
}

async function saveSettingsGroup(group) {
  const fields = SETTINGS_GROUP_FIELDS[group];
  if (!fields) {
    console.error('Unknown settings group:', group);
    return false;
  }
  const all = buildSettingsPayload();
  const payload = {};
  fields.forEach(key => {
    if (Object.prototype.hasOwnProperty.call(all, key)) payload[key] = all[key];
  });
  if (group === 'socks5') {
    const hasUser = Boolean((payload.socks5AuthUser || '').trim());
    const hasPass = Boolean(payload.socks5AuthPass);
    if (hasUser !== hasPass) {
      showToast(t('socks5_auth_pair_required'));
      return false;
    }
  }
  return submitSettingsPayload(payload, 'settings_group_save_success');
}

// 重新生成 SOCKS5 认证凭据：走保存接口的 regenerate 分支（立即生效），返回的新
// 凭据仅该次响应携带明文，回填表单后用户可直接看到。作废设置缓存防旧掩码回填。
async function regenerateSocks5Credentials() {
  try {
    const res = await fetch('/api/settings/save?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ socks5AuthRegenerate: true })
    });
    if (res.ok) {
      const data = await res.json();
      if (document.getElementById('input-socks5-auth-user')) {
        document.getElementById('input-socks5-auth-user').value = data.socks5AuthUser || '';
        document.getElementById('input-socks5-auth-pass').value = data.socks5AuthPass || '';
      }
      settingsCache.data = null;
      settingsCache.at = 0;
      showToast(t('settings_save_success'));
    } else {
      showToast(t('settings_save_failed'));
    }
  } catch (_) {
    showToast(t('settings_save_failed'));
  }
}

// ── 保活与后台（Magisk service.d / Shizuku）────────────────────────
// 这两个开关**不走** /api/settings/save，而是各自一个专用端点。三个原因：
//  1. 一保存就要动设备（root 往 /data/adb 写脚本、可能要弹 Shizuku 授权），同步做完可能
//     撞上 libsu 的 90s 超时，把整次"批量保存其他设置"一起拖挂；
//  2. 失败要能**立刻**把开关弹回未开启。塞进批量保存里只会得到一个笼统的"保存失败"；
//  3. 状态行必须同时表达「开关意图」和「设备现实」（脚本可能已被刷机冲掉）。
let lastKeepAliveStatus = null;

// 失败码 → 本地化文案。t() 对缺失键会**原样返回键名**，那种"英文提示"其实是漏了翻译，
// 所以这里必须显式兜底，不能直接把 key 丢给用户。
function keepAliveFailMessage(code) {
  const key = 'ka_fail_' + (code || 'unknown');
  const translated = t(key);
  return translated === key ? t('ka_fail_generic') : translated;
}

function renderKeepAliveStatus(st) {
  if (!st) return;
  lastKeepAliveStatus = st;

  const fSwitch = document.getElementById('switch-ka-foreground');
  const mSwitch = document.getElementById('switch-ka-magisk');
  const sSwitch = document.getElementById('switch-ka-shizuku');
  const bSwitch = document.getElementById('switch-ka-boot-autostart');
  const bRow = document.getElementById('ka-boot-autostart-row');
  const pSwitch = document.getElementById('switch-ka-proxy-boot-autostart');
  const pRow = document.getElementById('ka-proxy-boot-autostart-row');
  if (bRow) bRow.style.display = st.bootAutoStartAvailable ? 'flex' : 'none';
  if (pRow) pRow.style.display = st.proxyBootAutoStartAvailable ? 'flex' : 'none';
  // 程序性回填 .checked 不会触发 onchange，所以这里覆盖不会反过来发请求。
  if (fSwitch) fSwitch.checked = !!st.foregroundEnabled;
  if (mSwitch) mSwitch.checked = !!st.magiskEnabled;
  if (sSwitch) sSwitch.checked = !!st.shizukuEnabled;
  if (bSwitch) bSwitch.checked = !!st.bootAutoStartEnabled;
  if (pSwitch) pSwitch.checked = !!st.proxyBootAutoStartEnabled;

  // 远程控制常驻：开关意图 + 当前到底有几个监听面真的在跑。
  // listeners 由服务端报「意图/现状」，能看出"开了但没起来"（典型：蓝牙权限被拒）。
  const fState = document.getElementById('t-state-ka-foreground');
  if (fState) {
    const live = (st.listeners || []).filter(l => l.running).map(l => l.name).join(' / ');
    fState.textContent = st.foregroundEnabled
      ? t('ka_foreground_active') + (live ? ' · ' + live : '')
      : t('ka_foreground_off');
  }

  const mState = document.getElementById('t-state-ka-magisk');
  if (mState) {
    if (st.magiskEnabled && !st.magiskInstalled) mState.textContent = t('ka_magisk_script_lost');
    else if (st.magiskEnabled) mState.textContent = t('ka_magisk_active');
    else if (!st.hasRoot) mState.textContent = t('ka_no_root');
    else mState.textContent = t('ka_magisk_off');
  }

  const bState = document.getElementById('t-state-ka-boot-autostart');
  if (bState) {
    bState.textContent = !st.bootAutoStartEnabled
      ? t('ka_boot_autostart_off')
      : (st.webConsoleEverStarted ? t('ka_boot_autostart_active') : t('ka_boot_autostart_pending'));
  }

  const pState = document.getElementById('t-state-ka-proxy-boot-autostart');
  if (pState) {
    const resultKey = {
      never: 'ka_proxy_boot_result_never',
      waiting_for_boot: 'ka_proxy_boot_result_waiting_for_boot',
      waiting_for_unlock: 'ka_proxy_boot_result_waiting_for_unlock',
      no_node_selected: 'ka_proxy_boot_result_no_node_selected',
      vpn_consent_required: 'ka_proxy_boot_result_vpn_consent_required',
      unsupported_mode: 'ka_proxy_boot_result_unsupported_mode',
      requested: 'ka_proxy_boot_result_requested',
      start_rejected: 'ka_proxy_boot_result_start_rejected',
      foreground_failed: 'ka_proxy_boot_result_foreground_failed',
      foreground_started: 'ka_proxy_boot_result_foreground_started',
      root_unavailable: 'ka_proxy_boot_result_root_unavailable'
    }[st.proxyBootAutoStartResult || 'never'];
    pState.textContent = st.proxyBootAutoStartEnabled
      ? t('ka_proxy_boot_autostart_on') + ' · ' + t(resultKey || 'ka_proxy_boot_result_never')
      : t('ka_proxy_boot_autostart_off');
  }

  const sState = document.getElementById('t-state-ka-shizuku');
  if (sState) {
    const byState = {
      READY: 'ka_shizuku_ready',
      NO_PERMISSION: 'ka_shizuku_no_perm',
      NOT_RUNNING: 'ka_shizuku_stopped'
    };
    const env = t(byState[st.shizukuState] || 'ka_shizuku_stopped');
    sState.textContent = st.shizukuEnabled ? t('ka_shizuku_active') + ' · ' + env : env;
  }
}

async function loadKeepAliveStatus() {
  try {
    const res = await fetch('/api/keepalive/status?token=' + token);
    if (res.ok) renderKeepAliveStatus(await res.json());
  } catch (_) { /* 拿不到状态就保持现状，不打断设置页 */ }
}

async function onKeepAliveToggle(kind, el) {
  const wanted = el.checked;
  el.disabled = true;
  try {
    const res = await fetch('/api/keepalive/' + kind + '?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      // requestPermission=false：Shizuku 授权弹窗显示在**设备屏幕**上，而 WebUI 常是远程操作，
      // 用户多半不在跟前。默认只回报状态，由状态行提示去设备上处理。
      body: JSON.stringify({ enabled: wanted, requestPermission: false })
    });
    const data = await res.json().catch(() => null);
    if (data && data.status) renderKeepAliveStatus(data.status);
    if (!res.ok || !data || !data.ok) {
      el.checked = !wanted;   // 回滚到设备上的真实状态，而不是盲信用户那一下点击
      showToast(keepAliveFailMessage(data && data.code));
    } else {
      showToast(t(wanted ? 'ka_enabled' : 'ka_disabled'));
    }
  } catch (_) {
    el.checked = !wanted;
    showToast(t('settings_save_failed'));
  } finally {
    el.disabled = false;
  }
}

async function updateGeoDataNow() {
  const btn = document.getElementById('t-btn-update-geodata');
  const originalText = btn.textContent;
  btn.disabled = true;
  btn.textContent = t('geodata_updating');

  try {
    const res = await fetch('/api/settings/update-geodata?token=' + token, {
      method: 'POST'
    });
    if (res.ok) {
      const data = await res.json();
      if (data.lastUpdateTime) {
        const d = new Date(data.lastUpdateTime * 1000);
        document.getElementById('display-last-update').textContent = d.toLocaleString();
      }
      showToast(t('geodata_update_success'));
    } else {
      showToast(t('geodata_update_failed'));
    }
  } catch (_) {
    showToast(t('geodata_update_failed'));
  } finally {
    btn.disabled = false;
    btn.textContent = originalText;
  }
}

function copyAccessUrl() {
  const url = document.getElementById('display-access-url').value;
  copyToClipboard(url);
  showToast(t('url_copied'));
}

let logLines = 0;
const logBox = document.getElementById('log-box');

function initLogStream() {
  const sse = new EventSource('/logs/stream?token=' + token);
  sse.onmessage = e => {
    if (!e.data || e.data.startsWith(':')) return;
    logLines++;
    const div = document.createElement('div');
    let level = 'I';
    let content = e.data;

    // 🌟 结构化前缀毫秒级解析：E|..., W|..., I|..., D|...（零正则，零误判）
    if (e.data.length >= 2 && e.data[1] === '|') {
      level = e.data[0];
      content = e.data.substring(2);
    } else {
      const match = e.data.match(/^\S+\s+(\w+)/);
      const tagLevel = match ? match[1].toUpperCase() : '';
      if (tagLevel === 'ERROR' || tagLevel === 'FATAL') level = 'E';
      else if (tagLevel === 'WARN' || tagLevel === 'WARNING') level = 'W';
      else if (tagLevel === 'DEBUG') level = 'D';
    }

    div.className = 'log-line ' + level;
    div.textContent = content;
    if (!matchesWebLogLevel(level, currentWebFilterLevel)) {
      div.style.display = 'none';
    }
    logBox.appendChild(div);

    if (logBox.children.length > 1000) logBox.removeChild(logBox.firstChild);
    if (autoScroll) logBox.scrollTop = logBox.scrollHeight;
    document.getElementById('log-count').textContent = logLines + t('lines_unit');
  };
}

let currentWebFilterLevel = 'ALL';

function filterWebLogs() {
  const sel = document.getElementById('select-filter-level');
  currentWebFilterLevel = sel ? sel.value : 'ALL';
  const lines = logBox.querySelectorAll('.log-line');
  lines.forEach(line => {
    line.style.display = matchesWebLogLevel(line, currentWebFilterLevel) ? '' : 'none';
  });
}

function matchesWebLogLevel(elOrClass, filterLevel) {
  if (filterLevel === 'ALL') return true;
  const isE = typeof elOrClass === 'string' ? elOrClass === 'E' : elOrClass.classList.contains('E');
  const isW = typeof elOrClass === 'string' ? elOrClass === 'W' : elOrClass.classList.contains('W');
  const isI = typeof elOrClass === 'string' ? elOrClass === 'I' : elOrClass.classList.contains('I');
  const isD = typeof elOrClass === 'string' ? elOrClass === 'D' : elOrClass.classList.contains('D');

  if (filterLevel === 'ERROR') return isE;
  if (filterLevel === 'WARN') return isW || isE;
  if (filterLevel === 'INFO') return isI || isW || isE;
  if (filterLevel === 'DEBUG') return true;
  return true;
}

async function onLogLevelChanged(newLevel) {
  try {
    const res = await fetch('/api/settings/save?token=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ logLevel: newLevel })
    });
    if (res.ok) {
      showToast((t('settings_save_success') || 'Saved') + ' (' + newLevel + ')');
    }
  } catch (e) {
    console.error('Failed to change log level dynamically', e);
  }
}

function toggleAutoScroll() {
  autoScroll = !autoScroll;
  document.getElementById('btn-autoscroll').textContent = autoScroll ? t('btn_autoscroll_on') : t('btn_autoscroll_off');
}

async function clearLogs() {
  await fetch('/logs/clear?token=' + token);
  logBox.innerHTML = '';
  logLines = 0;
  document.getElementById('log-count').textContent = '0' + t('lines_unit');
  showToast(t('toast_logs_cleared'));
}

function copyLogs() {
  const text = Array.from(logBox.children).map(c => c.textContent).join('\n');
  copyToClipboard(text);
  showToast(t('logs_copied'));
}

// ── 崩溃历史 ──
// 后端把每次 JVM 未捕获异常（CrashHandler）与 Go 引擎 Panic（StunRepository.onCrash）
// 追加写进 filesDir/crash_history.jsonl，这里只做查询、删除与展开。
// 服务端返回的每一段文本都必须过 escapeHtml：崩溃堆栈里常带本机路径、URL、参数这类
// 敏感信息，直接拼 innerHTML 等于把它们暴露给页面内的任何脚本。

let crashesCache = [];
const crashDetailOpen = new Set();

function crashTypeLabel(type) {
  if (type === 'jvm') return t('crash_type_jvm');
  if (type === 'go_panic') return t('crash_type_go');
  return type || 'unknown';
}

function crashMetaHtml(c) {
  const items = [
    c.version ? '<span>📦 ' + escapeHtml(c.version) + '</span>' : '',
    c.android ? '<span>🤖 ' + escapeHtml(c.android) + '</span>' : '',
    c.device ? '<span>📱 ' + escapeHtml(c.device) + '</span>' : '',
    c.thread ? '<span>🧵 ' + escapeHtml(c.thread) + '</span>' : ''
  ].filter(Boolean);
  return items.length ? '<div class="crash-meta">' + items.join('') + '</div>' : '';
}

async function loadCrashes() {
  const list = document.getElementById('crash-list');
  list.innerHTML = '<div class="crash-empty">' + escapeHtml(t('crash_loading')) + '</div>';
  try {
    const res = await fetch('/api/crashes?token=' + token);
    const data = await res.json();
    if (!res.ok) throw new Error((data && data.error) || ('HTTP ' + res.status));
    crashesCache = Array.isArray(data.crashes) ? data.crashes : [];
    renderCrashes();
  } catch (err) {
    list.innerHTML = '<div class="crash-empty">' +
      escapeHtml(t('crash_load_failed', { error: err.message })) + '</div>';
  }
}

function renderCrashes() {
  const list = document.getElementById('crash-list');
  const filterEl = document.getElementById('select-crash-type');
  const filter = filterEl ? filterEl.value : 'ALL';
  const rows = crashesCache.filter(c => filter === 'ALL' || c.type === filter);

  const countEl = document.getElementById('crash-count');
  if (countEl) countEl.textContent = t('crash_count', { count: rows.length, total: crashesCache.length });

  if (!rows.length) {
    list.innerHTML = '<div class="crash-empty">' +
      escapeHtml(crashesCache.length ? t('crash_none_filtered') : t('crash_empty')) + '</div>';
    return;
  }

  list.innerHTML = rows.map(c => {
    const open = crashDetailOpen.has(c.id);
    return '<div class="crash-item" data-id="' + escapeHtml(c.id) + '">' +
      '<div class="crash-item-head">' +
        '<span class="crash-type crash-type-' + escapeHtml(c.type) + '">' +
          escapeHtml(crashTypeLabel(c.type)) + '</span>' +
        '<span class="crash-time">' + escapeHtml(c.time) + '</span>' +
        '<span class="crash-item-actions">' +
          '<button class="btn btn-sm" onclick="copyCrashReport(' + c.id + ')">📋</button>' +
          '<button class="btn btn-sm btn-danger" onclick="deleteCrash(' + c.id + ')">🗑</button>' +
        '</span>' +
      '</div>' +
      (c.exception ? '<div class="crash-exception">' + escapeHtml(c.exception) + '</div>' : '') +
      (c.message ? '<div class="crash-message">' + escapeHtml(c.message) + '</div>' : '') +
      crashMetaHtml(c) +
      (open ? '<pre class="crash-report">' + escapeHtml(c.report) + '</pre>' : '') +
      '<button class="crash-toggle" onclick="toggleCrashDetail(' + c.id + ')">' +
        escapeHtml(open ? t('crash_hide_detail') : t('crash_show_detail')) + '</button>' +
    '</div>';
  }).join('');
}

function toggleCrashDetail(id) {
  if (crashDetailOpen.has(id)) crashDetailOpen.delete(id);
  else crashDetailOpen.add(id);
  renderCrashes();
}

function copyCrashReport(id) {
  const c = crashesCache.find(x => x.id === id);
  if (!c) return;
  copyToClipboard(c.report || '');
  showToast(t('crash_copied'));
}

async function deleteCrash(id) {
  if (!confirm(t('crash_delete_confirm'))) return;
  try {
    const res = await fetch('/api/crashes/delete?token=' + token, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id: id })
    });
    const data = await res.json();
    if (!res.ok) throw new Error((data && data.error) || ('HTTP ' + res.status));
    crashesCache = crashesCache.filter(x => x.id !== id);
    crashDetailOpen.delete(id);
    renderCrashes();
    showToast(t('crash_deleted'));
  } catch (err) {
    showToast(t('crash_delete_failed', { error: err.message }));
  }
}

async function clearCrashHistory() {
  if (!crashesCache.length) {
    showToast(t('crash_already_empty'));
    return;
  }
  if (!confirm(t('crash_clear_confirm', { count: crashesCache.length }))) return;
  try {
    const res = await fetch('/api/crashes/clear?token=' + token, { method: 'POST' });
    const data = await res.json();
    if (!res.ok) throw new Error((data && data.error) || ('HTTP ' + res.status));
    crashesCache = [];
    crashDetailOpen.clear();
    renderCrashes();
    showToast(t('crash_cleared', { count: (data && data.deleted) || 0 }));
  } catch (err) {
    showToast(t('crash_clear_failed', { error: err.message }));
  }
}

initTheme();
initLang();
fetchStatus();
loadProfiles();
loadSubscription();
initLogStream();
setInterval(() => {
  fetchStatus();
  if (currentTab === 'conntrack') loadConntrack();
}, 2000);

// 设置页签数据预取：排在首屏关键请求之后、用空闲时段补齐，这样第一次点「系统设置」时
// 数据已在内存里，直接渲染即可。除预热缓存外只多写一处 DOM：MCP 控制台的显隐。
// 页签默认隐藏，必须拿到设置才知道要不要显示，而 loadSettings 只在打开设置页时才跑，
// 不挂到这里的话首次进入页面时该页签永远不会出现。
function scheduleSettingsPrefetch() {
  if (settingsPrefetched) return;
  settingsPrefetched = true;
  fetchCached(settingsCache, '/api/settings', SETTINGS_TTL_MS, false)
    .then(updateMcpTabVisibility)
    .catch(() => {});
  // Installed-app inventory is sensitive: do not enumerate it before explicit consent.
}
if (typeof requestIdleCallback === 'function') {
  requestIdleCallback(scheduleSettingsPrefetch, { timeout: 3000 });
} else {
  setTimeout(scheduleSettingsPrefetch, 1200);
}
