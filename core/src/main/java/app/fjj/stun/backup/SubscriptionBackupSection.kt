package app.fjj.stun.backup

import android.content.Context
import app.fjj.stun.repo.SubscriptionManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * 订阅分区：把订阅链接（及加密订阅的 PIN）纳入云备份。
 *
 * 改造前这块数据存在独立的 `stun_subscription_prefs` 里，**完全没有参与备份** ——
 * 这正是「每加一类设置就得再写一段备份代码」的典型案例。
 *
 * 导入采用「按 url 取并集」而不是直接替换，避免恢复旧备份时把本机新增的订阅冲掉。
 * 列表里每一项都带着**本地 subId**（见 `SubscriptionManager.SubEntry`），导入时原样沿用，
 * 于是"节点 ↔ 订阅"的关联在恢复后仍然成立（节点那侧带的 subId 来自同一份备份）。
 * 订阅列表为空时不导出（[export] 返回 null），也就不会在云端留下空文件。
 */
object SubscriptionBackupSection : BackupSection {

    override val id: String = "subscription"

    override val labelRes: Int = app.fjj.stun.core.R.string.webdav_section_subscription

    override fun export(context: Context): String? {
        val subs = SubscriptionManager.getSubscriptions(context)
        return if (subs.isEmpty()) null else Gson().toJson(subs)
    }

    override fun import(context: Context, json: String) {
        // 显式给出类型实参：否则 `orEmpty()` 会命中 CharSequence 重载导致推断成 String
        val type = object : TypeToken<List<SubscriptionManager.SubEntry>>() {}.type
        val incoming: List<SubscriptionManager.SubEntry> =
            Gson().fromJson<List<SubscriptionManager.SubEntry>>(json, type) ?: emptyList()
        if (incoming.isEmpty()) return

        SubscriptionManager.saveSubscriptions(
            context,
            mergeSubscriptionEntries(SubscriptionManager.getSubscriptions(context), incoming)
        )
    }

    /**
     * Merge by URL with local settings taking precedence, but fill missing appearance and provider
     * extension metadata from the backup. Existing local metadata is never overwritten.
     */
    internal fun mergeSubscriptionEntries(
        local: List<SubscriptionManager.SubEntry>,
        incoming: List<SubscriptionManager.SubEntry>
    ): List<SubscriptionManager.SubEntry> {
        val merged = LinkedHashMap<String, SubscriptionManager.SubEntry>()
        val keyByUrl = HashMap<String, String>()
        for (entry in local + incoming) {
            if (entry.url.isBlank()) continue
            val existingKey = keyByUrl[entry.url]
            if (existingKey == null) {
                val key = entry.subId.ifBlank { "url:${entry.url}" }
                merged[key] = entry
                keyByUrl[entry.url] = key
                continue
            }
            val existing = merged.getValue(existingKey)
            val localAppearance = existing.appearanceJson.orEmpty()
            val backupAppearance = entry.appearanceJson.orEmpty()
            val localExtensions = existing.extensionMetadataJson.orEmpty()
            val backupExtensions = entry.extensionMetadataJson.orEmpty()
            val missingAppearance = localAppearance.isBlank() && backupAppearance.isNotBlank()
            val missingExtensions = localExtensions.isBlank() && backupExtensions.isNotBlank()
            if (missingAppearance || missingExtensions) {
                merged[existingKey] = existing.copy(
                    appearanceJson = if (missingAppearance) backupAppearance else localAppearance,
                    extensionMetadataJson = if (missingExtensions) backupExtensions else localExtensions
                )
            }
        }
        return merged.values.toList()
    }
}
