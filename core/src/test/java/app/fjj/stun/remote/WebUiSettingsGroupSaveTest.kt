package app.fjj.stun.remote

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression guards for per-card WebUI saves and TV focus bounds. */
class WebUiSettingsGroupSaveTest {
    private fun readAsset(path: String): String {
        val candidates = listOf(
            File(path),
            File("core/$path"),
            File("../$path"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("Cannot find $path: ${candidates.map { it.absolutePath }}")
    }

    private val html by lazy { readAsset("src/main/assets/web/index.html") }
    private val js by lazy { readAsset("src/main/assets/web/app.js") }

    @Test
    fun `each independently persisted settings card has its own save action`() {
        for (group in listOf("core", "udpgw", "geodata", "notifications", "auth", "mcp", "socks5")) {
            assertTrue("Missing save button for $group", html.contains("data-settings-save-group=\"$group\""))
            assertTrue("Save button for $group is not wired", html.contains("saveSettingsGroup('$group')"))
        }
        assertTrue("WebDAV keeps its dedicated save action", html.contains("id=\"t-btn-webdav-save\""))
        assertTrue("App split keeps its dedicated save action", html.contains("onclick=\"saveAppFilter()\""))
        assertTrue("The save-all action must remain available", html.contains("onclick=\"saveAllSettings()\""))
    }

    @Test
    fun `group save payloads are scoped and do not overwrite unrelated settings`() {
        val groupsStart = js.indexOf("const SETTINGS_GROUP_FIELDS = {")
        assertTrue("Missing settings group field map", groupsStart >= 0)
        val groupsEnd = js.indexOf("\n};", groupsStart)
        assertTrue("Settings group field map is not closed", groupsEnd > groupsStart)
        val groups = js.substring(groupsStart, groupsEnd)
        val expected = mapOf(
            "core" to listOf("serviceMode", "logLevel", "remoteDns", "localDns"),
            "udpgw" to listOf("udpgwVersion", "udpgwAddr", "udpMaxSessions", "udpIdleTimeoutSec"),
            "geodata" to listOf("geositeDirect", "geoipDirect", "geositeUrl", "geoipUrl", "updateInterval"),
            "notifications" to listOf("showNotificationSpeed"),
            "auth" to listOf("authMode", "customToken"),
            "mcp" to listOf("mcpServerEnabled", "mcpServerPort", "mcpAuthMode", "mcpAuthSecret"),
            "socks5" to listOf("socks5AuthUser", "socks5AuthPass"),
        )
        for ((group, fields) in expected) {
            assertTrue("Missing field group $group", Regex("""(?m)^  $group: \\[""").containsMatchIn(groups))
            for (field in fields) assertTrue("$group does not include $field", groups.contains("'$field'"))
        }
        assertTrue("Group save must build a new scoped payload", js.contains("const payload = {};"))
        assertTrue("Group save must submit only selected fields", js.contains("payload[key] = all[key]"))
        assertTrue("Global save must still submit the complete payload", js.contains("submitSettingsPayload(buildSettingsPayload())"))
    }

    @Test
    fun `new save button and result messages are translated in all six locales`() {
        val start = js.indexOf("const I18N = {")
        val end = js.indexOf("\n};", start)
        assertTrue("Missing I18N dictionary", start >= 0 && end > start)
        val dictionary = js.substring(start, end)
        for (key in listOf("btn_save_group", "settings_group_save_success", "socks5_auth_pair_required")) {
            val count = Regex("""(?m)^    $key:""").findAll(dictionary).count()
            assertEquals("$key must exist in all six locales", 6, count)
        }
        assertTrue("Language changes must refresh grouped save labels",
            js.contains("querySelectorAll('[data-settings-save-group]')"))
    }

    @Test
    fun `TV focused node has unclipped ancestors and reserved scale margins`() {
        val layout = readAsset("tv/src/main/res/layout/activity_main.xml")
        val item = readAsset("tv/src/main/res/layout/item_profile_tv.xml")
        val adapter = readAsset("tv/src/main/java/app/fjj/stun/tv/ProfileAdapterTV.kt")
        assertTrue("Root must not clip scaled focus items", layout.contains("android:clipChildren=\"false\""))
        val rv = layout.substringAfter("android:id=\"@+id/rvProfiles\"").substringBefore("/>")
        assertTrue("RecyclerView must not clip its children", rv.contains("android:clipChildren=\"false\""))
        assertTrue("RecyclerView must reserve horizontal focus space", rv.contains("android:paddingStart=\"20dp\"") && rv.contains("android:paddingEnd=\"20dp\""))
        assertTrue("Node cards need vertical separation for focus elevation", item.contains("android:layout_marginVertical=\"8dp\""))
        assertTrue("Focus scale should remain within reserved bounds", adapter.contains("1.025f") && !adapter.contains("1.06f"))
    }
}
