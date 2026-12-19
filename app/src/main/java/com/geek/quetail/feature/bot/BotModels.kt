// 本机 Bot 的接口模型（2026-12-08 派活单附录）：Bot = 一台电脑 + 一个工作目录 + 模型顺序。
// device/workspace 是 Bot 级字段（device 建后不可改）；状态就是「那台电脑在线 / 离线」，离线消息排队。
// Bot 重整版的 availability / device_scope 退场（服务端再回一版兼容，端上靠 ignoreUnknownKeys 自然忽略）。
package com.geek.quetail.feature.bot

import com.geek.quetail.feature.engine.EngineSummary
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Bot 钉死的那台电脑。`online` 随 `bots_state` 推送帧刷新；离线时消息排队（queued_count）。 */
@Serializable
data class BotDevice(
    val id: String = "",
    val name: String = "",
    val online: Boolean = false,
)

/** Bot 级工作目录（那台电脑上的一个工作区）。null = 迁移过来还没重新选的（设置里提示「需要重新选工作目录」）。 */
@Serializable
data class BotWorkspaceRef(
    val id: String = "",
    val name: String = "",
    val dir: String? = null,
)

/** 一个本机 Bot。 */
@Serializable
data class Bot(
    val id: String = "",
    val name: String = "",
    @SerialName("role_desc") val roleDesc: String = "",
    val chain: List<EngineSummary> = emptyList(),
    val device: BotDevice? = null,
    val workspace: BotWorkspaceRef? = null,
    @SerialName("queued_count") val queuedCount: Int = 0,
    @SerialName("last_message_at_ms") val lastMessageAtMs: Long? = null,
    val unread: Boolean = false,
)

/** `/workspaces` 里端上选择工作目录要用的字段。 */
@Serializable
data class BotWorkspace(
    val id: String = "",
    val name: String = "",
    @SerialName("device_id") val deviceId: String = "",
    val dir: String? = null,
    val description: String? = null,
)
