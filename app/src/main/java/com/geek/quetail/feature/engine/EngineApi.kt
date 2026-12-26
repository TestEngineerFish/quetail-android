// `/engines/*` 接口封装。所有请求仍只走 AppGraph.http；这里不用 `get<T>`，因为 P1 的显隐要区分
// `feature_disabled` 的两档 state，而裸 get 会把失败细节全部吞掉。
package com.geek.quetail.feature.engine

import com.geek.quetail.app.AppGraph
import com.geek.quetail.net.ApiResult
import com.geek.quetail.net.HttpResult
import com.geek.quetail.net.QuetailJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** 功能显隐三档：接口明确回 feature_disabled 才隐藏；问不到按可用处理，页面进去后如实显示错误。 */
enum class EngineFeatureState { Unknown, On, ChainsOff, KeysOff }

object EngineApi {
    private val http get() = AppGraph.http

    /** feature_disabled 的细分 state 在 body 里，不在错误头里。 */
    fun disabledState(body: String): String? = runCatching {
        (QuetailJson.parseToJsonElement(body) as? JsonObject)?.get("state")?.jsonPrimitive?.content
    }.getOrNull()

    /** 一次读请求；Ok 解码失败按 null 回，失败细节原样带出。 */
    private inline fun <reified T> decode(r: HttpResult, crossinline pick: (T) -> Unit = {}): Pair<T?, HttpResult?> = when (r) {
        is HttpResult.Ok -> runCatching { QuetailJson.decodeFromString<T>(r.body) }.getOrNull()?.also { pick(it) } to null
        is HttpResult.Fail -> null to r
        else -> null to r
    }

    suspend fun catalog(role: String = "secretary"): Pair<EngineCatalog?, HttpResult?> = when (val r = http.raw("GET", "/engines/catalog", mapOf("role" to role))) {
        is HttpResult.Ok -> runCatching { QuetailJson.decodeFromString(EngineCatalog.serializer(), EngineRules.normalizeCatalogJson(r.body)) }.getOrNull() to null
        else -> null to r
    }

    suspend fun chain(role: String = "secretary"): Pair<EngineChain?, HttpResult?> = decode(http.raw("GET", "/engines/chain", mapOf("role" to role)))

    suspend fun saveChain(keys: List<String>, version: Int, role: String = "secretary"): ApiResult<EngineChain> {
        val body = buildJsonObject {
            put("role", role); put("version", version)
            put("keys", buildJsonArray { keys.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }
        return http.send("PUT", "/engines/chain", body, EngineChain.serializer())
    }

    suspend fun sources(): Pair<List<EngineConnectSource>, HttpResult?> = when (val r = http.raw("GET", "/engines/sources")) {
        is HttpResult.Ok -> runCatching { QuetailJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(EngineConnectSource.serializer()), r.body) }.getOrNull().orEmpty() to null
        else -> emptyList<EngineConnectSource>() to r
    }

    suspend fun keys(): Pair<List<EngineKeyRow>, HttpResult?> = when (val r = http.raw("GET", "/engines/keys")) {
        is HttpResult.Ok -> runCatching { QuetailJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(EngineKeyRow.serializer()), r.body) }.getOrNull().orEmpty() to null
        else -> emptyList<EngineKeyRow>() to r
    }

    suspend fun addKey(source: String, label: String, key: String): ApiResult<EngineKeyRow> = http.send(
        "POST", "/engines/keys",
        buildJsonObject { put("source", source); put("label", label); put("api_key", key) }, EngineKeyRow.serializer(),
    )

    suspend fun renameKey(id: String, label: String): ApiResult<EngineKeyRow> = http.send(
        "PATCH", "/engines/keys/$id", buildJsonObject { put("label", label) }, EngineKeyRow.serializer(),
    )

    suspend fun deleteKey(id: String): ApiResult<JsonObject> = http.call("DELETE", "/engines/keys/$id")

    suspend fun testKey(id: String): ApiResult<JsonObject> = http.call("POST", "/engines/keys/$id/test")

    suspend fun keyModels(id: String): Pair<EngineKeyModels?, HttpResult?> = decode(http.raw("GET", "/engines/keys/$id/models"))

    suspend fun probe(id: String, model: String): ApiResult<EngineProbeResult> = http.send(
        "POST", "/engines/keys/$id/probe", buildJsonObject { put("model", model) }, EngineProbeResult.serializer(),
    )

    suspend fun switches(taskId: String? = null, limit: Int = 50): Pair<List<EngineSwitchRow>, HttpResult?> = when (val r = http.raw("GET", "/engines/switches", mapOf("limit" to limit, "task_id" to taskId))) {
        is HttpResult.Ok -> runCatching { QuetailJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(EngineSwitchRow.serializer()), r.body) }.getOrNull().orEmpty() to null
        else -> emptyList<EngineSwitchRow>() to r
    }
}
