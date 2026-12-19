package com.geek.quetail.feature.writing

import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/** 一行只显示主稿标题，搜索命中渠道正文时优先开对应分稿。 */
@Serializable
internal data class Manuscript(
    val article_id: String, val title: String, val summary: String, val revision: Int,
    val channels: List<String>, val matched_channel: String, val updated_at: Long,
)

/** 列表和历史都支持分页。接口失败不可替换成空页。 */
@Serializable
internal data class WritingPage<T>(val items: List<T>, val total: Int)

/** 本人上传的图片只按编号读取，禁止把模型给出的地址当作图片加载。 */
@Serializable
internal data class Illustration(val file_id: String, val caption: String)

/** 参考资料的标题允许为空，链接只能交给外部浏览器。 */
@Serializable
internal data class Reference(val title: String, val url: String)

/** 主稿、渠道稿及历史快照使用相同形状。交稿时只提交确切版本。 */
@Serializable
internal data class Edition(
    val article_id: String, val channel: String, val revision: Int, val base_revision: Int,
    val title: String, val summary: String, val body: String, val cover_id: String,
    val images: List<Illustration>, val sources: List<Reference>, val updated_at: Long,
)

/** 渠道的当前版本一起取回，历史快照不混入这个集合。 */
@Serializable
internal data class ManuscriptDetail(val article_id: String, val versions: List<Edition>)

/** 只取写作进度和可打开的稿件，原始材料及编辑资料不混进正文。 */
@Serializable
internal data class WritingJob(
    val task_id: String, val topic: String, val stage: String, val article_id: String, val revision: Int,
) {
    /** 与 PC assistantApi.ts 的 hasManuscript 一致，任务结束不等于产生了稿件。 */
    val readable get() = stage in setOf("draft", "outline", "conflict") && revision > 0 && WritingRules.id(article_id)
    /** 只轮询执行中的写作请求。 */
    val running get() = stage in setOf("queued", "research", "writing", "review")
}

/** 最近二十项写作任务没有分页总数字段。 */
@Serializable
internal data class WritingJobs(val items: List<WritingJob>)

/** 仅展示备注和脱敏标识，移动端不收取平台密钥。 */
@Serializable
internal data class WritingAccount(
    val binding_id: String, val label: String, val app_hint: String, val verified: Boolean,
)

/** 平台账号和版本都是交稿目标的一部分，切换任意一项均不能沿用旧确认。 */
@Serializable
internal data class Delivery(
    val id: String, val channel: String, val article_id: String, val binding_id: String,
    val revision: Int, val stage: String, val label: String, val author: String,
    val updated_at: Long, val url: String, val error: String,
)

/** 能力开关只影响微信同步，不影响作者手工发表。 */
@Serializable
internal data class ChannelStatus(
    val enabled: Boolean, val account: WritingAccount?, val records: List<Delivery>,
)

/** 与 PC deliveryView.ts 的判据一致，只有明确失败或首次操作可以同步。 */
internal data class DeliveryView(
    val status: Delivery?, val previous: Delivery?, val canSync: Boolean, val canRecord: Boolean,
)

/** 复用 PC channelKit.ts 与 iOS 写作助手的安全边界，不依赖 Android，供离线测试。 */
internal object WritingRules {
    /** 渠道枚举兼作固定顺序，不给未接入的平台拼请求路径。 */
    val channels = listOf("main", "wechat", "zhihu", "juejin", "csdn")
    /** 后台只打开官方入口，不接受接口返回的重定向。 */
    val editors = mapOf(
        "wechat" to "https://mp.weixin.qq.com/",
        "zhihu" to "https://zhuanlan.zhihu.com/write",
        "juejin" to "https://juejin.cn/editor/drafts/new?v=2",
        "csdn" to "https://editor.csdn.net/md/",
    )
    /** 与服务端路径约束保持一致，点段和斜线不能进入 URL。 */
    private val identifier = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
    /** 仅接受已定义的交稿状态，未知状态不能被视为重试许可。 */
    private val stages = setOf("syncing", "draft", "failed", "unknown", "conflict", "published")

    /** 不允许内嵌控制符伪造账号、署名或链接。 */
    private fun singleLine(s: String) = s.none { it.isISOControl() || it == '\u2028' || it == '\u2029' }

    /** 用码点计数，与服务端的中文字数及扩展字符限制一致。 */
    fun length(s: String) = s.codePointCount(0, s.length)

    /** 检查文章、图片、绑定和记录标识。 */
    fun id(s: String) = identifier.matches(s)

    /** 读回的版本必须属于所请求的文章和渠道。 */
    fun valid(v: Edition, article: String, channel: String = v.channel) =
        v.article_id == article && id(article) && v.channel == channel && channel in channels &&
            v.revision > 0 && v.base_revision > 0 && v.title.isNotBlank() &&
            (v.cover_id.isEmpty() || id(v.cover_id)) && v.images.all { id(it.file_id) }

    /** 不跟踪链接，不解析私有协议，不接受地址中的凭据。 */
    fun source(raw: String): Boolean = runCatching {
        val uri = URI(raw)
        raw.length <= 2048 && singleLine(raw) && uri.scheme?.lowercase() in listOf("http", "https") &&
            !uri.host.isNullOrBlank() && uri.rawUserInfo == null && (uri.port == -1 || uri.port in 1..65535)
    }.getOrDefault(false)

    /** 只保留文章定位参数。官方预览、编辑页和仿冒域名均不能作为已发表证据。 */
    fun publishedUrl(channel: String, raw: String): String? {
        val input = raw.trim()
        if (!source(input)) return null
        val base = input.substringBefore('#').substringBefore('?').removeSuffix("/")
        return when (channel) {
            "wechat" -> wechatUrl(base, URI(input).rawQuery.orEmpty())
            "zhihu" -> base.takeIf { it.matches(Regex("https://(?:zhuanlan\\.zhihu\\.com/p/[1-9]\\d*|www\\.zhihu\\.com/question/[1-9]\\d*/answer/[1-9]\\d*)")) }
            "juejin" -> base.takeIf { it.matches(Regex("https://juejin\\.cn/post/[1-9]\\d*")) }
            "csdn" -> base.takeIf { it.matches(Regex("https://blog\\.csdn\\.net/[A-Za-z0-9_-]{1,64}/article/details/[1-9]\\d*")) }
            else -> null
        }
    }

    /** 微信参数先解码再按白名单重建，歧义参数拒绝登记。 */
    private fun wechatUrl(base: String, query: String): String? {
        val pairs = query.split('&').groupBy(
            { URLDecoder.decode(it.substringBefore('='), "UTF-8") },
            { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") },
        )
        if ("previewkey" in pairs) return null
        if (base.matches(Regex("https://mp\\.weixin\\.qq\\.com/s/[A-Za-z0-9_-]{6,128}"))) return base
        if (base != "https://mp.weixin.qq.com/s") return null
        val keys = mapOf("__biz" to "[A-Za-z0-9_+/-]{4,128}={0,2}", "mid" to "[1-9]\\d*",
            "idx" to "[1-9]\\d*", "sn" to "[0-9a-fA-F]{32}")
        val parts = keys.map { (key, pattern) ->
            val value = pairs[key]?.singleOrNull()?.takeIf { it.matches(Regex(pattern)) } ?: return null
            key + "=" + URLEncoder.encode(value, "UTF-8")
        }
        return base + "?" + parts.joinToString("&")
    }

    /** 同步前的即时反馈，微信的排版与图片字节仍由服务端再验证。 */
    fun issue(v: Edition, author: String): String? = when {
        v.title.isBlank() || length(v.title) > 32 -> "title"
        !singleLine(author) || length(author.trim()) > 16 -> "author"
        length(v.summary) > 120 -> "summary"
        !id(v.cover_id) -> "cover"
        v.body.isBlank() || length(v.body) > 19999 -> "body"
        v.sources.any { !source(it.url) || it.url.any { c -> c in "<>\"'" } || length(it.title) > 200 } -> "source"
        else -> null
    }

    /** 拒绝响应中的陌生状态、凭据、其他稿件和不可信的文章链接。 */
    fun validState(v: Edition, state: ChannelStatus): Boolean {
        val a = state.account
        if (a != null && (!id(a.binding_id) || !singleLine(a.label) || a.label.isBlank() || length(a.label) > 48 ||
                !singleLine(a.app_hint) || a.app_hint.length > 18 || a.app_hint.matches(Regex("wx[A-Za-z0-9]{16}")) ||
                a.verified && v.channel != "wechat")) return false
        return v.channel in editors && state.records.all {
            id(it.id) && it.channel == v.channel && it.article_id == v.article_id && it.stage in stages &&
                it.revision > 0 && singleLine(it.label) && singleLine(it.author) && length(it.author) <= 16 &&
                (id(it.binding_id) || (it.stage == "published" && it.binding_id.isEmpty())) &&
                (if (it.stage == "published") publishedUrl(v.channel, it.url) == it.url
                else it.url.isEmpty() && v.channel == "wechat")
        }
    }

    /** 回执只对刚才确认的版本生效。人工登记必须返回同一个已规范化的公开链接。 */
    fun matches(v: Edition, state: ChannelStatus, record: Delivery, url: String?) =
        validState(v, state.copy(records = listOf(record))) && record.revision == v.revision &&
            record.binding_id == state.account?.binding_id.orEmpty() &&
            (if (url == null) record.stage != "published" else record.stage == "published" && record.url == url)

    /** 之前处于待核实状态的草稿会阻止新版本自动覆盖，但允许作者在后台核对后人工登记。 */
    fun view(v: Edition, state: ChannelStatus): DeliveryView {
        if (!validState(v, state)) return DeliveryView(null, null, false, false)
        val account = state.account
        val same = state.records.filter { it.binding_id == account?.binding_id.orEmpty() }.sortedByDescending { it.updated_at }
        val current = same.filter { it.revision == v.revision }
        val published = current.find { it.stage == "published" }
        val pending = same.firstOrNull()?.takeIf { it.stage in setOf("syncing", "unknown", "conflict") }
        val last = same.find { it.stage == "draft" || it.stage == "published" }
        val previous = last?.takeIf { it.stage == "draft" && it.revision < v.revision }
        val status = published ?: pending ?: current.find { it.stage == "draft" } ?: current.firstOrNull()
        return DeliveryView(
            status, previous, v.channel == "wechat" && state.enabled && account?.verified == true &&
                pending == null && (status == null || status.stage == "failed"),
            published == null && same.none { it.stage == "syncing" },
        )
    }
}
