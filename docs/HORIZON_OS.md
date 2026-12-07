# Stun on Meta Quest / Horizon OS

The `:xr-horizon` module is the Meta Quest / Horizon OS target. It is deliberately separate from `:xr`:

- `:xr` uses Jetpack XR and keeps a normal Android 2D fallback.
- `:xr-horizon` uses Meta Spatial SDK for an immersive spatial panel and also exposes a 2D panel entry point.
- Both modules reuse `:core` for profiles, routing, VPN/TProxy services, DNS, and the tunnel engine. No proxy engine is forked.

## Platform requirements

- Meta VR OS SDK API level: 207 (declared with the current `uses-metavr-sdk` manifest element)
- Android minSdk: 34 (Horizon OS / Android 14 baseline)
- Compile SDK: 37
- Android target SDK: 34 (required for a build that includes the immersive activity)
- ABI: `arm64-v8a` only
- Meta Spatial SDK: 0.15.0
- Compose BOM: 2026.11.01
- Supported device metadata: Quest 2, Quest Pro, Quest 3, Quest 3S

The Spatial SDK usage-data collection setting is disabled. The manifest uses the current `metavr:uses-metavr-sdk` element rather than the deprecated `horizonos:uses-horizonos-sdk` form. The module does not require a scene exported from Meta Spatial Editor: its first iteration is a panel-only app.

## Entry points

- `HorizonImmersiveActivity`: Meta Spatial immersive activity, registered with `VRFeature` and `ComposeFeature`. It creates a spatial control panel in front of the user.
- `HorizonPancakeActivity`: standard 2D window / panel entry point for users who do not want to enter immersive mode. The shared dashboard exposes a localized switch between the 2D and immersive entry points.

The shared dashboard displays VPN state, selected profile, traffic rates, and the profile list. Profile selection is disabled while the tunnel is connected or transitioning. Start / stop uses the existing `VpnControls` path and Android's normal VPN consent screen; the Horizon UI does not bypass system consent.

TProxy availability remains dependent on the device's root / platform capabilities. The app must not present TProxy as available merely because it runs on Quest.

## CI coverage

The repository PR workflow runs unit tests for core, phone, TV, Android Auto/Car, Wear OS, Android XR, and this Horizon module, in addition to compiling the form-factor debug/release variants and checking packaged native-library alignment.

## Foreground-service policy

- The VPN service declares `systemExempted` in the Horizon manifest and calls `startForeground()` with `FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED` at runtime. This is intended only for the active VPN service after the user has configured Stun as a VPN app through Android's VPN settings; it is not a general exemption for arbitrary background work.
- The Horizon manifest declares `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` for that VPN path.
- The root-backed TProxy service remains `specialUse` and declares a specific user-enabled packet-redirection purpose through `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`. It must not be relabeled as `systemExempted`.
- The Play Console Foreground Service declaration must match the shipped artifact: `systemExempted` for VPN and `specialUse` for TProxy. A successful CI build does not establish Play approval.
- Remote Bluetooth / no-Activity control paths reject VPN start and restart until both the local data disclosure and Android VPN system permission are satisfied; they do not report a successful start or persist a newly requested profile when either is missing. TProxy continues through its separate root-backed service path.


## Build

```bash
./gradlew :xr-horizon:testDebugUnitTest
./gradlew :xr-horizon:assembleDebug
./gradlew :xr-horizon:assembleRelease
./gradlew :xr-horizon:bundleRelease
```

The module is included in PR CI, release builds, APK ABI verification, and release artifact collection. The full PR workflow also validates the TV Play AAB and 16 KB ELF `PT_LOAD` alignment for the Go/JNI libraries.

## Required device validation

CI compilation is not a substitute for a physical Quest test. Before declaring the Horizon target production-ready, verify:

1. Install and launch both the immersive and 2D entry points on each supported Quest generation.
2. Confirm controller ray input, hand-pointer input where supported, focus, text scaling, panel readability, and system back / home behavior.
3. Suspend and resume the app while VPN is connected; verify that the existing foreground service and tunnel lifecycle remain correct.
4. Exercise VPN consent, connect, disconnect, profile selection, and recovery after network loss.
5. Verify that the 2D panel works without entering immersive mode.
6. Inspect the final APK for only arm64 native libraries, all required Stun runtime assets, and the expected manifest declarations.

The first delivery intentionally does not claim a 3D network topology or multiple independent diagnostic panels. Those can be added after physical-device validation of the shared control panel.

## VPN disclosure and consent sequence

Both the 2D panel and immersive entry points must show the versioned Stun VPN data disclosure before invoking Android's `VpnService.prepare()`. The user must affirmatively accept the disclosure first; declining leaves the VPN disconnected. Android's system VPN authorization is a separate subsequent consent step. Keep both entry points aligned when changing VPN startup behavior.
