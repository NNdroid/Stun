package app.fjj.stun.repo

/**
 * Single source of truth for the **legality** of the three myssh 24195a2 xhttp tuning fields.
 *
 * [ProfileFields] owns "how an incoming value is read" (trim / clamp / enum fallback);
 * this file owns "whether the resulting value is acceptable to the SDK". Native UI
 * ([app.fjj.stun.ui.FieldRules]) and every write path ([ProfileManager]) delegate here.
 *
 * Why the hard gate lives in core rather than in [ProfileFields]: profiles also arrive
 * through Gson deserialization that bypasses [ProfileFields] entirely — WebUI/MCP
 * import, WebDAV backup restore, Bluetooth sync, subscription nodes, QR share.
 * [ProfileManager.addProfile] / [updateProfile] / [saveProfiles] is the only choke point
 * all of them share, so [sanitize] there guarantees no illegal value ever reaches Room.
 *
 * Rules mirror xhttptunnel `tunnel/padding.go` `parsePaddingSpec`. The browser editor
 * (assets/web/app.js) necessarily keeps a hand-written mirror (different runtime);
 * `scripts/check-xhttp-validation-parity.mjs` runs both against the same case table
 * in `core/src/test/resources/xhttp-validation-cases.json`.
 *
 * All predicates take the **raw string** form, even when called with an Int: converting
 * via `toString()` and reusing the string predicate keeps one single decision path,
 * so the UI (String) and the persistence layer (Int) can never drift apart.
 */
object ProfileValidation {

    /** SDK rejects windowBytes outside this range; 0 = SDK default 8 MiB. */
    const val XHTTP_WINDOW_MAX_MB = 64

    /** SDK accepts 0 (= default 8) or explicit 1..32 (1 = serial single-flight). */
    const val XHTTP_MAX_CONCURRENT_POLL_REQUESTS_MAX = 32

    /** ECMP TCP source-port racing accepts 0/1 (= off) or 2..16 concurrent ports. */
    const val ECMP_RACE_MAX_COUNT = 16

    /** Keep JS-side parity: Kotlin Int is 32-bit, so reject anything above this. */
    const val INT_MAX = Int.MAX_VALUE

    /**
     * xhttp_padding shape check.
     *
     * - blank / auto / default / off / none (case- and whitespace-insensitive)
     * - otherwise comma-separated `MIN-MAX` or `BELOW:MIN-MAX` bands, at most 8
     * - each band: MIN>=1, MIN<=MAX<=65535, explicit threshold>=1, MIN>=BELOW-1,
     *   thresholds strictly increasing
     *
     * This is deliberately only a *static* "can the SDK parse it" check. The SDK also
     * enforces a process-level policy conflict between profiles, which only Go can
     * decide at startup.
     */
    fun isXhttpPadding(value: String): Boolean {
        val spec = value.trim().lowercase()
        if (spec in setOf("", "auto", "default", "off", "none")) return true
        val parts = spec.split(',')
        if (parts.size > 8) return false
        var previousBelow = -1
        for (raw in parts) {
            val part = raw.trim()
            if (part.isEmpty()) return false
            var explicitBelow: Int? = null
            var range = part
            val colon = part.indexOf(':')
            if (colon >= 0) {
                explicitBelow = parsePaddingSize(part.substring(0, colon)) ?: return false
                range = part.substring(colon + 1)
            }
            // SDK uses strings.Cut(range, "-"): only the FIRST '-' counts, and +/- are rejected.
            val dash = range.indexOf('-')
            if (dash < 0) return false
            val minTotal = parsePaddingSize(range.substring(0, dash)) ?: return false
            val maxTotal = parsePaddingSize(range.substring(dash + 1)) ?: return false
            if (minTotal < 1 || minTotal > maxTotal || maxTotal > 65535) return false
            val below = explicitBelow ?: minTotal
            if (below < 1 || minTotal < below - 1 || below <= previousBelow) return false
            previousBelow = below
        }
        return true
    }

    /** SDK parsePaddingSize: trimmed decimal digits only; '+', '-' and blank are rejected. */
    private fun parsePaddingSize(s: String): Int? {
        val t = s.trim()
        if (t.isEmpty() || !t.all { it in '0'..'9' }) return null
        return t.toIntOrNull()
    }

    /** 0 = SDK default 8 MiB; explicit range 1..64. */
    fun isXhttpWindowSizeMB(value: String): Boolean =
        value.isEmpty() || (value.toIntOrNull()?.let { it in 0..XHTTP_WINDOW_MAX_MB } == true)

    /** 0 = SDK default 2000; negative values are rejected by the UI, so reject them here too. */
    fun isXhttpMaxConns(value: String): Boolean =
        value.isEmpty() || (value.toIntOrNull()?.let { it >= 0 } == true)

    /** 0 = SDK default 8; explicit range 1..32 (1 disables Poll concurrency). */
    fun isXhttpMaxConcurrentPollRequests(value: String): Boolean =
        value.isEmpty() || (value.toIntOrNull()?.let { it in 0..XHTTP_MAX_CONCURRENT_POLL_REQUESTS_MAX } == true)

    /** 0/1 = off; 2..16 = concurrent TCP source-port race attempts. */
    fun isEcmpRaceCount(value: String): Boolean =
        value.isEmpty() || (value.toIntOrNull()?.let { it in 0..ECMP_RACE_MAX_COUNT } == true)

    fun isOutboundNetworkMode(value: String?): Boolean =
        value.isNullOrBlank() || Profile.normalizeOutboundNetworkMode(value) in ProfileFields.OUTBOUND_NETWORK_MODES

    private val xhttpPskHexPattern = Regex("^[0-9a-fA-F]{64}$")
    private val xhttpPskBase64UrlPattern = Regex("^[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$")

    /**
     * xhttptunnel v6 requires a 32-byte PSK encoded as either 64 hex characters or
     * 43 canonical unpadded Base64URL characters (256 bits => last char in [AEIMQUYcgkosw048]).
     */
    fun isXhttpPsk(value: String): Boolean =
        xhttpPskHexPattern.matches(value) || xhttpPskBase64UrlPattern.matches(value)

    /**
     * Human-readable errors for a profile that is about to be stored.
     *
     * Only xhttp profiles are checked: [app.fjj.stun.service.VpnConfigBuilder] emits
     * these three keys exclusively for `TUNNEL_TYPE_XHTTP`, so stale values left on
     * other tunnel types are inert and must not block an otherwise valid save.
     */
    fun errorsOf(profile: Profile): List<String> {
        val out = mutableListOf<String>()
        when (profile.iconType) {
            Profile.ICON_TYPE_DEFAULT -> if (profile.iconValue.isNotEmpty()) {
                out += "iconValue: must be empty for the default icon"
            }
            Profile.ICON_TYPE_EMOJI -> if (!isValidEmoji(profile.iconValue)) {
                out += "iconValue: emoji must contain 1..16 code points and no control characters"
            }
            Profile.ICON_TYPE_IMAGE -> if (!isValidIconHash(profile.iconValue)) {
                out += "iconValue: image reference must be a 64-character SHA-256 hex digest"
            }
            Profile.ICON_TYPE_URL -> if (!isSafeAppearanceUrl(profile.iconValue)) {
                out += "iconUrl: expected a public HTTPS image URL"
            }
            else -> out += "iconType: unsupported icon type"
        }
        when (profile.backgroundType) {
            Profile.BACKGROUND_TYPE_DEFAULT -> Unit
            Profile.BACKGROUND_TYPE_SOLID -> if (!isValidHexColor(profile.backgroundColor)) {
                out += "backgroundColor: expected #RRGGBB"
            }
            Profile.BACKGROUND_TYPE_GRADIENT -> {
                if (!isValidHexColor(profile.backgroundColor) || !isValidHexColor(profile.backgroundColorEnd)) {
                    out += "backgroundColor/backgroundColorEnd: expected #RRGGBB"
                }
                if (profile.backgroundGradientAngle !in 0..360) out += "backgroundGradientAngle: expected 0..360"
            }
            Profile.BACKGROUND_TYPE_IMAGE -> if (!isValidIconHash(profile.backgroundImageHash)) {
                out += "backgroundImageHash: expected a 64-character SHA-256 hex digest"
            }
            Profile.BACKGROUND_TYPE_URL -> if (!isSafeAppearanceUrl(profile.backgroundImageHash)) {
                out += "backgroundImageUrl: expected a public HTTPS image URL"
            }
            else -> out += "backgroundType: unsupported background type"
        }
        if (!profile.backgroundFocusX.isFinite() || profile.backgroundFocusX !in 0f..1f) out += "backgroundFocusX: expected 0..1"
        if (!profile.backgroundFocusY.isFinite() || profile.backgroundFocusY !in 0f..1f) out += "backgroundFocusY: expected 0..1"
        if (!isOutboundNetworkMode(profile.outboundNetworkMode)) {
            out += "outboundNetworkMode: expected auto, cellular, wifi, ethernet, or usb"
        }
        if (profile.isTcpTunnelType() && !isEcmpRaceCount(profile.ecmpRaceCount.toString())) {
            out += "ecmpRaceCount: must be 0..$ECMP_RACE_MAX_COUNT (0/1 = off, 2..$ECMP_RACE_MAX_COUNT = enabled)"
        }
        if (profile.tunnelType != Profile.TUNNEL_TYPE_XHTTP) return out
        if (!isXhttpPadding(profile.xhttpPadding)) {
            out += "xhttpPadding: use 400-600, BELOW:MIN-MAX bands, off, or leave blank"
        }
        if (!isXhttpWindowSizeMB(profile.xhttpWindowSizeMB.toString())) {
            out += "xhttpWindowSizeMB: must be 0 or 1..$XHTTP_WINDOW_MAX_MB"
        }
        if (!isXhttpMaxConns(profile.xhttpMaxConns.toString())) {
            out += "xhttpMaxConns: must be 0 or a positive integer"
        }
        if (!isXhttpMaxConcurrentPollRequests(profile.xhttpMaxConcurrentPollRequests.toString())) {
            out += "xhttpMaxConcurrentPollRequests: must be 0 or 1..$XHTTP_MAX_CONCURRENT_POLL_REQUESTS_MAX"
        }
        return out
    }

    /**
     * Last-resort normalization before a write.
     *
     * Rejecting here would abort an entire batch import / backup restore because of
     * one bad legacy node, so instead illegal values fall back to the SDK defaults
     * (empty padding rule, 0 = SDK default for both numeric fields). Interactive
     * editors call [errorsOf] first and report a precise error to the user.
     *
     * Returns the original instance when nothing needs fixing, avoiding needless copies.
     */
    fun sanitize(profile: Profile): Profile {
        val iconValid = when (profile.iconType) {
            Profile.ICON_TYPE_DEFAULT -> profile.iconValue.isEmpty()
            Profile.ICON_TYPE_EMOJI -> isValidEmoji(profile.iconValue)
            Profile.ICON_TYPE_IMAGE -> isValidIconHash(profile.iconValue)
            Profile.ICON_TYPE_URL -> isSafeAppearanceUrl(profile.iconValue)
            else -> false
        }
        val cleanedIcon = if (iconValid) profile else profile.copy(
            iconType = Profile.ICON_TYPE_DEFAULT,
            iconValue = ""
        )
        val backgroundValid = when (cleanedIcon.backgroundType) {
            Profile.BACKGROUND_TYPE_DEFAULT -> true
            Profile.BACKGROUND_TYPE_SOLID -> isValidHexColor(cleanedIcon.backgroundColor)
            Profile.BACKGROUND_TYPE_GRADIENT -> isValidHexColor(cleanedIcon.backgroundColor) &&
                isValidHexColor(cleanedIcon.backgroundColorEnd) && cleanedIcon.backgroundGradientAngle in 0..360
            Profile.BACKGROUND_TYPE_IMAGE -> isValidIconHash(cleanedIcon.backgroundImageHash)
            Profile.BACKGROUND_TYPE_URL -> isSafeAppearanceUrl(cleanedIcon.backgroundImageHash)
            else -> false
        }
        val cleanedBackground = when {
            !backgroundValid -> cleanedIcon.copy(
                backgroundType = Profile.BACKGROUND_TYPE_DEFAULT,
                backgroundImageHash = ""
            )
            cleanedIcon.backgroundType !in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL) && cleanedIcon.backgroundImageHash.isNotEmpty() ->
                cleanedIcon.copy(backgroundImageHash = "")
            else -> cleanedIcon
        }
        val focusX = if (cleanedBackground.backgroundType == Profile.BACKGROUND_TYPE_URL) 0.5f
            else cleanedBackground.backgroundFocusX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
        val focusY = if (cleanedBackground.backgroundType == Profile.BACKGROUND_TYPE_URL) 0.5f
            else cleanedBackground.backgroundFocusY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
        val outboundNetworkMode = cleanedBackground.outboundNetworkMode
            ?.let { Profile.normalizeOutboundNetworkMode(it) }
            ?.takeIf { it in ProfileFields.OUTBOUND_NETWORK_MODES }
            ?: Profile.OUTBOUND_NETWORK_AUTO
        val ecmpRaceCount = if (isEcmpRaceCount(cleanedBackground.ecmpRaceCount.toString())) {
            cleanedBackground.ecmpRaceCount
        } else 0
        val cleaned = if (
            focusX != cleanedBackground.backgroundFocusX ||
            focusY != cleanedBackground.backgroundFocusY ||
            outboundNetworkMode != cleanedBackground.outboundNetworkMode ||
            ecmpRaceCount != cleanedBackground.ecmpRaceCount
        ) {
            cleanedBackground.copy(
                backgroundFocusX = focusX,
                backgroundFocusY = focusY,
                outboundNetworkMode = outboundNetworkMode,
                ecmpRaceCount = ecmpRaceCount,
            )
        } else cleanedBackground
        if (cleaned.tunnelType != Profile.TUNNEL_TYPE_XHTTP) return cleaned
        val padding = if (isXhttpPadding(cleaned.xhttpPadding)) cleaned.xhttpPadding else ""
        val window = if (isXhttpWindowSizeMB(cleaned.xhttpWindowSizeMB.toString())) cleaned.xhttpWindowSizeMB else 0
        val conns = if (isXhttpMaxConns(cleaned.xhttpMaxConns.toString())) cleaned.xhttpMaxConns else 0
        val pollReqs = if (isXhttpMaxConcurrentPollRequests(cleaned.xhttpMaxConcurrentPollRequests.toString())) {
            cleaned.xhttpMaxConcurrentPollRequests
        } else 0
        return if (padding == cleaned.xhttpPadding &&
            window == cleaned.xhttpWindowSizeMB &&
            conns == cleaned.xhttpMaxConns &&
            pollReqs == cleaned.xhttpMaxConcurrentPollRequests
        ) {
            cleaned
        } else {
            cleaned.copy(
                xhttpPadding = padding,
                xhttpWindowSizeMB = window,
                xhttpMaxConns = conns,
                xhttpMaxConcurrentPollRequests = pollReqs,
            )
        }
    }

    fun isValidHexColor(value: String): Boolean =
        Regex("^#[0-9a-fA-F]{6}$").matches(value)

    fun isValidEmoji(value: String): Boolean {
        if (value.isBlank() || value.length > 64) return false
        if (value.codePointCount(0, value.length) !in 1..16) return false
        val hasKeycap = value.contains('\u20E3')
        var offset = 0
        var hasEmojiSymbol = false
        while (offset < value.length) {
            val codePoint = value.codePointAt(offset)
            if (Character.isISOControl(codePoint)) return false
            val emojiSymbol = codePoint in 0x1F000..0x1FAFF ||
                codePoint in 0x2600..0x27BF ||
                codePoint in 0x2300..0x23FF ||
                codePoint in 0x2B00..0x2BFF ||
                codePoint == 0x00A9 || codePoint == 0x00AE ||
                codePoint == 0x2122 || codePoint == 0x3030 ||
                codePoint == 0x303D
            val sequenceControl = codePoint == 0x200D || codePoint == 0xFE0E ||
                codePoint == 0xFE0F || codePoint == 0x20E3 ||
                codePoint in 0xE0020..0xE007F
            val keycapBase = hasKeycap &&
                (codePoint in 0x30..0x39 || codePoint == '#'.code || codePoint == '*'.code)
            if (!emojiSymbol && !sequenceControl && !keycapBase) return false
            if (emojiSymbol) hasEmojiSymbol = true
            offset += Character.charCount(codePoint)
        }
        return hasEmojiSymbol || hasKeycap
    }

    fun isSafeAppearanceUrl(value: String): Boolean =
        value.length in 1..2048 && SubscriptionAppearanceManager.isSafeImageUrl(value)

    fun isValidIconHash(value: String): Boolean =
        value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }
}
