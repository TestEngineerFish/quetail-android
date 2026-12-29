package com.geek.quetail.feature.mail

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 正文单独占用屏幕，不与列表、按钮争夺阅读宽度，也不在 WebView 运行任何邮件 HTML。 */
@Composable
internal fun MailReader(
    target: MailOpen, folderRole: String, back: () -> Unit, compose: (MailDraft, MailLetter?) -> Unit,
) {
    var header by remember(target) { mutableStateOf(target.row) }
    var detail by remember(target) { mutableStateOf<MailLetter?>(null) }
    var issue by remember(target) { mutableStateOf<MailIssue?>(null) }
    var pending by remember(target) { mutableStateOf<MailPart?>(null) }
    var refresh by remember(target) { mutableIntStateOf(0) }
    var busy by remember(target) { mutableStateOf(false) }
    var marking by remember(target) { mutableStateOf(false) }
    var moving by remember(target) { mutableStateOf(false) }
    var translated by remember(target) { mutableStateOf("") }
    var showTranslation by remember(target) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val delete = uiStr(R.string.mail_delete)

    /** 每次只执行一个显式写入或附件操作，不把上游异常交给 UI。 */
    fun act(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        issue = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: MailFailure) { issue = e.issue }
            catch (_: Exception) { issue = MailIssue.Network }
            finally { busy = false }
        }
    }

    /** 确认和发请求属于同一会话，本机偏好只保存不可逆指纹。 */
    fun requestTranslation(text: String) {
        if (translated.isNotBlank()) {
            showTranslation = !showTranslation
            return
        }
        val approved = mailTranslationConsentKey()
        if (approved == null) {
            issue = MailIssue.Login
            return
        }
        /** 首次确认后才上传正文，后续每段及最终显示前再验授权范围。 */
        fun perform() {
            if (mailTranslationConsentKey() != approved) { issue = MailIssue.Login; return }
            AppGraph.prefs.set(Prefs.K.mailTranslationConsent, approved)
            act {
                val result = try { translateMailBody(text, approved) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { throw MailFailure(MailIssue.Translation) }
                if (result == null || approved != mailTranslationConsentKey()) throw MailFailure(MailIssue.Login)
                translated = result
                showTranslation = true
            }
        }
        if (AppGraph.prefs[Prefs.K.mailTranslationConsent] == approved) perform()
        else AppGraph.router.confirm(QuetailAlert(uiStr(R.string.mail_consent), uiStr(R.string.mail_consent_hint),
            confirmLabel = uiStr(R.string.mail_translate), onConfirm = ::perform))
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val selected = pending
        pending = null
        if (uri != null && selected != null) act {
            MailStore.download(target.ref, selected, uri)
            AppGraph.router.showToast(uiStr(R.string.mail_saved_file))
        }
    }
    LaunchedEffect(target, refresh) {
        issue = null
        try {
            val letter = MailStore.read(target)
            header = letter.header
            detail = letter
            // 自动标记只占用已读开关，正文、翻译和回复不必等第二次连接。
            if (!letter.header.read) {
                marking = true
                try {
                    MailStore.flag(target.ref, false, true)
                    header = header?.copy(read = true)
                } finally { marking = false }
            }
        } catch (e: MailFailure) {
            if (target.viaNotice && (e.issue == MailIssue.Missing || e.issue == MailIssue.Changed)) back()
            else issue = e.issue
        }
    }
    val row = header
    if (moving) {
        val leave = { moving = false }
        BackHandler(onBack = leave)
        MoveMail(target.ref, leave, back)
        return
    }
    val current = detail
    QuetailScreen(uiStr(R.string.mail_title), onBack = back, actions = {
        if (current != null && row != null && !busy) {
            QuetailTopBarIcon(QuetailIconPaths.star, uiStr(if (row.star) R.string.mail_unstar else R.string.mail_star), {
                act {
                    MailStore.flag(row.ref, true, !row.star)
                    header = header?.copy(star = !row.star)
                }
            }, tint = if (row.star) QuetailTheme.colors.warning else QuetailTheme.colors.muted)
            QuetailMoreMenu(listOfNotNull(
                if (marking) null else QuetailMenuItem(uiStr(if (row.read) R.string.mail_mark_unread else R.string.mail_mark_read)) {
                    act {
                        MailStore.flag(row.ref, false, !row.read)
                        header = header?.copy(read = !row.read)
                        if (row.read) back()
                    }
                },
                QuetailMenuItem(uiStr(R.string.mail_move)) { moving = true },
                if (folderRole == "trash") null else QuetailMenuItem(delete, true) {
                    AppGraph.router.confirm(QuetailAlert(delete, uiStr(R.string.mail_delete_hint),
                        confirmLabel = delete, destructive = true) {
                        act { MailStore.move(row.ref, null); back() }
                    })
                },
            ))
        }
    }) {
        if (row != null) item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    Text(mailSubject(row.subject), style = QuetailType.detailTitle, color = QuetailTheme.colors.text)
                    Text(row.sender, style = QuetailType.rowTitle, color = QuetailTheme.colors.text)
                    if (current != null) {
                        if (current.from.isNotBlank() && current.from != row.sender) MailNote(current.from)
                        if (current.replyTo.isNotBlank() && current.replyTo != current.from)
                            MailNote(uiStr(R.string.mail_reply_to) + "  " + current.replyTo)
                        MailNote(uiStr(R.string.mail_to) + "  " + current.to)
                        if (current.cc.isNotBlank()) MailNote(uiStr(R.string.mail_cc) + "  " + current.cc)
                    }
                    MailNote(mailDate(row.date))
                }
            }
        }
        val failure = issue
        if (failure != null) item {
            when {
                failure == MailIssue.Login -> QuetailErrorCard(mailErrorText(failure),
                    actions = listOf(uiStr(R.string.shell_login_action) to { AppGraph.auth.goToLogin() }))
                current == null -> MailError(failure) { refresh += 1 }
                else -> MailError(failure)
            }
        }
        if (current == null) {
            if (failure == null) item { MailBusy() }
            return@QuetailScreen
        }
        item {
            // `self` 只在点回复 / 转发那一刻才用：回调里现取才是那一刻的真实账号，
            // 组合期直读 `.value` 既不订阅也拿不到点击时的值（#57 同类坑；事件回调里读 `.value` 本来就是对的）。
            fun selfEmail() = MailStore.snapshot.value?.accounts?.find { it.id == target.ref.account }?.email.orEmpty()
            QuetailFilterChips {
                QuetailButton(uiStr(R.string.mail_reply),
                    { compose(MailRules.reply(current, false, false, selfEmail()), null) }, enabled = !busy)
                QuetailButton(uiStr(R.string.mail_reply_all),
                    { compose(MailRules.reply(current, false, true, selfEmail()), null) }, kind = QuetailButtonKind.Secondary, enabled = !busy)
                QuetailButton(uiStr(R.string.mail_forward),
                    { compose(MailRules.reply(current, true, false, selfEmail()), current) }, kind = QuetailButtonKind.Secondary, enabled = !busy)
            }
        }
        if (busy) item { MailBusy(R.string.mail_busy) }
        if (current.fromHtml) item { MailNote(uiStr(R.string.mail_no_html)) }
        if (current.text.isNotBlank()) item {
            val label = when {
                showTranslation -> R.string.mail_original
                translated.isNotBlank() -> R.string.mail_translated
                else -> R.string.mail_translate
            }
            QuetailButton(uiStr(label), { requestTranslation(current.text) }, Modifier.fillMaxWidth(),
                QuetailButtonKind.Secondary, enabled = !busy)
        }
        val text = if (showTranslation) translated else current.text
        if (text.isBlank()) item { MailNote(uiStr(R.string.mail_empty_body)) }
        // 超长邮件分块排版，避免单个 Text 在大字号设备上超过 Compose 的最大布局尺寸。
        items(MailRules.paragraphs(text)) { part ->
            SelectionContainer { Text(part, style = QuetailType.body, color = QuetailTheme.colors.text) }
        }
        if (current.files.isNotEmpty()) item { QuetailSectionLabel(uiStr(R.string.mail_attached)) }
        items(current.files) { item ->
            QuetailGroupCard {
                QuetailListRow(item.name, sub = uiStr(R.string.mail_save_file),
                    leading = { QuetailIcon(QuetailIconPaths.paperclip, QuetailTheme.colors.muted) },
                    onClick = if (busy) null else ({
                        pending = item
                        save.launch(item.name)
                    }))
            }
        }
    }
}

/** 只显示服务器返回的可选择目标。无法安全移动时保留原信。 */
@Composable
private fun MoveMail(ref: MailRef, back: () -> Unit, done: () -> Unit) {
    var folders by remember { mutableStateOf<List<MailFolder>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<MailIssue?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(ref) {
        try { folders = MailStore.folders(ref.account).filterNot { it.path == ref.folder } }
        catch (e: MailFailure) { issue = e.issue }
    }
    QuetailScreen(uiStr(R.string.mail_move), onBack = back) {
        val problem = issue
        if (problem != null) item { MailError(problem) }
        if (busy || (problem == null && folders == null)) item { MailBusy() }
        if (folders?.isEmpty() == true) item { MailNote(uiStr(R.string.mail_none)) }
        items(folders.orEmpty()) { folder ->
            /** 移入废纸篓也等价于删除，必须二次确认。 */
            fun move() {
                if (busy) return
                busy = true
                scope.launch {
                    try { MailStore.move(ref, folder); done() }
                    catch (e: MailFailure) { issue = e.issue }
                    finally { busy = false }
                }
            }
            QuetailGroupCard {
                QuetailListRow(mailFolderName(folder), onClick = {
                    if (folder.role == "trash") AppGraph.router.confirm(QuetailAlert(uiStr(R.string.mail_delete),
                        uiStr(R.string.mail_delete_hint), confirmLabel = uiStr(R.string.mail_delete),
                        destructive = true, onConfirm = ::move))
                    else move()
                })
            }
        }
    }
}
