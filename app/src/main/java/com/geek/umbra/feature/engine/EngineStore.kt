// 引擎设置页共用的状态。对象单例对应 iOS 的进程级 Store；数据全是服务端权威，不落本地。
// P2 起目录与模型链按岗位分桶（secretary / coding / review），秘书页、岗位页、选择器各取自己那一桶。
package com.geek.umbra.feature.engine

import com.geek.umbra.R
import com.geek.umbra.app.uiStr
import com.geek.umbra.net.ApiResult
import com.geek.umbra.net.HttpResult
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
        // 预览注入：服务端 /engines 与 /bots 尚未部署，部署前先回一条预览引擎链，让秘书 / Bot 的模型页不连服务端也能验收。
        // 下面 return@coroutineScope 之后的真实接线在服务端上线时恢复（把这段提前返回删掉即可）。
        val previewEngine = EngineSummary(
            key = "api:deepseek/deepseek-v4-pro@key:k1", channel = "api",
            source = EngineSource("deepseek", "DeepSeek"), model = EngineModel("deepseek-v4-pro", "deepseek-v4-pro"),
            account = EngineAccount(kind = "key", id = "k1", label = "工作用", last4 = "a1b2"), payer = "user_key", dataTo = "DeepSeek",
        )
        _chains.value = _chains.value + (role to EngineChain(role = role, version = 1, items = listOf(previewEngine)))
        _catalogs.value = _catalogs.value + (role to EngineCatalog(
            role = role, channels = listOf("api", "local_agent"),
            platform = listOf(previewEngine.copy(key = "api:platform/qwen4-max@platform", account = EngineAccount(kind = "platform", label = null), payer = "platform", model = EngineModel("qwen4-max", "qwen4-max"), source = EngineSource("platform", com.geek.umbra.app.Brand.productName), admission = EngineAdmission("passed", 1765000000000))),
            keys = listOf(EngineCatalogKey(id = "k1", source = "deepseek", label = "工作用", last4 = "a1b2", status = "ok", models = listOf(previewEngine))),
            // S1 修正的预览面：无列模型命令的程序第一项是「程序默认」（id 为空串 = 不传模型参数）；
            // 编辑器版程序（Grok Build）报「已安装 · 不支持后台接活」，置灰但保留——不再报未登录。
            localAgents = listOf(
                previewEngine.copy(key = "local_agent:claude_code/@device:d1", channel = "local_agent", source = EngineSource("claude_code", "Claude Code"), model = EngineModel("", "程序默认"), account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"), payer = "user_subscription", dataTo = "Anthropic"),
                previewEngine.copy(key = "local_agent:claude_code/sonnet@device:d1", channel = "local_agent", source = EngineSource("claude_code", "Claude Code"), model = EngineModel("sonnet", "Sonnet"), account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"), payer = "user_subscription", dataTo = "Anthropic"),
                previewEngine.copy(key = "local_agent:claude_code/opus@device:d1", channel = "local_agent", source = EngineSource("claude_code", "Claude Code"), model = EngineModel("opus", "Opus"), account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"), payer = "user_subscription", dataTo = "Anthropic"),
                previewEngine.copy(key = "local_agent:claude_code/haiku@device:d1", channel = "local_agent", source = EngineSource("claude_code", "Claude Code"), model = EngineModel("haiku", "Haiku"), account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"), payer = "user_subscription", dataTo = "Anthropic"),
                previewEngine.copy(key = "local_agent:codex/@device:d1", channel = "local_agent", source = EngineSource("codex", "Codex"), model = EngineModel("", "程序默认"), account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"), payer = "user_subscription", dataTo = "OpenAI"),
                previewEngine.copy(key = "local_agent:grok_build/@device:d1", channel = "local_agent", source = EngineSource("grok_build", "Grok Build"), model = EngineModel("", "程序默认"), account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"), payer = "user_subscription", dataTo = "xAI", available = false, unavailableReason = "已安装 · 不支持后台接活"),
                previewEngine.copy(key = "local_agent:cursor/sonnet@device:d2", channel = "local_agent", source = EngineSource("cursor", "Cursor"), model = EngineModel("sonnet", "Sonnet 4.5"), account = EngineAccount(kind = "device", id = "d2", label = "家里电脑"), payer = "user_subscription", dataTo = "Cursor 及其模型提供方", available = false, unavailableReason = "不在线"),
            ),
        ))
        _errors.value = _errors.value - role
        return@coroutineScope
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

    fun clear() {
        // 预览注入期间不清空：清掉之后模型页连预览链都没有，验收就看不到东西了。接回真实接口时恢复各 StateFlow 的重置。
    }
}
