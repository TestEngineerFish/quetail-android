// 保险箱内置分组的显示翻译层（#26 第四轮）：种子中文名落库不改写（与 iOS/PC 同一份种子、跨端同步），
// 但英语界面不能把存储的中文直接画出来。原则（产品经理定）：**存储名仍等于内置种子中文名时才翻译** ——
// 用户自己改过的名字是用户内容，原样显示。分组 id 是建库时随机生成的，不能按 id 认种子，只能按名字比对。
package com.geek.quetail.feature.vault

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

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
        VaultMigrate3.ORPHAN_ATT_TITLE to R.string.vtseed_orphan_att,
        // #26 第八轮：迁移把旧控件 label 原样复制成节点标题，label 是建控件当时界面语言的种类名——
        // 所以默认名要中英双认（中文界面建的落中文、英文界面建的落英文）。英文默认名映射到它自己的资源键
        // 而不是种类键（#26 第九轮验收纠正）：存储值是 Username 时只可能来自英文界面建的控件 label——
        // fmt3 新建和迁移的缺省标题写的是中文「账号」，永远落不出 Username——所以英文界面要显示 Username 原词
        // （s_90138491），不是种类名的 Account；「账号」则继续按种类口径显示 Account（vtm_kind_acct）不混。
        // 「字段」「文件」中文与其余英文默认名同理；kind 与旧控件类型不一一同名（secret→遮盖文本、field→文本、
        // files→file），所以不能按迁移后的 kind 过滤，按标题值本身双向识别。
        "Username" to R.string.s_90138491,
        "Secret" to R.string.s_05811581,
        "字段" to R.string.vrec_fields,
        "Fields" to R.string.vrec_fields,
        "Text" to R.string.vtm_kind_text,
        "Image" to R.string.vtm_kind_img,
        "文件" to R.string.chat_attach_file,
        "File" to R.string.chat_attach_file,
    )

    /** 「附件」/Attachments 只在 img/file 节点上认（迁移后 images→img、files→file）——
     *  其他种类节点上用户手写的同名标题是用户内容，不能误判成默认名（#26 第八轮简报明示）。 */
    internal val treeAttTitles = mapOf(
        // 中文「附件」两键同字，沿用种类键；英文 Attachments 必须用 reminder_field_atts ——
        // 存储值是空附件兜底的默认名原文，vtm_kind_file 的英文是 Attachment 单数，换了词（#26 第九轮验收点名）。
        "附件" to R.string.reminder_field_atts,
        "Attachments" to R.string.reminder_field_atts,
    )

    /** 节点标题显示：仍是迁移/旧控件默认名（中文或英文）→ 按界面语言取资源；否则原样。
     *  [kind] 用于附件限定：「附件」/Attachments 只在 img/file 节点上按默认名译，调用方传不了 kind 时从严不认。 */
    fun treeTitleDisplay(storedTitle: String, kind: String? = null): String {
        treeTitles[storedTitle]?.let { return uiStr(it) }
        if (kind == "img" || kind == "file") treeAttTitles[storedTitle]?.let { return uiStr(it) }
        return storedTitle
    }

    /** 表格种子列头（「项」「内容」）→ 资源键。列头是用户可改的表格数据，只有仍是种子默认值才翻译。 */
    internal val tableCols = mapOf(
        "项" to R.string.vtseed_col_item,
        "内容" to R.string.vtseed_col_content,
    )

    /**
     * 旧控件记录的控件默认名（VaultBlockKind.name 用的资源）→ type 到 (中文默认名, 英文默认名, 资源键)。
     * 双向识别的必要性（#26 第七轮）：VaultBlockKind.make 把**创建当时**界面语言的种类名写进 label——
     * 中文界面建的落「账号」，英文界面建的落 "Username"；之后切语言，另一种语言的默认名也会出现在存储里。
     * 所以「仍是默认名」要同时认中文和英文两份；用户改过的标签（不等于任何一份）原样显示。
     * 两份默认名与 values / values-en 的资源逐字一致，SeedNamesTest 钉住。
     */
    internal val blockLabelDefaults = mapOf(
        "account" to Triple("账号", "Username", R.string.s_90138491),
        "secret" to Triple("密文", "Secret", R.string.s_05811581),
        "field" to Triple("字段", "Fields", R.string.vrec_fields),
        "text" to Triple("文本", "Text", R.string.s_f1926e9b),
        "images" to Triple("图片", "Image", R.string.s_be8da62e),
        "files" to Triple("文件", "File", R.string.chat_attach_file),
    )

    /** images/files 空值行的种类兜底（reminder_field_atts）：附件 / Attachments。只在这两种类型上认。 */
    internal val attsLabelDefault = Triple("附件", "Attachments", R.string.reminder_field_atts)

    /**
     * 控件标签显示：label 仍等于该类型的默认名（中文或英文）→ 按当前界面语言取资源；
     * images/files 额外认「附件」/Attachments（空值行兜底那份默认名）。用户改过的标签原样返回。
     * 只在显示层用——label 的落库值与同步协议一概不改写。
     */
    fun blockLabelDisplay(type: String, storedLabel: String): String {
        if (storedLabel.isEmpty()) return storedLabel
        blockLabelDefaults[type]?.let { (zh, en, key) ->
            if (storedLabel == zh || storedLabel == en) return uiStr(key)
        }
        if (type == "images" || type == "files") {
            val (azh, aen, akey) = attsLabelDefault
            if (storedLabel == azh || storedLabel == aen) return uiStr(akey)
        }
        return storedLabel
    }

    /** 表格列头显示：仍是种子默认列头 → 按界面语言取资源；用户改过的列头原样。 */
    fun tableColDisplay(storedCol: String): String {
        val key = tableCols[storedCol] ?: return storedCol
        return uiStr(key)
    }
}
