// 秘书赋能 P3 · Bot 重整：Bot 列表、新建 / 设置、混排模型顺序、按设备选工作目录、「能用的电脑」。
// Bot 的草稿跨几个推入页共享（表单 → 模型顺序 / 选择器 / 工作目录 / 设备范围），集中放 BotDraft；返回时不丢已选的链。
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
import com.geek.umbra.app.AppGraph
import com.geek.umbra.designsystem.UmbraButton
import com.geek.umbra.designsystem.UmbraButtonKind
import com.geek.umbra.designsystem.UmbraErrorStrip
import com.geek.umbra.designsystem.UmbraGroupCard
import com.geek.umbra.designsystem.UmbraIcon
import com.geek.umbra.designsystem.UmbraIconPaths
import com.geek.umbra.designsystem.UmbraScreen
import com.geek.umbra.designsystem.UmbraSectionLabel
import com.geek.umbra.designsystem.UmbraSettingRow
import com.geek.umbra.designsystem.UmbraSettingRowView
import com.geek.umbra.designsystem.UmbraTextField
import com.geek.umbra.designsystem.UmbraTheme
import com.geek.umbra.designsystem.UmbraTopBarText
import com.geek.umbra.designsystem.UmbraTone
import com.geek.umbra.feature.engine.ChainItemWorkspace
import com.geek.umbra.feature.engine.EngineRules
import com.geek.umbra.feature.engine.EngineSummary
import com.geek.umbra.feature.me.DevicesStore
import com.geek.umbra.navigation.Route
import com.geek.umbra.navigation.UmbraAlert
import com.geek.umbra.net.ApiResult
import kotlinx.coroutines.launch

private val router get() = AppGraph.router

/** 新建 / 编辑 Bot 的跨页草稿。只有点「保存」才落服务端，子页都只改这里。 */
object BotDraft {
    var id by mutableStateOf<String?>(null)
    var name by mutableStateOf("")
    var roleDesc by mutableStateOf("")
    val chain = mutableStateListOf<EngineSummary>()
    /** null = 所有在线的电脑（缺省）；非空 = 限定这几台设备。 */
    var deviceScope by mutableStateOf<List<String>?>(null)
    /** 选择器里刚选的本机程序：还要给它挑那台设备上的工作目录才进链。 */
    var pendingLocal by mutableStateOf<EngineSummary?>(null)
    var pendingSlot by mutableStateOf(0)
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
        deviceScope = bot?.deviceScope
        pendingLocal = null
    }

    fun resetIfLeaving() { loadedFor = null }
}

/** S12：Bot 管理列表。状态只报异常：fallback / unavailable 才在第二行说话。 */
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
        actions = { UmbraTopBarText("新建", { BotDraft.start(null); router.go(Route.BotEdit(null)) }, strong = true) },
    ) {
        item(key = "list") {
            Column {
                UmbraGroupCard {
                    val rows = bots.orEmpty()
                    if (bots == null) Text("正在拿 Bot 列表…", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    else if (rows.isEmpty()) Text("还没有 Bot。点右上「新建」做一个。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    rows.forEachIndexed { i, bot ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 62.dp)
                                .clickable { router.go(Route.ChatThread(BotRules.conversation(bot.id))) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(c.chip), contentAlignment = Alignment.Center) {
                                UmbraIcon(UmbraIconPaths.robot, c.muted, size = 18.dp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(bot.name, color = c.text, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (bot.unread) { Spacer(Modifier.width(7.dp)); Box(Modifier.size(8.dp).clip(CircleShape).background(c.orange)) }
                                }
                                val line = BotRules.listSecondLine(bot)
                                Text(
                                    if (line.tone == BotLineTone.Normal) BotRules.currentModelLabel(bot) else line.text,
                                    color = if (line.tone == BotLineTone.Warning) c.warningText else c.muted,
                                    style = TextStyle(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text("›", color = c.faint, style = TextStyle(fontSize = 20.sp), modifier = Modifier.clickable { router.go(Route.BotEdit(bot.id)) })
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Bot 有自己的岗位描述和模型顺序，三种来源可以混排。秘书按岗位描述决定什么活交给它。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** S10：新建与设置共用一张表单。字段只剩名称、岗位描述、模型顺序（混排）与「能用的电脑」。 */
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
    val hasApi = BotDraft.chain.any { it.channel != "local_agent" }
    fun save() {
        val err = BotRules.validationError(BotDraft.name)
        if (err != null) { error = err; return }
        saving = true; error = null
        scope.launch {
            when (val r = BotStore.save(BotDraft.id, BotDraft.name, BotDraft.roleDesc, BotDraft.chain.toList(), BotDraft.deviceScope)) {
                is ApiResult.Ok -> {
                    saving = false
                    BotDraft.resetIfLeaving()
                    router.back()
                    router.showToast(if (id == null) "Bot 建好了" else "已保存")
                }
                is ApiResult.Err -> { saving = false; error = r.detail ?: if (r.offline) "连不上服务端" else "没保存上" }
            }
        }
    }
    UmbraScreen(
        title = if (id == null) "新建 Bot" else "Bot 设置", onBack = { BotDraft.resetIfLeaving(); router.back() },
        actions = { UmbraTopBarText(if (saving) "保存中…" else "保存", { save() }, enabled = !saving, strong = true) },
    ) {
        error?.let { item(key = "err") { UmbraErrorStrip(it, tone = UmbraTone.Warning) } }
        item(key = "base") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    UmbraSectionLabel("名字")
                    Spacer(Modifier.height(6.dp))
                    UmbraTextField(BotDraft.name, { BotDraft.name = it }, placeholder = "比如：前端")
                }
                Column {
                    UmbraSectionLabel("岗位描述")
                    Spacer(Modifier.height(6.dp))
                    UmbraTextField(BotDraft.roleDesc, { BotDraft.roleDesc = it }, placeholder = "负责什么、擅长什么、不做什么。秘书按这段话决定什么活交给它", singleLine = false, minHeight = 76.dp)
                }
            }
        }
        item(key = "chainlink") {
            Column {
                UmbraSectionLabel("模型")
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard { UmbraSettingRowView(UmbraSettingRow("模型顺序", sub = BotDraft.chain.firstOrNull()?.let { BotRules.chainItemLabel(it) } ?: "还没指定", chevron = true, action = { router.go(Route.BotChain) })) }
            }
        }
        if (hasApi) {
            item(key = "scope") {
                Column {
                    UmbraSectionLabel("电脑能力")
                    Spacer(Modifier.height(6.dp))
                    val devices by DevicesStore.devices.collectAsState()
                    val scopeText = BotDraft.deviceScope.let { s ->
                        if (s == null) "所有在线的电脑"
                        else devices.filter { it.device_id in s }.joinToString("、") { it.device_name }.ifEmpty { "限定 ${s.size} 台" }
                    }
                    UmbraGroupCard { UmbraSettingRowView(UmbraSettingRow("能用的电脑", sub = scopeText, chevron = true, action = { DevicesStore.load(); router.go(Route.BotDeviceScope) })) }
                    Text("PC 在线时，用 API 模型的 Bot 可以经秘书能力协议动电脑；不勾选就谁都能用。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp))
                }
            }
        }
        if (id != null) {
            item(key = "delete") {
                Spacer(Modifier.height(4.dp))
                UmbraButton("删除 Bot", {
                    router.confirm(UmbraAlert(
                        title = "删除「${BotDraft.name}」？",
                        message = "会删掉这个 Bot 和它的会话记录，不能撤销。",
                        confirmLabel = "删除", cancelLabel = "取消", destructive = true,
                    ) {
                        scope.launch {
                            when (val r = BotStore.delete(id)) {
                                is ApiResult.Ok -> { BotDraft.resetIfLeaving(); router.back(); router.showToast("已删除") }
                                is ApiResult.Err -> router.showToast(r.detail ?: "没删掉")
                            }
                        }
                    })
                }, kind = UmbraButtonKind.Secondary)
            }
        }
    }
}

/** Bot 自己的混排模型顺序页。本机程序行带设备与工作目录；设备不在线行尾标琥珀。改动只写草稿。 */
@Composable
fun BotChainScreen() {
    val c = UmbraTheme.colors
    UmbraScreen(title = "模型顺序", onBack = { router.back() }) {
        item(key = "chain") {
            Column {
                UmbraGroupCard {
                    if (BotDraft.chain.isEmpty()) Text("还没有指定模型", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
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
                            if (i > 0) Text("上移", color = c.orangeText, style = TextStyle(fontSize = 13.sp), modifier = Modifier.clickable { val it2 = BotDraft.chain.removeAt(i); BotDraft.chain.add(i - 1, it2) }.padding(6.dp))
                            Text("移除", color = c.dangerText, style = TextStyle(fontSize = 13.sp), modifier = Modifier.clickable { BotDraft.chain.removeAt(i) }.padding(6.dp))
                        }
                    }
                    if (BotDraft.chain.size < 4) {
                        if (BotDraft.chain.isNotEmpty()) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable { router.go(Route.EnginePicker(BotDraft.chain.size, "bot", true)) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            UmbraIcon(UmbraIconPaths.plus, c.muted, size = 16.dp); Spacer(Modifier.width(8.dp))
                            Text(if (BotDraft.chain.isEmpty()) "选一个模型" else "加一个备用", color = c.text, style = TextStyle(fontSize = 15.sp))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("三种来源可以混排：" + com.geek.umbra.app.Brand.productName + "提供、我的 API key、这台电脑上的程序。最多 3 个备用。选好模型后回上一页点「保存」。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** 本机程序那一项的工作目录：只列它所在设备的工作区（多设备时各管各的）。选完才把那一项写进草稿链。 */
@Composable
fun BotWorkspacePickerScreen() {
    val c = UmbraTheme.colors
    val rows by BotStore.workspaces.collectAsState()
    val pending = BotDraft.pendingLocal
    val deviceId = pending?.account?.id
    LaunchedEffect(Unit) { BotStore.loadWorkspaces() }
    UmbraScreen(title = "工作目录", onBack = { router.back() }) {
        item(key = "list") {
            UmbraGroupCard {
                val mine = rows.filter { deviceId == null || it.deviceId == deviceId }
                if (pending == null) Text("先回上一页选一个本机程序。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                else if (mine.isEmpty()) Text("这台设备还没有工作区。先在电脑上建一个工作区。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                mine.forEachIndexed { i, ws ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                    Row(Modifier.fillMaxWidth().clickable {
                        val sel = pending ?: return@clickable
                        val e = sel.copy(workspace = ChainItemWorkspace(ws.id, ws.name, ws.dir))
                        if (BotDraft.pendingSlot < BotDraft.chain.size) BotDraft.chain[BotDraft.pendingSlot] = e
                        else BotDraft.chain.add(e)
                        BotDraft.pendingLocal = null
                        router.back(); router.back()
                    }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ws.name, color = c.text, style = TextStyle(fontSize = 15.sp))
                            Text(ws.dir ?: ws.description ?: "", color = c.muted, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** 「能用的电脑」：缺省所有在线的电脑；勾选后限定到这几台。只读别台设备的权限规则不在这里（各管各的）。 */
@Composable
fun BotDeviceScopeScreen() {
    val c = UmbraTheme.colors
    val devices by DevicesStore.devices.collectAsState()
    LaunchedEffect(Unit) { DevicesStore.load(background = true) }
    UmbraScreen(title = "能用的电脑", onBack = { router.back() }) {
        item(key = "scope") {
            Column {
                UmbraGroupCard {
                    Row(Modifier.fillMaxWidth().clickable { BotDraft.deviceScope = null }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("所有在线的电脑", color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f))
                        if (BotDraft.deviceScope == null) UmbraIcon(UmbraIconPaths.check, c.orangeText, size = 17.dp)
                    }
                    devices.forEach { d ->
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        val on = BotDraft.deviceScope?.contains(d.device_id) == true
                        Row(Modifier.fillMaxWidth().clickable {
                            val cur = BotDraft.deviceScope ?: emptyList()
                            BotDraft.deviceScope = if (on) cur - d.device_id else cur + d.device_id
                        }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.device_name, color = c.text, style = TextStyle(fontSize = 15.sp))
                                if (!d.online) Text("不在线", color = c.warningText, style = TextStyle(fontSize = 12.sp))
                            }
                            if (on) UmbraIcon(UmbraIconPaths.check, c.orangeText, size = 17.dp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("权限规则留在各设备本机、由那台设备判；在这里只选范围。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}
