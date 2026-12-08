// `/bots` 与选择工作目录要用的 `/workspaces` 接口封装。所有请求只走 AppGraph.http。
package com.geek.umbra.feature.bot

import com.geek.umbra.app.AppGraph
import com.geek.umbra.net.ApiResult
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

object BotApi {
    private val http get() = AppGraph.http

    suspend fun list(): List<Bot>? = http.get("/bots", ListSerializer(Bot.serializer()))

    suspend fun workspaces(): List<BotWorkspace> = http.get("/workspaces", ListSerializer(BotWorkspace.serializer())).orEmpty()

    /**
     * 新建 / 保存 Bot（Bot 重整）。chain 写对象数组：本机程序项带 `workspace`（工作区 id），API 项只有 key；
     * `device_scope` 缺省 "all"，限定时写设备 id 数组。写形是按附录「chain 里 local_agent 项带 workspace」的最小改写，
     * 服务端并行开发若不一致要对齐（总结里写明）。
     */
    suspend fun save(id: String?, name: String, roleDesc: String, chain: List<com.geek.umbra.feature.engine.EngineSummary>, deviceScope: List<String>?): ApiResult<Bot> {
        val body = buildJsonObject {
            put("name", name.trim()); put("role_desc", roleDesc.trim())
            put("chain", buildJsonArray {
                chain.forEach { e ->
                    add(buildJsonObject {
                        put("key", e.key)
                        if (e.channel == "local_agent") e.workspace?.let { put("workspace", it.id) }
                    })
                }
            })
            if (deviceScope == null) put("device_scope", "all")
            else put("device_scope", buildJsonArray { deviceScope.forEach { add(JsonPrimitive(it)) } })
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
