// P3 Bot 会话的纯判据：会话名、干活方式、表单必填与「秘书派来的活」卡片解析。不 import android.*。
package com.geek.umbra.feature.bot

import com.geek.umbra.feature.engine.EngineRules
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 秘书派来的活卡片在 `meta.bot_delegation` 里的形状。 */
data class BotDelegation(val taskId: String, val stepId: String, val goal: String, val status: String)

object BotRules {
    /** Bot 独立会话名；服务端与 WS 都用它。 */
    fun conversation(id: String): String = "bot:$id"

    /** 从会话名反解 Bot id；不是 Bot 会话回 null。 */
    fun botId(conv: String): String? = conv.takeIf { it.startsWith("bot:") }?.removePrefix("bot:")?.takeIf { it.isNotEmpty() }

    /** S1 选择器的位置角色：对话型和秘书一样只吃 API；本机型按编码岗位吃本机程序。 */
    fun pickerRole(kind: String): String = if (kind == "local") "coding" else "secretary"

    /** 表单校验；返回第一条人话，没有错回 null。 */
    fun validationError(name: String, kind: String, workspace: String?): String? = when {
        name.isBlank() -> "先给 Bot 起个名字"
        kind == "local" && workspace.isNullOrBlank() -> "本机型 Bot 要先选工作目录"
        else -> null
    }

    /** 页头小字的当前模型；没配链如实写。 */
    fun currentModelLabel(bot: Bot): String = bot.chain.firstOrNull()?.let { EngineRules.label(it) } ?: "还没指定"

    /** 这颗 Bot 是不是某岗位的默认。内置迁移Bot也按岗位算，免得旧服务端还没落默认旗。 */
    fun usesDefault(bot: Bot, role: String): Boolean = when (role) {
        "coding" -> bot.flags.defaultCoding || bot.flags.builtinRole == "coding"
        "review" -> bot.flags.defaultReview || bot.flags.builtinRole == "review"
        else -> false
    }

    /** 解析 `meta.bot_delegation`；形状不对回 null，界面不画空卡。 */
    fun delegation(meta: JsonObject?): BotDelegation? {
        val o = meta?.get("bot_delegation") as? JsonObject ?: return null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val task = s("task_id")
        if (task.isEmpty()) return null
        return BotDelegation(task, s("step_id"), s("goal"), s("status").ifEmpty { "pending" })
    }

    /** 本机型设备不在线时输入框上方的固定条幅。 */
    fun offlineBanner(bot: Bot): String? =
        if (bot.kind == "local" && !bot.online) "设备不在线，这个 Bot 暂时回不了" else null
}
