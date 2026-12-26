package com.geek.quetail.feature.writing

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.SessionGuard
import com.geek.quetail.net.ApiResult
import com.geek.quetail.net.BackgroundWork
import com.geek.quetail.net.HttpResult
import com.geek.quetail.net.QuetailHttp
import com.geek.quetail.net.QuetailJson
import com.geek.quetail.net.Uploads
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.dataOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.RequestBody.Companion.toRequestBody

/** 写作无本地稿件缓存。注销时主动撤掉页面和未确认的表单，不等迟到的请求完成。 */
internal object WritingModule {
    /** 旋转和切换标签页时暂存未完成的编辑。切换账号销毁，不写磁盘。 */
    var edit: EditSession? = null
    /** 弹窗在 AppShell 层，单独记录归属，避免上一个账号的确认文本留在登录界面。 */
    private var owned: QuetailAlert? = null

    /** 只清理本模块自己仍在显示的弹窗。 */
    fun dismiss() {
        if (owned != null && AppGraph.router.alert === owned) AppGraph.router.alert = null
        owned = null
    }

    /** 确认和取消之后都立即释放包含版本或账号信息的闭包。 */
    fun confirm(alert: QuetailAlert) {
        val dialog = alert.copy(
            onCancel = { owned = null; alert.onCancel?.invoke() },
            onConfirm = { owned = null; alert.onConfirm() },
        )
        owned = dialog
        AppGraph.router.confirm(dialog)
    }
    /** 冷启动时守卫可能还没决定是否联网，先不创建页面会话。 */
    private val active = MutableStateFlow<Int?>(null)
    /** 不把账号令牌当作 Compose 键；守卫的会话代数只在明确登录时可用。 */
    val generation: StateFlow<Int?> = active

    /** 与聊天等模块共用同一个会话开关。 */
    fun register(guard: SessionGuard) {
        guard.register("writing", onLock = {
            active.value = null
            edit = null
            dismiss()
        }, onUnlock = { active.value = guard.generation })
        if (!guard.locked.value && AppGraph.auth.signedIn) active.value = guard.generation
    }
}

/** 仅上报可本地化的分类，不把接口原话、文章内容或凭据带进提示。 */
internal class WritingFailure(val code: String = "unavailable") : Exception()

/** 一次进入助手的账号快照。请求发起前和返回后都重查账号、服务器与会话代数。 */
internal class WritingApi(private val owner: Long, private val generation: Int, private val server: String) {
    /** 控制解码峰值，列表快速滚动也只同时加载一张私图。 */
    private val imageLock = Mutex()

    /** 复制、外部跳转和弹窗确认也要经过当前会话校验。 */
    fun current() = WritingModule.generation.value == generation && AppGraph.guard.generation == generation &&
        !AppGraph.guard.locked.value && AppGraph.auth.user?.id == owner && AppGraph.http.server == server

    /** 旧账号的响应不会转换成新账号的空列表或报错。 */
    private fun checkOwner() {
        if (!current()) throw CancellationException()
    }

    /** 读取失败、协议不符与合法空结果是不同状态。 */
    private suspend inline fun <reified T> read(path: String, query: Map<String, Any?> = emptyMap()): T {
        checkOwner()
        val data = AppGraph.http.get<T>(path, query)
        checkOwner()
        return data ?: throw WritingFailure()
    }

    /** 分页搜索由服务端统一编码，避免手工拼复杂搜索词。 */
    suspend fun list(query: String, offset: Int): WritingPage<Manuscript> {
        val page = read<WritingPage<Manuscript>>("/articles", mapOf("q" to query, "offset" to offset))
        if (page.items.any { !WritingRules.id(it.article_id) || it.revision < 1 }) throw WritingFailure()
        return page
    }

    /** 不允许把其他稿的详情或重复渠道当作当前版本。 */
    suspend fun detail(id: String): List<Edition> {
        if (!WritingRules.id(id)) throw WritingFailure()
        val data = read<ManuscriptDetail>("/articles/$id")
        val versions = data.versions
        if (data.article_id != id || versions.none { it.channel == "main" } ||
            versions.distinctBy { it.channel }.size != versions.size || versions.any { !WritingRules.valid(it, id) }
        ) throw WritingFailure()
        return versions.sortedBy { WritingRules.channels.indexOf(it.channel) }
    }

    /** 历史只读。每页限制 10 个完整版本，避免一次载入太多长文。 */
    suspend fun history(v: Edition, offset: Int): WritingPage<Edition> {
        val data = read<WritingPage<Edition>>("/articles/${v.article_id}/${v.channel}/history",
            mapOf("offset" to offset, "limit" to 10))
        if (data.items.any { !WritingRules.valid(it, v.article_id, v.channel) }) throw WritingFailure()
        return data
    }

    /** 按需读取当前作者的配图，限长并按尺寸采样。没有磁盘缓存和外部图片加载。 */
    suspend fun image(id: String): ImageBitmap? = imageLock.withLock {
        if (!WritingRules.id(id)) return@withLock null
        checkOwner()
        val data = withContext(BackgroundWork) {
            AppGraph.http.bytes("/articles/images/$id", maxBytes = 32L * 1024 * 1024).dataOrNull
        } ?: return@withLock null
        checkOwner()
        withContext(Dispatchers.Default) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
            BitmapFactory.decodeByteArray(data, 0, data.size, options)
            val edge = maxOf(options.outWidth, options.outHeight)
            if (edge !in 1..65536 || minOf(options.outWidth, options.outHeight) <= 0) return@withContext null
            while (edge / options.inSampleSize > 1280) options.inSampleSize *= 2
            options.inJustDecodeBounds = false
            BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
        }.also { checkOwner() }
    }

    /** 任务轮询不算用户操作。仍保持服务器顺序便于在多端之间对照。 */
    suspend fun jobs() = withContext(BackgroundWork) { read<WritingJobs>("/articles/assistant/jobs").items }

    /** 同一次提交失败重试沿用原请求编号，在线调研由作者显式开启。 */
    suspend fun start(topic: String, online: Boolean, requestId: String): WritingJob {
        checkOwner()
        val result = AppGraph.http.send<WritingJob>("POST", "/articles/assistant/jobs", buildJsonObject {
            put("topic", topic); put("online", online); put("request_id", requestId)
        })
        checkOwner()
        val job = (result as? ApiResult.Ok)?.value ?: throw WritingFailure("job")
        if (!WritingRules.id(job.task_id) || job.topic != topic) throw WritingFailure("job")
        return job
    }

    /** 上传的是重编码后不含定位元数据的本地副本。只使用文章库的私有上传入口。 */
    suspend fun cover(data: ByteArray): String {
        checkOwner()
        val result = Uploads.send(data, "cover.jpg", path = "/articles/images")
        checkOwner()
        if (result !is HttpResult.Ok) throw WritingFailure("upload")
        val id = runCatching {
            QuetailJson.parseToJsonElement(result.body).jsonObject["file_id"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return id?.takeIf(WritingRules::id) ?: throw WritingFailure("upload")
    }

    /** 新建渠道只发一次预期版本零。版本冲突留在编辑页，不自动覆盖。 */
    suspend fun save(plan: SavePlan): Edition {
        checkOwner()
        val result = AppGraph.http.send<Edition>("PUT", "/articles/${plan.source.article_id}/${plan.channel}", plan.payload())
        checkOwner()
        val value = when (result) {
            is ApiResult.Ok -> result.value
            is ApiResult.Err -> throw WritingFailure(if (result.status == 409) "conflict" else "save")
        }
        return value.takeIf(plan::matches) ?: throw WritingFailure("save")
    }

    /** 查询当前平台绑定和文章记录。查不到时只允许手工复制，不能假设未绑定。 */
    suspend fun status(v: Edition): ChannelStatus {
        if (v.channel !in WritingRules.editors) throw WritingFailure()
        val state = read<ChannelStatus>("/articles/channels/${v.channel}", mapOf("article_id" to v.article_id))
        return state.takeIf { WritingRules.validState(v, state) } ?: throw WritingFailure()
    }

    /** 确认后只传被确认的版本、绑定和署名或已发表链接，不传 HTML 或图片地址。 */
    suspend fun deliver(v: Edition, state: ChannelStatus, author: String, url: String?): Delivery {
        val view = WritingRules.view(v, state)
        val syncing = url == null
        if (syncing && (!view.canSync || WritingRules.issue(v, author) != null)) throw WritingFailure("changed")
        if (url != null && (!view.canRecord || WritingRules.publishedUrl(v.channel, url) != url)) throw WritingFailure("url")
        val path = if (syncing) "wechat/sync" else "${v.channel}/published"
        val payload = buildJsonObject {
            put("article_id", v.article_id); put("revision", v.revision); put("confirmed", true)
            put("binding_id", state.account?.binding_id.orEmpty())
            if (url != null) put("url", url) else put("author", author.trim())
        }
        checkOwner()
        val result = AppGraph.http.raw("POST", "/articles/channels/$path",
            body = payload.toString().toRequestBody(QuetailHttp.JSON), timeoutMs = if (syncing) 250_000 else null)
        checkOwner()
        val fallback = if (syncing) "unknown" else "unavailable"
        if (result is HttpResult.Fail) {
            val code = runCatching {
                QuetailJson.parseToJsonElement(result.body).jsonObject["channel_error"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            throw WritingFailure(code ?: fallback)
        }
        if (result !is HttpResult.Ok) throw WritingFailure(fallback)
        val record = runCatching { QuetailJson.decodeFromString<Delivery>(result.body) }.getOrNull()
        if (record == null || !WritingRules.matches(v, state, record, url)) throw WritingFailure(fallback)
        return record
    }
}
