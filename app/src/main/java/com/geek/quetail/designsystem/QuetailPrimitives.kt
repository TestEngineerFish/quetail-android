// 通用视觉基元。尺寸逐个照抄 iOS DesignSystem/QuetailPrimitives.swift、QuetailStates.swift。
// 只有被两个以上功能用到的才放这里；某个功能自己的卡片放回 feature/<功能>/。
package com.geek.quetail.designsystem

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Pill = RoundedCornerShape(percent = 50)

// MARK: - 卡片

/** 内容卡：card 底、1px border、圆角 18、内边距 13。**内容卡一律不透明、无阴影**（Quetail 基调）。 */
@Composable
fun QuetailCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(QuetailDimens.cardPad),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusCard)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(QuetailDimens.borderW, c.cardEdge, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
    ) { content() }
}

/** 分组卡：多行共用一张卡，行间 borderSoft 发丝线（由 [QuetailRowDivider] 画）。 */
@Composable
fun QuetailGroupCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusCard)
    Column(
        modifier.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, c.cardEdge, shape),
    ) { content() }
}

/**
 * 卡片类单选（设计侧 346 批次 354）：选中画 2px 橙环 + 右上角 18 的橙底白勾（勾外 2px 面色描边和卡边隔开），**卡底不着色**；
 * 原来的「橙边 + 橙软底」作废。胶囊类（面积小）不走这里，照旧 orangeSoft 底 + 橙边 + orangeText。
 * 只负责外观和点击，内容由调用方填（图标、文字、预览图）。
 */
@Composable
fun QuetailSelectableCard(
    selected: Boolean,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(QuetailDimens.radiusCard),
    role: Role? = Role.RadioButton,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val c = QuetailTheme.colors
    Box(modifier) {
        Box(
            Modifier.fillMaxWidth().clip(shape).background(c.card)
                .border(if (selected) 2.dp else QuetailDimens.borderW, if (selected) c.orange else c.cardEdge, shape)
                .clickable(role = role, onClick = onClick),
        ) { content() }
        if (selected) SelectionBadge(Modifier.align(Alignment.TopEnd))
    }
}

/** 整行单选行尾那颗勾（设计侧 346 / geek-13 11-13 定）：18 橙圆白勾，行底不着色。 */
@Composable
fun SelectionCheck(size: Dp = 18.dp, modifier: Modifier = Modifier) {
    val c = QuetailTheme.colors
    Box(modifier.size(size).clip(CircleShape).background(c.orange), contentAlignment = Alignment.Center) {
        QuetailIcon(QuetailIconPaths.check, c.onAccent, size = size * 0.6f, strokeWidth = 3f)
    }
}

/** 整行多选行尾的勾选框：选中橙底白勾，未选中只描边（同 346 行尾规则）。 */
@Composable
fun SelectionCheckbox(checked: Boolean, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier.size(size).clip(shape)
            .background(if (checked) c.orange else Color.Transparent)
            .border(1.5.dp, if (checked) c.orange else c.border, shape),
        contentAlignment = Alignment.Center,
    ) { if (checked) QuetailIcon(QuetailIconPaths.check, c.onAccent, size = size * 0.68f, strokeWidth = 3.2f) }
}

/** 卡片类单选右上角那颗勾（设计侧 346）：18 的橙圆、白勾，外面垫一圈 2px 面色，跟卡边隔开。放在卡片 Box 的 TopEnd。 */
@Composable
fun SelectionBadge(modifier: Modifier = Modifier) {
    val c = QuetailTheme.colors
    Box(modifier.padding(6.dp).size(22.dp).clip(CircleShape).background(c.card), contentAlignment = Alignment.Center) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(c.orange), contentAlignment = Alignment.Center) {
            QuetailIcon(QuetailIconPaths.check, c.onAccent, size = 11.dp, strokeWidth = 3f)
        }
    }
}

@Composable
fun QuetailRowDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(QuetailDimens.hairline).background(QuetailTheme.colors.borderSoft))
}

// MARK: - 文字

@Composable
fun QuetailPageTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = QuetailTheme.colors.text, style = QuetailType.pageTitle)

/** 分区标签：11.5/600 字距、muted。 */
@Composable
fun QuetailSectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, color = QuetailTheme.colors.muted,
            style = QuetailType.fieldLabel.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
        )
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            Text(trailing, color = QuetailTheme.colors.faint, style = QuetailType.meta.copy(fontFamily = FontFamily.Monospace))
        }
    }
}

@Composable
fun QuetailFieldLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = QuetailTheme.colors.muted, style = QuetailType.fieldLabel)

// MARK: - 列表行

/**
 * 列表行：主文 16/560 + 副文 13 muted；左右 12、上下 9；最小高 48（有副文 60）；可选 chevron。
 * 主文最多 2 行省略 —— 「点行进详情看全文」是设计规则。
 */
@Composable
fun QuetailListRow(
    title: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val c = QuetailTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (sub != null) QuetailDimens.rowMinHSub else QuetailDimens.rowMinH)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading(); Spacer(Modifier.width(QuetailDimens.sp4))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, style = QuetailType.rowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub != null) {
                Spacer(Modifier.height(2.dp))
                Text(sub, color = c.muted, style = QuetailType.rowSub, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(QuetailDimens.sp3)); trailing()
        }
        if (chevron) {
            Spacer(Modifier.width(6.dp))
            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 16.dp)
        }
    }
}

// MARK: - 按钮

enum class QuetailButtonKind { Primary, Secondary, DangerOutline, DangerSolid }

/**
 * 胶囊按钮，默认高 48。`enabled=false` 统一画成 disabled（chip 底 + faint 字），不另设 kind ——
 * iOS 那边 disabled 是一种 kind，结果出现过「看着灰、点了照样触发」的不一致，这里两件事绑在一起。
 */
@Composable
fun QuetailButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: QuetailButtonKind = QuetailButtonKind.Primary,
    enabled: Boolean = true,
    height: Dp = QuetailDimens.buttonH,
    icon: String? = null,
    external: Boolean = false,
) {
    val c = QuetailTheme.colors
    val (bg, fg, border) = when {
        !enabled -> Triple(c.chip, c.faint, null)
        kind == QuetailButtonKind.Primary -> Triple(c.orangeDeep, c.onAccent, null)
        kind == QuetailButtonKind.Secondary -> Triple(c.card, c.text, c.borderSoft)
        kind == QuetailButtonKind.DangerOutline -> Triple(c.card, c.dangerText, c.borderSoft)
        else -> Triple(c.danger, c.onDanger, null)
    }
    val style = if (kind == QuetailButtonKind.Primary) {
        QuetailType.button.copy(fontWeight = FontWeight.SemiBold)
    } else QuetailType.button.copy(fontSize = 15.5.sp)
    Row(
        modifier
            .heightIn(min = height)
            .clip(Pill)
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, Pill) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            QuetailIcon(icon, fg, size = 16.dp); Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (external) {
            Spacer(Modifier.width(5.dp)); QuetailIcon(QuetailIconPaths.externalLink, fg, size = 12.dp)
        }
    }
}

/** 底部动作条：左右 16、上 10、下 14，间距 8，bg 底，顶部 1px borderSoft。 */
@Composable
fun QuetailBottomBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val c = QuetailTheme.colors
    Column(modifier.fillMaxWidth().background(c.bg)) {
        Box(Modifier.fillMaxWidth().height(QuetailDimens.hairline).background(c.borderSoft))
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** 文字动作钮（条子 / 卡片里那颗）：12.5/600，固定高 44。iOS 只有一处定义（QuetailStripAction），这里同。 */
@Composable
fun QuetailStripAction(text: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = QuetailDimens.tapMin).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color, style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold))
    }
}

// MARK: - 分段控件

data class QuetailSegment(val label: String, val count: Int? = null)

/**
 * 分段控件：视觉高 30、热区 44；card 胶囊滑块，切换 .22s 平移。字 13.5，选中 600 / 未选 560。
 */
@Composable
fun QuetailSegmentedControl(
    segments: List<QuetailSegment>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = QuetailTheme.colors
    BoxWithConstraints(
        modifier.fillMaxWidth().heightIn(min = QuetailDimens.tapMin),
        contentAlignment = Alignment.Center,
    ) {
        val segW = maxWidth / segments.size.coerceAtLeast(1)
        val x by animateDpAsState(segW * selected, tween(QuetailMotion.slider), label = "seg")
        Box(Modifier.fillMaxWidth().height(QuetailDimens.segmentH).clip(Pill).background(c.chip)) {
            Box(
                Modifier.offset(x = x).width(segW).fillMaxHeight().padding(2.dp).clip(Pill).background(c.card),
            )
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                segments.forEachIndexed { i, s ->
                    val on = i == selected
                    Row(
                        Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab) { onSelect(i) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            s.label, color = if (on) c.text else c.muted,
                            style = TextStyle(fontSize = 13.5.sp, fontWeight = if (on) FontWeight.SemiBold else QuetailType.weight560),
                        )
                        if (s.count != null) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                s.count.toString(), color = (if (on) c.text else c.muted).copy(alpha = 0.7f),
                                style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
            }
        }
    }
}

// MARK: - 状态

/** 七种状态。状态永远「图标 + 文字」，不只靠颜色（设计规则）。 */
enum class QuetailStatus(val label: String, val icon: String) {
    Running(uiStr(R.string.ds_st_running), QuetailIconPaths.spinnerArc),
    Done(uiStr(R.string.ds_st_done), QuetailIconPaths.check),
    AwaitingReview(uiStr(R.string.ds_st_auth), QuetailIconPaths.alertTriangle),
    Failed(uiStr(R.string.ds_st_failed), QuetailIconPaths.xCircle),
    Pending(uiStr(R.string.ds_st_pending), QuetailIconPaths.clock),
    Cancelled(uiStr(R.string.ds_st_cancelled), QuetailIconPaths.stopCircle),
    Suspended(uiStr(R.string.ds_st_suspended), QuetailIconPaths.pauseCircle),
    /** 任务没做成（设计侧 320，`cannotComplete.status`）：灰底禁行圈，不用红色 —— 和「失败」分开，一眼能分。 */
    Unfinished(uiStr(R.string.ds_st_unfinished), QuetailIconPaths.ban);

    /** 文字色走 *Text 那支。 */
    @Composable fun fg(): Color = QuetailTheme.colors.let {
        when (this) {
            Running -> it.orangeText; Done -> it.success
            AwaitingReview, Suspended -> it.warningText; Failed -> it.dangerText
            Pending, Cancelled, Unfinished -> it.muted
        }
    }

    @Composable fun soft(): Color = QuetailTheme.colors.let {
        when (this) {
            Running -> it.orangeSoft; Done -> it.successSoft
            AwaitingReview, Suspended -> it.warningSoft; Failed -> it.dangerSoft
            Pending, Cancelled, Unfinished -> it.chip
        }
    }

    @Composable fun bar(): Color = QuetailTheme.colors.let {
        when (this) {
            Running -> it.orange; Done -> it.success
            AwaitingReview, Suspended -> it.warning; Failed -> it.danger
            Pending, Cancelled -> it.muted
            // 进度条停在原处换 faint（cannotComplete.status.progress）。
            Unfinished -> it.faint
        }
    }

    /**
     * 徽章上的字，走 iOS 同一组 `tasks.*` 键（iOS QuetailPrimitives.swift `QuetailStatus.label`）：英文界面才有英文（设计侧 322 §4
     * 「Couldn't be done」）。[label] 留着给拿不到 Composable 的地方（通知、长按菜单）。
     */
    @Composable fun text(): String = androidx.compose.ui.res.stringResource(
        when (this) {
            Running -> com.geek.quetail.R.string.tasks_running
            Done -> com.geek.quetail.R.string.tasks_done
            AwaitingReview -> com.geek.quetail.R.string.tasks_awaitingReview
            Failed -> com.geek.quetail.R.string.tasks_failed
            Pending -> com.geek.quetail.R.string.tasks_pending
            Cancelled -> com.geek.quetail.R.string.tasks_cancelled
            Suspended -> com.geek.quetail.R.string.tasks_suspended
            Unfinished -> com.geek.quetail.R.string.tasks_cannotComplete
        },
    )
}

@Composable
fun QuetailStatusBadge(status: QuetailStatus, modifier: Modifier = Modifier, compact: Boolean = true, onBg: Boolean = false) {
    val fg = status.fg()
    // 灰胶囊落在 --bg 上用 --track、落在 --card 上用 --chip（设计侧 322 §5，三端通用）：chip 叠在页面底色上看不出轮廓。
    val soft = status.soft().let { if (onBg && it == QuetailTheme.colors.chip) QuetailTheme.colors.track else it }
    Row(
        modifier.clip(Pill).background(soft)
            .padding(horizontal = if (compact) 8.dp else 9.dp, vertical = if (compact) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val sz = if (compact) 11.dp else 12.dp
        if (status == QuetailStatus.Running) QuetailSpinningIcon(status.icon, fg, sz) else QuetailIcon(status.icon, fg, size = sz, strokeWidth = 2.1f)
        Spacer(Modifier.width(4.dp))
        Text(status.text(), color = fg, style = TextStyle(fontSize = if (compact) 11.5.sp else 12.5.sp, fontWeight = FontWeight.SemiBold))
    }
}

/** 状态点：7px，开 = 实心，关 = 1.5 描边空心。 */
@Composable
fun QuetailStatusDot(on: Boolean, color: Color, modifier: Modifier = Modifier) {
    val m = modifier.size(QuetailDimens.statusDot).clip(CircleShape)
    Box(if (on) m.background(color) else m.border(1.5.dp, color, CircleShape))
}

@Composable
fun QuetailProgressBar(progress: Float, color: Color, modifier: Modifier = Modifier, height: Dp = QuetailDimens.progressH) {
    Box(modifier.fillMaxWidth().height(height).clip(Pill).background(QuetailTheme.colors.track)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(Pill).background(color))
    }
}

/** 标签胶囊：高 27、左右 10、字 12.5；选中 orangeSoft 底 + orange 描边 + orangeText；热区补到 44。 */
@Composable
fun QuetailTagPill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    val c = QuetailTheme.colors
    val bg by animateColorAsState(if (selected) c.orangeSoft else c.chip, tween(QuetailMotion.tint), label = "pill")
    Box(modifier.heightIn(min = QuetailDimens.tapMin).clickable(role = Role.Checkbox, onClick = onClick), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(27.dp).clip(Pill).background(bg)
                .border(if (selected) 1.5.dp else 1.dp, if (selected) c.orange else Color.Transparent, Pill).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = if (selected) c.orangeText else c.text, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560))
            if (count != null) {
                Spacer(Modifier.width(4.dp))
                Text(count.toString(), color = if (selected) c.orangeText else c.muted, style = TextStyle(fontSize = 11.5.sp, fontFamily = FontFamily.Monospace))
            }
        }
    }
}

/** 横滑筛选胶囊，间距 7。 */
@Composable
fun QuetailFilterChips(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 计数角标：badgeRed 胶囊，11.5/600 白字，最小 19×19，>99 显示 99+。 */
@Composable
fun QuetailCountBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Box(
        modifier.defaultMinSize(19.dp, 19.dp).clip(Pill).background(QuetailTheme.colors.badgeRed).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 99) "99+" else "$count", color = Color.White, style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold))
    }
}

// MARK: - 输入

/**
 * 单行输入框：高 40（可配）、圆角 10、bg 底、1px border；出错描边换 danger。
 * 用 BasicTextField 而不是 M3 TextField：M3 的浮动标签和下划线和设计稿对不上，改样式比自己画还长。
 */
@Composable
fun QuetailTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: Boolean = false,
    singleLine: Boolean = true,
    minHeight: Dp = 40.dp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    mono: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusControl)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        maxLines = maxLines,
        textStyle = TextStyle(fontSize = 15.sp, color = c.text, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default),
        cursorBrush = SolidColor(c.orange),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = minHeight).clip(shape).background(c.bg)
                    .border(1.dp, if (error) c.danger else c.border, shape).padding(horizontal = 12.dp, vertical = 9.dp),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty()) Text(placeholder, color = c.faint, style = TextStyle(fontSize = 15.sp))
                inner()
            }
        },
    )
}

/** 搜索框：高 38、chip 底、圆角 12、图标 16、字 15；清空钮 28（热区 44）。 */
@Composable
fun QuetailSearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = uiStr(R.string.ds_search)) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusInput)
    BasicTextField(
        value = value, onValueChange = onValueChange, singleLine = true,
        textStyle = TextStyle(fontSize = 15.sp, color = c.text), cursorBrush = SolidColor(c.orange),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(38.dp).clip(shape).background(c.chip).padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuetailIcon(QuetailIconPaths.search, c.muted, size = 16.dp)
                Spacer(Modifier.width(7.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, color = c.faint, style = TextStyle(fontSize = 15.sp))
                    inner()
                }
                if (value.isNotEmpty()) {
                    Box(Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button) { onValueChange("") }, contentAlignment = Alignment.Center) {
                        QuetailIcon(QuetailIconPaths.xCircle, c.faint, size = 16.dp, contentDescription = uiStr(R.string.ds_clear))
                    }
                }
            }
        },
    )
}

// MARK: - 开关

/** 开关：44×26 轨道 + 22 白圆；开 orange、关 track；热区上下补到 44。 */
@Composable
fun QuetailSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = QuetailTheme.colors
    val track by animateColorAsState(if (checked) c.orange else c.track, tween(QuetailMotion.tint), label = "sw")
    val x by animateDpAsState(if (checked) 20.dp else 2.dp, tween(QuetailMotion.swipe), label = "swx")
    Box(
        modifier.heightIn(min = QuetailDimens.tapMin)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(44.dp, 26.dp).clip(Pill).background(track.copy(alpha = if (enabled) 1f else 0.5f))) {
            Box(Modifier.offset(x = x, y = 2.dp).size(22.dp).clip(CircleShape).background(Color.White))
        }
    }
}

// MARK: - 状态页

/**
 * 空态：图标块 64 圆角 16 图标 28；标题 15/560，hint 13；按钮 44 高最大宽 200；内边距 34/60。
 * [secondary] 是第二颗钮（次要样式，排在主钮下面）—— 深链落到已删对象那一页要两颗：去回收站 / 回到列表（批次 290 §五 A）。
 */
@Composable
fun QuetailEmptyState(
    icon: String,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    secondary: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val c = QuetailTheme.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 34.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 图标方块一律 track（设计侧 344；chip 在白面 / 深色底上几乎看不出）
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(c.track), contentAlignment = Alignment.Center) {
            QuetailIcon(icon, c.muted, size = 28.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = c.text, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560))
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            QuetailButton(action, onAction, Modifier.widthIn(max = 200.dp), height = 44.dp)
        }
        if (secondary != null && onSecondary != null) {
            Spacer(Modifier.height(10.dp))
            QuetailButton(secondary, onSecondary, Modifier.widthIn(max = 200.dp), kind = QuetailButtonKind.Secondary, height = 44.dp)
        }
    }
}

/** 骨架：3 组，每组两条（宽 62/84、48/72、55/66%），高 14/11 圆角 7，track 色，**静止不呼吸**。 */
@Composable
fun QuetailSkeleton(modifier: Modifier = Modifier) {
    val c = QuetailTheme.colors
    val widths = listOf(0.62f to 0.84f, 0.48f to 0.72f, 0.55f to 0.66f)
    Column(modifier.fillMaxWidth().padding(QuetailDimens.pagePadX), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        widths.forEach { (a, b) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth(a).height(14.dp).clip(RoundedCornerShape(7.dp)).background(c.track))
                Box(Modifier.fillMaxWidth(b).height(11.dp).clip(RoundedCornerShape(7.dp)).background(c.track))
            }
        }
    }
}

enum class QuetailTone { Warning, Danger, Neutral }

/**
 * 错误卡（card 形态）：内边距 16、圆角 18、soft 底 + 1px 实色描边；标题 13.5/600、正文 13；
 * 按钮 44 高、圆角 10、card 底、15/560，两颗各占一半。错误三段式：发生了什么 / 为什么 / 能做什么。
 */
@Composable
fun QuetailErrorCard(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    tone: QuetailTone = QuetailTone.Danger,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
    raw: String? = null,
) {
    val c = QuetailTheme.colors
    val (soft, solid, ink) = when (tone) {
        QuetailTone.Danger -> Triple(c.dangerSoft, c.danger, c.dangerText)
        QuetailTone.Warning -> Triple(c.warningSoft, c.warning, c.warningText)
        QuetailTone.Neutral -> Triple(c.chip, c.border, c.text)
    }
    val shape = RoundedCornerShape(QuetailDimens.radiusCard)
    var showRaw by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().clip(shape).background(soft).border(1.dp, solid.copy(alpha = 0.6f), shape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuetailIcon(QuetailIconPaths.alertOctagon, ink, size = 15.dp)
            Spacer(Modifier.width(6.dp))
            Text(title, color = ink, style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold))
        }
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(body, color = c.text, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp))
        }
        if (raw != null) {
            QuetailStripAction(if (showRaw) uiStr(R.string.ds_raw_hide) else uiStr(R.string.ds_raw_view), c.muted, { showRaw = !showRaw })
            if (showRaw) {
                Text(
                    raw, color = c.muted,
                    style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 96.dp).clip(RoundedCornerShape(8.dp)).background(c.track).padding(8.dp),
                )
            }
        }
        if (actions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEach { (label, act) ->
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.card)
                            .clickable(role = Role.Button, onClick = act),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, color = c.text, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560)) }
                }
            }
        }
    }
}

/** 错误条（strip 形态）：alertOctagon 14 + 12.5 字，最小高 44。离线条 / 页内轻提示用。 */
@Composable
fun QuetailErrorStrip(text: String, modifier: Modifier = Modifier, tone: QuetailTone = QuetailTone.Warning, action: Pair<String, () -> Unit>? = null) {
    val c = QuetailTheme.colors
    val (soft, ink) = if (tone == QuetailTone.Danger) c.dangerSoft to c.dangerText else c.warningSoft to c.warningText
    Row(
        modifier.fillMaxWidth().heightIn(min = QuetailDimens.tapMin).background(soft).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuetailIcon(QuetailIconPaths.alertOctagon, ink, size = 14.dp)
        Spacer(Modifier.width(7.dp))
        Text(text, color = ink, style = TextStyle(fontSize = 12.5.sp), modifier = Modifier.weight(1f))
        if (action != null) QuetailStripAction(action.first, ink, action.second)
    }
}

// MARK: - Hero 卡

/** Hero 卡：48 图标块（圆角 18、chip 底、图标 23）+ 名字 17/560 + 徽标 11/600 + 副行 12；内边距 14。 */
@Composable
fun QuetailHeroCard(
    icon: String,
    name: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    badgeOn: Boolean = false,
    sub: String? = null,
    subMono: Boolean = false,
) {
    val c = QuetailTheme.colors
    QuetailCard(modifier, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuetailIconBlock(icon, block = 48.dp, icon = 23.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = c.text, style = TextStyle(fontSize = 17.sp, fontWeight = QuetailType.weight560), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (badge != null) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            badge, color = if (badgeOn) c.success else c.muted,
                            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.clip(Pill).background(if (badgeOn) c.successSoft else c.chip).padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                }
                if (sub != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(sub, color = c.muted, style = TextStyle(fontSize = 12.sp, fontFamily = if (subMono) FontFamily.Monospace else FontFamily.Default), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** 软底小胶囊（「整理中」「已过时」这类）。 */
@Composable
fun QuetailSoftChip(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Text(
        text, color = fg, style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
        modifier = modifier.clip(Pill).background(bg).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
