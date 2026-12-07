// 秘书赋能 P1 的纯判据：模型显示名怎么拼、窄处怎么截、切换提示按哪一类说。
// 对照 iOS Networking/EngineRules.swift；不 import android.*，JUnit 直接执行。
package com.geek.umbra.feature.engine

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 聊天系统行 `meta.engine_switch` 里端上要用的东西。 */
data class EngineSwitchMeta(val id: String, val reasonKind: String, val fromLabel: String, val toLabel: String)

object EngineRules {
    /** 模型显示名：固定「来源 · 模型（账号）」。平台账号没有用户可读的账号名时省掉括号。 */
    fun label(source: String, model: String, account: String? = null): String {
        val acc = account?.trim().orEmpty()
        val base = "$source · $model"
        return if (acc.isEmpty()) base else "$base（$acc）"
    }

    /** 从引擎摘要拼显示名。只挑结构化字段；字段缺失时用 id 兜底，绝不碰 `key`。 */
    fun label(summary: EngineSummary): String {
        val source = summary.source.label.ifEmpty { summary.source.id }
        val model = summary.model.label.ifEmpty { summary.model.id }
        return label(source, model, summary.account.label)
    }

    /** 窄处截断顺序：先去账号括号；仍放不下再截模型名中段，来源名永远不截。 */
    fun narrowLabel(source: String, model: String, account: String? = null, maxChars: Int?): String {
        val full = label(source, model, account)
        if (maxChars == null || maxChars <= 0 || full.length <= maxChars) return full
        val withoutAccount = label(source, model)
        if (withoutAccount.length <= maxChars) return withoutAccount
        val prefix = "$source · "
        val budget = maxChars - prefix.length
        // 来源名已经占满（甚至超出）时不再带「 · 」装饰：来源名永远不截，但窄到这种程度时
        // 分隔符本身就是可省的空间。iOS 用例固定成「来源 …」。
        if (budget <= 1) return "$source …"
        return prefix + middleTruncated(model, budget)
    }

    /** 中段截断：保留首尾，中间一个省略号；预算只有 1 时只剩省略号。 */
    fun middleTruncated(text: String, maxChars: Int): String {
        if (maxChars <= 0 || text.length <= maxChars) return text
        if (maxChars == 1) return "…"
        if (maxChars == 2) return text.take(1) + "…"
        val keep = maxChars - 1
        val head = keep / 2 + keep % 2
        val tail = keep / 2
        return text.take(head) + "…" + text.takeLast(tail)
    }

    /** S1「准入」行的固定字面：通过要带检查日期；未验证用时钟符，失败明说未通过。 */
    fun admissionCopy(state: String, checkedAtMs: Long?): String = when (state) {
        "passed" -> {
            val day = checkedAtMs?.let {
                java.text.SimpleDateFormat("M 月 d 日", java.util.Locale.getDefault()).format(java.util.Date(it))
            }
            if (day == null) "✓ 已通过" else "✓ 已通过（$day）"
        }
        "failed" -> "✕ 未通过"
        else -> "◷ 未验证"
    }

    /** 服务端切换原因归到 S3 的三句话里；新类别先按暂时连不上说，不让系统行消失。 */
    fun switchCopy(reasonKind: String, from: String, to: String, english: Boolean): String = when (reasonKind) {
        "quota", "window" -> if (english) "$from ran out of quota. Switched to $to, as you ordered." else "${from}额度用完，已按你排的顺序换到$to"
        "auth" -> if (english) "The key for $from stopped working. Switched to $to, as you ordered." else "${from}的 key 失效了，已按你排的顺序换到$to"
        else -> if (english) "$from is unreachable right now. Switched to $to, as you ordered." else "${from}暂时连不上，已按你排的顺序换到$to"
    }

    /** 切换记录原因胶囊的中文。认不出的类别交给调用方用服务端 reason_text 兜底。 */
    fun reasonLabel(kind: String): String? = when (kind) {
        "quota", "window" -> "额度用完"
        "rate_limited", "server" -> "暂时连不上"
        "auth" -> "key 失效"
        "returned" -> "回到指定"
        "exhausted" -> "暂停任务"
        else -> null
    }

    /** 解析聊天系统行 meta 的 `engine_switch`。形状不对回 null，调用方照旧显示服务端正文。 */
    fun switchMeta(meta: JsonObject?): EngineSwitchMeta? {
        val raw = meta?.get("engine_switch") as? JsonObject ?: return null
        val kind = raw.str("reason_kind") ?: return null
        val from = parseSummary(raw["from"] as? JsonObject)
        val to = parseSummary(raw["to"] as? JsonObject)
        return EngineSwitchMeta(raw.str("id") ?: "", kind, label(from), label(to))
    }

    /** meta 里的引擎摘要不是 kotlinx 直接解出来的（历史与 WS 都按 JsonObject 走），这里宽松挑字段。 */
    fun parseSummary(o: JsonObject?): EngineSummary {
        if (o == null) return EngineSummary()
        fun obj(k: String) = o[k] as? JsonObject
        return EngineSummary(
            key = o.str("key") ?: "", channel = o.str("channel") ?: "api",
            source = EngineSource(obj("source").str("id") ?: "", obj("source").str("label") ?: ""),
            model = EngineModel(obj("model").str("id") ?: "", obj("model").str("label") ?: ""),
            account = EngineAccount(obj("account").str("kind") ?: "", obj("account").str("id"), obj("account").str("label"), obj("account").str("last4")),
            payer = o.str("payer") ?: "", dataTo = o.str("data_to") ?: "",
            available = (o["available"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true,
            unavailableReason = o.str("unavailable_reason") ?: "",
        )
    }

    private fun JsonObject?.str(k: String): String? =
        ((this?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: (this?.get(k) as? JsonPrimitive)?.content)?.takeIf { it.isNotEmpty() }
}
