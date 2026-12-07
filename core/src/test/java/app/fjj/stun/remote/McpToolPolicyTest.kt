package app.fjj.stun.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpToolPolicyTest {
    private fun tools() =
        McpCapabilityRegistry.toolsList().getAsJsonArray("tools").map { it.asJsonObject }

    @Test
    fun policyCatalogCoversExactlyTheExposedTools() {
        val exposed = tools().map { it.get("name").asString }.toSet()
        assertEquals("Every exposed tool must have an explicit policy, and stale policies must be removed",
            exposed, McpToolPolicy.toolNames())
    }

    @Test
    fun everyToolPublishesMcpStandardAnnotationsMatchingItsPolicy() {
        for (tool in tools()) {
            val name = tool.get("name").asString
            val policy = McpToolPolicy.policyFor(name)
            val annotations = tool.getAsJsonObject("annotations")
                ?: throw AssertionError("$name is missing MCP annotations")

            assertEquals("$name readOnlyHint mismatch",
                policy.access == McpToolPolicy.Access.READ_ONLY,
                annotations.get("readOnlyHint").asBoolean)
            assertEquals("$name destructiveHint mismatch",
                policy.destructive, annotations.get("destructiveHint").asBoolean)
            assertEquals("$name idempotentHint mismatch",
                policy.idempotent, annotations.get("idempotentHint").asBoolean)
            assertEquals("$name openWorldHint mismatch",
                policy.openWorld, annotations.get("openWorldHint").asBoolean)
        }
    }

    @Test
    fun sensitiveLocalInventoryIsClassifiedAsElevatedOrHighRisk() {
        assertEquals(McpToolPolicy.Risk.ELEVATED, McpToolPolicy.policyFor("list_profiles").risk)
        assertEquals(McpToolPolicy.Risk.ELEVATED, McpToolPolicy.policyFor("get_app_filter_list").risk)
        assertEquals(McpToolPolicy.Risk.HIGH, McpToolPolicy.policyFor("get_active_connections").risk)
    }

    @Test
    fun localConnectionInspectionDoesNotClaimExternalWorldInteraction() {
        assertFalse(McpToolPolicy.policyFor("get_active_connections").openWorld)
    }

    @Test
    fun mutatingToolsAreNeverMarkedReadOnly() {
        for (tool in tools()) {
            val name = tool.get("name").asString
            val policy = McpToolPolicy.policyFor(name)
            if (policy.access == McpToolPolicy.Access.MUTATING) {
                assertFalse("$name must not advertise readOnlyHint",
                    tool.getAsJsonObject("annotations").get("readOnlyHint").asBoolean)
            }
        }
        assertTrue("The policy catalog must cover a meaningful set of tools", tools().size >= 30)
    }
}
