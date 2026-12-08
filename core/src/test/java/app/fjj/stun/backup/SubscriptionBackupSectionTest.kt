package app.fjj.stun.backup

import app.fjj.stun.repo.SubscriptionManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionBackupSectionTest {

    @Test
    fun backupAppearanceFillsMissingLocalMetadataForSameUrl() {
        val local = listOf(
            SubscriptionManager.SubEntry(subId = "local-id", url = "https://sub.example/list")
        )
        val incoming = listOf(
            SubscriptionManager.SubEntry(
                subId = "backup-id",
                url = "https://sub.example/list",
                appearanceJson = """{"background":{"type":"image","url":"https://cdn.example/card.webp"}}"""
            )
        )

        val merged = SubscriptionBackupSection.mergeSubscriptionEntries(local, incoming)

        assertEquals(1, merged.size)
        assertEquals("local-id", merged.single().subId)
        assertTrue(merged.single().appearanceJson.contains("cdn.example/card.webp"))
    }

    @Test
    fun localAppearanceMetadataWinsOverBackupAppearance() {
        val localAppearance = """{"backgroundColor":"#112233"}"""
        val backupAppearance = """{"background":{"type":"image","url":"https://cdn.example/card.webp"}}"""
        val local = listOf(
            SubscriptionManager.SubEntry(
                subId = "local-id",
                url = "https://sub.example/list",
                appearanceJson = localAppearance
            )
        )
        val incoming = listOf(
            SubscriptionManager.SubEntry(
                subId = "backup-id",
                url = "https://sub.example/list",
                appearanceJson = backupAppearance
            )
        )

        val merged = SubscriptionBackupSection.mergeSubscriptionEntries(local, incoming)

        assertEquals(1, merged.size)
        assertEquals(localAppearance, merged.single().appearanceJson)
    }

    @Test
    fun legacyBackupWithoutAppearanceKeepsExistingLocalAppearance() {
        val localAppearance = """{"backgroundColor":"#112233"}"""
        val local = listOf(
            SubscriptionManager.SubEntry(
                subId = "local-id",
                url = "https://sub.example/list",
                appearanceJson = localAppearance
            )
        )
        val incoming = listOf(
            SubscriptionManager.SubEntry(subId = "backup-id", url = "https://sub.example/list")
        )

        val merged = SubscriptionBackupSection.mergeSubscriptionEntries(local, incoming)

        assertEquals(localAppearance, merged.single().appearanceJson)
    }
}
