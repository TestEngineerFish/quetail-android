// `/bots` 与选择工作目录要用的 `/workspaces` 接口封装。所有请求只走 AppGraph.http。
package com.geek.umbra.feature.bot

import com.geek.umbra.app.AppGraph
import com.geek.umbra.net.ApiResult
import com.geek.umbra.net.UmbraJson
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

    /** 新建 / 保存 Bot。chain 传引擎键，服务端回完整摘要。 */
    suspend fun save(id: String?, name: String, roleDesc: String, kind: String, chain: List<String>, workspace: String?, flags: BotFlags): ApiResult<Bot> {
        val body = buildJsonObject {
            put("name", name.trim()); put("role_desc", roleDesc.trim()); put("kind", kind)
            put("chain", buildJsonArray { chain.forEach { add(JsonPrimitive(it)) } })
            if (workspace != null) put("workspace", workspace)
            put("flags", buildJsonObject {
                put("default_coding", flags.defaultCoding)
                put("default_review", flags.defaultReview)
                flags.builtinRole?.let { put("builtin_role", it) }
            })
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
