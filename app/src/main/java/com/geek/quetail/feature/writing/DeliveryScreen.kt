package com.geek.quetail.feature.writing

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.feature.chat.openSafeLink
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.launch

/** 只展示已知的失败原因，避免将原始接口报文直接显示给作者。 */
private fun reason(code: String) = uiStr(when (code) {
    "title" -> R.string.writing_bad_title
    "author" -> R.string.writing_bad_author
    "summary" -> R.string.writing_bad_summary
    "cover" -> R.string.writing_bad_cover
    "body" -> R.string.writing_bad_body
    "image", "image_size", "image_type" -> R.string.writing_bad_image
    "source" -> R.string.writing_bad_source
    "url" -> R.string.writing_bad_url
    "disabled", "credentials", "ip_whitelist", "permission", "binding" -> R.string.writing_permission
    "changed" -> R.string.writing_changed
    "busy" -> R.string.writing_syncing
    "unknown" -> R.string.writing_unsure
    "missing_draft", "conflict" -> R.string.writing_sync_conflict
    "rate_limit" -> R.string.writing_limited
    else -> R.string.writing_sync_fail
})

/** 人工确认发表与已入草稿箱保持不同状态。 */
@Composable
private fun Record(record: Delivery) {
    val message = when (record.stage) {
        "draft" -> uiStr(R.string.writing_synced)
        "published" -> uiStr(R.string.writing_published)
        "failed" -> reason(record.error)
        "syncing" -> uiStr(R.string.writing_syncing)
        else -> reason(record.stage)
    }
    val icon = when (record.stage) {
        "draft", "published" -> QuetailIconPaths.check
        "syncing" -> QuetailIconPaths.clock
        else -> QuetailIconPaths.alertTriangle
    }
    Notice(message, icon)
}

/** 只有作者确认后才发起操作。同步与链接登记是两个独立请求，打开平台不会改变状态。 */
@Composable
internal fun DeliveryScreen(api: WritingApi, version: Edition, back: () -> Unit) {
    var state by remember { mutableStateOf<ChannelStatus?>(null) }
    var failed by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val reload = { if (!busy) refresh += 1 }
    LaunchedEffect(refresh) {
        failed = false
        state = null
        try {
            state = api.status(version)
            failure = ""
        } catch (_: WritingFailure) {
            failed = true
        }
    }
    val snapshot = state
    val account = snapshot?.account
    val view = snapshot?.let { WritingRules.view(version, it) }
    val platform = channelName(version.channel)
    val name = listOfNotNull(platform, account?.label, account?.app_hint?.takeIf { it.isNotBlank() }).joinToString(" · ")
    val revision = versionName(version.revision)

    /** 确认内容和网络请求共用不可变版本、目标、链接和署名，不能在回调里偷换新值。 */
    fun confirm(url: String?) {
        if (busy || snapshot == null || !api.current()) return
        val signing = author.trim()
        val sync = url == null
        val label = uiStr(if (sync) R.string.writing_confirm_sync else R.string.writing_confirm_record)
        val message = if (sync) uiStr(R.string.writing_sync_confirm, version.title, revision, name,
            signing.ifBlank { uiStr(R.string.writing_none) }, version.images.size)
        else uiStr(R.string.writing_record_confirm, name, version.title, revision, url.orEmpty())
        WritingModule.confirm(QuetailAlert(title = label, message = message, confirmLabel = label) {
            if (!busy && api.current() && state === snapshot) {
                busy = true
                failure = ""
                scope.launch {
                    try {
                        val record = api.deliver(version, snapshot, signing, url)
                        state = snapshot.copy(records = listOf(record) + snapshot.records.filterNot { it.id == record.id })
                        input = ""
                    } catch (e: WritingFailure) {
                        failure = e.code
                    } finally {
                        busy = false
                    }
                }
            }
        })
    }

    QuetailScreen(uiStr(R.string.writing_deliver), onBack = back, onRefresh = reload, actions = {
        QuetailTopBarText(uiStr(R.string.writing_refresh), reload, enabled = !busy)
    }) {
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    Text(version.title, color = QuetailTheme.colors.text, style = QuetailType.sectionTitle)
                    Note(name + " · " + revision)
                    if (snapshot != null && account == null) Note(uiStr(R.string.writing_unbound))
                    view?.status?.let { Record(it) }
                    if (view?.status?.stage == "published") {
                        QuetailButton(uiStr(R.string.writing_open), {
                            if (api.current()) openSafeLink(view.status.url)
                        }, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary)
                    }
                }
            }
        }
        if (failed) item { ReadError(reload) }
        else if (snapshot == null) item { Loading() }
        if (failure.isNotEmpty()) item {
            QuetailErrorCard(reason(failure), actions = listOf(uiStr(R.string.writing_refresh) to reload))
        }
        if (busy) item { Notice(uiStr(R.string.writing_working)) }
        if (view?.canSync == true && failure.isEmpty()) item {
            val issue = WritingRules.issue(version, author)
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                    view.previous?.let { Notice(uiStr(R.string.writing_prior, it.revision), QuetailIconPaths.alertTriangle) }
                    QuetailTextField(author, { if (!busy) author = it }, Modifier.fillMaxWidth(),
                        placeholder = uiStr(R.string.writing_author))
                    if (issue != null) Notice(reason(issue), QuetailIconPaths.alertTriangle)
                    QuetailButton(uiStr(R.string.writing_sync), { confirm(null) }, Modifier.fillMaxWidth(),
                        enabled = !busy && issue == null)
                }
            }
        }
        item {
            QuetailSectionLabel(uiStr(R.string.writing_manual))
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                    Note(uiStr(R.string.writing_manual_hint))
                    CopyActions(api, version)
                    QuetailButton(uiStr(R.string.writing_editor), {
                        if (api.current()) openSafeLink(WritingRules.editors.getValue(version.channel))
                    }, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary)
                }
            }
        }
        if (view?.canRecord == true && failure.isEmpty()) item {
            val url = WritingRules.publishedUrl(version.channel, input)
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                    QuetailTextField(input, { if (!busy) input = it }, Modifier.fillMaxWidth(),
                        placeholder = uiStr(R.string.writing_url), error = input.isNotEmpty() && url == null)
                    if (input.isNotEmpty() && url == null) Notice(reason("url"), QuetailIconPaths.alertTriangle)
                    QuetailButton(uiStr(R.string.writing_record), { if (url != null) confirm(url) },
                        Modifier.fillMaxWidth(), QuetailButtonKind.Secondary, enabled = !busy && url != null)
                }
            }
        }
        val records = snapshot?.records.orEmpty().sortedByDescending { it.updated_at }
        if (records.isNotEmpty()) item { QuetailSectionLabel(uiStr(R.string.writing_records)) }
        items(records) { record ->
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    Note(listOf(record.label, versionName(record.revision), writeDate(record.updated_at))
                        .filter { it.isNotBlank() }.joinToString(" · "))
                    Record(record)
                    if (record.url.isNotBlank()) QuetailButton(uiStr(R.string.writing_open), {
                        if (api.current()) openSafeLink(record.url)
                    }, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary)
                }
            }
        }
    }
}
