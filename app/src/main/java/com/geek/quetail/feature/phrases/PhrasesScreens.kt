// 常用语的页面入口 —— 对应 iOS Features/Me/PhrasesView.swift（设计稿 me.phrases / phrase.edit）。
// 路由分发表只调这里的两个函数，签名不改。
package com.geek.quetail.feature.phrases

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.cardEdge
import com.geek.quetail.designsystem.QuetailEmptyState
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailExtraIcons
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailRevealSwipeRow
import com.geek.quetail.designsystem.QuetailRowDivider
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSpinningIcon
import com.geek.quetail.designsystem.QuetailSwipeAction
import com.geek.quetail.designsystem.QuetailTagPill
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTopBarIcon
import com.geek.quetail.designsystem.QuetailTopBarText
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 常用语列表：头部「N 条」+ 同步按钮（三态，未登录不画）；行 = 名称 + 关键词胶囊 + 首行预览 + 常驻复制钮；
 * 左滑「删除（确认）/ 编辑」；长按拖动排序；底部明文警示；下拉 = 真同步。iOS: PhrasesView.swift:192
 */
@Composable
fun PhrasesScreen() {
    val store = PhraseStore
    val router = AppGraph.router
    remember { store.ensureLoaded(); 0 }
    val items by store.items.collectAsState()
    val locked by AppGraph.guard.locked.collectAsState()
    val syncing by store.syncing.collectAsState()
    val note by store.syncNote.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { store.sync() }

    QuetailScreen(
        title = uiStr(R.string.s_a45eeaf5),
        onBack = { router.back() },
        actions = { QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.common_new), { router.go(Route.MePhraseEdit(null)) }, tint = QuetailTheme.colors.orange) },
        refreshing = refreshing,
        // 下拉是真同步，不是重读本地（本地数据改完界面自己就更新了）。
        onRefresh = if (items.isEmpty()) null else ({ scope.launch { refreshing = true; store.sync(); refreshing = false } }),
    ) {
        if (items.isEmpty()) {
            item("empty") {
                QuetailEmptyState(
                    QuetailIconPaths.messageText, uiStr(R.string.ph_empty),
                    hint = uiStr(R.string.ph_empty_hint),
                    action = uiStr(R.string.ph_new), onAction = { router.go(Route.MePhraseEdit(null)) },
                )
            }
            return@QuetailScreen
        }
        item("header") {
            val c = QuetailTheme.colors
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(uiStr(R.string.ph_count, items.size), color = c.muted, style = TextStyle(fontSize = 13.sp))
                    // 失败信息不能只藏在按钮态里 —— 失败时补一行说明。
                    if (!locked && note.startsWith(uiStr(R.string.ph_sync_fail))) Text(note, color = c.warningText, style = TextStyle(fontSize = 12.sp))
                }
                if (!locked) SyncButton(syncing, note)
            }
        }
        item("list") { ReorderableList(items) }
        item("footer") {
            val c = QuetailTheme.colors
            Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(c.warningSoft).padding(horizontal = QuetailDimens.sp4, vertical = 11.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 15.dp, strokeWidth = 2f, modifier = Modifier.padding(top = 1.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(uiStr(R.string.s_3457b52f), color = c.warningText, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560, lineHeight = 19.sp))
                }
                Text(uiStr(R.string.s_470d336f), color = c.muted, style = TextStyle(fontSize = 12.sp), modifier = Modifier.padding(horizontal = 2.dp))
            }
        }
    }
}

/** 同步按钮三态：同步中（橙、转圈）/ 刚刚同步 / 立即同步。 */
@Composable
private fun SyncButton(syncing: Boolean, note: String) {
    val c = QuetailTheme.colors
    Box(Modifier.heightIn(min = QuetailDimens.tapMin).clickable(enabled = !syncing, role = Role.Button) { PhraseStore.syncNow() }, contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(if (syncing) c.orangeSoft else c.card)
                .border(QuetailDimens.borderW, if (syncing) c.orange else c.border, RoundedCornerShape(50)).padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (syncing) { QuetailSpinningIcon(QuetailIconPaths.spinnerArc, c.orangeText, 13.dp); Spacer(Modifier.width(6.dp)) }
            Text(
                if (syncing) uiStr(R.string.s_915d375a) else if (note == uiStr(R.string.s_be24bcd5)) uiStr(R.string.s_be24bcd5) else uiStr(R.string.s_098d06ec),
                color = if (syncing) c.orangeText else c.text, style = TextStyle(fontSize = 13.sp, fontWeight = QuetailType.weight560),
            )
        }
    }
}

/**
 * 长按拖动排序的列表（iOS List.onMove）。长按一行后上下拖，越过邻行一半就换位；松手按新顺序落地（只盖顺序戳）。
 * 列表很短（常用语几十条），整张放在一个分组卡里排，不走懒加载。
 */
@Composable
private fun ReorderableList(items: List<Phrase>) {
    val c = QuetailTheme.colors
    val order = remember { mutableStateListOf<String>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    // 不在拖的时候顺序跟着 store 走（同步落地、增删）；拖起来那一刻拷一份，拖动只改这份。
    val latest by rememberUpdatedState(items)
    val shown = if (dragging == null) items.map { it.id } else order.toList()
    val byId = items.associateBy { it.id }
    val shape = RoundedCornerShape(QuetailDimens.radiusCard)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, c.cardEdge, shape)) {
        shown.forEachIndexed { i, id ->
            val p = byId[id] ?: return@forEachIndexed
            if (i > 0) QuetailRowDivider()
            val me = dragging == id
            Box(
                Modifier.zIndex(if (me) 1f else 0f)
                    .offset { IntOffset(0, if (me) dragY.roundToInt() else 0) }
                    .then(if (me) Modifier.shadow(6.dp) else Modifier)
                    .onSizeChanged { heights[id] = it.height }
                    .pointerInput(id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { order.clear(); order.addAll(latest.map { it.id }); dragging = id; dragY = 0f },
                            onDragEnd = { dragging = null; dragY = 0f; PhraseStore.reorder(order.toList()) },
                            onDragCancel = { dragging = null; dragY = 0f },
                        ) { change, amount ->
                            change.consume()
                            dragY += amount.y
                            val idx = order.indexOf(id)
                            // 越过下一行 / 上一行的一半就换位，偏移按换过去的那一行高度回调
                            if (dragY > 0 && idx < order.size - 1) {
                                val h = heights[order[idx + 1]] ?: 0
                                if (dragY > h / 2f) { order.removeAt(idx); order.add(idx + 1, id); dragY -= h }
                            } else if (dragY < 0 && idx > 0) {
                                val h = heights[order[idx - 1]] ?: 0
                                if (-dragY > h / 2f) { order.removeAt(idx); order.add(idx - 1, id); dragY += h }
                            }
                        }
                    },
            ) { PhraseRow(p) }
        }
    }
}

/** 一行：点标题区进编辑，点右侧图标复制全文（两块热区分开）；左滑「删除 / 编辑」。 */
@Composable
private fun PhraseRow(p: Phrase) {
    val c = QuetailTheme.colors
    val router = AppGraph.router
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    var resetJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    QuetailRevealSwipeRow(
        trailing = listOf(
            QuetailSwipeAction(uiStr(R.string.chat_menu_delete), QuetailIconPaths.trash, c.danger) {
                // 推的是墓碑，服务端留 30 天（回收站里找得回来）—— 跟 PC phrases.deleteBody 逐字对齐。
                router.confirm(QuetailAlert(
                    title = uiStr(R.string.ph_del_q, p.name), message = uiStr(R.string.ph_del_body),
                    confirmLabel = uiStr(R.string.chat_menu_delete), destructive = true,
                ) { PhraseStore.delete(p.id); router.showToast(uiStr(R.string.ph_deleted, p.name)) })
            },
            QuetailSwipeAction(uiStr(R.string.insp_edit), QuetailExtraIcons.edit, c.muted) { router.go(Route.MePhraseEdit(p.id)) },
        ),
        resetKey = p,
    ) {
        Row(Modifier.fillMaxWidth().background(c.card).defaultMinSize(minHeight = QuetailDimens.rowMinH).padding(start = 14.dp, end = 4.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { router.go(Route.MePhraseEdit(p.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 15.5.sp, fontWeight = QuetailType.weight560), modifier = Modifier.weight(1f, fill = false))
                    p.keyword?.takeIf { it.isNotEmpty() }?.let { k ->
                        Spacer(Modifier.width(7.dp))
                        Text(k, color = c.muted, style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.chip).padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(p.content.split("\n").firstOrNull { it.isNotEmpty() } ?: "", color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 13.sp))
            }
            // 44×44 复制钮：成功后换勾 +「已复制」两秒复位。内容是明文，不做 60 秒清剪贴板（那条只管保险箱）。
            Column(
                Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button) {
                    val clip = PhraseHandout.copy(ctx, p)
                    copied = true
                    router.showToast(when (clip) {
                        PhraseHandout.ClipNote.Withheld -> uiStr(R.string.ph_copy_vault, p.name)
                        PhraseHandout.ClipNote.Denied -> uiStr(R.string.ph_copy_noperm, p.name)
                        PhraseHandout.ClipNote.Ok -> uiStr(R.string.ph_copied, p.name)
                    })
                    resetJob?.cancel()
                    resetJob = scope.launch { delay(2000); copied = false }
                }.semantics { contentDescription = uiStr(R.string.ph_copy, p.name) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                QuetailIcon(if (copied) QuetailIconPaths.check else QuetailIconPaths.copy, if (copied) c.success else c.muted, size = 19.dp)
                if (copied) Text(uiStr(R.string.chat_copied), color = c.success, style = TextStyle(fontSize = 9.5.sp, fontWeight = QuetailType.weight560))
            }
        }
    }
}

/**
 * 新建 / 编辑：名称、标签（已有关键词芯片预选，点一下写进输入框、再点取消）、内容（最小高 180）。
 * 没填够不置灰 —— 点了用吐司告诉你缺什么。iOS: PhrasesView.swift:449
 */
@Composable
fun PhraseEditScreen(id: String?) {
    val store = PhraseStore
    val router = AppGraph.router
    remember { store.ensureLoaded(); 0 }
    val items by store.items.collectAsState()
    val editing = id?.let { i -> items.firstOrNull { it.id == i } }
    // 只在第一次出现时灌入草稿：返回再进来不能把改到一半的字冲掉。
    var name by rememberSaveable { mutableStateOf(editing?.name ?: "") }
    var keyword by rememberSaveable { mutableStateOf(editing?.keyword ?: "") }
    var content by rememberSaveable { mutableStateOf(editing?.content ?: "") }
    val valid = name.isNotBlank() && content.isNotBlank()
    val existing = items.mapNotNull { it.keyword?.takeIf { k -> k.isNotEmpty() } }.distinct()

    fun save() {
        val n = name.trim(); val c = content.trim(); val k = keyword.trim()
        if (n.isEmpty()) { router.showToast(uiStr(R.string.ph_name_first)); return }
        if (c.isEmpty()) { router.showToast(uiStr(R.string.ph_content_required)); return }
        val e = editing
        if (e != null) {
            store.update(e.copy(name = n, content = c, keyword = k.ifEmpty { null }))
            router.showToast(uiStr(R.string.duty_edit_saved))
        } else {
            store.add(n, c, k.ifEmpty { null })
            router.showToast(uiStr(R.string.ph_saved, n))
        }
        router.back()
    }

    QuetailScreen(
        title = if (id == null) uiStr(R.string.s_77ba9d7e) else uiStr(R.string.s_81b753ce),
        onBack = { router.back() },
        leading = { QuetailTopBarText(uiStr(R.string.common_cancel), { router.back() }) },
        actions = { QuetailTopBarText(uiStr(R.string.common_save), { save() }, strong = valid) },
        spacing = QuetailDimens.sp5,
    ) {
        item("name") { Field(uiStr(R.string.reminder_place_name)) { Input(name, { name = it }, uiStr(R.string.s_a1da1f83), single = true) } }
        item("kw") {
            Field(uiStr(R.string.s_ae0a7afe)) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (existing.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            existing.take(10).forEach { k -> QuetailTagPill(k, keyword == k, { keyword = if (keyword == k) "" else k }) }
                        }
                    }
                    Input(keyword, { keyword = it }, uiStr(R.string.s_605d4069), single = true)
                }
            }
        }
        item("content") { Field(uiStr(R.string.intent_insp_content)) { Input(content, { content = it }, uiStr(R.string.s_c1083ade), single = false) } }
        item("note") { Text(uiStr(R.string.s_8cd1d075), color = QuetailTheme.colors.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 20.sp)) }
    }
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { QuetailFieldLabel(label); content() }
}

/** 输入框：card 底、圆角 12、borderSoft；单行高 48，多行最小高 180。 */
@Composable
private fun Input(value: String, onChange: (String) -> Unit, placeholder: String, single: Boolean) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusInput)
    val size = if (single) 16.sp else 15.5.sp
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = single,
        textStyle = TextStyle(fontSize = size, color = c.text, lineHeight = if (single) size * 1.3f else 24.sp),
        cursorBrush = SolidColor(c.orange),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = if (single) 48.dp else 180.dp).clip(shape).background(c.card)
                    .border(QuetailDimens.borderW, c.borderSoft, shape).padding(horizontal = 14.dp, vertical = if (single) 0.dp else 14.dp),
                contentAlignment = if (single) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty()) Text(placeholder, color = c.faint, style = TextStyle(fontSize = size))
                inner()
            }
        },
    )
}
