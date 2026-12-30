package com.geek.quetail.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailErrorCard
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailStates
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTone
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.feature.auth.AuthScreen
import com.geek.quetail.net.Gate
import com.geek.quetail.net.SessionGuardRules

/**
 * 外壳 —— 对应 iOS Navigation/AppShell.swift。
 *
 * 结构：底栏在外，每个 Tab 一条自己的返回栈（Navigation 3 的 NavDisplay 直接吃 Router 里的 SnapshotStateList）。
 * - 推入页不留底栏（iOS 用 setTabBarHidden，这里栈非空时不画底栏）；
 * - 路由拦截只在一处：[GuardedRoute]。`needsLogin && locked` 画「要登录」卡，不画页面；
 * - 登录门关着且没选单机时，整个外壳被登录屏换掉；
 * - 系统返回：先关弹层，再退栈，栈空时交给系统（退到桌面）。
 */
@Composable
fun AppShell() {
    val router = AppGraph.router
    // 三态错误卡第二颗钮「检查服务端」的出口：设计系统不认路由，由外壳注入一次（iOS AppShell `.environment(\.quetailCheckServer)`）。
    QuetailStates.checkServer = { router.jump(Route.SetConn) }
    val gate by AppGraph.auth.gate.collectAsState()
    val standalone = AppGraph.prefs.snapshot.collectAsState().value[com.geek.quetail.net.Prefs.K.standalone] ?: false
    val c = QuetailTheme.colors

    if (SessionGuardRules.showsAuthScreen(gate, standalone)) {
        AuthScreen(gate)
        Overlays()
        return
    }
    if (gate == Gate.Checking && !SessionGuardRules.showsTabsWhileChecking(AppGraph.prefs.signedOut, standalone)) {
        Box(Modifier.fillMaxSize().background(c.bg))
        return
    }

    val tab = router.tab
    val stack = router.stack(tab)
    Column(Modifier.fillMaxSize().background(c.bg)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // key(tab)：切 Tab 换一整个 NavDisplay，各 Tab 的栈互不干扰（栈本身存在 Router 里，不丢）
            key(tab) {
                val back = listOf<Route>(tab.root) + stack
                NavDisplay(
                    backStack = back,
                    onBack = { router.back() },
                    entryProvider = { r -> NavEntry(r) { GuardedRoute(r) } },
                )
            }
        }
        if (stack.isEmpty()) BottomBar(tab) { router.selectTab(it) }
    }
    com.geek.quetail.feature.remote.RemoteSessionHost()
    Overlays()
}

/** 路由拦截唯一入口。 */
@Composable
fun GuardedRoute(r: Route) {
    val locked by AppGraph.guard.locked.collectAsState()
    if (r.needsLogin && locked) NeedLoginScreen(r) else RouteScreen(r)
}

/** 「要登录」页：warning 档错误卡 +「去登录」（退出单机模式，登录屏盖上来）。 */
@Composable
fun NeedLoginScreen(r: Route) {
    val router = AppGraph.router
    val isRoot = Tab.entries.any { it.root == r }
    QuetailScreen(title = titleOf(r), onBack = if (isRoot) null else ({ router.back() })) {
        item {
            QuetailErrorCard(
                title = uiStr(R.string.shell_login_required_title),
                body = uiStr(R.string.shell_login_required_body),
                tone = QuetailTone.Warning,
            )
        }
        item { QuetailButton(uiStr(R.string.shell_login_action), { AppGraph.auth.goToLogin() }, Modifier.fillMaxWidth()) }
    }
}

private fun titleOf(r: Route): String = when (r) {
    Route.ChatContacts -> uiStr(R.string.shell_title_chat)
    Route.TaskList -> uiStr(R.string.shell_title_task)
    Route.Writing -> uiStr(R.string.writing_title)
    Route.KbList -> uiStr(R.string.shell_title_kb)
    Route.MeDuty -> uiStr(R.string.shell_title_duty)
    Route.MeMemory -> uiStr(R.string.shell_title_memory)
    Route.MeDevices -> uiStr(R.string.shell_title_devices)
    else -> ""
}

/**
 * 底栏。iOS 稿是液态玻璃胶囊（系统私有渲染），Android 没有对等物 —— 这里画不透明的 Quetail 色底栏：
 * bg 底（344）、顶部 0.5 borderSoft、选中橙色、标签 10.5。形制交 Claude Design 裁定（docs/design 交办单）。
 */
@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    val c = QuetailTheme.colors
    val badges = TabBadges.counts
    // tab 栏和窗口底同色、顶上一根 0.5 细线（设计侧 344 四.5：深色下 card 色的 tab 栏像多出一条亮带）
    Column(Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
        Row(Modifier.fillMaxWidth().height(58.dp), horizontalArrangement = Arrangement.SpaceAround) {
            Tab.entries.forEach { t ->
                val on = t == current
                val tint = if (on) c.orange else c.muted
                Column(
                    // 不要水波纹、不要 M3 选中胶囊（设计侧 199 答复第 1 条）：选中只靠橙色图标 + 加粗描边 + 橙色标签，同 iOS 无按压形变
                    Modifier.weight(1f).height(58.dp).clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null, role = Role.Tab,
                    ) { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        QuetailIcon(t.icon, tint, size = 23.dp, strokeWidth = if (on) 2.1f else 1.9f)
                        val n = badges[t] ?: 0
                        if (n != 0) {
                            Box(Modifier.align(Alignment.TopEnd).padding(start = 14.dp)) {
                                if (n < 0) Box(Modifier.size(8.dp).clip(CircleShape).background(c.badgeRed))
                                else com.geek.quetail.designsystem.QuetailCountBadge(n)
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(stringResource(t.labelRes), color = tint, style = QuetailType.tabLabel.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal))
                }
            }
        }
    }
}

/**
 * Tab 角标。各模块往里写自己的数：聊天只要「有没有」（写 -1 画一颗点），提醒写逾期数，工具写需人处理数。
 */
object TabBadges {
    val counts = androidx.compose.runtime.mutableStateMapOf<Tab, Int>()
}

/** 弹窗 / 底部弹层 / 吐司 —— 全由 Router 驱动，一处画。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Overlays() {
    val router = AppGraph.router
    val c = QuetailTheme.colors
    val revokeNotice by AppGraph.auth.revokeNotice.collectAsState()

    router.sheets.forEach { sheet ->
        key(sheet.key) {
            // quetail-android#45：有未保存内容时，返回 / 下滑 / 点遮罩都不直接关 —— 先问「放弃正在写的内容？」。
            // 三条路两个闸：返回与点遮罩走 onDismissRequest，下滑走 sheetState 的 confirmValueChange（否决即拦住）。
            fun askDiscard() {
                router.confirm(
                    QuetailAlert(
                        title = uiStr(R.string.nav_discard_title),
                        message = uiStr(R.string.sheet_discard_body),
                        confirmLabel = uiStr(R.string.sheet_discard_confirm),
                        cancelLabel = uiStr(R.string.sheet_discard_cancel),
                        destructive = true,
                        onConfirm = { router.sheets.remove(sheet) },
                    ),
                )
            }
            /** 脏表单先问，干净直接关。 */
            fun dismissOrAsk() {
                if (sheet.isDirty()) askDiscard() else router.sheets.remove(sheet)
            }
            val state = rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
                confirmValueChange = { v ->
                    if (v == SheetValue.Hidden && sheet.isDirty()) {
                        askDiscard()
                        false           // 否决这次下滑 —— 弹层留在原地等确认结果
                    } else true
                },
            )
            ModalBottomSheet(
                onDismissRequest = { dismissOrAsk() },
                sheetState = state,
                containerColor = c.bg,
                shape = RoundedCornerShape(topStart = QuetailDimens.radiusSheet, topEnd = QuetailDimens.radiusSheet),
                // 把手 36×4、圆角 999、border 色（设计侧 199 答复第 6 条）
                dragHandle = {
                    Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(50)).background(c.border))
                },
            ) {
                sheet.content { router.sheets.remove(sheet) }
            }
        }
    }

    router.alert?.let { a ->
        AlertDialog(
            onDismissRequest = { router.alert = null; a.onCancel?.invoke() },
            containerColor = c.card,
            shape = RoundedCornerShape(QuetailDimens.radiusDialog),
            title = { Text(a.title, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = c.text) },
            text = a.message?.let { { Text(it, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp), color = c.muted) } },
            confirmButton = {
                if (a.destructive) {
                    // 破坏性的最终动作用实心红胶囊（danger 底、高 40）—— 设计侧 199 答复第 7 条：规范里实心红就是留给这一处的。
                    // 字色用 onDanger：浅色下就是白字；深色下 danger 提亮了，白字压不住，换深墨（token 本来就为这一处准备）。
                    Box(
                        Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(c.danger)
                            .clickable(role = Role.Button) { router.alert = null; a.onConfirm() }.padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(a.confirmLabel ?: uiStr(R.string.common_ok), color = c.onDanger, fontWeight = FontWeight.SemiBold, style = TextStyle(fontSize = 15.sp)) }
                } else {
                    TextButton(onClick = { router.alert = null; a.onConfirm() }) {
                        Text(a.confirmLabel ?: uiStr(R.string.common_ok), color = c.orangeText, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { router.alert = null; a.onCancel?.invoke() }) { Text(a.cancelLabel ?: uiStr(R.string.common_cancel), color = c.text) }
            },
        )
    }

    if (revokeNotice && router.alert == null) {
        AlertDialog(
            onDismissRequest = { AppGraph.auth.revokeNotice.value = false },
            containerColor = c.card,
            title = { Text(uiStr(R.string.shell_revoked_title), color = c.text) },
            text = { Text(uiStr(R.string.shell_revoked_body), color = c.muted) },
            confirmButton = { TextButton(onClick = { AppGraph.auth.revokeNotice.value = false }) { Text(uiStr(R.string.common_got_it), color = c.orangeText) } },
        )
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val t = router.toast
        AnimatedVisibility(t != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            val toast = t ?: return@AnimatedVisibility
            Row(
                Modifier.navigationBarsPadding().padding(bottom = if (router.stack().isEmpty()) 84.dp else 32.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(50)).background(QuetailTheme.colors.toastGlass).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(toast.text, color = Color.White, style = TextStyle(fontSize = 13.5.sp))
                if (toast.action != null) {
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier.height(30.dp).clip(RoundedCornerShape(50)).border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                            .clickable { router.toast = null; toast.action.invoke() }.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(toast.actionLabel ?: uiStr(R.string.common_undo), color = Color.White, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)) }
                }
            }
        }
    }
}
