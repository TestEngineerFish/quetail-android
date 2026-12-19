// 秘书赋能 P3 · 本机 Bot（S14）：Bot = 一台电脑 + 一个工作目录 + 模型顺序。
// 表单三组图：基本（名称 / 岗位描述）、在哪干活（电脑 + 工作目录）、用哪些模型（S2 同款行 + ⋯ 菜单）。
// 草稿跨推入页共享（表单 → 选择器 / 电脑 / 工作目录），集中放 BotDraft；返回时不丢已选的链。
package com.geek.quetail.feature.bot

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
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.UmbraButton
import com.geek.quetail.designsystem.UmbraButtonKind
import com.geek.quetail.designsystem.UmbraDropdown
import com.geek.quetail.designsystem.UmbraDropdownItem
import com.geek.quetail.designsystem.UmbraErrorStrip
import com.geek.quetail.designsystem.UmbraExtraIcons
import com.geek.quetail.designsystem.UmbraGroupCard
import com.geek.quetail.designsystem.UmbraIcon
import com.geek.quetail.designsystem.UmbraIconPaths
import com.geek.quetail.designsystem.UmbraScreen
import com.geek.quetail.designsystem.UmbraSectionLabel
import com.geek.quetail.designsystem.UmbraSettingRow
import com.geek.quetail.designsystem.UmbraSettingRowView
import com.geek.quetail.designsystem.UmbraTextField
import com.geek.quetail.designsystem.UmbraTheme
import com.geek.quetail.designsystem.UmbraTone
import com.geek.quetail.feature.engine.EngineSummary
import com.geek.quetail.feature.me.DevicesStore
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.UmbraAlert
import com.geek.quetail.net.ApiResult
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
        title = uiStr(R.string.bot_title), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; BotStore.load(); refreshing = false } },
        actions = { com.geek.quetail.designsystem.UmbraTopBarText(uiStr(R.string.common_new), { BotDraft.start(null); router.go(Route.BotEdit(null)) }, strong = true) },
    ) {
        item(key = "list") {
            Column {
                UmbraGroupCard {
                    val rows = bots.orEmpty()
                    if (rows.isEmpty()) Text(uiStr(R.string.bot_empty), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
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
                                uiStr(R.string.bot_open) to { router.go(Route.ChatThread(BotRules.conversation(bot.id))) },
                                uiStr(R.string.bot_settings) to { BotDraft.start(bot); router.go(Route.BotEdit(bot.id)) },
                            ), danger = uiStr(R.string.chat_menu_delete) to {
                                confirmDeleteBot(bot)
                            })
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(uiStr(R.string.bot_intro), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** 删除 Bot 的二次确认（删记录不能撤销）；聊天列表与 Bot 管理共用这一份，避免两处口径漂移。 */
internal fun confirmDeleteBot(bot: Bot) {
    router.confirm(UmbraAlert(
        title = uiStr(R.string.bot_delete_q, bot.name),
        message = uiStr(R.string.bot_delete_body),
        confirmLabel = uiStr(R.string.chat_menu_delete), cancelLabel = uiStr(R.string.common_cancel), destructive = true,
    ) {
        AppGraph.scope.launch {
            router.showToast(if (BotStore.delete(bot.id)) uiStr(R.string.duty_edit_deleted) else uiStr(R.string.bot_delete_fail))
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
                    router.showToast(if (id == null) uiStr(R.string.bot_created) else uiStr(R.string.duty_edit_saved))
                }
                is ApiResult.Err -> { saving = false; error = r.detail ?: if (r.offline) uiStr(R.string.bot_net_fail) else uiStr(R.string.bot_save_fail) }
            }
        }
    }
    UmbraScreen(
        title = if (id == null) uiStr(R.string.bot_new) else uiStr(R.string.bot_settings_title), onBack = { BotDraft.resetIfLeaving(); router.back() },
    ) {
        error?.let { item(key = "err") { UmbraErrorStrip(it, tone = UmbraTone.Warning) } }
        // ── 基本 ──
        item(key = "base") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    UmbraSectionLabel(uiStr(R.string.bot_basic))
                    Spacer(Modifier.height(6.dp))
                    UmbraGroupCard {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(uiStr(R.string.reminder_place_name), color = c.muted, style = TextStyle(fontSize = 12.5.sp))
                            Spacer(Modifier.height(4.dp))
                            UmbraTextField(BotDraft.name, { BotDraft.name = it }, placeholder = uiStr(R.string.bot_name_eg))
                        }
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(uiStr(R.string.bot_job), color = c.muted, style = TextStyle(fontSize = 12.5.sp))
                            Spacer(Modifier.height(4.dp))
                            UmbraTextField(BotDraft.roleDesc, { BotDraft.roleDesc = it }, placeholder = uiStr(R.string.bot_job_hint), singleLine = false, minHeight = 76.dp)
                        }
                    }
                }
            }
        }
        // ── 在哪干活 ──
        item(key = "where") {
            Column {
                UmbraSectionLabel(uiStr(R.string.bot_where))
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard {
                    // 电脑：新建可选（只列在线的）；建后不可改——PATCH 不收 device_id
                    if (id == null) {
                        UmbraSettingRowView(UmbraSettingRow(
                            uiStr(R.string.bot_device), sub = BotDraft.deviceName.ifEmpty { uiStr(R.string.bot_pick_device) }, chevron = true,
                            action = { DevicesStore.load(); router.go(Route.BotDevicePicker) },
                        ))
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(uiStr(R.string.bot_device), color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f))
                            Text(BotDraft.deviceName, color = c.muted, style = TextStyle(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                    // 工作目录：手机上只读——「只能在那台电脑上改」；新建时从它已有的工作区里选一个
                    if (id == null) {
                        UmbraSettingRowView(UmbraSettingRow(
                            uiStr(R.string.bot_workdir),
                            sub = BotDraft.workspaceName.ifEmpty { if (BotDraft.deviceId == null) uiStr(R.string.bot_pick_first) else uiStr(R.string.bot_pick_ws) },
                            chevron = BotDraft.deviceId != null,
                            enabled = BotDraft.deviceId != null,
                            action = { BotStore; router.go(Route.BotWorkspacePicker) },
                        ))
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(uiStr(R.string.bot_workdir), color = c.text, style = TextStyle(fontSize = 15.sp))
                                Text(BotDraft.workspaceName.ifEmpty { uiStr(R.string.bot_repick) }, color = if (BotDraft.workspaceName.isEmpty()) c.warningText else c.muted, style = TextStyle(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(uiStr(R.string.bot_edit_on_device, BotDraft.deviceName), color = c.faint, style = TextStyle(fontSize = 12.sp))
                        }
                    }
                }
                if (id == null) Text(uiStr(R.string.bot_pin_hint), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp))
            }
        }
        // ── 用哪些模型 ──
        item(key = "models") {
            Column {
                UmbraSectionLabel(uiStr(R.string.bot_models))
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard {
                    if (BotDraft.chain.isEmpty()) Text(uiStr(R.string.bot_no_models), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    BotDraft.chain.forEachIndexed { i, e ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (i == 0) uiStr(R.string.bot_primary) else uiStr(R.string.bot_backup, i), color = c.muted, style = TextStyle(fontSize = 13.sp), modifier = Modifier.width(52.dp))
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
                                if (i > 0) add(uiStr(R.string.bot_set_primary) to { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(0, it2) })
                                if (i > 0) add(uiStr(R.string.bot_up) to { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(i - 1, it2) })
                                if (i < BotDraft.chain.size - 1) add(uiStr(R.string.bot_down) to { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(i + 1, it2) })
                                add(uiStr(R.string.bot_swap) to { router.go(Route.EnginePicker(i, "bot", true)) })
                            }, danger = uiStr(R.string.bot_remove) to { BotDraft.chain.removeAt(i) })
                        }
                    }
                    if (BotDraft.chain.size < 4) {
                        if (BotDraft.chain.isNotEmpty()) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable(enabled = BotDraft.deviceId != null) {
                            if (BotDraft.deviceId == null) router.showToast(uiStr(R.string.bot_pick_device_first))
                            else router.go(Route.EnginePicker(BotDraft.chain.size, "bot", true))
                        }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            UmbraIcon(UmbraIconPaths.plus, if (BotDraft.deviceId != null) c.muted else c.faint, size = 16.dp); Spacer(Modifier.width(8.dp))
                            Text(uiStr(R.string.bot_add_model), color = if (BotDraft.deviceId != null) c.text else c.faint, style = TextStyle(fontSize = 15.sp))
                        }
                    }
                }
                Text(uiStr(R.string.bot_models_hint), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp))
            }
        }
        // ── 底部：RowHint + 创建 / 保存 ──
        item(key = "action") {
            Column {
                if (missing.isNotEmpty()) {
                    Text(BotRules.missingLine(missing), color = c.muted, style = TextStyle(fontSize = 12.5.sp), modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
                }
                UmbraButton(if (saving) uiStr(R.string.reminder_btn_saving) else if (id == null) uiStr(R.string.bot_create) else uiStr(R.string.common_save), { save() }, enabled = canSave)
                if (id != null) {
                    Spacer(Modifier.height(14.dp))
                    UmbraSectionLabel(uiStr(R.string.bot_danger))
                    Spacer(Modifier.height(6.dp))
                    UmbraButton(uiStr(R.string.bot_delete), {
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
    UmbraScreen(title = uiStr(R.string.bot_pick_title), onBack = { router.back() }) {
        item(key = "devices") {
            Column {
                UmbraGroupCard {
                    if (devices.isEmpty()) Text(uiStr(R.string.bot_no_online), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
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
                                if (!d.online) Text(uiStr(R.string.bot_offline), color = c.muted, style = TextStyle(fontSize = 12.sp))
                            }
                            if (BotDraft.deviceId == d.device_id) UmbraIcon(UmbraIconPaths.check, c.orangeText, size = 17.dp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(uiStr(R.string.bot_pin_fixed), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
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
    UmbraScreen(title = uiStr(R.string.bot_workdir), onBack = { router.back() }) {
        item(key = "list") {
            Column {
                UmbraGroupCard {
                    val mine = rows.filter { deviceId == null || it.deviceId == deviceId }
                    if (deviceId == null) Text(uiStr(R.string.bot_back_pick), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    else if (mine.isEmpty()) Text(uiStr(R.string.bot_no_ws), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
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
                Text(uiStr(R.string.bot_ws_hint), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}
