// 秘书赋能 P1 的纯判据：模型显示名怎么拼、窄处怎么截、切换提示按哪一类说。
// 对照 iOS Networking/EngineRules.swift；不 import android.*，JUnit 直接执行。
package com.geek.quetail.feature.engine

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/** 聊天系统行 `meta.engine_switch` 里端上要用的东西。 */
data class EngineSwitchMeta(val id: String, val reasonKind: String, val fromLabel: String, val toLabel: String)


/** 本机程序按「设备 + 程序」分组后的来源行；同组下面挂它报出的模型。 */
data class EngineLocalGroup(
    val id: String,
    val title: String,
    val device: String?,
    val available: Boolean,
    val reason: String,
    val models: List<EngineSummary>,
)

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


    /** 服务端目录还没拉到 / 老服务端没给 channels 时的岗位矩阵兜底：编码只能本机，验收 API + 本机，秘书只 API。 */
    fun fallbackChannels(role: String): List<String> = when (role) {
        "coding" -> listOf("local_agent")
        "review" -> listOf("api", "local_agent")
        // Bot 重整：Bot 的模型顺序三种来源混排，秘书位置的「只有 API」限制不适用
        "bot" -> listOf("api", "local_agent")
        else -> listOf("api")
    }

    /** 目录 channels 的生效值；空数组视为没给，不把选择器画成空的。 */
    fun catalogChannels(role: String, raw: List<String>): List<String> = raw.takeIf { it.isNotEmpty() } ?: fallbackChannels(role)

    /** 验收岗位的本机程序是只读检查，完整显示名末尾标出；账号括号已经在里面，标记不能再塞回账号里。 */
    fun positionalLabel(e: EngineSummary, role: String): String {
        val base = label(e)
        return if (role == "review" && e.channel == "local_agent" && !base.endsWith(uiStr(R.string.er_readonly))) uiStr(R.string.er_base_readonly, base) else base
    }

    /** 备用模型的短显示名：省账号括号，但验收本机程序的只读标记不能省。 */
    fun shortPositionalLabel(e: EngineSummary, role: String): String {
        val source = e.source.label.ifEmpty { e.source.id }
        val model = e.model.label.ifEmpty { e.model.id }
        val base = label(source, model)
        return if (role == "review" && e.channel == "local_agent" && !base.endsWith(uiStr(R.string.er_readonly))) uiStr(R.string.er_base_readonly, base) else base
    }

    /**
     * P2 附录没给本机程序目录字段名。服务端 / 各端并行期可能出现 `local_agents` / `localAgents` /
     * `local` / `local_agent`，每组也可能直接是引擎摘要或「设备 × 程序 + models」；这里统一折成扁平
     * `local_agents` 摘要数组再交给 kotlinx 解码。组级未安装 / 未登录 / 不在线会压到组内每个模型上。
     */
    fun normalizeCatalogJson(body: String): String {
        val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return body
        val aliases = listOf("local_agents", "localAgents", "local", "local_agent")
        val arr = aliases.firstNotNullOfOrNull { root[it] as? JsonArray } ?: return body
        val flat = buildJsonArray {
            arr.forEach { item ->
                val o = item as? JsonObject ?: return@forEach
                val models = o["models"] as? JsonArray
                if (o.str("channel") == "local_agent" || models == null) {
                    add(item)
                } else {
                    val reason = o.str("unavailableReason") ?: o.str("reason") ?: when {
                        (o["installed"] as? JsonPrimitive)?.content == "false" -> uiStr(R.string.er_not_installed)
                        (o["logged_in"] as? JsonPrimitive)?.content == "false" -> uiStr(R.string.er_not_logged_in)
                        (o["loggedIn"] as? JsonPrimitive)?.content == "false" -> uiStr(R.string.er_not_logged_in)
                        (o["online"] as? JsonPrimitive)?.content == "false" -> uiStr(R.string.er_device_offline)
                        else -> ""
                    }
                    val groupUnavailable = reason.isNotEmpty()
                    val deviceObj = o["device"] as? JsonObject
                    val runner = o.str("runner") ?: ""
                    val runnerLabel = o.str("label") ?: runner
                    val deviceId = o.str("deviceId") ?: deviceObj.str("id")
                    val deviceLabel = o.str("deviceLabel") ?: o.str("deviceName") ?: deviceObj.str("label") ?: deviceObj.str("name")
                    models.forEach { m ->
                        val mo = m as? JsonObject ?: return@forEach
                        add(JsonObject(mo.toMutableMap().apply {
                            // 分组形状里来源与设备常常只在组上写一次；折成扁平摘要时补回每个模型，
                            // 后面的显示名拼装仍然只认引擎摘要自己的结构化字段。
                            val sourceObj = this["source"] as? JsonObject
                            if (sourceObj?.str("id").isNullOrEmpty() && runner.isNotEmpty()) put("source", buildJsonObject {
                                put("id", JsonPrimitive(runner)); put("label", JsonPrimitive(runnerLabel.ifEmpty { runner }))
                            })
                            val accountObj = this["account"] as? JsonObject
                            if (accountObj?.str("kind").isNullOrEmpty()) put("account", buildJsonObject {
                                put("kind", JsonPrimitive("device"))
                                deviceId?.let { put("id", JsonPrimitive(it)) }
                                deviceLabel?.let { put("label", JsonPrimitive(it)) }
                            })
                            if ((this["key"] as? JsonPrimitive)?.content.isNullOrEmpty()) {
                                val modelObj = this["model"] as? JsonObject
                                val modelId = modelObj.str("id")
                                if (runner.isNotEmpty() && !modelId.isNullOrEmpty()) put("key", JsonPrimitive("local_agent:$runner/$modelId@device:${deviceId ?: deviceLabel ?: "unknown"}"))
                            }
                            if (groupUnavailable) {
                                put("available", JsonPrimitive(false))
                                if ((this["unavailable_reason"] as? JsonPrimitive)?.content.isNullOrEmpty()) put("unavailable_reason", JsonPrimitive(reason))
                            }
                        }))
                    }
                }
            }
        }
        return JsonObject(root.toMutableMap().apply { put("local_agents", flat) }).toString()
    }

    /** 岗位名的界面字面；认不出的岗位原样显示，不编。 */
    fun roleTitle(role: String): String = when (role) {
        "secretary" -> uiStr(R.string.er_role_secretary)
        "coding" -> uiStr(R.string.er_role_coding)
        "review" -> uiStr(R.string.er_role_review)
        "research" -> uiStr(R.string.er_role_research)
        else -> role
    }

    /** S2 组名：秘书那组沿用 P1 字面，岗位页换成「<岗位>用的模型」。 */
    fun chainGroupTitle(role: String): String = if (role == "secretary") uiStr(R.string.er_secretary_model) else uiStr(R.string.er_role_model, roleTitle(role))

    /** S2 组尾两句。秘书沿用 P1；编码 / 验收按 P2 派活单逐字。 */
    fun chainFooters(role: String): Pair<String, String> = when (role) {
        "coding" -> uiStr(R.string.er_coding_order_hint) to ""
        "review" -> uiStr(R.string.er_review_hint) to ""
        else -> uiStr(R.string.er_fallback_hint) to uiStr(R.string.er_default_hint)
    }

    /** 这个角色能不能直接选用：准入置灰只卡秘书位置；编码 / 验收看服务端给的可用状态。 */
    fun canChoose(e: EngineSummary, role: String): Boolean =
        e.available && (role != "secretary" || e.admission.state == "passed")

    /** S1「能担任」一行。本机程序按设计稿的固定组合；API 按服务端角色矩阵写死的能力边界。 */
    fun capabilityCopy(channel: String): String = if (channel == "local_agent") {
        uiStr(R.string.er_caps_ro_nosec)
    } else {
        uiStr(R.string.er_caps_full)
    }

    /** 当前位置被拒时的解释；设计稿只给了本机程序不能当秘书那一句。 */
    fun capabilityHint(channel: String, role: String, productName: String): String? =
        if (channel == "local_agent" && role == "secretary") uiStr(R.string.er_secretary_req, productName) else null

    /** 本机程序目录按「设备 + 程序」分组。一组里只要有一个可用模型就算可用；原因取第一条不可用说明。 */
    fun localGroups(items: List<EngineSummary>): List<EngineLocalGroup> {
        val out = LinkedHashMap<String, MutableList<EngineSummary>>()
        for (e in items.filter { it.channel == "local_agent" }) {
            val source = e.source.label.ifEmpty { e.source.id }
            val device = e.account.label ?: ""
            val id = "${e.account.id ?: ""}|${e.source.id}"
            out.getOrPut(id) { mutableListOf() }.add(e)
        }
        return out.map { (id, models) ->
            val first = models.first()
            val source = first.source.label.ifEmpty { first.source.id }
            val device = first.account.label?.takeIf { it.isNotEmpty() }
            EngineLocalGroup(
                id = id,
                title = source,
                device = device,
                available = models.any { it.available },
                reason = models.firstOrNull { !it.available }?.unavailableReason ?: "",
                models = models,
            )
        }
    }

    /** S1「准入」行的固定字面：通过要带检查日期；未验证用时钟符，失败明说未通过。 */
    fun admissionCopy(state: String, checkedAtMs: Long?): String = when (state) {
        "passed" -> {
            val day = checkedAtMs?.let {
                java.text.SimpleDateFormat(if (com.geek.quetail.app.UiLang.english) "MMM d" else "M 月 d 日", java.util.Locale.getDefault()).format(java.util.Date(it))
            }
            if (day == null) uiStr(R.string.er_passed) else uiStr(R.string.er_passed_on, day)
        }
        "failed" -> uiStr(R.string.er_failed)
        else -> uiStr(R.string.er_unverified)
    }

    /** 服务端切换原因归到 S3 的三句话里；新类别先按暂时连不上说，不让系统行消失。 */
    fun switchCopy(reasonKind: String, from: String, to: String, english: Boolean): String = when (reasonKind) {
        "quota", "window" -> if (english) "$from ran out of quota. Switched to $to, as you ordered." else uiStr(R.string.er_sw_quota, from, to)
        "auth" -> if (english) "The key for $from stopped working. Switched to $to, as you ordered." else uiStr(R.string.er_sw_key, from, to)
        else -> if (english) "$from is unreachable right now. Switched to $to, as you ordered." else uiStr(R.string.er_sw_net, from, to)
    }

    /** 切换记录原因胶囊的中文。认不出的类别交给调用方用服务端 reason_text 兜底。 */
    fun reasonLabel(kind: String): String? = when (kind) {
        "quota", "window" -> uiStr(R.string.er_quota_out)
        "rate_limited", "server" -> uiStr(R.string.er_unreachable)
        "auth" -> uiStr(R.string.er_key_bad)
        "returned" -> uiStr(R.string.er_back_pinned)
        "exhausted" -> uiStr(R.string.er_pause_task)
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
