package com.geek.quetail.designsystem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * quetail-android#5：三个共享件的字号 / 间距 / 圆角取值走 QuetailType / QuetailDimens，不写数字字面量
 * （读源码的结构闸，同 SwipeIconsTest / DesignSystemCopyTest 的做法）。
 *
 * 钉住的范围（提示词严格限定，不外扩）：
 *  - feature/me/MeKit.kt —— 全文件不得再有 fontSize 数字字面量；
 *  - app/AccountSwitchGate.kt —— 全文件不得再有 fontSize 数字字面量，弹层内衬走 sp7 / sp6；
 *  - feature/money/MoneyUi.kt 的 MoneyCardNoData 函数段 —— 不得再有 fontSize 数字字面量（本文件其余部分不归本单）。
 *
 * 新补进 QuetailType 的五档也一并钉住取值与出处语义：note / rowValue / rowValueMono / sheetBody / emptyTitle。
 */
class SharedUiTokensTest {
    private fun file(rel: String): File =
        listOf(File(rel), File("app/$rel")).firstOrNull { it.exists() } ?: error("读不到 $rel")

    private fun src(rel: String): String = file(rel).readText()

    /** 数字字号字面量（`fontSize = 16.sp` / `13.5.sp` 这种；`fontSize = size.sp` 参数化的不算）。 */
    private val literalFontSize = Regex("""fontSize\s*=\s*(?:if\s*\([^)]*\)\s*)?\d+(?:\.\d+)?\.sp""")

    /** 抠一个顶层函数的函数体（从 `fun name(` 到下一个顶层 `fun ` / `}` 收尾——按换行后无缩进 keyword 粗切，够用）。 */
    private fun funSlice(source: String, name: String): String {
        val start = source.indexOf("fun $name(")
        assertTrue("$name 不在源码里", start >= 0)
        val rest = source.substring(start)
        val next = Regex("""\n(?:@Composable\s*\n)?(?:private\s+)?fun \w+\(""").find(rest, 10)
        return if (next != null) rest.substring(0, next.range.first) else rest
    }

    @Test fun `QuetailType 新补五档的取值与稿一致`() {
        val tokens = src("src/main/java/com/geek/quetail/designsystem/QuetailTokens.kt")
        // note：行副行 / 说明注记 12.5/400 行高 17（iOS QuetailSettingsKit 行副行 sans(12.5, .w400)）
        assertTrue("note 档", Regex("""val note\s*=\s*TextStyle\(fontSize\s*=\s*12\.5\.sp,\s*fontWeight\s*=\s*FontWeight\.Normal,\s*lineHeight\s*=\s*17\.sp\)""").containsMatchIn(tokens))
        // rowValue / rowValueMono：行值 14.5/400、等宽 13.5（iOS sans(14.5, .w400) / mono(13.5)）
        assertTrue("rowValue 档", Regex("""val rowValue\s*=\s*TextStyle\(fontSize\s*=\s*14\.5\.sp,\s*fontWeight\s*=\s*FontWeight\.Normal\)""").containsMatchIn(tokens))
        assertTrue("rowValueMono 档", Regex("""val rowValueMono\s*=\s*TextStyle\(fontFamily\s*=\s*FontFamily\.Monospace,\s*fontSize\s*=\s*13\.5\.sp\)""").containsMatchIn(tokens))
        // sheetBody：弹层说明正文 14/400 行高 21（本仓 QuetailSheets 弹层正文的事实规格）
        assertTrue("sheetBody 档", Regex("""val sheetBody\s*=\s*TextStyle\(fontSize\s*=\s*14\.sp,\s*fontWeight\s*=\s*FontWeight\.Normal,\s*lineHeight\s*=\s*21\.sp\)""").containsMatchIn(tokens))
        // emptyTitle：卡内空态标题 14/560（iOS QuetailCardNoData sans(14, .w560)）
        assertTrue("emptyTitle 档", Regex("""val emptyTitle\s*=\s*TextStyle\(fontSize\s*=\s*14\.sp,\s*fontWeight\s*=\s*W560\)""").containsMatchIn(tokens))
    }

    @Test fun `MeKit 不再有 fontSize 数字字面量`() {
        val s = src("src/main/java/com/geek/quetail/feature/me/MeKit.kt")
        val hits = literalFontSize.findAll(s).map { it.value }.toList()
        assertTrue("MeKit 还剩字号字面量：$hits", hits.isEmpty())
        // 该出现的 token：行标题 rowTitle、行副行 note、行值 rowValue / rowValueMono
        for (tok in listOf("QuetailType.rowTitle", "QuetailType.note", "QuetailType.rowValue", "QuetailType.rowValueMono")) {
            assertTrue("MeKit 没用 $tok", tok in s)
        }
        // 水平内衬 14 有档（sp5），不该再写字面量
        assertFalse("MeKit 还写 horizontal = 14.dp", "horizontal = 14.dp" in s)
    }

    @Test fun `AccountSwitchGate 不再有 fontSize 数字字面量，弹层内衬走 token`() {
        val s = src("src/main/java/com/geek/quetail/app/AccountSwitchGate.kt")
        val hits = literalFontSize.findAll(s).map { it.value }.toList()
        assertTrue("AccountSwitchGate 还剩字号字面量：$hits", hits.isEmpty())
        assertTrue("标题走 sectionTitle", "QuetailType.sectionTitle" in s)
        assertTrue("正文走 sheetBody", "QuetailType.sheetBody" in s)
        assertTrue("左右内衬走 sp7", "horizontal = QuetailDimens.sp7" in s)
        assertTrue("上下内衬走 sp6", "vertical = QuetailDimens.sp6" in s)
    }

    @Test fun `MoneyCardNoData 函数段不再有 fontSize 数字字面量`() {
        val s = funSlice(src("src/main/java/com/geek/quetail/feature/money/MoneyUi.kt"), "MoneyCardNoData")
        val hits = literalFontSize.findAll(s).map { it.value }.toList()
        assertTrue("MoneyCardNoData 还剩字号字面量：$hits", hits.isEmpty())
        assertTrue("空态标题走 emptyTitle", "QuetailType.emptyTitle" in s)
        assertTrue("行距 9 走 sp3", "QuetailDimens.sp3" in s)
        assertTrue("图标块 48 走 iconBlockXL", "QuetailDimens.iconBlockXL" in s)
    }
}
