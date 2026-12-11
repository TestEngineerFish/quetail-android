package com.geek.umbra.app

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
            val appTags = if (android.os.Build.VERSION.SDK_INT >= 33) {
                runCatching {
                    AppGraph.context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales?.toLanguageTags()
                }.getOrNull().orEmpty()
            } else AppCompatDelegate.getApplicationLocales().toLanguageTags()
            val effective = if (appTags.isEmpty()) Locale.getDefault().toLanguageTag() else appTags
            return effective.startsWith("en")
        }
}

/**
 * 全仓统一的界面文案入口：按 App 内语言（含跟随系统）配置过的 context 取字符串。
 * 弹窗、吐司、行模型这些在 composable 之外组装的文案都用它；composable 里也可以直接用，
 * 语言切换时 Activity 重建会带动整树重画，不需要 stringResource 的细粒度订阅。
 */
fun uiStr(id: Int, vararg args: Any): String = AppGraph.context.getString(id, *args)
