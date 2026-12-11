package com.geek.umbra.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #26 的界面文案闸门：英语系统 / App 跟随系统时，同一页不能一半走英文资源、一半还是 Kotlin 里的中文字面量。
 * 这里不做「全仓零中文」——存储 wire 值、用户内容和纯判据夹具本来就有中文；只钉住本单先收口的页面文件，
 * 其余真正留在代码里的中文 wire 值必须列进 allowedWireLiterals，防止把「内部值」和「界面文案」混在一起。
 * JVM 单测拿不到 Android 资源，所以照 DesignSystemCopyTest 的做法直接读源码与 res/xml。
 */
class LocaleCopyTest {
    private data class Lit(val line: Int, val text: String)

    private fun file(rel: String): File =
        listOf(File(rel), File("app/$rel")).firstOrNull { it.exists() } ?: error("读不到 $rel")

    /** 只扫字符串字面量，跳过 // 与块注释；不支持的三引号原文这些页面目前没有，遇到了也按字面量读出。 */
    private fun literals(f: File): List<Lit> {
        val s = f.readText()
        val out = mutableListOf<Lit>()
        var i = 0
        var line = 1
        while (i < s.length) {
            if (s[i] == '\n') { line++; i++; continue }
            if (s.startsWith("//", i)) {
                val j = s.indexOf('\n', i)
                i = if (j < 0) s.length else j
                continue
            }
            if (s.startsWith("/*", i)) {
                val j = s.indexOf("*/", i + 2)
                val end = if (j < 0) s.length else j + 2
                line += s.substring(i, end).count { it == '\n' }
                i = end
                continue
            }
            if (s.startsWith("\"\"\"", i)) {
                val startLine = line
                var j = i + 3
                while (j < s.length && !s.startsWith("\"\"\"", j)) {
                    if (s[j] == '\n') line++
                    j++
                }
                out += Lit(startLine, s.substring(i + 3, minOf(j, s.length)))
                i = minOf(j + 3, s.length)
                continue
            }
            if (s[i] == '"') {
                val startLine = line
                var j = i + 1
                val b = StringBuilder()
                var esc = false
                while (j < s.length) {
                    val ch = s[j]
                    when {
                        esc -> { b.append('\\').append(ch); esc = false }
                        ch == '\\' -> esc = true
                        ch == '"' -> break
                        ch == '\n' -> break
                        else -> b.append(ch)
                    }
                    j++
                }
                out += Lit(startLine, b.toString())
                i = j + 1
                continue
            }
            i++
        }
        return out
    }

    private val cjk = Regex("[\\u4e00-\\u9fff]")

    /** 本单先收口的页面：issue 点名的提醒列表/详情/编辑/附件、账号页、「我」页。 */
    private val pageFiles = listOf(
        "src/main/java/com/geek/umbra/feature/reminder/ReminderScreens.kt",
        "src/main/java/com/geek/umbra/feature/reminder/ReminderAtts.kt",
        "src/main/java/com/geek/umbra/feature/reminder/ReminderDisplay.kt",
        "src/main/java/com/geek/umbra/feature/account/AccountScreens.kt",
        "src/main/java/com/geek/umbra/feature/me/MeScreens.kt",
    )

    /**
     * 这些中文不是界面文案，而是落库 / wire / 判定值；翻译成资源反而会改业务语义。
     * 名单只收「值本身就是协议」的字符串，不收「顺手写死的界面字」。
     */
    private val wireKeys = setOf(
        // 重复规则 / 频率 / 结束选项：落库 wire 值，iOS 与 PC 同一份，翻译会破坏同步协议。
        "不重复", "每天", "每周", "每月", "工作日", "自定义", "小时", "天", "周", "月", "年", "永不", "指定日期",
        // 列表分组内部 key：只做归组与排序，屏上显示走 reminderGroupLabel 翻译。
        "已过期", "今天", "明天", "本周", "更远", "到地方时", "已完成", "已结束重复",
        // 提醒来源落库值：中文老数据已经在服务端，显示走 reminderSourceLabel 翻译。
        "聊天", "手动添加",
    )
    /** 中文日期格式串与英文格式串在 if (reminderEnglish) 分支里成对出现，本身就是本地化机制，不是待翻译文案。 */
    private val zhDatePatterns = setOf("M月d日 HH:mm", "yyyy年M月d日 HH:mm", "M月d日", "yyyy年M月d日")

    private val allowedWireLiterals = mapOf(
        "src/main/java/com/geek/umbra/feature/reminder/ReminderScreens.kt" to wireKeys,
        "src/main/java/com/geek/umbra/feature/reminder/ReminderDisplay.kt" to wireKeys + zhDatePatterns,
    )

    /** 页面文件里未豁免的中文字符串字面量必须清零；这同时挡住以后再写回去。 */
    @Test fun issuePagesHaveNoUnapprovedChineseLiterals() {
        val hits = pageFiles.flatMap { rel ->
            val allowed = allowedWireLiterals[rel].orEmpty()
            literals(file(rel)).filter { lit ->
                cjk.containsMatchIn(lit.text) && lit.text !in allowed
            }.map { "${rel.substringAfterLast('/')}:${it.line} ${it.text.take(90)}" }
        }
        assertTrue("还有中文界面文案硬编码：\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    /** issue 明确点到的三处不能只是「碰巧没扫到」：标题、详情/编辑、附件上限都得改成资源。 */
    @Test fun issueExamplesUseResources() {
        val reminder = file("src/main/java/com/geek/umbra/feature/reminder/ReminderScreens.kt").readText()
        val atts = file("src/main/java/com/geek/umbra/feature/reminder/ReminderAtts.kt").readText()
        assertTrue("同步失败卡标题仍写死", !reminder.contains("\"同步不上提醒\""))
        assertTrue("提醒详情标题仍写死", !reminder.contains("\"提醒详情\""))
        assertTrue("详情页编辑按钮仍写死", !reminder.contains("UmbraTopBarText(\"编辑\""))
        assertTrue("附件上限仍写死", !atts.contains("\"最多 \${Reminder.maxAtts} 张\"") && !atts.contains("\"最多 4 张\""))
    }

    private fun value(dir: String, key: String): String? {
        val base = file("src/main/res/$dir")
        return base.listFiles().orEmpty().filter { it.name.startsWith("strings") && it.extension == "xml" }.firstNotNullOfOrNull { xml ->
            Regex("<string name=\"${Regex.escape(key)}\"[^>]*>([^<]*)</string>").find(xml.readText())?.groupValues?.get(1)
        }
    }

    /** 先钉住本单第一批新增键：中英两边都要有值，避免英文资源缺 key 又落回中文。 */
    @Test fun newLocaleKeysHaveBothLanguages() {
        val keys = listOf(
            "reminder_sync_failed_title",
            "reminder_detail_title",
            "reminder_action_edit",
            "reminder_atts_limit",
            "account_signin_needed_body",
            "account_signout_action",
            "me_home_title",
        )
        for (key in keys) {
            assertTrue("values 缺 $key", !value("values", key).isNullOrBlank())
            assertTrue("values-en 缺 $key", !value("values-en", key).isNullOrBlank())
        }
    }
}
