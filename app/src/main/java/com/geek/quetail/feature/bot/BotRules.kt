// 本机 Bot 的纯判据：会话名、创建门控、在线 / 离线列表行、离线条幅、排队小字。不 import android.*。
package com.geek.quetail.feature.bot

import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.feature.engine.EngineRules
import com.geek.quetail.feature.engine.EngineSummary
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 秘书派来的活卡片在 `meta.bot_delegation` 里的形状。 */
data class BotDelegation(val taskId: String, val stepId: String, val goal: String, val status: String)

/** 方案卡一步的承接人（`steps[].assignee` / `reviewer` 的形状）。 */
data class PlanAssignee(val botId: String, val name: String)

/** 方案卡的一步：标题 + 承接人（没有承接人 = null，界面不写「交给」行）。 */
data class PlanStep(val title: String, val assignee: PlanAssignee?)

/** 方案卡承接人解析：payload 的 steps/reviewer。形状不对一律当没给，界面退回旧样子。 */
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
    fun reviewerLine(reviewer: PlanAssignee?): String = uiStr(R.string.bot_accept) + (reviewer?.name?.takeIf { it.isNotEmpty() } ?: uiStr(R.string.bot_secretary))
}

object BotRules {
    /** Bot 独立会话名；服务端与 WS 都用它。 */
    fun conversation(id: String): String = "bot:$id"

    /** 从会话名反解 Bot id；不是 Bot 会话回 null。 */
    fun botId(conv: String): String? = conv.takeIf { it.startsWith("bot:") }?.removePrefix("bot:")?.takeIf { it.isNotEmpty() }

    /**
     * 创建门控（S14）：名称、电脑、工作目录、至少一个模型，缺哪个说哪个。
     * 返回的清单给创建钮左侧的 RowHint；空清单 = 「创建」可点。
     */
    fun missingPieces(name: String, deviceId: String?, workspaceId: String?, chainSize: Int): List<String> {
        val out = mutableListOf<String>()
        if (name.isBlank()) out += uiStr(R.string.bot_name)
        if (deviceId.isNullOrEmpty()) out += uiStr(R.string.bot_pick_computer)
        if (workspaceId.isNullOrEmpty()) out += uiStr(R.string.bot_pick_dir)
        if (chainSize == 0) out += uiStr(R.string.bot_pick_model)
        return out
    }

    fun canCreate(name: String, deviceId: String?, workspaceId: String?, chainSize: Int): Boolean =
        missingPieces(name, deviceId, workspaceId, chainSize).isEmpty()

    /** RowHint 一行字面：「还差：起个名字、选工作目录」。 */
    fun missingLine(missing: List<String>): String = if (missing.isEmpty()) "" else uiStr(R.string.bot_missing) + missing.joinToString("、")

    /** S15 列表第二行：在线 / 离线（离线后接「· 有 N 条在排队」）。device 没给当离线——不知道就是不在线。 */
    fun statusLine(bot: Bot): String {
        val online = bot.device?.online == true
        if (online) return uiStr(R.string.bot_online)
        val q = bot.queuedCount
        return if (q > 0) uiStr(R.string.bot_offline_q, q) else uiStr(R.string.bot_st_offline)
    }

    /** 状态点用在线与否；与 statusLine 同源，不另起一套判断。 */
    fun online(bot: Bot): Boolean = bot.device?.online == true

    /** 页头小字（S15）：电脑名。 */
    fun headerSubtitle(bot: Bot): String = bot.device?.name?.takeIf { it.isNotEmpty() } ?: ""

    /** S15 会话页离线条幅（中性，不是错误）：只有离线才出。 */
    fun offlineBanner(bot: Bot): String? {
        val d = bot.device ?: return null
        if (d.online) return null
        return uiStr(R.string.bot_offline_note, d.name)
    }

    /** 离线发出的消息气泡下小字（`meta.queue_state = queued` 时）：clock +「等{电脑}上线」。 */
    fun queuedNote(bot: Bot): String = uiStr(R.string.bot_queued_note, bot.device?.name ?: uiStr(R.string.bot_computer))

    /** 「由 X 回复」小字：解析 `meta.engine`（模型 · 来源（账号））。形状不齐就不写，不编。 */
    fun replyByline(meta: JsonObject?): String? {
        val o = meta?.get("engine") as? JsonObject ?: return null
        fun lbl(key: String): String = ((o[key] as? JsonObject)?.get("label") as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val model = lbl("model")
        if (model.isEmpty()) return null
        val src = lbl("source")
        val acc = lbl("account")
        val base = if (src.isEmpty() || src == model) model else "$src · $model"
        // 整句模板：中文「由 X（账号）回复」，英文 "Replied by X (account)" —— 语序不同，不能拼半句。
        val who = if (acc.isEmpty()) base else uiStr(R.string.bot_by_who, base, acc)
        return uiStr(R.string.bot_byline, who)
    }

    /**  queued/processing 解析：完成后服务端去掉字段，这里只认两个字面。 */
    fun queueState(meta: JsonObject?): String? =
        (meta?.get("queue_state") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it == "queued" || it == "processing" }

    /** 链上那一项的显示名：工作目录已挪回 Bot 级，行上就是引擎显示名。 */
    fun chainItemLabel(e: EngineSummary): String = EngineRules.label(e)

    /** 页头的当前模型：首选；没配链如实写。 */
    fun currentModelLabel(bot: Bot): String =
        bot.chain.firstOrNull()?.let { EngineRules.label(it) } ?: uiStr(R.string.bot_unset)

    /** 解析 `meta.bot_delegation`；形状不对回 null，界面不画空卡。 */
    fun delegation(meta: JsonObject?): BotDelegation? {
        val o = meta?.get("bot_delegation") as? JsonObject ?: return null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val task = s("task_id")
        if (task.isEmpty()) return null
        return BotDelegation(task, s("step_id"), s("goal"), s("status").ifEmpty { "pending" })
    }
}
