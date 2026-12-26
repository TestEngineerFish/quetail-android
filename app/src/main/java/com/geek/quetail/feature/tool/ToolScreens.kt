// 工具页（Tab 3 根页）—— 照 iOS Features/Tool/ToolHomeView.swift。
// 双列卡片；写作助手补一行带说明的入口，避免把原来的双列挤成三列；
// 卡底压一行真实状态（ToolCardRules）；红角标只给要人处理的数（与底栏工具 Tab 同一判据）。
package com.geek.quetail.feature.tool

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailCountBadge
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.feature.inspiration.InspirationStore
import com.geek.quetail.feature.money.MoneyFmt
import com.geek.quetail.feature.money.MoneyStore
import com.geek.quetail.feature.phrases.PhraseStore
import com.geek.quetail.feature.task.TasksStore
import com.geek.quetail.feature.vault.VaultStore
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.needsLogin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private data class ToolCard(
    val id: String,
    val label: String,
    val sub: String,
    val icon: String,
    val attn: Int = 0,
    val needsLogin: Boolean = false,
    val route: Route,
)

@Composable
fun ToolHomeScreen() {
    val router = AppGraph.router
    val locked by AppGraph.guard.locked.collectAsState()
    val mail by com.geek.quetail.feature.mail.MailStore.snapshot.collectAsState()
    val tasks by TasksStore.items.collectAsState()
    val tasksLoaded by TasksStore.loadedOnce.collectAsState()
    val tasksFirst by TasksStore.firstLoading.collectAsState()
    val insps by InspirationStore.list.collectAsState()
    val inspLoaded by InspirationStore.loadedOnce.collectAsState()
    val inspFirst by InspirationStore.firstLoading.collectAsState()
    val phrases by PhraseStore.items.collectAsState()
    // everSynced 是普通属性不是流：零条常用语的人第一次同步完 items 仍是空列表、不会触发重画。
    // 订阅 syncing 并在下面读它 —— 同步一结束这一页就重画，「—」才会换成「还没有常用语」。
    val phraseSyncing by PhraseStore.syncing.collectAsState()
    val vault by VaultStore.toolStatus.collectAsState()
    val stats by MoneyStore.stats.collectAsState()
    val loadedLedger by MoneyStore.loadedLedger.collectAsState()
    val moneyLoaded by MoneyStore.loadedOnce.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 进页静默拉一遍：卡底是真数据，不拉就只能摆假的；顺带把各页预热（点进去秒开）。
    LaunchedEffect(Unit) {
        MoneyStore.loadIfNeeded()
        InspirationStore.load()
        if (!locked) launch { TasksStore.loadTasks() }
        launch { PhraseStore.sync() }
    }

    val cards = listOf(
        uiStr(R.string.tool_capture) to listOf(
            ToolCard(
                "task", uiStr(R.string.chat_status_task),
                ToolCardRules.taskSub(
                    ToolCardRules.load(tasksLoaded, tasksFirst), tasks.size, TasksStore.runningCount(tasks),
                    TasksStore.failedCount(tasks), TasksStore.resumableCount(tasks), TasksStore.LIST_LIMIT,
                ),
                QuetailIconPaths.task, attn = TasksStore.attentionCount(tasks), needsLogin = Route.TaskList.needsLogin, route = Route.TaskList,
            ),
            ToolCard(
                "insp", uiStr(R.string.duty_sec_inspirations),
                ToolCardRules.inspSub(ToolCardRules.load(inspLoaded, inspFirst), insps.size, InspirationStore.openCount(insps)),
                QuetailIconPaths.bulb, needsLogin = Route.InspList.needsLogin, route = Route.InspList,
            ),
        ),
        uiStr(R.string.tool_money_sec) to listOf(
            ToolCard(
                "money", uiStr(R.string.duty_sec_money),
                ToolCardRules.moneySub(
                    loadedLedger?.displayName,
                    stats?.takeIf { moneyLoaded }?.let { MoneyFmt.ymLabel(it.ym) },
                    stats?.takeIf { moneyLoaded }?.let { MoneyFmt.yuan(it.expense) },
                ),
                QuetailIconPaths.wallet, needsLogin = Route.MoneyHome.needsLogin, route = Route.MoneyHome,
            ),
            ToolCard("vault", uiStr(R.string.s_0b34d73b), ToolCardRules.vaultSub(vault.unlocked, vault.count, vault.exists), QuetailIconPaths.lockKeyhole, route = Route.VaultHome),
        ),
        uiStr(R.string.tool_input) to listOf(
            ToolCard("phrase", uiStr(R.string.s_a45eeaf5), ToolCardRules.phraseSub(phrases.size, phraseSyncing.let { PhraseStore.everSynced }), QuetailIconPaths.messageText, route = Route.MePhrases),
            // iOS 是「小组件与轻点背面」；Android 没有轻点背面的系统 API，改讲桌面快捷方式。
            // 页名与副标题按设计侧第 199 封答复第 11 条（答复写「我」页入口，Android 的入口实际在工具页这张卡）。
            ToolCard("widgets", uiStr(R.string.tool_widgets), uiStr(R.string.tool_widgets_sub), QuetailIconPaths.layoutGrid, route = Route.ToolWidgets),
        ),
    )

    QuetailScreen(
        title = uiStr(R.string.s_a72ef18d),
        refreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                // 四份并发拉：彼此不依赖，串行时最坏每份都等到超时（iOS 台账 refresh-serial-awaits）
                coroutineScope {
                    launch { MoneyStore.reload(silent = true) }
                    if (!locked) launch { TasksStore.loadTasks() }
                    launch { InspirationStore.refresh() }
                    launch { PhraseStore.sync() }
                }
                refreshing = false
            }
        },
        spacing = 18.dp,
    ) {
        item { Text(uiStr(R.string.s_eb598ad9), color = QuetailTheme.colors.muted, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(start = 4.dp)) }
        item(key = "writing") {
            com.geek.quetail.designsystem.QuetailGroupCard(Modifier.alpha(if (locked) 0.45f else 1f)) {
                com.geek.quetail.designsystem.QuetailListRow(
                    title = uiStr(R.string.writing_title), sub = uiStr(R.string.writing_sub),
                    leading = { QuetailIcon(QuetailIconPaths.file, QuetailTheme.colors.muted) },
                    chevron = true, onClick = { router.go(Route.Writing) },
                )
            }
        }
        item(key = "mail") {
            com.geek.quetail.designsystem.QuetailGroupCard {
                com.geek.quetail.designsystem.QuetailListRow(
                    title = uiStr(R.string.mail_title), sub = uiStr(R.string.mail_sub),
                    leading = { QuetailIcon(QuetailIconPaths.send, QuetailTheme.colors.muted) },
                    trailing = { com.geek.quetail.feature.mail.MailCount(mail?.unread ?: 0) },
                    chevron = true, onClick = { router.go(Route.Mail) },
                )
            }
        }
        cards.forEach { (group, list) ->
            item(key = group) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(
                        group, color = QuetailTheme.colors.faint,
                        style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em),
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                    // IntrinsicSize.Min：同一排两张卡取较高那张的高度，状态行才能都压在卡底（iOS 用 Spacer + minHeight 拉平）
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        list.forEach { card ->
                            CardView(card, dim = card.needsLogin && locked, modifier = Modifier.weight(1f).fillMaxHeight()) { router.go(card.route) }
                        }
                    }
                }
            }
        }
    }
}

/** 一张卡：36 图标块 + 15.5/600 名称 + 卡底状态行（12.5 muted，最多 2 行）；最小高 126、圆角 20。 */
@Composable
private fun CardView(card: ToolCard, dim: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.defaultMinSize(minHeight = 126.dp).clip(shape).background(c.card).border(1.dp, if (c.isDark) androidx.compose.ui.graphics.Color.Transparent else c.borderSoft, shape) // 深色白面不描边（344 四.4）
            .clickable(role = Role.Button, onClick = onClick)
            // 未登录的联网卡只压透明度、照样可点 —— 进去是「要登录」那一块
            .alpha(if (dim) 0.45f else 1f),
    ) {
        Column(Modifier.fillMaxHeight().padding(13.dp)) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.track), contentAlignment = Alignment.Center) {
                QuetailIcon(card.icon, c.muted, size = 19.dp, strokeWidth = 1.8f)
            }
            Spacer(Modifier.height(9.dp))
            Text(card.label, color = c.text, style = TextStyle(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(9.dp))
            Spacer(Modifier.weight(1f))
            Text(card.sub, color = c.muted, style = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp), maxLines = 2)
        }
        if (card.attn > 0) QuetailCountBadge(card.attn, Modifier.align(Alignment.TopEnd).padding(12.dp))
    }
}

@Composable
fun ToolWidgetsScreen() {
    ToolWidgetsGuide()
}
