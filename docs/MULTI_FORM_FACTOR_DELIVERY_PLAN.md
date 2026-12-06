# Multi-form-factor platform delivery plan

## Accepted scope

- Car: Android Auto projection and native Android Automotive OS (AAOS).
- XR: Android XR and Meta Quest / Horizon OS.
- Wear: standalone Wear OS application; a paired phone is optional and must not host required functionality.
- Preserve the existing phone, Android TV, and Web Console / WebUI behavior and release artifacts.

## Repository baseline (2026-12-06)

The repository already has separate `:app`, `:tv`, `:car`, `:wear`, and `:xr` application modules, all backed by `:core`. The modules are included from `settings.gradle.kts`; release automation already builds all five. Do not create duplicate app modules or fork the VPN engine.

Current gaps confirmed by source inspection:

- `:wear` declares `android.hardware.type.watch` as required and contains local VPN/TProxy services, but its manifest does not declare `com.google.android.wearable.standalone=true`. Its current Tile is a status/launch surface, not a direct connection-control surface. The main screen is View-based and currently has no clearly exposed standalone profile-provisioning path.
- `:car` has a Car App Library service and a native activity. The Car App service currently declares the IoT category. Its template explicitly disables profile selection and VPN controls when it detects AAOS and displays an unavailable message. The native activity and the projected Car App experience must be treated as separate entry points.
- `:xr` currently has a conventional Android activity and shared VPN services, but no Jetpack XR dependencies or spatial UI integration. A 2D Android app can run as a panel on Horizon OS, but that is not equivalent to a native immersive OpenXR experience.
- The PR CI already compiles all five app modules in debug and release after core tests, but device/emulator interaction coverage is limited. Keep this build coverage and add form-factor-specific validation.
- PR #40 (MCP feature parity) was open during this audit. Its first CI run failed in two Kotlin source locations; both compile blockers were corrected on its branch. Do not merge it until a fresh CI run passes.

## Architecture rules

1. Keep the VPN/tunnel engine, profile persistence, routing, and protocol implementations in `:core`. Platform modules are presentation and platform integration layers.
2. Expose platform-neutral operations through a small core-facing facade: observe VPN state and traffic; enumerate/select profiles; request start/stop; report capability/permission requirements and actionable errors. Do not let UI modules duplicate service-state machines.
3. Model device capabilities, not device-name guesses. In particular, distinguish Android Auto projection from AAOS, Android XR spatial capability from ordinary large-screen mode, and standalone Wear from optional phone connectivity.
4. Do not silently advertise unsupported operations. TProxy/root-only operations must be capability-gated; VpnService consent and OS restrictions must be represented explicitly.
5. Keep phone, TV, and WebUI contracts backward compatible. Shared APIs are additive; changes to existing wire formats, MCP tools, LAN/Bluetooth sync, or profile storage require compatibility tests.
6. All user-visible strings go through the existing six-locale resource pipeline (en, zh-CN, zh-TW, ja, de, fr). No new platform UI may hard-code user-facing text.
7. Preserve the existing package/version-code strategy and four native ABIs. New dependencies must be justified against APK/AAB size, minSdk 28, R8, and the current NDK/JNI packaging.
8. Never claim Android Auto or Play eligibility solely because a Car App Library service builds. Category eligibility and host behavior must be validated against official Android for Cars requirements.

## PR sequence and acceptance criteria

### PR A — Platform contract and compatibility guardrails

- Add the shared platform capability / operation contract in `:core` without changing current engine behavior.
- Add unit tests for capability decisions, permission requirements, operation availability, and state mapping.
- Add manifest/Gradle contract tests that assert the five modules remain included and that phone/TV/WebUI artifacts and core JNI assets are preserved.
- Document the platform support matrix and fallback behavior.
- Acceptance: core tests pass; all five debug and release modules compile; existing phone/TV/WebUI tests pass unchanged.

### PR B — Standalone Wear OS foundation

- Declare the app standalone only after every core task can be completed without a phone.
- Add on-watch profile onboarding: manual minimal profile creation plus import via supported Stun share link / subscription URL / document URI; do not require the phone Data Layer.
- Add a compact Wear-native UI for connection state, selected node, latency, traffic, start/stop, and favorite-node switching.
- Upgrade the Tile from launch-only to safe, explicit connection controls; add a Complication for connection state where supported.
- Use the Wear Data Layer only as optional synchronization, never as the source of truth.
- Acceptance: airplane/offline-to-network startup, first-run provisioning, connect/disconnect, profile switching, Tile refresh, and no-phone operation are tested on Wear emulator and at least one physical Wear OS device.

### PR C — Android Automotive OS native experience

- Separate AAOS native app entry from the Android Auto projected Car App Library service.
- Enable the native AAOS launcher entry and implement a parked-friendly native control surface with VPN consent, connection state, profile selection, and clear capability/error reporting.
- Remove the current unconditional AAOS “unavailable” branch only after validating VpnService behavior on AAOS emulator and device; do not assume root/TProxy is available.
- Preserve remote-control/Web Console operation and lifecycle behavior.
- Acceptance: AAOS emulator tests for first-run consent, start/stop, process recreation, and no-root capability fallback; all controls keyboard/rotary reachable.

### PR D — Android Auto projection

- Keep the Car App Library UI template-based, glanceable, low-distraction, and operable by touch/rotary/voice affordances supported by the host.
- Re-evaluate the current IoT category against the actual user journey. Use the Car App Library connection type to distinguish projection from native AAOS; do not use UI_MODE_TYPE_CAR as the platform discriminator. Use IoT only for controlling a connected Stun endpoint/device; do not misclassify a local phone VPN toggle to bypass Android Auto supported-category policy.
- If the desired local-phone VPN controls are not eligible for an Android Auto category, provide a compliant connected-device control experience and document the platform limitation rather than shipping a misleading category.
- Acceptance: Android Auto Desktop Head Unit and supported physical host tests; host allow-list, category declaration, driving restrictions, and permission handoff validated.

### PR E — Android XR spatial experience

- Add Jetpack XR integration in an isolated XR source set / adapter so non-XR devices retain the existing 2D fallback.
- Use capability checks rather than model-name checks.
- Add movable/resizable spatial panels for VPN status/control, node selection, active connections, and traffic; keep navigation/control affordances in a restrained orbiter.
- Use 2D adaptive fallback when spatial UI is unavailable; maintain accessible 48dp+ targets (prefer 56dp for spatial panels).
- Acceptance: existing XR 2D behavior remains; Android XR emulator validates panel lifecycle, resize/move, fallback, and no duplicate VPN service starts.

### PR F — Meta Quest / Horizon OS experience

- Preserve a Horizon-compatible 2D panel build from the shared XR module.
- Add a Horizon OS adapter based on Meta Spatial SDK for Android-native spatial panels, input, and immersive presentation; keep the existing Android UI usable as a 2D panel.
- Use the Khronos Android OpenXR loader only for lower-level native OpenXR features that are not covered by Spatial SDK. Isolate that optional path from the normal Android UI and keep all VPN engine work in the existing Android services/core.
- Acceptance: Meta Spatial Simulator for 2D panel behavior, then physical Quest validation for OpenXR lifecycle, controller/hand input, suspend/resume, and VPN service continuity. A simulator pass is not a substitute for headset validation.

### PR G — CI, test matrix, and release hardening

- Keep the current five-module debug/release compile and native ABI checks.
- Add targeted unit/manifest tests for Wear standalone metadata, AAOS/Auto entry-point declarations, XR dependency/source-set isolation, and localization parity.
- Add emulator smoke jobs where stable: Wear OS and AAOS; add Android Auto DHU and Android XR / Meta simulator as optional/manual jobs where hosted runners cannot provide the required runtime.
- Validate AAB/APK manifests, application IDs/version codes, ABI splits, R8 keep rules, native libraries, and installability for all five modules.
- Acceptance: green CI on merge commits, no regressions to phone/TV/WebUI, and documented physical-device test results for each hardware-dependent platform.

## Explicit platform constraints

- Android Auto and AAOS are separate execution models. A Car App Library service is not a substitute for an AAOS native app.
- Android Auto supports only declared app categories and host-approved templates. A VPN control screen must not be disguised as an unrelated category; if local VPN control is not eligible, the Android Auto surface is limited to a policy-compliant connected Stun-device workflow.
- Android XR and Horizon OS are not the same spatial runtime. Android XR uses Jetpack XR capabilities; Horizon OS provides Meta Spatial SDK for Android-native spatial experiences and supports the Khronos OpenXR loader for lower-level native immersive work. A Horizon 2D panel app must not be described as an immersive OpenXR app.
- Wear standalone means the watch can provision a usable profile and run the VPN without a paired phone. Optional sync does not satisfy this requirement by itself.

## Out of scope for the first delivery

- Rewriting the core tunnel engine or changing protocol behavior.
- Replacing the existing phone/TV/WebUI interfaces.
- Requiring Google Play Services or a phone Data Layer connection for standalone Wear operation.
- Claiming certification or Play approval before the corresponding policy review and real-device validation.
