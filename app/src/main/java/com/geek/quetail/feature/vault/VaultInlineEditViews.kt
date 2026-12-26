// 保险箱查看态的就地编辑与自动保存。
// 详情页不再把人赶去另一张编辑页：草稿先留在屏上，停手 900ms 落一笔；离开详情页前没落的那一笔也会落掉。
package com.geek.quetail.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailFieldLabel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 查看态就地保存一个节点。返回 false = 没落库，界面不能把这份草稿说成已保存。 */
internal typealias InlineNodeSave = suspend (VNode) -> Boolean

/** fmt 2 画布记录里的一个节点：按**当前内存里的那条记录**写回，避免拿着进详情页时的旧壳盖掉别的改动。 */
internal suspend fun saveCanvasNodeInline(itemId: String, updated: VNode): Boolean {
    if (!VaultStore.guardWritable()) return false
    val cur = VaultStore.s.items.firstOrNull { it.id == itemId } ?: return false
    var found = false
    val nodes = cur.nodes.map { old ->
        if (old.id == updated.id) {
            found = true
            // 就地编辑只允许碰内容 data / 显示设置 set。标题、画布位置、尺寸都以写这一瞬间库里的为准，
            // 否则一次同步挪动过节点后，这里拿进详情页时的旧壳会把布局盖回去。
            old.copy(data = updated.data, set = updated.set)
        } else old
    }
    if (!found) return false
    VaultStore.saveItem(cur.withNodes(nodes))
    return true
}

/** fmt 3 树形库里的一个节点：只换内容 data / 显示设置 set，标题、parent、ord、pos、rev 全由当前树那份带过去。 */
internal suspend fun saveTreeNodeInline(nodeId: String, updated: VNode): Boolean {
    val cur = VaultStore.s.tree?.node(nodeId) ?: return false
    return VaultStore.saveNode(cur.copy(data = updated.data, set = updated.set))
}

/**
 * 一张节点卡的就地草稿。`editSeq` 挡的是「保存在路上时用户又敲了一个键」：
 * 那趟保存回来不能把新键误标成已保存；离开组合时用进程级 scope 补落最后一笔，因为页面自己的 scope 已经停了。
 */
internal class InlineVNodeSaver(
    initial: VNode,
    private val persist: InlineNodeSave,
) {
    var draft by mutableStateOf(initial); private set
    var sv by mutableStateOf(VaultSaveState.Saved); private set
    var savedAt by mutableStateOf<Long?>(null); private set
    private var saveJob: Job? = null
    private var editSeq = 0

    /** 外部同步换了一份：本地有未落草稿时先保住草稿；没有就跟上外部。 */
    fun acceptExternal(external: VNode) {
        if (sv == VaultSaveState.Dirty || sv == VaultSaveState.Fail) return
        if (draft != external) draft = external
    }

    /** 内容改了一下：所有入口都过这里，漏一处就会安静地不保存。 */
    fun edit(updated: VNode) {
        draft = updated
        editSeq++
        sv = VaultSaveState.Dirty
        VaultSession.touch()
        saveJob?.cancel()
        // 自动保存挂在进程级 scope 上，和原编辑页一致：页面一退就取消的话，
        // 「刚敲完就返回」那一笔会被页面自己的组合生命周期一起杀掉。
        saveJob = AppGraph.scope.launch {
            delay(VaultSaveSlot.IDLE_MS)
            flush()
        }
    }

    /** 现在就落一笔。已经干净 / 正在落时不重复写，免得白抬 revision。 */
    suspend fun flush() {
        if (sv == VaultSaveState.Saved || sv == VaultSaveState.Saving) return
        saveJob?.cancel()
        val seq = editSeq
        val value = draft
        sv = VaultSaveState.Saving
        val ok = runCatching { persist(value) }.getOrDefault(false)
        if (seq != editSeq) return
        if (ok) {
            sv = VaultSaveState.Saved
            savedAt = System.currentTimeMillis()
        } else {
            sv = VaultSaveState.Fail
        }
    }

    /** 页面还活着时的「完成 / 重试」。 */
    fun flushSoon() { AppGraph.scope.launch { flush() } }

    /** 组合离开前补最后一笔。这里不能再用页面 scope —— 它随组合一起取消。 */
    fun flushBeforeLeave() {
        if (!VaultSaveSlot.needsFlushBeforeLeave(sv)) return
        saveJob?.cancel()
        val value = draft
        AppGraph.scope.launch { runCatching { persist(value) } }
    }
}

/** 记住一张卡的就地草稿，并在外部快照更新 / 组合离开时做正确的事。 */
@Composable
internal fun rememberInlineNodeSaver(node: VNode, persist: InlineNodeSave?): InlineVNodeSaver {
    val saver = remember(node.id) { InlineVNodeSaver(node, persist ?: { false }) }
    LaunchedEffect(node) { saver.acceptExternal(node) }
    OnLeave { saver.flushBeforeLeave() }
    return saver
}

/** 退出编辑态后还没落库 / 没落上时，查看态也要把状态露出来；否则「完成」一按，失败会被藏进草稿里。 */
@Composable
internal fun InlinePendingSaveStatus(saver: InlineVNodeSaver) {
    if (saver.sv == VaultSaveState.Saved) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 4.dp)) {
        AutosaveSlot(saver.sv, saver.savedAt) { saver.flushSoon() }
    }
}

/**
 * 文本节点正文：查看时仍是原来的字段行（能整项复制、能划选）；点正文或卡头小笔后就在原行变输入框。
 * 含 @ 的原始标记不进这里 —— 调用方先按 [VaultInlineEditRules.canEditText] 锁住。
 */
@Composable
internal fun InlineTextBodyEditor(
    saver: InlineVNodeSaver,
    masked: Boolean,
    mono: Boolean,
    mark: VaultFindMark?,
    plain: (String) -> String,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
) {
    val node = saver.draft
    val raw = node.data["body"].vString
    val label = if (masked) uiStr(R.string.s_05811581) else uiStr(R.string.s_a0d95bc3)
    fun startEdit() { if (VaultStore.guardWritable()) onEditingChange(true) }
    if (!editing) {
        Column(Modifier.fillMaxWidth()) {
            VaultFieldRow(label, plain(raw), secret = masked, mono = mono, multiline = true, mark = mark, onValueClick = ::startEdit)
            InlinePendingSaveStatus(saver)
        }
        return
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QuetailFieldLabel(label)
        VaultInput(
            raw,
            { next -> saver.edit(node.copy(data = node.data + ("body" to js(next)))) },
            placeholder = uiStr(R.string.vinline_tap),
            mono = mono,
            onCard = false,
            singleLine = false,
            height = 88.dp,
            focusRequester = focus,
        )
        AutosaveSlot(saver.sv, saver.savedAt) { saver.flushSoon() }
    }
}

/** 表格编辑态嵌进详情卡：仍只改格子，行列增删和带 @ 的格子沿用编辑页那套限制。 */
@Composable
internal fun InlineTableEditor(saver: InlineVNodeSaver, focusCell: Pair<Int, Int>?) {
    Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
        TableEditor(saver.draft, { updated -> saver.edit(updated) }, focusCell)
        AutosaveSlot(saver.sv, saver.savedAt) { saver.flushSoon() }
    }
}
