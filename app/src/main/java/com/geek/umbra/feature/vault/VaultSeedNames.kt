// 保险箱内置分组的显示翻译层（#26 第四轮）：种子中文名落库不改写（与 iOS/PC 同一份种子、跨端同步），
// 但英语界面不能把存储的中文直接画出来。原则（产品经理定）：**存储名仍等于内置种子中文名时才翻译** ——
// 用户自己改过的名字是用户内容，原样显示。分组 id 是建库时随机生成的，不能按 id 认种子，只能按名字比对。
package com.geek.umbra.feature.vault

import com.geek.umbra.R
import com.geek.umbra.app.uiStr

object VaultSeedNames {
    /** 种子中文名 → 资源键。与 VaultDefaults.typeSeeds 一一对应（顺序无关，按名比对）。 */
    internal val typeSeedsMap = mapOf(
        "登录" to R.string.vtseed_login,
        "银行卡" to R.string.vtseed_bank,
        "证件/文档" to R.string.vtseed_iddoc,
        "安全笔记" to R.string.vtseed_note,
    )

    /** 分组显示名：仍是内置种子中文名 → 按界面语言取资源；用户改过的/自定义的原样。 */
    fun typeDisplay(storedName: String): String {
        val key = typeSeedsMap[storedName] ?: return storedName
        return uiStr(key)
    }

    /**
     * fmt2→fmt3 迁移写进库的默认节点标题（VaultNodeDefaults.TITLES 五个值 + 孤儿附件标题）→ 资源键。
     * 标题的词与 kindName 逐字同源，直接复用 vtm_kind_* 键。迁移要确定、只写中文（跨端同字节），落库不改；
     * 显示时仍是这几个默认值才翻译 —— 用户改过的标题是用户内容。
     */
    // 注意含 fmt2 分组种子四值：迁移会把 fmt2 的 type 名（「登录」「银行卡」…）复制成 fmt3 cat 节点的标题，
    // 节点标题等于这几个种子名的，同样是「没改过的内置种子名」，按同一原则翻译。
    internal val treeTitles = mapOf(
        "登录" to R.string.vtseed_login,
        "银行卡" to R.string.vtseed_bank,
        "证件/文档" to R.string.vtseed_iddoc,
        "安全笔记" to R.string.vtseed_note,
        // 迁移 278/285 行：secret 控件无标签时落库标题「密文」（复用 iOS 键 s_05811581，逐字一致）；
        // 未知控件无标签时落库标题「未知控件」——同为迁移默认中文，显示时翻译。
        "密文" to R.string.s_05811581,
        "未知控件" to R.string.vtseed_unknown_ctl,
        "文本" to R.string.vtm_kind_text,
        "账号" to R.string.vtm_kind_acct,
        "表格" to R.string.vtm_kind_table,
        "图片" to R.string.vtm_kind_img,
        "附件" to R.string.vtm_kind_file,
        VaultMigrate3.ORPHAN_ATT_TITLE to R.string.vtseed_orphan_att,
    )

    /** 节点标题显示：仍是迁移默认中文 → 按界面语言取资源；否则原样。 */
    fun treeTitleDisplay(storedTitle: String): String {
        val key = treeTitles[storedTitle] ?: return storedTitle
        return uiStr(key)
    }

    /** 表格种子列头（「项」「内容」）→ 资源键。列头是用户可改的表格数据，只有仍是种子默认值才翻译。 */
    internal val tableCols = mapOf(
        "项" to R.string.vtseed_col_item,
        "内容" to R.string.vtseed_col_content,
    )

    /** 表格列头显示：仍是种子默认列头 → 按界面语言取资源；用户改过的列头原样。 */
    fun tableColDisplay(storedCol: String): String {
        val key = tableCols[storedCol] ?: return storedCol
        return uiStr(key)
    }
}
