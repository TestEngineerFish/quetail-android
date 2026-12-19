// 引擎设置页共用的状态。对象单例对应 iOS 的进程级 Store；数据全是服务端权威，不落本地。
// P2 起目录与模型链按岗位分桶（secretary / coding / review），秘书页、岗位页、选择器各取自己那一桶。
package com.geek.quetail.feature.engine

import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.net.ApiResult
import com.geek.quetail.net.HttpResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object EngineStore {
    private val _feature = MutableStateFlow(EngineFeatureState.Unknown)
    val feature: StateFlow<EngineFeatureState> = _feature
    private val _catalogs = MutableStateFlow<Map<String, EngineCatalog>>(emptyMap())
    val catalogs: StateFlow<Map<String, EngineCatalog>> = _catalogs
    private val _chains = MutableStateFlow<Map<String, EngineChain>>(emptyMap())
    val chains: StateFlow<Map<String, EngineChain>> = _chains
    private val _keys = MutableStateFlow<List<EngineKeyRow>>(emptyList())
    val keys: StateFlow<List<EngineKeyRow>> = _keys
    private val _switches = MutableStateFlow<List<EngineSwitchRow>>(emptyList())
    val switches: StateFlow<List<EngineSwitchRow>> = _switches
    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors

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

    /** 拉一个岗位的目录与链。keys 是全账户共用，只有秘书页需要时顺带刷新。 */
    suspend fun loadAll(role: String = "secretary", includeKeys: Boolean = role == "secretary") = coroutineScope {
        val catJob = async { EngineApi.catalog(role) }
        val chainJob = async { EngineApi.chain(role) }
        val keyJob = if (includeKeys) async { EngineApi.keys() } else null
        val (cat, catErr) = catJob.await()
        val (ch, chErr) = chainJob.await()
        applyFeatureError(catErr)
        if (cat != null) _catalogs.value = _catalogs.value + (role to cat)
        if (ch != null) _chains.value = _chains.value + (role to ch)
        keyJob?.await()?.let { (ks, keyErr) -> if (keyErr == null) _keys.value = ks }
        val err = listOfNotNull(catErr, chErr).firstOrNull()
        _errors.value = if (err != null) _errors.value + (role to failureText(err)) else _errors.value - role
    }

    /** 秘书主页要显示编码 / 验收两行摘要，三条链一起拉；失败不影响已经拿到的岗位。 */
    suspend fun loadOverview() {
        loadAll("secretary", includeKeys = true)
        loadAll("coding", includeKeys = false)
        loadAll("review", includeKeys = false)
    }

    suspend fun loadSwitches(taskId: String? = null) {
        val (rows, err) = EngineApi.switches(taskId)
        if (err == null) _switches.value = rows else _errors.value = _errors.value + ("switches" to failureText(err))
    }

    /** 保存顺序。409 时调用方重拉后再提示；这里不猜服务端版本。 */
    suspend fun saveChain(keys: List<String>, role: String = "secretary"): ApiResult<EngineChain> {
        val cur = _chains.value[role] ?: return ApiResult.Err(0, "not_loaded", uiStr(R.string.es_chains_not_loaded))
        val r = EngineApi.saveChain(keys, cur.version, role)
        if (r is ApiResult.Ok) _chains.value = _chains.value + (role to r.value)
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
        is HttpResult.Offline -> uiStr(R.string.es_offline2)
        is HttpResult.Blocked -> uiStr(R.string.es_not_signed_in)
        is HttpResult.Ok -> ""
    }

    /** 登出时清掉链与目录：联网功能的页面在守卫「关」之后不该还挂着上一账号的引擎信息。 */
    fun clear() {
        _chains.value = emptyMap()
        _catalogs.value = emptyMap()
        _errors.value = emptyMap()
    }
}
