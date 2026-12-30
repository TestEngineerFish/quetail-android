// 记忆模块的页面入口（函数签名不改，分发表在调）。样式照设计侧《批次 237 · 记忆 iOS》，对照 iOS Features/Me/MemoryViews.swift：
//   列表 meMemory：第一组「告诉秘书要记住什么」（橙字，点开弹层）+「从其他 AI 导入」；满 200 条那句落在这一组；
//                  「生成与读取」三个开关；你 / 话题 / 领域 / 人物（组头带条数）；底部「N / 200 条」；右上「+」新建、⋯ 只有全部清空。
//   告诉秘书 = 弹层（取消 / 发送）。**发送后弹层立刻关**，那一行就地变「转圈 + 整理中… + 原话」。
//   详情 meMemoryItem(id)：大字标题 +「分类 · 最后更新」、一句话一张卡、「详情 · N 条」；右上「编辑」+ ⋯ 删除 / 清空。
//   编辑 meMemoryEdit(id, kind)：冲突卡在最上面；新建时顶上分段选分类；偏好 / 档案标题与一句话只读。kind == "import" 是导入页。
package com.geek.quetail.feature.memory

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.app.Brand
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailColorScheme
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailErrorCard
import com.geek.quetail.designsystem.QuetailErrorStrip
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailMenuItem
import com.geek.quetail.designsystem.QuetailMoreMenu
import com.geek.quetail.designsystem.QuetailPhaseFailedCard
import com.geek.quetail.designsystem.QuetailRowDivider
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailScreenPhase
import com.geek.quetail.designsystem.QuetailSegment
import com.geek.quetail.designsystem.QuetailSegmentedControl
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailSkeleton
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTone
import com.geek.quetail.designsystem.QuetailTopBarIcon
import com.geek.quetail.designsystem.QuetailTopBarText
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.designsystem.settingSection
import com.geek.quetail.feature.me.copyPlainText
import com.geek.quetail.feature.me.footnoteItem
import com.geek.quetail.feature.me.meInputShape
import com.geek.quetail.feature.me.MeRow
import com.geek.quetail.feature.me.meSection
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.navigation.QuetailSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

private val router get() = AppGraph.router

/** 告诉秘书 / 看改了哪条那句吐司：有改动的第一条就带「看改了哪条」。 */
private fun toastWithJump(msg: String, first: String?) {
    if (first != null) router.showToast(msg, uiStr(R.string.mem_diff)) { router.go(Route.MeMemoryItem(first)) }
    else router.showToast(msg)
}

// MARK: - 列表

@Composable
fun MemoryScreen() {
    val c = QuetailTheme.colors
    val items by MemoryStore.items.collectAsState()
    val failed by MemoryStore.loadFailed.collectAsState()
    val switches by MemoryStore.switches.collectAsState()
    val telling by MemoryStore.telling.collectAsState()
    val fullNote by MemoryStore.fullNote.collectAsState()
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { MemoryStore.load() }
    val count = items?.size ?: 0
    val retry: () -> Unit = { scope.launch { MemoryStore.load() } }
    val offline by AppGraph.http.offline.collectAsState()
    // 首屏三态走公共判据：一份都没读到时，还在读 → 骨架，读失败 → 错误卡；手里有一份就画它（读失败那条另说，见下）。
    val phase = QuetailScreenPhase.resolve(hasContent = items != null, loading = !failed, loadedOnce = false, offline = offline)

    QuetailScreen(
        title = uiStr(R.string.me_memory), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; MemoryStore.load(); refreshing = false } },
        actions = {
            // 新建走右上「+」（237：列表里不放三行「新建话题 / 领域 / 人物」）；满 200 禁用。
            QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.s_8b48e7ee), { router.go(Route.MeMemoryEdit(null, "topic")) }, tint = c.orangeText, enabled = count < 200)
            if (items != null) QuetailMoreMenu(listOf(QuetailMenuItem(uiStr(R.string.mem_clear_all), danger = true) { askClearAll(count) }))
        },
    ) {
        val list = items
        if (list != null && failed) {
            // 读失败但手里有上次那份：照画，顶上说清楚这不是最新的（quetail-ios#86 ②）。
            item("stale") { QuetailErrorStrip(uiStr(R.string.mem_stale), tone = QuetailTone.Warning, action = AppGraph.context.getString(R.string.state_retry) to retry) }
        }
        when (phase) {
            QuetailScreenPhase.Skeleton -> { item("state") { QuetailSkeleton() }; return@QuetailScreen }
            is QuetailScreenPhase.Failed -> { item("state") { QuetailPhaseFailedCard(phase.offline, retry, title = uiStr(R.string.mem_load_fail)) }; return@QuetailScreen }
            is QuetailScreenPhase.Content -> Unit
        }
        if (list == null) return@QuetailScreen
        // 第一组：让秘书去改记忆的两件事。
        val first = buildList {
            val t = telling
            if (t != null) add(QuetailSettingRow(uiStr(R.string.s_5df7401a), sub = "「$t」", value = "", valueIcon = QuetailIconPaths.spinnerArc, valueIconSpins = true, tint = c.muted))
            else add(QuetailSettingRow(uiStr(R.string.mem_tell), tint = c.orangeText, action = { presentTell() }))
            add(QuetailSettingRow(uiStr(R.string.mem_import), chevron = true, action = { router.go(Route.MeMemoryEdit(null, "import")) }))
        }
        when (val n = MemoryStore.fullNoteShown(list, fullNote)) {
            FullNote.Tell -> settingSection("first", null, first, footer = MemoryRules.FULL_TEXT, footerTone = QuetailTone.Danger)
            is FullNote.Imported -> settingSection("first", null, first, footer = MemoryRules.importFullText(n.skipped), footerTone = QuetailTone.Warning)
            null -> settingSection("first", null, first)
        }
        switches?.let { sw ->
            fun row(key: String, label: String) = QuetailSettingRow(label, toggle = sw[key] ?: false, onToggle = {
                AppGraph.scope.launch { if (!MemoryStore.flip(key)) router.showToast(uiStr(R.string.mem_toggle_fail)) }
            })
            settingSection("switches", uiStr(R.string.mem_gen), listOf(
                row(MemoryRules.KEY_GENERATE, uiStr(R.string.mem_gen_from_chat)),
                row(MemoryRules.KEY_SEARCH_CHATS, uiStr(R.string.mem_search_history)),
                row(MemoryRules.KEY_SENSITIVE, uiStr(R.string.mem_sensitive)),
            ), footer = uiStr(R.string.mem_sensitive_sub))
        }
        val now = Instant.now()
        MemoryRules.grouped(list).forEach { (label, group) ->
            settingSection("g-$label", label, group.map { m ->
                val empty = MemoryRules.isEmpty(m)
                QuetailSettingRow(m.title, sub = if (empty) uiStr(R.string.mem_empty) else m.summary.ifEmpty { null },
                    value = MemoryRules.updatedText(m.updated_at, now).ifEmpty { null }, chevron = true,
                    action = { router.go(Route.MeMemoryItem(m.id)) })
            }, headerCount = group.size)
        }
        footnoteItem(uiStr(R.string.mem_count, count))
    }
}

private fun askClearAll(count: Int) {
    router.confirm(QuetailAlert(
        title = uiStr(R.string.mem_clear_title, count),
        message = uiStr(R.string.mem_clear_body),
        confirmLabel = uiStr(R.string.mem_clear_all), destructive = true,
    ) {
        AppGraph.scope.launch {
            val r = MemoryApi.clear()
            if (r is MemoryWrite.Failed) { router.showToast(r.say); return@launch }
            MemoryStore.absorb(r)
            router.showToast(uiStr(R.string.mem_cleared))
        }
    })
}

/** 「告诉秘书」弹层：取消 / 发送，大输入框自动聚焦；发送后弹层立刻关，结果回列表等。 */
private fun presentTell() {
    // quetail-android#45：大输入框是最高危的丢内容路径 —— 150 高的多行，写一段话被返回收掉最疼。
    val hold = mutableStateOf("")
    router.present(QuetailSheet("memory-tell", isDirty = { hold.value.isNotBlank() }) { dismiss ->
        val c = QuetailTheme.colors
        var text by hold
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(120); runCatching { focus.requestFocus() } }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QuetailTopBarText(uiStr(R.string.common_cancel), dismiss)
                Text(uiStr(R.string.s_a1aff0a5), color = c.text, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
                QuetailTopBarText(uiStr(R.string.operate_locate_sendFeedback), {
                    val t = text.trim()
                    dismiss()
                    MemoryStore.tell(t, ::toastWithJump)
                }, enabled = text.isNotBlank(), strong = true)
            }
            Spacer(Modifier.height(6.dp))
            MemoryEditor(text, { text = it }, "", c, minHeight = 150, modifier = Modifier.focusRequester(focus))
            Spacer(Modifier.height(8.dp))
            Text(uiStr(R.string.s_06062677),
                color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp), modifier = Modifier.padding(horizontal = 4.dp))
        }
    })
}

// MARK: - 详情

@Composable
fun MemoryItemScreen(id: String) {
    val c = QuetailTheme.colors
    val items by MemoryStore.items.collectAsState()
    val m = items?.firstOrNull { it.id == id }
    QuetailScreen(
        title = "", onBack = { router.back() },
        actions = {
            if (m != null) {
                QuetailTopBarText(uiStr(R.string.insp_edit), { router.go(Route.MeMemoryEdit(m.id, m.kind)) }, strong = true)
                val fixed = MemoryRules.isFixed(m.kind)
                QuetailMoreMenu(listOf(QuetailMenuItem(if (fixed) uiStr(R.string.mem_clear_one, m.title) else uiStr(R.string.mem_delete_one, m.title), danger = true) { askDelete(m) }))
            }
        },
    ) {
        if (m == null) {
            // 被删了 / 列表还没读到：说一句，不画空架子。
            item("gone") { Text(uiStr(R.string.s_fd99ade2), color = c.muted, style = TextStyle(fontSize = 14.sp), modifier = Modifier.padding(horizontal = 4.dp)) }
            return@QuetailScreen
        }
        item("head") {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(m.title, color = c.text, style = TextStyle(fontSize = 26.sp, fontWeight = QuetailType.weight650, lineHeight = 32.sp))
                Text(uiStr(R.string.mem_row_sub, MemoryRules.groupLabel(m.kind), MemoryRules.agoText(m.updated_at, Instant.now())), color = c.muted, style = TextStyle(fontSize = 13.sp))
            }
        }
        val lines = MemoryRules.bodyLines(m.body)
        // 一句话一张卡。
        meSection("summary", null, listOf(MeRow(QuetailSettingRow(m.summary.ifEmpty { uiStr(R.string.mem_empty) }, tint = if (m.summary.isEmpty()) c.faint else null))))
        // 「详情 · N 条」一条一行（长的折行，不截断）。
        meSection("lines", uiStr(R.string.mem_detail_count, lines.size),
            if (lines.isEmpty()) listOf(MeRow(QuetailSettingRow(uiStr(R.string.mem_empty_hint), tint = c.muted)))
            else lines.map { MeRow(QuetailSettingRow(it)) })
    }
}

private fun askDelete(m: MemoryItemDTO) {
    val fixed = MemoryRules.isFixed(m.kind)
    router.confirm(QuetailAlert(
        title = if (fixed) uiStr(R.string.mem_clear_q, m.title) else uiStr(R.string.mem_delete_q, m.title),
        message = if (fixed) uiStr(R.string.mem_clear_one_body) else uiStr(R.string.duty_edit_deleteBody),
        confirmLabel = if (fixed) uiStr(R.string.presence_clearOk) else uiStr(R.string.chat_menu_delete), destructive = true,
    ) {
        AppGraph.scope.launch {
            val r = MemoryApi.delete(m.id)
            if (r is MemoryWrite.Failed) { router.showToast(r.say); return@launch }
            MemoryStore.load()
            if (!fixed) router.back(ifShowing = Route.MeMemoryItem(m.id))
        }
    })
}

// MARK: - 编辑 / 新建 / 导入

/** 导入上限 20,000 字（iOS MemoryViews.swift:376）。 */
private const val IMPORT_MAX = 20_000

@Composable
fun MemoryEditScreen(id: String?, kind: String) {
    val c = QuetailTheme.colors
    val items by MemoryStore.items.collectAsState()
    val isImport = kind == "import"
    val editing = id?.let { i -> items?.firstOrNull { it.id == i } }
    var title by rememberSaveable { mutableStateOf("") }
    var summary by rememberSaveable { mutableStateOf("") }
    var bodyText by rememberSaveable { mutableStateOf("") }
    var newKind by rememberSaveable { mutableStateOf(if (MemoryRules.freeKinds.any { it.first == kind }) kind else "topic") }
    // 开始编辑时那条的 updated_at（编辑期间秘书改过 → 服务端回冲突）。
    var base by rememberSaveable { mutableStateOf<String?>(null) }
    // 409 memory_changed 带回的现在那份：非 null 时最上面出「被更新过」卡，让他选。
    var conflict by remember { mutableStateOf<MemoryItemDTO?>(null) }
    var busy by remember { mutableStateOf(false) }
    var importPrompt by remember { mutableStateOf<String?>(null) }
    // 只在第一次出现时灌入（返回再进来不冲掉改到一半的字）。
    var seeded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(editing?.id) {
        if (!seeded) {
            editing?.let { title = it.title; summary = it.summary; bodyText = it.body; base = it.updated_at }
            if (editing != null || id == null) seeded = true
        }
    }
    LaunchedEffect(isImport) { if (isImport) importPrompt = MemoryApi.importPrompt() }

    val fixed = MemoryRules.isFixed(editing?.kind ?: kind)
    val over = isImport && bodyText.length > IMPORT_MAX
    // 带 id 进来却没灌进那一条（列表被清了 / 换了账号 / 还没读到）：保存等于拿空标题去盖那个 id —— 不给点（quetail-ios#86）。
    val canSubmit = when {
        busy -> false
        isImport -> bodyText.isNotBlank() && !over
        id != null && base == null -> false
        else -> true
    }
    val navTitle = if (isImport) uiStr(R.string.s_60e2bcad) else if (editing != null) uiStr(R.string.insp_edit) else uiStr(R.string.mem_new)

    fun submit() {
        if (!canSubmit) {
            if (isImport && bodyText.isBlank()) router.showToast(uiStr(R.string.mem_import_first))
            return
        }
        if (!isImport && !fixed && title.isBlank()) { router.showToast(uiStr(R.string.mem_title_required)); return }
        busy = true
        AppGraph.scope.launch {
            val r = when {
                isImport -> { MemoryStore.fullNote.value = null; MemoryApi.import(bodyText.trim()) }
                id != null -> MemoryApi.update(id, if (fixed) null else title, if (fixed) null else summary, bodyText, base)
                else -> MemoryApi.create(newKind, title, summary, bodyText)
            }
            busy = false
            when (r) {
                is MemoryWrite.Ok -> {
                    MemoryStore.absorb(r)
                    router.back(ifShowing = Route.MeMemoryEdit(id, kind))
                    if (isImport) {
                        // 238：满了那句落在列表第一组组脚；改了几条照常吐司（带「看改了哪条」），N = 0 不出吐司。
                        if (r.full) MemoryStore.fullNote.value = FullNote.Imported(r.skipped)
                        val n = r.changed
                        if (n != null && n > 0) toastWithJump(MemoryRules.importedText(n), r.firstChanged)
                        else if (!r.full) router.showToast(MemoryRules.importedText(0))
                    } else router.showToast(uiStr(R.string.duty_edit_saved))
                }
                is MemoryWrite.Conflict -> conflict = r.current
                is MemoryWrite.Failed -> router.showToast(r.say)
            }
        }
    }

    QuetailScreen(
        title = navTitle, onBack = { router.back() },
        actions = { QuetailTopBarText(if (busy) uiStr(R.string.s_5df7401a) else if (isImport) uiStr(R.string.s_60e2bcad) else uiStr(R.string.common_save), { submit() }, enabled = canSubmit, strong = true) },
    ) {
        item("form") {
            Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp5)) {
                conflict?.let { cur ->
                    QuetailErrorCard(
                        title = uiStr(R.string.mem_conflict),
                        body = MemoryRules.changedText(cur.source, cur.updated_at),
                        tone = QuetailTone.Warning,
                        actions = listOf(
                            uiStr(R.string.mem_load_new) to { title = cur.title; summary = cur.summary; bodyText = cur.body; base = cur.updated_at; conflict = null },
                            uiStr(R.string.mem_overwrite) to {
                                router.confirm(QuetailAlert(
                                    title = uiStr(R.string.mem_overwrite_q), message = uiStr(R.string.mem_overwrite_body),
                                    confirmLabel = uiStr(R.string.mem_overwrite_action), destructive = true,
                                ) { base = cur.updated_at; conflict = null; submit() })
                            },
                        ),
                    )
                }
                if (isImport) {
                    Note(uiStr(R.string.mem_import_intro))
                    Field(uiStr(R.string.mem_import_step1)) {
                        Column(Modifier.meInputShape(c)) {
                            Text(importPrompt ?: uiStr(R.string.mem_loading_prompt), color = if (importPrompt == null) c.faint else c.text,
                                style = TextStyle(fontSize = 14.sp, lineHeight = 22.sp), modifier = Modifier.fillMaxWidth().padding(14.dp))
                            QuetailRowDivider()
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = QuetailDimens.tapMin)
                                    .clickable(enabled = importPrompt != null, role = Role.Button) { importPrompt?.let { copyPlainText(it); router.showToast(uiStr(R.string.chat_copied)) } },
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val tint = if (importPrompt == null) c.faint else c.orangeText
                                QuetailIcon(QuetailIconPaths.copy, tint, size = 16.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(uiStr(R.string.s_57459c07), color = tint, style = TextStyle(fontSize = 15.sp))
                            }
                        }
                    }
                    Field(uiStr(R.string.mem_import_step2)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MemoryEditor(bodyText, { bodyText = it }, uiStr(R.string.mem_import_hint), c, minHeight = 160, error = over, enabled = !busy)
                            Row {
                                Text(if (over) uiStr(R.string.mem_too_long, bodyText.length - IMPORT_MAX) else if (busy) uiStr(R.string.s_6cf5ff9f) else "",
                                    color = if (over) c.dangerText else c.faint, style = TextStyle(fontSize = 13.sp), modifier = Modifier.weight(1f))
                                Text("${bodyText.length} / 20,000", color = if (over) c.dangerText else c.faint,
                                    style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace))
                            }
                        }
                    }
                } else {
                    if (editing == null) {
                        val idx = MemoryRules.freeKinds.indexOfFirst { it.first == newKind }.coerceAtLeast(0)
                        QuetailSegmentedControl(MemoryRules.freeKinds.map { QuetailSegment(it.second) }, idx, { newKind = MemoryRules.freeKinds[it].first })
                    }
                    if (fixed) {
                        Field(uiStr(R.string.mem_title_label)) {
                            Column(Modifier.fillMaxWidth().meInputShape(c).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(title, color = c.text, style = TextStyle(fontSize = 15.sp))
                                Text(summary, color = c.muted, style = TextStyle(fontSize = 13.sp))
                            }
                        }
                        Note(uiStr(R.string.mem_pinned))
                    } else {
                        Field(uiStr(R.string.mem_title)) { MemoryLine(title, { title = it }, uiStr(R.string.mem_title_eg, Brand.displayName), c) }
                        Field(uiStr(R.string.mem_oneline)) { MemoryLine(summary, { summary = it }, uiStr(R.string.s_9965f7dc), c) }
                    }
                    Field(uiStr(R.string.mem_details_label)) { MemoryEditor(bodyText, { bodyText = it }, uiStr(R.string.mem_details_hint), c, minHeight = 180, enabled = !busy) }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, body: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        QuetailFieldLabel(label, Modifier.padding(horizontal = 4.dp))
        body()
    }
}

@Composable
private fun Note(s: String) {
    Text(s, color = QuetailTheme.colors.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp), modifier = Modifier.padding(horizontal = 4.dp))
}

/** 单行输入：高 48、圆角 12、card 底 + borderSoft（iOS inputShape）。 */
@Composable
private fun MemoryLine(value: String, onChange: (String) -> Unit, placeholder: String, c: QuetailColorScheme) {
    BasicTextField(
        value, onChange, singleLine = true, textStyle = TextStyle(fontSize = 16.sp, color = c.text), cursorBrush = SolidColor(c.orange),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).meInputShape(c).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = c.faint, style = TextStyle(fontSize = 16.sp))
                inner()
            }
        },
    )
}

/** 多行编辑框：15.5 字、圆角 12、card 底；出错描边换 danger（导入超字数）。 */
@Composable
private fun MemoryEditor(
    value: String, onChange: (String) -> Unit, placeholder: String, c: QuetailColorScheme,
    minHeight: Int, error: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier,
) {
    BasicTextField(
        value, onChange, enabled = enabled, textStyle = TextStyle(fontSize = 15.5.sp, lineHeight = 23.sp, color = c.text), cursorBrush = SolidColor(c.orange),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = minHeight.dp).meInputShape(c)
                    .then(if (error) Modifier.border(1.dp, c.danger, RoundedCornerShape(QuetailDimens.radiusInput)) else Modifier).padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, color = c.faint, style = TextStyle(fontSize = 15.5.sp))
                inner()
            }
        },
    )
}

