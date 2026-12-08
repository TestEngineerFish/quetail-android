// Bot 重整的接口模型（2026-12-08 派活单附录）：去掉 kind 与两个默认岗位开关；
// availability 三档只报异常；device_scope 缺省 all；chain 混排三种来源，本机程序项带工作区。
package com.geek.umbra.feature.bot

import com.geek.umbra.feature.engine.EngineSummary
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** `availability`：ok=首选能用（界面什么都不显示）；fallback=在用备用；unavailable=一个都用不了。 */
@Serializable
data class BotAvailability(
    val state: String = "ok",
    val using: EngineSummary? = null,
    val reason: String = "",
)

/** device_scope 的读写：服务端给 "all" 或设备 id 数组；端上 null 就是 all（缺省不限设备）。 */
object DeviceScopeSerializer : KSerializer<List<String>?> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor
    override fun deserialize(decoder: Decoder): List<String>? {
        val el = decoder.decodeSerializableValue(JsonElement.serializer())
        if (el is JsonArray) return el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return null // "all" 与缺省一样：不限设备
    }
    override fun serialize(encoder: Encoder, value: List<String>?) {
        if (value == null) encoder.encodeSerializableValue(JsonElement.serializer(), JsonPrimitive("all"))
        else encoder.encodeSerializableValue(JsonElement.serializer(), JsonArray(value.map { JsonPrimitive(it) }))
    }
}

/** 一个 Bot。kind / flags.default_coding / default_review 在重整里退场（服务端接受旧字段但忽略）。 */
@Serializable
data class Bot(
    val id: String = "",
    val name: String = "",
    @SerialName("role_desc") val roleDesc: String = "",
    val chain: List<EngineSummary> = emptyList(),
    val availability: BotAvailability? = null,
    @Serializable(with = DeviceScopeSerializer::class)
    @SerialName("device_scope") val deviceScope: List<String>? = null,
    @SerialName("last_message_at_ms") val lastMessageAtMs: Long? = null,
    val unread: Boolean = false,
)

/** `/workspaces` 里端上选择工作目录要用的字段。其余统计字段不解也不缺。 */
@Serializable
data class BotWorkspace(
    val id: String = "",
    val name: String = "",
    @SerialName("device_id") val deviceId: String = "",
    val dir: String? = null,
    val description: String? = null,
)
