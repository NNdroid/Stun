package app.fjj.stun.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Source-level contracts for the Android TV launcher artwork and Play TV listing layout. */
class TvLauncherAssetsTest {
    private fun source(path: String): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(7) {
            val candidate = File(dir, path)
            if (candidate.isFile) return candidate
            dir = dir.parentFile ?: return@repeat
        }
        error("missing source file: $path")
    }

    private fun sourceDir(path: String): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(7) {
            val candidate = File(dir, path)
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile ?: return@repeat
        }
        error("missing source directory: $path")
    }

    private fun pathData(xml: String): List<String> =
        Regex("android:pathData=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toList()

    private fun gradientColors(xml: String): List<String> =
        Regex("android:color=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toList()

    @Test
    fun tvAdaptiveIconUsesTheSameVectorArtworkAsPhoneAndKeepsSafeZone() {
        val tvIcon = source("tv/src/main/res/mipmap-anydpi-v26/ic_launcher_tv.xml").readText()
        assertTrue(tvIcon.contains("<adaptive-icon"))
        assertTrue(tvIcon.contains("@drawable/ic_launcher_tv_background"))
        assertTrue(tvIcon.contains("@drawable/ic_launcher_tv_foreground"))

        val phoneForeground = source("app/src/main/res/drawable/ic_launcher_foreground.xml").readText()
        val tvForeground = source("tv/src/main/res/drawable/ic_launcher_tv_foreground.xml").readText()
        assertEquals("TV fox paths must match the phone icon", pathData(phoneForeground), pathData(tvForeground))
        assertEquals("TV fox gradient must match the phone icon", gradientColors(phoneForeground), gradientColors(tvForeground))
        assertTrue("108dp foreground must keep the fox inside the centered 72dp safe zone",
            tvForeground.contains("android:scaleX=\"0.75\"") &&
                tvForeground.contains("android:scaleY=\"0.75\""))

        val phoneBackground = source("app/src/main/res/drawable/ic_launcher_background.xml").readText()
        val tvBackground = source("tv/src/main/res/drawable/ic_launcher_tv_background.xml").readText()
        assertEquals(pathData(phoneBackground), pathData(tvBackground))
        assertEquals(gradientColors(phoneBackground), gradientColors(tvBackground))
    }

    @Test
    fun tvBannerIsARectangular16By9VectorWithAnOpaqueFullBleedBackground() {
        val banner = source("tv/src/main/res/drawable-xhdpi/tv_banner.xml").readText()
        assertTrue(banner.contains("<layer-list"))
        assertTrue(banner.contains("@drawable/tv_banner_background"))
        assertTrue(banner.contains("@drawable/tv_banner_foreground"))
        assertFalse("A TV banner must not inherit the adaptive-icon mask", banner.contains("<adaptive-icon"))

        val background = source("tv/src/main/res/drawable/tv_banner_background.xml").readText()
        val foreground = source("tv/src/main/res/drawable/tv_banner_foreground.xml").readText()
        assertEquals("banner foreground must have exactly one vector root", 1,
            Regex("</vector>").findAll(foreground).count())
        assertEquals("banner background must have exactly one vector root", 1,
            Regex("</vector>").findAll(background).count())
        for (layer in listOf(background, foreground)) {
            assertTrue(layer.contains("android:width=\"160dp\""))
            assertTrue(layer.contains("android:height=\"90dp\""))
            assertTrue(layer.contains("android:viewportWidth=\"320\""))
            assertTrue(layer.contains("android:viewportHeight=\"180\""))
        }
        assertTrue("opaque background must cover the complete banner",
            background.contains("android:fillColor=\"#131927\"") &&
                background.contains("android:pathData=\"M0,0 h320 v180 h-320 z\""))
        assertTrue(foreground.contains("Stun TV wordmark"))
        assertTrue(foreground.contains("#FFC46B"))
        assertTrue(foreground.contains("#FB8C00"))
        assertTrue(foreground.contains("#FFE0B2"))
        assertTrue(foreground.contains("android:translateX=\"143\""))

        val phoneFox = source("app/src/main/res/drawable/ic_launcher_foreground.xml").readText()
        val phonePaths = pathData(phoneFox)
        val bannerPaths = pathData(foreground)
        assertTrue("banner must reuse the phone fox paths",
            bannerPaths.windowed(phonePaths.size).any { it == phonePaths })
        assertTrue("banner must reuse the phone fox gradient",
            gradientColors(foreground).containsAll(gradientColors(phoneFox)))
    }

    @Test
    fun everySupportedLocaleHasItsOwnXhdpiRectangularBannerResource() {
        val res = sourceDir("tv/src/main/res")
        val localeDirs = res.listFiles { f ->
            f.isDirectory && f.name.startsWith("values-") && f.name != "values-night"
        }.orEmpty()
        assertEquals(setOf("de", "fr", "ja", "zh-rCN", "zh-rTW"),
            localeDirs.map { it.name.removePrefix("values-") }.toSet())
        localeDirs.forEach { valuesDir ->
            val locale = valuesDir.name.removePrefix("values-")
            val bannerFile = File(File(res, "drawable-$locale-xhdpi"), "tv_banner.xml")
            assertTrue("missing localized xhdpi rectangular banner for ${valuesDir.name}", bannerFile.isFile)
            val localizedBanner = bannerFile.readText()
            assertTrue(localizedBanner.contains("<layer-list"))
            assertTrue(localizedBanner.contains("@drawable/tv_banner_background"))
            assertTrue(localizedBanner.contains("@drawable/tv_banner_foreground"))
            assertFalse(localizedBanner.contains("<adaptive-icon"))
        }
    }

    @Test
    fun manifestSelectsAdaptiveIconAndRectangularBannerDrawable() {
        val manifest = source("tv/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher_tv\""))
        assertTrue(manifest.contains("android:banner=\"@drawable/tv_banner\""))
        assertTrue(manifest.contains("android:screenOrientation=\"landscape\""))
        assertTrue(manifest.contains("android.software.leanback"))
        assertTrue(manifest.contains("android.hardware.touchscreen"))
        assertTrue(manifest.contains("android:required=\"false\""))
        assertTrue(manifest.contains("android.intent.category.LEANBACK_LAUNCHER"))
        assertTrue("TV must not require android.hardware.faketouch", manifest.contains("android:name=\"android.hardware.faketouch\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.telephony", manifest.contains("android:name=\"android.hardware.telephony\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.camera", manifest.contains("android:name=\"android.hardware.camera\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.camera.autofocus", manifest.contains("android:name=\"android.hardware.camera.autofocus\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.camera.flash", manifest.contains("android:name=\"android.hardware.camera.flash\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.nfc", manifest.contains("android:name=\"android.hardware.nfc\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.location", manifest.contains("android:name=\"android.hardware.location\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.location.gps", manifest.contains("android:name=\"android.hardware.location.gps\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.microphone", manifest.contains("android:name=\"android.hardware.microphone\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.sensor", manifest.contains("android:name=\"android.hardware.sensor\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.wifi", manifest.contains("android:name=\"android.hardware.wifi\" android:required=\"false\""))
        assertTrue("TV must not require android.hardware.bluetooth_le", manifest.contains("android:name=\"android.hardware.bluetooth_le\" android:required=\"false\""))
    }

    @Test
    fun legacyDensityPngsCannotOverrideVectorResources() {
        val res = sourceDir("tv/src/main/res")
        val xhdpi = File(res, "drawable-xhdpi")
        assertFalse(File(xhdpi, "ic_launcher_tv.png").exists())
        assertFalse(File(xhdpi, "tv_banner.png").exists())
    }

    @Test
    fun everyTvLocaleLabelMatchesTheBrandName() {
        val res = sourceDir("tv/src/main/res")
        val dirs = listOf(File(res, "values")) + res.listFiles { f ->
            f.isDirectory && f.name.startsWith("values-") && f.name != "values-night"
        }.orEmpty()
        val regex = Regex("<string name=\"app_name\"[^>]*>([^<]+)</string>")
        dirs.forEach { dir ->
            val file = File(dir, "strings.xml")
            if (!file.isFile) return@forEach
            regex.find(file.readText())?.let {
                assertEquals("banner wordmark and launcher label must stay consistent in ${dir.name}",
                    "Stun TV", it.groupValues[1])
            }
        }
    }
}
