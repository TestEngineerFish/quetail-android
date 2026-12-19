// `/bots` 与选择工作目录要用的 `/workspaces` 接口封装。所有请求只走 AppGraph.http。
// 本机 Bot 契约（2026-12-08）：POST 必填 device_id + workspace（{id} 或 {dir}）；PATCH 不收 device_id（建后不可改）。
package com.geek.quetail.feature.bot

import com.geek.quetail.app.AppGraph
import com.geek.quetail.net.ApiResult
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object BotApi {
    private val http get() = AppGraph.http

    suspend fun list(): List<Bot>? = http.get("/bots", ListSerializer(Bot.serializer()))

    suspend fun workspaces(): List<BotWorkspace> = http.get("/workspaces", ListSerializer(BotWorkspace.serializer())).orEmpty()

    /**
     * 新建 / 保存 Bot。chain 写 `{key}` 对象数组（与 Bot 重整的读形一致的最小写形；工作目录已挪回 Bot 级，项上不再带）。
     * 新建必须带 device_id 与 workspace；编辑（PATCH）不带 device_id。服务端并行开发若写形不一致要对齐（总结里写明）。
     */
    suspend fun save(id: String?, name: String, roleDesc: String, chain: List<com.geek.quetail.feature.engine.EngineSummary>, deviceId: String?, workspaceId: String?): ApiResult<Bot> {
        val body = buildJsonObject {
            put("name", name.trim()); put("role_desc", roleDesc.trim())
            put("chain", buildJsonArray {
                chain.forEach { e -> add(buildJsonObject { put("key", e.key) }) }
            })
            if (id == null) {
                deviceId?.let { put("device_id", it) }
                workspaceId?.let { put("workspace", buildJsonObject { put("id", it) }) }
            } else {
                // PATCH：工作目录「只能在那台电脑上改」，手机端只读——但服务端若接受就照常带上（不改时端上不给入口改）。
                workspaceId?.let { put("workspace", buildJsonObject { put("id", it) }) }
            }
        }
        return if (id == null) http.send("POST", "/bots", body, Bot.serializer())
        else http.send("PATCH", "/bots/$id", body, Bot.serializer())
    }

    suspend fun delete(id: String): ApiResult<JsonObject> = http.call("DELETE", "/bots/$id")

    suspend fun messages(id: String, before: Long? = null, limit: Int = 50): List<JsonObject>? =
        http.get("/bots/$id/messages", ListSerializer(JsonObject.serializer()), mapOf("before" to before, "limit" to limit))

    suspend fun postMessage(id: String, text: String): ApiResult<JsonObject> =
        http.send("POST", "/bots/$id/messages", buildJsonObject { put("text", text) }, JsonObject.serializer())
}
