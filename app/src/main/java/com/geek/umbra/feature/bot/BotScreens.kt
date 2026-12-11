// 秘书赋能 P3 · 本机 Bot（S14）：Bot = 一台电脑 + 一个工作目录 + 模型顺序。
// 表单三组图：基本（名称 / 岗位描述）、在哪干活（电脑 + 工作目录）、用哪些模型（S2 同款行 + ⋯ 菜单）。
// 草稿跨推入页共享（表单 → 选择器 / 电脑 / 工作目录），集中放 BotDraft；返回时不丢已选的链。
package com.geek.umbra.feature.bot

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.umbra.R
import com.geek.umbra.app.uiStr
import com.geek.umbra.app.AppGraph
import com.geek.umbra.designsystem.UmbraButton
import com.geek.umbra.designsystem.UmbraButtonKind
import com.geek.umbra.designsystem.UmbraDropdown
import com.geek.umbra.designsystem.UmbraDropdownItem
import com.geek.umbra.designsystem.UmbraErrorStrip
import com.geek.umbra.designsystem.UmbraExtraIcons
import com.geek.umbra.designsystem.UmbraGroupCard
import com.geek.umbra.designsystem.UmbraIcon
import com.geek.umbra.designsystem.UmbraIconPaths
import com.geek.umbra.designsystem.UmbraScreen
import com.geek.umbra.designsystem.UmbraSectionLabel
import com.geek.umbra.designsystem.UmbraSettingRow
import com.geek.umbra.designsystem.UmbraSettingRowView
import com.geek.umbra.designsystem.UmbraTextField
import com.geek.umbra.designsystem.UmbraTheme
import com.geek.umbra.designsystem.UmbraTone
import com.geek.umbra.feature.engine.EngineSummary
import com.geek.umbra.feature.me.DevicesStore
import com.geek.umbra.navigation.Route
import com.geek.umbra.navigation.UmbraAlert
import com.geek.umbra.net.ApiResult
import kotlinx.coroutines.launch

private val router get() = AppGraph.router

/** 新建 / 编辑 Bot 的跨页草稿。只有点「创建 / 保存」才落服务端，子页都只改这里。 */
object BotDraft {
    var id by mutableStateOf<String?>(null)
    var name by mutableStateOf("")
    var roleDesc by mutableStateOf("")
    val chain = mutableStateListOf<EngineSummary>()
    /** 钉死的电脑。建后不可改（PATCH 不收 device_id）。 */
    var deviceId by mutableStateOf<String?>(null)
    var deviceName by mutableStateOf("")
    /** Bot 级工作目录。手机上永远只读（「只能在那台电脑上改」），新建时也只能从它已有的工作区里选。 */
    var workspaceId by mutableStateOf<String?>(null)
    var workspaceName by mutableStateOf("")
    var workspaceDir by mutableStateOf<String?>(null)
    var loadedFor by mutableStateOf<String?>(null)

    /** 用服务端 Bot 初始化；新建传 null 清成空表单。重复进入同一页不覆盖用户在子页里的改动。 */
    fun start(bot: Bot?) {
        val key = bot?.id ?: "__new__"
        if (loadedFor == key) return
        loadedFor = key
        id = bot?.id
        name = bot?.name.orEmpty()
        roleDesc = bot?.roleDesc.orEmpty()
        chain.clear(); chain.addAll(bot?.chain.orEmpty())
        deviceId = bot?.device?.id
        deviceName = bot?.device?.name.orEmpty()
        workspaceId = bot?.workspace?.id
        workspaceName = bot?.workspace?.name.orEmpty()
        workspaceDir = bot?.workspace?.dir
    }

    fun resetIfLeaving() { loadedFor = null }
}

/** 状态点：在线绿 / 离线灰。状态不只靠颜色——旁边一定有「在线 / 离线」文字（S15）。 */
@Composable
fun StatusDot(online: Boolean, modifier: Modifier = Modifier) {
    val c = UmbraTheme.colors
    Box(modifier.size(8.dp).clip(CircleShape).background(if (online) c.success else c.faint))
}

/** S15 列表第二行：状态点 + 在线 / 离线（离线后接排队数）。Bot 管理列表与聊天列表共用。 */
@Composable
fun BotStatusLine(bot: Bot) {
    val c = UmbraTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(BotRules.online(bot))
        Spacer(Modifier.width(5.dp))
        Text(BotRules.statusLine(bot), color = c.muted, style = TextStyle(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** S12：Bot 管理列表。第二行是在线状态（S15），不再报三档异常。 */
@Composable
fun BotListScreen() {
    val c = UmbraTheme.colors
    val bots by BotStore.bots.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { BotStore.load() }
    UmbraScreen(
        title = "Bot 管理", onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; BotStore.load(); refreshing = false } },
        actions = { com.geek.umbra.designsystem.UmbraTopBarText(uiStr(R.string.common_new), { BotDraft.start(null); router.go(Route.BotEdit(null)) }, strong = true) },
    ) {
        item(key = "list") {
            Column {
                UmbraGroupCard {
                    val rows = bots.orEmpty()
                    if (rows.isEmpty()) Text("还没有 Bot。点右上「新建」做一个。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    rows.forEachIndexed { i, bot ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 62.dp)
                                .clickable { router.go(Route.ChatThread(BotRules.conversation(bot.id))) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(c.orangeSoft), contentAlignment = Alignment.Center) {
                                Text(bot.name.take(1).ifEmpty { "B" }, color = c.orangeText, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(bot.name, color = c.text, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BotStatusLine(bot)
                            }
                            // S16：列表每行行尾「⋯」菜单：打开 → 设置 → 删除
                            RowMenu(listOf(
                                "打开" to { router.go(Route.ChatThread(BotRules.conversation(bot.id))) },
                                "设置" to { BotDraft.start(bot); router.go(Route.BotEdit(bot.id)) },
                            ), danger = uiStr(R.string.chat_menu_delete) to {
                                confirmDeleteBot(bot)
                            })
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Bot 钉在一台电脑的一个工作目录上干活，有自己的模型顺序。秘书按岗位描述决定什么活交给它。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** 删除 Bot 的二次确认（删记录不能撤销）；聊天列表与 Bot 管理共用这一份，避免两处口径漂移。 */
internal fun confirmDeleteBot(bot: Bot) {
    router.confirm(UmbraAlert(
        title = "删除「${bot.name}」？",
        message = "会删掉这个 Bot 和它的会话记录，不能撤销。",
        confirmLabel = uiStr(R.string.chat_menu_delete), cancelLabel = uiStr(R.string.common_cancel), destructive = true,
    ) {
        AppGraph.scope.launch {
            router.showToast(if (BotStore.delete(bot.id)) uiStr(R.string.duty_edit_deleted) else "没删掉")
        }
    })
}

/** 行尾「⋯」小菜单（表单行 / 列表行用；顶栏的 UmbraMoreMenu 是顶栏件，行内用这个）。 */
@Composable
private fun RowMenu(items: List<Pair<String, () -> Unit>>, danger: Pair<String, () -> Unit>? = null) {
    val c = UmbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Text("⋯", color = c.muted, style = TextStyle(fontSize = 18.sp), modifier = Modifier.clickable { open = true }.padding(horizontal = 8.dp, vertical = 2.dp))
        UmbraDropdown(expanded = open, onDismiss = { open = false }) {
            items.forEach { (label, act) -> UmbraDropdownItem(label) { open = false; act() } }
            danger?.let { (label, act) -> UmbraDropdownItem(label, danger = true) { open = false; act() } }
        }
    }
}

/** S14：新建与设置共用一张表单，三组图 + 底部创建 / 保存钮（缺项在钮上方 RowHint，不弹窗）。 */
@Composable
fun BotEditScreen(id: String?) {
    val c = UmbraTheme.colors
    val bots by BotStore.bots.collectAsState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { BotStore.load() }
    val existing = bots.orEmpty().firstOrNull { it.id == id }
    LaunchedEffect(existing?.id, id) { BotDraft.start(existing) }
    val missing = BotRules.missingPieces(BotDraft.name, BotDraft.deviceId, BotDraft.workspaceId, BotDraft.chain.size)
    val canSave = missing.isEmpty() && !saving
    fun save() {
        saving = true; error = null
        scope.launch {
            when (val r = BotStore.save(BotDraft.id, BotDraft.name, BotDraft.roleDesc, BotDraft.chain.toList(), BotDraft.deviceId, BotDraft.workspaceId)) {
                is ApiResult.Ok -> {
                    saving = false
                    BotDraft.resetIfLeaving()
                    router.back()
                    router.showToast(if (id == null) "Bot 建好了" else uiStr(R.string.duty_edit_saved))
                }
                is ApiResult.Err -> { saving = false; error = r.detail ?: if (r.offline) "连不上服务端" else "没保存上" }
            }
        }
    }
    UmbraScreen(
        title = if (id == null) "新建 Bot" else "Bot 设置", onBack = { BotDraft.resetIfLeaving(); router.back() },
    ) {
        error?.let { item(key = "err") { UmbraErrorStrip(it, tone = UmbraTone.Warning) } }
        // ── 基本 ──
        item(key = "base") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    UmbraSectionLabel("基本")
                    Spacer(Modifier.height(6.dp))
                    UmbraGroupCard {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(uiStr(R.string.reminder_place_name), color = c.muted, style = TextStyle(fontSize = 12.5.sp))
                            Spacer(Modifier.height(4.dp))
                            UmbraTextField(BotDraft.name, { BotDraft.name = it }, placeholder = "比如：前端")
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text("岗位描述", color = c.muted, style = TextStyle(fontSize = 12.5.sp))
                            Spacer(Modifier.height(4.dp))
                            UmbraTextField(BotDraft.roleDesc, { BotDraft.roleDesc = it }, placeholder = "负责什么、擅长什么、不做什么。秘书按这段话决定什么活交给它", singleLine = false, minHeight = 76.dp)
                        }
                    }
                }
            }
        }
        // ── 在哪干活 ──
        item(key = "where") {
            Column {
                UmbraSectionLabel("在哪干活")
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard {
                    // 电脑：新建可选（只列在线的）；建后不可改——PATCH 不收 device_id
                    if (id == null) {
                        UmbraSettingRowView(UmbraSettingRow(
                            "电脑", sub = BotDraft.deviceName.ifEmpty { "选一台在线的电脑" }, chevron = true,
                            action = { DevicesStore.load(); router.go(Route.BotDevicePicker) },
                        ))
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("电脑", color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f))
                            Text(BotDraft.deviceName, color = c.muted, style = TextStyle(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                    // 工作目录：手机上只读——「只能在那台电脑上改」；新建时从它已有的工作区里选一个
                    if (id == null) {
                        UmbraSettingRowView(UmbraSettingRow(
                            "工作目录",
                            sub = BotDraft.workspaceName.ifEmpty { if (BotDraft.deviceId == null) "先选电脑" else "从它已有的工作区里选" },
                            chevron = BotDraft.deviceId != null,
                            enabled = BotDraft.deviceId != null,
                            action = { BotStore; router.go(Route.BotWorkspacePicker) },
                        ))
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("工作目录", color = c.text, style = TextStyle(fontSize = 15.sp))
                                Text(BotDraft.workspaceName.ifEmpty { "需要重新选工作目录" }, color = if (BotDraft.workspaceName.isEmpty()) c.warningText else c.muted, style = TextStyle(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("在${BotDraft.deviceName}上才能改", color = c.faint, style = TextStyle(fontSize = 12.sp))
                        }
                    }
                }
                if (id == null) Text("Bot 钉在这台电脑的这个工作目录里干活；电脑建后不可改。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp))
            }
        }
        // ── 用哪些模型 ──
        item(key = "models") {
            Column {
                UmbraSectionLabel("用哪些模型")
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard {
                    if (BotDraft.chain.isEmpty()) Text("还没有模型。至少加一个，第一个就是指定。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    BotDraft.chain.forEachIndexed { i, e ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (i == 0) "指定" else "备用 $i", color = c.muted, style = TextStyle(fontSize = 13.sp), modifier = Modifier.width(52.dp))
                            Column(Modifier.weight(1f)) {
                                Text(BotRules.chainItemLabel(e), color = c.text, style = TextStyle(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!e.available && e.unavailableReason.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        UmbraIcon(UmbraIconPaths.alertTriangle, c.warningText, size = 12.dp)
                                        Spacer(Modifier.width(4.dp))
                                        Text(e.unavailableReason, color = c.warningText, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            // S14 行尾「⋯」：设为指定 / 上移 / 下移 / 换一个 / 移除
                            RowMenu(buildList {
                                if (i > 0) add("设为指定" to { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(0, it2) })
                                if (i > 0) add("上移" to { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(i - 1, it2) })
                                if (i < BotDraft.chain.size - 1) add("下移" to { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(i + 1, it2) })
                                add("换一个" to { router.go(Route.EnginePicker(i, "bot", true)) })
                            }, danger = "移除" to { BotDraft.chain.removeAt(i) })
                        }
                    }
                    if (BotDraft.chain.size < 4) {
                        if (BotDraft.chain.isNotEmpty()) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable(enabled = BotDraft.deviceId != null) {
                            if (BotDraft.deviceId == null) router.showToast("先在「在哪干活」里选一台电脑")
                            else router.go(Route.EnginePicker(BotDraft.chain.size, "bot", true))
                        }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            UmbraIcon(UmbraIconPaths.plus, if (BotDraft.deviceId != null) c.muted else c.faint, size = 16.dp); Spacer(Modifier.width(8.dp))
                            Text("加一个模型", color = if (BotDraft.deviceId != null) c.text else c.faint, style = TextStyle(fontSize = 15.sp))
                        }
                    }
                }
                Text("第一个是指定，其余是备用。本机程序只列这台电脑上的；API 模型随账号走。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp))
            }
        }
        // ── 底部：RowHint + 创建 / 保存 ──
        item(key = "action") {
            Column {
                if (missing.isNotEmpty()) {
                    Text(BotRules.missingLine(missing), color = c.muted, style = TextStyle(fontSize = 12.5.sp), modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
                }
                UmbraButton(if (saving) uiStr(R.string.reminder_btn_saving) else if (id == null) "创建" else uiStr(R.string.common_save), { save() }, enabled = canSave)
                if (id != null) {
                    Spacer(Modifier.height(14.dp))
                    UmbraSectionLabel("危险操作")
                    Spacer(Modifier.height(6.dp))
                    UmbraButton("删除 Bot", {
                        existing?.let { confirmDeleteBot(it) }
                    }, kind = UmbraButtonKind.Secondary)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/** 「在哪干活 › 电脑」：只列在线的电脑（S14 手机版：先选一台在线的电脑）。不在线的灰着留原因。 */
@Composable
fun BotDevicePickerScreen() {
    val c = UmbraTheme.colors
    val devices by DevicesStore.devices.collectAsState()
    LaunchedEffect(Unit) { DevicesStore.load(background = true) }
    UmbraScreen(title = "选择电脑", onBack = { router.back() }) {
        item(key = "devices") {
            Column {
                UmbraGroupCard {
                    if (devices.isEmpty()) Text("还没有在线的电脑。先在一台电脑上登录并让它在线。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    devices.forEachIndexed { i, d ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable(enabled = d.online) {
                            BotDraft.deviceId = d.device_id
                            BotDraft.deviceName = d.device_name
                            // 换电脑后原工作区作废：那是另一台电脑上的
                            BotDraft.workspaceId = null; BotDraft.workspaceName = ""; BotDraft.workspaceDir = null
                            router.back()
                        }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(d.online)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(d.device_name, color = if (d.online) c.text else c.faint, style = TextStyle(fontSize = 15.sp))
                                if (!d.online) Text("不在线，等它上线才能建", color = c.muted, style = TextStyle(fontSize = 12.sp))
                            }
                            if (BotDraft.deviceId == d.device_id) UmbraIcon(UmbraIconPaths.check, c.orangeText, size = 17.dp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Bot 建好后电脑不可改；要换电脑只能另建一个 Bot。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** 「在哪干活 › 工作目录」：只列所选电脑已有的工作区（手机上不能新建目录，也不能手填路径）。 */
@Composable
fun BotWorkspacePickerScreen() {
    val c = UmbraTheme.colors
    val rows by BotStore.workspaces.collectAsState()
    val deviceId = BotDraft.deviceId
    LaunchedEffect(Unit) { BotStore.loadWorkspaces() }
    UmbraScreen(title = "工作目录", onBack = { router.back() }) {
        item(key = "list") {
            Column {
                UmbraGroupCard {
                    val mine = rows.filter { deviceId == null || it.deviceId == deviceId }
                    if (deviceId == null) Text("先回上一页选一台电脑。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    else if (mine.isEmpty()) Text("这台电脑还没有工作区。先在电脑上建一个工作区。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    mine.forEachIndexed { i, ws ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable {
                            BotDraft.workspaceId = ws.id
                            BotDraft.workspaceName = ws.name
                            BotDraft.workspaceDir = ws.dir
                            router.back()
                        }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ws.name, color = c.text, style = TextStyle(fontSize = 15.sp))
                                Text(ws.dir ?: ws.description ?: "", color = c.muted, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (BotDraft.workspaceId == ws.id) UmbraIcon(UmbraIconPaths.check, c.orangeText, size = 17.dp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("新建工作区、选任意文件夹要在电脑上做；手机上只能从已有的工作区里选。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}
