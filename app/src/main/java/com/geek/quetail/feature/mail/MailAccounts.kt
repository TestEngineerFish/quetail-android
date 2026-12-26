package com.geek.quetail.feature.mail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.NotificationPermission
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.feature.chat.openSafeLink
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.launch

/** 账号、目录与提醒放在同一页，展开某个邮箱时才列服务器文件夹。 */
@Composable
internal fun MailAccounts(
    snapshot: MailSnapshot, back: () -> Unit, choose: (MailSelection) -> Unit,
    drafts: () -> Unit, setup: (MailAccount?) -> Unit,
) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var folders by remember(expanded) { mutableStateOf<List<MailFolder>?>(null) }
    var issue by remember(expanded) { mutableStateOf<MailIssue?>(null) }
    val tick by NotificationPermission.tick.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(expanded, refresh) {
        val id = expanded ?: return@LaunchedEffect
        issue = null
        try { folders = MailStore.folders(id) }
        catch (e: MailFailure) { issue = e.issue }
    }
    QuetailScreen(uiStr(R.string.mail_accounts), onBack = back,
        actions = { QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.mail_add), { setup(null) }) }) {
        item {
            QuetailGroupCard {
                Column {
                    QuetailListRow(uiStr(R.string.mail_all), trailing = { MailCount(snapshot.unread) },
                        onClick = { choose(MailSelection(null)) }, chevron = true)
                    QuetailRowDivider()
                    QuetailListRow(uiStr(R.string.mail_local_drafts), trailing = { MailCount(snapshot.drafts.size) },
                        onClick = drafts, chevron = true)
                }
            }
        }
        snapshot.accounts.forEach { account ->
            item {
                QuetailCard(onClick = { expanded = if (expanded == account.id) null else account.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                        Text(account.email, style = QuetailType.rowTitle, color = QuetailTheme.colors.text, modifier = Modifier.weight(1f))
                        MailCount(snapshot.inbox[account.id]?.unread ?: 0)
                        QuetailMoreMenu(listOf(
                            QuetailMenuItem(uiStr(R.string.mail_renew)) { setup(account) },
                            QuetailMenuItem(uiStr(R.string.mail_remove), true) {
                                AppGraph.router.confirm(QuetailAlert(
                                    uiStr(R.string.mail_remove), uiStr(R.string.mail_remove_hint, account.email),
                                    confirmLabel = uiStr(R.string.mail_remove), destructive = true,
                                ) {
                                    scope.launch {
                                        try {
                                            MailStore.remove(account.id)
                                            expanded = null
                                            if (MailStore.snapshot.value?.accounts.isNullOrEmpty()) back()
                                        } catch (e: MailFailure) { issue = e.issue }
                                    }
                                })
                            },
                        ))
                    }
                }
            }
            if (expanded == account.id) {
                item {
                    QuetailGroupCard {
                        Column {
                            QuetailListRow(uiStr(R.string.mail_notify), sub = uiStr(R.string.mail_notify_hint),
                                trailing = {
                                    QuetailSwitch(account.notify, { on ->
                                        if (on) NotificationPermission.requestIfNeeded()
                                        scope.launch {
                                            try { MailStore.reminders(account.id, on) }
                                            catch (e: MailFailure) { issue = e.issue }
                                        }
                                    })
                                })
                            if (account.notify && tick >= 0 && NotificationPermission.status() != NotificationPermission.Status.Granted) {
                                QuetailListRow(uiStr(R.string.mail_notify_settings), chevron = true, onClick = NotificationPermission::enableTapped)
                            }
                        }
                    }
                }
                val problem = issue
                if (problem != null) item { MailError(problem) { refresh += 1 } }
                else if (folders == null) item { MailBusy() }
                items(folders.orEmpty()) { folder ->
                    QuetailGroupCard {
                        QuetailListRow(mailFolderName(folder), leading = { QuetailIcon(QuetailIconPaths.folder, QuetailTheme.colors.muted) },
                            chevron = true, onClick = { choose(MailSelection(account.id, folder)) })
                    }
                }
            }
        }
        item { QuetailButton(uiStr(R.string.mail_add), { setup(null) }, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary) }
    }
}

/** 未读数字走等宽文字，零不占位。 */
@Composable
internal fun MailCount(n: Int) {
    if (n > 0) Text(n.toString(), style = QuetailType.mono, color = QuetailTheme.colors.muted)
}

/** 平台名用本地翻译。 */
private fun providerName(p: MailProvider) = uiStr(when (p.id) {
    "gmail" -> R.string.mail_gmail
    "qq" -> R.string.mail_qq
    "aliyun-qiye" -> R.string.mail_ali
    else -> R.string.mail_custom
})

/** 和 PC AccountSetup.tsx 相同的官方帮助链接；不把邮箱、密码拼进链接。 */
private fun guide(p: MailProvider) = when (p.helpKey) {
    "gmail" -> "https://myaccount.google.com/apppasswords"
    "qq" -> "https://help.mail.qq.com/detail/108/1088"
    "aliyun" -> "https://help.aliyun.com/zh/document_detail/444269.html"
    else -> null
}

/** 地址优先，自动识别常用域名；自定义服务只有强制 STARTTLS 和直连 TLS 两种模式。 */
@Composable
internal fun MailSetup(original: MailAccount?, back: () -> Unit, saved: () -> Unit) {
    val providers = MailStore.providers
    var email by remember { mutableStateOf(original?.email.orEmpty()) }
    var manual by remember { mutableStateOf(original?.provider) }
    val provider = providers.find { it.id == manual } ?: MailRules.detect(email, providers)
    var imap by remember(provider) { mutableStateOf(original?.imap ?: provider?.imap ?: MailHost("", 993, true)) }
    var smtp by remember(provider) { mutableStateOf(original?.smtp ?: provider?.smtp ?: MailHost("", 465, true)) }
    // 地址、平台、主机或加密模式任一变化，旧授权码立即退出当前组合，禁止转填给其他服务器。
    var secret by remember(email, provider, imap, smtp) { mutableStateOf("") }
    var issue by remember { mutableStateOf<MailIssue?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val label = when (provider?.id) {
        "gmail" -> R.string.mail_app_password
        "qq" -> R.string.mail_code
        "aliyun-qiye" -> R.string.mail_client_password
        else -> R.string.mail_password
    }
    val help = when (provider?.id) {
        "gmail" -> R.string.mail_gmail_hint
        "qq" -> R.string.mail_qq_hint
        "aliyun-qiye" -> R.string.mail_ali_hint
        else -> R.string.mail_custom_hint
    }
    QuetailScreen(uiStr(if (original == null) R.string.mail_add else R.string.mail_renew), onBack = back) {
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                    QuetailFieldLabel(uiStr(R.string.mail_address))
                    if (original != null) Text(email, style = QuetailType.rowTitle, color = QuetailTheme.colors.text)
                    else {
                        QuetailTextField(email, {
                            if (!busy) { email = it; issue = null }
                        }, placeholder = "name@example.com", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        QuetailFieldLabel(uiStr(R.string.mail_provider))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                            providers.forEach { option ->
                                QuetailTagPill(providerName(option), provider == option,
                                    { if (!busy) { manual = option.id; issue = null } })
                            }
                        }
                    }
                    if (provider != null) {
                        MailNote(uiStr(help))
                        guide(provider)?.let { url ->
                            QuetailButton(uiStr(R.string.mail_help), { openSafeLink(url) }, kind = QuetailButtonKind.Secondary)
                        }
                    }
                }
            }
        }
        // 新地址既没有可靠的自动识别结果、又没有手选平台时，禁止输入或导入授权码。
        if (provider == null) return@QuetailScreen
        val account = original ?: MailAccount(email = email.trim(), provider = provider.id, imap = imap, smtp = smtp)
        if (provider.id == "custom" && original == null) {
            item { HostFields("IMAP", imap) { if (!busy) imap = it } }
            item { HostFields("SMTP", smtp) { if (!busy) smtp = it } }
        } else item { MailNote("IMAP    " + imap.host + ":" + imap.port + "\nSMTP   " + smtp.host + ":" + smtp.port) }
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    QuetailFieldLabel(uiStr(label))
                    QuetailTextField(secret, { if (!busy) secret = it }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    if (!busy && provider.id != "custom" && provider.imap == imap && provider.smtp == smtp) {
                        MailVaultButton(email, provider.id) { secret = it }
                    }
                }
            }
        }
        issue?.let { item { MailError(it) } }
        if (busy) item { MailBusy(R.string.mail_testing) }
        item {
            QuetailButton(uiStr(if (original == null) R.string.mail_test_add else R.string.mail_verify), {
                if (!busy) {
                    val password = if (provider.id == "gmail") secret.filterNot(Char::isWhitespace) else secret
                    busy = true
                    issue = null
                    scope.launch {
                        try {
                            MailStore.add(account, password, original != null)
                            secret = ""
                            if (account.notify) NotificationPermission.requestIfNeeded()
                            saved()
                        } catch (e: MailFailure) { issue = e.issue }
                        finally { busy = false }
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && secret.isNotBlank() && MailRules.validAccount(account))
        }
    }
}

/** 端口和主机分开输入，TLS 选项不提供明文协议。 */
@Composable
private fun HostFields(name: String, spec: MailHost, update: (MailHost) -> Unit) {
    QuetailCard {
        Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
            QuetailFieldLabel(name + " · " + uiStr(R.string.mail_host))
            QuetailTextField(spec.host, { update(spec.copy(host = it.trim())) }, placeholder = name.lowercase() + ".example.com")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                QuetailTextField(if (spec.port == 0) "" else spec.port.toString(), {
                    if (it.length <= 5 && it.all(Char::isDigit)) update(spec.copy(port = it.toIntOrNull() ?: 0))
                }, Modifier.weight(1f), placeholder = uiStr(R.string.mail_port), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                QuetailTagPill("TLS", spec.secure, { update(spec.copy(secure = true)) })
                QuetailTagPill("STARTTLS", !spec.secure, { update(spec.copy(secure = false)) })
            }
        }
    }
}
