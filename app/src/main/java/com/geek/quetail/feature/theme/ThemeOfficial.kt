// 官方主题以清单完整 ID 识别。应用只内置默认主题，海盐和石墨从商城下载。
package com.geek.quetail.feature.theme

object ThemeOfficial {
    const val DEFAULT_ID = "com.quetail.theme.default"
    const val SEA_SALT_ID = "com.quetail.theme.sea-salt"
    const val GRAPHITE_ID = "com.quetail.theme.graphite"

    /** 内置主题（外观页卡片最前面那几张）：只有「默认」。 */
    val BUILTIN_IDS = listOf(DEFAULT_ID)
}

/**
 * 官方主题的英文名与简介：包和后台只有中文 `name` / `brief`，英文界面时查这张表，没命中退回服务端给的（iOS `ThemeCopy`，批次 275 §一）。
 * 中文一律以包里的为准，这里不抄中文。
 */
object ThemeCopy {
    private val english = mapOf(
        ThemeOfficial.SEA_SALT_ID to ("Sea Salt" to "Cool blue-gray with an indigo accent. The furthest from the default warm gray."),
        ThemeOfficial.GRAPHITE_ID to ("Graphite" to "Neutral gray with no tint and a muted mauve accent. The quietest of the set."),
    )

    /** 界面上显示的名字：英文界面且表里有就用英文，否则用给的那个。 */
    fun name(id: String, served: String, english: Boolean): String =
        if (english) this.english[id]?.first ?: served else served

    /** 界面上显示的简介：规则同上。 */
    fun brief(id: String, served: String, english: Boolean): String =
        if (english) this.english[id]?.second ?: served else served
}
