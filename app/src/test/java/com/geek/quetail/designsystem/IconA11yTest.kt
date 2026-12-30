package com.geek.quetail.designsystem

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** quetail-android#42 的结构闸：**图标独占的可点控件必须有读屏名称**。
 *  真机 evidence：保险箱详情页的眼睛 / 复制 / ⋯ / + 在 uiautomator 里 content-desc 全空，
 *  TalkBack 只读「按钮」。在 main 上扫源码把这条钉死，不许回退。
 *
 *  判据（与人工排查同一套）：
 *  -  clickable 修饰链前后 400/700 字符窗、或图标自己的参数里有 contentDescription → 合规
 *    （容器 `.semantics { contentDescription = … }` 与图标参数等价 —— 标签的是同一个控件）；
 *  -  点击内容区里有 `Text(` → 图标是文字的装饰，合并语义后连带可读，不要求；
 *  -  其余 = 图标独占按钮没有名字，违规。
 *  扫描是启发式的（Compose 结构没法正则解析），误报方向是**漏报**不是错报 —— 放过就放过，
 *  但抓到的一定是真问题。 */
class IconA11yTest {
    /** 兼容 Gradle 从项目根或 app 目录执行（NotificationIconsTest 同款）。 */
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    /** 括号平衡抓完整调用（参数里可能套 lambda / 三引号字符串）。 */
    private fun balancedCall(src: String, openParen: Int): String? {
        var depth = 0; var i = openParen; var quote: Char? = null
        while (i < src.length) {
            val ch = src[i]
            when {
                quote != null -> {
                    if (ch == '\\') { i += 2; continue }
                    if (ch == quote) quote = null
                }
                ch == '"' || ch == '\'' -> quote = ch
                ch == '(' -> depth++
                ch == ')' -> {
                    depth--
                    if (depth == 0) return src.substring(openParen, i + 1)
                }
            }
            i++
        }
        return null
    }

    @Test fun iconOnlyClickablesHaveContentDescriptions() {
        val root = main.resolve("java/com/geek/quetail")
        val violations = mutableListOf<String>()
        root.walkTopDown().filter { it.extension == "kt" && !it.path.contains("/test") }.forEach { f ->
            if (f.path.contains("designsystem")) return@forEach      // 基元层不判，判使用方
            val src = f.readText()
            for (m in Regex("""\.clickable\(""").findAll(src)) {
                val before = src.substring(maxOf(0, m.range.first - 400), m.range.first)
                val after = src.substring(m.range.first, minOf(src.length, m.range.first + 1200))
                val iconPos = after.indexOf("QuetailIcon(")
                if (iconPos < 0) continue
                val chainWin = before + after.take(700)
                val callStart = m.range.first + iconPos + "QuetailIcon(".length - 1
                val call = balancedCall(src, callStart)
                val labeled = "contentDescription" in chainWin || (call != null && "contentDescription" in call)
                if (labeled) continue
                // 点击内容区里的文字（图标前后都算）→ 装饰性图标，随文字一起读
                if ("Text(" in after.substring(0, minOf(after.length, iconPos + 700))) continue
                val line = src.substring(0, m.range.first).count { it == '\n' } + 1
                violations += "${f.relativeTo(root)}:$line"
            }
        }
        assertTrue(
            "图标独占的可点控件缺读屏名称（quetail-android#42）：\n" + violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }
}
