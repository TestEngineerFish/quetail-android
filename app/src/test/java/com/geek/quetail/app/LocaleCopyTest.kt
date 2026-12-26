package com.geek.quetail.app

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
        "src/main/java/com/geek/quetail/feature/reminder/ReminderScreens.kt",
        "src/main/java/com/geek/quetail/feature/reminder/ReminderAtts.kt",
        "src/main/java/com/geek/quetail/feature/reminder/ReminderDisplay.kt",
        "src/main/java/com/geek/quetail/feature/account/AccountScreens.kt",
        "src/main/java/com/geek/quetail/feature/me/MeScreens.kt",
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
        "src/main/java/com/geek/quetail/feature/reminder/ReminderScreens.kt" to wireKeys,
        "src/main/java/com/geek/quetail/feature/reminder/ReminderDisplay.kt" to wireKeys + zhDatePatterns,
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
        val reminder = file("src/main/java/com/geek/quetail/feature/reminder/ReminderScreens.kt").readText()
        val atts = file("src/main/java/com/geek/quetail/feature/reminder/ReminderAtts.kt").readText()
        assertTrue("同步失败卡标题仍写死", !reminder.contains("\"同步不上提醒\""))
        assertTrue("提醒详情标题仍写死", !reminder.contains("\"提醒详情\""))
        assertTrue("详情页编辑按钮仍写死", !reminder.contains("QuetailTopBarText(\"编辑\""))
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

    /** 保险箱记录的删除要说去向和保留时间，复制要明确清的是剪贴板（#37）。 */
    @Test fun vaultDeleteAndClipboardMessages() {
        val body = value("values", "vaulth_delete_body").orEmpty()
        assertTrue(body.startsWith("删除后会移入回收站，保留 30 天。"))
        assertTrue("附件" in body && "图片" in body && "已同步的设备" in body)
        val keys = listOf("vaulth_pwd_copied", "vaulth_user_copied", "vault_sk_copied", "vault_copied_clear", "vtree_copied")
        for (key in keys) {
            assertTrue(key, value("values", key).orEmpty().endsWith("60 秒后清空剪贴板"))
            assertTrue(key, value("values-en", key).orEmpty().contains("clipboard clears in 60 seconds"))
        }
    }

    // MARK: - 全仓棘轮（#26 续）：扫描所有 Kotlin 源码里的中文字符串字面量，按文件钉住当前计数。
    // 计数只许减不许加：迁移掉一处就少一处，新写硬编码或把已迁移的改回去都会当场红。
    // 计数里**包含**三类本就不用翻的：落库 wire 值 / 协议解析串、演示种子内容、`if (UiLang.english)` 双语分支的中文侧——
    // 棘轮不分辨它们，因为分辨不是它的职责；它管的是「总数不再涨」。逐文件的语义分类见 PR 说明。

    /** 2026-12-12 续做收尾时的逐文件基线：未豁免中文字面量（去重后）的个数。 */
    private val repoBaseline = mapOf(
        "com/geek/quetail/feature/money/MoneySeedNames.kt" to 57,
        "com/geek/quetail/feature/vault/VaultSeedNames.kt" to 19,
        "com/geek/quetail/app/Brand.kt" to 2,
        "com/geek/quetail/designsystem/QuetailPickers.kt" to 12,
        "com/geek/quetail/feature/account/CreditsRules.kt" to 3,
        "com/geek/quetail/feature/account/ShopViews.kt" to 3,
        "com/geek/quetail/feature/account/StorageRules.kt" to 1,
        "com/geek/quetail/feature/autofill/QuetailAutofillService.kt" to 6,
        "com/geek/quetail/feature/bot/BotStore.kt" to 12,
        "com/geek/quetail/feature/chat/ChatStore.kt" to 21,
        "com/geek/quetail/feature/chat/ChatThreadView.kt" to 2,
        "com/geek/quetail/feature/chat/ChatTimeRules.kt" to 2,
        "com/geek/quetail/feature/chat/QuestionAnswerRules.kt" to 4,
        "com/geek/quetail/feature/convert/ConvertRules.kt" to 1,
        "com/geek/quetail/feature/engine/EngineRules.kt" to 1,
        "com/geek/quetail/feature/engine/EngineStore.kt" to 10,
        "com/geek/quetail/feature/money/MoneyExportKit.kt" to 10,
        "com/geek/quetail/feature/money/MoneyFormat.kt" to 4,
        "com/geek/quetail/feature/money/MoneyListView.kt" to 1,
        "com/geek/quetail/feature/money/MoneyLocalRules.kt" to 65,
        "com/geek/quetail/feature/money/MoneyModels.kt" to 7,
        "com/geek/quetail/feature/money/MoneyRecurViews.kt" to 2,
        "com/geek/quetail/feature/phrases/PhraseVars.kt" to 7,
        "com/geek/quetail/feature/reminder/ReminderAdvance.kt" to 14,
        "com/geek/quetail/feature/reminder/ReminderDisplay.kt" to 27,
        "com/geek/quetail/feature/reminder/ReminderModel.kt" to 35,
        "com/geek/quetail/feature/reminder/ReminderNotifier.kt" to 1,
        "com/geek/quetail/feature/reminder/ReminderScreens.kt" to 15,
        "com/geek/quetail/feature/reminder/ReminderStore.kt" to 2,
        "com/geek/quetail/feature/reminder/ReminderSync.kt" to 15,
        "com/geek/quetail/feature/task/TaskDetailRules.kt" to 5,
        "com/geek/quetail/feature/task/TaskSuspendRules.kt" to 37,
        "com/geek/quetail/feature/task/TaskTime.kt" to 4,
        "com/geek/quetail/feature/task/TaskWatchdogRules.kt" to 1,
        "com/geek/quetail/feature/vault/VaultModels.kt" to 5,
        "com/geek/quetail/feature/vault/VaultStore.kt" to 1,
        "com/geek/quetail/feature/vault/VaultTextRules.kt" to 1,
        "com/geek/quetail/feature/vault/VaultTreeAutofill.kt" to 1,
        "com/geek/quetail/feature/vault/VaultTreeMigrate.kt" to 10,
        "com/geek/quetail/feature/widget/ReminderWidget.kt" to 1,
        "com/geek/quetail/feature/widget/WidgetTheme.kt" to 1,
        "com/geek/quetail/net/AuthModels.kt" to 1,
        "com/geek/quetail/net/QuetailImages.kt" to 1,
        "com/geek/quetail/net/Uploads.kt" to 21,
    )

    /** 复用上面的逐字符扫描器（正则会在大文件上回溯爆栈，实测 StackOverflowError）：含 CJK 的字面量去重计数。 */
    private fun countCjkLiterals(f: File): Int =
        literals(f).map { it.text }.filter { cjk.containsMatchIn(it) }.toSet().size

    /** 全仓每个 Kotlin 文件的中文字面量数不许超过基线；基线外的文件（新文件或原来零命中）必须保持零。 */
    @Test fun repoChineseLiteralsDoNotIncrease() {
        val root = file("src/main/java/com/geek/quetail")
        val offenders = mutableListOf<String>()
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
            val key = "com/geek/quetail/" + rel
            val n = countCjkLiterals(f)
            val base = repoBaseline[key] ?: 0
            if (n > base) offenders += "$key 基线 $base 现在 $n"
        }
        // 反向：基线里有的文件不许整文件消失（文件被删要连基线一起删，否则棘轮钻空子）。
        val missing = repoBaseline.keys.filter { key ->
            !File(root, key.removePrefix("com/geek/quetail/")).exists()
        }
        assertTrue(
            "中文字面量计数上涨（迁移是只减不增的）：\n" + offenders.joinToString("\n") +
                if (missing.isNotEmpty()) "\n基线文件消失（删文件要同步删基线）：\n" + missing.joinToString("\n") else "",
            offenders.isEmpty() && missing.isEmpty(),
        )
    }


    // MARK: - 逐条内容白名单（#26 续做返工）：计数棘轮挡不住「总数不变但文案偷换」，
    // 也分不清哪些字面量是刻意保留的。locale-copy-baseline.tsv 逐条登记当前全仓每一条中文字面量原文
    // （含 wire 值、双语分支中文侧、种子内容——它们合法存在，但必须是被点名登记的那几条）。
    // 规则：扫描出的字面量只要是基线里没有的**新条目**就红——新增硬编码红、把已有文案改几个字也红（旧条消失不算、新条出现即红）、
    // 从常量或规则函数返回值写中文同样红，因为扫描不看它流向哪，只看字面量本身。
    // 迁移掉一条时基线条目自然沉寂，不需要同步删；真正再写回同样的串不报错（它与登记过的豁免一致），这是刻意放行。

    /**
     * 豁免类别（2026-12-12 第三轮验收后登记）：每一条豁免都必须声明它为什么不显示或不该翻。
     * wire=落库/协议值（显示走翻译函数）；dual=双语分支的中文侧（机制本身按 UiLang.english 切换）；
     * seed=落库种子数据；demo=预览/演示注入内容；recognition=识别匹配串（不显示）；
     * log=日志行；protocol=跨端逐字比对占位（真实显示走本地化参数）；name=产品名机制本身。
     * 没有「ui-visible」这个类别 —— 用户可见的中文就不该出现在这份名单里。
     */
    private val exemptCategories = setOf("wire", "dual", "seed", "demo", "recognition", "log", "protocol", "name")

    /** 读 baseline TSV：每行 `文件路径<TAB>字面量原文<TAB>豁免类别`。文件必须在 src/test/resources 下，随测试类路径加载。 */
    private fun baselineRows(): Map<String, Set<String>> {
        val url = javaClass.classLoader.getResource("locale-copy-baseline.tsv")
            ?: error("locale-copy-baseline.tsv 不在测试资源里（删基线文件等于拆掉闸门）")
        val rows = mutableMapOf<String, MutableSet<String>>()
        url.readText().lines().filter { it.contains('\t') }.forEach { line ->
            val parts = line.split('\t')
            val file = parts[0]
            val lit = parts.getOrElse(1) { "" }
            rows.getOrPut(file) { mutableSetOf() }.add(lit)
        }
        return rows
    }

    /** 白名单每一行都必须带合法豁免类别 —— 防止有人把用户可见文案无类别混进豁免。 */
    @Test fun whitelistEntriesDeclareExemptCategory() {
        val url = javaClass.classLoader.getResource("locale-copy-baseline.tsv")!!
        val bad = mutableListOf<String>()
        url.readText().lines().filter { it.contains('\t') }.forEach { line ->
            val parts = line.split('\t')
            val cat = parts.getOrElse(2) { "" }
            if (cat !in exemptCategories) bad += "${parts[0]}: ${parts.getOrElse(1) {""}.take(50)} 类别缺失或非法 '$cat'"
        }
        assertTrue("白名单条目必须登记豁免类别（wire/dual/seed/demo/recognition/log/protocol/name）：\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /** 全仓扫描出的中文字面量必须全部落在逐条白名单里；任何一条未登记的新字面量（无论来自界面、常量还是规则函数）都红。 */
    @Test fun repoChineseLiteralsAreWhitelistedPerEntry() {
        val root = file("src/main/java/com/geek/quetail")
        val baseline = baselineRows()
        val offenders = mutableListOf<String>()
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val rel = "com/geek/quetail/" + f.relativeTo(root).path.replace(File.separatorChar, '/')
            val allowed = baseline[rel].orEmpty()
            literals(f).map { it.text }.filter { cjk.containsMatchIn(it) }.toSet().forEach { lit ->
                val flat = lit.replace("\t", " ").replace("\n", " ")
                if (flat !in allowed) offenders += "$rel 未登记: ${flat.take(80)}"
            }
        }
        assertTrue(
            "出现未登记的中文字面量（新写界面文案要走 stringResource/uiStr，wire 值要登记进 locale-copy-baseline.tsv）：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /** 基线条目总数只减不增：防止有人往 TSV 里大批量灌水把闸门放空。 */
    @Test fun whitelistBaselineDoesNotGrow() {
        val total = baselineRows().values.sumOf { it.size }
        // 436 = 360（第三轮封板）+ 76（第四至七轮种子显示翻译层的判定对照表：MoneySeedNames 57 / VaultSeedNames 19。
        // 这 68 条不是界面文案而是「存储值是否还是种子原文」的比对键 —— 没有它们翻译层无法工作；
        // 它们与种子源的一致性由 SeedNamesTest 逐字钉住，种子源一改这里必须同步，否则那边先红）。
        // 旧版记账导出文件前缀已退役，再扣除这一条。
        assertTrue("白名单条目数 435 只许减不许增，现在 $total", total <= 435)
    }

    // MARK: - 英文资源完整性：界面走了资源但英文缺失，Android 会静默回落中文——这正是 #26 的复发形态。
    // 扫全仓 R.string.xxx / stringResource(R.string.xxx) / uiStr(R.string.xxx) 引用，逐键核对 values-en 有非空值。


    /** 去掉 // 与块注释（字符串字面量内容原样保留——里面写 R.string.x 的没有，真有也比误报好）。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < src.length) {
            if (src.startsWith("//", i)) {
                val j = src.indexOf('\n', i)
                i = if (j < 0) src.length else j
                continue
            }
            if (src.startsWith("/*", i)) {
                val j = src.indexOf("*/", i + 2)
                val end = if (j < 0) src.length else j + 2
                out.append("\n".repeat(src.substring(i, end).count { it == '\n' }))
                i = end
                continue
            }
            if (src[i] == '"') {
                // 字符串字面量整段跳过（文案里不会引用资源键，跳过防误报）。
                var j = i + 1
                var esc = false
                while (j < src.length) {
                    val ch = src[j]
                    if (esc) esc = false
                    else if (ch == '\\') esc = true
                    else if (ch == '"' || ch == '\n') break
                    j++
                }
                i = j + 1
                continue
            }
            out.append(src[i])
            i++
        }
        return out.toString()
    }

    /** 收集 values-en 全部键名（含 plurals 按 item 不管，plurals 引用走 R.plurals 不在此列）。 */
    private fun englishKeys(): Set<String> {
        val base = file("src/main/res/values-en")
        val keys = mutableSetOf<String>()
        base.listFiles().orEmpty().filter { it.extension == "xml" }.forEach { xml ->
            Regex("<string name=\"([^\"]+)\"").findAll(xml.readText()).forEach { keys += it.groupValues[1] }
        }
        return keys
    }

    /** values-en 全部键（含 plurals 定义名，不管 item）。 */
    private fun englishPluralsKeys(): Set<String> {
        val base = file("src/main/res/values-en")
        val keys = mutableSetOf<String>()
        base.listFiles().orEmpty().filter { it.extension == "xml" }.forEach { xml ->
            Regex("<plurals name=\"([^\"]+)\"").findAll(xml.readText()).forEach { keys += it.groupValues[1] }
        }
        return keys
    }

    /** 全仓引用的 R.string 键必须在 values-en 里有值；缺一个就会在英文机上落回中文。 */
    @Test fun referencedStringKeysHaveEnglishValues() {
        val root = file("src/main/java/com/geek/quetail")
        val en = englishKeys()
        val missing = mutableListOf<String>()
        val refRe = Regex("R\\.string\\.([A-Za-z0-9_]+)")
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            // 剥掉注释再扫：判据文件的注释里常写「"x.y" ↔ R.string.x_y」这样的键名说明，不是真实引用。
            val stripped = stripComments(f.readText())
            val hits = refRe.findAll(stripped).map { it.groupValues[1] }.toSet()
            hits.filter { it !in en }.forEach { key ->
                missing += "${f.name}: R.string.$key 在 values-en 缺值"
            }
        }
        assertTrue("有资源键缺英文翻译（英文机上会落回中文）：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    /**
     * 产品名直传闸（#26 第三轮实锤）：`uiStr(R.string.x, Brand.productName)` 把**中文**产品名灌进英文文案的占位，
     * 英语界面就会出现半英半中的句子 —— 字面量扫描盖不住它，因为中文是从常量流进界面的。
     * 界面场合一律用 Brand.displayName（按 UiLang 取）或 R.string.brand_name；productName 只许出现在写死中文的 wire/夹具语境。
     */
    @Test fun productNameIsNotPassedStraightIntoCopyResources() {
        val root = file("src/main/java/com/geek/quetail")
        val offenders = mutableListOf<String>()
        // uiStr/str/stringResource 调用的参数段里出现 Brand.productName（displayName/productNameEn 不算）。
        val callRe = Regex("(?:uiStr|str|stringResource)\\(([\\s\\S]{0,300}?)\\)")
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val stripped = stripComments(f.readText())
            callRe.findAll(stripped).forEach { m ->
                if (Regex("Brand\\.productName(?![En])").containsMatchIn(m.groupValues[1])) {
                    offenders += "${f.name}: ${m.value.take(90)}"
                }
            }
        }
        assertTrue(
            "中文产品名直传文案资源（英语界面会嵌「长尾雀」；改用 Brand.displayName）：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /**
     * xml / manifest 里的 `@string/x` 引用同样在英文机上回落中文 —— 小组件名、桌面快捷方式、通知渠道名都走这条路，
     * Kotlin 扫描盖不住它们（验收第三轮实锤：widget_task_name 等 6 个键就是这么漏的）。
     */
    @Test fun xmlReferencedStringKeysHaveEnglishValues() {
        val en = englishKeys() + englishPluralsKeys()
        val missing = mutableListOf<String>()
        val refRe = Regex("@string/([A-Za-z0-9_]+)")
        val resRoot = file("src/main/res")
        val manifest = file("src/main/AndroidManifest.xml")
        val xmlFiles = resRoot.walkTopDown().filter { it.extension == "xml" }.toList() + manifest
        xmlFiles.forEach { f ->
            refRe.findAll(f.readText()).map { it.groupValues[1] }.toSet().forEach { key ->
                if (key !in en) missing += "${f.name}: @string/$key 在 values-en 缺值"
            }
        }
        assertTrue("xml/manifest 引用的资源键缺英文翻译：\n" + missing.joinToString("\n"), missing.isEmpty())
    }


}
