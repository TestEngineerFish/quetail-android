// 秘书赋能 P3 Bot 会话的接口模型。字段名照派活单附录 A；只 import kotlinx.serialization。
package com.geek.umbra.feature.bot

import com.geek.umbra.feature.engine.EngineSummary
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Bot 的三个旗子：默认编码 / 默认验收 / 服务端迁移出来的内置岗位。 */
@Serializable
data class BotFlags(
    @SerialName("default_coding") val defaultCoding: Boolean = false,
    @SerialName("default_review") val defaultReview: Boolean = false,
    @SerialName("builtin_role") val builtinRole: String? = null,
)

/** 一个 Bot。`workspace` 是工作区 id；本机型必填。 */
@Serializable
data class Bot(
    val id: String = "",
    val name: String = "",
    @SerialName("role_desc") val roleDesc: String = "",
    val kind: String = "chat",
    val chain: List<EngineSummary> = emptyList(),
    val workspace: String? = null,
    val flags: BotFlags = BotFlags(),
    val online: Boolean = true,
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
