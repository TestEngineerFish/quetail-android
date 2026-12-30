// 秘书赋能 P1：S2 模型顺序、S1 模型选择器、S2b key 管理、S4 切换记录。
// 页面骨架统一 QuetailScreen；设置页的修改即时生效，没有整屏「保存」钮。
package com.geek.quetail.feature.engine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.Brand
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailDropdown
import com.geek.quetail.designsystem.QuetailDropdownItem
import com.geek.quetail.designsystem.QuetailEmptyState
import com.geek.quetail.designsystem.QuetailErrorStrip
import com.geek.quetail.designsystem.QuetailExtraIcons
import com.geek.quetail.designsystem.QuetailGroupCard
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailPrompt
import com.geek.quetail.designsystem.QuetailRevealSwipeRow
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSectionLabel
import com.geek.quetail.designsystem.QuetailSegment
import com.geek.quetail.designsystem.QuetailSegmentedControl
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailSettingRowView
import com.geek.quetail.designsystem.QuetailSwipeAction
import com.geek.quetail.designsystem.QuetailTextField
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTone
import com.geek.quetail.designsystem.QuetailTopBarText
import com.geek.quetail.designsystem.settingSection
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.ApiResult
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val router get() = AppGraph.router

/** 链上每一项的菜单动作改完直接 PUT；409 表示别人改过，重拉后让用户再点一次。 */
private fun saveChain(scope: kotlinx.coroutines.CoroutineScope, keys: List<String>, role: String, conflictToast: String = uiStr(R.string.eng_conflict)) {
    scope.launch {
        when (val r = EngineStore.saveChain(keys, role)) {
            is ApiResult.Ok -> Unit
            is ApiResult.Err -> {
                if (r.status == 409 || r.code == "state_conflict") {
                    EngineStore.loadAll(role); router.showToast(conflictToast)
                } else router.showToast(r.detail ?: uiStr(R.string.eng_save_fail))
            }
        }
    }
}

/** 准入状态与冷却状态的行尾胶囊。状态必须图标 + 文字，不能只剩颜色。 */
@Composable
private fun EngineStatePill(e: EngineSummary) {
    val c = QuetailTheme.colors
    val cooling = e.coolingUntilMs != null && e.coolingUntilMs > System.currentTimeMillis()
    val (icon, text, tint) = when {
        cooling -> Triple(QuetailIconPaths.pauseCircle, uiStr(R.string.eng_cooling, timeHm(e.coolingUntilMs!!)), c.warningText)
        !e.available -> Triple(QuetailIconPaths.alertTriangle, uiStr(R.string.eng_unusable), c.warningText)
        e.admission.state == "passed" -> Triple(QuetailIconPaths.check, uiStr(R.string.eng_passed), c.success)
        else -> Triple(QuetailIconPaths.clock, uiStr(R.string.eng_unverified), c.muted)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        QuetailIcon(icon, tint, size = 13.dp); Spacer(Modifier.width(4.dp))
        Text(text, color = tint, style = TextStyle(fontSize = 12.sp), maxLines = 1)
    }
}

/** 显示名后加平台额度的倍率；服务端没有 rate 时不画。 */
private fun chainTitle(e: EngineSummary, role: String = "secretary"): String {
    val base = EngineRules.positionalLabel(e, role)
    return if (e.account.kind == "platform" && e.rate != null) uiStr(R.string.eng_rate, base, formatRate(e.rate)) else base
}

/** 倍率按服务端数值原样简化，1.0 显示 1，1.25 显示 1.25。 */
private fun formatRate(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString().trimEnd('0').trimEnd('.')

/** 链行内容。行首角色固定「指定 / 备用 N」，显示名不解析 key。 */
@Composable
private fun ChainRowContent(index: Int, e: EngineSummary, menuOpen: Boolean, onMenu: () -> Unit, onDismiss: () -> Unit, actions: List<Pair<String, () -> Unit>>, role: String) {
    val c = QuetailTheme.colors
    Box {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 62.dp).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (index == 0) uiStr(R.string.eng_primary) else uiStr(R.string.eng_backup, index), color = c.muted, style = TextStyle(fontSize = 13.sp), modifier = Modifier.width(52.dp))
            Column(Modifier.weight(1f)) {
                Text(chainTitle(e, role), color = c.text, style = TextStyle(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!e.available && e.unavailableReason.isNotEmpty()) {
                    Text(e.unavailableReason, color = c.warningText, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp), maxLines = 2)
                }
            }
            Spacer(Modifier.width(8.dp)); EngineStatePill(e); Spacer(Modifier.width(4.dp))
            Box(Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp).clickable(onClick = onMenu), contentAlignment = Alignment.Center) {
                QuetailIcon(QuetailExtraIcons.more, c.muted, size = 18.dp, contentDescription = uiStr(R.string.engine_more_actions))
            }
        }
        QuetailDropdown(menuOpen, onDismiss) {
            actions.forEach { (label, act) -> QuetailDropdownItem(label, danger = label == uiStr(R.string.s_2f752c00)) { onDismiss(); act() } }
        }
    }
}

/** S2：秘书与岗位的模型顺序页。页形相同；role 决定标题、说明和读写哪条链。 */
@Composable
fun EngineChainScreen(role: String = "secretary", includeRoleLinks: Boolean = role == "secretary") {
    val c = QuetailTheme.colors
    val chains by EngineStore.chains.collectAsState()
    val errors by EngineStore.errors.collectAsState()
    val bots by com.geek.quetail.feature.bot.BotStore.bots.collectAsState()
    val chain = chains[role]
    val error = errors[role]
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(role) { if (includeRoleLinks) { EngineStore.loadOverview(); com.geek.quetail.feature.bot.BotStore.load() } else EngineStore.loadAll(role, includeKeys = false) }
    val items = chain?.items.orEmpty()
    fun reload() {
        scope.launch {
            if (includeRoleLinks) EngineStore.loadOverview() else EngineStore.loadAll(role, includeKeys = false)
        }
    }
    fun replaceKeys(fn: (MutableList<String>) -> Unit) {
        val keys = items.map { it.key }.toMutableList(); fn(keys); saveChain(scope, keys, role)
    }
    QuetailScreen(
        title = if (role == "secretary") uiStr(R.string.me_model) else EngineRules.roleTitle(role), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; if (includeRoleLinks) EngineStore.loadOverview() else EngineStore.loadAll(role, includeKeys = false); refreshing = false } },
    ) {
        error?.takeIf { it.isNotEmpty() }?.let { err -> item(key = "err") { QuetailErrorStrip(err, action = uiStr(R.string.eng_retry) to { reload() }) } }
        item(key = "chain") {
            Column {
                QuetailSectionLabel(EngineRules.chainGroupTitle(role))
                Spacer(Modifier.height(6.dp))
                QuetailGroupCard {
                    if (items.isEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(uiStr(R.string.eng_no_primary), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.weight(1f))
                            Text(uiStr(R.string.duty_edit_flowPick), color = c.orangeText, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.clickable { router.go(Route.EnginePicker(0, role)) }.padding(8.dp))
                        }
                    }
                    items.forEachIndexed { i, e ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        var menu by remember(e.key) { mutableStateOf(false) }
                        val acts = mutableListOf<Pair<String, () -> Unit>>()
                        if (!e.available && e.unavailableReason.isNotEmpty()) acts += e.unavailableReason to {}
                        if (i != 0) acts += uiStr(R.string.eng_set_primary) to { replaceKeys { k -> val x = k.removeAt(i); k.add(0, x) } }
                        if (i > 0) acts += uiStr(R.string.eng_up) to { replaceKeys { k -> val x = k.removeAt(i); k.add(i - 1, x) } }
                        if (i < items.lastIndex) acts += uiStr(R.string.eng_down) to { replaceKeys { k -> val x = k.removeAt(i); k.add(i + 1, x) } }
                        acts += uiStr(R.string.eng_swap) to { router.go(Route.EnginePicker(i, role)) }
                        acts += uiStr(R.string.s_2f752c00) to { replaceKeys { k -> if (i < k.size) k.removeAt(i) } }
                        QuetailRevealSwipeRow(trailing = listOf(QuetailSwipeAction(uiStr(R.string.s_2f752c00), QuetailIconPaths.trash, c.danger) {
                            replaceKeys { k -> if (i < k.size) k.removeAt(i) }
                        }), resetKey = e.key + items.size) {
                            Box(Modifier.background(c.card).combinedClickable(onClick = {}, onLongClick = { menu = true })) {
                                ChainRowContent(i, e, menu, { menu = true }, { menu = false }, acts, role)
                            }
                        }
                    }
                    if (items.isNotEmpty() && items.size < 4) {
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable { router.go(Route.EnginePicker(items.size, role)) }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QuetailIcon(QuetailIconPaths.plus, c.muted, size = 16.dp); Spacer(Modifier.width(8.dp))
                            Text(uiStr(R.string.eng_add_backup), color = c.text, style = TextStyle(fontSize = 15.sp))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val footers = EngineRules.chainFooters(role)
                Text(footers.first, color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
                val second = if (role == "secretary") uiStr(R.string.eng_default_hint, Brand.displayName) + if (items.size >= 4) uiStr(R.string.eng_max_backup) else "" else footers.second
                if (second.isNotEmpty()) Text(second, color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        if (includeRoleLinks) {
            // P3：岗位链迁移成内置 Bot，S12 不再直接出「编码 / 验收」两条链；切换只留聊天系统行与任务时间线。
            settingSection("roles", null, listOf(
                QuetailSettingRow(uiStr(R.string.eng_bot_mgmt), sub = bots.orEmpty().size.let { if (it > 0) uiStr(R.string.eng_bot_count, it) else uiStr(R.string.eng_no_bots) }, chevron = true, action = { router.go(Route.BotList) }),
            ))
            settingSection("links", null, listOf(
                QuetailSettingRow(uiStr(R.string.eng_keys), chevron = true, action = { router.go(Route.EngineKeys) }),
            ))
        }
    }
}

/** S1 里四行只读信息。付款、数据发往由服务端结构化字段给出，客户端不编。 */
@Composable
private fun EngineInfoRows(e: EngineSummary?, role: String) {
    val c = QuetailTheme.colors
    val payer = when {
        e?.account?.kind == "platform" -> uiStr(R.string.eng_platform_quota)
        e?.account?.kind == "key" -> uiStr(R.string.eng_your_key)
        e?.account?.kind == "device" -> uiStr(R.string.eng_sub_hint, e.source.label.ifEmpty { e.source.id }, e.source.label.ifEmpty { e.source.id })
        else -> "—"
    }
    QuetailGroupCard {
        listOf(
            uiStr(R.string.eng_capable) to (e?.let { EngineRules.capabilityCopy(it.channel) } ?: "—"),
            uiStr(R.string.eng_payment) to payer,
            uiStr(R.string.eng_data_to) to (e?.dataTo?.ifEmpty { null } ?: "—"),
            uiStr(R.string.eng_admission) to (e?.let { EngineRules.admissionCopy(it.admission.state, it.admission.checkedAtMs) } ?: "—"),
        ).forEachIndexed { i, (k, v) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
                Text(k, color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.width(78.dp))
                Column(Modifier.weight(1f)) {
                    Text(v, color = c.text, style = TextStyle(fontSize = 14.sp))
                    if (i == 0) e?.let { EngineRules.capabilityHint(it.channel, role, Brand.displayName) }?.let {
                        Text(it, color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
                    }
                }
            }
        }
    }
}

/** 目录里所有本机程序摘要。P2 附录没写字段名：优先读 `local_agents`，同时宽容地接受误放在 platform/keys 里的 local_agent。 */
private fun localEnginesOf(catalog: EngineCatalog?): List<EngineSummary> {
    val all = (catalog?.localAgents.orEmpty() + catalog?.platform.orEmpty() + catalog?.keys.orEmpty().flatMap { it.models }).filter { it.channel == "local_agent" }
    return all.distinctBy { it.key }
}

/** S1：选择模型。秘书只有 API 两段；编码 / 验收按服务端 channels 增加「这台电脑上的程序」。 */
@Composable
fun EnginePickerScreen(slot: Int, role: String = "secretary", botDraft: Boolean = false) {
    val c = QuetailTheme.colors
    val catalogs by EngineStore.catalogs.collectAsState()
    val chains by EngineStore.chains.collectAsState()
    val catalog = catalogs[role]
    val chain = chains[role]
    val scope = rememberCoroutineScope()
    var channelId by remember { mutableStateOf("platform") }
    var selectedKeyId by remember { mutableStateOf<String?>(null) }
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var selectedEngine by remember { mutableStateOf<EngineSummary?>(null) }
    var manualModel by remember { mutableStateOf("") }
    var probing by remember { mutableStateOf(false) }
    var probeError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(role) { EngineStore.loadAll(role, includeKeys = role == "secretary") }
    val platform = catalog?.platform.orEmpty().filter { it.channel != "local_agent" }
    val keys = catalog?.keys.orEmpty()
    val localGroups = EngineRules.localGroups(localEnginesOf(catalog).let { l ->
        if (!botDraft) l else com.geek.quetail.feature.bot.BotDraft.deviceId.let { did -> if (did == null) emptyList() else l.filter { it.account.id == did } }
    })
    val channelOptions = remember(catalog, role) {
        val raw = EngineRules.catalogChannels(role, catalog?.channels.orEmpty())
        buildList {
            if ("api" in raw) { add("platform" to uiStr(R.string.eng_src_platform, Brand.displayName)); add("key" to uiStr(R.string.eng_src_ownkey)) }
            if ("local_agent" in raw) add("local" to uiStr(R.string.eng_src_local))
        }
    }
    LaunchedEffect(channelOptions) {
        if (channelOptions.isNotEmpty() && channelOptions.none { it.first == channelId }) channelId = channelOptions.first().first
    }
    val channelIndex = channelOptions.indexOfFirst { it.first == channelId }.coerceAtLeast(0)
    val key = keys.firstOrNull { it.id == selectedKeyId } ?: keys.firstOrNull()
    val group = localGroups.firstOrNull { it.id == selectedGroupId } ?: localGroups.firstOrNull()
    val keyModels = key?.models.orEmpty().filter { it.channel != "local_agent" }
    val shownModels = when (channelId) {
        "platform" -> platform
        "key" -> keyModels
        else -> group?.models.orEmpty()
    }
    val manualChosen = if (channelId == "key" && key?.manual == true && manualModel.isNotBlank() && key != null) {
        // 手填模型先有本地临时摘要；准入测试通过后服务端回正式 key，再进链。
        EngineSummary(
            key = "api:${key.source}/${manualModel.trim()}@key:${key.id}", channel = "api",
            source = EngineSource(key.source, key.source), model = EngineModel(manualModel.trim(), manualModel.trim()),
            account = EngineAccount(kind = "key", id = key.id, label = key.label, last4 = key.last4),
            payer = "user_key", dataTo = key.source, admission = EngineAdmission("unverified"), available = true,
        )
    } else null
    val chosen = manualChosen ?: selectedEngine ?: shownModels.firstOrNull()
    val canPick = chosen != null && EngineRules.canChoose(chosen, role)
    fun choose() {
        val e = chosen ?: return
        if (botDraft) {
            // Bot 的链还不是服务端资源：先写进跨页草稿，回 Bot 表单点「创建 / 保存」才 POST/PATCH /bots。
            // 本机 Bot：工作目录是 Bot 级字段，本机程序直接进链，不再逐项挑目录。
            if (slot < com.geek.quetail.feature.bot.BotDraft.chain.size) com.geek.quetail.feature.bot.BotDraft.chain[slot] = e
            else com.geek.quetail.feature.bot.BotDraft.chain.add(e)
            router.back()
            return
        }
        val cur = chain?.items.orEmpty().map { it.key }.toMutableList()
        if (slot < cur.size) cur[slot] = e.key else cur.add(e.key)
        scope.launch {
            when (val r = EngineStore.saveChain(cur, role)) {
                is ApiResult.Ok -> router.back()
                is ApiResult.Err -> {
                    if (r.status == 409 || r.code == "state_conflict") { EngineStore.loadAll(role); router.showToast(uiStr(R.string.eng_conflict)) }
                    else router.showToast(r.detail ?: uiStr(R.string.eng_save_fail))
                }
            }
        }
    }
    QuetailScreen(
        title = uiStr(R.string.eng_pick_model), onBack = { router.back() },
        actions = { QuetailTopBarText(uiStr(R.string.eng_use), { choose() }, enabled = canPick, strong = true) },
    ) {
        item(key = "channel") {
            Column {
                QuetailSectionLabel(uiStr(R.string.eng_how))
                Spacer(Modifier.height(6.dp))
                if (channelOptions.isNotEmpty()) {
                    QuetailSegmentedControl(channelOptions.map { QuetailSegment(it.second) }, channelIndex, onSelect = {
                        channelId = channelOptions[it].first; selectedEngine = null
                    })
                }
            }
        }
        item(key = "sources") {
            Column {
                QuetailSectionLabel(uiStr(R.string.duty_flow_runSource))
                Spacer(Modifier.height(6.dp))
                QuetailGroupCard {
                    when (channelId) {
                        "platform" -> {
                            if (platform.isEmpty()) Text(uiStr(R.string.eng_no_models), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                            platform.forEachIndexed { i, e ->
                                if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                                PickerSourceRow(e.source.label.ifEmpty { e.source.id }, if (e.available) null else e.unavailableReason, chosen?.key == e.key, e.available) { selectedEngine = e }
                            }
                        }
                        "key" -> {
                            if (keys.isEmpty()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(uiStr(R.string.eng_no_keys), color = c.muted, style = TextStyle(fontSize = 14.sp))
                                    Text(uiStr(R.string.eng_go_connect), color = c.orangeText, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.clickable { router.go(Route.EngineKeyConnect) })
                                }
                            }
                            keys.forEachIndexed { i, k ->
                                if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                                PickerSourceRow(k.label.ifEmpty { k.source }, if (k.status == "ok") null else k.statusReason.ifEmpty { uiStr(R.string.eng_untested) }, key?.id == k.id, k.status != "invalid") {
                                    selectedKeyId = k.id; selectedEngine = null
                                }
                            }
                            // S1 修正：key 卡片后固定「＋ 连接一把 key」，不用先退出去找设置
                            if (keys.isNotEmpty()) {
                                Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                                Row(Modifier.fillMaxWidth().clickable { router.go(Route.EngineKeyConnect) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    QuetailIcon(QuetailIconPaths.plus, c.muted, size = 15.dp); Spacer(Modifier.width(8.dp))
                                    Text(uiStr(R.string.eng_connect_key), color = c.text, style = TextStyle(fontSize = 14.5.sp))
                                }
                            }
                        }
                        else -> {
                            if (localGroups.isEmpty()) Text(uiStr(R.string.eng_no_local), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                            localGroups.forEachIndexed { i, g ->
                                if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                                PickerSourceRow(
                                    g.title,
                                    if (g.available) listOfNotNull(g.device, uiStr(R.string.eng_logged_in)).joinToString(" · ") else listOfNotNull(g.device, g.reason.ifEmpty { null }).joinToString(" · ").ifEmpty { uiStr(R.string.eng_unusable) },
                                    group?.id == g.id,
                                    g.available,
                                    warning = !g.available,
                                ) {
                                    selectedGroupId = g.id; selectedEngine = null
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "models") {
            Column {
                QuetailSectionLabel(uiStr(R.string.me_model))
                Spacer(Modifier.height(6.dp))
                QuetailGroupCard {
                    if (shownModels.isEmpty()) Text(uiStr(R.string.eng_no_list), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    shownModels.forEachIndexed { i, e ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Row(Modifier.fillMaxWidth().clickable(enabled = e.available) { selectedEngine = e }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (chosen?.key == e.key) "◎" else "○", color = if (chosen?.key == e.key) c.orangeText else c.faint, style = TextStyle(fontSize = 15.sp))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.model.label.ifEmpty { e.model.id }, color = if (e.available) c.text else c.faint, style = TextStyle(fontSize = 15.sp))
                                if (!e.available && e.unavailableReason.isNotEmpty()) Text(e.unavailableReason, color = c.warningText, style = TextStyle(fontSize = 12.sp))
                            }
                            EngineStatePill(e)
                        }
                    }
                    if (channelId == "key" && key?.manual == true) {
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(uiStr(R.string.eng_manual), color = c.muted, style = TextStyle(fontSize = 13.sp))
                            QuetailTextField(manualModel, { manualModel = it }, placeholder = uiStr(R.string.eng_model_id), mono = true)
                        }
                    }
                }
            }
        }
        item(key = "probe") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (role == "secretary" && chosen != null && chosen.admission.state != "passed" && chosen.channel == "api") {
                    QuetailButton(if (probing) uiStr(R.string.eng_testing) else uiStr(R.string.eng_test), {
                        val keyId = chosen.account.id ?: return@QuetailButton
                        probing = true; probeError = null
                        scope.launch {
                            when (val r = EngineApi.probe(keyId, chosen.model.id)) {
                                is ApiResult.Ok -> {
                                    probing = false
                                    if (r.value.ok && r.value.engine.key.isNotEmpty()) selectedEngine = r.value.engine
                                    else probeError = r.value.reasons.firstOrNull() ?: uiStr(R.string.eng_not_admitted, Brand.displayName)
                                }
                                is ApiResult.Err -> { probing = false; probeError = r.detail ?: uiStr(R.string.eng_test_fail) }
                            }
                        }
                    }, kind = QuetailButtonKind.Secondary, enabled = !probing && chosen.account.kind == "key")
                    Text(uiStr(R.string.eng_not_admitted, Brand.displayName), color = c.muted, style = TextStyle(fontSize = 12.sp))
                }
                probeError?.let { QuetailErrorStrip(it, tone = QuetailTone.Warning) }
            }
        }
        item(key = "info") { EngineInfoRows(chosen, role) }
    }
}

/** 来源单选行。不可用置灰但保留原因，不隐藏。 */
@Composable
private fun PickerSourceRow(title: String, reason: String?, checked: Boolean, enabled: Boolean, warning: Boolean = true, onClick: () -> Unit) {
    val c = QuetailTheme.colors
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (checked) "◎" else "○", color = if (checked) c.orangeText else c.faint, style = TextStyle(fontSize = 15.sp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, color = if (enabled) c.text else c.faint, style = TextStyle(fontSize = 15.sp))
            if (!reason.isNullOrEmpty()) Text(reason, color = if (warning) c.warningText else c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
    }
}

/** S2b：已连接的 key。 */
@Composable
fun EngineKeysScreen() {
    val c = QuetailTheme.colors
    val keys by EngineStore.keys.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { EngineStore.refreshKeys() }
    fun remove(k: EngineKeyRow) {
        router.confirm(QuetailAlert(
            title = uiStr(R.string.eng_remove_key),
            message = uiStr(R.string.eng_remove_key_body, Brand.displayName),
            confirmLabel = uiStr(R.string.s_2f752c00), cancelLabel = uiStr(R.string.common_cancel), destructive = true,
        ) {
            scope.launch {
                when (val r = EngineApi.deleteKey(k.id)) {
                    is ApiResult.Ok -> { EngineStore.refreshKeys(); router.showToast(uiStr(R.string.eng_removed)) }
                    is ApiResult.Err -> router.showToast(r.detail ?: uiStr(R.string.eng_remove_fail))
                }
            }
        })
    }
    QuetailScreen(
        title = uiStr(R.string.eng_keys), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; EngineStore.refreshKeys(); refreshing = false } },
    ) {
        item(key = "keys") {
            Column {
                QuetailGroupCard {
                    if (keys.isEmpty()) Text(uiStr(R.string.eng_no_keys), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    keys.forEachIndexed { i, k ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                        var menu by remember(k.id) { mutableStateOf(false) }
                        QuetailRevealSwipeRow(trailing = listOf(QuetailSwipeAction(uiStr(R.string.s_2f752c00), QuetailIconPaths.trash, c.danger) { remove(k) }), resetKey = k.id) {
                            Box(Modifier.background(c.card).combinedClickable(onClick = {}, onLongClick = { menu = true })) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${k.source} · ${k.label}", color = c.text, style = TextStyle(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("····${k.last4}", color = c.muted, style = TextStyle(fontSize = 12.sp))
                                        if (k.statusReason.isNotEmpty()) Text(k.statusReason, color = c.warningText, style = TextStyle(fontSize = 12.sp))
                                    }
                                    if (k.status == "ok") {
                                        QuetailIcon(QuetailIconPaths.check, c.success, size = 13.dp); Spacer(Modifier.width(4.dp)); Text(uiStr(R.string.skills_available), color = c.success, style = TextStyle(fontSize = 12.sp))
                                    } else {
                                        QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 13.dp); Spacer(Modifier.width(4.dp)); Text(uiStr(R.string.eng_unusable), color = c.warningText, style = TextStyle(fontSize = 12.sp))
                                    }
                                    Box(Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp).clickable { menu = true }, contentAlignment = Alignment.Center) { QuetailIcon(QuetailExtraIcons.more, c.muted, size = 18.dp) }
                                }
                                QuetailDropdown(menu, { menu = false }) {
                                    QuetailDropdownItem(uiStr(R.string.eng_test_conn)) {
                                        menu = false
                                        scope.launch {
                                            when (val r = EngineApi.testKey(k.id)) {
                                                is ApiResult.Ok -> { router.showToast(uiStr(R.string.eng_conn_ok)); EngineStore.refreshKeys() }
                                                is ApiResult.Err -> router.showToast(r.detail ?: uiStr(R.string.eng_conn_bad))
                                            }
                                        }
                                    }
                                    QuetailDropdownItem(uiStr(R.string.s_4d913176)) {
                                        menu = false
                                        QuetailPrompt.present(uiStr(R.string.s_4d913176), uiStr(R.string.common_save), initial = k.label, allowEmpty = false, key = "rename-key-${k.id}", cancelLabel = uiStr(R.string.common_cancel)) { name ->
                                            scope.launch {
                                                when (val r = EngineApi.renameKey(k.id, name)) {
                                                    is ApiResult.Ok -> EngineStore.refreshKeys()
                                                    is ApiResult.Err -> router.showToast(r.detail ?: uiStr(R.string.eng_edit_fail))
                                                }
                                            }
                                        }
                                    }
                                    QuetailDropdownItem(uiStr(R.string.s_2f752c00), danger = true) { menu = false; remove(k) }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(uiStr(R.string.eng_key_hint, Brand.displayName), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), modifier = Modifier.padding(horizontal = 4.dp))
                Spacer(Modifier.height(12.dp))
                QuetailButton(uiStr(R.string.eng_add_key), { router.go(Route.EngineKeyConnect) }, kind = QuetailButtonKind.Secondary, icon = QuetailIconPaths.plus)
            }
        }
    }
}

/** 「连接一把 key」推入表单。key 明文只活在输入框状态和这一次 POST 里，不落盘、不回显、不进日志。 */
@Composable
fun EngineKeyConnectScreen() {
    val c = QuetailTheme.colors
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf<List<EngineConnectSource>>(emptyList()) }
    var source by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val (rows, err) = EngineApi.sources()
        sources = rows; if (source == null) source = rows.firstOrNull()?.id
        if (err != null && rows.isEmpty()) error = uiStr(R.string.eng_no_sources)
    }
    fun connect() {
        if (busy || source.isNullOrEmpty() || secret.isBlank()) return
        busy = true; error = null
        scope.launch {
            when (val r = EngineStore.addKey(source!!, label.trim(), secret)) {
                is ApiResult.Ok -> { secret = ""; busy = false; router.back(); router.showToast(uiStr(R.string.s_65fe35c4)) }
                is ApiResult.Err -> { busy = false; error = r.detail ?: if (r.offline) uiStr(R.string.eng_net_fail) else uiStr(R.string.eng_connect_fail) }
            }
        }
    }
    QuetailScreen(title = uiStr(R.string.eng_connect_key), onBack = { router.back() }) {
        item(key = "form") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                error?.let { QuetailErrorStrip(it, tone = QuetailTone.Warning, action = uiStr(R.string.eng_retry) to { connect() }) }
                Column {
                    QuetailSectionLabel(uiStr(R.string.duty_flow_runSource))
                    Spacer(Modifier.height(6.dp))
                    QuetailGroupCard {
                        sources.forEachIndexed { i, s ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.borderSoft))
                            PickerSourceRow(s.label.ifEmpty { s.id }, null, source == s.id, true) { source = s.id }
                        }
                        if (sources.isEmpty()) Text(uiStr(R.string.eng_loading_sources), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(14.dp))
                    }
                }
                Column {
                    QuetailSectionLabel(uiStr(R.string.reminder_place_name))
                    Spacer(Modifier.height(6.dp))
                    QuetailTextField(label, { label = it }, placeholder = uiStr(R.string.eng_label_hint))
                }
                Column {
                    QuetailSectionLabel("key")
                    Spacer(Modifier.height(6.dp))
                    QuetailTextField(secret, { secret = it }, placeholder = uiStr(R.string.eng_paste_key), mono = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    Spacer(Modifier.height(6.dp))
                    Text(uiStr(R.string.eng_paste_hint, Brand.displayName), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuetailButton(uiStr(R.string.common_cancel), { router.back() }, Modifier.weight(1f), kind = QuetailButtonKind.Secondary)
                    QuetailButton(if (busy) uiStr(R.string.eng_connecting) else uiStr(R.string.me_connection), { connect() }, Modifier.weight(1f), enabled = !busy && secret.isNotBlank() && !source.isNullOrEmpty())
                }
            }
        }
    }
}

/** S4：切换记录。按日分组、两行字、原因胶囊，任务行可点。 */
@Composable
fun EngineSwitchesScreen(focus: String?) {
    val c = QuetailTheme.colors
    val rows by EngineStore.switches.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(Unit) { EngineStore.loadSwitches() }
    LaunchedEffect(rows, focus) {
        val i = rows.indexOfFirst { it.id == focus }
        if (i >= 0) listState.scrollToItem(i)
    }
    QuetailScreen(
        title = uiStr(R.string.eng_switch_log), onBack = { router.back() }, refreshing = refreshing, listState = listState,
        onRefresh = { scope.launch { refreshing = true; EngineStore.loadSwitches(); refreshing = false } },
    ) {
        if (rows.isEmpty() && !refreshing) item(key = "empty") { QuetailEmptyState(QuetailIconPaths.clock, uiStr(R.string.eng_no_switches)) }
        var lastDay = ""
        rows.forEach { r ->
            val day = dayLabel(r.atMs)
            if (day != lastDay) {
                lastDay = day
                item(key = "day-$day") { QuetailSectionLabel(day) }
            }
            item(key = r.id.ifEmpty { "${r.atMs}-${r.reasonKind}" }) { SwitchRow(r, focus == r.id) }
        }
    }
}

/** 一条切换记录：上时间 + 原因胶囊，下从 → 到；任务来源带入口。 */
@Composable
private fun SwitchRow(r: EngineSwitchRow, focused: Boolean) {
    val c = QuetailTheme.colors
    val to = r.to?.let { EngineRules.label(it) } ?: uiStr(R.string.eng_all_down)
    val reason = EngineRules.reasonLabel(r.reasonKind) ?: r.reasonText.ifEmpty { r.reasonKind }
    val warn = r.reasonKind == "exhausted"
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)
            .then(if (focused) Modifier.border(1.dp, c.orange, RoundedCornerShape(12.dp)) else Modifier)
            .then(if (r.task != null) Modifier.clickable { router.go(Route.TaskDetail(r.task.id)) } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(timeHm(r.atMs), color = c.muted, style = TextStyle(fontSize = 12.5.sp))
            Spacer(Modifier.width(8.dp))
            Row(Modifier.clip(RoundedCornerShape(20.dp)).background(if (warn) c.warningSoft else c.chip).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (warn) { QuetailIcon(QuetailIconPaths.pauseCircle, c.warningText, size = 11.dp); Spacer(Modifier.width(3.dp)) }
                Text(reason, color = if (warn) c.warningText else c.muted, style = TextStyle(fontSize = 11.5.sp))
            }
            Spacer(Modifier.weight(1f))
            r.task?.let { Text(uiStr(R.string.eng_task, it.name), color = c.muted, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(EngineRules.label(r.from), color = c.text, style = TextStyle(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp)); QuetailIcon(QuetailIconPaths.arrowRight, c.muted, size = 14.dp); Spacer(Modifier.width(6.dp))
            Text(to, color = c.text, style = TextStyle(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            r.task?.let { Spacer(Modifier.weight(1f)); QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 15.dp) }
        }
    }
}

/** 时间只显示 HH:mm；切换记录是同一天分组里的点。 */
private fun timeHm(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

/** 日分组：今天 / 昨天 / 12 月 6 日。 */
private fun dayLabel(ms: Long): String {
    val now = Calendar.getInstance()
    val d = Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = { a: Calendar, b: Calendar -> a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) }
    if (sameDay(now, d)) return uiStr(R.string.picker_today)
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (sameDay(now, d)) return uiStr(R.string.time_yesterday)
    return SimpleDateFormat(uiStr(R.string.eng_date_fmt), Locale.getDefault()).format(Date(ms))
}
