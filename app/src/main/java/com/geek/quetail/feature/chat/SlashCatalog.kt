// 「/」快捷输入的动作目录（iOS: Features/Chat/SlashPanel.swift 的 SlashAction / SlashCatalog，批次 005）。
//
// 发送形态：动作名以【动作名】前缀并进正文随消息发出，服务端零改动 —— 秘书的 LLM 认这个人话前缀。
// 「接入的能力」组故意不在：稿里的翻译 / 压视频只是示例，没有真实的 Skill / MCP 接入，摆假动作等于骗人点。
package com.geek.quetail.feature.chat

import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.Brand
import com.geek.quetail.designsystem.QuetailIconPaths

/** 一个快捷动作。k 是过滤用的英文键（也当 id）；label 是芯片和发送前缀；params 是选中后输入框的灰色占位。 */
data class SlashAction(val k: String, val label: String, val desc: String, val params: String, val icon: String, val tag: String? = null)

data class SlashGroup(val name: String, val items: List<SlashAction>)

object SlashCatalog {
    val groups: List<SlashGroup> = listOf(
        SlashGroup(uiStr(R.string.sl_group_record), listOf(
            SlashAction("money", uiStr(R.string.sl_money), uiStr(R.string.sl_money_desc), uiStr(R.string.sl_money_params), QuetailIconPaths.wallet),
            SlashAction("insp", uiStr(R.string.sl_insp), uiStr(R.string.sl_insp_desc), uiStr(R.string.sl_insp_params), QuetailIconPaths.bulb),
            SlashAction("rem", uiStr(R.string.sl_rem), uiStr(R.string.sl_rem_desc), uiStr(R.string.sl_rem_params), QuetailIconPaths.bell),
        )),
        SlashGroup(uiStr(R.string.sl_group_task), listOf(
            SlashAction("task", uiStr(R.string.sl_task), uiStr(R.string.sl_task_desc, Brand.displayName), uiStr(R.string.sl_task_params), QuetailIconPaths.task),
        )),
    )

    val total: Int get() = groups.sumOf { it.items.size }

    /** 灵感页「让 Quetail 去做这件事」预填用的就是这枚「创建任务」。 */
    val taskAction: SlashAction get() = groups[1].items[0]

    /** 按动作名找（ChatApi.startDraft 的 chip 传的是动作名）。 */
    fun byLabel(label: String): SlashAction? = groups.flatMap { it.items }.firstOrNull { it.label == label }

    /** 过滤：动作名包含查询串，或英文键包含小写查询串。空查询返回全目录，空组整组不出。 */
    fun filtered(q: String): List<SlashGroup> {
        if (q.isEmpty()) return groups
        val lower = q.lowercase()
        return groups.mapNotNull { g ->
            val items = g.items.filter { it.label.contains(q) || it.k.contains(lower) }
            if (items.isEmpty()) null else SlashGroup(g.name, items)
        }
    }
}
