# Android TV / Google Play release compliance

This checklist separates repository-enforced requirements from Play Console and device-review work. A passing build does **not** guarantee Google Play approval.

## Enforced in this repository

- [x] TV entry point declares `android.software.leanback` as required.
- [x] Touchscreen and unsupported TV hardware features (faketouch, telephony, camera/autofocus/flash, NFC, location/GPS, microphone, sensors, Wi-Fi, and BLE) are declared optional so Play does not filter Ethernet-only or headless TV devices.
- [x] TV launcher activity is landscape and uses `LEANBACK_LAUNCHER`.
- [x] TV launcher icon is an adaptive vector icon with separate foreground/background layers. The fox artwork is derived from the phone vector artwork and constrained to the 72dp safe zone of a 108dp canvas.
- [x] TV banner is a rectangular 16:9 vector `layer-list` with separate background/foreground layers (not an adaptive icon, so no launcher mask can crop the banner), a full-bleed opaque background, and the exact `Stun TV` brand wordmark. Each 160dp × 90dp vector layer rasterizes to 320 × 180 px at xhdpi; localized xhdpi banner resources exist for all supported TV locales.
- [x] A matching banner resource exists for every currently declared TV locale: default, German, French, Japanese, Simplified Chinese, and Traditional Chinese. The product name remains the untranslated brand name `Stun TV` in all locales, matching the launcher label.
- [x] Unit tests compare TV icon vector paths and gradient stops against the phone artwork, check the safe-zone transform, verify banner dimensions/locales, and assert the manifest references.
- [x] Release workflow defaults to generating an Android App Bundle. Release-event builds always request AAB output.
- [x] PR CI builds the TV release AAB and verifies that it contains both `armeabi-v7a` and `arm64-v8a`; it checks every packaged 32/64-bit native shared library's ELF `PT_LOAD` alignment is at least 16 KB.
- [x] VPN foreground service uses Android 14+ `systemExempted` in both manifest and runtime `startForeground`; TProxy/WebUI keepalive remain `specialUse` and declare reviewable subtype explanations across all five form factors.
- [x] Before first VPN use, a separate, versioned, localized disclosure explains on-device processing of destination IP/DNS/SNI metadata, sending selected traffic through the configured tunnel, SSH/Noise payload encryption, intermediary proxy/CDN metadata visibility, and what the selected remote-node operator may observe. Declining blocks VPN startup; boot and non-UI starts cannot bypass the acceptance gate.
- [x] The pinned `myssh` transport path runs every selected transport through `DialNode` → `dialSSH` → `ssh.NewClientConn`, with an explicit AES-GCM / ChaCha20-Poly1305 cipher allowlist. Disabling optional outer TLS (including XHTTP over HTTP) does not disable the inner SSH payload encryption. A source-level regression test guards this invariant.

## Phone-only sensitive permission review

- [x] The phone app's per-app routing selector shows a separate, localized affirmative disclosure before reading the installed-app inventory. If Usage Access has already been granted, the disclosure also explains the optional seven-day usage summary. Declining closes the selector without disabling the rest of Stun.
- [x] The consent is shared with core services: WebUI `/api/apps`, WebUI `/api/app-icon` and MCP `get_app_filter_list` refuse app metadata access until the current disclosure version is accepted. WebUI/MCP clients permitted by the configured authentication mode can receive app names, package IDs, system-app status and filter-selection status; WebUI clients can additionally receive version details and request app icons. UsageStats stay on-device.
- [ ] The phone artifact declares `QUERY_ALL_PACKAGES`, a restricted permission. Submit the Play Console Permissions Declaration Form and justify why broad package visibility is necessary for the user-facing per-app VPN routing selector. Clearly document per-app routing in the phone listing and explain that the inventory is returned only to WebUI/MCP clients that can access the service under its configured authentication mode, and only when requested, is not used for ads or analytics, and is not uploaded to Stun cloud services or VPN remote nodes. Approval is not guaranteed; if Play does not accept the justification, remove broad visibility and redesign the selector around narrower package visibility.
- [ ] Review whether `PACKAGE_USAGE_STATS` is still needed. It is optional and only read when Usage Access is already granted; keep the disclosure and Data safety declarations aligned with the shipped behavior.
- [x] The TV manifest does not request `QUERY_ALL_PACKAGES` or `PACKAGE_USAGE_STATS`; these permissions are phone-only.

- [x] Removed the unused phone-only `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission: the app has no direct request/intent flow for a system battery-optimization exemption, so it should not declare this restricted permission. Normal foreground-service and wake-lock behavior remains unchanged.

## Required before submitting the TV release

- [ ] Upload the signed TV `.aab` from the release build. Do not submit a TV APK as the Play publishing artifact.
- [ ] Upload the Play Store listing icon as a **512 × 512 px 32-bit PNG with alpha**, sRGB, at most 1 MB. This is a Play Console marketing export; the Android app's launcher resource remains vector/adaptive XML. Do not pre-round or add a drop shadow; Play applies its own mask and shadow.
- [ ] Upload at least one **unaltered, high-resolution 16:9 Android TV screenshot** captured from the current TV app running on a TV device/emulator. Google Play also requires at least two screenshots across different device types overall. Do not use a phone screenshot in the TV slot, device frame, mock-up, or generated marketing image.
- [ ] Upload the separate Play Console Android TV banner asset: **1280 × 720 px**, JPEG or 24-bit PNG with no alpha. This is distinct from the in-app `android:banner` vector resource (320 × 180 px at xhdpi). Keep the title and artwork consistent between both assets.
- [ ] Test on a real Android TV / Google TV device and a TV emulator: cold launch, D-pad navigation through every screen and dialog, Back behavior, focus visibility, landscape layout/overscan, connect/disconnect, background/foreground transitions, and no crashes or blank screens.
- [ ] Ensure the Play listing accurately describes the features available in the TV artifact; do not advertise mobile-only or unavailable TV functionality.
- [ ] Complete the Google Play **VpnService declaration**. Stun's TV artifact declares and uses `VpnService`; the declaration and review video must accurately show the VPN as a core function and demonstrate its use. Document VPN use in the store listing.
- [ ] In Play Console's Foreground Service declaration, declare `systemExempted` for the active VPN service and `specialUse` for the user-enabled TProxy/WebUI services; provide a clear justification and review evidence for each `specialUse` use case.
- [ ] Run device-level packet and interoperability checks for every shipped transport and service mode to confirm the SSH/Noise encryption path is active and no fallback bypasses it. The source-level test guards the current implementation but is not a substitute for runtime verification.
- [ ] Reconcile the in-app VPN disclosure, Data safety form, and privacy policy with the final packet-inspection/routing implementation and every supported transport. Update the disclosure version and translations whenever the data types, purpose, or sharing practices change. Do not rely only on the store listing or privacy-policy URL.
- [ ] If the app requires account sign-in or gated credentials for review, provide working reviewer access in Play Console. If no sign-in is required, this item does not apply.
- [ ] Upload the required Play feature graphic: **1024 × 500 px**, JPEG or 24-bit PNG without alpha; provide appropriate alt text for graphics and screenshots.
- [ ] Keep the localized short description within the 80-character limit and ensure listing claims match the shipped TV features.
- [ ] Complete content rating, target-audience, ads, app-access, and other Play Console declarations truthfully for the shipped TV artifact.

## Official references

- [Android TV app quality](https://developer.android.com/develop/adaptive-apps/quality-guidelines/tv-app-quality)
- [Android TV app icon and banner guidelines](https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines)
- [Google Play Android TV listing and quality checks](https://support.google.com/googleplay/android-developer/answer/18058043)
- [Google Play VpnService policy](https://support.google.com/googleplay/android-developer/answer/18265346)
- [VpnService declaration and review-video guidance](https://support.google.com/googleplay/android-developer/answer/12564964)
- [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311)
