// 聊天 · 会话列表（iOS: Features/Chat/ChatContactsView.swift）。聊天 Tab 根页。
//
// 数据全部来自 ChatStore：联系人 / 预览 / 未读 / 长连接状态。没有 mock —— 连不上时就是空预览 + 离线态。
// 取值：分区标题 600/12；行 48 头像（秘书圆形橙底、设备圆角 14 chip 底）、图标 22、名字 560/16、在线徽标 560/11。
package com.geek.quetail.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailDropdown
import com.geek.quetail.designsystem.QuetailDropdownItem
import com.geek.quetail.designsystem.QuetailGroupCard
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailRevealSwipeRow
import com.geek.quetail.designsystem.QuetailRowDivider
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailStatusDot
import com.geek.quetail.designsystem.QuetailSwipeAction
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.feature.bot.confirmDeleteBot
import com.geek.quetail.feature.me.DevicesStore
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.SocketState
import kotlinx.coroutines.launch
import java.net.URI

@Composable
fun ChatContactsPage() {
    val c = QuetailTheme.colors
    val devices by ChatStore.devices.collectAsState()
    val bots by com.geek.quetail.feature.bot.BotStore.bots.collectAsState()
    val previews by ChatStore.previews.collectAsState()
    val unread by ChatStore.unread.collectAsState()
    val ws by AppGraph.socket.state.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { DevicesStore.load(); com.geek.quetail.feature.bot.BotStore.load() }

    QuetailScreen(
        title = uiStr(R.string.tab_chat),
        refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; DevicesStore.reload(); com.geek.quetail.feature.bot.BotStore.load(); refreshing = false } },
        actions = {
            QuetailIcon(QuetailIconPaths.plus, c.muted, size = 20.dp, modifier = Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp).clickable {
                com.geek.quetail.feature.bot.BotDraft.start(null)
                AppGraph.router.go(Route.BotEdit(null))
            })
        },
    ) {
        item(key = "head") {
            // 分区标题行：左「联系人」，右侧是连接状态 —— 状态不占一整行
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(uiStr(R.string.s_2425bd4b), color = c.faint, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.06.em))
                Spacer(Modifier.weight(1f))
                ConnChip(ws)
            }
        }
        item(key = "list") {
            QuetailGroupCard {
                val contacts = ChatStore.contacts(devices)
                contacts.forEachIndexed { i, conv ->
                    if (i > 0) QuetailRowDivider()
                    ContactRow(conv, devices.firstOrNull { it.conversation == conv }, previews[conv], conv in unread)
                }
            }
        }
        val botList = bots.orEmpty()
        if (botList.isNotEmpty()) {
            item(key = "bots-head") {
                Text("Bot", color = c.faint, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.06.em), modifier = Modifier.padding(horizontal = 4.dp))
            }
            item(key = "bots") {
                QuetailGroupCard {
                    botList.forEachIndexed { i, bot ->
                        if (i > 0) QuetailRowDivider()
                        BotContactRow(bot, previews[com.geek.quetail.feature.bot.BotRules.conversation(bot.id)], com.geek.quetail.feature.bot.BotRules.conversation(bot.id) in unread)
                    }
                }
            }
        }
    }
}

/**
 * 连接状态小组件。⚠️「未连接」和「登录失效」不许合成一句：前者是等，后者是去「我 › 连接」重新登录。
 * 只显示 host（+ 端口），不显示协议。
 */
@Composable
private fun ConnChip(ws: SocketState) {
    val c = QuetailTheme.colors
    val online = ws == SocketState.Online
    val label = when (ws) {
        SocketState.Online -> uiStr(R.string.s_65fe35c4)
        SocketState.Connecting -> uiStr(R.string.remote_path_connecting)
        SocketState.Offline -> uiStr(R.string.me_conn_disconnected)
        SocketState.Unauthorized -> uiStr(R.string.chatc_expired)
    }
    val server = remember { serverHost(AppGraph.http.server) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
        QuetailStatusDot(online, if (online) c.success else c.muted)
        Spacer(Modifier.width(6.dp))
        Text(
            "$label · $server", color = if (online) c.success else c.muted, style = TextStyle(fontSize = 12.sp),
            maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
        )
    }
}

private fun serverHost(raw: String): String {
    val u = runCatching { URI(raw) }.getOrNull() ?: return raw
    val h = u.host ?: return raw
    return if (u.port > 0) "$h:${u.port}" else h
}

/** S16 行尾「⋯」菜单：打开 → 设置 →（分隔线）→ 删除。秘书行没有删除。 */
@Composable
private fun ConvRowMenu(items: List<Pair<String, () -> Unit>>, danger: Pair<String, () -> Unit>? = null) {
    val c = QuetailTheme.colors
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        Text("⋯", color = c.muted, style = TextStyle(fontSize = 18.sp), modifier = Modifier.clickable { open = true }.padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp))
        QuetailDropdown(expanded = open, onDismiss = { open = false }) {
            items.forEach { (label, act) -> QuetailDropdownItem(label) { open = false; act() } }
            danger?.let { (label, act) -> QuetailDropdownItem(label, danger = true) { open = false; act() } }
        }
    }
}

@Composable
private fun ContactRow(conv: String, dev: com.geek.quetail.model.KnownDevice?, preview: ConvPreview?, unread: Boolean) {
    val c = QuetailTheme.colors
    val isSecretary = conv == ChatStore.MAIN_CONV
    val row: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().background(c.card)
                .clickable {
                    ChatStore.switchConversation(conv)
                    AppGraph.router.go(Route.ChatThread(conv))
                }
                .defaultMinSize(minHeight = QuetailDimens.rowMinH)
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(isSecretary, dev?.online ?: false)
            Spacer(Modifier.width(QuetailDimens.sp4))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(ChatStore.convLabel(conv), color = c.text, style = TextStyle(fontSize = 16.sp, fontWeight = QuetailType.weight560), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    // 在线：绿点 +「已连接」文字；离线只有空心圈 —— 状态不只靠颜色
                    if (dev != null && dev.online) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(c.success))
                        Spacer(Modifier.width(4.dp))
                        Text(uiStr(R.string.s_65fe35c4), color = c.success, style = TextStyle(fontSize = 11.sp, fontWeight = QuetailType.weight560))
                    } else if (dev != null) {
                        Box(Modifier.size(7.dp).clip(CircleShape).border(1.5.dp, c.faint, CircleShape))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(ChatTimeRules.label(preview?.at), color = c.faint, style = TextStyle(fontSize = 12.sp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 预览单行：换行压成空格
                    val pv = preview?.text?.takeIf { it.isNotEmpty() }?.replace("\n", " ")
                        ?: if (isSecretary) uiStr(R.string.chat_contact_secretaryDesc) else uiStr(R.string.chat_contact_empty)
                    // 「没做成：任务名」前面一枚灰禁行圈（设计侧 320 §4：13 muted，不用红 ❌）。
                    if (preview?.unfinished == true) {
                        QuetailIcon(QuetailIconPaths.ban, c.muted, size = 13.dp, strokeWidth = 2f)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(pv, color = c.muted, style = QuetailType.rowSub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    if (unread) {
                        // 未读用圆点而不是数字（只记有没有，编不出一个真实的条数）；颜色橙 —— 未读不是错误（设计侧 191）
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c.orange))
                    } else if (dev != null && !dev.online && dev.last_seen != null) {
                        Text(stringResource(R.string.chat_device_lastSeen, ChatTimeRules.label(dev.last_seen)), color = c.faint, style = TextStyle(fontSize = 12.sp), maxLines = 1)
                    }
                }
            }
            // S16：每行行尾「⋯」。秘书：打开 / 设置；设备：打开 / 设备详情（移除仍走左滑，两处都过确认）
            ConvRowMenu(buildList {
                add(uiStr(R.string.vaulth_turn_on) to {
                    ChatStore.switchConversation(conv)
                    AppGraph.router.go(Route.ChatThread(conv))
                })
                if (isSecretary) add(uiStr(R.string.me_settings) to { AppGraph.router.go(Route.MeEngines) })
                else if (dev != null) add(uiStr(R.string.me_settings) to { AppGraph.router.go(Route.DeviceDetail(dev.device_id)) })
            })
        }
    }
    if (dev == null) { row(); return }
    // 只有设备行能左滑：露出「移除」钮（公共件，拖到底不执行），点了再过确认（破坏性操作必过确认）。
    val remove = QuetailSwipeAction(uiStr(R.string.s_2f752c00), QuetailIconPaths.minusCircle, c.danger, c.onDanger) {
        AppGraph.router.confirm(
            QuetailAlert(
                title = uiStr(R.string.chatc_remove_title, ChatStore.convLabel(conv)),
                message = uiStr(R.string.chatc_remove_body),
                confirmLabel = uiStr(R.string.s_2f752c00), destructive = true,
            ) {
                DevicesStore.forget(dev.device_id)
                AppGraph.router.showToast(uiStr(R.string.chatc_removed))
            },
        )
    }
    QuetailRevealSwipeRow(trailing = listOf(remove), resetKey = dev.device_id) { row() }
}

@Composable
private fun BotContactRow(bot: com.geek.quetail.feature.bot.Bot, preview: ConvPreview?, unread: Boolean) {
    val c = QuetailTheme.colors
    val conv = com.geek.quetail.feature.bot.BotRules.conversation(bot.id)
    Row(
        Modifier.fillMaxWidth().background(c.card)
            .clickable { ChatStore.switchConversation(conv); AppGraph.router.go(Route.ChatThread(conv)) }
            .defaultMinSize(minHeight = QuetailDimens.rowMinH)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(c.chip), contentAlignment = Alignment.Center) {
            QuetailIcon(QuetailIconPaths.robot, c.muted, size = 22.dp)
        }
        Spacer(Modifier.width(QuetailDimens.sp4))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(bot.name, color = c.text, style = TextStyle(fontSize = 16.sp, fontWeight = QuetailType.weight560), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Spacer(Modifier.weight(1f))
                Text(ChatTimeRules.label(preview?.at), color = c.faint, style = TextStyle(fontSize = 12.sp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // S15：第二行左侧状态点 + 在线 / 离线（离线后接排队数）；预览小字让位给状态——状态比预览更要紧
                com.geek.quetail.feature.bot.BotStatusLine(bot)
                Spacer(Modifier.weight(1f))
                if (unread || bot.unread) Box(Modifier.size(8.dp).clip(CircleShape).background(c.orange))
            }
            ConvRowMenu(listOf(
                uiStr(R.string.vaulth_turn_on) to {
                    ChatStore.switchConversation(conv)
                    AppGraph.router.go(Route.ChatThread(conv))
                },
                uiStr(R.string.me_settings) to {
                    com.geek.quetail.feature.bot.BotDraft.start(bot)
                    AppGraph.router.go(Route.BotEdit(bot.id))
                },
            ), danger = uiStr(R.string.chat_menu_delete) to {
                confirmDeleteBot(bot)
            })
        }
    }
}

@Composable
private fun Avatar(isSecretary: Boolean, online: Boolean) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(if (isSecretary) 24.dp else 14.dp)
    Box(Modifier.size(48.dp).clip(shape).background(if (isSecretary) c.orange else c.chip), contentAlignment = Alignment.Center) {
        QuetailIcon(
            if (isSecretary) QuetailIconPaths.robot else QuetailIconPaths.monitor,
            if (isSecretary) c.onAccent else if (online) c.muted else c.faint, size = 22.dp,
        )
    }
}
