// 设置类页面的分组 / 行。尺寸照抄 iOS DesignSystem/QuetailSettingsKit.swift。
package com.geek.quetail.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 一行设置。字段与 iOS QuetailSettingRow 对应：label / sub / value / mono / valueIcon / tint / chevron / toggle / action。
 * `toggle` 不为 null 时画开关，此时整行点击 = 切换（热区覆盖整行，不只是那颗开关）。
 */
/** 行首彩色方块（设计侧 342 二.1）：20×20、圆角 6，彩底 + 白色线性图标。 */
data class QuetailTile(val icon: String, val color: Color)

data class QuetailSettingRow(
    val label: String,
    val tile: QuetailTile? = null,
    val sub: String? = null,
    val subWarn: Boolean = false,
    val value: String? = null,
    val mono: Boolean = false,
    val valueIcon: String? = null,
    val valueIconSpins: Boolean = false,
    val valueTint: Color? = null,
    val tint: Color? = null,
    val icon: String? = null,
    val chevron: Boolean = false,
    val toggle: Boolean? = null,
    val onToggle: ((Boolean) -> Unit)? = null,
    val enabled: Boolean = true,
    val action: (() -> Unit)? = null,
)

@Composable
fun QuetailSettingRowView(row: QuetailSettingRow) {
    val c = QuetailTheme.colors
    val click: (() -> Unit)? = when {
        !row.enabled -> null
        row.toggle != null && row.onToggle != null -> { { row.onToggle.invoke(!row.toggle) } }
        else -> row.action
    }
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = QuetailDimens.rowMinH)
            .then(if (click != null) Modifier.clickable(onClick = click) else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.tile != null) {
            // 「我」页设置目录的行首彩色方块（342）：20×20 圆角 6 彩底 + 白色线性图标
            Box(Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(row.tile.color), contentAlignment = Alignment.Center) {
                QuetailIcon(row.tile.icon, Color.White, size = 12.dp, strokeWidth = 2f)
            }
            Spacer(Modifier.width(10.dp))
        } else if (row.icon != null) {
            QuetailIcon(row.icon, row.tint ?: c.muted, size = 18.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(row.label, color = if (row.enabled) (row.tint ?: c.text) else c.faint, style = TextStyle(fontSize = 16.sp))
            if (row.sub != null) {
                Spacer(Modifier.height(2.dp))
                Text(row.sub, color = if (row.subWarn) c.warningText else c.muted, style = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp))
            }
        }
        if (row.valueIcon != null) {
            Spacer(Modifier.width(6.dp))
            val t = row.valueTint ?: c.muted
            if (row.valueIconSpins) QuetailSpinningIcon(row.valueIcon, t, 14.dp) else QuetailIcon(row.valueIcon, t, size = 14.dp)
        }
        if (row.value != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                row.value, color = row.valueTint ?: c.muted,
                style = TextStyle(fontSize = if (row.mono) 13.5.sp else 14.5.sp, fontFamily = if (row.mono) FontFamily.Monospace else FontFamily.Default),
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 150.dp),
            )
        }
        if (row.toggle != null) {
            Spacer(Modifier.width(8.dp))
            QuetailSwitch(row.toggle, { row.onToggle?.invoke(it) }, enabled = row.enabled)
        }
        if (row.chevron) {
            Spacer(Modifier.width(6.dp))
            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 15.dp)
        }
    }
}

/**
 * 一组设置：组头（FieldLabel + 等宽计数）+ 分组卡 + 组尾（12 muted；带 tone 时 13 号 + 图标）。
 * 作为 LazyListScope 扩展，页面里写 `settingSection("账号", rows)` 一行就是一组。
 */
fun LazyListScope.settingSection(
    key: String,
    header: String?,
    rows: List<QuetailSettingRow>,
    headerCount: Int? = null,
    footer: String? = null,
    footerTone: QuetailTone? = null,
) {
    if (rows.isEmpty()) return
    item(key = "sec-$key") {
        Column {
            if (header != null) {
                QuetailSectionLabel(header, trailing = headerCount?.toString())
                Spacer(Modifier.height(6.dp))
            }
            QuetailGroupCard {
                rows.forEachIndexed { i, r ->
                    if (i > 0) QuetailRowDivider(Modifier.padding(start = 14.dp))
                    QuetailSettingRowView(r)
                }
            }
            if (footer != null) {
                Spacer(Modifier.height(6.dp))
                val c = QuetailTheme.colors
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
                    if (footerTone != null) {
                        QuetailIcon(QuetailIconPaths.alertTriangle, if (footerTone == QuetailTone.Danger) c.dangerText else c.warningText, size = 13.dp, modifier = Modifier.padding(top = 2.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        footer,
                        color = when (footerTone) { QuetailTone.Danger -> c.dangerText; QuetailTone.Warning -> c.warningText; else -> c.muted },
                        style = TextStyle(fontSize = if (footerTone != null) 13.sp else 12.sp, lineHeight = 17.sp),
                    )
                }
            }
        }
    }
}
