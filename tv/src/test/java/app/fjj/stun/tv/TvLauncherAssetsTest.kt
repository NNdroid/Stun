package app.fjj.stun.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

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
    fun tvBannerFallbackAndXhdpiAssetsAreRectangularFullBleedAndSafeMarginClean() {
        val bannerPng = source("tv/src/main/res/drawable-xhdpi/tv_banner.png")
        val decoded = ImageIO.read(bannerPng)
        assertEquals("Play TV xhdpi banner width must be 320px", 320, decoded.width)
        assertEquals("Play TV xhdpi banner height must be 180px", 180, decoded.height)
        assertFalse("TV banner PNG must be fully opaque", decoded.colorModel.hasAlpha())

        // Verify the outer 32px Play safe border on all four edges stays within the dark background
        // palette, so the fox and the "Stun TV" wordmark keep >=32px clearance from every edge and
        // are never cropped by the TV card's rounded corners or 10% overscan.
        val safeMargin = 32
        for (y in 0 until decoded.height) {
            for (x in 0 until decoded.width) {
                val inSafeMargin = x < safeMargin ||
                    x >= decoded.width - safeMargin ||
                    y < safeMargin ||
                    y >= decoded.height - safeMargin
                if (inSafeMargin) {
                    val rgb = decoded.getRGB(x, y)
                    val r = (rgb shr 16) and 0xFF
                    val g = (rgb shr 8) and 0xFF
                    val b = rgb and 0xFF
                    assertTrue(
                        "Pixel ($x,$y) rgb=($r,$g,$b) intrudes into ${safeMargin}px safe edge margin",
                        r <= 64 && g <= 64 && b <= 72,
                    )
                }
            }
        }

        val bannerFallback = source("tv/src/main/res/drawable/tv_banner.xml").readText()
        assertTrue(bannerFallback.contains("<layer-list"))
        assertTrue(bannerFallback.contains("@drawable/tv_banner_background"))
        assertTrue(bannerFallback.contains("@drawable/tv_banner_foreground"))
        assertFalse("A TV banner must not inherit the adaptive-icon mask", bannerFallback.contains("<adaptive-icon"))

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
        assertTrue(foreground.contains("android:translateX=\"128\""))

        val phoneFox = source("app/src/main/res/drawable/ic_launcher_foreground.xml").readText()
        val phonePaths = pathData(phoneFox)
        val bannerPaths = pathData(foreground)
        assertTrue("banner must reuse the phone fox paths",
            bannerPaths.windowed(phonePaths.size).any { it == phonePaths })
        assertTrue("banner must reuse the phone fox gradient",
            gradientColors(foreground).containsAll(gradientColors(phoneFox)))
    }

    @Test
    fun noLocaleOrDensityBannerXmlShadowsPlayXhdpiBannerPng() {
        val res = sourceDir("tv/src/main/res")
        assertFalse(
            "drawable-xhdpi/tv_banner.xml must not exist alongside tv_banner.png",
            File(res, "drawable-xhdpi/tv_banner.xml").exists(),
        )
        val localeDirs = res.listFiles { f ->
            f.isDirectory && f.name.startsWith("values-") && f.name != "values-night"
        }.orEmpty()
        assertEquals(setOf("de", "fr", "ja", "zh-rCN", "zh-rTW"),
            localeDirs.map { it.name.removePrefix("values-") }.toSet())
        localeDirs.forEach { valuesDir ->
            val locale = valuesDir.name.removePrefix("values-")
            val staleXml = File(File(res, "drawable-$locale-xhdpi"), "tv_banner.xml")
            assertFalse("locale qualifier ${staleXml.path} must not shadow drawable-xhdpi/tv_banner.png", staleXml.exists())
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
    fun tvXhdpiIconsMeetPlay512By512OpaqueRequirements() {
        for (rel in listOf(
            "tv/src/main/res/mipmap-xhdpi/ic_launcher_tv.png",
            "tv/src/main/res/drawable-xhdpi/ic_launcher_tv.png",
        )) {
            val icon = ImageIO.read(source(rel))
            assertEquals("$rel width must be 512px", 512, icon.width)
            assertEquals("$rel height must be 512px", 512, icon.height)
            assertFalse("$rel must be opaque without alpha transparency", icon.colorModel.hasAlpha())
        }
        assertFalse(
            "drawable/ic_launcher_tv.xml must not shadow drawable-xhdpi/ic_launcher_tv.png",
            File(sourceDir("tv/src/main/res"), "drawable/ic_launcher_tv.xml").exists(),
        )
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
