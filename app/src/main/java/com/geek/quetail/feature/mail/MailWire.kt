package com.geek.quetail.feature.mail

import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import com.sun.mail.smtp.SMTPAddressFailedException
import com.sun.mail.smtp.SMTPSendFailedException
import org.jsoup.Jsoup
import java.nio.charset.Charset
import java.util.Date
import java.util.Properties
import javax.activation.DataHandler
import javax.mail.*
import javax.mail.internet.*
import javax.mail.search.*
import javax.mail.util.ByteArrayDataSource
import javax.net.ssl.SSLSocketFactory

/** 每个操作在 IO 线程建立独立连接。合成测试注入只信本次测试证书的工厂，生产走系统默认信任。
 *  [consented] 是隐私政策同意硬闸的生产读取口；测试默认已同意，避免每个协议夹具都接 Android 单例。 */
internal class MailWire(
    private val account: MailAccount,
    private val provider: MailProvider,
    private val password: String,
    private val tls: SSLSocketFactory? = null,
    private val consented: () -> Boolean = { true },
) {
    /** IMAP、SMTP 两侧都强制验证主机名；关闭隐式 TLS 时必须先 STARTTLS，不能降级。 */
    private fun session(protocol: String, spec: MailHost): Session {
        if (!MailRules.validAccount(account) || password.isBlank()) throw MailFailure(MailIssue.Invalid)
        val props = Properties()
        val key = "mail.$protocol."
        props[key + "ssl.enable"] = spec.secure.toString()
        props[key + "ssl.checkserveridentity"] = "true"
        props[key + "starttls.enable"] = (!spec.secure).toString()
        props[key + "starttls.required"] = (!spec.secure).toString()
        props[key + "connectiontimeout"] = "12000"
        props[key + "timeout"] = "30000"
        props[key + "writetimeout"] = "30000"
        if (tls != null) props[key + "ssl.socketFactory"] = tls
        props["mail.imap.peek"] = "true"
        props["mail.imap.fetchsize"] = "8192"
        props["mail.smtp.auth"] = "true"
        props["mail.smtp.sendpartial"] = "false"
        props["mail.smtp.localhost"] = "localhost"
        props["mail.from"] = account.email
        return Session.getInstance(props)
    }

    /** 网络异常原文可能带登录名或邮件信息，统一在此处收敛。 */
    private inline fun <T> safe(issue: MailIssue, block: () -> T): T = try {
        block()
    } catch (e: MailFailure) {
        throw e
    } catch (_: AuthenticationFailedException) {
        throw MailFailure(MailIssue.Credentials)
    } catch (_: Exception) {
        throw MailFailure(issue)
    }

    /** 断开连接时的错误不能将一次已成功的写入误判为可重试。 */
    private fun <T> imap(block: (IMAPStore) -> T): T = safe(MailIssue.Imap) {
        // #58：入口漏判也不能建 IMAP TLS 连接；本地固定失败分类，不泄露是否配过邮箱。
        if (!consented()) throw MailFailure(MailIssue.Network)
        val host = account.imap
        val store = session("imap", host).getStore("imap") as IMAPStore
        try {
            store.connect(host.host, host.port, account.email, password)
            block(store)
        } finally {
            runCatching { store.close() }
        }
    }

    /** 仅登录验证 SMTP，不发探测邮件。 */
    private fun <T> smtp(block: (Session, Transport) -> T): T = safe(MailIssue.Smtp) {
        // 与 IMAP 同一道隐私硬闸：邮箱直出不经过 QuetailHttp。
        if (!consented()) throw MailFailure(MailIssue.Network)
        val host = account.smtp
        val session = session("smtp", host)
        val transport = session.getTransport("smtp")
        try {
            transport.connect(host.host, host.port, account.email, password)
            block(session, transport)
        } finally {
            runCatching { transport.close() }
        }
    }

    /** 所有文件夹关闭时禁止全局 EXPUNGE，避免清掉第三方客户端标记的其他邮件。 */
    private fun <T> folder(store: IMAPStore, path: String, write: Boolean, block: (IMAPFolder) -> T): T {
        val folder = store.getFolder(path) as IMAPFolder
        folder.open(if (write) Folder.READ_WRITE else Folder.READ_ONLY)
        try {
            if (folder.uidValidity <= 0 || folder.uidNotSticky) throw MailFailure(MailIssue.Unsupported)
            return block(folder)
        } finally {
            runCatching { folder.close(false) }
        }
    }

    /** 登录两个协议都通过后才准保存。 */
    fun verify() {
        imap { folder(it, "INBOX", false) { f -> f.messageCount } }
        smtp { _, _ -> }
    }

    /** 跳过不可选择的分组，例如 Gmail 根节点。 */
    private fun folders(store: IMAPStore): List<MailFolder> =
        MailRules.folders(store.defaultFolder.list("*").filterIsInstance<IMAPFolder>().map { folder ->
            folder.fullName to folder.attributes.orEmpty().toList()
        }, provider)

    /** 列出真实服务器文件夹，不主动创建新目录。 */
    fun folders() = imap(::folders)

    /** 批量抓信头、标志、结构，不读取正文、附件或远程资源。 */
    private fun heads(f: IMAPFolder, messages: Array<Message>): List<MailHeader> {
        if (messages.isEmpty()) return emptyList()
        f.fetch(messages, FetchProfile().apply {
            add(UIDFolder.FetchProfileItem.UID)
            add(FetchProfile.Item.ENVELOPE)
            add(FetchProfile.Item.FLAGS)
            add(FetchProfile.Item.CONTENT_INFO)
        })
        return messages.mapNotNull { message ->
            if (message.isExpunged || message.isSet(Flags.Flag.DELETED)) return@mapNotNull null
            val uid = f.getUID(message)
            if (uid <= 0) return@mapNotNull null
            val sender = (message.from?.firstOrNull() as? InternetAddress)
            MailHeader(
                MailRef(account.id, f.fullName, f.uidValidity, uid),
                (sender?.personal?.takeIf { it.isNotBlank() } ?: sender?.address).orEmpty().take(240),
                message.subject.orEmpty().take(998), (message.sentDate ?: message.receivedDate)?.time ?: 0,
                message.isSet(Flags.Flag.SEEN), message.isSet(Flags.Flag.FLAGGED),
                message.isMimeType("multipart/mixed") || message.isMimeType("multipart/related"),
                (message as? MimeMessage)?.messageID.orEmpty().take(998),
            )
        }
    }

    /** 必须使用服务端 SEARCH；不支持时不能悄悄下载整个邮箱在本地扫描。 */
    private fun search(f: IMAPFolder, term: SearchTerm): IntArray =
        f.doCommand { it.search(term) } as IntArray

    /** 最近一页按序号批取，操作只使用 UID。用户点「搜索服务器」之后才把关键词传给邮箱。 */
    fun page(path: String = "INBOX", limit: Int = MailRules.PAGE, query: String = ""): MailPage = imap { store ->
        folder(store, path, false) { f ->
            val count = f.messageCount
            val ids = if (query.isEmpty()) null else search(f, OrTerm(arrayOf(
                SubjectTerm(query), FromStringTerm(query), RecipientStringTerm(Message.RecipientType.TO, query), BodyTerm(query),
            )))
            val messages = when {
                ids != null -> f.getMessages(ids.takeLast(limit).toIntArray())
                count == 0 -> emptyArray()
                else -> f.getMessages(maxOf(1, count - limit + 1), count)
            }
            val rows = heads(f, messages).sortedByDescending { it.ref.uid }
            val high = maxOf(rows.maxOfOrNull { it.ref.uid } ?: 0, f.uidNext - 1)
            MailPage(f.uidValidity, rows, f.unreadMessageCount.coerceAtLeast(0), (ids?.size ?: count) > limit, high)
        }
    }

    /** 列表渲染后才加载可见区域的小段正文。独立只读连接，不要和点击阅读抢同一把锁。 */
    fun snippets(headers: List<MailHeader>): Map<MailRef, String> = imap { store ->
        folder(store, headers.first().ref.folder, false) { f ->
            val results = mutableMapOf<MailRef, String>()
            headers.forEach { MailRules.checkRef(account.id, f.fullName, f.uidValidity, it.ref) }
            val messages = f.getMessagesByUID(headers.map { it.ref.uid }.toLongArray()).filterNotNull().toTypedArray()
            if (messages.isNotEmpty()) f.fetch(messages, FetchProfile().apply {
                add(FetchProfile.Item.CONTENT_INFO)
                add(UIDFolder.FetchProfileItem.UID)
            })
            for (row in headers) {
                val m = messages.find { f.getUID(it) == row.ref.uid } ?: continue
                runCatching { MailMime.snippet(m, 0) }.getOrNull()?.let { results[row.ref] = it }
            }
            results
        }
    }

    /** 在同一选择会话里核对文件夹世代后才能查 UID，不能凭旧列表的序号写入。 */
    private fun <T> one(ref: MailRef, write: Boolean, action: (IMAPStore, IMAPFolder, Message) -> T): T =
        imap { store ->
            folder(store, ref.folder, write) { f ->
                MailRules.checkRef(account.id, f.fullName, f.uidValidity, ref)
                val message = f.getMessageByUID(ref.uid) ?: throw MailFailure(MailIssue.Missing)
                if (message.isExpunged || f.getUID(message) != ref.uid || message.isSet(Flags.Flag.DELETED))
                    throw MailFailure(MailIssue.Missing)
                action(store, f, message)
            }
        }

    /** PEEK 保留状态，只有调用方成功读到正文后才尝试更新已读。 */
    fun read(header: MailHeader): MailLetter = one(header.ref, false) { _, _, message ->
        MailMime.letter(header, message)
    }

    /** 通知里的原信已挤出首页时，在同一次只读连接按 UID 补齐信头与正文。iOS: MailIMAP.readInbox。 */
    fun readInbox(ref: MailRef): MailLetter {
        if (ref.folder != "INBOX") throw MailFailure(MailIssue.Changed)
        return one(ref, false) { _, folder, message ->
            val row = heads(folder, arrayOf(message)).singleOrNull { it.ref == ref }
                ?: throw MailFailure(MailIssue.Missing)
            MailMime.letter(row, message)
        }
    }

    /** 按需再次定位原邮件，逐段检查 MIME 路径和附件类型。 */
    fun file(ref: MailRef, item: MailPart): ByteArray = one(ref, false) { _, _, message ->
        MailMime.file(message, item)
    }

    /** 同一次只设置一个目标标志，不用整套本地状态覆盖其他客户端。 */
    fun flag(ref: MailRef, star: Boolean, value: Boolean) = one(ref, true) { _, _, message ->
        message.setFlag(if (star) Flags.Flag.FLAGGED else Flags.Flag.SEEN, value)
    }

    /** 优先 MOVE；仅支持 COPY 时必须同时支持定向 UID EXPUNGE，不能误删文件夹里的其他标记。 */
    fun move(ref: MailRef, selected: MailFolder?) = one(ref, true) { store, f, message ->
        val all = folders(store)
        val messages = arrayOf(message)
        // 显式移动同时核对完整路径和特殊用途，拒绝把已变成废纸篓的路径当普通目录。
        val dest = if (selected == null) all.singleOrNull { it.role == "trash" } else all.singleOrNull { it == selected }
        if (dest == null || dest.path == ref.folder) throw MailFailure(MailIssue.Unsupported)
        val target = store.getFolder(dest.path)
        if (store.hasCapability("MOVE")) {
            f.moveMessages(messages, target)
            return@one
        }
        if (!store.hasCapability("UIDPLUS")) throw MailFailure(MailIssue.Unsupported)
        // 先确认副本已经创建，再定向清除原信。服务器没有返回目标 UID 时保留原件。
        val copied = f.copyUIDMessages(messages, target)?.singleOrNull()
        if (copied == null || copied.uid <= 0) throw MailFailure(MailIssue.Changed)
        message.setFlag(Flags.Flag.DELETED, true)
        f.expunge(messages)
        Unit
    }

    /** 生成一次完整 MIME。投递前先持久化编号，SMTP 响应丢失时禁止自动重发。 */
    fun send(draft: MailDraft, file: (DraftFile) -> ByteArray, mark: (String) -> Unit): MimeMessage {
        if (draft.account != account.id || !MailRules.validDraft(draft)) throw MailFailure(MailIssue.Invalid)
        return smtp { session, transport ->
            val message = MailMime.outgoing(session, account, draft, file)
            val recipients = message.allRecipients.orEmpty().toList() + MailRules.addresses(draft.bcc)
            mark(message.messageID)
            try {
                transport.sendMessage(message, recipients.distinct().toTypedArray())
            } catch (e: SendFailedException) {
                // sendpartial=false 时只要信封被明确拒收，JavaMail 便不会投递给其余人。
                // 只有可证实整封未投递才能解锁，连接中断或部分成功必须留待用户核对。
                val refused = (e is SMTPSendFailedException && e.returnCode in 400..599) ||
                    ((e.nextException as? SMTPAddressFailedException)?.returnCode ?: 0) in 400..599
                if (refused && e.validSentAddresses.isNullOrEmpty()) throw MailFailure(MailIssue.Smtp)
                throw MailFailure(MailIssue.Uncertain)
            } catch (_: Exception) {
                throw MailFailure(MailIssue.Uncertain)
            }
            message
        }
    }

    /** 复用同一个 Message-ID 和原文，仅三次查重成功且均未命中才追加。失败不会触发 SMTP 重发。 */
    fun copyIfMissing(message: MimeMessage, final: Boolean): Boolean {
        if (provider.sentCopy == "server") return true
        return imap { store ->
            val sent = folders(store).singleOrNull { it.role == "sent" } ?: throw MailFailure(MailIssue.Copy)
            folder(store, sent.path, final) { f ->
                if (search(f, HeaderTerm("Message-ID", message.messageID)).isNotEmpty()) return@folder true
                if (!final) return@folder false
                val count = f.messageCount
                if (count > 0) {
                    val recent = f.getMessages(maxOf(1, count - 79), count)
                    f.fetch(recent, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
                    if (recent.any { (it as? MimeMessage)?.messageID == message.messageID }) return@folder true
                }
                message.setFlag(Flags.Flag.SEEN, true)
                f.appendMessages(arrayOf(message))
                true
            }
        }
    }
}

/** 仅处理需要的 MIME 类型。拒绝执行 HTML、跟踪像素、外部 URL 及客户端脚本。 */
internal object MailMime {
    /** 使用 Jsoup 的本地解析器；删除样式、外部引用和不可见内容，保留可读的分段。 */
    fun html(source: String): String {
        val doc = Jsoup.parse(source)
        doc.select("script, style, link, meta, iframe, object, embed, img, svg, video, audio, form, [hidden]").remove()
        doc.select("[aria-hidden=true], .preheader, #preheader, [class*=preheader]").remove()
        val invisible = Regex("""(?:^|;)(?:display:none|visibility:hidden|mso-hide:all|opacity:0(?:\.0+)?|font-size:0(?:px|pt|em)?)(?:!important)?(?:;|$)""")
        doc.select("[style]").filter { node ->
            invisible.containsMatchIn(node.attr("style").lowercase().filterNot(Char::isWhitespace))
        }.forEach { it.remove() }
        doc.select("br").after("\n")
        doc.select("p, div, li, tr, blockquote, h1, h2, h3, h4").after("\n")
        return doc.body().wholeText().replace(Regex("[\\t ]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    /** 兼容 QQ 邮件中仍使用的 GBK、GB18030、Big5 等字符集。 */
    private fun text(part: Part): String {
        val raw = MailRules.bytes(part.inputStream, MailRules.MAX_BODY)
        val declared = runCatching { ContentType(part.contentType).getParameter("charset") }.getOrNull()
        val charset = runCatching { Charset.forName(MimeUtility.javaCharset(declared ?: "UTF-8")) }.getOrDefault(Charsets.UTF_8)
        return String(raw, charset)
    }

    /** 摘要按 MIME 结构读文字节点的前 2 KiB，跳过附件及隐藏元素。 */
    fun snippet(part: Part, depth: Int): String? {
        if (depth > 8 || attachment(part)) return null
        if (part.isMimeType("multipart/*")) {
            val tree = part.content as? Multipart ?: return null
            for (index in 0 until minOf(10, tree.count)) {
                snippet(tree.getBodyPart(index), depth + 1)?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return null
        }
        if (!part.isMimeType("text/plain") && !part.isMimeType("text/html")) return null
        val data = ByteArray(2048)
        val read = part.inputStream.use { it.read(data) }
        if (read < 1) return null
        val encoding = runCatching { MimeUtility.javaCharset(ContentType(part.contentType).getParameter("charset") ?: "UTF-8") }
            .getOrDefault("UTF-8")
        val raw = String(data, 0, read, runCatching { Charset.forName(encoding) }.getOrDefault(Charsets.UTF_8))
        return (if (part.isMimeType("text/html")) html(raw) else raw).replace(Regex("\\s+"), " ").trim().take(160)
    }

    /** 仅带文件名或附件标记的节点向作者展示为可下载文件。 */
    private fun attachment(part: Part) = part.disposition.equals(Part.ATTACHMENT, true) || !part.fileName.isNullOrBlank()

    /** 纯文本优先，只有 HTML 时离线转换。设置树深、节点数和总文本上限。 */
    fun letter(header: MailHeader, message: Message): MailLetter {
        val files = mutableListOf<MailPart>()
        var plain = ""
        var markup = ""
        var count = 0
        /** 多段邮件只读正文候选，附件保留定位信息。 */
        fun visit(part: Part, path: List<Int>) {
            if (path.size > 12 || ++count > 160) throw MailFailure(MailIssue.TooLarge)
            when {
                attachment(part) -> files += MailPart(path, MailRules.fileName(part.fileName.orEmpty()), part.size)
                part.isMimeType("multipart/*") -> {
                    val tree = part.content as? Multipart ?: return
                    for (i in 0 until tree.count) visit(tree.getBodyPart(i), path + i)
                }
                part.isMimeType("text/plain") && plain.isBlank() -> plain = text(part)
                part.isMimeType("text/html") && markup.isBlank() && plain.isBlank() -> markup = html(text(part))
            }
        }
        visit(message, emptyList())
        /** 引用地址只保留标准邮箱，避免显示名注入另一位收件人。 */
        fun names(list: Array<Address>?) = list.orEmpty().filterIsInstance<InternetAddress>().mapNotNull {
            it.address?.takeIf { addr -> addr.none(Char::isISOControl) }
        }.joinToString(", ")
        return MailLetter(header, names(message.replyTo), names(message.getRecipients(Message.RecipientType.TO)),
            names(message.getRecipients(Message.RecipientType.CC)), plain.ifBlank { markup }, files,
            plain.isBlank() && markup.isNotBlank(), names(message.from))
    }

    /** 下载附件时不信任旧尺寸和路径，更不主动打开它。 */
    fun file(message: Message, item: MailPart): ByteArray {
        var part: Part = message
        for (index in item.path) {
            if (!part.isMimeType("multipart/*")) throw MailFailure(MailIssue.Missing)
            part = (part.content as Multipart).getBodyPart(index)
        }
        if (!attachment(part) || MailRules.fileName(part.fileName.orEmpty()) != item.name) throw MailFailure(MailIssue.Changed)
        return MailRules.bytes(part.inputStream, MailRules.MAX_DOWNLOAD)
    }

    /** 密送地址只给 SMTP 信封，绝不进入正文和追加到已发送的副本。 */
    fun outgoing(session: Session, account: MailAccount, d: MailDraft, file: (DraftFile) -> ByteArray): MimeMessage {
        if (!MailRules.validDraft(d) || account.id != d.account) throw MailFailure(MailIssue.Invalid)
        return MimeMessage(session).apply {
            setFrom(InternetAddress(account.email))
            for (addr in MailRules.addresses(d.to)) addRecipient(Message.RecipientType.TO, addr)
            for (addr in MailRules.addresses(d.cc)) addRecipient(Message.RecipientType.CC, addr)
            setSubject(d.subject, "UTF-8")
            sentDate = Date()
            if (d.replyId.matches(Regex("<[^\\s<>]{1,990}>"))) {
                setHeader("In-Reply-To", d.replyId)
                setHeader("References", d.replyId)
            }
            if (d.files.isEmpty()) setText(d.text, "UTF-8")
            else {
                val parts = MimeMultipart("mixed")
                parts.addBodyPart(MimeBodyPart().apply { setText(d.text, "UTF-8") })
                for (item in d.files) {
                    val data = file(item)
                    if (data.size != item.size) throw MailFailure(MailIssue.Missing)
                    parts.addBodyPart(MimeBodyPart().apply {
                        dataHandler = DataHandler(ByteArrayDataSource(data, "application/octet-stream"))
                        fileName = MimeUtility.encodeText(MailRules.fileName(item.name), "UTF-8", "B")
                        disposition = Part.ATTACHMENT
                    })
                }
                setContent(parts)
            }
            saveChanges()
        }
    }
}
