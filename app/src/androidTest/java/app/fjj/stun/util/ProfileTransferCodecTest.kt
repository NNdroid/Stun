package app.fjj.stun.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.repo.ProfileBackgroundManager
import app.fjj.stun.qr.AnimatedQrProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random

@RunWith(AndroidJUnit4::class)
class ProfileTransferCodecTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun imageAndEmojiIconsRoundTripThroughTransferJson() {
        val bitmap = Bitmap.createBitmap(224, 224, Bitmap.Config.ARGB_8888)
        val random = Random(42)
        for (y in 0 until 224) {
            for (x in 0 until 224) {
                bitmap.setPixel(x, y, 0xff000000.toInt() or random.nextInt(0x1000000))
            }
        }
        val imageBytes = ByteArrayOutputStream().use { output ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP, 85, output))
            output.toByteArray()
        }
        bitmap.recycle()
        assertTrue(imageBytes.size > 16 * 1024)
        val hash = ProfileIconManager.saveWebp(context, imageBytes)
        val backgroundHash = ProfileBackgroundManager.saveWebp(context, imageBytes)
        val imageProfile = Profile(
            name = "Image node",
            sshAddr = "192.0.2.10:22",
            iconType = Profile.ICON_TYPE_IMAGE,
            iconValue = hash,
            backgroundType = Profile.BACKGROUND_TYPE_IMAGE,
            backgroundImageHash = backgroundHash,
            backgroundFocusX = 0.18f,
            backgroundFocusY = 0.74f
        )
        val emojiProfile = Profile(
            name = "Emoji node",
            sshAddr = "192.0.2.11:22",
            iconType = Profile.ICON_TYPE_EMOJI,
            iconValue = "🇭🇰",
            backgroundType = Profile.BACKGROUND_TYPE_GRADIENT,
            backgroundColor = "#123456",
            backgroundColorEnd = "#ABCDEF",
            backgroundGradientAngle = 225,
            backgroundFocusX = 0.7f,
            backgroundFocusY = 0.3f
        )

        val json = ProfileTransferCodec.encodeProfiles(context, listOf(imageProfile, emojiProfile))
        assertTrue(json.contains("\"encoding\":\"base64\""))
        val encodedProfiles = com.google.gson.JsonParser.parseString(json).asJsonArray
        val encodedIcon = android.util.Base64.decode(
            encodedProfiles[0].asJsonObject.getAsJsonObject("icon").get("data").asString,
            android.util.Base64.DEFAULT
        )
        val encodedBackground = android.util.Base64.decode(
            encodedProfiles[0].asJsonObject.getAsJsonObject("background").get("data").asString,
            android.util.Base64.DEFAULT
        )
        assertTrue(encodedIcon.size <= 16 * 1024)
        assertTrue(encodedBackground.size <= 16 * 1024)
        val iconBitmap = BitmapFactory.decodeByteArray(encodedIcon, 0, encodedIcon.size)!!
        val backgroundBitmap = BitmapFactory.decodeByteArray(encodedBackground, 0, encodedBackground.size)!!
        assertEquals(96, iconBitmap.width)
        assertEquals(96, iconBitmap.height)
        assertEquals(224, backgroundBitmap.width)
        assertEquals(126, backgroundBitmap.height)
        iconBitmap.recycle()
        backgroundBitmap.recycle()
        val encrypted = ShareCryptoUtils.encrypt(json, "123456")
        assertNotNull(encrypted)
        assertTrue(encrypted!!.length > AnimatedQrProtocol.SINGLE_QR_MAX_BYTES)
        val animatedSession = AnimatedQrProtocol.split(encrypted.toByteArray(Charsets.UTF_8))
        assertTrue(animatedSession.totalFrames > 1)

        // Compare against the same profile payload with its original, pre-normalization
        // image bytes. This proves the image budget reduces the actual animated QR sequence.
        val legacyProfiles = encodedProfiles.deepCopy()
        legacyProfiles[0].asJsonObject.getAsJsonObject("icon").addProperty(
            "data", android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP)
        )
        legacyProfiles[0].asJsonObject.getAsJsonObject("background").addProperty(
            "data", android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP)
        )
        val legacyEncrypted = ShareCryptoUtils.encrypt(legacyProfiles.toString(), "123456")!!
        val legacySession = AnimatedQrProtocol.split(legacyEncrypted.toByteArray(Charsets.UTF_8))
        assertTrue(animatedSession.sequenceLength < legacySession.sequenceLength)

        // Older senders may still embed larger images; the receiver accepts and normalizes them.
        val legacyRestored = ProfileTransferCodec.decodeProfiles(context, legacyProfiles.toString())[0]
        val legacyIconBytes = ProfileIconManager.loadWebp(context, legacyRestored.iconValue)!!
        val legacyBackgroundBytes = ProfileBackgroundManager.loadWebp(
            context, legacyRestored.backgroundImageHash
        )!!
        assertTrue(legacyIconBytes.size <= 16 * 1024)
        assertTrue(legacyBackgroundBytes.size <= 16 * 1024)
        val legacyIcon = BitmapFactory.decodeByteArray(legacyIconBytes, 0, legacyIconBytes.size)!!
        val legacyBackground = BitmapFactory.decodeByteArray(
            legacyBackgroundBytes, 0, legacyBackgroundBytes.size
        )!!
        assertEquals(96, legacyIcon.width)
        assertEquals(224, legacyBackground.width)
        assertEquals(126, legacyBackground.height)
        legacyIcon.recycle()
        legacyBackground.recycle()

        // Legacy same-device JSON has local hashes but no portable image objects.
        // It must also be migrated to the canonical 16 KiB assets on import.
        val localLegacy = ProfileTransferCodec.decodeProfiles(
            context, com.google.gson.Gson().toJson(imageProfile)
        ).single()
        assertTrue(localLegacy.iconValue != hash)
        assertTrue(localLegacy.backgroundImageHash != backgroundHash)
        assertTrue(ProfileIconManager.loadWebp(context, localLegacy.iconValue)!!.size <= 16 * 1024)
        assertTrue(ProfileBackgroundManager.loadWebp(context, localLegacy.backgroundImageHash)!!.size <= 16 * 1024)
        assertEquals(0.5f, localLegacy.backgroundFocusX)
        assertEquals(0.5f, localLegacy.backgroundFocusY)

        val decrypted = ShareCryptoUtils.decrypt(encrypted, "123456")
        assertNotNull(decrypted)
        val restored = ProfileTransferCodec.decodeProfiles(context, decrypted!!)

        assertEquals(2, restored.size)
        assertEquals(Profile.ICON_TYPE_IMAGE, restored[0].iconType)
        assertTrue(hash != restored[0].iconValue)
        assertEquals(Profile.ICON_TYPE_EMOJI, restored[1].iconType)
        assertEquals("🇭🇰", restored[1].iconValue)
        assertEquals(Profile.BACKGROUND_TYPE_IMAGE, restored[0].backgroundType)
        assertTrue(backgroundHash != restored[0].backgroundImageHash)
        // The selected focal point is baked into the canonical 16:9 pixels.
        assertEquals(0.5f, restored[0].backgroundFocusX)
        assertEquals(0.5f, restored[0].backgroundFocusY)
        assertEquals(Profile.BACKGROUND_TYPE_GRADIENT, restored[1].backgroundType)
        assertEquals("#123456", restored[1].backgroundColor)
        assertEquals("#ABCDEF", restored[1].backgroundColorEnd)
        assertEquals(225, restored[1].backgroundGradientAngle)
        assertEquals(0.7f, restored[1].backgroundFocusX)
        assertEquals(0.3f, restored[1].backgroundFocusY)
        val restoredIconBytes = ProfileIconManager.loadWebp(context, restored[0].iconValue)!!
        val restoredBackgroundBytes = ProfileBackgroundManager.loadWebp(context, restored[0].backgroundImageHash)!!
        assertTrue(restoredIconBytes.size <= 16 * 1024)
        assertTrue(restoredBackgroundBytes.size <= 16 * 1024)
        val restoredIcon = BitmapFactory.decodeByteArray(restoredIconBytes, 0, restoredIconBytes.size)!!
        val restoredBackground = BitmapFactory.decodeByteArray(
            restoredBackgroundBytes, 0, restoredBackgroundBytes.size
        )!!
        assertEquals(96, restoredIcon.width)
        assertEquals(96, restoredIcon.height)
        assertEquals(224, restoredBackground.width)
        assertEquals(126, restoredBackground.height)
        restoredIcon.recycle()
        restoredBackground.recycle()
    }

 
    @Test(expected = IllegalArgumentException::class)
    fun rejectsStructurallyValidButUndecodableEmbeddedWebp() {
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP, 85, output))
        bitmap.recycle()
        val damaged = output.toByteArray()

        // Keep the RIFF/chunk and VP8 frame headers intact, but destroy the compressed
        // bitstream. Structural validation must pass; Android's decoder must reject it.
        val chunkStart = 12
        val payloadStart = chunkStart + 8
        val payloadSize = (damaged[chunkStart + 4].toInt() and 0xff) or
            ((damaged[chunkStart + 5].toInt() and 0xff) shl 8) or
            ((damaged[chunkStart + 6].toInt() and 0xff) shl 16) or
            ((damaged[chunkStart + 7].toInt() and 0xff) shl 24)
        require(payloadSize > 10)
        for (index in payloadStart + 10 until payloadStart + payloadSize) {
            damaged[index] = 0xff.toByte()
        }

        assertTrue(ProfileIconManager.isValidWebp(damaged))
        assertTrue(!ProfileIconManager.isDecodableWebp(damaged))
        val encoded = android.util.Base64.encodeToString(damaged, android.util.Base64.NO_WRAP)
        val json = """{"name":"Corrupt","sshAddr":"192.0.2.14:22","icon":{"type":"image","format":"webp","encoding":"base64","data":"$encoded"}}"""
        ProfileTransferCodec.decodeProfiles(context, json)
    }

    @Test
    fun remoteAppearanceUrlsRoundTripWithoutDownloadingOrAddingRoomColumns() {
        val iconUrl = "https://cdn.example.com/nodes/tokyo-avatar.webp"
        val backgroundUrl = "https://cdn.example.com/nodes/tokyo-card.webp"
        val profile = Profile(
            name = "Remote artwork",
            sshAddr = "192.0.2.20:22",
            iconType = Profile.ICON_TYPE_URL,
            iconValue = iconUrl,
            backgroundType = Profile.BACKGROUND_TYPE_URL,
            backgroundImageHash = backgroundUrl
        )
        val json = ProfileTransferCodec.encodeProfile(context, profile)
        assertTrue(json.contains("\"type\":\"url\""))
        assertTrue(json.contains(iconUrl))
        assertTrue(json.contains(backgroundUrl))

        val restored = ProfileTransferCodec.decodeProfiles(context, json).single()
        assertEquals(Profile.ICON_TYPE_URL, restored.iconType)
        assertEquals(iconUrl, restored.iconValue)
        assertEquals(Profile.BACKGROUND_TYPE_URL, restored.backgroundType)
        assertEquals(backgroundUrl, restored.backgroundImageHash)
    }

    @Test
    fun legacyProfileJsonWithoutIconStillImportsWithDefault() {
        val legacy = com.google.gson.Gson().toJson(Profile(name = "Legacy", sshAddr = "192.0.2.12:22"))
        val restored = ProfileTransferCodec.decodeProfiles(context, legacy).single()
        assertEquals(Profile.ICON_TYPE_DEFAULT, restored.iconType)
        assertEquals("", restored.iconValue)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidEmbeddedImageBeforeImport() {
        val invalid = """{"name":"Bad","sshAddr":"192.0.2.13:22","icon":{"type":"image","format":"webp","encoding":"base64","data":"bm90LXdlYnA="}}"""
        ProfileTransferCodec.decodeProfiles(context, invalid)
    }

    @Test
    fun transparentAvatarImportPreservesCanvasPaddingAndSixteenKiBLimit() {
        val source = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            Canvas(this).drawCircle(120f, 60f, 42f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
            })
        }
        val fixtureDir = File(context.cacheDir, "logs").apply { check(isDirectory || mkdirs()) }
        val file = File(fixtureDir, "profile-transparent-avatar.png")
        var uri: Uri? = null
        var hash: String? = null
        try {
            file.outputStream().use { output ->
                assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
            source.recycle()

            val contentUri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
            uri = contentUri
            context.grantUriPermission(
                context.packageName, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            context.contentResolver.openInputStream(contentUri)?.use { input ->
                assertTrue("content URI must expose fixture bytes", input.read() >= 0)
            } ?: error("Unable to open fixture content URI")

            hash = ProfileIconManager.importImage(context, contentUri)
            val bytes = ProfileIconManager.loadWebp(context, hash!!)!!
            assertTrue("avatar exceeds 16 KiB: ${bytes.size}", bytes.size <= 16 * 1024)
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
            try {
                assertEquals(96, decoded.width)
                assertEquals(96, decoded.height)
                assertEquals("transparent padding must remain around artwork", 0, Color.alpha(decoded.getPixel(2, 2)))
                assertTrue("visible logo content must remain opaque", Color.alpha(decoded.getPixel(48, 48)) > 200)
            } finally {
                decoded.recycle()
            }
        } finally {
            hash?.let { ProfileIconManager.delete(context, it) }
            uri?.let { context.revokeUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            if (!source.isRecycled) source.recycle()
            file.delete()
        }
    }

    @Test
    fun backgroundImportBakesTopAndBottomFocalPointsIntoSixteenByNinePixels() {
        val source = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) {
                val color = if (y < height / 2) Color.RED else Color.BLUE
                for (x in 0 until width) setPixel(x, y, color)
            }
        }
        val fixtureDir = File(context.cacheDir, "logs").apply { check(isDirectory || mkdirs()) }
        val file = File(fixtureDir, "profile-focal-background.png")
        var uri: Uri? = null
        var topHash: String? = null
        var bottomHash: String? = null
        try {
            file.outputStream().use { output ->
                assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
            source.recycle()

            val contentUri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
            uri = contentUri
            context.grantUriPermission(
                context.packageName, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            context.contentResolver.openInputStream(contentUri)?.use { input ->
                assertTrue("content URI must expose fixture bytes", input.read() >= 0)
            } ?: error("Unable to open fixture content URI")

            topHash = ProfileBackgroundManager.importImage(context, contentUri, 0.5f, 0f)
            bottomHash = ProfileBackgroundManager.importImage(context, contentUri, 0.5f, 1f)

            val topBytes = ProfileBackgroundManager.loadWebp(context, topHash!!)!!
            val bottomBytes = ProfileBackgroundManager.loadWebp(context, bottomHash!!)!!
            assertTrue("top background exceeds 16 KiB: ${topBytes.size}", topBytes.size <= 16 * 1024)
            assertTrue("bottom background exceeds 16 KiB: ${bottomBytes.size}", bottomBytes.size <= 16 * 1024)
            val top = BitmapFactory.decodeByteArray(topBytes, 0, topBytes.size)!!
            val bottom = BitmapFactory.decodeByteArray(bottomBytes, 0, bottomBytes.size)!!
            try {
                assertEquals(320, top.width)
                assertEquals(180, top.height)
                assertEquals(320, bottom.width)
                assertEquals(180, bottom.height)
                val topCenter = top.getPixel(160, 90)
                val bottomCenter = bottom.getPixel(160, 90)
                assertTrue("top focal crop should retain the upper red region", Color.red(topCenter) > Color.blue(topCenter) * 2)
                assertTrue("bottom focal crop should retain the lower blue region", Color.blue(bottomCenter) > Color.red(bottomCenter) * 2)
            } finally {
                top.recycle()
                bottom.recycle()
            }
        } finally {
            topHash?.let { ProfileBackgroundManager.delete(context, it) }
            bottomHash?.let { ProfileBackgroundManager.delete(context, it) }
            uri?.let { context.revokeUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            if (!source.isRecycled) source.recycle()
            file.delete()
        }
    }
}
