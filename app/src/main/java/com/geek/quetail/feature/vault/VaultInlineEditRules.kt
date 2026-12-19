// 保险箱查看态就地编辑的纯判据。纯 Kotlin，不 import android.*：编辑边界与表格写回规则要在 JVM 用例里钉住。
package com.geek.quetail.feature.vault

/** 查看态就地编辑的边界：只改内容值，不碰节点布局 / 设置 / extra；@ 引用仍只能在电脑上改。 */
object VaultInlineEditRules {
    /** 正文能不能在手机上改。含 @ 引用时编辑框只能放原始标记，人一改就容易改坏，所以仍锁住。 */
    fun canEditText(raw: String): Boolean = !VaultMentionRules.hasMention(raw)

    /** 表格一格能不能在手机上改，规则同正文。 */
    fun canEditCell(raw: String): Boolean = !VaultMentionRules.hasMention(raw)

    /**
     * 编辑表格前把短行补齐到表头列数。**只补不裁**：比表头长的旧行可能藏着 PC 还没显示出来的数据，
     * 手机存一次就把尾巴裁掉，是和丢 extra 同一类事故。
     */
    fun paddedRows(rows: List<List<String>>, colCount: Int): List<List<String>> = rows.map { row ->
        if (row.size < colCount) row + List(colCount - row.size) { "" } else row
    }

    /**
     * 换掉一行里的一格。行号 / 列号越界时原样返回；列号越过这一行现有长度时补空到那一格，
     * 其它行与其它格一律按原值带回。
     */
    fun replaceCell(rows: List<List<String>>, row: Int, col: Int, value: String): List<List<String>> {
        if (row !in rows.indices || col < 0) return rows
        return rows.mapIndexed { ri, r ->
            if (ri != row) r else {
                val out = r.toMutableList()
                while (out.size <= col) out += ""
                out[col] = value
                out.toList()
            }
        }
    }
}
