// 「我」「账号」「记忆」「知识库」四个包共用的小件 —— 对应 iOS DesignSystem/QuetailSettingsKit.swift 的
// `QuetailSettingsPage`（hero / intro / footnote / ⋯ 破坏性动作）那一套。
// 选择弹层、一格输入、左滑露钮的行从前也在这里，已收进 designsystem（QuetailChoice / QuetailPrompt / QuetailRevealSwipeRow）。
package com.geek.quetail.feature.me

import com.geek.quetail.app.Brand
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailGroupCard
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailRowDivider
import com.geek.quetail.designsystem.QuetailSectionLabel
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailSpinningIcon
import com.geek.quetail.designsystem.QuetailSwitch
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.designsystem.QuetailTone

// MARK: - 整页模板里的几块（iOS QuetailSettingsPage 的 intro / footnote / hero）

/** 页首说明：note 档（12.5）muted，左右 16（iOS QuetailSettingsKit.swift:341；字号 2026-12-05 起走 QuetailType.note，#5）。 */
fun LazyListScope.introItem(text: String?) {
    if (text.isNullOrEmpty()) return
    item(key = "intro") { MeNote(text) }
}

/** 页尾说明：与页首同一档（note；原写 12 是 0.5sp 的漂移，#5 收敛）。 */
fun LazyListScope.footnoteItem(text: String?, key: String = "footnote") {
    if (text.isNullOrEmpty()) return
    item(key = key) { MeNote(text) }
}

/** 一段 muted 说明字。行距照 iOS 的 lineSpacing 0.7 换成 Compose 的 lineHeight。
 *  默认字号取 [QuetailType.note]（12.5 —— iOS 行副行同值）；要别的档由调用方显式给（组外特殊用法，不归 token 管）。 */
@Composable
fun MeNote(text: String, size: Float = QuetailType.note.fontSize.value, color: Color = QuetailTheme.colors.muted, modifier: Modifier = Modifier) {
    Text(
        text, color = color, style = TextStyle(fontSize = size.sp, lineHeight = (size * 1.6f).sp),
        modifier = modifier.padding(horizontal = QuetailDimens.sp1),
    )
}

// MARK: - 带「提醒半句」的行（iOS QuetailSettingRow.subWarn）

/**
 * 地基的 [QuetailSettingRow] 没有 iOS 的 `subWarn: String`（副行前面那半句提醒色 + 三角）。
 * 商城「我的道具」那一组要它（设计侧 236：过期那半句标提醒 + 三角，整行不上色），这里包一层。
 */
data class MeRow(val row: QuetailSettingRow, val warn: String? = null)

/** 一组：和 [com.geek.quetail.designsystem.settingSection] 同尺寸，行支持 [MeRow.warn]。 */
fun LazyListScope.meSection(
    key: String,
    header: String?,
    rows: List<MeRow>,
    headerCount: Int? = null,
    footer: String? = null,
    footerTone: QuetailTone? = null,
) {
    if (rows.isEmpty()) return
    item(key = "msec-$key") {
        Column {
            if (header != null) {
                QuetailSectionLabel(header, trailing = headerCount?.toString())
                Spacer(Modifier.height(6.dp))
            }
            QuetailGroupCard {
                rows.forEachIndexed { i, r ->
                    if (i > 0) QuetailRowDivider(Modifier.padding(start = QuetailDimens.sp5))
                    MeRowView(r)
                }
            }
            if (footer != null) {
                Spacer(Modifier.height(6.dp))
                val c = QuetailTheme.colors
                Row(Modifier.padding(horizontal = QuetailDimens.sp1), verticalAlignment = Alignment.Top) {
                    if (footerTone != null) {
                        QuetailIcon(QuetailIconPaths.alertTriangle, if (footerTone == QuetailTone.Danger) c.dangerText else c.warningText, size = 13.dp, modifier = Modifier.padding(top = 2.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        footer,
                        color = when (footerTone) { QuetailTone.Danger -> c.dangerText; QuetailTone.Warning -> c.warningText; else -> c.muted },
                        style = if (footerTone != null) QuetailType.rowSub else QuetailType.note,
                    )
                }
            }
        }
    }
}

/** 一行。版式同地基 QuetailSettingRowView（14 / 11 / 最小高 48），多一个提醒半句；label 允许多行（详情要点折行不截断）。 */
@Composable
fun MeRowView(m: MeRow) {
    val row = m.row
    val c = QuetailTheme.colors
    val click: (() -> Unit)? = when {
        !row.enabled -> null
        row.toggle != null && row.onToggle != null -> { { row.onToggle.invoke(!row.toggle) } }
        else -> row.action
    }
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = QuetailDimens.rowMinH)
            .then(if (click != null) Modifier.clickable(onClick = click) else Modifier)
            .padding(horizontal = QuetailDimens.sp5, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.label, color = if (row.enabled) (row.tint ?: c.text) else c.faint, style = QuetailType.rowTitle)
            if (m.warn != null || row.sub != null) {
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (m.warn != null) {
                        QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 12.dp, strokeWidth = 2f)
                        Spacer(Modifier.width(4.dp))
                        Text(if (row.sub == null) m.warn else "${m.warn} ·", color = c.warningText, style = QuetailType.note)
                        if (row.sub != null) Spacer(Modifier.width(4.dp))
                    }
                    if (row.sub != null) {
                        Text(row.sub, color = if (row.subWarn) c.warningText else c.muted, style = QuetailType.note)
                    }
                }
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
                style = if (row.mono) QuetailType.rowValueMono else QuetailType.rowValue,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 170.dp),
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

// MARK: - 平台小工具

/** 普通剪贴板（账号 ID、设备 ID、客户端 ID 不是敏感值 —— iOS 同样走普通剪贴板、不设过期）。 */
fun copyPlainText(text: String) {
    val cm = AppGraph.context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(Brand.productNameEn, text))
}

/**
 * 打开一个外链（续费、充值、支付页）。iOS `UIApplication.shared.open` → 这里用 Custom Tabs：
 * 支付宝收银台的 https 页在 Custom Tab 里能被系统交给支付宝 App 接管；打不开（没有浏览器）退回 ACTION_VIEW。
 * 调用方已经按 http(s) 判过（CreditsRules.topupUrl / PayRules.payUrl）。
 */
fun openWebLink(url: String) {
    val ctx = AppGraph.context
    val uri = Uri.parse(url)
    val ok = runCatching {
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
        tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(ctx, uri)
    }.isSuccess
    if (!ok) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** 页内的一块「正在读取…」占位行（iOS 设置页里那种 faint 字的单行组）。 */
@Composable
fun MePlaceholderRow(text: String) {
    val c = QuetailTheme.colors
    QuetailGroupCard {
        Box(Modifier.fillMaxWidth().heightIn(min = QuetailDimens.rowMinH).padding(horizontal = QuetailDimens.sp5, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
            Text(text, color = c.faint, style = QuetailType.rowTitle)
        }
    }
}

/** 卡里的一块，圆角 12（iOS radiusInput），card 底 + borderSoft 描边 —— 记忆编辑页的输入底。 */
fun Modifier.meInputShape(c: com.geek.quetail.designsystem.QuetailColorScheme): Modifier {
    val shape = RoundedCornerShape(QuetailDimens.radiusInput)
    return this.clip(shape).background(c.card).border(QuetailDimens.borderW, c.borderSoft, shape)
}

/**
 * 往左右各「出血」[by]：子件自己带了页边距（PresenceRecordSection 自带左右 16），放进 QuetailScreen（内容区已有 16）
 * 会缩进两层。这里把它的测量宽度放大 2×[by]、向左挪 [by]，让它的 16 正好落在页边上。
 */
fun Modifier.bleedHorizontal(by: androidx.compose.ui.unit.Dp): Modifier = this.layout { m, c ->
    val extra = by.roundToPx() * 2
    val w = if (c.hasBoundedWidth) c.maxWidth + extra else c.maxWidth
    val p = m.measure(c.copy(minWidth = w, maxWidth = w))
    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
}
