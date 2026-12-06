package app.fjj.stun.repo

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProfileIconRenderingCoverageTest {
    private fun source(path: String): String {
        val file = listOf(File(path), File("../$path")).firstOrNull { it.isFile }
            ?: error("Unable to locate source: $path")
        return file.readText()
    }

    @Test
    fun nativePhoneAndTvListsLoadCustomIcons() {
        assertTrue(source("app/src/main/java/app/fjj/stun/ui/ProfileAdapter.kt")
            .contains("ProfileIconManager.loadBitmap"))
        assertTrue(source("tv/src/main/java/app/fjj/stun/tv/ProfileAdapterTV.kt")
            .contains("ProfileIconManager.loadBitmap"))
        assertTrue(source("app/src/main/res/layout/item_profile.xml").contains("iv_avatar_image"))
        assertTrue(source("tv/src/main/res/layout/item_profile_tv.xml").contains("ivAvatarImage"))
    }

    @Test
    fun webUiLoadsIconsFromAuthenticatedImageEndpoint() {
        assertTrue(source("core/src/main/java/app/fjj/stun/remote/WebServer.kt")
            .contains("/api/profile-icons/{digest}"))
        val js = source("core/src/main/assets/web/app.js")
        assertTrue(js.contains("p.iconUrl"))
        assertTrue("The image URL must carry the WebUI authentication token", js.contains("?token="))
    }
}
