package app.fjj.stun.repo

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProfileIconI18nTest {
    private val locales = listOf(
        "values", "values-de", "values-fr", "values-ja", "values-zh-rCN", "values-zh-rTW"
    )
    private val requiredKeys = listOf(
        "profile_icon", "profile_icon_change", "profile_icon_default",
        "profile_icon_emoji", "profile_icon_image", "profile_icon_use_default",
        "profile_icon_emoji_title", "profile_icon_emoji_hint",
        "profile_icon_invalid_emoji", "profile_icon_emoji_selected",
        "profile_icon_image_selected", "profile_icon_import_failed"
    )

    @Test
    fun everySupportedLocaleHasAllProfileIconStrings() {
        for (locale in locales) {
            val file = listOf(
                File("src/main/res/$locale/strings.xml"),
                File("core/src/main/res/$locale/strings.xml")
            ).firstOrNull { it.isFile } ?: error("Missing strings for $locale")
            val xml = file.readText()
            for (key in requiredKeys) {
                assertTrue("$locale is missing $key", xml.contains("name=\"$key\""))
            }
        }
    }
}
