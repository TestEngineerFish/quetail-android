// 「记忆」的纯判据 —— 照抄 iOS Features/Me/MemoryRules.swift（2026-10-14 取代「用户画像」；服务端 user_memory.py，
// PC src/features/settings/memory.ts 同一份口径）。只做三件事：解析回包、分组与显示用的字、写回包落成哪一档。
// 不 import android.*；用例 app/src/test/.../memory/MemoryRulesTest.kt（照抄 Tools/swifttests/MemoryRulesTests.swift）。
package com.geek.quetail.feature.memory

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** 一条记忆。`id` 是服务端给的对外 id（偏好 / 档案就是类名，其余 `m_…`）。`source`：最后一次是谁写的。 */
data class MemoryItemDTO(
    val id: String,
    /** preferences / profile（固定两条）· topic / area / person。 */
    val kind: String,
    val title: String,
    val summary: String,
    /** 要点列表 markdown（`- ` 开头一行一条）。 */
    val body: String,
    /** ISO 时间（服务端 UTC）。 */
    val updated_at: String,
    val source: String = "",
)

/** 一次写落成哪一档。 */
sealed interface MemoryWrite {
    /**
     * 成功：`item` 写好的那条；`items` 服务端顺带回的全量；`changed` 改了几条；`full` 满 200 条没建成；
     * `skipped` 没建上几条；`firstChanged` 改动的第一条（吐司「看改了哪条」打开它；删掉的不算）。
     */
    data class Ok(
        val item: MemoryItemDTO?, val items: List<MemoryItemDTO>?, val changed: Int?,
        val full: Boolean = false, val skipped: Int = 0, val firstChanged: String? = null,
    ) : MemoryWrite
    /** 409 memory_changed：编辑期间秘书改过这条，带回现在那份。 */
    data class Conflict(val current: MemoryItemDTO) : MemoryWrite
    /** 其余失败：给人看的那句话。 */
    data class Failed(val say: String) : MemoryWrite
}

object MemoryRules {
    /**
     * 读一次 /memory 之后屏上落成什么（quetail-ios#86 ②）：读到就换上、清掉失败标记；读失败**手里那份照留**，但失败标记一律亮。
     */
    fun afterLoad(fetched: List<MemoryItemDTO>?, current: List<MemoryItemDTO>?): Pair<List<MemoryItemDTO>?, Boolean> =
        if (fetched != null) fetched to false else current to true

    /** 屏上那份是不是别的会话读的。还没读成过（null）不算换了。 */
    fun sessionChanged(loadedFor: Int?, now: Int): Boolean = loadedFor != null && loadedFor != now

    const val KEY_GENERATE = "memory.generate"
    const val KEY_SEARCH_CHATS = "memory.searchChats"
    const val KEY_SENSITIVE = "memory.sensitive"

    /** 组的顺序与组名（与 PC 一致）。 */
    val groups: List<Pair<String, String>> = listOf("you" to uiStr(R.string.mem_you), "topic" to uiStr(R.string.mem_topic), "area" to uiStr(R.string.mem_domain), "person" to uiStr(R.string.mem_people))

    /** 一条归哪组；认不得的类当话题。 */
    fun group(kind: String): String = when (kind) {
        "preferences", "profile" -> "you"
        "area", "person" -> kind
        else -> "topic"
    }

    /** 按组分好（组内保持服务端顺序）；空组不要，「你」永远在。 */
    fun grouped(items: List<MemoryItemDTO>): List<Pair<String, List<MemoryItemDTO>>> =
        groups.mapNotNull { (key, label) ->
            val list = items.filter { group(it.kind) == key }
            if (key == "you" || list.isNotEmpty()) label to list else null
        }

    fun groupLabel(kind: String): String = groups.firstOrNull { it.first == group(kind) }?.second ?: uiStr(R.string.mem_topic)

    /** 详情页「最后更新 今天 09:30 / 5 天前 / 09-07」：去掉「更新」二字，今天的带时分。 */
    fun agoText(iso: String, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = updatedText(iso, now, zone).replace(uiStr(R.string.mem_updated_suffix), "").replace(uiStr(R.string.mem_updated), "")
        val d = parseIso(iso)
        if (t != uiStr(R.string.mem_today) || d == null) return t
        val z = d.atZone(zone)
        return String.format(Locale.ROOT, uiStr(R.string.mem_today_at), z.hour, z.minute)
    }

    /** 冲突条第二段（设计侧 237：按 source 分四句，后接「现在保存会盖掉那一版。」）。 */
    fun changedText(source: String, updatedAt: String, zone: ZoneId = ZoneId.systemDefault()): String {
        val hm = parseIso(updatedAt)?.atZone(zone)?.let { String.format(Locale.ROOT, "%02d:%02d", it.hour, it.minute) } ?: ""
        val who = when (source) {
            "chat" -> uiStr(R.string.mem_src_chat, hm)
            "instruct" -> uiStr(R.string.mem_src_told, hm)
            "import" -> uiStr(R.string.mem_src_import, hm)
            else -> uiStr(R.string.mem_src_elsewhere, hm)
        }
        return who + uiStr(R.string.mem_overwrite_warn)
    }

    /** 固定两条：标题、一句话改不了，删除 = 清空。 */
    fun isFixed(kind: String): Boolean = kind == "preferences" || kind == "profile"

    /** 可新建的三类。 */
    val freeKinds: List<Pair<String, String>> = listOf("topic" to uiStr(R.string.mem_topic), "area" to uiStr(R.string.mem_domain), "person" to uiStr(R.string.mem_people))

    /** 正文 → 要点：去掉开头的 `- ` / `* `（只剩一个「-」的行也算空），空行丢掉。 */
    fun bodyLines(body: String): List<String> = body.split("\n").mapNotNull { raw ->
        var s = raw.trim { it == ' ' || it == '\t' }
        if (s == "-" || s == "*") return@mapNotNull null
        if (s.startsWith("- ") || s.startsWith("* ")) s = s.drop(2).trim { it == ' ' || it == '\t' }
        s.ifEmpty { null }
    }

    fun isEmpty(m: MemoryItemDTO): Boolean = bodyLines(m.body).isEmpty()

    /** 服务端 ISO 时间 → Instant（带不带小数秒都认）。 */
    fun parseIso(s: String): Instant? =
        runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull() ?: runCatching { Instant.parse(s) }.getOrNull()

    /** 更新时间 →「今天更新 / 昨天更新 / N 天前更新 / 09-07 更新 / 2025-12-31 更新」；解不开回空串。按 [zone] 数天。 */
    fun updatedText(iso: String, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = parseIso(iso) ?: return ""
        val day = d.atZone(zone).toLocalDate()
        val today = now.atZone(zone).toLocalDate()
        val diff = ChronoUnit.DAYS.between(day, today)
        if (diff <= 0) return uiStr(R.string.mem_upd_today)
        if (diff == 1L) return uiStr(R.string.mem_upd_yesterday)
        if (diff < 7) return uiStr(R.string.mem_upd_days, diff)
        val md = String.format(Locale.ROOT, "%02d-%02d", day.monthValue, day.dayOfMonth)
        return if (today.year == day.year) uiStr(R.string.mem_upd_md, md) else uiStr(R.string.mem_upd_ymd, day.year, md)
    }

    private fun JsonObject.s(k: String): String = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: ""

    /** 回包里的一项 → DTO（缺 id 回 null，其余缺了给空串）。 */
    fun item(any: JsonElement?): MemoryItemDTO? {
        val o = any as? JsonObject ?: return null
        val id = o.s("id").ifEmpty { return null }
        return MemoryItemDTO(id, o.s("kind"), o.s("title"), o.s("summary"), o.s("body"), o.s("updated_at"), o.s("source"))
    }

    /** `{items:[…]}` → 列表；没有 items 回 null（= 读不懂，不当成「没有记忆」）。 */
    fun items(json: JsonObject?): List<MemoryItemDTO>? {
        val arr = json?.get("items") as? JsonArray ?: return null
        return arr.mapNotNull { item(it) }
    }

    /** 一次写的结果落档。`status` null = 没连上。 */
    fun write(status: Int?, json: JsonObject?): MemoryWrite {
        status ?: return MemoryWrite.Failed(uiStr(R.string.mem_net_fail))
        if (status in 200..299) {
            val list = json?.get("changed") as? JsonArray
            val first = list?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { (it["deleted"] as? JsonPrimitive)?.booleanOrNull != true }
                ?.let { (it["id"] as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
            return MemoryWrite.Ok(
                item = item(json?.get("item")), items = items(json), changed = list?.size,
                full = (json?.get("full") as? JsonPrimitive)?.booleanOrNull ?: false,
                skipped = (json?.get("skipped") as? JsonPrimitive)?.intOrNull ?: 0,
                firstChanged = first,
            )
        }
        if (status == 409 && (json?.get("state") as? JsonPrimitive)?.contentOrNull == "memory_changed") {
            item(json["current"])?.let { return MemoryWrite.Conflict(it) }
        }
        val detail = ((json?.get("detail") as? JsonPrimitive)?.contentOrNull ?: "").trim()
        return MemoryWrite.Failed(detail.ifEmpty { uiStr(R.string.mem_save_fail) })
    }

    fun importedText(changed: Int?): String =
        if ((changed ?: 0) > 0) uiStr(R.string.mem_imported, changed ?: 0) else uiStr(R.string.mem_nochange)

    /** 记忆满了、要新建的没建成那句（设计侧 236 字面）。 */
    val FULL_TEXT: String get() = uiStr(R.string.mem_full)

    /** 导入碰上满 200 条那句（设计侧 238；warning 一档，局部失败不是出错）。 */
    fun importFullText(skipped: Int): String =
        uiStr(R.string.mem_full_partial, skipped)

    fun toldText(changed: Int?): String =
        if ((changed ?: 0) > 0) uiStr(R.string.mem_updated_n, changed ?: 0) else uiStr(R.string.mem_nochange)
}
