package com.geek.quetail.feature.writing

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.feature.chat.ChatMarkdownText
import com.geek.quetail.feature.chat.openSafeLink
import com.geek.quetail.navigation.Route
import com.geek.quetail.net.LoginState
import com.geek.quetail.net.Prefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** 新账号使用全新组合树，私人文章和链接表单都不进入 SavedState 或本地文件。 */
@Composable
fun WritingScreen() {
    val generation by WritingModule.generation.collectAsState()
    val login by AppGraph.auth.login.collectAsState()
    val prefs by AppGraph.prefs.snapshot.collectAsState()
    val owner = (login as? LoginState.SignedIn)?.user?.id
    val epoch = generation
    if (owner == null || epoch == null) {
        val scope = rememberCoroutineScope()
        QuetailScreen(uiStr(R.string.writing_title), onBack = { AppGraph.router.back() }) {
            item {
                QuetailErrorCard(uiStr(R.string.writing_session_error),
                    actions = listOf(uiStr(R.string.writing_retry) to { scope.launch { AppGraph.auth.refresh() }; Unit }))
            }
        }
        return
    }
    key(owner, epoch, prefs[Prefs.K.serverUrl]) {
        val api = remember { WritingApi(owner, epoch, AppGraph.http.server) }
        DisposableEffect(api) { onDispose { WritingModule.dismiss() } }
        Library(api)
    }
}

/** 全部渠道使用同一份本地文案。 */
internal fun channelName(channel: String) = uiStr(when (channel) {
    "wechat" -> R.string.writing_wechat
    "zhihu" -> R.string.writing_zhihu
    "juejin" -> R.string.writing_juejin
    "csdn" -> R.string.writing_csdn
    else -> R.string.writing_main
})

/** 版本号在历史、阅读页及交稿确认中保持一致。 */
internal fun versionName(number: Int) = uiStr(R.string.writing_revision, number)

/** 仅使用系统的本地日期时间格式，时间戳来自服务器。 */
internal fun writeDate(stamp: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(stamp))

/** 辅助文案落在中性灰上，保留大字号换行。 */
@Composable
internal fun Note(text: String) = Text(text, style = QuetailType.rowSub, color = QuetailTheme.colors.muted)

/** 进度与结果同时有文字和图标，不依赖颜色区分。 */
@Composable
internal fun Notice(text: String, icon: String = QuetailIconPaths.clock) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
        QuetailIcon(icon, QuetailTheme.colors.muted)
        Note(text)
    }
}

/** 没回包时与空列表分开。 */
@Composable
internal fun Loading() = Notice(uiStr(R.string.writing_loading))

/** 失败提供原地重试，写入请求不能被这个读操作自动重放。 */
@Composable
internal fun ReadError(reload: () -> Unit) = QuetailErrorCard(
    uiStr(R.string.writing_error), actions = listOf(uiStr(R.string.writing_retry) to reload),
)

/** 列表按页追加，搜词改变即取消上次请求。返回列表保留本次阅读前的位置。 */
@Composable
private fun Library(api: WritingApi) {
    var tab by remember { mutableIntStateOf(0) }
    var opened by remember {
        val restored = WritingModule.edit?.takeIf { it.api.current() }?.source
        mutableStateOf(restored?.let { it.article_id to it.channel })
    }
    var query by remember { mutableStateOf("") }
    var offset by remember(query) { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var page by remember(query) { mutableStateOf<WritingPage<Manuscript>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val list = key(query) { rememberLazyListState() }
    val reader = opened
    if (reader != null) {
        Article(api, reader.first, reader.second) { opened = null }
        return
    }
    val back = { AppGraph.router.back(Route.Writing) }
    if (tab == 2) {
        ComposeTopic(api, { tab = 0 }, { tab = 1 })
        return
    }
    if (tab == 1) {
        Tasks(api, { tab = 0 }, { tab = 2 }) { opened = it to "main" }
        return
    }
    LaunchedEffect(query, offset, refresh) {
        failed = false
        busy = true
        if (query.isNotEmpty()) delay(300)
        try {
            val result = api.list(query.trim(), offset)
            val previous = if (offset == 0) emptyList() else page?.items.orEmpty().take(offset)
            page = result.copy(items = (previous + result.items).distinctBy { it.article_id })
        } catch (_: WritingFailure) {
            failed = true
        } finally {
            busy = false
        }
    }
    val reload = { offset = 0; refresh += 1 }
    QuetailScreen(
        uiStr(R.string.writing_title), onBack = back, listState = list, refreshing = busy, onRefresh = reload,
        actions = { QuetailTopBarText(uiStr(R.string.writing_new), { tab = 2 }, strong = true) },
    ) {
        item { QuetailSearchField(query, { if (WritingRules.length(it) <= 500) query = it }, placeholder = uiStr(R.string.writing_search)) }
        item {
            QuetailGroupCard {
                QuetailListRow(uiStr(R.string.writing_jobs), leading = { QuetailIcon(QuetailIconPaths.task, QuetailTheme.colors.muted) },
                    chevron = true, onClick = { tab = 1 })
            }
        }
        if (failed) item { ReadError(reload) }
        if (busy && page == null) item { Loading() }
        val loaded = page ?: return@QuetailScreen
        if (loaded.items.isEmpty()) item {
            QuetailEmptyState(QuetailIconPaths.file, uiStr(if (query.isBlank()) R.string.writing_empty else R.string.writing_no_match))
        } else {
            item { QuetailSectionLabel(uiStr(R.string.writing_library), trailing = loaded.total.toString()) }
            items(loaded.items) { manuscript ->
                QuetailCard(onClick = { opened = manuscript.article_id to manuscript.matched_channel }) {
                    Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                        Text(manuscript.title, style = QuetailType.rowTitle, color = QuetailTheme.colors.text)
                        if (manuscript.summary.isNotBlank()) Text(manuscript.summary, style = QuetailType.rowSub,
                            color = QuetailTheme.colors.muted, maxLines = 2)
                        Note((listOf(writeDate(manuscript.updated_at), versionName(manuscript.revision)) +
                            manuscript.channels.map(::channelName)).joinToString(" · "))
                    }
                }
            }
            if (loaded.total > loaded.items.size) item {
                More(!busy) { offset = loaded.items.size; refresh += 1 }
            }
        }
    }
}

/** 翻页用显式操作，避免在弱网连续拉取长文。 */
@Composable
private fun More(enabled: Boolean, click: () -> Unit) =
    QuetailButton(uiStr(R.string.writing_more), click, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary, enabled)

/** 用户输入主题并明确选择是否联网。超时后保留同一组参数的请求号，避免重复计费。 */
@Composable
private fun ComposeTopic(api: WritingApi, back: () -> Unit, tasks: () -> Unit) {
    BackHandler(onBack = back)
    var topic by remember { mutableStateOf("") }
    if (topic.isNotEmpty()) AppGraph.router.ProtectInlineEdit(Route.Writing)
    var online by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val requests = remember { mutableMapOf<Pair<String, Boolean>, String>() }
    val scope = rememberCoroutineScope()
    QuetailScreen(uiStr(R.string.writing_new), onBack = back) {
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                    QuetailFieldLabel(uiStr(R.string.writing_topic))
                    QuetailTextField(topic, { if (!sending && WritingRules.length(it) <= 300) topic = it },
                        Modifier.fillMaxWidth(), placeholder = uiStr(R.string.writing_placeholder),
                        singleLine = false, minHeight = QuetailDimens.rowMinHSub)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(uiStr(R.string.writing_online), Modifier.weight(1f), color = QuetailTheme.colors.text, style = QuetailType.rowTitle)
                        QuetailSwitch(online, { online = it }, enabled = !sending)
                    }
                    if (online) Note(uiStr(R.string.writing_online_hint))
                    Note(uiStr(R.string.writing_billing))
                }
            }
        }
        if (failed) item { QuetailErrorCard(uiStr(R.string.writing_start_failed),
            actions = listOf(uiStr(R.string.writing_jobs) to tasks)) }
        item {
            QuetailButton(uiStr(if (sending) R.string.writing_starting else R.string.writing_start), {
                if (!sending) {
                    sending = true
                    val request = topic.trim() to online
                    val id = requests.getOrPut(request) { UUID.randomUUID().toString() }
                    scope.launch {
                        try {
                            api.start(request.first, request.second, id)
                            tasks()
                        } catch (_: WritingFailure) {
                            failed = true
                        } finally {
                            sending = false
                        }
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = !sending && topic.isNotBlank())
        }
    }
}

/** 任务状态与交稿状态各有含义，不能把秘书产出稿件误报为已送入微信。 */
private fun progress(stage: String) = uiStr(when (stage) {
    "queued" -> R.string.writing_queued
    "research" -> R.string.writing_research
    "writing" -> R.string.writing_writing
    "review" -> R.string.writing_review
    "draft" -> R.string.writing_draft
    "outline" -> R.string.writing_outline
    "conflict" -> R.string.writing_conflict
    "failed" -> R.string.writing_failed
    "suspended" -> R.string.writing_suspended
    "cancelled" -> R.string.writing_cancelled
    else -> R.string.writing_unknown
})

/** 只在前台查看写作任务时刷新。文章可从不同设备发起，回到前台要重新核对。 */
@Composable
private fun Tasks(api: WritingApi, back: () -> Unit, start: () -> Unit, open: (String) -> Unit) {
    BackHandler(onBack = back)
    var jobs by remember { mutableStateOf<List<WritingJob>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(refresh, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                failed = false
                do {
                    val result = api.jobs()
                    jobs = result
                    if (result.none { it.running }) break
                    delay(5000)
                } while (api.current())
            } catch (_: WritingFailure) {
                failed = true
            }
        }
    }
    val reload = { refresh += 1 }
    QuetailScreen(uiStr(R.string.writing_jobs), onBack = back, onRefresh = reload,
        actions = { QuetailTopBarText(uiStr(R.string.writing_new), start, strong = true) }) {
        if (failed) item { ReadError(reload) }
        if (!failed && jobs == null) item { Loading() }
        if (jobs?.isEmpty() == true) item { QuetailEmptyState(QuetailIconPaths.task, uiStr(R.string.writing_no_jobs)) }
        items(jobs.orEmpty()) { job ->
            QuetailCard(onClick = if (job.readable) ({ open(job.article_id) }) else null) {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    Text(job.topic, style = QuetailType.rowTitle, color = QuetailTheme.colors.text)
                    Notice(progress(job.stage), when {
                        job.readable -> QuetailIconPaths.arrowRight
                        job.running -> QuetailIconPaths.clock
                        else -> QuetailIconPaths.alertTriangle
                    })
                }
            }
        }
    }
}

/** 当前稿只从详情中选，历史快照使用单独状态。交稿页冻结本次阅读确认过的确切版本。 */
@Composable
private fun Article(api: WritingApi, id: String, initial: String, back: () -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    var versions by remember { mutableStateOf<List<Edition>?>(null) }
    var browsing by remember { mutableStateOf(false) }
    var historical by remember { mutableStateOf<Edition?>(null) }
    var delivering by remember { mutableStateOf<Edition?>(null) }
    var editor by remember { mutableStateOf(WritingModule.edit?.takeIf { it.api.current() && it.source.article_id == id }) }
    val editing = editor
    if (editing != null) {
        EditArticle(editing) { saved ->
            if (saved != null) {
                selected = saved.channel
                AppGraph.router.showToast(uiStr(R.string.writing_saved, saved.revision))
            }
            WritingModule.edit = null
            editor = null
        }
        return
    }
    var refresh by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val history = historical
    val target = delivering
    val current = versions?.find { it.channel == selected }
    val leave = {
        when {
            target != null -> delivering = null
            history != null -> historical = null
            browsing -> browsing = false
            else -> back()
        }
    }
    BackHandler(onBack = leave)
    if (target != null) {
        DeliveryScreen(api, target, leave)
        return
    }
    if (history != null) {
        QuetailScreen(versionName(history.revision), onBack = leave) {
            item { Notice(uiStr(R.string.writing_readonly)) }
            content(api, history)
        }
        return
    }
    if (browsing && current != null) {
        History(api, current, leave) { historical = it }
        return
    }
    LaunchedEffect(refresh) {
        failed = false
        versions = null
        try {
            val found = api.detail(id)
            if (found.none { it.channel == selected }) selected = "main"
            versions = found
        } catch (_: WritingFailure) {
            failed = true
        }
    }
    val reload = { refresh += 1 }
    key(selected) {
        QuetailScreen(uiStr(R.string.writing_title), onBack = leave, onRefresh = reload, actions = {
            if (current != null) {
                val options = mutableListOf(QuetailMenuItem(uiStr(R.string.writing_history)) { browsing = true })
                val missing = WritingRules.editors.keys.filter { key -> versions.orEmpty().none { it.channel == key } }
                if (current.channel == "main") missing.forEach { channel ->
                    options += QuetailMenuItem(uiStr(R.string.writing_create_channel, channelName(channel))) {
                        editor = EditSession(api, current, channel).also { WritingModule.edit = it }
                    }
                }
                QuetailTopBarText(uiStr(R.string.writing_edit), {
                    editor = EditSession(api, current, current.channel).also { WritingModule.edit = it }
                })
                QuetailMoreMenu(options)
            }
        }) {
            if (failed) item { ReadError(reload) }
            else if (current == null) item { Loading() }
            else {
                item {
                    QuetailFilterChips {
                        versions.orEmpty().forEach { v ->
                            QuetailTagPill(channelName(v.channel), selected == v.channel, { selected = v.channel })
                        }
                    }
                }
                val main = versions?.firstOrNull { it.channel == "main" }
                if (main != null && current.base_revision < main.revision) item {
                    Notice(uiStr(R.string.writing_old, current.base_revision, main.revision), QuetailIconPaths.alertTriangle)
                }
                content(api, current)
                if (current.channel in WritingRules.editors) item {
                    QuetailButton(uiStr(R.string.writing_deliver), { delivering = current }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** 历史分页以完整版本展示，避免把后续修订当作用户刚刚选中的旧稿。 */
@Composable
private fun History(api: WritingApi, v: Edition, back: () -> Unit, open: (Edition) -> Unit) {
    var offset by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf<WritingPage<Edition>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(offset, refresh) {
        failed = false
        busy = true
        try {
            val page = api.history(v, offset)
            val previous = loaded?.items.orEmpty().take(offset)
            loaded = page.copy(items = (previous + page.items).distinctBy { it.revision })
        } catch (_: WritingFailure) {
            failed = true
        } finally {
            busy = false
        }
    }
    QuetailScreen(uiStr(R.string.writing_history), onBack = back) {
        if (failed) item { ReadError { refresh += 1 } }
        if (busy) item { Loading() }
        val page = loaded ?: return@QuetailScreen
        items(page.items) { old ->
            QuetailGroupCard {
                QuetailListRow(old.title, sub = versionName(old.revision) + " · " + writeDate(old.updated_at),
                    chevron = true, onClick = { open(old) })
            }
        }
        if (page.total > page.items.size) item { More(!busy) { offset = page.items.size; refresh += 1 } }
    }
}

/** 复制仅由用户点击触发，正文附参考资料，不拼接私有图片地址。 */
@Composable
internal fun CopyActions(api: WritingApi, v: Edition) {
    val sources = v.sources.joinToString("\n") { (it.title + " " + it.url).trim() }
    val body = if (sources.isBlank()) v.body else v.body + "\n\n" + uiStr(R.string.writing_sources) + "\n" + sources
    QuetailFilterChips {
        listOf(R.string.writing_copy_title to v.title, R.string.writing_copy_summary to v.summary,
            R.string.writing_copy_body to body).filter { it.second.isNotBlank() }.forEach { (label, text) ->
            QuetailButton(uiStr(label), {
                if (api.current()) {
                    val ok = runCatching {
                        val service = checkNotNull(AppGraph.context.getSystemService(ClipboardManager::class.java))
                        service.setPrimaryClip(ClipData.newPlainText(uiStr(label), text))
                    }.isSuccess
                    AppGraph.router.showToast(uiStr(if (ok) R.string.writing_copied else R.string.writing_copy_failed))
                }
            }, kind = QuetailButtonKind.Secondary)
        }
    }
}

/** 当前和历史共用正文渲染，不在 WebView 里执行 HTML，不加载 Markdown 外部图片。 */
private fun LazyListScope.content(api: WritingApi, v: Edition) {
    item {
        Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
            Text(v.title, style = QuetailType.detailTitle, color = QuetailTheme.colors.text)
            Note(listOf(channelName(v.channel), versionName(v.revision), writeDate(v.updated_at)).joinToString(" · "))
            if (v.summary.isNotBlank()) Note(v.summary)
        }
    }
    if (v.cover_id.isNotEmpty()) item { Picture(api, v.cover_id, uiStr(R.string.writing_cover)) }
    if (v.body.isNotBlank()) item {
        QuetailCard {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                ChatMarkdownText(v.body, maxWidth, size = QuetailType.body.fontSize.value)
            }
        }
    }
    items(v.images) { Picture(api, it.file_id, it.caption) }
    if (v.sources.isNotEmpty()) item { QuetailSectionLabel(uiStr(R.string.writing_sources)) }
    items(v.sources) { source ->
        val safe = WritingRules.source(source.url)
        QuetailGroupCard {
            QuetailListRow(source.title.ifBlank { source.url }, sub = source.url.takeIf { source.title.isNotBlank() },
                chevron = safe, onClick = if (safe) ({ if (api.current()) openSafeLink(source.url) }) else null)
        }
    }
    item { CopyActions(api, v) }
}

/** 图片在进入可见区时获取，离开组合树后不保留可复用的私图引用。 */
@Composable
internal fun Picture(api: WritingApi, id: String, caption: String) {
    var bitmap by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var refresh by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, refresh) {
        failed = false
        bitmap = api.image(id)
        failed = bitmap == null
    }
    val image = bitmap
    when {
        failed -> QuetailErrorCard(uiStr(R.string.writing_image_fail),
            actions = listOf(uiStr(R.string.writing_retry) to { refresh += 1 }))
        image == null -> Loading()
        else -> Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp1)) {
            Image(image, caption.ifBlank { uiStr(R.string.writing_image) },
                Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusCard)), contentScale = ContentScale.Fit)
            if (caption.isNotBlank()) Note(caption)
        }
    }
}
