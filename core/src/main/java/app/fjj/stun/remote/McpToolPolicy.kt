package app.fjj.stun.remote

import com.google.gson.JsonObject

/**
 * Explicit security and side-effect classification for every AI-exposed tool.
 *
 * The policy is deliberately an allowlist: a new tool cannot appear in tools/list
 * until its access mode and risk have been reviewed here. MCP annotations are
 * advisory client hints, not an authorization or confirmation mechanism.
 */
internal object McpToolPolicy {
    enum class Access { READ_ONLY, MUTATING }
    enum class Risk { LOW, ELEVATED, HIGH }

    data class Policy(
        val access: Access,
        val risk: Risk,
        val destructive: Boolean,
        val idempotent: Boolean,
        val openWorld: Boolean,
    )

    private fun read(risk: Risk = Risk.LOW, openWorld: Boolean = false) =
        Policy(Access.READ_ONLY, risk, destructive = false, idempotent = true, openWorld = openWorld)

    private fun write(
        risk: Risk,
        destructive: Boolean = false,
        idempotent: Boolean = false,
        openWorld: Boolean = false,
    ) = Policy(Access.MUTATING, risk, destructive, idempotent, openWorld)

    private val policies: Map<String, Policy> = mapOf(
        "get_vpn_status" to read(),
        "start_vpn" to write(Risk.ELEVATED),
        "stop_vpn" to write(Risk.ELEVATED, idempotent = true),
        "restart_vpn" to write(Risk.ELEVATED),
        "list_profiles" to read(Risk.ELEVATED),
        "get_profile_detail" to read(Risk.ELEVATED),
        "create_profile" to write(Risk.HIGH),
        "update_profile" to write(Risk.HIGH, idempotent = true),
        "delete_profile" to write(Risk.HIGH, destructive = true),
        "select_profile" to write(Risk.ELEVATED, idempotent = true),
        "test_node_latency" to read(Risk.ELEVATED, openWorld = true),
        "get_app_filter_list" to read(Risk.ELEVATED),
        "set_app_filter" to write(Risk.ELEVATED, idempotent = true),
        "update_geodata" to write(Risk.ELEVATED, idempotent = true, openWorld = true),
        "get_settings" to read(),
        "set_settings" to write(Risk.HIGH, idempotent = true),
        "get_logs" to read(Risk.ELEVATED),
        "get_device_info" to read(Risk.ELEVATED),
        "get_outbound_networks" to read(),
        "get_webdav_config" to read(Risk.ELEVATED),
        "set_webdav_config" to write(Risk.HIGH, idempotent = true),
        "list_backups" to read(Risk.ELEVATED, openWorld = true),
        "backup_now" to write(Risk.HIGH, openWorld = true),
        "sync_now" to write(Risk.HIGH, openWorld = true),
        "restore_backup" to write(Risk.HIGH, destructive = true, openWorld = true),
        "list_subscriptions" to read(Risk.ELEVATED),
        "sync_subscriptions" to write(Risk.HIGH, openWorld = true),
        "import_profiles" to write(Risk.HIGH),
        "export_profiles" to read(Risk.HIGH),
        "get_active_connections" to read(Risk.HIGH),
        "get_boot_autostart_status" to read(),
        "set_boot_autostart" to write(Risk.ELEVATED, idempotent = true),
        "upload_profile_image" to write(Risk.ELEVATED, idempotent = true),
    )

    fun toolNames(): Set<String> = policies.keys

    fun policyFor(toolName: String): Policy =
        requireNotNull(policies[toolName]) {
            "MCP tool '$toolName' has no explicit security policy; register a reviewed policy before exposing it."
        }

    /** MCP-standard hints. These are descriptive metadata, never access-control gates. */
    fun annotationsFor(toolName: String): JsonObject {
        val policy = policyFor(toolName)
        return JsonObject().apply {
            addProperty("readOnlyHint", policy.access == Access.READ_ONLY)
            addProperty("destructiveHint", policy.destructive)
            addProperty("idempotentHint", policy.idempotent)
            addProperty("openWorldHint", policy.openWorld)
        }
    }
}
