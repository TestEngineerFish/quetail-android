package com.geek.quetail.feature.mail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

/** 邮箱与目录的当前选择。统一收件箱不持有默认账号。 */
internal data class MailSelection(val account: String?, val folder: MailFolder = MailFolder("INBOX", "inbox"))

/** 读信返回时恢复刚才的列表。切目录或变更邮箱后整组丢弃，不能把旧的服务器搜索词带去另一账号。 */
private class MailListPosition {
    /** 只在页面存活期间保留，不写入系统 SavedState。 */
    val list = LazyListState()
    /** 本地筛选与用户同意的远端搜索分开记录。 */
    val search = mutableStateOf("")
    /** 非空仅表示用户主动点击过搜索服务器。 */
    val remote = mutableStateOf("")
    /** 从长列表返回时仍要包含刚刚打开的那一页。 */
    val limit = mutableIntStateOf(MailRules.PAGE)
    /** 刷新完成前继续显示当前结果，列表不会因暂时变空而跳回顶部。 */
    val pages = mutableStateOf<Map<String, MailPage>>(emptyMap())
}

/** 邮件只保留本机画面状态，不把授权、正文、收件人或 UID 放入路由与 SavedState。 */
@Composable
fun MailScreen() {
    val state by MailStore.snapshot.collectAsState()
    val storageError by MailStore.storageError.collectAsState()
    val target by MailNotices.requested.collectAsState()
    var location by remember { mutableStateOf(MailSelection(null)) }
    var menu by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    var renew by remember { mutableStateOf<MailAccount?>(null) }
    var opened by remember { mutableStateOf<MailOpen?>(null) }
    var compose by remember { mutableStateOf(MailEditor.active) }
    var update by remember { mutableIntStateOf(0) }
    val exit = { AppGraph.router.back(Route.Mail) }
    val snapshot = state
    if (snapshot == null) {
        QuetailScreen(uiStr(R.string.mail_title), onBack = exit) {
            if (storageError) item { MailError(MailIssue.Storage, MailStore::load) }
            else item { MailBusy() }
        }
        return
    }
    val position = remember(location, snapshot.accounts.map { it.id }) { MailListPosition() }
    LaunchedEffect(target, compose, setup) {
        val tap = target ?: return@LaunchedEffect
        if (compose != null || setup) return@LaunchedEffect
        val letter = MailStore.notice(tap)
        // 解密时可能又点了另一条，不能清掉新请求，更不能让旧请求覆盖新页面。
        if (!MailNotices.requested.compareAndSet(tap, null)) return@LaunchedEffect
        menu = false
        drafts = false
        location = MailSelection(null)
        opened = letter
    }
    /** 退出设置、阅读或文件夹时只返回一层。 */
    fun back() {
        when {
            setup -> { setup = false; renew = null }
            opened != null -> { opened = null; update++ }
            drafts -> drafts = false
            menu -> menu = false
            location.account != null -> location = MailSelection(null)
            else -> exit()
        }
    }
    /** 正在写的邮件在切换标签页时保留，任何时刻只允许有一份可发送的表单。 */
    fun edit(draft: MailDraft) {
        compose = MailEditor(draft).also { MailEditor.active = it }
    }
    BackHandler(initiated(menu, setup, drafts, location, opened)) { back() }
    if (setup) AppGraph.router.ProtectInlineEdit(Route.Mail)
    val selected = opened
    val editor = compose
    when {
        editor != null -> MailCompose(editor, snapshot.accounts) {
            compose = null
            MailEditor.active = null
            drafts = false
            update++
        }
        setup -> MailSetup(renew, ::back) {
            renew = null
            setup = false
            menu = false
            location = MailSelection(null)
        }
        selected != null -> key(selected) {
            MailReader(selected, location.folder.role, ::back) { draft, source ->
                compose = MailEditor(draft, source).also { MailEditor.active = it }
            }
        }
        drafts -> MailDrafts(snapshot.drafts, ::back, ::edit)
        menu -> MailAccounts(snapshot, ::back, { next ->
            location = next
            menu = false
        }, { drafts = true }, { account ->
            renew = account
            setup = true
        })
        snapshot.accounts.isEmpty() -> QuetailScreen(uiStr(R.string.mail_title), onBack = exit) {
            item {
                QuetailEmptyState(QuetailIconPaths.send, uiStr(R.string.mail_empty), hint = uiStr(R.string.mail_empty_hint),
                    action = uiStr(R.string.mail_add), onAction = { setup = true })
            }
        }
        else -> key(location) {
            val account = snapshot.accounts.find { it.id == location.account }
            if (location.account != null && account == null) {
                LaunchedEffect(Unit) { location = MailSelection(null) }
            } else MailList(snapshot, location, position, update, ::back, { menu = true },
                { edit(MailDraft(account?.id ?: snapshot.accounts.first().id)) }, { opened = MailOpen(it.ref, it, viaNotice = false) })
        }
    }
}

/** 根页交给系统导航处理，推入的子页才拦截返回手势。 */
private fun initiated(menu: Boolean, setup: Boolean, drafts: Boolean, location: MailSelection, opened: MailOpen?) =
    menu || setup || drafts || location.account != null || opened != null

/** 网络和协议错误仅使用固定文案。 */
internal fun mailErrorText(issue: MailIssue) = uiStr(when (issue) {
    MailIssue.Invalid -> R.string.mail_error_invalid
    MailIssue.Imap -> R.string.mail_error_imap
    MailIssue.Smtp -> R.string.mail_error_smtp
    MailIssue.Credentials -> R.string.mail_error_auth
    MailIssue.Changed -> R.string.mail_error_changed
    MailIssue.Storage -> R.string.mail_error_storage
    MailIssue.Network -> R.string.mail_error_network
    MailIssue.Unsupported -> R.string.mail_error_unsupported
    MailIssue.TooLarge -> R.string.mail_error_large
    MailIssue.Missing -> R.string.mail_error_missing
    MailIssue.Uncertain -> R.string.mail_error_uncertain
    MailIssue.Copy -> R.string.mail_error_copy
    MailIssue.Login -> R.string.mail_error_login
    MailIssue.Translation -> R.string.mail_error_translation
    MailIssue.Duplicate -> R.string.mail_error_duplicate
})

/** 保留原地重试入口；发送和删除等写入只能由用户明确触发。 */
@Composable
internal fun MailError(issue: MailIssue, retry: (() -> Unit)? = null) {
    QuetailErrorCard(mailErrorText(issue), actions = if (retry == null) emptyList() else listOf(uiStr(R.string.mail_retry) to retry))
}

/** 低强调行文使用主题的辅助文字色。 */
@Composable
internal fun MailNote(text: String) = Text(text, style = QuetailType.rowSub, color = QuetailTheme.colors.muted)

/** 进度既有图标也有明确文字。 */
@Composable
internal fun MailBusy(label: Int = R.string.mail_loading) {
    Row(horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2), verticalAlignment = Alignment.CenterVertically) {
        QuetailIcon(QuetailIconPaths.clock, QuetailTheme.colors.muted)
        MailNote(uiStr(label))
    }
}

/** 无主题时仅提供显示用标题，不能把它写入用户的原邮件。 */
internal fun mailSubject(value: String) = value.ifBlank { uiStr(R.string.mail_no_subject) }

/** 时间按设备时区显示。 */
internal fun mailDate(time: Long) = if (time <= 0) "" else
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))

/** 文件夹路径保留原文，已知角色翻译显示。 */
internal fun mailFolderName(folder: MailFolder) = when (folder.role) {
    "inbox" -> uiStr(R.string.mail_inbox)
    "sent" -> uiStr(R.string.mail_sent)
    "drafts" -> uiStr(R.string.mail_drafts)
    "trash" -> uiStr(R.string.mail_trash)
    "archive" -> uiStr(R.string.mail_archive)
    "junk" -> uiStr(R.string.mail_junk)
    else -> folder.path
}

/** 统一列表与真实文件夹复用页面；本机搜索绝不主动向服务商传输关键词。 */
@Composable
private fun MailList(
    state: MailSnapshot, location: MailSelection, position: MailListPosition, update: Int, back: () -> Unit, menu: () -> Unit,
    compose: () -> Unit, open: (MailHeader) -> Unit,
) {
    val errors by MailStore.failures.collectAsState()
    val syncing by MailStore.refreshing.collectAsState()
    val selected = state.accounts.filter { location.account == null || location.account == it.id }
    var search by position.search
    var remote by position.remote
    var limit by position.limit
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var pages by position.pages
    var loadErrors by remember { mutableStateOf<Map<String, MailIssue>>(emptyMap()) }
    val local = location.folder.role == "inbox" && remote.isBlank() && limit == MailRules.PAGE
    val ids = selected.map { it.id }
    val actual = if (local) state.inbox.filterKeys { it in ids } else pages
    val rows = remember(actual, search, remote) {
        actual.values.flatMap { it.rows }.filter {
            search.isBlank() || remote.isNotEmpty() || listOf(it.sender, it.subject, it.snippet).any { field ->
                field.contains(search.trim(), ignoreCase = true)
            }
        }.sortedByDescending { it.date }
    }
    val loading = busy || (local && syncing.any { it in ids })
    val list = position.list
    val scope = rememberCoroutineScope()
    val reload = { refresh += 1 }
    LaunchedEffect(ids, remote, limit, refresh, update) {
        if (local) {
            if (refresh > 0) MailStore.refresh()
            return@LaunchedEffect
        }
        busy = true
        loadErrors = emptyMap()
        try {
            coroutineScope {
                ids.forEach { id ->
                    launch {
                        try {
                            val page = MailStore.page(id, location.folder.path, limit, remote)
                            pages = pages + (id to page)
                        } catch (e: MailFailure) {
                            loadErrors = loadErrors + (id to e.issue)
                        }
                    }
                }
            }
        } finally {
            busy = false
        }
    }
    // 等滚动停下后只读附近可见的摘要，正文阅读不必等这批结束。
    val start = list.firstVisibleItemIndex.coerceAtMost(rows.size)
    val nearby = rows.drop((start - 2).coerceAtLeast(0)).take(9)
    LaunchedEffect(nearby.map { it.ref }) {
        delay(400)
        for ((id, missing) in nearby.filter { it.snippet.isEmpty() }.groupBy { it.ref.account }) {
            try {
                val snippets = MailStore.snippets(id, missing)
                val page = pages[id] ?: continue
                pages = pages + (id to page.copy(rows = page.rows.map { it.copy(snippet = snippets[it.ref] ?: it.snippet) }))
            } catch (_: MailFailure) {
                // 摘要是补充信息，失败不影响原信头与阅读入口。
            }
        }
    }
    val title = if (location.account == null) uiStr(R.string.mail_all) else mailFolderName(location.folder)
    QuetailScreen(title, onBack = back, refreshing = loading, onRefresh = reload, listState = list, actions = {
        QuetailTopBarIcon(QuetailIconPaths.folder, uiStr(R.string.mail_accounts), menu)
        QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.mail_compose), compose)
    }) {
        if (location.account != null) item { MailNote(selected.first().email) }
        item {
            QuetailSearchField(search, {
                if (it.length <= 300) {
                    if (remote.isNotEmpty()) pages = emptyMap()
                    search = it
                    remote = ""
                    limit = MailRules.PAGE
                }
            }, placeholder = uiStr(R.string.mail_search))
        }
        if (search.isNotBlank() && remote.isBlank()) item {
            QuetailButton(uiStr(R.string.mail_search_remote), { pages = emptyMap(); remote = search.trim() }, Modifier.fillMaxWidth(),
                kind = QuetailButtonKind.Secondary)
        }
        if (loading) item { MailBusy(R.string.mail_syncing) }
        val issues = (if (local) errors else loadErrors).filterKeys { it in ids }
        issues.forEach { (id, issue) ->
            item {
                val account = selected.first { it.id == id }
                QuetailErrorCard(account.email, body = mailErrorText(issue),
                    actions = listOf(uiStr(R.string.mail_retry) to reload, uiStr(R.string.mail_accounts) to menu))
            }
        }
        if (rows.isEmpty() && !loading && issues.isEmpty() && actual.isNotEmpty()) item {
            QuetailEmptyState(QuetailIconPaths.send, uiStr(if (search.isBlank()) R.string.mail_empty_box else R.string.mail_no_results))
        }
        items(rows, key = { it.ref.account + ":" + it.ref.validity + ":" + it.ref.uid }) { row ->
            val owner = selected.find { it.id == row.ref.account }
            MailRow(row, owner?.email?.takeIf { selected.size > 1 }, { open(row) }) { star ->
                scope.launch {
                    try {
                        MailStore.flag(row.ref, star, !(if (star) row.star else row.read))
                        if (!local) reload()
                    } catch (e: MailFailure) {
                        AppGraph.router.showToast(mailErrorText(e.issue))
                    }
                }
            }
        }
        if (actual.values.any { it.more } && !loading && limit < 2000) item {
            QuetailButton(uiStr(R.string.mail_more), { limit = (limit + MailRules.PAGE).coerceAtMost(2000) },
                Modifier.fillMaxWidth(), QuetailButtonKind.Secondary)
        }
    }
}

/** 未读用中性圆点和字重；星标、附件只用线性图标。 */
@Composable
private fun MailRow(row: MailHeader, account: String?, open: () -> Unit, change: (Boolean) -> Unit) {
    val c = QuetailTheme.colors
    val weight = if (row.read) FontWeight.Normal else QuetailType.weight650
    QuetailCard(onClick = open) {
        Row(horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp1)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    if (!row.read) Box(Modifier.size(QuetailDimens.statusDot).background(c.text, CircleShape))
                    Text(row.sender.ifBlank { uiStr(R.string.mail_unknown) }, style = QuetailType.rowTitle, color = c.text,
                        fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (row.attached) QuetailIcon(QuetailIconPaths.paperclip, c.muted, contentDescription = uiStr(R.string.mail_attached))
                    if (row.star) QuetailIcon(QuetailIconPaths.star, c.warning, contentDescription = uiStr(R.string.mail_star))
                }
                Text(mailSubject(row.subject), color = c.text, style = QuetailType.body, fontWeight = weight,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (row.snippet.isNotBlank()) Text(row.snippet, style = QuetailType.rowSub, color = c.muted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                MailNote(listOfNotNull(account, mailDate(row.date)).joinToString(" · "))
            }
            QuetailMoreMenu(listOf(
                QuetailMenuItem(uiStr(if (row.read) R.string.mail_mark_unread else R.string.mail_mark_read)) { change(false) },
                QuetailMenuItem(uiStr(if (row.star) R.string.mail_unstar else R.string.mail_star)) { change(true) },
            ))
        }
    }
}

/** 本机草稿按创建时间倒序。结果未知的发件只让作者核对，不让旧表单直接重放。 */
@Composable
private fun MailDrafts(items: List<MailDraft>, back: () -> Unit, edit: (MailDraft) -> Unit) {
    val scope = rememberCoroutineScope()
    QuetailScreen(uiStr(R.string.mail_local_drafts), onBack = back) {
        if (items.isEmpty()) item { QuetailEmptyState(QuetailIconPaths.file, uiStr(R.string.mail_empty_drafts)) }
        items(items) { draft ->
            QuetailCard(onClick = { edit(draft) }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(mailSubject(draft.subject), style = QuetailType.rowTitle, color = QuetailTheme.colors.text)
                            MailNote(draft.to)
                        }
                        QuetailMoreMenu(listOf(QuetailMenuItem(uiStr(R.string.mail_delete_draft), true) {
                            AppGraph.router.confirm(QuetailAlert(uiStr(R.string.mail_delete_draft), uiStr(R.string.mail_delete_draft_hint),
                                confirmLabel = uiStr(R.string.mail_delete), destructive = true) {
                                scope.launch {
                                    try { MailStore.discard(draft) }
                                    catch (e: MailFailure) { AppGraph.router.showToast(mailErrorText(e.issue)) }
                                }
                            })
                        }))
                    }
                    if (draft.pending.isNotEmpty()) MailError(MailIssue.Uncertain)
                }
            }
        }
    }
}
