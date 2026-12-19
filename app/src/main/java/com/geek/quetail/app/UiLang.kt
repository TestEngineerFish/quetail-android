package com.geek.quetail.app

import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

/**
 * 界面当前语言的唯一判定点。
 *
 * #26 验收发现的坑：App 内语言列表为空（跟随系统）时，`AppCompatDelegate.getApplicationLocales()` 是空表，
 * 只看它会把「系统英语 + 跟随系统」判成中文界面，于是今天/明天走英文资源、其余日期仍拼「7月31日」。
 * 所以这里先读 App 内语言（Android 13+ 读系统 LocaleManager，与 AppGraph.context 同一条路径），
 * 为空时回落到系统默认 Locale —— 两条路覆盖「应用内选定语言」和「跟随系统」。
 * 非 en 开头一律按中文界面算：默认资源就是中文，与资源解析的回落方向一致。
 */
object UiLang {
    /** 界面是不是英文。手动拼日期、选单复数、拼半句这些资源盖不到的地方用它分支。 */
    val english: Boolean
        get() {
            // AppGraph 没初始化只在 JVM 单测里发生：回落默认中文，与资源默认方向一致，纯判据的输出保持确定。
            // （不能靠 SDK_INT 分支挡：单测的 android.jar 桩里它是 0，会走去 AppCompatDelegate 的空表路径再错落到宿主机 locale。）
            runCatching { AppGraph.context }.getOrNull() ?: return false
            val appTags = runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    AppGraph.context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales?.toLanguageTags().orEmpty()
                } else AppCompatDelegate.getApplicationLocales().toLanguageTags()
            }.getOrDefault("")
            if (appTags.isNotEmpty()) return appTags.startsWith("en")
            // 跟随系统：系统语言看 JVM 默认 Locale（Android 上它跟系统语言走；App 内语言不改它）。
            return runCatching { Locale.getDefault().toLanguageTag().startsWith("en") }.getOrDefault(false)
        }
}

/**
 * 全仓统一的界面文案入口：按 App 内语言（含跟随系统）配置过的 context 取字符串。
 * 弹窗、吐司、行模型这些在 composable 之外组装的文案都用它；composable 里也可以直接用，
 * 语言切换时 Activity 重建会带动整树重画，不需要 stringResource 的细粒度订阅。
 */
fun uiStr(id: Int, vararg args: Any): String {
    // JVM 单测没有 AppGraph：直接读仓里的 values/strings.xml 解出**默认中文**文案，断言照常能对。
    // 没这条回落时，纯判据文件里任何一句走资源的文案都会把单测炸成 ExceptionInInitializerError（CapCardRulesTest 实测）。
    val ctx = runCatching { AppGraph.context }.getOrNull()
    if (ctx != null) return ctx.getString(id, *args)
    return UiLangJvmStrings.get(id, *args)
}

/**
 * 只在 JVM 单测里用到的资源回落：解析 values/strings.xml（默认中文），用 R 类反射把 int id 反查回键名。
 * 格式化只覆盖仓里用到的 `%1$s` / `%2$d` 位置参数与 `%s` / `%d` 顺序参数；`%%` 先占位后还原。
 * 读不到文件或键时回退成 "#key#"，让测试明明白白地红，而不是悄悄通过。
 */
object UiLangJvmStrings {
    /** 键名 → 文本（懒加载一次）。找不到文件时是空表，get 会走 "#key#" 明示失败。 */
    private val table: Map<String, String> by lazy { load() }

    /** 反射 R.string 建一次 id → 键名的反查表（R 的字段是编译期常量，JVM 单测里同一份）。 */
    private val idToName: Map<Int, String> by lazy {
        runCatching {
            Class.forName("com.geek.quetail.R\$string").declaredFields
                .filter { it.type == Int::class.javaPrimitiveType }
                .associate { (it.getInt(null)) to it.name }
        }.getOrDefault(emptyMap())
    }

    /** 从单测工作目录找 strings.xml（Gradle 单测的工作目录是 app/，两级布局都试）。
     *  strings_ios.xml 也读（iOS hash 键如 s_90138491 只在那里）：先 ios 后 strings，
     *  strings 的手写语义键优先——ios 与 strings 键名本不重叠，顺序只是保险（#26 第七轮）。 */
    private fun load(): Map<String, String> {
        val names = listOf(
            "src/main/res/values/strings_ios.xml",
            "app/src/main/res/values/strings_ios.xml",
            "../app/src/main/res/values/strings_ios.xml",
            "src/main/res/values/strings.xml",
            "app/src/main/res/values/strings.xml",
            "../app/src/main/res/values/strings.xml",
        )
        val out = LinkedHashMap<String, String>()
        var anyFile = false
        for (n in names) {
            val f = java.io.File(n)
            if (!f.isFile) continue
            anyFile = true
            val xml = f.readText()
            val re = Regex("<string name=\"([^\"]+)\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            for (m in re.findAll(xml)) {
                // 还原 XML 实体与 Android 转义：只覆盖仓里出现的几种，别装成一个完整 XML 解析器。
                var v = m.groupValues[2]
                // \uXXXX 是 Android 资源自己的 Unicode 转义（尾空格这类只能靠它写），JVM 里也要还原。
                v = Regex("\\\\u([0-9a-fA-F]{4})").replace(v) { mm -> mm.groupValues[1].toInt(16).toChar().toString() }
                v = v.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n")
                v = v.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                out[m.groupValues[1]] = v
            }
        }
        // 一个文件都没找到时给空表，get 走 "#键名#" 明示失败。
        return if (anyFile) out else emptyMap()
    }

    /** 位置/顺序参数的简易 printf：够覆盖仓里 `%1$s`、`%2$d`、`%s`、`%d`、`%%` 的全部用法。 */
    private fun format(tpl: String, args: Array<out Any>): String {
        var t = tpl.replace("%%", "\u0000")
        t = Regex("%(\\d+)\\$[sd]").replace(t) { m ->
            val i = m.groupValues[1].toInt() - 1
            if (i in args.indices) args[i].toString() else m.value
        }
        var idx = 0
        t = Regex("%[sd]").replace(t) { m ->
            // 仓里从不混排位置与顺序两类参数，顺序取下一个即可。
            val v = if (idx < args.size) args[idx].toString() else m.value
            idx += 1
            v
        }
        return t.replace("\u0000", "%")
    }

    /** 取文案：键查到就格式化，查不到给 "#键名#"。 */
    fun get(id: Int, vararg args: Any): String {
        val name = idToName[id] ?: return "#id$id#"
        val tpl = table[name] ?: return "#$name#"
        return if (args.isEmpty()) tpl else format(tpl, args)
    }
}
