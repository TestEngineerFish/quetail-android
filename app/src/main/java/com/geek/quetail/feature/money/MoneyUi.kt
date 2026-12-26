// 记账几屏共用的视觉小件：卡片外观、行分隔线、卡内无数据、要登录、分类色。
//
// 首屏三态（骨架 / 错误卡 / 离线条）从前也在这里，已收进 designsystem/QuetailStates.kt（同 iOS `quetailScreenPhase`）。
// `QuetailCardNoData` 在 iOS 也是设计系统件，Android 这份只有记账在用，先留在这里。
package com.geek.quetail.feature.money

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.Brand
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailErrorCard
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTone
import com.geek.quetail.designsystem.QuetailType

/** 记账卡：card 底 + borderSoft 描边 + 圆角 18（iOS MoneyViews.swift:1289 MoneyCardMod，描边比通用卡浅一档）。 */
@Composable
fun Modifier.moneyCard(): Modifier {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusCard)
    // 深色白面不描边（设计侧 344 四.4）
    return this.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, if (c.isDark) androidx.compose.ui.graphics.Color.Transparent else c.borderSoft, shape)
}

/** 卡内行间线。iOS 那条往左右各探出卡内衬（padding -pad）；Compose 里由调用方把线画在内衬外层，这里只画线。 */
@Composable
fun MoneyRowSeparator(modifier: Modifier = Modifier, tint: Color = QuetailTheme.colors.borderSoft) {
    Box(modifier.fillMaxWidth().height(QuetailDimens.hairline).background(tint))
}

/** 卡内无数据（iOS QuetailStates.swift:632 QuetailCardNoData）：48 图标块 + 14/560 muted，上下 26。
 *  字号 2026-12-05 起走 [QuetailType.emptyTitle]（同值入库，#5）；行距 9 = sp3、图标块 48 = iconBlockXL。
 *  上下 26 与图标块圆角 14 是 iOS 稿值但 QuetailDimens 没有对应档（sp8=28 差 2、radiusInput=12 / radiusCard=18 都不对），
 *  不靠档以免变视觉，留待设计侧给档再收。 */
@Composable
fun MoneyCardNoData(icon: String, title: String) {
    val c = QuetailTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(vertical = 26.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3),
    ) {
        Box(Modifier.size(QuetailDimens.iconBlockXL).clip(RoundedCornerShape(14.dp)).background(c.track), contentAlignment = Alignment.Center) {
            QuetailIcon(icon, c.muted, size = 22.dp)
        }
        Text(title, color = c.muted, style = QuetailType.emptyTitle, textAlign = TextAlign.Center)
    }
}

/**
 * 「这个功能要登录」—— 经营账本始终在线，未登录时画它（iOS Features/Auth/NeedLoginView.swift）。
 * 生活账本是本机账本，不走这里。
 */
@Composable
fun MoneyNeedLogin() {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp)) {
        QuetailErrorCard(
            title = uiStr(R.string.mui_login, Brand.displayName),
            body = uiStr(R.string.mui_login_hint),
            tone = QuetailTone.Warning,
            actions = listOf(uiStr(R.string.mui_go_login) to { AppGraph.auth.goToLogin() }),
        )
    }
}

/** 色槽 → 彩色（浅 / 深各一套，与 PC --c1…--c10 一致）。0 与一切非法值 → 中性灰。iOS: MoneySync.swift:197 */
@Composable
fun moneySlotColor(slot: Int): Color {
    val (l, d) = MoneyCatArt.slotHex(slot)
    return Color(0xFF000000 or (if (QuetailTheme.colors.isDark) d else l))
}

/** 分类色块底色：同色 tint，浅色 13% / 深色 22%（深色底上同样的透明度显得更闷）。 */
@Composable
fun moneySlotTint(slot: Int): Color {
    val dark = QuetailTheme.colors.isDark
    val (l, d) = MoneyCatArt.slotHex(slot)
    return Color(0xFF000000 or (if (dark) d else l)).copy(alpha = if (dark) 0.22f else 0.13f)
}

/** 分类色块：同色 tint 底 + 色槽色描边图标（批次 003）。 */
@Composable
fun MoneyCatBlock(slot: Int, icon: String, block: Dp = 30.dp, iconSize: Dp = 15.dp, corner: Dp = 9.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(block).clip(RoundedCornerShape(corner)).background(moneySlotTint(slot)), contentAlignment = Alignment.Center) {
        QuetailIcon(icon, moneySlotColor(slot), size = iconSize)
    }
}

/** 小胶囊开关钮（「以表格查看」「近 6 月」）：胶囊 28、热区补到 44。 */
@Composable
fun MoneyPill(label: String, on: Boolean = false, onClick: () -> Unit) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(50)
    Box(Modifier.height(QuetailDimens.tapMin).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            label,
            color = if (on) c.orangeText else c.muted,
            style = TextStyle(fontSize = 12.sp, fontWeight = QuetailType.weight560),
            modifier = Modifier.height(28.dp).clip(shape).background(if (on) c.orangeSoft else c.bg)
                .border(if (on) 1.5.dp else QuetailDimens.borderW, if (on) c.orange else c.border, shape).padding(horizontal = 11.dp, vertical = 6.dp),
        )
    }
}

/** 收集一个 StateFlow 的小糖：页面里 `val x by MoneyStore.entries.watch()`。 */
@Composable
fun <T> kotlinx.coroutines.flow.StateFlow<T>.watch(): androidx.compose.runtime.State<T> = collectAsState()

/**
 * 订阅分类表并**读一次**，返回当下的分类。MoneyStore.catName / catSlot / catArt 读的是 cats.value 快照：
 * 只靠父页面订阅不够 —— 子组合函数参数没变就会被跳过，分类晚到 / 本机账本同步改了名时那一行还画旧的。
 * 要在**真正画这几个值的那个组合函数里**调一次。⚠️ 必须有返回值：返回 Unit 的组合函数自成重组域，读记在它自己身上。
 */
@Composable
fun watchMoneyCats(): List<MoneyCatDTO> = MoneyStore.cats.watch().value

/** 页面间距常量（iOS sp4 = 12）。 */
val MoneyGap: Dp = QuetailDimens.sp4
