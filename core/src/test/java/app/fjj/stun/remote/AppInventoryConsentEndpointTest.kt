package app.fjj.stun.remote

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInventoryConsentEndpointTest {
    private fun source(path: String): String {
        var directory = File(System.getProperty("user.dir") ?: ".")
        repeat(8) {
            val candidate = File(directory, path)
            if (candidate.isFile) return candidate.readText()
            directory = directory.parentFile ?: return@repeat
        }
        error("Missing repository source: $path")
    }

    @Test
    fun webUiChecksConsentBeforeEnumeratingInstalledPackages() {
        val webServer = source("core/src/main/java/app/fjj/stun/remote/WebServer.kt")
        val route = webServer.substringAfter("get(\"/api/apps\")")
            .substringBefore("post(\"/api/apps/save\")")
        val consentCheck = route.indexOf("AppInventoryConsent.hasAccepted")
        val inventoryRead = route.indexOf("loadInstalledAppsMeta")
        assertTrue("WebUI app-list endpoint must enforce consent", consentCheck >= 0)
        assertTrue("Consent must be checked before reading installed apps", inventoryRead > consentCheck)

        val iconRoute = webServer.substringAfter("get(\"/api/app-icon\")")
            .substringBefore("get(\"/api/apps\")")
        assertTrue("WebUI app-icon endpoint must enforce consent", iconRoute.contains("AppInventoryConsent.hasAccepted"))
    }

    @Test
    fun mcpToolChecksConsentBeforeEnumeratingInstalledApplications() {
        val mcpServer = source("core/src/main/java/app/fjj/stun/remote/StunMcpServer.kt")
        val tool = mcpServer.substringAfter("\"get_app_filter_list\" ->")
            .substringBefore("\"set_app_filter\" ->")
        val consentCheck = tool.indexOf("AppInventoryConsent.hasAccepted")
        val inventoryRead = tool.indexOf("getInstalledApplications")
        assertTrue("MCP app-list tool must enforce consent", consentCheck >= 0)
        assertTrue("Consent must be checked before reading installed apps", inventoryRead > consentCheck)
    }
}
