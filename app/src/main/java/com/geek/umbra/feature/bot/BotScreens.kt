// 秘书赋能 P3：Bot 列表、新建 / 设置、模型顺序与工作目录选择。
// Bot 的草稿跨三个推入页共享（表单 → 模型顺序 / 工作目录），所以集中放 BotDraft；返回时不丢已选的链。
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
import com.geek.umbra.designsystem.UmbraSegment
import com.geek.umbra.designsystem.UmbraSegmentedControl
import com.geek.umbra.designsystem.UmbraSettingRow
import com.geek.umbra.designsystem.UmbraTextField
import com.geek.umbra.designsystem.UmbraTheme
import com.geek.umbra.designsystem.UmbraTopBarText
import com.geek.umbra.designsystem.UmbraTone
import com.geek.umbra.designsystem.settingSection
import com.geek.umbra.feature.engine.EngineRules
import com.geek.umbra.feature.engine.EngineSummary
import com.geek.umbra.navigation.Route
import com.geek.umbra.navigation.UmbraAlert
import com.geek.umbra.net.ApiResult
import kotlinx.coroutines.launch

private val router get() = AppGraph.router

/** 新建 / 编辑 Bot 的跨页草稿。只有点「保存」才落服务端，链和工作目录子页都只改这里。 */
object BotDraft {
    var id by mutableStateOf<String?>(null)
    var name by mutableStateOf("")
    var roleDesc by mutableStateOf("")
    var kind by mutableStateOf("chat")
    val chain = mutableStateListOf<EngineSummary>()
    var workspace by mutableStateOf<String?>(null)
    var defaultCoding by mutableStateOf(false)
    var defaultReview by mutableStateOf(false)
    var builtinRole by mutableStateOf<String?>(null)
    var loadedFor by mutableStateOf<String?>(null)

    /** 用服务端 Bot 初始化；新建传 null 清成空表单。重复进入同一页不覆盖用户在子页里的改动。 */
    fun start(bot: Bot?) {
        val key = bot?.id ?: "__new__"
        if (loadedFor == key) return
        loadedFor = key
        id = bot?.id
        name = bot?.name.orEmpty()
        roleDesc = bot?.roleDesc.orEmpty()
        kind = bot?.kind ?: "chat"
        chain.clear(); chain.addAll(bot?.chain.orEmpty())
        workspace = bot?.workspace
        defaultCoding = bot?.flags?.defaultCoding ?: false
        defaultReview = bot?.flags?.defaultReview ?: false
        builtinRole = bot?.flags?.builtinRole
    }

    fun flags() = BotFlags(defaultCoding, defaultReview, builtinRole)
    fun keys() = chain.map { it.key }
    fun resetIfLeaving() { loadedFor = null }
}

/** S10：Bot 列表。每个 Bot 一行，未读圆点、当前模型与在线状态都摆在行里。 */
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
                                Text(BotRules.currentModelLabel(bot), color = c.muted, style = TextStyle(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (bot.kind == "local") {
                                Text(if (bot.online) "在线" else "离线", color = if (bot.online) c.success else c.faint, style = TextStyle(fontSize = 12.sp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("›", color = c.faint, style = TextStyle(fontSize = 20.sp), modifier = Modifier.clickable { router.go(Route.BotEdit(bot.id)) })
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Bot 有自己的岗位描述和模型顺序。对话型只用 API 模型；本机型跑在你电脑上的程序里。", color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** S10 / S11：新建与设置共用一张表单。右上角保存；删除收进表单底部并二次确认。 */
@Composable
fun BotEditScreen(id: String?) {
    val c = UmbraTheme.colors
    val bots by BotStore.bots.collectAsState()
    val workspaces by BotStore.workspaces.collectAsState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        BotStore.load(); BotStore.loadWorkspaces()
    }
    val existing = bots.orEmpty().firstOrNull { it.id == id }
    LaunchedEffect(existing?.id, id) { BotDraft.start(existing) }
    val kindIndex = if (BotDraft.kind == "local") 1 else 0
    val ws = workspaces.firstOrNull { it.id == BotDraft.workspace }
    fun save() {
        val err = BotRules.validationError(BotDraft.name, BotDraft.kind, BotDraft.workspace)
        if (err != null) { error = err; return }
        saving = true; error = null
        scope.launch {
            when (val r = BotStore.save(BotDraft.id, BotDraft.name, BotDraft.roleDesc, BotDraft.kind, BotDraft.keys(), if (BotDraft.kind == "local") BotDraft.workspace else null, BotDraft.flags())) {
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
                    UmbraTextField(BotDraft.roleDesc, { BotDraft.roleDesc = it }, placeholder = "负责 React 界面和小型前端工具", singleLine = false, minHeight = 76.dp)
                    Text("这段话只进这个 Bot 的人设，不进秘书的上下文。", color = c.muted, style = TextStyle(fontSize = 12.sp), modifier = Modifier.padding(top = 5.dp))
                }
                Column {
                    UmbraSectionLabel("干活方式")
                    Spacer(Modifier.height(6.dp))
                    UmbraSegmentedControl(listOf(UmbraSegment("对话型"), UmbraSegment("本机型")), kindIndex, onSelect = {
                        BotDraft.kind = if (it == 1) "local" else "chat"
                    })
                    Text(
                        if (BotDraft.kind == "local") "跑在你电脑上的程序里，会话按工作目录续接。" else "只能调用只读工具；不能建任务、删数据或花钱。",
                        color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        if (BotDraft.kind == "local") {
            item(key = "workspace") {
                Column {
                    UmbraSectionLabel("工作目录")
                    Spacer(Modifier.height(6.dp))
                    UmbraGroupCard {
                        Row(Modifier.fillMaxWidth().clickable { router.go(Route.BotWorkspacePicker) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ws?.name ?: "选工作目录", color = if (ws == null) c.faint else c.text, style = TextStyle(fontSize = 15.sp))
                                ws?.dir?.let { Text(it, color = c.muted, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                            Text("›", color = c.faint, style = TextStyle(fontSize = 20.sp))
                        }
                    }
                }
            }
        }
        item(key = "chainlink") {
            Column {
                UmbraSectionLabel("模型")
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard { com.geek.umbra.designsystem.UmbraSettingRowView(UmbraSettingRow("模型顺序", sub = BotDraft.chain.firstOrNull()?.let { EngineRules.label(it) } ?: "还没指定", chevron = true, action = { router.go(Route.BotChain) })) }
            }
        }
        item(key = "defaults") {
            Column {
                UmbraSectionLabel("默认岗位")
                Spacer(Modifier.height(6.dp))
                UmbraGroupCard {
                    com.geek.umbra.designsystem.UmbraSettingRowView(UmbraSettingRow("默认编码 Bot", sub = "秘书派编码活时优先交给它", toggle = BotDraft.defaultCoding, onToggle = { BotDraft.defaultCoding = it }))
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                    com.geek.umbra.designsystem.UmbraSettingRowView(UmbraSettingRow("默认验收 Bot", sub = "秘书派验收活时优先交给它", toggle = BotDraft.defaultReview, onToggle = { BotDraft.defaultReview = it }))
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

/** Bot 自己的模型顺序页。页形照岗位链，但改动只写草稿；真正保存发生在 Bot 表单右上「保存」。 */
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
                            Text(EngineRules.positionalLabel(e, BotRules.pickerRole(BotDraft.kind)), color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("移除", color = c.dangerText, style = TextStyle(fontSize = 13.sp), modifier = Modifier.clickable { BotDraft.chain.removeAt(i) }.padding(8.dp))
                        }
                    }
                    if (BotDraft.chain.size < 4) {
                        if (BotDraft.chain.isNotEmpty()) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable { router.go(Route.EnginePicker(BotDraft.chain.size, BotRules.pickerRole(BotDraft.kind), true)) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            UmbraIcon(UmbraIconPaths.plus, c.muted, size = 16.dp); Spacer(Modifier.width(8.dp))
                            Text(if (BotDraft.chain.isEmpty()) "选一个模型" else "加一个备用", color = c.text, style = TextStyle(fontSize = 15.sp))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("最多 3 个备用。选好模型后回上一页点「保存」。", color = c.muted, style = TextStyle(fontSize = 12.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** 工作目录列表。Android 上本机型 Bot 可以在这里改目录（iOS 只读；派活单允许三端按平台能力取舍）。 */
@Composable
fun BotWorkspacePickerScreen() {
    val c = UmbraTheme.colors
    val rows by BotStore.workspaces.collectAsState()
    LaunchedEffect(Unit) { BotStore.loadWorkspaces() }
    UmbraScreen(title = "工作目录", onBack = { router.back() }) {
        item(key = "list") {
            UmbraGroupCard {
                if (rows.isEmpty()) Text("还没有工作区。先在电脑上建一个工作区。", color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                rows.forEachIndexed { i, ws ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                    Row(Modifier.fillMaxWidth().clickable { BotDraft.workspace = ws.id; router.back() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ws.name, color = c.text, style = TextStyle(fontSize = 15.sp))
                            Text(ws.dir ?: ws.description ?: "", color = c.muted, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (BotDraft.workspace == ws.id) UmbraIcon(UmbraIconPaths.check, c.orangeText, size = 17.dp)
                    }
                }
            }
        }
    }
}
