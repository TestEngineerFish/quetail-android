package com.geek.quetail.feature.mail

import com.geek.quetail.net.QuetailJson
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.net.SocketException
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList
import javax.mail.Session
import javax.mail.internet.MimeMessage
import javax.net.ssl.SSLException
import kotlin.concurrent.thread

/** 只从项目内读取公开预设，不读取个人账号、用户配置或真实邮箱。 */
private fun presets(): File = File("src/main/assets/mail/providers.json")

/** 纯协议规则用例，执行时不依赖 Android 上下文。 */
class MailRulesTest {
    /** 合成邮箱不指向任何真实域名。 */
    private val provider = QuetailJson.decodeFromString<List<MailProvider>>(presets().readText()).first()
    /** 固定索引，验证消息重建、提醒和 MIME 解析。 */
    private val row = MailHeader(MailRef("a", "INBOX", 1, 12), "甲", "测试", 1, false, false, true, "<a@example.test>")

    /** PC、Android 与 iOS 的预设沿用同一份文件。离线单仓测试也能查出漂移。 */
    @Test fun presetsAndRoles() {
        val data = presets().readBytes()
        val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        assertEquals("9cbe4cf95c43e9aa487464981930a273c2df36626893c60f12d50fdff3c3006e", hash)
        for (file in listOf(
            File("../../quetail-pc/electron/core/mail/providers.json"),
            File("../../quetail-ios/QuetailiOS/Resources/providers.json"),
        )) {
            if (System.getenv("QUETAIL_REQUIRE_WORKSPACE") != null) check(file.isFile) { "缺少跨端邮件预设 $file" }
            if (file.isFile) assertArrayEquals(data, file.readBytes())
        }
        val providers = QuetailJson.decodeFromString<List<MailProvider>>(presets().readText())
        assertEquals(listOf(300, 60, 60, 120), providers.map { it.pollSec })
        assertEquals("qq", MailRules.detect("sample@FOXMAIL.COM", providers)?.id)
        assertEquals("gmail", MailRules.detect("sample@gmail.com", providers)?.id)
        for (email in listOf("", "gmail.com", "@qq.com", "a@b@qq.com", "user@company.example", "a@evilqq.com")) {
            assertNull(MailRules.detect(email, providers))
        }
        val folders = MailRules.folders(listOf("异名" to listOf("\\Sent"), "Deleted Items" to emptyList(),
            "inbox" to listOf("\\Trash")), provider).associate { it.path to it.role }
        assertEquals("sent", folders["异名"])
        assertEquals("trash", folders["Deleted Items"])
        assertEquals("inbox", folders["inbox"])
    }

    /** 共享目录先出现、路径与真实标记冲突、多个同名候选时都不能把邮件写错地方。 */
    @Test fun specialFoldersUseGlobalPriorityAndRejectAmbiguity() {
        val entries = listOf("Shared/Sent" to emptyList(), "Public/Trash" to emptyList(),
            "[Gmail]/Sent Mail" to emptyList(), "Sent" to emptyList(), "Trash" to emptyList(),
            "真实已发送" to listOf("\\Sent"), "真实废纸篓" to listOf("\\Trash"))
        val all = MailRules.folders(entries, provider)
        assertEquals("真实已发送", all.single { it.role == "sent" }.path)
        assertEquals("真实废纸篓", all.single { it.role == "trash" }.path)
        val conflict = entries + listOf("Other" to listOf("\\Sent"), "More" to listOf("\\Trash"))
        assertTrue(MailRules.folders(conflict, provider).all { it.role == "folder" })
        assertTrue(MailRules.folders(entries.take(2), provider).all { it.role == "folder" })
        assertEquals("[Gmail]/Sent Mail", MailRules.folders(entries.take(4), provider).single { it.role == "sent" }.path)
    }

    /** 同号异世代不能读、移或删，老邮件、已读和首次导入不发通知。 */
    @Test fun uidAndNotifications() {
        val old = MailPage(1, emptyList(), 0, false, 11)
        val new = MailPage(1, listOf(row), 1, false, 12)
        assertEquals(listOf(row), MailRules.arrived(old, new))
        assertTrue(MailRules.arrived(null, new).isEmpty())
        assertTrue(MailRules.arrived(old.copy(validity = 2), new).isEmpty())
        assertTrue(MailRules.arrived(new, new).isEmpty())
        assertTrue(MailRules.arrived(old, new.copy(rows = listOf(row.copy(read = true)))).isEmpty())
        for (ref in listOf(row.ref.copy(account = "b"), row.ref.copy(folder = "Sent"),
            row.ref.copy(validity = 2), row.ref.copy(uid = 0))) {
            assertTrue(runCatching { MailRules.checkRef("a", "INBOX", 1, ref) }.isFailure)
        }
    }

    /** 表单禁止头注入、非法地址、明文降级和重复发送状态。 */
    @Test fun fieldsAndLimits() {
        val draft = MailDraft("a", to = "one@example.test", text = "内容")
        assertTrue(MailRules.validDraft(draft))
        assertFalse(MailRules.validDraft(draft.copy(to = "invalid")))
        assertFalse(MailRules.validDraft(draft.copy(subject = "bad\nBcc: x@example.test")))
        assertFalse(MailRules.validDraft(draft.copy(to = "one@example.test\r\nBcc: x@example.test")))
        assertFalse(MailRules.validDraft(draft.copy(pending = "<sent@test>")))
        assertFalse(MailRules.validHost(MailHost("smtp.example.test:25", 25, false)))
        assertFalse(MailRules.validHost(MailHost("smtp.example.test", 0, false)))
        assertEquals("x", MailRules.fileName("/private/tmp/../x\u202e"))
        assertTrue(runCatching { MailRules.bytes(ByteArrayInputStream(ByteArray(10)), 9) }.isFailure)
    }

    /** 不执行 HTML，不取外链，保留中文字符和可见段落，附件单独按路径读取。 */
    @Test fun safeReadingAndAttachments() {
        val text = "<style>hidden</style><script>bad()</script><p>你好</p><img src='https://example.test/pixel'><br>测试"
        val content = "From: test@example.test\r\nSubject: test\r\nMIME-Version: 1.0\r\n" +
            "Content-Type: multipart/mixed; boundary=part\r\n\r\n--part\r\nContent-Type: text/html; charset=gbk\r\n\r\n" +
            text + "\r\n--part\r\nContent-Disposition: attachment; filename=part.txt\r\n" +
            "Content-Type: text/plain\r\nContent-Transfer-Encoding: base64\r\n\r\nYWJj\r\n--part--\r\n"
        val mail = MimeMessage(Session.getInstance(Properties()), content.toByteArray(charset("GBK")).inputStream())
        val letter = MailMime.letter(row, mail)
        assertTrue(letter.fromHtml)
        assertTrue(letter.text.contains("你好"))
        assertTrue(letter.text.contains("测试"))
        assertFalse(letter.text.contains("bad"))
        assertFalse(letter.text.contains("pixel"))
        assertFalse(letter.text.contains("hidden"))
        assertEquals("abc", String(MailMime.file(mail, letter.files.single())))
        assertTrue(runCatching { MailMime.file(mail, letter.files.single().copy(name = "other")) }.isFailure)
        assertEquals("test@example.test", MailRules.reply(letter, false, false, "x@example.test").to)
        assertEquals("", MailRules.reply(letter, true, false, "x@example.test").to)
    }
}

/** 本进程自签的回环 TLS 对端。只实现测试所需的 IMAP、SMTP 指令，不连接外部邮箱。 */
private class MailPeer(private val smtp: Boolean) : AutoCloseable {
    /** 每例临时生成 localhost 证书，客户端仍校验证书链和主机名。 */
    private val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    /** 服务器只绑定本机，随机端口。 */
    private val server = HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        .serverSocketFactory.createServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    /** 只有客户端测试对象可以使用这份信任配置。 */
    val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build().sslSocketFactory()
    /** 临时端口随本例退出释放。 */
    val endpoint = MailHost("localhost", server.localPort, true)
    /** 只留合成测试内容以断言密送、收件人与单次投递。 */
    val messages = CopyOnWriteArrayList<String>()
    /** 模拟 SMTP 完成数据接收后回应丢失。 */
    var dropReceipt = false
    /** 模拟信封阶段明确拒绝一个收件人，检查 sendpartial=false。 */
    var refuseRecipient = false
    /** 模拟服务器目录重建。 */
    var epoch = 9
    /** 统计实际经过 SMTP 信封的收件人数。 */
    var recipients = 0
    /** 记录客户端是否只在正确世代标记邮件。 */
    var changes = 0

    /** 逐条处理本机 TLS 会话，关闭服务时退出。 */
    private val worker = thread(isDaemon = true) {
        while (!server.isClosed) {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val output = socket.getOutputStream()
                    /** 发送 CRLF 结束的一条协议响应。 */
                    fun write(line: String) {
                        output.write((line + "\r\n").toByteArray(Charsets.ISO_8859_1))
                        output.flush()
                    }
                    write(if (smtp) "220 localhost ESMTP" else "* OK [CAPABILITY IMAP4rev1 UIDPLUS] ready")
                    while (true) {
                        val line = input.readLine() ?: break
                        if (smtp) {
                            when (line.substringBefore(" ").uppercase()) {
                                "EHLO", "HELO" -> write("250-localhost\r\n250 AUTH PLAIN")
                                "AUTH" -> write("235 authenticated")
                                "RCPT" -> {
                                    recipients++
                                    write(if (refuseRecipient && recipients == 2) "550 refused" else "250 accepted")
                                }
                                "DATA" -> {
                                    write("354 send")
                                    val data = StringBuilder()
                                    while (true) {
                                        val row = input.readLine() ?: break
                                        if (row == ".") break
                                        data.append(row).append("\r\n")
                                    }
                                    messages.add(data.toString())
                                    if (dropReceipt) break
                                    write("250 stored")
                                }
                                "QUIT" -> { write("221 bye"); break }
                                else -> write("250 OK")
                            }
                        } else {
                            val tag = line.substringBefore(" ")
                            val cmd = line.substringAfter(" ").uppercase()
                            when {
                                cmd.startsWith("CAPABILITY") -> write("* CAPABILITY IMAP4rev1 UIDPLUS")
                                cmd.startsWith("EXAMINE") || cmd.startsWith("SELECT") -> {
                                    write("* FLAGS (\\Seen \\Flagged \\Deleted)")
                                    write("* 1 EXISTS")
                                    write("* 0 RECENT")
                                    write("* OK [UIDVALIDITY $epoch] valid")
                                    write("* OK [UIDNEXT 22] next")
                                    write("$tag OK [" + (if (cmd.startsWith("EXAMINE")) "READ-ONLY" else "READ-WRITE") + "] open")
                                    continue
                                }
                                cmd.startsWith("SEARCH") -> write("* SEARCH 1")
                                cmd.contains("FETCH") -> {
                                    val addr = "((\"Tester\" NIL \"sender\" \"example.test\"))"
                                    val envelope = "(\"Wed, 1 Jan 2025 12:00:00 +0000\" \"hello\" $addr $addr $addr $addr NIL NIL NIL \"<x@test>\")"
                                    val structure = "(\"TEXT\" \"PLAIN\" (\"CHARSET\" \"UTF-8\") NIL NIL \"7BIT\" 5 1)"
                                    val body = if (cmd.contains("BODY.PEEK[TEXT]")) " BODY[TEXT]<0> {5}\r\nhello" else ""
                                    write("* 1 FETCH (UID 21 FLAGS () RFC822.SIZE 5 ENVELOPE $envelope BODYSTRUCTURE $structure$body)")
                                }
                                cmd.startsWith("STORE") -> { changes++; write("* 1 FETCH (FLAGS (\\Seen))") }
                                cmd.startsWith("LOGOUT") -> { write("* BYE"); write("$tag OK logout"); break }
                            }
                            write("$tag OK done")
                        }
                    }
                }
            } catch (_: SocketException) {
                if (server.isClosed) break
            } catch (_: SSLException) {
                // 故意让不信任测试证书的客户端在握手时失败。
            }
        }
    }

    /** 结束后不留监听端口。 */
    override fun close() {
        server.close()
        worker.join(1000)
    }
}

/** 使用真正 JavaMail 实现与独立 TLS 服务器互通，覆盖收、发、格式、旧 UID 和回执丢失。 */
class MailProtocolTest {
    /** 模拟账号只走回环端口，不能指向平台。 */
    private val provider = QuetailJson.decodeFromString<List<MailProvider>>(presets().readText()).last()
    /** 指定精确的本机测试协议端点。 */
    private fun account(peer: MailPeer) = MailAccount("test", "self@example.test", "custom", peer.endpoint, peer.endpoint)

    /** 实际 IMAP SELECT、FETCH、PEEK、SEARCH 与设置标记；文件夹重建后拒绝操作。 */
    @Test fun readAndRejectStaleId() = MailPeer(false).use { peer ->
        val wire = MailWire(account(peer), provider, "synthetic", peer.trust)
        val row = wire.page().rows.single()
        assertEquals(21L, row.ref.uid)
        assertEquals("hello", row.subject)
        assertEquals("hello", wire.read(row).text)
        assertEquals(0, peer.changes)
        wire.flag(row.ref, false, true)
        assertEquals(1, peer.changes)
        assertEquals(row.ref, wire.page(query = "hello").rows.single().ref)
        peer.epoch++
        val error = runCatching { wire.flag(row.ref, true, true) }.exceptionOrNull() as MailFailure
        assertEquals(MailIssue.Changed, error.issue)
        val stale = runCatching { wire.snippets(listOf(row)) }.exceptionOrNull() as MailFailure
        assertEquals(MailIssue.Changed, stale.issue)
        assertEquals(1, peer.changes)
    }

    /** 不曾拉过首页也能按原 UID 读到信头与正文，读连接不设置已读，重建收件箱后必须拒绝。 */
    @Test fun readNoticeBeyondFirstPage() = MailPeer(false).use { peer ->
        val wire = MailWire(account(peer), provider, "synthetic", peer.trust)
        val ref = MailRef("test", "INBOX", peer.epoch.toLong(), 21)
        val letter = wire.readInbox(ref)
        assertEquals(ref, letter.header.ref)
        assertEquals("hello", letter.header.subject)
        assertEquals("hello", letter.text)
        assertThrows(MailFailure::class.java) { wire.readInbox(ref.copy(account = "another")) }
        assertThrows(MailFailure::class.java) { wire.readInbox(ref.copy(folder = "Sent")) }
        assertThrows(MailFailure::class.java) { wire.readInbox(ref.copy(uid = 20)) }
        peer.epoch++
        assertEquals(MailIssue.Changed, assertThrows(MailFailure::class.java) { wire.readInbox(ref) }.issue)
        assertEquals(0, peer.changes)
    }

    /** 真实 SMTP 信封里能看到密送，原始邮件里不能出现，附件和中文主题可往返。 */
    @Test fun sendOnceAndDoNotLeakBcc() = MailPeer(true).use { peer ->
        val wire = MailWire(account(peer), provider, "synthetic", peer.trust)
        val draft = MailDraft("test", to = "reader@example.test", bcc = "private@example.test", subject = "测试",
            text = "你好", files = listOf(DraftFile("safe", "demo.txt", 3)))
        var marked = ""
        wire.send(draft, { "abc".toByteArray() }) { marked = it }
        val data = peer.messages.single()
        assertFalse(data.contains("private@example.test"))
        assertEquals(2, peer.recipients)
        val mail = MimeMessage(Session.getInstance(Properties()), data.toByteArray(Charsets.ISO_8859_1).inputStream())
        assertEquals(marked, mail.messageID)
        assertEquals("测试", mail.subject)
        val dup = draft.copy(pending = marked)
        assertTrue(runCatching { wire.send(dup, { byteArrayOf() }) { } }.isFailure)
        assertEquals(1, peer.messages.size)
    }

    /** 第二个收件人被拒收时，第一个也没有收到信，可以改好地址后再次提交。 */
    @Test fun refusedEnvelopeIsNotAnUnknownDelivery() = MailPeer(true).use { peer ->
        peer.refuseRecipient = true
        val wire = MailWire(account(peer), provider, "synthetic", peer.trust)
        val draft = MailDraft("test", to = "one@example.test,two@example.test", text = "hello")
        val error = runCatching { wire.send(draft, { byteArrayOf() }) { } }.exceptionOrNull() as MailFailure
        assertEquals(MailIssue.Smtp, error.issue)
        assertEquals(2, peer.recipients)
        assertTrue(peer.messages.isEmpty())
    }

    /** 数据已被接收但断线时保持不确定，客户端不能自动重发。 */
    @Test fun droppedReceipt() = MailPeer(true).use { peer ->
        peer.dropReceipt = true
        val wire = MailWire(account(peer), provider, "synthetic", peer.trust)
        val error = runCatching {
            wire.send(MailDraft("test", to = "reader@example.test", text = "test"), { byteArrayOf() }) { }
        }.exceptionOrNull() as MailFailure
        assertEquals(MailIssue.Uncertain, error.issue)
        assertEquals(1, peer.messages.size)
    }

    /** 未受信任的合成证书在 SMTP 认证前就应该失败。 */
    @Test fun rejectUntrustedServer() = MailPeer(true).use { peer ->
        val wire = MailWire(account(peer), provider, "synthetic")
        val error = runCatching {
            wire.send(MailDraft("test", to = "reader@example.test", text = "test"), { byteArrayOf() }) { }
        }.exceptionOrNull() as MailFailure
        assertEquals(MailIssue.Smtp, error.issue)
        assertTrue(peer.messages.isEmpty())
    }
}
