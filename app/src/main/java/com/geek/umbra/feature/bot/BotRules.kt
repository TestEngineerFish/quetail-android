// Bot 重整的纯判据：会话名、表单必填、混排显示名、availability 三档行文案、meta.engine 回复小字。不 import android.*。
package com.geek.umbra.feature.bot

import com.geek.umbra.feature.engine.EngineRules
import com.geek.umbra.feature.engine.EngineSummary
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 秘书派来的活卡片在 `meta.bot_delegation` 里的形状。 */
data class BotDelegation(val taskId: String, val stepId: String, val goal: String, val status: String)

/** 方案卡一步的承接人（`steps[].assignee` / `reviewer` 的形状）。 */
data class PlanAssignee(val botId: String, val name: String)

/** 方案卡的一步：标题 + 承接人（没有承接人 = null，界面不写「交给」行）。 */
data class PlanStep(val title: String, val assignee: PlanAssignee?)

/** 方案卡承接人解析（Bot 重整附录）：payload 的 steps/reviewer。形状不对一律当没给，界面退回旧样子。 */
object PlanCardRules {
    fun assignee(o: JsonObject?): PlanAssignee? {
        o ?: return null
        val id = (o["bot_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        return PlanAssignee(id, name)
    }

    fun steps(arr: List<kotlinx.serialization.json.JsonElement>?): List<PlanStep> =
        arr.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val title = (o["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            PlanStep(title, assignee(o["assignee"] as? JsonObject))
        }

    /** 卡底一行字面：验收：{Bot 名} 或「验收：秘书」。 */
    fun reviewerLine(reviewer: PlanAssignee?): String = "验收：" + (reviewer?.name?.takeIf { it.isNotEmpty() } ?: "秘书")
}

/** 列表第二行的语气：岗位描述 / 备用提示都是 muted，用不了才琥珀。 */
enum class BotLineTone { Normal, Muted, Warning }
data class BotLine(val text: String, val tone: BotLineTone)

object BotRules {
    /** Bot 独立会话名；服务端与 WS 都用它。 */
    fun conversation(id: String): String = "bot:$id"

    /** 从会话名反解 Bot id；不是 Bot 会话回 null。 */
    fun botId(conv: String): String? = conv.takeIf { it.startsWith("bot:") }?.removePrefix("bot:")?.takeIf { it.isNotEmpty() }

    /** 表单校验；重整后只剩名称必填（工作目录挪进了本机程序那一项，不再是 Bot 级字段）。 */
    fun validationError(name: String): String? = if (name.isBlank()) "先给 Bot 起个名字" else null

    /** 链上那一项的完整显示：本机程序「{程序} · {模型}（{设备名}）· {工作目录名}」（S10 逐字），API 照旧。 */
    fun chainItemLabel(e: EngineSummary): String {
        val base = EngineRules.label(e)
        if (e.channel != "local_agent") return base
        val ws = e.workspace?.name?.takeIf { it.isNotEmpty() } ?: return base
        return "$base· $ws"
    }

    /** 页头小字的当前模型：availability.using 优先（现在用备用时跟实际走），否则首选；没配链如实写。 */
    fun currentModelLabel(bot: Bot): String =
        bot.availability?.using?.let { EngineRules.label(it) }
            ?: bot.chain.firstOrNull()?.let { EngineRules.label(it) } ?: "还没指定"

    /** S9 列表第二行：平时岗位描述；fallback「现在用备用：X」；unavailable 琥珀「暂时用不了：原因」。 */
    fun listSecondLine(bot: Bot): BotLine {
        val av = bot.availability
        if (av?.state == "unavailable") return BotLine("暂时用不了" + if (av.reason.isNotEmpty()) "：${av.reason}" else "", BotLineTone.Warning)
        if (av?.state == "fallback" && av.using != null) return BotLine("现在用备用：${EngineRules.label(av.using)}", BotLineTone.Muted)
        val plain = bot.roleDesc.ifEmpty { currentModelLabel(bot) }
        return BotLine(plain, BotLineTone.Normal)
    }

    /** S11 输入框上方的琥珀条幅：只有「一个都用不了」才出；还能用备用时不打扰。 */
    fun unavailableBanner(bot: Bot): String? {
        val av = bot.availability ?: return null
        if (av.state != "unavailable") return null
        return "暂时用不了" + if (av.reason.isNotEmpty()) "：${av.reason}" else ""
    }

    /** 每条 Bot 回复下方的小字「由 {显示名} 回复」（meta.engine）；形状不对回 null，界面不写空行。 */
    fun replyByline(meta: JsonObject?): String? {
        val o = meta?.get("engine") as? JsonObject ?: return null
        val e = EngineRules.parseSummary(o)
        if (e.model.id.isEmpty() && e.model.label.isEmpty()) return null
        return "由 ${EngineRules.label(e)} 回复"
    }

    /** 解析 `meta.bot_delegation`；形状不对回 null，界面不画空卡。 */
    fun delegation(meta: JsonObject?): BotDelegation? {
        val o = meta?.get("bot_delegation") as? JsonObject ?: return null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val task = s("task_id")
        if (task.isEmpty()) return null
        return BotDelegation(task, s("step_id"), s("goal"), s("status").ifEmpty { "pending" })
    }
}
