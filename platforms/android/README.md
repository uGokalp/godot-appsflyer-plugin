# Android

One AAR registers the same `AppsFlyerGodotPlugin` singleton, methods and signals as iOS. `android_export_plugin.gd` adds it, AppsFlyer 7.0.4 and the Play install referrer to a Gradle export. Nothing needs setting in the preset except the Gradle build.

`scripts/build.sh` runs the gate tests and writes `addons/appsflyer/android/AppsFlyerGodotPlugin.aar`.

## Different from iOS

- `init()` needs only the dev key. The app is known by its package name.
- There is no tracking prompt: `request_tracking_authorization()` returns `false` and `get_att_status()` returns `-1`. SKAN calls do nothing.
- The native `set_consent()` takes 1, 0 or -1 for unknown, because Godot cannot pass null for a bool. The facade converts.
- `adb shell setprop log.tag.AppsFlyerGodot DEBUG` before a launch shows the SDK log of any build.

## Late start

The SDK reports "session ready" only for a foreground it saw begin. A game that calls `init()` after a consent form missed that, so the install would go unreported until the player came back. Two seconds after `init()` the bridge starts the session itself, and at the next background it calls `onPause()`, or the SDK would drop the following start as a duplicate.

Verified on an Android 37 emulator with Junk Drawer (2026-12-23): one start on the first launch and one per return, install referrer collected. Not verified: deep links, ad revenue, and anything in the dashboard.
