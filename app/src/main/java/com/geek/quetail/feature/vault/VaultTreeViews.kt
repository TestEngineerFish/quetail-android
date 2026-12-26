// 保险箱 · 树形（fmt 3）的手机界面：逐层推入（设计侧 293 §九，稿 `公用/批次 293 · 保险箱树形` 的 iOS 01–04；Android 同一套结构）。
//
// - 最上层就是身份库的根：类别带底色方块、行尾子节点数；根上的非类别节点照常列。
// - 点类别推一屏（这一层的子节点）；非类别节点进详情，有子节点就在详情底部列一组。
// - 多账号一屏：每行名称 + 账户，行尾复制钮直接复制密码，点行进单个账号；左滑 / 长按删除，走确认框。
// - 单个账号页：名称、网址、账户、密码、备注；明文 8 秒倒数，复制后 60 秒清剪贴板。删除不放在页底。
// 路由沿用 VaultRecord / VaultEdit（树形库时 id 是节点 id，多账号里的一条是 `<nodeId>:<entryId>`），不另开路由。
package com.geek.quetail.feature.vault

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.Brand
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailChoice
import com.geek.quetail.designsystem.QuetailChoiceItem
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailEmptyState
import com.geek.quetail.designsystem.QuetailExtraIcons
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailRevealSwipeRow
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSearchField
import com.geek.quetail.designsystem.QuetailStripAction
import com.geek.quetail.designsystem.QuetailSwipeAction
import com.geek.quetail.designsystem.QuetailSwitch
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTopBarIcon
import com.geek.quetail.designsystem.QuetailTopBarText
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// MARK: - 小件

/** 复制敏感值后的吐司（293 §五第 4 条的字面）。 */
private fun copied(what: String, value: String) {
    VaultClipboard.copySensitive(value)
    AppGraph.router.showToast(uiStr(R.string.vtree_copied, what))
}

/** 行首图标：类别用 36 的底色方块（PC 的图标名 / 图片 / 首字），其余种类一颗弱色线条图标。 */
@Composable
private fun NodeLead(n: Node3) {
    val c = QuetailTheme.colors
    if (n.kind == "cat") {
        VaultRecordIcon(n.data["icon"].vString.ifEmpty { null }, VaultTreeUi.title(n).take(1), side = 36.dp, corner = 10.dp)
        return
    }
    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { QuetailIcon(kindIcon(n.kind), c.muted, size = 18.dp, strokeWidth = 1.9f) }
}

private fun kindIcon(kind: String): String = when (kind) {
    "multi" -> QuetailExtraIcons.users
    "cat" -> QuetailIconPaths.folder
    else -> VaultNodeKind.icon(kind)
}

/**
 * 列表一行（293 §三 / §九）：行高 60、两行字。类别标题 600、副标题 muted、行尾子节点数；账号第二行等宽；其余第二行 faint。
 * 左滑露「删除」（只露钮、不滑到底执行），长按出菜单。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeRow(n: Node3, t: Tree3, kids: Int, onClick: () -> Unit) {
    val c = QuetailTheme.colors
    val sub = VaultTreeUi.sub(n, t, kids)
    QuetailRevealSwipeRow(
        trailing = listOf(QuetailSwipeAction(uiStr(R.string.chat_menu_delete), QuetailIconPaths.trash, c.danger, c.onDanger) { confirmTrashNode(n, t, leaving = false) }),
        resetKey = n.id, modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().background(c.card).combinedClickable(onClick = onClick, onLongClick = { nodeMenu(n, t) })
                .heightIn(min = 60.dp).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NodeLead(n)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(VaultTreeUi.title(n), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 16.sp, fontWeight = if (n.kind == "cat") FontWeight.SemiBold else FontWeight.Normal))
                if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (n.kind == "cat") c.muted else c.faint,
                    style = TextStyle(fontSize = 13.sp, fontFamily = if (n.kind == "acct") FontFamily.Monospace else FontFamily.Default))
            }
            if (n.kind == "cat" && kids > 0) { Text("$kids", color = c.faint, style = TextStyle(fontSize = 14.sp)); Spacer(Modifier.width(6.dp)) }
            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 14.dp, strokeWidth = 2.2f)
        }
    }
}

/** 一组行装进一张圆角卡（稿上 14 圆角、1px 描边，行间细线）。 */
@Composable
private fun RowsCard(rows: List<@Composable () -> Unit>) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().clip(shape).border(QuetailDimens.borderW, c.border, shape).background(c.card)) {
        rows.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 14.dp).heightIn(min = QuetailDimens.borderW).background(c.borderSoft))
            r()
        }
    }
}

/** 进一个节点（类别推一屏、别的进详情；路由同一个，页面按种类分）。 */
private fun openNode(n: Node3, find: String = "") = AppGraph.router.go(Route.VaultRecord(n.id, find))

/** 长按菜单：账号给「复制账户 / 复制密码」，都给「删除」。 */
private fun nodeMenu(n: Node3, t: Tree3) {
    val items = mutableListOf<QuetailChoiceItem>()
    if (n.kind == "acct") {
        val user = n.data["user"].vString; val pwd = n.data["pwd"].vString
        if (user.isNotEmpty()) items += QuetailChoiceItem(uiStr(R.string.vtree_copy_acct)) { copied(uiStr(R.string.vtree_acct), user) }
        if (pwd.isNotEmpty()) items += QuetailChoiceItem(uiStr(R.string.s_5675640b)) { copied(uiStr(R.string.s_c839a8ff), pwd) }
    }
    items += QuetailChoiceItem(uiStr(R.string.chat_menu_delete), destructive = true) { confirmTrashNode(n, t, leaving = false) }
    QuetailChoice.present(title = VaultTreeUi.title(n), items = items)
}

/** 删除确认（293 §八）：带子节点的写「和它下面的 N 个节点一起」，账号数为 0 时自动填充那半句不写。[leaving] = 删的就是当前页，删完返回。 */
private fun confirmTrashNode(n: Node3, t: Tree3, leaving: Boolean) {
    if (!VaultStore.guardWritable()) return
    val (title, body) = VaultTreeUi.deleteCopy(n, VaultTrash3.deleteImpact(t, n.id))
    AppGraph.router.confirm(QuetailAlert(title = title, message = body, confirmLabel = uiStr(R.string.chat_menu_delete), destructive = true) {
        AppGraph.scope.launch {
            if (VaultStore.trashNode(n.id)) {
                if (leaving) AppGraph.router.back()
                AppGraph.router.showToast(uiStr(R.string.reminder_moved_to_trash))
            }
        }
    })
}

private fun confirmTrashEntry(n: Node3, e: Entry3, leaving: Boolean) {
    if (!VaultStore.guardWritable()) return
    val (title, body) = VaultTreeUi.deleteEntryCopy(e)
    AppGraph.router.confirm(QuetailAlert(title = title, message = body, confirmLabel = uiStr(R.string.chat_menu_delete), destructive = true) {
        AppGraph.scope.launch {
            if (VaultStore.trashEntry(n.id, e.id)) {
                if (leaving) AppGraph.router.back()
                AppGraph.router.showToast(uiStr(R.string.reminder_moved_to_trash))
            }
        }
    })
}

/** 「+」：选种类，加到 [parent] 下（null = 最上层）。菜单第一行写明加到哪（293 §二第 7 条）。 */
private fun addMenu(parent: Node3?) {
    if (!VaultStore.guardWritable()) return
    val where = parent?.let { uiStr(R.string.vtree_add_under, VaultTreeUi.title(it)) } ?: uiStr(R.string.vtree_add_top)
    QuetailChoice.present(
        title = uiStr(R.string.vtree_add_node),
        subtitle = uiStr(R.string.vtree_add_note, where),
        items = VaultTreeUi.ADDABLE.map { k -> QuetailChoiceItem(Fmt3.kindName(k)) { AppGraph.router.go(Route.VaultEdit(VaultTreeUi.newId(k, parent?.id))) } },
    )
}

/**
 * 只读条幅（295 §四）：内容上方一条 warning 条幅，三角感叹图标、`warningSoft` 底；［去升级］跳应用商店。
 * 本机改动留着，升级后再推（店里没有这个包时退回网页）。
 */
@Composable
internal fun VaultUpgradeBanner() {
    val c = QuetailTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusControl)).background(c.warningSoft).padding(start = QuetailDimens.sp4, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.Top) {
        QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 15.dp, strokeWidth = 2f, modifier = Modifier.padding(top = 1.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(uiStr(R.string.vault_upgrade_title), color = c.warningText, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560))
            Text(uiStr(R.string.vtree_upgrade, Brand.displayName), color = c.warningText, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp))
        }
        QuetailStripAction(uiStr(R.string.vault_upgrade_action), c.warningText, { openStore() })
    }
}

/**
 * 迁移失败的条幅（设计侧 296 §三第 2 条，warning 同 295）：数据一点没改、照常能用；［再试一次］当场重走一遍迁移。
 * 稿上还有［查看日志］：Android 没有给人看的日志页（失败原因只写进 logcat），这颗先不放。
 */
@Composable
internal fun VaultMigrateFailedBanner() {
    val c = QuetailTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusControl)).background(c.warningSoft).padding(start = QuetailDimens.sp4, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.Top) {
        QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 15.dp, strokeWidth = 2f, modifier = Modifier.padding(top = 1.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(uiStr(R.string.vault_migrate_failTitle), color = c.warningText, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560))
            Text(uiStr(R.string.vault_migrate_failBody), color = c.warningText, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp))
        }
        QuetailStripAction(uiStr(R.string.share_conv_tryAgain), c.warningText, { AppGraph.scope.launch { VaultStore.retryMigration() } })
    }
}

private fun openStore() {
    val ctx = AppGraph.context
    val pkg = ctx.packageName
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(market) }.onFailure {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** 页头下的一行小字（「个人 · 17 个节点」「工作 › 云服务」）。 */
@Composable
private fun SubHead(text: String) {
    if (text.isEmpty()) return
    Text(text, color = QuetailTheme.colors.muted, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(horizontal = 4.dp))
}

/** 搜索结果（293 §五「搜索」）：节点写它的第二行，多账号里的账号写「多账号里的账号 · 账户」；下面一行是路径。 */
@Composable
private fun HitRow(h: VaultTreeUi.Hit, query: String) {
    val c = QuetailTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.card).clickable { openNode(h.node, if (h.entryId != null) h.title else query) }
            .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            QuetailIcon(if (h.entryId != null) QuetailIconPaths.user else kindIcon(h.node.kind), c.muted, size = 18.dp, strokeWidth = 1.9f)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(h.title, color = c.text, style = TextStyle(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (h.sub.isNotEmpty()) Text(h.sub, color = c.faint, style = TextStyle(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (h.path.isNotEmpty()) Text(h.path.joinToString(" › "), color = c.faint, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 14.dp, strokeWidth = 2.2f)
    }
}

// MARK: - 最上层（iOS 01）

@Composable
internal fun VaultTreeHomeContent(st: VaultState, noteClosed: Boolean, onCloseNote: () -> Unit) {
    val se by VaultSession.state.collectAsState()
    val signedOut by AppGraph.guard.locked.collectAsState()
    val router = AppGraph.router
    val c = QuetailTheme.colors
    val t = st.tree ?: return
    var query by rememberSaveable { mutableStateOf("") }
    val idx = remember(t) { VaultTreeIndex.children(t.nodes) }
    val roots = idx[null] ?: emptyList()
    val hits = remember(t, query) { VaultTreeUi.search(t, query) }
    QuetailScreen(
        title = uiStr(R.string.s_0b34d73b),
        onBack = { router.back() },
        refreshing = st.loading,
        onRefresh = { AppGraph.scope.launch { VaultStore.syncNow() } },
        actions = {
            QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.vtree_add_node), { addMenu(null) }, tint = c.orange)
            QuetailTopBarIcon(QuetailExtraIcons.more, uiStr(R.string.common_more), { presentMoreSheet(VaultAudit(emptyList())) }, tint = c.orange)
        },
    ) {
        if (st.upgradeRequired) item("upgrade") { VaultUpgradeBanner() }
        if (VaultLockNote.shows(se.autoLockMinutes, noteClosed, se.lockNoteSilenced)) {
            item("note") { UnlockedNote(se.autoLockMinutes, onSilence = { VaultSession.silenceLockNote() }, onClose = onCloseNote) }
        }
        if ((st.offline && !signedOut) || st.syncProblem.isNotEmpty()) item("offline") { OfflineNote(st) }
        item("profile") { ProfileCard(st) { switchProfile(st) {} } }
        item("search") { QuetailSearchField(query, { query = it }, placeholder = uiStr(R.string.vtree_search)) }
        if (query.isNotBlank()) {
            if (hits.isEmpty()) item("none") {
                QuetailEmptyState(QuetailIconPaths.filter, uiStr(R.string.vtree_no_match, query.trim()), hint = uiStr(R.string.vtree_search_hint),
                    action = uiStr(R.string.vtree_clear_search), onAction = { query = "" })
            } else item("hits") { RowsCard(hits.map { h -> @Composable { HitRow(h, query) } }) }
            return@QuetailScreen
        }
        if (roots.isEmpty()) {
            item("empty") {
                QuetailEmptyState(QuetailIconPaths.lockKeyhole, uiStr(R.string.vtree_empty), hint = uiStr(R.string.vtree_empty_hint),
                    action = uiStr(R.string.vtree_add_node), onAction = { addMenu(null) })
            }
        } else item("rows") { RowsCard(roots.map { n -> @Composable { NodeRow(n, t, idx[n.id]?.size ?: 0) { openNode(n) } } }) }
    }
}

// MARK: - 一个节点（类别一屏 / 多账号一屏 / 其余详情）

@Composable
internal fun VaultTreeNodeContent(id: String, find: String) {
    val st by VaultStore.state.collectAsState()
    val router = AppGraph.router
    val t = st.tree ?: return
    val (nodeId, entryId) = VaultTreeUi.splitId(id)
    val n = t.node(nodeId)?.takeIf { it.live }
    if (n == null) {
        QuetailScreen(title = "", onBack = { router.back() }) {
            item("missing") {
                QuetailEmptyState(QuetailIconPaths.lockKeyhole, uiStr(R.string.vtree_gone), hint = uiStr(R.string.vtree_gone_hint), action = uiStr(R.string.vtree_back_up), onAction = { router.back() })
            }
        }
        return
    }
    when {
        entryId != null -> EntryScreen(st, t, n, entryId)
        n.kind == "cat" -> LevelScreen(st, t, n)
        n.kind == "multi" -> MultiScreen(st, t, n, find)
        else -> DetailScreen(st, t, n)
    }
}

/** 节点所在的路径（从根往下，不含自己）。 */
private fun pathOf(t: Tree3, n: Node3): String = VaultTreeIndex.ancestors(t.nodes, n.id).joinToString(" › ") { VaultTreeUi.title(it) }

/** 类别推入的一屏（iOS 02）：页头下写副标题，列这一层；右上「+」加到这一层。 */
@Composable
private fun LevelScreen(st: VaultState, t: Tree3, n: Node3) {
    val router = AppGraph.router
    val c = QuetailTheme.colors
    val idx = remember(t) { VaultTreeIndex.children(t.nodes) }
    val kids = idx[n.id] ?: emptyList()
    QuetailScreen(
        title = VaultTreeUi.title(n),
        onBack = { router.back() },
        refreshing = st.loading,
        onRefresh = { AppGraph.scope.launch { VaultStore.syncNow() } },
        actions = {
            QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.vtree_add_node), { addMenu(n) }, tint = c.orange)
            QuetailTopBarIcon(QuetailExtraIcons.more, uiStr(R.string.common_more), { moreMenu(n, t) }, tint = c.orange)
        },
    ) {
        if (st.upgradeRequired) item("upgrade") { VaultUpgradeBanner() }
        item("sub") { SubHead(n.data["sub"].vString.trim().ifEmpty { pathOf(t, n) }) }
        if (kids.isEmpty()) {
            item("empty") {
                QuetailEmptyState(QuetailIconPaths.folder, uiStr(R.string.vtree_empty_under, VaultTreeUi.title(n)), hint = uiStr(R.string.vtree_empty_under_hint),
                    action = uiStr(R.string.vtree_add_node), onAction = { addMenu(n) })
            }
        } else item("rows") { RowsCard(kids.map { k -> @Composable { NodeRow(k, t, idx[k.id]?.size ?: 0) { openNode(k) } } }) }
    }
}

/** 右上「⋯」：编辑（名称 / 副标题 / 开关）、加子节点、删除。 */
private fun moreMenu(n: Node3, t: Tree3) {
    QuetailChoice.present(
        title = VaultTreeUi.title(n),
        items = listOf(
            QuetailChoiceItem(uiStr(R.string.insp_edit)) { if (VaultStore.guardWritable()) AppGraph.router.go(Route.VaultEdit(n.id)) },
            QuetailChoiceItem(uiStr(R.string.vtree_add_below)) { addMenu(n) },
            QuetailChoiceItem(uiStr(R.string.chat_menu_delete), destructive = true) { confirmTrashNode(n, t, leaving = true) },
        ),
    )
}

/** 子节点那一组（非类别节点有子节点时列在详情底部，293 §九）。 */
private fun androidx.compose.foundation.lazy.LazyListScope.childGroup(t: Tree3, n: Node3) {
    val idx = VaultTreeIndex.children(t.nodes)
    val kids = idx[n.id] ?: return
    if (kids.isEmpty()) return
    item("kidsHead") { QuetailFieldLabel(uiStr(R.string.vtree_kids, kids.size), Modifier.padding(horizontal = 4.dp)) }
    item("kids") { RowsCard(kids.map { k -> @Composable { NodeRow(k, t, idx[k.id]?.size ?: 0) { openNode(k) } } }) }
}

/** 多账号一屏（iOS 03）：大标题下「多账号 · N 个」、框内查找；每行名称 + 账户，行尾复制钮复制密码，点行进单个账号。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MultiScreen(st: VaultState, t: Tree3, n: Node3, find: String) {
    val router = AppGraph.router
    val c = QuetailTheme.colors
    val live = n.entries.filter { it.live }
    var q by rememberSaveable(n.id) { mutableStateOf(find.trim()) }
    val shown = if (q.isBlank()) live else live.filter { e -> listOf(e.name, e.user, e.url, e.note).any { it.contains(q.trim(), ignoreCase = true) } }
    QuetailScreen(
        title = VaultTreeUi.title(n),
        onBack = { router.back() },
        refreshing = st.loading,
        onRefresh = { AppGraph.scope.launch { VaultStore.syncNow() } },
        actions = {
            QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.vtree_add_acct), { if (VaultStore.guardWritable()) router.go(Route.VaultEdit("${n.id}:new")) }, tint = c.orange)
            QuetailTopBarIcon(QuetailExtraIcons.more, uiStr(R.string.common_more), { moreMenu(n, t) }, tint = c.orange)
        },
    ) {
        if (st.upgradeRequired) item("upgrade") { VaultUpgradeBanner() }
        item("sub") { SubHead(uiStr(R.string.vtree_multi, live.size)) }
        if (live.isNotEmpty()) item("find") { QuetailSearchField(q, { q = it }, placeholder = uiStr(R.string.vtree_search_accts, live.size)) }
        when {
            live.isEmpty() -> item("empty") {
                QuetailEmptyState(QuetailExtraIcons.users, uiStr(R.string.vtree_no_accts, VaultTreeUi.title(n)), hint = uiStr(R.string.vtree_acct_hint),
                    action = uiStr(R.string.vtree_add_one), onAction = { if (VaultStore.guardWritable()) router.go(Route.VaultEdit("${n.id}:new")) })
            }
            shown.isEmpty() -> item("none") { VaultNote(uiStr(R.string.vtree_no_acct_match, q.trim()), size = 13f) }
            else -> item("rows") {
                RowsCard(shown.map { e -> @Composable { EntryRow(n, e) } })
            }
        }
        item("foot") { VaultNote(VaultTreeUi.multiFoot(n), size = 12.5f) }
        childGroup(t, n)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(n: Node3, e: Entry3) {
    val c = QuetailTheme.colors
    QuetailRevealSwipeRow(
        trailing = listOf(QuetailSwipeAction(uiStr(R.string.chat_menu_delete), QuetailIconPaths.trash, c.danger, c.onDanger) { confirmTrashEntry(n, e, leaving = false) }),
        resetKey = e.id, modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().background(c.card)
                .combinedClickable(
                    onClick = { AppGraph.router.go(Route.VaultRecord("${n.id}:${e.id}")) },
                    onLongClick = {
                        QuetailChoice.present(title = e.name, items = buildList {
                            if (e.user.isNotEmpty()) add(QuetailChoiceItem(uiStr(R.string.vtree_copy_acct)) { copied(uiStr(R.string.vtree_acct), e.user) })
                            if (e.pwd.isNotEmpty()) add(QuetailChoiceItem(uiStr(R.string.s_5675640b)) { copied(uiStr(R.string.s_c839a8ff), e.pwd) })
                            add(QuetailChoiceItem(uiStr(R.string.chat_menu_delete), destructive = true) { confirmTrashEntry(n, e, leaving = false) })
                        })
                    },
                )
                .heightIn(min = 60.dp).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(e.name.ifEmpty { uiStr(R.string.vtree_unnamed) }, color = c.text, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(e.user.ifEmpty { uiStr(R.string.af_no_account) }, color = c.faint, style = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (e.pwd.isNotEmpty()) {
                Box(Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button) { copied(uiStr(R.string.s_c839a8ff), e.pwd) }, contentAlignment = Alignment.Center) {
                    QuetailIcon(QuetailIconPaths.copy, c.muted, size = 18.dp, strokeWidth = 1.8f, contentDescription = uiStr(R.string.s_5675640b))
                }
            }
            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 14.dp, strokeWidth = 2.2f)
        }
    }
}

/** 非类别节点的详情：节点卡（沿用画布版那张）、位置、关联、下面的节点。 */
@Composable
private fun DetailScreen(st: VaultState, t: Tree3, n: Node3) {
    val router = AppGraph.router
    val c = QuetailTheme.colors
    // 节点卡读附件元数据走 VItem.attachments：拿库这一层的 atts 拼一个只读的壳。
    val shell = remember(t) { VItem("tree", "", "", attachments = t.atts.filter { !it.gone }.map { it.asVAtt() }) }
    QuetailScreen(
        title = VaultTreeUi.title(n),
        onBack = { router.back() },
        actions = {
            if (n.kind in VaultTreeUi.ADDABLE) QuetailTopBarText(uiStr(R.string.insp_edit), { if (VaultStore.guardWritable()) router.go(Route.VaultEdit(n.id)) }, strong = true)
            QuetailTopBarIcon(QuetailExtraIcons.more, uiStr(R.string.common_more), { moreMenu(n, t) }, tint = c.orange)
        },
    ) {
        if (st.upgradeRequired) item("upgrade") { VaultUpgradeBanner() }
        item("sub") { SubHead(pathOf(t, n)) }
        item("card") {
            VaultNodeCard(
                VaultTreeUi.asVNode(n), shell, emptyList(), null, remember(t) { VaultTreeUi.mentionResolver(t) },
                onInlineSave = { updated -> saveTreeNodeInline(n.id, updated) },
            )
        }
        val links = t.links.filter { !it.gone && (it.a == n.id || it.b == n.id) }
            .mapNotNull { l -> t.node(if (l.a == n.id) l.b else l.a)?.takeIf { it.live }?.let { it to l.label } }
        if (links.isNotEmpty()) {
            item("linksHead") { QuetailFieldLabel(uiStr(R.string.vtree_relations), Modifier.padding(horizontal = 4.dp)) }
            item("links") {
                RowsCard(links.map { (o, label) ->
                    @Composable {
                        Row(Modifier.fillMaxWidth().clickable { openNode(o) }.heightIn(min = 52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(VaultTreeUi.title(o), color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (label.isNotEmpty()) Text(label, color = c.faint, style = TextStyle(fontSize = 13.sp))
                            Spacer(Modifier.width(6.dp))
                            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 14.dp, strokeWidth = 2.2f)
                        }
                    }
                })
            }
        }
        childGroup(t, n)
        // 旧记录详情底部的「记录信息」（创建 / 更新时间）在树形详情里照样给，按这个节点自己的时间。
        item("info") {
            Column {
                QuetailFieldLabel(uiStr(R.string.vtree_node_info), Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
                VaultRowsCard(rows = listOf({ InfoRow(uiStr(R.string.vtree_created), fmtTime(n.createdAt)) }, { InfoRow(uiStr(R.string.vtree_updated), fmtTime(n.updatedAt)) }))
            }
        }
        item("tail") { VaultNote(uiStr(R.string.vtree_node_note)) }
    }
}

// MARK: - 单个账号（iOS 04）

/** 敏感值一行：点眼睛看 8 秒，真的倒数（「N 秒后遮盖」），到 0 自动遮回；复制走敏感剪贴板。 */
@Composable
private fun SecretRow(label: String, value: String) {
    val c = QuetailTheme.colors
    var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(left > 0) { while (left > 0) { delay(1_000); left-- } }
    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = c.faint, style = TextStyle(fontSize = 12.5.sp))
            Text(if (value.isEmpty()) "—" else if (left > 0) value else "•".repeat(10), color = if (value.isEmpty()) c.faint else c.text,
                style = TextStyle(fontSize = 16.sp, fontFamily = FontFamily.Monospace), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (value.isNotEmpty()) {
            if (left > 0) Text(uiStr(R.string.vtree_mask_in, left), color = c.faint, style = TextStyle(fontSize = 12.sp))
            Box(Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button) { left = if (left > 0) 0 else 8 }, contentAlignment = Alignment.Center) {
                QuetailIcon(if (left > 0) QuetailIconPaths.eyeOff else QuetailIconPaths.eye, c.muted, size = 19.dp, contentDescription = if (left > 0) uiStr(R.string.vtree_mask) else uiStr(R.string.s_71b6771b))
            }
            Box(Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button) { copied(label, value) }, contentAlignment = Alignment.Center) {
                QuetailIcon(QuetailIconPaths.copy, c.muted, size = 18.dp, strokeWidth = 1.8f, contentDescription = uiStr(R.string.vtree_copy, label))
            }
        }
    }
}

@Composable
private fun PlainRow(label: String, value: String, mono: Boolean = false, copy: Boolean = false, multiline: Boolean = false) {
    val c = QuetailTheme.colors
    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = c.faint, style = TextStyle(fontSize = 12.5.sp))
            val valueText: @Composable () -> Unit = {
                Text(value.ifEmpty { "—" }, color = if (value.isEmpty()) c.faint else c.text,
                    style = TextStyle(fontSize = if (multiline) 15.sp else 16.sp, lineHeight = if (multiline) 24.sp else 22.sp, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default),
                    maxLines = if (multiline) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
            }
            // 查看态划选复制也受 VaultFrame 保护：出去的是敏感剪贴板，60 秒清掉。
            if (value.isNotEmpty()) SelectionContainer { valueText() } else valueText()
        }
        if (copy && value.isNotEmpty()) {
            Box(Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button) { copied(label, value) }, contentAlignment = Alignment.Center) {
                QuetailIcon(QuetailIconPaths.copy, c.muted, size = 18.dp, strokeWidth = 1.8f, contentDescription = uiStr(R.string.vtree_copy, label))
            }
        }
    }
}

@Composable
private fun EntryScreen(st: VaultState, t: Tree3, n: Node3, entryId: String) {
    val router = AppGraph.router
    val e = n.entries.firstOrNull { it.id == entryId && it.live }
    QuetailScreen(
        title = e?.name ?: "",
        onBack = { router.back() },
        actions = { if (e != null) QuetailTopBarText(uiStr(R.string.insp_edit), { if (VaultStore.guardWritable()) router.go(Route.VaultEdit("${n.id}:${e.id}")) }, strong = true) },
    ) {
        if (e == null) {
            item("missing") { QuetailEmptyState(QuetailExtraIcons.users, uiStr(R.string.vtree_acct_gone), hint = uiStr(R.string.vtree_gone_hint), action = uiStr(R.string.vtree_back_up), onAction = { router.back() }) }
            return@QuetailScreen
        }
        if (st.upgradeRequired) item("upgrade") { VaultUpgradeBanner() }
        item("sub") { SubHead((VaultTreeIndex.ancestors(t.nodes, n.id).map { VaultTreeUi.title(it) } + VaultTreeUi.title(n)).joinToString(" › ")) }
        val copyable = VaultTreeUi.copyableEntryFields(e).map { it.first }.toSet()
        item("fields") {
            RowsCard(listOf(
                { PlainRow(uiStr(R.string.reminder_place_name), e.name, copy = uiStr(R.string.reminder_place_name) in copyable) },
                { PlainRow(uiStr(R.string.s_33fa921b), e.url, mono = true, copy = uiStr(R.string.s_33fa921b) in copyable) },
                { PlainRow(uiStr(R.string.vtree_acct), e.user, mono = true, copy = uiStr(R.string.vtree_acct) in copyable) },
                { SecretRow(uiStr(R.string.s_c839a8ff), e.pwd) },
            ))
        }
        if (e.note.isNotEmpty()) item("note") { RowsCard(listOf { PlainRow(uiStr(R.string.s_e0361480), e.note, multiline = true, copy = uiStr(R.string.s_e0361480) in copyable) }) }
        item("foot") { VaultNote(VaultTreeUi.entryFoot(n, e), size = 12.5f) }
    }
}

// MARK: - 编辑 / 新建

/**
 * 树形库的编辑页。三种 id：
 * - `new:<kind>:<parentId>`：新建节点，「保存」时才落库；
 * - `<nodeId>:<entryId>` / `<nodeId>:new`：多账号里的一条（名称必填，［保存］［放弃］，293 §五第 3 条）；
 * - 节点 id：改名称 / 副标题 / 开关 / 内容（文本、账号、表格格子沿用画布版的编辑件）。
 */
@Composable
internal fun VaultTreeEditContent(id: String?) {
    val st by VaultStore.state.collectAsState()
    val t = st.tree ?: return
    val router = AppGraph.router
    if (id == null) { LaunchedEffect(Unit) { router.back() }; return }
    val spec = VaultTreeUi.parseNew(id)
    val (nodeId, entryId) = if (spec == null) VaultTreeUi.splitId(id) else ("" to null)
    if (entryId != null) {
        val n = t.node(nodeId)?.takeIf { it.live && it.kind == "multi" }
        if (n == null) { LaunchedEffect(Unit) { router.back() }; return }
        EntryEditor(n, n.entries.firstOrNull { it.id == entryId && it.live })
        return
    }
    val base = if (spec != null) Node3("", spec.kind, "", spec.parent, data = VaultNodeDefaults.data(spec.kind), set = VaultNodeDefaults.set(spec.kind))
    else t.node(nodeId)?.takeIf { it.live }
    if (base == null) { LaunchedEffect(Unit) { router.back() }; return }
    NodeEditorScreen(base, isNew = spec != null)
}

@Composable
private fun NodeEditorScreen(base: Node3, isNew: Boolean) {
    val router = AppGraph.router
    val c = QuetailTheme.colors
    var draft by remember(base.id, isNew) { mutableStateOf(base) }
    var dirty by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    fun edit(n: Node3) { draft = n; dirty = true; VaultSession.touch() }

    /** 落库：新建的建出来，已有的存一笔。 */
    suspend fun save() {
        if (done) return
        done = true
        if (isNew) VaultStore.createNode(draft.kind, draft.parent, draft.title.trim(), draft.data, draft.set)
        else VaultStore.saveNode(draft.copy(title = draft.title.trim()))
    }
    // 改动自动保存（293 §四「没有保存按钮」那一条在手机上落成「离开就存」，右上「完成」是现在就存）。
    OnLeave { if (dirty && !done) { val n = draft; AppGraph.scope.launch { if (isNew) VaultStore.createNode(n.kind, n.parent, n.title.trim(), n.data, n.set) else VaultStore.saveNode(n.copy(title = n.title.trim())) } } }

    QuetailScreen(
        title = if (isNew) uiStr(R.string.vtree_new_kind, Fmt3.kindName(draft.kind)) else uiStr(R.string.vtree_edit_kind, Fmt3.kindName(draft.kind)),
        onBack = { router.back() },
        actions = { QuetailTopBarText(uiStr(R.string.chat_input_done), { AppGraph.scope.launch { if (dirty || isNew) save(); dirty = false; router.back() } }, strong = true) },
    ) {
        item("title") {
            Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                QuetailFieldLabel(uiStr(R.string.reminder_place_name))
                VaultInput(draft.title, { edit(draft.copy(title = it)) }, placeholder = Fmt3.kindName(draft.kind), onCard = false, height = 44.dp)
            }
        }
        when (draft.kind) {
            "cat" -> item("sub") {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    QuetailFieldLabel(uiStr(R.string.vtree_subtitle))
                    VaultInput(draft.data["sub"].vString, { edit(draft.copy(data = draft.data + ("sub" to js(it)))) }, placeholder = uiStr(R.string.vtree_subtitle_hint), onCard = false, height = 44.dp)
                }
            }
            "multi" -> item("autofill") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = QuetailDimens.tapMin), verticalAlignment = Alignment.CenterVertically) {
                        Text(uiStr(R.string.vtree_autofill_part), color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f))
                        QuetailSwitch(draft.flag("autofill", true), { edit(draft.copy(set = draft.set + ("autofill" to jb(it)))) })
                    }
                    VaultNote(VaultTreeUi.multiFoot(draft))
                }
            }
            "acct", "text", "table" -> item("body") { NodeEditor(VaultTreeUi.asVNode(draft)) { v -> edit(draft.copy(data = v.data, set = v.set)) } }
            else -> item("pc") { VaultNote(uiStr(R.string.vtree_pc_edit)) }
        }
        if (isNew && draft.kind == "multi") item("hint") { VaultNote(uiStr(R.string.vtree_multi_hint)) }
    }
}

/** 多账号里新增 / 修改一条（293 §五第 2、3 条）：名称必填，网址可选；密码行带［生成］；［保存］［放弃］。 */
@Composable
private fun EntryEditor(n: Node3, existing: Entry3?) {
    val router = AppGraph.router
    val c = QuetailTheme.colors
    var e by remember(existing?.id) { mutableStateOf(existing ?: Entry3(VaultCrypto.rid("e"))) }
    var showError by remember { mutableStateOf(false) }
    fun set(x: Entry3) { e = x; VaultSession.touch(); if (x.name.isNotBlank()) showError = false }
    fun save() {
        if (e.name.isBlank()) { showError = true; return }
        val toSave = e.copy(name = e.name.trim(), url = e.url.trim())
        AppGraph.scope.launch { if (VaultStore.saveEntry(n.id, toSave)) router.back() }
    }
    QuetailScreen(title = if (existing == null) uiStr(R.string.vtree_add_acct) else uiStr(R.string.vtree_edit_acct), onBack = { router.back() }) {
        item("name") {
            Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    QuetailFieldLabel(uiStr(R.string.reminder_place_name))
                    Spacer(Modifier.width(8.dp))
                    Text(uiStr(R.string.vtree_name_req), color = c.faint, style = TextStyle(fontSize = 12.sp))
                }
                VaultInput(e.name, { set(e.copy(name = it)) }, placeholder = uiStr(R.string.vtree_name_eg), onCard = false, height = 44.dp, error = showError)
                if (showError) Text(VaultTreeUi.NAME_REQUIRED, color = c.dangerText, style = TextStyle(fontSize = 12.5.sp))
            }
        }
        item("url") {
            Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    QuetailFieldLabel(uiStr(R.string.s_33fa921b))
                    Spacer(Modifier.width(8.dp))
                    Text(uiStr(R.string.vtree_url_opt), color = c.faint, style = TextStyle(fontSize = 12.sp))
                }
                VaultInput(e.url, { set(e.copy(url = it)) }, mono = true, onCard = false, height = 44.dp)
            }
        }
        item("user") { EditField(uiStr(R.string.vtree_acct), e.user, mono = true) { set(e.copy(user = it)) } }
        item("pwd") { EditField(uiStr(R.string.s_c839a8ff), e.pwd, mono = true, secure = true) { set(e.copy(pwd = it)) } }
        item("note") { EditField(uiStr(R.string.s_e0361480), e.note, multiline = true) { set(e.copy(note = it)) } }
        item("buttons") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuetailButton(uiStr(R.string.vtree_discard), { router.back() }, Modifier.weight(1f), kind = QuetailButtonKind.Secondary)
                QuetailButton(uiStr(R.string.common_save), { save() }, Modifier.weight(1f))
            }
        }
    }
}
