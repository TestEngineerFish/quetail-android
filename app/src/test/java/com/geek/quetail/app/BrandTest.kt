package com.geek.quetail.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 品牌名收口（10-22）：对外叫 [Brand.productName]，旧代号不上界面，产品名只在 Brand.kt 一处。
 * 单测在 JVM 上拿不到 Android 资源，直接读 res 与源码（同 DesignSystemCopyTest 的做法）。
 */
class BrandTest {
    private fun file(rel: String): File =
        listOf(File(rel), File("app/$rel")).firstOrNull { it.exists() } ?: error("读不到 $rel")

    private fun value(dir: String, file: String, key: String): String? =
        Regex("<string name=\"${Regex.escape(key)}\"[^>]*>([^<]*)</string>").find(file("src/main/res/$dir/$file").readText())?.groupValues?.get(1)

    /** 代号整词（QuetailTheme、X-Quetail-Session 这类标识符里的不算）。 */
    // 后面只排除字母：代号后跟连字符的文件名也是对外显示，第一版排除了连字符，漏掉了导出文件名。
    private val codename = Regex("(?<![A-Za-z\\-.])Umbra(?![A-Za-z])")

    /** 深链只由当前协议唤起，自动填充服务必须和清单里的组件名匹配。 */
    @Test fun systemIdentifiers() {
        val manifest = file("src/main/AndroidManifest.xml").readText()
        val schemes = Regex("android:scheme=\"([^\"]+)\"").findAll(manifest).map { it.groupValues[1] }.toList()
        assertEquals(listOf("quetail"), schemes)
        assertTrue("未登记新的自动填充服务", "android:name=\".feature.autofill.QuetailAutofillService\"" in manifest)
        assertTrue("仍在登记旧自动填充服务", "UmbraAutofillService" !in manifest)
    }

    /** 旧协议、旧同步来源和旧数据标识都不得重新引入生产代码。 */
    @Test fun onlyCurrentProtocols() {
        val retired = Regex("""X-Umbra-|umbra://|\.umbraplugin|com\.umbra\.|journalctl -u umbra|umbra-(?:action|alarm)://|umbra-cn-holidays|umbra[-_.]vault|umbra\.(?:reminders?|phrases|clipboard|tingyusha)\b""", RegexOption.IGNORE_CASE)
        val hits = file("src/main").walk()
            .filter { it.isFile && it.extension in setOf("xml", "kt") }
            .filter { retired.containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertTrue("以下源文件又引用了旧协议：$hits", hits.isEmpty())
    }

    @Test fun reminderIdentifiers() {
        val source = file("src/main/java/com/geek/quetail/feature/reminder/ReminderNotifier.kt").readText()
        assertTrue("quetail-alarm://reminder/" in source && "quetail-action://reminder/" in source)
        assertTrue("只处理现行通知地址", "i.data == alarmUri(" in source && "i.data == actionUri(" in source)
        assertTrue("撤销不得创建闹钟", "PendingIntent.FLAG_NO_CREATE" in source.substringAfter("private fun cancelAlarm("))
    }

    /** 生成后的资源必须和品牌常量一致。 */
    @Test fun brandXmlMatchesBrandKt() {
        assertEquals(Brand.productName, value("values", "brand.xml", "app_name"))
        assertEquals(Brand.productName, value("values", "brand.xml", "brand_name"))
        // 英文表读 displayNameEn（10-23 起指向英文名 productNameEn）。
        assertEquals(Brand.displayNameEn, value("values-en", "brand.xml", "app_name"))
        assertEquals(Brand.displayNameEn, value("values-en", "brand.xml", "brand_name"))
        assertTrue(value("values", "brand.xml", "share_insp_title")!!.contains(Brand.productName))
        assertTrue(value("values-en", "brand.xml", "share_insp_title")!!.contains(Brand.displayNameEn))
    }

    /** 所有字符串资源的**值**里没有代号（name 属性不算，注释不算）—— strings_ios.xml 也一样：生成器根据占位符填入产品名。 */
    @Test fun noCodenameInStringResources() {
        val hits = file("src/main/res").walk().filter { it.isFile && it.extension == "xml" && it.parentFile.name.startsWith("values") }
            .flatMap { f ->
                Regex("<string name=\"(\\w+)\"[^>]*>([^<]*)</string>").findAll(f.readText().replace(Regex("<!--[\\s\\S]*?-->"), ""))
                    .filter { codename.containsMatchIn(it.groupValues[2]) }.map { "${f.parentFile.name}/${f.name}: ${it.groupValues[1]}" }
            }.toList()
        assertTrue("资源里还有写死的代号：$hits", hits.isEmpty())
    }

    /**
     * 生成的资源里不许残留 iOS 的占位符 {brand}：iOS 收口后文案表里写的是占位符，生成时必须换成产品名。
     * 第一版 PR 就栽在这儿 —— 当时重跑 gen_strings 读到了 iOS 改到一半的工作区，16 句原样印着 {brand}，而上面那条只查代号。
     */
    @Test fun noBrandTokenInResources() {
        val hits = file("src/main/res").walk().filter { it.isFile && it.extension == "xml" && it.parentFile.name.startsWith("values") }
            .filter { Brand.token in it.readText() }.map { "${it.parentFile.name}/${it.name}" }.toList()
        assertTrue("资源里还印着占位符 ${Brand.token}：$hits", hits.isEmpty())
    }

    /**
     * 英文界面显示英文名（10-23 定 Quetail）：values-en 下所有字符串资源里没有中文名 —— 改了 Brand.kt 忘了重跑
     * gen_brand.py / gen_strings.py，或 displayNameEn 又指回了中文名，这里会红。名字一律读常量，不写死。
     * 只有中文、没有英文的 iOS 条目不进 values-en（英文模式下整句回落中文，名字也是中文，与 iOS 一致），所以这里查得干净。
     */
    @Test fun englishShowsEnglishName() {
        assertEquals(Brand.productNameEn, Brand.displayNameEn)
        assertEquals(Brand.productNameEn, value("values-en", "brand.xml", "app_name"))
        val hits = file("src/main/res").walk().filter { it.isFile && it.extension == "xml" && it.parentFile.name == "values-en" }
            .flatMap { f ->
                Regex("<string name=\"(\\w+)\"[^>]*>([^<]*)</string>").findAll(f.readText())
                    .filter { Brand.productName in it.groupValues[2] }.map { "${f.name}: ${it.groupValues[1]}" }
            }.toList()
        assertTrue("英文资源里还显示中文名 ${Brand.productName}：$hits", hits.isEmpty())
        assertTrue("英文资源里一处英文名都没有，扫描写坏了", file("src/main/res/values-en/strings_ios.xml").readText().contains(Brand.productNameEn))
    }

    /**
     * 空格规则（全端统一，geek-99 10-22）：产品名挨着汉字或中文标点时两边不留空格，挨着英文或数字时留一个。
     * 查资源的值和 Kotlin 字面量（${'$'}{Brand.productName} 那种写法）；「 · 」「 › 」这类分隔符不在中文标点里，带的空格照留。
     */
    @Test fun noSpaceBetweenChineseAndProductName() {
        val cjk = "[\\u4e00-\\u9fff\\u3000-\\u303f\\uff00-\\uffef]"
        fun bad(name: String) = Regex("$cjk +${Regex.escape(name)}|${Regex.escape(name)} +$cjk")
        val inRes = bad(Brand.productName)
        val resHits = file("src/main/res").walk().filter { it.isFile && it.extension == "xml" && it.parentFile.name.startsWith("values") }
            .flatMap { f ->
                Regex("<string name=\"(\\w+)\"[^>]*>([^<]*)</string>").findAll(f.readText())
                    .filter { inRes.containsMatchIn(it.groupValues[2]) }.map { "${f.parentFile.name}/${f.name}: ${it.groupValues[1]}" }
            }.toList()
        val inKt = bad("${'$'}{Brand.productName}")
        val ktHits = file("src/main/java").walk().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line -> if (inKt.containsMatchIn(line)) "${f.name}:${i + 1}" else null }
        }.toList()
        assertTrue("产品名和中文之间有空格：${resHits + ktHits}", resHits.isEmpty() && ktHits.isEmpty())
    }

    // 这里要找的是显示给用户的字样。只豁免插值表达式开头这两个内部工具的名字，
    // 例如日期和链接拼接。表达式前后真正写死的品牌名仍然报错。
    private fun hasBrandLiteral(text: String): Boolean {
        val copy = text.replace(Regex("\\$\\{QuetailDateText\\.|\\$\\{(?:com\\.geek\\.quetail\\.net\\.)?QuetailUrl\\."), "")
        return Brand.productName in copy || Brand.productNameEn in copy
    }

    @Test fun distinguishInterpolatedUtilitiesFromDisplayText() {
        val expr = "\${QuetailUrl.value(id)}"
        assertTrue(!hasBrandLiteral("/devices/$expr"))
        assertTrue(!hasBrandLiteral(expr.replace("QuetailUrl", "com.geek.quetail.net.QuetailUrl")))
        assertTrue(!hasBrandLiteral("\${QuetailDateText.dayText(day)}"))
        assertTrue(hasBrandLiteral("Quetail $expr"))
        assertTrue(hasBrandLiteral("QuetailUrl.value(id)"))
        assertTrue(hasBrandLiteral("长尾雀 $expr"))
    }

    /** 产品名不在别处写死：手写的资源与 Kotlin 字面量一律引用（brand_name / Brand.productName），生成文件除外。注释不是界面文案，不算。 */
    @Test fun productNameOnlyInBrand() {
        val generated = setOf("brand.xml", "strings_ios.xml", "Brand.kt")
        val literal = Regex("\"(?:[^\"\\\\]++|\\\\.)*+\"")
        val hits = (file("src/main/res").walk() + file("src/main/java").walk())
            .filter { it.isFile && it.extension in setOf("xml", "kt") && it.name !in generated }
            .filter { f ->
                if (f.extension == "kt") {
                    // 只扫字符串字面量：注释里提到协议头 / 迁移说明不会上界面，第一版扫全文把它们误报成写死文案。
                    f.readLines().any { line -> literal.findAll(line.substringBefore("//")).any { hasBrandLiteral(it.value) } }
                } else {
                    val xml = f.readText()
                        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
                        .replace(Regex("""(<style\s+name=")Theme\.Quetail(?:\.Share)?(")"""), "$1Theme.Internal$2")
                    Brand.productName in xml || Brand.productNameEn in xml
                }
            }
            .map { it.name }.toList()
        assertTrue("这些文件里写死了产品名，改成引用：$hits", hits.isEmpty())
    }

    /**
     * 昵称「雀雀」只进三类闲着的地方（设计侧批次 287 §三：首次空状态标题、找不到的页面、关于 / 欢迎页），而且读常量。
     * 字面都由设计侧逐字给（287 任务空状态；290 §五 A 已删对象页、B 关于、C 聊天第一次打开）。
     * 守两件事：① 字面「雀雀」只在 Brand.kt；② 引用 Brand.nickname 的文件在下面这张名单里 —— 新加一处先对照 287 的「不用的地方」，
     * 再把文件加进来（错误卡、确认弹窗、保险箱、远程、吐司、筛选后的空结果、英文界面都不用）。
     */
    @Test fun nicknameOnlyInApprovedPlaces() {
        val approved = setOf(
            "TaskViews.kt",      // 任务列表第一次用的空状态（287）
            "TrashGone.kt",      // 深链落到已删掉的提醒 / 灵感（290 §五 A）
            "MeScreens.kt",      // 关于页（290 §五 B）
            "ChatThreadView.kt", // 聊天第一次打开（290 §五 C）
        )
        val src = file("src/main/java").walk().filter { it.isFile && it.extension == "kt" }.toList()
        val literal = src.filter { it.name != "Brand.kt" && Brand.nickname in it.readText() }.map { it.name }
        assertTrue("「${Brand.nickname}」写死了，改读 Brand.nickname：$literal", literal.isEmpty())
        val used = src.filter { "Brand.nickname" in it.readText() }.map { it.name }.toSet()
        assertTrue("这些文件用了昵称但不在 287 认可的名单里：${used - approved}", (used - approved).isEmpty())
        assertTrue("名单里的位置没在用昵称（删了就把名单也删掉）：${approved - used}", (approved - used).isEmpty())
    }

    /** 新存相册使用英文品牌名，无需为旧目录保留例外。 */
    @Test fun noCodenameInKotlinLiterals() {
        // 占有量词（++ / *+）：普通的 (a|b)* 每个字符递归一层，长字面量会把测试线程的栈撑爆（产品名改「长尾雀」那次就炸过）。
        val literal = Regex("\"(?:[^\"\\\\]++|\\\\.)*+\"")
        val hits = file("src/main/java").walk().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                val code = if (line.trimStart().startsWith("*")) "" else line.substringBefore("//")
                literal.findAll(code).firstOrNull { codename.containsMatchIn(it.value) }?.let { "${f.name}:${i + 1} ${it.value}" }
            }
        }.toList()
        assertTrue("界面文案里写死了代号，改用 Brand.productName：$hits", hits.isEmpty())
    }
}
