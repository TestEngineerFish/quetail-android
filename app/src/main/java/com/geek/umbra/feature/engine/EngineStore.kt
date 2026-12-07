// 引擎设置页共用的状态。对象单例对应 iOS 的进程级 Store；数据全是服务端权威，不落本地。
package com.geek.umbra.feature.engine

import com.geek.umbra.net.ApiResult
import com.geek.umbra.net.HttpResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object EngineStore {
    private val _feature = MutableStateFlow(EngineFeatureState.Unknown)
    val feature: StateFlow<EngineFeatureState> = _feature
    private val _catalog = MutableStateFlow<EngineCatalog?>(null)
    val catalog: StateFlow<EngineCatalog?> = _catalog
    private val _chain = MutableStateFlow<EngineChain?>(null)
    val chain: StateFlow<EngineChain?> = _chain
    private val _keys = MutableStateFlow<List<EngineKeyRow>>(emptyList())
    val keys: StateFlow<List<EngineKeyRow>> = _keys
    private val _switches = MutableStateFlow<List<EngineSwitchRow>>(emptyList())
    val switches: StateFlow<List<EngineSwitchRow>> = _switches
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** 冷启动 / 进设置时问一次。只有接口明确回 feature_disabled + engine_chains_off 才隐藏入口。 */
    suspend fun probeFeature() {
        val (_, err) = EngineApi.catalog()
        applyFeatureError(err)
    }

    private fun applyFeatureError(err: HttpResult?) {
        if (err is HttpResult.Fail && err.code == "feature_disabled") {
            _feature.value = if (EngineApi.disabledState(err.body) == "engine_keys_off") EngineFeatureState.KeysOff else EngineFeatureState.ChainsOff
        } else if (err !is HttpResult.Offline) _feature.value = EngineFeatureState.On
    }

    suspend fun loadAll() {
        val (cat, catErr) = EngineApi.catalog()
        applyFeatureError(catErr)
        if (cat != null) _catalog.value = cat
        val (ch, chErr) = EngineApi.chain()
        if (ch != null) _chain.value = ch
        val (ks, keyErr) = EngineApi.keys()
        if (keyErr == null) _keys.value = ks
        _error.value = listOfNotNull(catErr, chErr).firstOrNull()?.let { failureText(it) }
    }

    suspend fun loadSwitches(taskId: String? = null) {
        val (rows, err) = EngineApi.switches(taskId)
        if (err == null) _switches.value = rows else _error.value = failureText(err)
    }

    /** 保存顺序。409 时调用方重拉后再提示；这里不猜服务端版本。 */
    suspend fun saveChain(keys: List<String>): ApiResult<EngineChain> {
        val cur = _chain.value ?: return ApiResult.Err(0, "not_loaded", "模型顺序还没拉到")
        val r = EngineApi.saveChain(keys, cur.version)
        if (r is ApiResult.Ok) _chain.value = r.value
        return r
    }

    suspend fun addKey(source: String, label: String, secret: String): ApiResult<EngineKeyRow> {
        val r = EngineApi.addKey(source, label, secret)
        if (r is ApiResult.Ok) refreshKeys()
        return r
    }

    suspend fun refreshKeys() {
        val (ks, err) = EngineApi.keys()
        if (err == null) _keys.value = ks
    }

    fun failureText(err: HttpResult): String = when (err) {
        is HttpResult.Fail -> err.detail ?: err.code ?: "HTTP ${err.status}"
        is HttpResult.Offline -> "连不上服务端"
        is HttpResult.Blocked -> "未登录"
        is HttpResult.Ok -> ""
    }

    fun clear() {
        _feature.value = EngineFeatureState.Unknown
        _catalog.value = null; _chain.value = null; _keys.value = emptyList(); _switches.value = emptyList(); _error.value = null
    }
}
