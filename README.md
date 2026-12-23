# Godot AppsFlyer plugin

AppsFlyer SDK 7 for Godot 4.7, on iOS and Android. The plugin covers attribution, conversion data, unified deep linking, ATT, GDPR/DMA consent, opt-out, in-app events and ad revenue. It has three parts:

- a static `.gdip` bridge (`platforms/ios`)
- an `AppsFlyer` autoload, which is the only API game code uses
- an iOS export plugin that writes the plist keys and the Universal Links entitlement

The editor and desktop exports no-op. Android has the same methods and signals through an AAR; what differs is in `platforms/android/README.md`.

Purchases are out of scope. Revenue goes through RevenueCat's server-side AppsFlyer integration (see [RevenueCat](#revenuecat)). Do not also log `af_purchase`, because that double-counts revenue.

## Status

v1 for iOS works end to end on a real device (iPhone 15 Pro, iOS 26.6.2, AppsFlyer SDK 7.0.2, Godot 4.7.2), with debug and release builds:

| Check | Result |
| --- | --- |
| Plugin loads, AppsFlyer id generated | ✅ |
| ATT prompt with the configured text; the session starts only after the answer; the IDFA reaches AppsFlyer | ✅ |
| Exactly one session start per foreground, including when the ATT sheet closes | ✅ |
| `log_event` → `event_logged(name, true, 0)` | ✅ |
| Conversion data: organic, and non-organic from a OneLink click | ✅ |
| Unified deep linking: warm, cold (killed app) and deferred (fresh install, `is_deferred: true`) | ✅ |
| Release archive: release bridge links, `AppsFlyerLib_Privacy.bundle` is inside the `.app` | ✅ |
| 0.2.0, guided run (`device_test.sh guided`, 2026-10-27): deny gives one start after the answer; a 10 s timeout starts the session and the later Allow is still reported with no second start; ATT requested after start survives a background/foreground cycle with no new start until the answer; cold OneLink `found` once with one start; deferred OneLink `found` with `is_deferred: true` and Non-organic conversion data | ✅ |
| 0.2.0, automated run (`device_test.sh`, 2026-10-27): one start after the ATT answer and one per foreground; `consent_data.manual` with all four fields in the launch request; ad revenue posted with network, mediation, revenue, currency and extra params; `set_stopped(true)` sends no launch or event; SKAN and AdAttributionKit postback keys and the privacy bundle `Info.plist` are in the build | ✅ |

Not yet verified on a device: branded (non-`onelink.me`) domains, the suppressed-prompt retry, the ad revenue dashboard report, and whether Apple actually delivers postback copies (items 7, 9 and 12 in the device test plan).

Size: the bridge xcframework is about 0.5 MB for device and simulator together; only the device slice is linked, and the linker strips unused code. The AppsFlyer SDK is the larger addition. Nothing is added to the `.pck`.

Contributors and agents: see `CLAUDE.md` for the repo layout and conventions, and `docs/platform-notes.md` for the verified Godot, SDK and iOS behavior the code relies on.

## Pins

| Component | Version | Where |
| --- | --- | --- |
| Godot headers and templates | 4.7.2 | `platforms/ios/scripts/fetch_godot_headers.sh` (`GODOT_VERSION`) |
| AppsFlyerLib (static, non-strict) | 7.0.2, sha256-verified | `platforms/ios/scripts/fetch_appsflyer_sdk.sh` |
| Minimum iOS | 14.0 | matches the Godot 4.7 template |

Rebuild the bridge when the Godot patch version changes. The bridge is compiled against engine headers, and its debug and release builds must match the template ABI (`DEBUG_ENABLED` is defined only for the debug build).

## Build

```sh
platforms/ios/scripts/build.sh
```

The script needs Xcode, and it needs `scons` the first time (for the generated Godot headers). `platforms/ios/vendor/` is not checked in: the script runs `fetch_appsflyer_sdk.sh`, which downloads the pinned SDK and verifies its sha256, whenever it is missing. It writes the following files into `platforms/godot_editor/ios/plugins/appsflyer/`:

- `AppsFlyerGodotPlugin.gdip`
- `AppsFlyerGodotPlugin.{debug,release}.xcframework`, which is the bridge only (about 0.5 MB)
- `AppsFlyerLib.xcframework`, with iOS device and simulator slices only (6.6 MB, down from 21 MB)
- `AppsFlyerLib_Privacy.bundle`, the SDK's `PrivacyInfo.xcprivacy`
- `.gdignore`, which stops the editor from importing the SDK's `.json` files into the `.pck`

The `.gdip` links `AppsFlyerLib` onto the app target, copies the privacy bundle into the app, and names the system frameworks. No project patching is needed for linking.

## Release

Push a tag `vX.Y.Z` that matches `version` in `platforms/godot_editor/addons/appsflyer/plugin.cfg`. The release workflow reruns the tests, rebuilds the iOS binaries, and publishes `godot-appsflyer-plugin-vX.Y.Z.zip`. The zip contains `addons/appsflyer` (with the Android library) and `ios/plugins/appsflyer`. Extract it into the root of a Godot project.

Pushes to `main` and pull requests run the same tests and iOS build.

To use the plugin in a game, copy `addons/appsflyer/` and `ios/plugins/appsflyer/` into the project. Enable the AppsFlyer editor plugin, which registers the `AppsFlyer` autoload. Then tick **AppsFlyerGodotPlugin** under Export → iOS → Plugins. The facade binds during construction, so earlier autoloads can initialize it from `_ready()`.

## Configure

Project settings under `appsflyer/config/`:

| Setting | Purpose |
| --- | --- |
| `dev_key` | AppsFlyer dev key. Used when `init()` gets no argument. |
| `apple_app_id` | Numeric App Store id. An `id` prefix is stripped. |
| `att_usage_description` | Written as `NSUserTrackingUsageDescription`. If it is empty, the key is not written and `request_tracking_authorization()` refuses to prompt instead of crashing. If the preset's `application/additional_plist_content` already has the key, the preset wins and the export warns. The same applies to `SKAdNetworkItems`. |
| `onelink_domains` | OneLink hosts. `go.example.com`, `https://go.example.com/path` and `applinks:go.example.com` are all accepted. They are added as `applinks:` associated domains to the exported `.entitlements`. If the preset's `entitlements/additional` already defines associated domains, this setting is ignored with a warning. Godot runs the entitlements hook only in macOS editors; on other hosts the export prints the block to paste into `entitlements/additional`. URL paths, queries, fragments and ports are removed. Hosts are lowercased. Branded hosts (anything not ending in `onelink.me`, and not a `*.` wildcard, which only the entitlement understands) are also passed to the SDK as `oneLinkCustomDomains` by `init()`. |
| `skadnetwork_ids` | Optional `SKAdNetworkItems`. Empty by default. Copy the list from the AppsFlyer dashboard and do not guess it. Blank rows are skipped. |
| `skan_postback_copies` | On by default. Writes `NSAdvertisingAttributionReportEndpoint` and `AdAttributionKit` → `AttributionCopyEndpoint`, both `https://appsflyer-skadnetwork.com/`, so Apple sends AppsFlyer a copy of winning SKAN and AdAttributionKit postbacks. Keys already in the preset win. |

## Use

```gdscript
func _ready() -> void:
	AppsFlyer.conversion_data_received.connect(_on_conversion_data)
	AppsFlyer.deep_link_received.connect(_on_deep_link)

	AppsFlyer.set_debug(OS.is_debug_build())
	AppsFlyer.set_customer_user_id(user_id)          # optional, before start()
	AppsFlyer.set_consent(true, data_ok, ads_ok, storage_ok)  # EEA/UK/CH users, every launch, before start()
	AppsFlyer.init()                                 # project settings, or init(dev_key, apple_app_id)
	AppsFlyer.request_tracking_authorization(60.0)   # optional; start() waits for the answer or 60 s
	AppsFlyer.start()
```

| Method | Notes |
| --- | --- |
| `init(dev_key := "", apple_app_id := "")` | Calls `initWithDevKey:appleAppId:`, sets `oneLinkCustomDomains`, and installs the delegates and the session-ready listener. It does not start a session. |
| `start()` | Lets the session start. The native side calls the SDK's `start` once per foreground cycle when the SDK reports ready and no ATT answer is pending. |
| `request_tracking_authorization(timeout_sec := 0.0) -> bool` | Shows the ATT prompt and returns `false` if it cannot (no usage description, or off iOS). Until the answer arrives, or the timeout when one is given, no session starts, including sessions after a background/foreground cycle. The prompt is deferred until the app is active, one main-queue turn after activation. If iOS answers "not determined" (the prompt was suppressed, usually by another permission alert), it is retried once: after one second if the app is active by then, otherwise on the next activation, so the sheet appears once the other alert closes. If the retry is also suppressed, the gate stops waiting for consent. The retry still waits for the answer or the caller’s timeout. |
| `get_att_status() -> int` | Reads the status without prompting. Returns `-1` off iOS. |
| `set_customer_user_id(id)`, `set_debug(enabled)`, `disable_skan(disabled)` | These, and the consent and opt-out calls, may be called before `init()`. The values are applied when the SDK is initialized. |
| `set_consent(subject_to_gdpr, data_usage = null, ads_personalization = null, ad_storage = null)` | GDPR/DMA consent (`setConsentData:`). Google requires it for EEA users. The SDK does not persist it, so call it on every launch before `start()`, and again when the user changes their choice. Users outside GDPR scope: `set_consent(false)`. `null` means unknown. |
| `enable_tcf_data_collection(enabled)` | Lets the SDK read consent that a TCF v2 CMP stored, instead of `set_consent()`. Use one or the other. |
| `set_stopped(stopped)`, `is_stopped() -> bool` | Full opt-out: the SDK sends nothing. |
| `set_anonymize_user(enabled)` | Lighter opt-out: sessions and events are recorded without identifying the user. |
| `log_event(name, params := {})` | Params keep their types; packed arrays become arrays. NaN and infinity become `null`. Use a float for `af_revenue`. |
| `log_ad_revenue(monetization_network, mediation_network, currency, revenue, params := {})` | One impression from your ad mediation callback, for example `log_ad_revenue("applovin", AppsFlyer.MediationNetwork.APPLOVIN_MAX, "USD", 0.0021, {"ad_type": "rewarded"})`. Optional `params` keys: `country`, `ad_unit`, `ad_type`, `placement`. IAP revenue still goes through RevenueCat. |
| `get_appsflyer_id() -> String` | Returns `""` until `init()`. |
| `revenuecat_attributes() -> Dictionary` | The RevenueCat subscriber attributes for this install (see [RevenueCat](#revenuecat)). Empty until `init()`. |
| `revenuecat_attributes_for(appsflyer_id, idfv) -> Dictionary` | Static, pure: the same attributes from given ids. |

| Signal | Arguments |
| --- | --- |
| `conversion_data_received` | `Dictionary`, passed through as-is (`af_status`, `media_source`, `campaign`, …). It fires on every foreground, so the game decides whether to ignore repeats. |
| `conversion_data_failed` | `String` |
| `deep_link_received` | `Dictionary` with `status` (`found` / `not_found` / `failure`), `deeplink_value`, `is_deferred`, `click_event` and, on failure, `error` |
| `att_status_received` | `int`: 1 restricted, 2 denied, 3 authorized. A suppressed prompt ("not determined") is not reported. |
| `event_logged` | `event_name: String`, `success: bool`, `error_code: int` |

If a consent SDK shows ATT, do not call `request_tracking_authorization()`. Call `start()` once your consent flow finishes, and read the result with `get_att_status()`.

## RevenueCat

In-app purchases reach AppsFlyer, and from there Meta, from RevenueCat's server: RevenueCat's AppsFlyer integration sends each purchase under the subscriber attributes the game set. After `init()`, pass them to RevenueCat's `Purchases.setAttributes` (`set_attributes` in the Godot RevenueCat plugins):

```gdscript
AppsFlyer.init()
AppsFlyer.start()
var attributes := AppsFlyer.revenuecat_attributes()
if not attributes.is_empty():
	revenuecat.set_attributes(attributes)
```

| Attribute | Value | Why |
| --- | --- | --- |
| `$appsflyerId` | `get_appsflyer_id()` | Matches the purchase to the AppsFlyer install. |
| `$idfv` | `OS.get_unique_id()`, which on iOS is `identifierForVendor` | Meta credits a server-side purchase from a player who did not allow tracking only when the event carries both the IDFV and the IP. Left out while iOS has none to give. |
| `$ip` | `"true"` | Makes RevenueCat's backend record the request's IP, as the native SDK's `collectDeviceIdentifiers()` does. |

Without an AppsFlyer id (before `init()`) the result is empty: nothing could be matched. Set them on every launch. These attributes are the contract every game shares, so change them here, not in a game.

## How links reach the SDK

Godot 4.7 owns `UIApplicationDelegate` and uses the scene lifecycle. The bridge registers a `GDTApplicationDelegate` service before `main()` runs, using a static constructor. It cannot register from the `.gdip` initializer, because Godot calls plugin initializers while it enumerates its service list. Cold-start activities and URLs from `scene:willConnectToSession:options:`, and warm ones from `scene:continueUserActivity:` and `scene:openURLContexts:`, are buffered until `init()`. They are then forwarded to `continueUserActivity:` and `handleOpenUrl:options:` before the session-ready listener is registered.

With the scene lifecycle, the launch options never contain a cold-start Universal Link. The bridge rebuilds the `UIApplicationLaunchOptionsUserActivityDictionaryKey` entry that UIKit gives non-scene apps from the scene's web-browsing activity and passes it to `handleLaunchOptions:`, so session readiness waits for the link to resolve. The activity is also forwarded to `continueUserActivity:`, which matches the non-scene path, where UIKit delivers a cold link through both.

The start gate lives in `platforms/ios/src/session_gate.h`, a plain C++ struct with no Godot or UIKit dependencies. It tracks whether `start()` was called, whether the SDK reported the current session ready, and whether an ATT answer is pending. Each ATT request has a generation number, so a timeout left over from an earlier request cannot release a later one.

## Test

```sh
godot --headless --path platforms/godot_editor -s res://tests/run.gd
```

The headless suite runs the facade against a fake native object that implements every bound method. It covers the settings fallback and validation, forwarding of every call and its arguments, OneLink host normalization and filtering, signal relays and their cleanup, the RevenueCat attributes, the no-plugin defaults, and that the editor plugin compiles. It also runs the entitlements hook against a temporary exported project. It also checks that the plist and entitlements output parses as XML, lands in the root `<dict>`, and does not duplicate keys the preset already sets.

```sh
platforms/ios/scripts/test.sh
```

This compiles and runs the start-gate unit test on the host with `clang++`. It covers start with and without ATT, timeouts, stale timeouts, the single retry of a suppressed prompt, a timeout cancelling a pending retry, stale callbacks, once-per-foreground starts, background resets, readiness reported after backgrounding, and an ATT request made after a session already started.

Each test was checked by mutating the code under test and confirming that the test fails.

The native bridge is checked by exporting the demo and building it with Xcode. The official 4.7.2 simulator template is x86_64-only, so simulator builds need `ARCHS=x86_64`.

### Device test plan

Run these on a real device with a debug build, `set_debug(true)`, and the AppsFlyer dashboard's test device registered. Items 1–6, 8, 10, 11 and 13 have passed (see Status).

`platforms/ios/scripts/device_test.sh` automates the tap-free part: it builds, exports and signs the demo, waits for the iPhone on USB, then checks plist and entitlements, a fresh install (one start after the ATT answer, conversion data, `af_login`, consent and ad revenue in the requests), a background/foreground cycle, a warm OneLink and `set_stopped(true)`. It reads the dev key from `~/.appsflyer-godot.env` and the team, bundle, app and device ids from `.agents/device.env` (see the script header), and writes a report and redacted logs under `.agents/device-runs/`. `APPSFLYER_DEVICE_REINSTALL=0` keeps the installed app so no ATT tap is needed. `device_test.sh guided` runs items 1–3, 6 and 8 and tells you (macOS notifications) when to tap; put the OneLink in a note on the phone first. Its ATT phases sign the demo under throwaway bundle ids (`<bundle>.att<MMDDhhmm>.<n>`, created by automatic signing, uninstalled afterwards).

Practical notes from the first device pass:

- **Logs.** Godot's `print` and the SDK's debug log go to the unified log, not to stdout, so `xcrun devicectl ... --console` shows nothing useful. Use `pymobiledevice3 syslog live --udid <udid> | grep "<Binary>{<Binary>}"`. Count lines ending in `] Start` to catch duplicate sessions; `[DDL]` lines show deep-link resolution.
- **Universal Links.** The OneLink template must have Universal Links set with your Team ID and bundle ID. Check `https://<host>/.well-known/apple-app-site-association` lists `<TEAM>.<bundle>`. Apple's CDN can serve an older empty copy for hours. For testing only, change the exported entitlement to `applinks:<host>?mode=developer` and turn on Settings → Developer → Associated Domains Development; the device then fetches the file directly.
- **Opening links.** Tap links from Notes or Messages. Typing a link into Safari's address bar does not open the app.
- **New AppsFlyer apps.** While an app is "Pending" in AppsFlyer, the first conversion-data request after install can fail with "App ID is incorrect". It succeeds on the next foreground once the install is recorded.
- **Deferred deep links** are resolved by the SDK at first launch, before `start()`, so `deep_link_received` can arrive before the ATT answer. That is expected; the session itself still waits.
- **Release archives.** Godot's release export asks for an "Apple Distribution" identity. For a device-installable test archive, pass `CODE_SIGN_IDENTITY="Apple Development"` to `xcodebuild archive`.

1. Fresh install, ATT prompt: `att_status_received` fires with the answer, then the SDK log shows one launch. Deny once and allow once on separate installs.
2. ATT timeout: leave the prompt open past the timeout. The session starts after the timeout, and the later answer is still reported.
3. Background before answering: request ATT after a session has started, background and foreground before answering. No new launch is sent until the answer.
4. Conversion data: an install from a OneLink test link reports `af_status` `Non-organic` with the campaign. An organic install reports `Organic`.
5. Warm OneLink: tap a link with the app in the background. `deep_link_received` reports `found` with the `deeplink_value`.
6. Cold OneLink: kill the app, then tap a link. The scene lifecycle delivers the link through `scene:willConnectToSession:options:`. The bridge passes it to `handleLaunchOptions:` and `continueUserActivity:` before the listener is registered. `deep_link_received` reports `found` once, and the SDK log shows the launch sent after the link resolved.
7. Branded domain: repeat 5 and 6 with a link on a custom OneLink domain.
8. Deferred deep link: install from a link, then launch. `deep_link_received` reports `is_deferred` true.
9. Suppressed ATT with zero timeout: overlap another permission request with ATT, and keep the app active. Confirm the retry occurs without needing another background/foreground cycle; one launch follows its answer (or its suppression). Repeat with the app inactive through the one-second retry deadline, then foreground: measurement must resume.
10. Events: `log_event` emits `event_logged` with `success` true, and the event shows in the dashboard.
11. Consent: call `set_consent(true, true, true, true)` before `start()`. The launch request carries the consent fields (debug log). Repeat with `set_stopped(true)`: no requests at all.
12. Ad revenue: `log_ad_revenue(...)` shows in the dashboard's ad revenue report.
13. Postback copies: the exported `Info.plist` has both endpoint keys and Xcode shows `AdAttributionKit` → "Postback Copy URL".
