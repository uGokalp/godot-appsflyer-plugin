@tool
extends EditorExportPlugin

const LIBRARY := "appsflyer/android/AppsFlyerGodotPlugin.aar"
const SDK := "com.appsflyer:af-android-sdk:7.0.4"
## SDK 7 no longer brings this itself, and without it Google Play installs lose their source.
const INSTALL_REFERRER := "com.android.installreferrer:installreferrer:2.2"


func _get_name() -> String:
	return "AppsFlyerAndroid"


func _supports_platform(platform: EditorExportPlatform) -> bool:
	return platform.get_os_name() == "Android"


func _get_android_libraries(_platform: EditorExportPlatform, _debug: bool) -> PackedStringArray:
	if not FileAccess.file_exists("res://addons/" + LIBRARY):
		push_error("AppsFlyer: res://addons/%s is missing. Run platforms/android/scripts/build.sh or install the release zip." % LIBRARY)
		return []
	return [LIBRARY]


func _get_android_dependencies(_platform: EditorExportPlatform, _debug: bool) -> PackedStringArray:
	return [SDK, INSTALL_REFERRER]
