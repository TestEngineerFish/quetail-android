package com.geek.quetail.feature.vault

import org.junit.Assert.assertEquals
import org.junit.Test

/** 查看态就地编辑的纯判据：@ 引用锁住、表格只改目标格，别的一个字节都不动。 */
class VaultInlineEditRulesTest {
    @Test fun mentionStaysLocked() {
        assertEquals("普通正文可以在手机上改", true, VaultInlineEditRules.canEditText("第一段\n第二段"))
        assertEquals("普通表格格可以在手机上改", true, VaultInlineEditRules.canEditCell("root@example.com"))
        assertEquals("带 @ 引用的正文不能在手机上改坏标记", false, VaultInlineEditRules.canEditText("见 @[备份](node123)"))
        assertEquals("带 @ 引用的格子不能在手机上改坏标记", false, VaultInlineEditRules.canEditCell("见 @[备份](item1/node2)"))
    }

    @Test fun paddedRowsNeverDropsExtraCells() {
        val rows = listOf(listOf("a"), listOf("x", "y", "extra"))
        assertEquals(
            "短行补齐到表头列数；比表头长的旧数据一个都不能裁掉",
            listOf(listOf("a", "", ""), listOf("x", "y", "extra")),
            VaultInlineEditRules.paddedRows(rows, 3),
        )
    }

    @Test fun replaceCellOnlyTouchesTargetCell() {
        val rows = listOf(listOf("a", "b"), listOf("x", "y"))
        assertEquals(
            listOf(listOf("a", "b"), listOf("x", "新")),
            VaultInlineEditRules.replaceCell(rows, 1, 1, "新"),
        )
        assertEquals("行号越界时原样返回", rows, VaultInlineEditRules.replaceCell(rows, 2, 0, "坏"))
        assertEquals("负列号越界时原样返回", rows, VaultInlineEditRules.replaceCell(rows, 0, -1, "坏"))
    }
}
