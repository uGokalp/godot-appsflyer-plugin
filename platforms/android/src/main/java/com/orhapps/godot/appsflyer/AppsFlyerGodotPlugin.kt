package com.orhapps.godot.appsflyer

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.appsflyer.AppsFlyerLib
import com.appsflyer.share.AFAdRevenueData
import com.appsflyer.share.AppsFlyerConsent
import com.appsflyer.share.AppsFlyerConversionListener
import com.appsflyer.share.MediationNetwork
import com.appsflyer.share.attribution.AppsFlyerRequestListener
import com.appsflyer.share.deeplink.DeepLinkResult
import org.godotengine.godot.Dictionary
import org.godotengine.godot.Godot
import org.godotengine.godot.plugin.GodotPlugin
import org.godotengine.godot.plugin.SignalInfo
import org.godotengine.godot.plugin.UsedByGodot
import org.json.JSONArray
import org.json.JSONObject

class AppsFlyerGodotPlugin(godot: Godot) : GodotPlugin(godot) {

    private companion object {
        const val TAG = "AppsFlyerGodot"
        const val NO_TRACKING_PROMPT = -1
        const val READY_WAIT_MS = 2000L

        /** Indexed by the facade's MediationNetwork values, which start at 1. */
        val NETWORKS = arrayOf(
            MediationNetwork.GOOGLE_ADMOB, MediationNetwork.IRONSOURCE, MediationNetwork.APPLOVIN_MAX,
            MediationNetwork.FYBER, MediationNetwork.APPODEAL, MediationNetwork.ADMOST, MediationNetwork.TOPON,
            MediationNetwork.TRADPLUS, MediationNetwork.YANDEX, MediationNetwork.CHARTBOOST, MediationNetwork.UNITY,
            MediationNetwork.TOPON_PTE, MediationNetwork.CUSTOM_MEDIATION, MediationNetwork.DIRECT_MONETIZATION_NETWORK,
        )
    }

    private val sdk get() = AppsFlyerLib.getInstance()
    private val main = Handler(Looper.getMainLooper())
    private val app: Context? get() = activity?.applicationContext

    /** Touched on the main thread only. */
    private val gate = SessionGate()
    private var resumed = false
    private var startedUnseen = false

    @Volatile private var initialized = false
    @Volatile private var stopped = false
    private var debug = false
    private var anonymized = false
    private var tcfCollection = false
    private var consent: AppsFlyerConsent? = null
    private var customerUserId = ""

    override fun getPluginName() = "AppsFlyerGodotPlugin"

    override fun getPluginSignals() = setOf(
        SignalInfo("conversion_data_received", Dictionary::class.java),
        SignalInfo("conversion_data_failed", String::class.java),
        SignalInfo("deep_link_received", Dictionary::class.java),
        SignalInfo("att_status_received", Int::class.javaObjectType),
        SignalInfo("event_logged", String::class.java, Boolean::class.javaObjectType, Int::class.javaObjectType),
    )

    override fun onMainResume() {
        main.post { resumed = true }
    }

    override fun onMainPause() {
        main.post { resumed = false }
    }

    override fun onMainStop() {
        main.post {
            gate.onBackground()
            // The SDK did not see this foreground begin, so it would take the next start for a duplicate.
            if (startedUnseen) app?.let(sdk::onPause)
            startedUnseen = false
        }
    }

    @UsedByGodot
    fun init(dev_key: String, apple_app_id: String, onelink_custom_domains: Array<String>) {
        val context = app
        if (initialized || context == null || dev_key.isEmpty()) {
            Log.e(TAG, "init() needs a dev key and an activity, and runs once.")
            return
        }
        // `adb shell setprop log.tag.AppsFlyerGodot DEBUG` shows the SDK log of any build.
        sdk.setDebugLog(debug || Log.isLoggable(TAG, Log.DEBUG))
        sdk.anonymizeUser(anonymized)
        if (tcfCollection) sdk.enableTCFDataCollection(true)
        consent?.let(sdk::setConsentData)
        if (customerUserId.isNotEmpty()) sdk.setCustomerUserId(customerUserId)
        if (onelink_custom_domains.isNotEmpty()) sdk.setOneLinkCustomDomain(*onelink_custom_domains)
        sdk.subscribeForDeepLink(::onDeepLink)
        sdk.init(dev_key, conversionListener, context)
        if (stopped) sdk.stop(true, context)
        initialized = true
        main.post {
            activity?.let(sdk::collectDataFromLauncherActivity)
            sdk.registerSessionReadyListener { main.post { startIf(gate.onSessionReady()) } }
            // The SDK never reports the foreground it was initialized in when the activity had already resumed,
            // for example after a consent form. Without this the install itself would go unreported.
            main.postDelayed({
                if (resumed && gate.onSessionReady()) {
                    startedUnseen = true
                    startIf(true)
                }
            }, READY_WAIT_MS)
        }
    }

    @UsedByGodot
    fun start() {
        main.post { startIf(gate.requestStart()) }
    }

    private fun startIf(release: Boolean) {
        if (!release) return
        Log.d(TAG, "start")
        sdk.start()
    }

    @UsedByGodot
    fun set_customer_user_id(id: String) {
        customerUserId = id
        if (initialized) sdk.setCustomerUserId(id)
    }

    @UsedByGodot
    fun set_debug(enabled: Boolean) {
        debug = enabled
        if (initialized) sdk.setDebugLog(enabled)
    }

    @UsedByGodot
    fun disable_skan(disabled: Boolean) = Unit

    @UsedByGodot
    fun set_stopped(stop: Boolean) {
        stopped = stop
        val context = app
        if (initialized && context != null) sdk.stop(stop, context)
    }

    @UsedByGodot
    fun is_stopped(): Boolean = stopped

    @UsedByGodot
    fun set_anonymize_user(enabled: Boolean) {
        anonymized = enabled
        if (initialized) sdk.anonymizeUser(enabled)
    }

    /** Godot cannot pass null for a Boolean, so the answers are 1, 0 or -1 for unknown. */
    @UsedByGodot
    fun set_consent(subject_to_gdpr: Boolean, data_usage: Int, ads_personalization: Int, ad_storage: Int) {
        val answers = AppsFlyerConsent(subject_to_gdpr, answer(data_usage), answer(ads_personalization), answer(ad_storage))
        consent = answers
        if (initialized) sdk.setConsentData(answers)
    }

    private fun answer(value: Int): Boolean? = if (value < 0) null else value > 0

    @UsedByGodot
    fun enable_tcf_data_collection(enabled: Boolean) {
        tcfCollection = enabled
        if (initialized) sdk.enableTCFDataCollection(enabled)
    }

    @UsedByGodot
    fun request_tracking_authorization(timeout_sec: Double): Boolean = false

    @UsedByGodot
    fun get_att_status(): Int = NO_TRACKING_PROMPT

    @UsedByGodot
    fun log_event(name: String, params: Dictionary) {
        val context = app
        if (!initialized || context == null) {
            Log.e(TAG, "call init() before log_event().")
            return
        }
        sdk.logEvent(context, name, toMap(params), object : AppsFlyerRequestListener {
            override fun onSuccess() = emitSignal("event_logged", name, true, 0)
            override fun onError(code: Int, message: String) = emitSignal("event_logged", name, false, code)
        })
    }

    @UsedByGodot
    fun log_ad_revenue(monetization_network: String, mediation_network: Int, currency: String, revenue: Double, params: Dictionary) {
        val network = NETWORKS.getOrNull(mediation_network - 1)
        if (!initialized || network == null || !revenue.isFinite()) {
            Log.e(TAG, "log_ad_revenue() needs init(), a known mediation network and a finite amount.")
            return
        }
        sdk.logAdRevenue(AFAdRevenueData(monetization_network, network, currency, revenue), toMap(params))
    }

    @UsedByGodot
    fun get_appsflyer_id(): String {
        val context = app
        return if (initialized && context != null) sdk.getAppsFlyerUID(context).orEmpty() else ""
    }

    private val conversionListener = object : AppsFlyerConversionListener {
        override fun onConversionDataSuccess(data: Map<String, Any?>) = emitSignal("conversion_data_received", toDictionary(data))
        override fun onConversionDataFail(error: String?) = emitSignal("conversion_data_failed", error.orEmpty())
    }

    private fun onDeepLink(result: DeepLinkResult) {
        val link = result.deepLink
        val data = Dictionary()
        data["status"] = when (result.status) {
            DeepLinkResult.Status.FOUND -> "found"
            DeepLinkResult.Status.NOT_FOUND -> "not_found"
            else -> "failure"
        }
        data["deeplink_value"] = link?.deepLinkValue
        data["is_deferred"] = link?.isDeferred == true
        data["click_event"] = link?.clickEvent?.let(::toGodot) ?: Dictionary()
        result.error?.let { data["error"] = it.name }
        emitSignal("deep_link_received", data)
    }

    private fun toDictionary(map: Map<*, *>): Dictionary {
        val result = Dictionary()
        for ((key, value) in map) result[key.toString()] = toGodot(value)
        return result
    }

    private fun toGodot(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is String, is Boolean, is Int, is Long, is Double -> value
        is Float -> value.toDouble()
        is Map<*, *> -> toDictionary(value)
        is JSONObject -> toDictionary(value.keys().asSequence().associateWith(value::opt))
        is Collection<*> -> value.map(::toGodot).toTypedArray()
        is JSONArray -> Array(value.length()) { toGodot(value.opt(it)) }
        else -> value.toString()
    }

    private fun toMap(params: Dictionary): Map<String, Any?> = params.entries.associate { it.key.toString() to toSdk(it.value) }

    private fun toSdk(value: Any?): Any? = when (value) {
        is Double -> value.takeIf(Double::isFinite)
        is Float -> value.takeIf(Float::isFinite)
        is Dictionary -> toMap(value)
        is Array<*> -> value.map(::toSdk)
        is IntArray -> value.toList()
        is LongArray -> value.toList()
        is ByteArray -> value.toList()
        is FloatArray -> value.map(::toSdk)
        is DoubleArray -> value.map(::toSdk)
        else -> value
    }
}
