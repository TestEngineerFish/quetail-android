package com.geek.quetail.net

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.quetailStore by preferencesDataStore("quetail_prefs")

/** 全工程共用的 JSON 配置：宽松解码 —— 服务端多给字段、少给字段、给 null 都不许整条解码失败（iOS AuthUser 那次事故）。 */
val QuetailJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
    encodeDefaults = true
}

/**
 * 本机配置 —— 对应 iOS 存在 App Group UserDefaults 里的那批键，键名照搬。
 *
 * DataStore 是异步的，而 HTTP 拦截器、WS 拼地址要同步读。所以启动时阻塞读一次，之后全靠
 * `snapshot`（一个随写入实时更新的 StateFlow）。写入走协程，写完 snapshot 自动跟上。
 */
class Prefs(private val context: Context, private val scope: CoroutineScope) {
    object K {
        val serverUrl = stringPreferencesKey("quetail.serverUrl")
        /** 隐私政策同意时间（epoch 秒；0 = 还没同意）。#34：同意前不发任何请求。 */
        val privacyConsentedAt = longPreferencesKey("quetail.privacyConsentedAt")
        val clientId = stringPreferencesKey("quetail.clientId")
        val deviceName = stringPreferencesKey("quetail.deviceName")
        val allowDeviceSend = booleanPreferencesKey("quetail.allowDeviceSend")
        val autoApproveOperate = booleanPreferencesKey("quetail.autoApproveOperate")
        val ledger = stringPreferencesKey("quetail.money.ledger")
        val standalone = booleanPreferencesKey("quetail.standalone")
        val signedOut = booleanPreferencesKey("quetail.session.signedOut")
        val appearance = stringPreferencesKey("quetail.appearance")
        val language = stringPreferencesKey("appLanguage")
        val lastSignedOutByUser = booleanPreferencesKey("quetail.session.userSignedOut")
        /** 问过通知权限没有（Android 13+ 系统不告诉 App「从没问过」和「拒过」的区别，只能自己记）。 */
        val notifyAsked = booleanPreferencesKey("quetail.notify.asked")
        /** 只记在线邮件翻译的会话指纹，切换服务或重新登录必须再次说明。 */
        val mailTranslationConsent = stringPreferencesKey("mail.translation.consent.v1")
        /** 账号页存储条幅「不再提示」（iOS StorageRules.silenceKey，只收 warn 档那条）。 */
        val storageWarnSilenced = booleanPreferencesKey("storage.warnBannerSilenced")
        /** 选着的主题 id（iOS `ThemeStore.selectedKey`）。默认主题 = 这个键不存在。 */
        val themeId = stringPreferencesKey("quetail.themeId")
    }

    private val store = context.quetailStore

    val snapshot: StateFlow<Preferences> = runBlocking {
        val first = runCatching { store.data.first() }.getOrDefault(emptyPreferences())
        store.data.stateIn(scope, SharingStarted.Eagerly, first)
    }

    init {
        // 首次启动生成本机 id，之后固定。iOS 是 "ios-" + UUID 前 8 位，这里 "android-"。
        if (snapshot.value[K.clientId].isNullOrEmpty()) {
            val id = "android-" + UUID.randomUUID().toString().take(8)
            runBlocking { store.edit { it[K.clientId] = id } }
        }
    }

    operator fun <T> get(key: Preferences.Key<T>): T? = snapshot.value[key]

    fun <T> set(key: Preferences.Key<T>, value: T?) {
        scope.launch {
            store.edit { if (value == null) it.remove(key) else it[key] = value }
        }
    }

    /** 同步写：少数必须「写完再继续」的地方用（会话守卫先写标记再逐项执行）。 */
    fun <T> setNow(key: Preferences.Key<T>, value: T?) = runBlocking {
        store.edit { if (value == null) it.remove(key) else it[key] = value }
    }

    /**
     * 服务器地址。iOS 界面上是只读的（这一版写死），全仓没有任何地方赋值 —— 这里同。
     * setter 留着给将来的「连接」页用：去首尾空白和末尾 `/`。
     */
    var serverUrl: String
        get() = OfficialServer.effective(this[K.serverUrl])
        set(v) = set(K.serverUrl, OfficialServer.effective(v.trim().trimEnd('/')))

    val clientId: String get() = this[K.clientId] ?: "android-unknown"

    /** 本进程已确认落盘的同意标记。snapshot 是异步流，刚写完立刻读可能还是旧值；同意不可撤销，所以内存里只许从 false 翻 true。 */
    @Volatile private var privacyConsentRecorded = false

    /** 隐私政策同意过没有（#34）。同意时间只在本机：卸载重装会重新问，符合「同意记录只在本机」的语义。 */
    val privacyConsented: Boolean get() = privacyConsentRecorded || (this[K.privacyConsentedAt] ?: 0L) > 0L

    /** 记下同意时间（只记一次）。同步写：写完 UI 立刻翻页、随即要跑登录门，且用户可能马上杀掉进程，必须落盘再继续。 */
    fun recordPrivacyConsent() {
        if (!privacyConsented) {
            setNow(K.privacyConsentedAt, System.currentTimeMillis() / 1000)
            privacyConsentRecorded = true
        }
    }

    val deviceName: String
        get() = this[K.deviceName]?.takeIf { it.isNotBlank() }
            ?: listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android" }

    var allowDeviceSend: Boolean
        get() = this[K.allowDeviceSend] ?: false
        set(v) = set(K.allowDeviceSend, v)

    var autoApproveOperate: Boolean
        get() = this[K.autoApproveOperate] ?: false
        set(v) = set(K.autoApproveOperate, v)

    var standalone: Boolean
        get() = this[K.standalone] ?: false
        set(v) = set(K.standalone, v)

    val signedOut: Boolean get() = this[K.signedOut] ?: false
}
