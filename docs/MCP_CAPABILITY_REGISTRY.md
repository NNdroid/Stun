# MCP Capability Registry

Stun exposes only capabilities that are intentionally registered for AI access. A screen or setting is not automatically exposed merely because it exists in the Android UI: operations that can change VPN state, alter routing, reveal network metadata, or touch profile data require an explicit schema, validation, and execution path.

## Single source of truth

`McpCapabilityRegistry` owns the public descriptors:

- **Tools**: name, description, JSON input schema.
- **Resources**: URI, name, description, MIME type.
- **Prompts**: name and description.

Protocol/UI adapters derive their output from this catalog:

- MCP `tools/list`, `resources/list`, and `prompts/list`
- Gemini Function Declarations (adapted from the same tool schemas)
- MCP Dashboard tool cards and tool count
- Tool contract tests

Do not add a second list in a protocol adapter or dashboard template.

## Adding a tool

1. Implement the operation in `StunMcpServer` (or a dedicated service called by it). Validate all arguments and preserve existing secret-masking and permission boundaries.
2. Register its name, description, and input schema in `McpCapabilityRegistry`.
3. Add localization keys where the Dashboard uses a localized tool label.
4. Add/extend tests for schema validity and argument consumption.

The parity tests fail if a registered tool has no execution branch, if a schema field is never read, or if an implementation reads a field that clients cannot discover in the schema.

## Adding a resource or prompt

Register its descriptor in `resourcesList()` or `promptsList()` and implement its read/get handler in `StunMcpServer`. The catalog tests verify descriptor-to-handler parity.

## Design boundary

The registry centralizes **AI exposure metadata**, not arbitrary Android UI internals. This is deliberate: exposing every UI control automatically could leak sensitive state or grant unintended remote control. The operation implementation remains explicit and reviewable; all client-facing representations are generated from the registered descriptor.

## Tool policy and MCP annotations

Every registered tool must also have an explicit entry in `McpToolPolicy`. The policy records:

- access mode (`READ_ONLY` or `MUTATING`);
- review risk (`LOW`, `ELEVATED`, or `HIGH`);
- whether the operation is destructive, idempotent, or interacts with the external world.

The registry publishes the corresponding MCP-standard `annotations` hints (`readOnlyHint`, `destructiveHint`, `idempotentHint`, and `openWorldHint`). The catalog test requires exact parity between exposed tools and policy entries and checks every published hint against its policy.

These annotations are advisory metadata for clients. They do **not** enforce authorization, replace server-side validation, or imply that a client confirmation dialog exists. The existing VPN disclosure/system-consent checks and server authentication remain the enforcement boundaries. A new tool must receive an explicit policy review before it can be exposed.
