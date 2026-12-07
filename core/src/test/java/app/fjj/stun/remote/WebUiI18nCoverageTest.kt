package app.fjj.stun.remote

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the browser WebUI translation contract.
 *
 * A locale can contain every dictionary key while the page still displays the
 * source-language fallback because a DOM node, option, or placeholder is not
 * connected to applyI18n(). These checks cover both dictionary parity and the
 * binding layer that actually puts translated strings on screen.
 */
class WebUiI18nCoverageTest {

    private fun asset(name: String): String {
        val candidates = listOf(
            File("src/main/assets/web/$name"),
            File("core/src/main/assets/web/$name"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find WebUI asset $name: ${candidates.map { it.absolutePath }}")
    }

    private val appJs by lazy { asset("app.js") }
    private val indexHtml by lazy { asset("index.html") }
    private val styleCss by lazy { asset("style.css") }

    private val locales = listOf("zh-CN", "zh-TW", "en", "ja", "de", "fr")

    private fun i18nRegion(): String {
        val start = appJs.indexOf("const I18N = {")
        assertTrue("app.js is missing const I18N", start >= 0)
        val end = appJs.indexOf("\n};", start)
        assertTrue("I18N dictionary is not closed", end > start)
        return appJs.substring(start, end)
    }

    private fun localeBlocks(): Map<String, String> {
        val region = i18nRegion()
        val markers = Regex("""(?m)^  '(zh-CN|zh-TW|en|ja|de|fr)': \{$""")
            .findAll(region).toList()
        assertEquals("The WebUI must define exactly six supported locale blocks", locales.size, markers.size)
        return markers.mapIndexed { index, marker ->
            val end = markers.getOrNull(index + 1)?.range?.first ?: region.length
            marker.groupValues[1] to region.substring(marker.range.last + 1, end)
        }.toMap()
    }

    private fun keys(block: String): List<String> =
        Regex("""(?m)^\s*([A-Za-z][A-Za-z0-9_]*)\s*:""")
            .findAll(block).map { it.groupValues[1] }.toList()

    private fun applyI18nRegion(): String {
        val start = appJs.indexOf("function applyI18n()")
        assertTrue("app.js is missing applyI18n()", start >= 0)
        val end = appJs.indexOf("\nfunction ", start + 20)
        assertTrue("Cannot find the end of applyI18n()", end > start)
        return appJs.substring(start, end)
    }

    @Test
    fun `all six locales expose the same unique translation keys`() {
        val blocks = localeBlocks()
        val keySets = blocks.mapValues { (_, block) -> keys(block) }
        val baseline = keySets.getValue("zh-CN").toSet()
        assertTrue("zh-CN contains duplicate keys", keySets.getValue("zh-CN").size == baseline.size)
        for (locale in locales) {
            val localeKeys = keySets.getValue(locale)
            assertEquals("$locale contains duplicate translation keys", localeKeys.size, localeKeys.toSet().size)
            assertEquals("$locale has missing or extra translation keys", baseline, localeKeys.toSet())
        }
    }

    @Test
    fun `every literal t call resolves in every locale`() {
        val allKeys = localeBlocks().mapValues { (_, block) -> keys(block).toSet() }
        val start = appJs.indexOf("\n};", appJs.indexOf("const I18N = {")) + 3
        val code = appJs.substring(start)
        val referenced = Regex("""\bt\(\s*['"]([A-Za-z0-9_]+)['"]""")
            .findAll(code).map { it.groupValues[1] }.toSet()
        val missing = locales.flatMap { locale ->
            referenced.filterNot { it in allKeys.getValue(locale) }.map { "$locale:$it" }
        }
        assertTrue("These literal t() references have no translation: $missing", missing.isEmpty())
    }

    @Test
    fun `local SOCKS5 card text and placeholders are fully bound`() {
        val apply = applyI18nRegion()
        val bindings = mapOf(
            "t-settings-socks5-title" to "socks5_auth_title",
            "t-desc-socks5-auth" to "socks5_auth_desc",
            "t-label-socks5-user" to "socks5_auth_user_label",
            "t-label-socks5-pass" to "socks5_auth_pass_label",
            "input-socks5-auth-user" to "socks5_auth_user_placeholder",
            "input-socks5-auth-pass" to "socks5_auth_pass_placeholder",
            "btn-socks5-auth-regen" to "btn_socks5_auth_regen",
        )
        for ((id, key) in bindings) {
            assertTrue("index.html is missing $id", indexHtml.contains("id=\"$id\""))
            assertTrue("applyI18n does not bind $id to $key", apply.contains("'$id'") && apply.contains("t('$key')"))
            assertTrue("Translation key $key is absent", keys(i18nRegion()).contains(key))
        }
    }

    @Test
    fun `connection tracking domain note is localized and bound`() {
        val apply = applyI18nRegion()
        assertTrue("index.html is missing the domain provenance note", indexHtml.contains("id=\"t-conntrack-domain-note\""))
        assertTrue("applyI18n does not bind the domain provenance note", apply.contains("t('conntrack_domain_note')"))
        val allKeys = localeBlocks().mapValues { (_, block) -> keys(block).toSet() }
        for (locale in locales) {
            assertTrue("$locale is missing conntrack_domain_note", "conntrack_domain_note" in allKeys.getValue(locale))
            assertTrue("$locale is missing conntrack_load_failed", "conntrack_load_failed" in allKeys.getValue(locale))
        }
    }

    @Test
    fun `connection geo labels country code ASN and attribution are localized`() {
        val apply = applyI18nRegion()
        assertTrue("index.html is missing the GeoIP explanation", indexHtml.contains("id=\"t-conntrack-geo-note\""))
        assertTrue("applyI18n does not bind the GeoIP explanation", apply.contains("t('conntrack_geo_note')"))
        assertTrue("TV connection renderer must generate a semantic country flag from its ISO code", appJs.contains("countryLabel") && appJs.contains("countryFlag") && appJs.contains("0x1F1E6"))
        assertTrue("TV connection renderer must display ASN details", appJs.contains("asnOrganization"))
        assertTrue("TV connection renderer must link DB-IP attribution", appJs.contains("https://db-ip.com/"))
        val required = listOf(
            "conntrack_geo_note", "conntrack_geo_site", "conntrack_geo_ip",
            "conntrack_geo_asn", "conntrack_geo_asn_pending", "conntrack_geo_asn_source",
        )
        val allKeys = localeBlocks().mapValues { (_, block) -> keys(block).toSet() }
        for (locale in locales) {
            for (key in required) {
                assertTrue("$locale is missing $key", key in allKeys.getValue(locale))
            }
        }
    }

    private fun appSource(path: String): String {
        val candidates = listOf(
            File("../app/src/main/$path"),
            File("app/src/main/$path"),
            File("../../app/src/main/$path"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find Android source $path: $candidates")
    }

    private fun containsEmoji(value: String): Boolean =
        value.codePoints().toArray().any { codePoint ->
            codePoint in 0x1F000..0x1FAFF || codePoint in 0x2600..0x27BF
        }

    private fun androidActiveConnectionStrings(path: String): Map<String, String> {
        val candidates = listOf(
            File("../app/src/main/res/$path"),
            File("app/src/main/res/$path"),
            File("../../app/src/main/res/$path"),
        )
        val source = candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find Android active connection strings: $candidates")
        return Regex("""<string name="([^"]+)">([\s\S]*?)</string>""")
            .findAll(source)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun `Android active connection strings are complete in all six locales`() {
        val paths = listOf(
            "values/strings_active_connections.xml",
            "values-zh-rCN/strings_active_connections.xml",
            "values-zh-rTW/strings_active_connections.xml",
            "values-ja/strings_active_connections.xml",
            "values-de/strings_active_connections.xml",
            "values-fr/strings_active_connections.xml",
        )
        val translations = paths.associateWith(::androidActiveConnectionStrings)
        val baseline = translations.values.first().keys
        for ((path, values) in translations) {
            assertEquals("$path has missing or extra active connection strings", baseline, values.keys)
        }
        for ((path, values) in translations) {
            for ((key, value) in values) {
                assertFalse("$path:$key must use text only; icons belong in drawable resources", containsEmoji(value))
            }
        }
        val summaryLayout = appSource("res/layout/fragment_active_connections.xml")
        val rowLayout = appSource("res/layout/item_active_connection.xml")
        for (icon in listOf("ic_shield_outline", "ic_menu_connections", "ic_download_arrow", "ic_upload_arrow", "ic_traffic")) {
            assertTrue("summary layout is missing standalone icon $icon", summaryLayout.contains("@drawable/$icon"))
        }
        for (icon in listOf("ic_clock_outline", "ic_location_pin", "ic_network_nodes", "ic_database", "ic_domain_globe", "ic_info_outline")) {
            assertTrue("connection row layout is missing standalone icon $icon", rowLayout.contains("@drawable/$icon"))
        }
        val fragment = appSource("java/app/fjj/stun/ui/ActiveConnectionsFragment.kt")
        assertTrue("country flags remain a semantic location marker", fragment.contains("toCountryFlagEmoji"))
        assertTrue("country code is normalized before generating the country flag", fragment.contains("countryLabel") && fragment.contains("countryFlag"))
    }

    @Test
    fun `WebUI active connection headings contain text only and receive separate icons`() {
        val keys = setOf(
            "stat_active_conns", "stat_total_conns", "stat_route_hit_rate",
            "conntrack_title", "domain_ranking_title", "btn_refresh",
            "btn_page_first", "btn_page_prev", "btn_page_next", "btn_page_last",
            "conntrack_geo_site", "conntrack_geo_ip", "conntrack_geo_approx",
            "conntrack_geo_unavailable", "conntrack_geo_asn", "conntrack_geo_asn_pending",
            "conntrack_geo_asn_source",
        )
        val localizedLines = appJs.lineSequence().filter { line ->
            keys.any { key -> Regex("""^\s*$key:\s*'""").containsMatchIn(line) }
        }.toList()
        assertEquals("All six locales must provide all seventeen connection labels", 102, localizedLines.size)
        for (line in localizedLines) {
            assertFalse("WebUI active connection labels must not contain emoji: $line", containsEmoji(line))
        }
        for (id in listOf("t-stat-active-conns", "t-stat-total-conns", "t-stat-route-hit-rate", "t-conntrack-title", "t-domain-ranking-title", "t-btn-refresh-conns", "t-btn-page-first", "t-btn-page-prev", "t-btn-page-next", "t-btn-page-last")) {
            assertTrue("WebUI label $id must be rebound with a separate icon", appJs.contains("setConnectionLabel('$id'"))
        }
        val activeTabStart = indexHtml.indexOf("id=\"tab-conntrack\"")
        val activeTabEnd = indexHtml.indexOf("</section>", activeTabStart)
        assertTrue("active connection tab is missing", activeTabStart >= 0 && activeTabEnd > activeTabStart)
        assertFalse("active connection static labels must not contain emoji", containsEmoji(indexHtml.substring(activeTabStart, activeTabEnd)))
    }

    @Test
    fun `TV connection rows expose accessible semantic icons`() {
        val start = appJs.indexOf("function renderConnections()")
        val end = appJs.indexOf("\nfunction renderDomainActivity", start)
        assertTrue("renderConnections is missing", start >= 0 && end > start)
        val renderer = appJs.substring(start, end)
        for (icon in listOf("connectionIconSvg('globe')", "connectionIconSvg('route')", "connectionIconSvg('upload')", "connectionIconSvg('download')", "connectionIconSvg('clock')", "connectionIconSvg('building')", "connectionIconSvg('database')", "connectionIconSvg('pin')")) {
            assertTrue("TV connection rows are missing vector icon $icon", renderer.contains(icon))
        }
        assertFalse("TV connection rows must not use decorative emoji glyphs", containsEmoji(renderer))
        assertTrue("country flags remain visible as semantic location markers", renderer.contains("countryFlag"))
        assertTrue("country flags expose their ISO code to accessibility services", renderer.contains("role=\"img\"") && renderer.contains("aria-label"))
        val iconHelperStart = appJs.indexOf("function connectionIconSvg")
        val iconHelperEnd = appJs.indexOf("\nfunction setConnectionLabel", iconHelperStart)
        assertTrue("connectionIconSvg helper is missing", iconHelperStart >= 0 && iconHelperEnd > iconHelperStart)
        val iconHelper = appJs.substring(iconHelperStart, iconHelperEnd)
        assertTrue("decorative SVGs must be hidden from assistive technology", iconHelper.contains("aria-hidden=\"true\""))
        assertTrue("decorative SVGs must not receive keyboard focus", iconHelper.contains("focusable=\"false\""))
    }

    @Test
    fun `connection tracking renderer escapes domain and address data`() {
        val start = appJs.indexOf("function renderConnections()")
        val end = appJs.indexOf("\nfunction renderDomainActivity", start)
        assertTrue("renderConnections is missing", start >= 0 && end > start)
        val renderer = appJs.substring(start, end)
        assertTrue("target hostname must be HTML-escaped", renderer.contains("escapeHtml(domain || host || rawTarget || '-')"))
        assertTrue("raw target address must be HTML-escaped", renderer.contains("escapeHtml(rawTarget)"))
        val domainsStart = appJs.indexOf("function renderDomainActivity")
        val domainsEnd = appJs.indexOf("\nasync function loadProfiles", domainsStart)
        assertTrue("renderDomainActivity is missing", domainsStart >= 0 && domainsEnd > domainsStart)
        val domainRenderer = appJs.substring(domainsStart, domainsEnd)
        assertTrue("domain ranking values must be assigned through textContent", domainRenderer.contains("nameNode.textContent = name"))
        assertTrue("domain ranking uses a separate decorative vector icon", domainRenderer.contains("iconNode.innerHTML = connectionIconSvg('globe')"))
        assertFalse("domain ranking must not use emoji glyphs", containsEmoji(domainRenderer))
        assertTrue("domain ranking must not interpolate untrusted names into HTML", !domainRenderer.contains("innerHTML") || domainRenderer.contains("escapeHtml(t('no_domain_activity'))"))
    }

    @Test
    fun `all visible select options with localized labels are rebound on language change`() {
        val apply = applyI18nRegion()
        val optionIds = listOf(
            "opt-log-all",
            "opt-icmp-family-auto", "opt-icmp-family-v4", "opt-icmp-family-v6",
            "opt-icmp-mtu-probe", "opt-icmp-mtu-auto", "opt-icmp-mtu-fixed",
            "opt-udp-mtu-auto", "opt-udp-mtu-on", "opt-udp-mtu-off",
        )
        for (id in optionIds) {
            assertTrue("index.html is missing option id $id", indexHtml.contains("id=\"$id\""))
            assertTrue("applyI18n optionIds does not include $id", apply.contains("'$id'"))
        }
        assertTrue("applyI18n must derive option keys from option IDs", apply.contains("const key = id.replace(/-/g, '_')"))
    }

    @Test
    fun `DNS secret placeholders follow the selected locale`() {
        val apply = applyI18nRegion()
        assertTrue("DNS PSK placeholder is not localized", apply.contains("'edit-node-dns-psk': 'edit_dns_psk_placeholder'"))
        assertTrue("DNS marker placeholder is not localized", apply.contains("'edit-node-dns-marker': 'edit_dns_marker_placeholder'"))
        val required = listOf("edit_dns_psk_placeholder", "edit_dns_marker_placeholder")
        for (key in required) {
            for (locale in locales) {
                assertTrue("$locale is missing $key", keys(localeBlocks().getValue(locale)).contains(key))
            }
        }
    }

    private fun dbWebAsset(name: String): String {
        val candidates = listOf(
            File("../dbwebui/src/main/assets/dbweb/$name"),
            File("dbwebui/src/main/assets/dbweb/$name"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find DB WebUI asset $name: ${candidates.map { it.absolutePath }}")
    }

    @Test
    fun `DB WebUI theme tooltip is translated in all six locales`() {
        val js = dbWebAsset("app.js")
        for (key in listOf("theme_auto", "theme_light", "theme_dark")) {
            val count = Regex("""(?m)^\s*${key}\s*:""").findAll(js).count()
            assertEquals("$key must exist in all six DB WebUI locales", 6, count)
        }
        assertTrue("applyTheme must use translated theme labels", js.contains("btn.title = t(mode === 'auto'"))
        assertTrue("changing the DB WebUI language must refresh the theme tooltip",
            js.contains("applyI18n(); applyTheme(themeMode);"))
    }

    @Test
    fun `initial status and empty-state text is localized before API responses arrive`() {
        val apply = applyI18nRegion()
        val required = listOf(
            "vpn-text" to "vpn_disconnected",
            "stat-selected-node" to "stat_unselected",
            "stat-filter" to "stat_not_configured",
            "conns-page-info" to "pagination_info",
            "display-last-update" to "never_updated",
        )
        for ((id, key) in required) {
            assertTrue("applyI18n does not initialize $id", apply.contains("'$id'"))
            assertTrue("applyI18n does not translate $id with $key", apply.contains("t('$key'"))
        }
    }

    @Test
    fun `MCP authentication mode selects its own credential fields`() {
        val requiredFields = listOf(
            "mcp-auth-api-key-group", "input-mcp-api-key",
            "mcp-auth-basic-group", "input-mcp-basic-user", "input-mcp-basic-pass",
            "mcp-auth-oauth-group", "input-mcp-oauth-client-id", "input-mcp-oauth-client-secret"
        )
        requiredFields.forEach { id -> assertTrue("MCP field $id is missing", indexHtml.contains("id=\"$id\"")) }
        assertTrue("Changing the MCP auth mode must update the fields immediately", indexHtml.contains("onchange=\"updateMcpAuthFields()\""))

        val start = appJs.indexOf("function updateMcpAuthFields()")
        val end = appJs.indexOf("\n}", start)
        assertTrue("updateMcpAuthFields is missing", start >= 0 && end > start)
        val renderer = appJs.substring(start, end)
        assertTrue("API Key must be shown only for mode 1", renderer.contains("['mcp-auth-api-key-group', 1]"))
        assertTrue("Basic credentials must be shown only for mode 2", renderer.contains("['mcp-auth-basic-group', 2]"))
        assertTrue("OAuth credentials must be shown only for mode 3", renderer.contains("['mcp-auth-oauth-group', 3]"))
        assertTrue("Groups must be hidden when their mode is inactive", renderer.contains("group.hidden = !visible"))

        val payloadFields = listOf("mcpApiKey", "mcpBasicUser", "mcpBasicPass", "mcpOAuthClientId", "mcpOAuthClientSecret")
        payloadFields.forEach { key -> assertTrue("MCP payload is missing $key", appJs.contains("$key: document.getElementById")) }
        assertTrue("The MCP save group must persist every mode's credentials",
            appJs.contains("mcp: ['mcpServerEnabled', 'mcpServerPort', 'mcpAuthMode', 'mcpAuthSecret', 'mcpApiKey', 'mcpBasicUser', 'mcpBasicPass', 'mcpOAuthClientId', 'mcpOAuthClientSecret']"))
        assertTrue("Selected mode must be applied after settings load", appJs.contains("updateMcpAuthFields();"))

        val allKeys = localeBlocks().mapValues { (_, block) -> keys(block).toSet() }
        val localizedKeys = listOf(
            "label_mcp_api_key", "label_mcp_basic_user", "label_mcp_basic_pass",
            "label_mcp_oauth_client_id", "label_mcp_oauth_client_secret",
            "mcp_api_key_placeholder", "mcp_basic_user_placeholder", "mcp_basic_pass_placeholder",
            "mcp_oauth_client_id_placeholder", "mcp_oauth_client_secret_placeholder"
        )
        for (locale in locales) {
            localizedKeys.forEach { key -> assertTrue("$locale is missing $key", key in allKeys.getValue(locale)) }
        }
    }

    @Test
    fun `WebUI persists separate MCP credentials for API Key Basic and OAuth`() {
        val candidates = listOf(
            File("src/main/java/app/fjj/stun/remote/WebServer.kt"),
            File("core/src/main/java/app/fjj/stun/remote/WebServer.kt"),
        )
        val server = candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find WebServer.kt: $candidates")
        val getFields = listOf(
            "mcpApiKey" to "SettingsManager.getMcpApiKey(appContext)",
            "mcpBasicUser" to "SettingsManager.getMcpBasicUser(appContext)",
            "mcpBasicPass" to "SettingsManager.getMcpBasicPass(appContext)",
            "mcpOAuthClientId" to "SettingsManager.getMcpOAuthClientId(appContext)",
            "mcpOAuthClientSecret" to "SettingsManager.getMcpOAuthClientSecret(appContext)"
        )
        getFields.forEach { (key, getter) ->
            assertTrue("Settings API is missing $key", server.contains(key) && server.contains(getter))
        }
        val saveFields = listOf(
            "setMcpApiKey", "setMcpBasicUser", "setMcpBasicPass",
            "setMcpOAuthClientId", "setMcpOAuthClientSecret"
        )
        saveFields.forEach { setter -> assertTrue("MCP save path is missing $setter", server.contains("SettingsManager.$setter(appContext")) }
        assertTrue("Legacy clients must remain compatible", server.contains("mcpAuthSecret") && server.contains("mcpApiKey"))
    }

    @Test
    fun `SOCKS5 password supports accessible localized show and hide`() {
        assertTrue("SOCKS5 password must be masked by default", Regex("id=\"input-socks5-auth-pass\"[^>]*type=\"password\"").containsMatchIn(indexHtml))
        assertTrue("SOCKS5 password visibility button is missing", indexHtml.contains("id=\"btn-socks5-auth-toggle\"") && indexHtml.contains("onclick=\"toggleSocks5PasswordVisibility()\""))
        assertTrue("Password toggle must only switch input type", appJs.contains("input.type = input.type === 'password' ? 'text' : 'password'"))
        assertTrue("Password toggle must update its accessible label", appJs.contains("button.setAttribute('aria-label', label)"))
        val apply = applyI18nRegion()
        assertTrue("Password toggle label must refresh when locale changes", apply.contains("updateSocks5PasswordVisibility()"))
        val allKeys = localeBlocks().mapValues { (_, block) -> keys(block).toSet() }
        for (locale in locales) {
            assertTrue("$locale is missing show_password", "show_password" in allKeys.getValue(locale))
            assertTrue("$locale is missing hide_password", "hide_password" in allKeys.getValue(locale))
        }
    }

    @Test
    fun `saved SOCKS5 password is revealed only through authenticated no-store request`() {
        val candidates = listOf(
            File("src/main/java/app/fjj/stun/remote/WebServer.kt"),
            File("core/src/main/java/app/fjj/stun/remote/WebServer.kt"),
        )
        val server = candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find WebServer.kt: $candidates")
        val start = server.indexOf("get(\"/api/settings/socks5-auth/reveal\")")
        val end = server.indexOf("\n            post(\"/api/settings/save\")", start)
        assertTrue("Authenticated SOCKS5 reveal endpoint is missing", start >= 0 && end > start)
        val route = server.substring(start, end)
        assertTrue("SOCKS5 reveal endpoint must require the WebUI token", route.contains("call.checkToken(appContext)"))
        assertTrue("SOCKS5 plaintext response must not be cached", route.contains("HttpHeaders.CacheControl, \"no-store\""))
        assertTrue("SOCKS5 reveal endpoint must return the stored password", route.contains("SettingsManager.getSocks5AuthPass(appContext)"))
        assertTrue("WebUI must request the reveal endpoint only on explicit toggle", appJs.contains("/api/settings/socks5-auth/reveal?token="))
        val allKeys = localeBlocks().mapValues { (_, block) -> keys(block).toSet() }
        for (locale in locales) {
            assertTrue("$locale is missing socks5_auth_reveal_failed", "socks5_auth_reveal_failed" in allKeys.getValue(locale))
        }
    }

    @Test
    fun `profile appearance previews match card rendering and use circular icons`() {
        assertTrue("WebUI node icons must remain circular despite inline sizing", appJs.contains("border-radius:50%;overflow:hidden;font-size:21px"))
        assertTrue("WebUI card and preview must share the accessible image scrim", appJs.contains("rgba(0,0,0,.58)"))
        assertFalse("Preview pseudo-element must not darken solid/gradient cards", styleCss.contains(".edit-background-preview::after"))
        assertTrue("Card contrast must sample the rendered gradient instead of its midpoint", appJs.contains("getProfileBackgroundTextColor(bgColor, bgEnd, true)"))
        assertTrue("Editor preview must use the same contrast calculation", appJs.contains("getProfileBackgroundTextColor(start, end, type === 'gradient')"))
    }
}
