package com.geek.quetail.feature.mail

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.launch

/** 切标签页时保留正在编辑的表单。发送中的状态也属于同一个对象，不能靠反复进出页面重复发信。 */
internal class MailEditor(val original: MailDraft, val forward: MailLetter? = null) {
    /** 当前表单不会进入系统 SavedState。 */
    var draft by mutableStateOf(original)
    /** 同一时间只允许一次写入或附件读取。 */
    var busy by mutableStateOf(false)
    /** 返回页面时也要能看到确切操作结果。 */
    var issue by mutableStateOf<MailIssue?>(null)
    /** 已完成一次发送、保存或放弃，交由页面退出。 */
    var finished by mutableStateOf(false)
    /** 防止重复复制原邮件的附件。 */
    var included by mutableStateOf(false)
    /** 仅记录本次选择的临时文件，关闭后清理不再引用的内容。 */
    val temporary = mutableListOf<DraftFile>()

    /** 已经确认的发送不随页面旋转而中止。只在加密草稿成功记账后允许投递。 */
    fun perform(block: suspend () -> Unit) {
        if (busy || finished) return
        busy = true
        issue = null
        AppGraph.scope.launch {
            try { block() }
            catch (e: MailFailure) {
                issue = e.issue
                val saved = MailStore.snapshot.value?.drafts?.find { it.id == draft.id }
                if (saved != null && saved.pending.isNotEmpty()) draft = saved
            } finally { busy = false }
        }
    }

    /** 退出编辑后只清理无引用的附件；清理失败由下次启动回收，不能误报已发送邮件失败。 */
    suspend fun close() {
        runCatching { MailStore.cleanup(temporary) }
        finished = true
    }

    companion object {
        /** 仅设备本机的临时状态，不在账号快照或路由里暴露正文。 */
        var active: MailEditor? = null
    }
}

/** 写信、回复、转发和继续本机草稿共用同一套明确的发件确认。 */
@Composable
internal fun MailCompose(editor: MailEditor, accounts: List<MailAccount>, done: () -> Unit) {
    val draft = editor.draft
    val pending = draft.pending.isNotBlank()
    val account = accounts.find { it.id == draft.account }
    val enabled = !editor.busy && !pending
    // 草稿保存态要跟着快照走（`collectAsState` 订阅）：组合里直读 `.value` 不订阅，
    // 存稿成功后「已存 / 未存」的判断还停在旧快照上（#57 同类坑）。
    val mailSnapshot by MailStore.snapshot.collectAsState()
    val persisted = mailSnapshot?.drafts?.find { it.id == draft.id }
    val remaining = MailRules.MAX_FILES - draft.files.sumOf { it.size }
    var more by remember { mutableStateOf(draft.cc.isNotEmpty() || draft.bcc.isNotEmpty()) }
    LaunchedEffect(editor.finished) { if (editor.finished) done() }

    /** 对修改过或尚未保存的引用邮件也提供本机存稿。 */
    fun save() {
        if (enabled) editor.perform {
            MailStore.save(draft)
            AppGraph.router.showToast(uiStr(R.string.mail_saved_draft))
            editor.close()
        }
    }

    /** 关闭前明确询问是否放弃临时修改，已保存的版本不受影响。 */
    fun back() {
        if (editor.busy) return
        val dirty = if (persisted != null) draft != persisted else
            draft.to.isNotBlank() || draft.cc.isNotBlank() || draft.bcc.isNotBlank() ||
                draft.subject.isNotBlank() || draft.text.isNotBlank() || draft.files.isNotEmpty()
        if (!dirty || pending) editor.perform { editor.close() }
        else AppGraph.router.confirm(QuetailAlert(uiStr(R.string.mail_unsaved), uiStr(R.string.mail_unsaved_hint),
            confirmLabel = uiStr(R.string.mail_discard), destructive = true) {
            editor.perform { editor.close() }
        })
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && enabled) editor.perform {
            val file = MailStore.attach(uri, remaining)
            editor.temporary += file
            editor.draft = draft.copy(files = draft.files + file)
        }
    }
    BackHandler { back() }
    QuetailScreen(uiStr(R.string.mail_compose), onBack = ::back, actions = {
        QuetailTopBarText(uiStr(R.string.mail_save_draft), ::save, enabled = enabled)
    }, bottomBar = {
        QuetailBottomBar {
            QuetailButton(uiStr(R.string.mail_attach),
                { picker.launch(arrayOf("*/*")) }, Modifier.weight(1f), QuetailButtonKind.Secondary,
                enabled = enabled && remaining > 0 && draft.files.size < 20)
            QuetailButton(uiStr(R.string.mail_send), {
                if (account != null && enabled) {
                    val recipients = listOf(draft.to, draft.cc, draft.bcc).filter { it.isNotBlank() }.joinToString(", ")
                    AppGraph.router.confirm(QuetailAlert(
                        uiStr(R.string.mail_send_now), uiStr(R.string.mail_send_hint, account.email, recipients,
                            mailSubject(draft.subject), draft.files.size), confirmLabel = uiStr(R.string.mail_send),
                    ) {
                        if (editor.draft == draft && editor === MailEditor.active) editor.perform {
                            MailStore.send(draft)
                            AppGraph.router.showToast(uiStr(R.string.mail_sent_ok))
                            editor.close()
                        }
                    })
                }
            }, Modifier.weight(1f), enabled = enabled && account != null && MailRules.validDraft(draft))
        }
    }) {
        if (editor.busy) item { MailBusy(R.string.mail_busy) }
        val problem = if (pending) MailIssue.Uncertain else editor.issue
        if (problem != null) item { MailError(problem) }
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    QuetailFieldLabel(uiStr(R.string.mail_from))
                    if (persisted != null || accounts.size <= 1) {
                        Text(account?.email.orEmpty(), color = QuetailTheme.colors.text, style = QuetailType.rowTitle)
                    } else QuetailFilterChips {
                        accounts.forEach { a ->
                            QuetailTagPill(a.email, a.id == draft.account, {
                                if (enabled) editor.draft = draft.copy(account = a.id)
                            })
                        }
                    }
                    QuetailTextField(draft.to, { if (enabled) editor.draft = draft.copy(to = it) }, placeholder = uiStr(R.string.mail_to))
                    if (more) {
                        QuetailTextField(draft.cc, { if (enabled) editor.draft = draft.copy(cc = it) }, placeholder = uiStr(R.string.mail_cc))
                        QuetailTextField(draft.bcc, { if (enabled) editor.draft = draft.copy(bcc = it) }, placeholder = uiStr(R.string.mail_bcc))
                    } else QuetailTopBarText(uiStr(R.string.mail_more_to), { more = true })
                    QuetailTextField(draft.subject, { if (enabled) editor.draft = draft.copy(subject = it) },
                        placeholder = uiStr(R.string.mail_subject))
                }
            }
        }
        item {
            QuetailTextField(draft.text, { if (enabled) editor.draft = draft.copy(text = it) },
                placeholder = uiStr(R.string.mail_body), singleLine = false, maxLines = 16, minHeight = QuetailDimens.rowMinHSub * 3)
        }
        val source = editor.forward
        if (source != null && source.files.isNotEmpty() && !editor.included) item {
            QuetailButton(uiStr(R.string.mail_forward_files), {
                editor.perform {
                    if (draft.files.size + source.files.size > 20) throw MailFailure(MailIssue.TooLarge)
                    var left = remaining
                    val added = source.files.map {
                        val copy = MailStore.forward(source.header.ref, it, left)
                        left -= copy.size
                        editor.temporary += copy
                        copy
                    }
                    editor.draft = draft.copy(files = draft.files + added)
                    editor.included = true
                }
            }, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary, enabled)
        }
        items(draft.files) { item ->
            QuetailGroupCard {
                QuetailListRow(item.name, sub = item.size.toString() + " B", trailing = {
                    if (enabled) QuetailMoreMenu(listOf(QuetailMenuItem(uiStr(R.string.mail_remove_file), true) {
                        AppGraph.router.confirm(QuetailAlert(uiStr(R.string.mail_remove_file),
                            uiStr(R.string.mail_remove_file_hint, item.name), confirmLabel = uiStr(R.string.mail_remove_file),
                            destructive = true) { if (!editor.busy) editor.draft = editor.draft.copy(files = editor.draft.files - item) })
                    }))
                })
            }
        }
    }
}
