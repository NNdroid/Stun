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
            assertTrue("Missing field group $group", Regex("""(?m)^  $group: \[""").containsMatchIn(groups))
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
        assertTrue("Focused cards must remain keyboard/remote focusable", item.contains("android:focusable=\"true\""))
        assertTrue("Focus hint must reserve row height instead of reflowing the grid", item.contains("android:visibility=\"invisible\""))
        assertTrue("Focus state must animate scale and elevation", adapter.contains("1.035f") && adapter.contains("translationZ"))
        assertTrue("Recycled holders must cancel and reset selected-badge animations", adapter.contains("holder.tvSelectedBadge.animate().cancel()") && adapter.contains("holder.boundSelected = null"))
        assertTrue("Adapter must remember the last focused profile", adapter.contains("lastFocusedProfileId"))
        assertTrue("New holders must read current grid spans from the attached RecyclerView", adapter.contains("attachedRecyclerView?.layoutManager"))
        assertTrue("First grid column must have a deterministic LEFT exit", adapter.contains("nextFocusLeftId") && adapter.contains("R.id.btnConnect"))
        assertTrue("D-pad grid boundary must respect RTL layout", adapter.contains("View.LAYOUT_DIRECTION_RTL"))
        assertTrue("Visible cards must refresh LEFT targets when grid columns change", adapter.contains("refreshFocusBoundaries") && activityHasGridResizeRefresh())
        assertTrue("Click handling must delegate selection to the Activity", adapter.contains("onProfileClick(profile)") && !adapter.contains("selectedId = profile.id"))
        assertTrue("Focus scale should remain within reserved bounds", adapter.contains("1.035f") && !adapter.contains("1.06f"))

        val activity = readAsset("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
        assertTrue("RecyclerView focus must be forwarded to its descendants", activity.contains("ViewGroup.FOCUS_AFTER_DESCENDANTS"))
        assertTrue("Returning from the options drawer must focus a node card, not the RecyclerView", activity.contains("focusProfileCard("))
        assertTrue("Delete confirmation must suppress drawer-close focus stealing", activity.contains("hideOptionsSidebar(restoreFocus = false)") && activity.contains("dialog.setOnDismissListener"))
        assertTrue("Drawer and dialog dismissal must sequence focus restoration", activity.contains("optionsDrawerClosing") && activity.contains("restoreNodeFocusAfterDrawerClose"))
        assertTrue("Closing modal overlay must release focus and input before restoring the node", activity.contains("binding.sidebarDimOverlay.isFocusable = false") && activity.contains("binding.sidebarDimOverlay.isClickable = false"))
        assertTrue("Off-screen cards must regain focus after RecyclerView completes layout", activity.contains("OnChildAttachStateChangeListener"))
        assertTrue("Repeated focus restoration must replace stale attach listeners", activity.contains("pendingProfileFocusListener"))
        assertTrue("An emptied node list must return focus to a usable action", activity.contains("else binding.btnConnect.requestFocus()"))
        assertTrue("List diff commits must restore the previously focused node", activity.contains("adapter.submitList(profiles) {"))
        assertTrue("A timed-out stop must abort rather than start the old node again", activity.contains("Aborting node switch") && activity.contains("if (isVpnBusy())"))
        assertTrue("Remote selection must wait for stop before committing the new node", activity.contains("awaitDisconnectedThenStart(profileId)"))
        assertTrue("Out-of-order IO reads must not overwrite the newest selected-node title", activity.contains("selectedNodeUiGeneration") && activity.contains("generation != selectedNodeUiGeneration"))
        assertTrue("Deleting the active node must stop VPN before removing it", activity.contains("deletingActiveProfile && isVpnBusy()") && activity.contains("ProfileManager.deleteProfile(this@MainActivity, profile)"))
        assertTrue("Deleting a selected node must repair the persisted selection", activity.contains("handleProfileDeleted(profile.id)") && activity.contains("clearSelectedProfileId"))
        assertTrue("Startup must repair a selected ID deleted while the TV Activity was stopped", activity.contains("profiles.none { it.id == storedSelectedId }"))
        assertTrue("A remotely deleted active node must be stopped before selection is repaired", activity.contains("selectedProfileWasDeleted && isVpnBusy()") && activity.contains("stopVpn()"))
        assertTrue("Held MENU/DELETE keys must not open repeated dialogs", activity.contains("event?.repeatCount ?: 0") && activity.contains("if ((event?.repeatCount ?: 0) > 0) return true"))
        val settings = readAsset("core/src/main/java/app/fjj/stun/repo/SettingsManager.kt")
        assertTrue("Settings must support clearing a deleted selected profile", settings.contains("fun clearSelectedProfileId"))
    }

    private fun activityHasGridResizeRefresh(): Boolean =
        readAsset("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
            .contains("adapter.refreshFocusBoundaries(binding.rvProfiles)")

    @Test
    fun `TV node-switch timeout feedback is translated in every supported locale`() {
        val locales = listOf("", "-de", "-fr", "-ja", "-zh-rCN", "-zh-rTW")
        for (locale in locales) {
            val path = "core/src/main/res/values${locale}/strings.xml"
            assertTrue("Missing tv_vpn_stop_timeout in $path",
                readAsset(path).contains("name=\"tv_vpn_stop_timeout\""))
        }
    }
}
