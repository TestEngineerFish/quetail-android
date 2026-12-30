package com.geek.quetail.feature.mail

import com.geek.quetail.net.QuetailJson
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import javax.mail.internet.InternetAddress

/** 与 PC providers.json 共用的服务器参数。secure=false 仅允许强制 STARTTLS。 */
@Serializable
internal data class MailHost(val host: String, val port: Int, val secure: Boolean)

/** 平台只提供默认连接参数，不存储个人账号信息。 */
@Serializable
internal data class MailProvider(
    val id: String, val domains: List<String>, val imap: MailHost, val smtp: MailHost,
    val folderFallback: Map<String, String>, val helpKey: String, val sentCopy: String, val pollSec: Int,
)

/** 账号是设备本地身份，授权码不进入这个类型及任何界面状态快照。 */
@Serializable
internal data class MailAccount(
    val id: String = UUID.randomUUID().toString(), val email: String, val provider: String,
    val imap: MailHost, val smtp: MailHost, val notify: Boolean = true,
)

/** 邮件标识必须携带文件夹世代，服务器重建后旧编号可能已指向另一封信。 */
@Serializable
internal data class MailRef(val account: String, val folder: String, val validity: Long, val uid: Long)

/** 列表只存信头，打开消息时再按需读取正文。 */
@Serializable
internal data class MailHeader(
    val ref: MailRef, val sender: String, val subject: String, val date: Long,
    val read: Boolean, val star: Boolean, val attached: Boolean, val id: String, val snippet: String = "",
)

/** 通知只能带标题和可选的主题。汇总时两者都不使用单封信的内容。 */
internal data class MailNoticeText(val title: String, val subject: String?)

/** 附件定位只在当前邮件的 MIME 树中有效，不把远端文件名当作本地路径。 */
@Serializable
internal data class MailPart(val path: List<Int>, val name: String, val size: Int)

/** 阅读页保留纯文本和附件描述，不缓存附件字节或原始 HTML。
 *  quetail-android#54：这封信本身（不含附件字节）落盘缓存 —— 原来每次打开都重走 IMAP 整封下载。 */
@Serializable
internal data class MailLetter(
    val header: MailHeader, val replyTo: String, val to: String, val cc: String,
    val text: String, val files: List<MailPart>, val fromHtml: Boolean, val from: String = "",
)

/** 收件箱汇总与轮询通知共用这份有上界的索引。 */
@Serializable
internal data class MailPage(
    val validity: Long, val rows: List<MailHeader>, val unread: Int,
    val more: Boolean, val high: Long,
)

/** 保留服务商的真实全路径，翻译后的名称不能用来执行 IMAP 命令。 */
internal data class MailFolder(val path: String, val role: String)

/** 草稿附件在加密目录里用随机编号定位。 */
@Serializable
internal data class DraftFile(val id: String, val name: String, val size: Int)

/** pending 非空意味着可能已经投递，重启后也不能把它当成普通草稿再发。 */
@Serializable
internal data class MailDraft(
    val account: String, val id: String = UUID.randomUUID().toString(),
    val to: String = "", val cc: String = "", val bcc: String = "", val subject: String = "",
    val text: String = "", val replyId: String = "", val files: List<DraftFile> = emptyList(),
    val pending: String = "",
)

/** 网络和解析层只向界面交付固定分类，杜绝凭据、收件人、主题和服务器原文进入日志。 */
internal enum class MailIssue {
    Imap, Smtp, Credentials, Changed, Storage, Invalid, Network, Unsupported, TooLarge,
    Missing, Uncertain, Copy, Translation, Login, Duplicate,
}

/** 放弃原始异常链，仅保留可本地化的错误码。 */
internal class MailFailure(val issue: MailIssue) : Exception()

/** 复用 PC providers.ts 的角色、账号识别和同步原则。 */
internal object MailRules {
    /** 每次拉一页头部，向前翻页时明确增加范围。 */
    const val PAGE = 60
    /** 上限含全部草稿附件的原始字节，编码后仍为常见 25 MiB SMTP 限制留余量。 */
    const val MAX_FILES = 16 * 1024 * 1024
    /** 对下载与正文分别限长，不根据不可信 MIME size 一次分配大内存。 */
    const val MAX_DOWNLOAD = 32 * 1024 * 1024
    /** 纯文本、HTML 的单段硬上限。 */
    const val MAX_BODY = 1024 * 1024
    /** 服务器目录识别词与界面语言无关。单独维护双语词表，仅在缺失 SPECIAL-USE 及预设路径时匹配。 */
    private val roles by lazy {
        val stream = requireNotNull(MailRules::class.java.getResourceAsStream("/mail/folder-aliases.json"))
        stream.bufferedReader().use { QuetailJson.decodeFromString<Map<String, List<String>>>(it.readText()) }
    }

    /** 只识别有用户名的完整地址。未知域名不能把凭据交给预设列表里的第一家。 */
    fun detect(email: String, providers: List<MailProvider>): MailProvider? {
        val parts = email.trim().split('@')
        if (parts.size != 2 || parts.any { it.isBlank() }) return null
        return providers.find { parts.last().lowercase() in it.domains }
    }

    /** 必须看到完整 LIST 后才决定写入位置。冲突时保留普通文件夹，绝不把共享目录的末段当作系统箱。 */
    fun folders(entries: List<Pair<String, List<String>>>, provider: MailProvider): List<MailFolder> {
        val attrs = entries.groupBy({ it.first }, { it.second }).mapValues { (_, values) ->
            values.flatten().map { it.lowercase() }.toSet()
        }.filterValues { "\\noselect" !in it }
        val explicit = attrs.mapValues { (_, tags) ->
            roles.keys.filter { "\\$it" in tags || (it == "archive" && "\\all" in tags) }
        }
        val candidates = attrs.keys.filterNot { it.equals("INBOX", true) }
        val unmarked = candidates.filter { explicit[it].isNullOrEmpty() }
        val assigned = mutableMapOf<String, String>()
        for ((role, names) in roles) {
            val marked = candidates.filter { role in explicit.getValue(it) }
            val matches = marked.ifEmpty {
                unmarked.filter { it.equals(provider.folderFallback[role], true) }
                    .ifEmpty { unmarked.filter { it.lowercase() in names } }
            }
            val match = matches.singleOrNull() ?: continue
            if (explicit.getValue(match).size <= 1) assigned[match] = role
        }
        return attrs.keys.map { path ->
            MailFolder(path, if (path.equals("INBOX", true)) "inbox" else assigned[path] ?: "folder")
        }.sortedBy { it.role != "inbox" }
    }

    /** 主机输入不能是网址、命令、空串或携带其他端口。 */
    fun validHost(spec: MailHost) = spec.port in 1..65535 && spec.host.length in 1..253 &&
        spec.host.split('.').all { it.matches(Regex("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")) }

    /** SMTP 地址头拒绝换行、地址组和缺失域名。允许使用显示名及中英文逗号。 */
    fun addresses(text: String): List<InternetAddress> {
        if (text.isBlank()) return emptyList()
        if (text.any(Char::isISOControl)) throw MailFailure(MailIssue.Invalid)
        return try {
            InternetAddress.parse(text.replace('，', ','), true).onEach {
                if (it.isGroup || it.address.isNullOrBlank() || !it.address.contains('@')) throw MailFailure(MailIssue.Invalid)
                it.validate()
            }.toList()
        } catch (_: Exception) {
            throw MailFailure(MailIssue.Invalid)
        }
    }

    /** 登录名只接受一条完整邮箱地址，连接参数必须在出网前核验。 */
    fun validAccount(a: MailAccount) = validHost(a.imap) && validHost(a.smtp) &&
        runCatching { addresses(a.email).single().address == a.email }.getOrDefault(false)

    /** 无正文时可发附件或主题。拒绝将未经核对的状态作为新邮件发出。 */
    fun validDraft(d: MailDraft) = runCatching {
        val recipients = addresses(d.to) + addresses(d.cc) + addresses(d.bcc)
        recipients.isNotEmpty() && recipients.size <= 100 && d.subject.none(Char::isISOControl) &&
            d.subject.length <= 998 && d.text.length <= 250_000 && d.files.size <= 20 &&
            d.files.sumOf { it.size.toLong() } <= MAX_FILES && d.pending.isEmpty() &&
            (d.subject.isNotBlank() || d.text.isNotBlank() || d.files.isNotEmpty())
    }.getOrDefault(false)

    /** 初次加载、重建目录和手动翻出旧信都不提醒，仅对上次见过的最高 UID 之后的未读发提示。 */
    fun arrived(old: MailPage?, new: MailPage): List<MailHeader> {
        if (old == null || old.validity != new.validity) return emptyList()
        return new.rows.filter { !it.read && it.ref.uid > old.high }
    }

    /** 邮件来源放在最前，系统收起正文后仍能辨认。汇总只显示本地化数量，不透露账号和信头。 */
    fun noticeText(source: String, item: MailHeader, summary: String? = null): MailNoticeText {
        val prefix = "$source · "
        if (summary != null) return MailNoticeText(prefix + summary, null)
        // 外部发件人名可能带换行或双向文本控制符，不能让它改写通知首行的来源。
        var detail = item.sender.replace(Regex("[\u202A-\u202E\u2066-\u2069]"), "")
            .replace(Regex("[\\p{Cc}\\p{Z}]+"), " ").trim()
        // 与 PC 的 noticeTitle 一样，只剥离开头独立的来源标签，保留「邮件管理员」和姓名里的间隔号。
        while (detail.isNotEmpty() && detail.substringBefore('·').trimEnd().equals(source, ignoreCase = true)) {
            detail = detail.substringAfter('·', "").trimStart()
        }
        val title = if (detail.isEmpty()) source else prefix + detail
        return MailNoticeText(title, item.subject)
    }

    /** 汇总通知按批次定位。按 UID 找最后投递的新信，发件人写的日期可能不准。iOS: MailNoticeTarget。 */
    fun noticeItems(account: String, fresh: List<MailHeader>): List<MailHeader> {
        val latest = fresh.maxByOrNull { it.ref.uid } ?: return emptyList()
        for (row in fresh) {
            val ref = row.ref
            if (ref.account != account || ref.folder != "INBOX" || ref.validity != latest.ref.validity ||
                ref.validity !in 1..0xffffffffL || ref.uid !in 1..0xffffffffL) return emptyList()
        }
        // Android 既有分发口径保持不变，三封以内仍能逐封点开。
        return if (fresh.size > 3) listOf(latest) else fresh
    }

    /** 检查服务端当前 UIDVALIDITY。不能依据缓存直接执行删除、移动或读附件。 */
    fun checkRef(account: String, folder: String, epoch: Long, ref: MailRef) {
        if (epoch <= 0 || ref.account != account || ref.folder != folder || ref.validity != epoch || ref.uid <= 0)
            throw MailFailure(MailIssue.Changed)
    }

    /** 生成主旨，重复回复不叠加前缀。 */
    fun reply(letter: MailLetter, forward: Boolean, all: Boolean, self: String): MailDraft {
        val subject = letter.header.subject
        val prefix = if (forward) "Fwd: " else "Re: "
        val first = if (forward) "" else letter.replyTo
        val others = if (all && !forward) runCatching {
            val excluded = (addresses(first).map { it.address } + self).map(String::lowercase)
            (addresses(letter.to) + addresses(letter.cc)).distinctBy { it.address.lowercase() }
                .filter { it.address.lowercase() !in excluded }.joinToString(", ") { it.toUnicodeString() }
        }.getOrDefault("") else ""
        val quote = letter.text.lineSequence().joinToString("\n") { "> $it" }
        return MailDraft(account = letter.header.ref.account, to = first, cc = others,
            subject = if (subject.startsWith(prefix, true)) subject else prefix + subject,
            text = "\n\n" + letter.header.sender + "\n" + quote, replyId = if (forward) "" else letter.header.id)
    }

    /** 文件名只作展示和系统选择器建议，不允许路径、控制符和方向覆盖字符。 */
    fun fileName(name: String): String = name.replace('\\', '/').substringAfterLast('/')
        .filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
        .trim().trim('.').take(160).ifBlank { "attachment" }

    /** 按自然换行分段，超长单行也限制布局长度，不能拆断 UTF-16 代理对。 */
    fun paragraphs(text: String): List<String> = buildList {
        var start = 0
        while (start < text.length) {
            var end = (start + 1600).coerceAtMost(text.length)
            if (end < text.length) {
                val line = text.lastIndexOf('\n', end - 1)
                if (line > start + 800) end = line + 1
                if (text[end - 1].isHighSurrogate()) end--
            }
            add(text.substring(start, end))
            start = end
        }
    }

    /** 逐块限长；MIME 和系统文件选择器都不能相信声明大小。 */
    fun bytes(input: InputStream, limit: Int): ByteArray = input.use { stream ->
        val result = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            if (result.size() + n > limit) throw MailFailure(MailIssue.TooLarge)
            result.write(buf, 0, n)
        }
        result.toByteArray()
    }
}

// ── quetail-android#54：正文磁盘缓存的纯判据（iOS: MailCacheSweep.swift / pc#234 同形）──
//
// 三端同一份账：单封硬上限、总量 LRU、移动即失效、大件不预取。
// 定数的对齐由跨仓注释互相指着，改一个端要去另两端看一眼。

/** 正文缓存判据。文件名只是字符串 —— 判据不碰磁盘，磁盘的事在 MailLocal。 */
internal object MailCacheRules {
    /** 单封正文（序列化后）超过这个不缓存：缓存是为了秒开，不是给超大营销信做副本。 */
    const val SINGLE_CAP_BYTES = 4 * 1024 * 1024L
    /** 全部正文缓存的磁盘总量上限（与 iOS/pc 对齐）。 */
    const val TOTAL_CAP_BYTES = 100 * 1024 * 1024L
    /** 同步完成后预取最新几封（低优先级、失败静默）。 */
    const val PREFETCH_AFTER_SYNC = 3
    /** 打开一封后向两边各预取几封相邻的。 */
    const val PREFETCH_NEIGHBORS = 2

    /** 缓存文件名：`body` + 32 位小写 hex（去横线的 type-3 UUID —— 内容是 ref 四元组的哈希，
     *  同 ref 同名、命中即缓存；世代变了哈希变，旧文件成孤儿等 LRU 清）。 */
    fun fileName(ref: MailRef): String {
        val key = "${ref.account}|${ref.folder}|${ref.validity}|${ref.uid}"
        return "body" + java.util.UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).toString().replace("-", "")
    }

    /** 这封值不值得进缓存。序列化后的字节数判 —— 写之前量一次，不超才写。 */
    fun cacheable(bytes: Int): Boolean = bytes <= SINGLE_CAP_BYTES

    /** LRU 裁剪裁决：按最后访问升序（最老在前）的 `(文件名, 字节数)`，回该删的名字清单 —
     *  留到总量 ≤ cap 为止。纯函数：谁调磁盘谁自己排序好再进来。 */
    fun lruVictims(oldestFirst: List<Pair<String, Long>>, cap: Long = TOTAL_CAP_BYTES): List<String> {
        var total = oldestFirst.sumOf { it.second }
        val out = mutableListOf<String>()
        for ((name, size) in oldestFirst) {
            if (total <= cap) break
            out += name
            total -= size
        }
        return out
    }
}
