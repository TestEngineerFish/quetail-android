package com.geek.quetail.feature.mail

import com.geek.quetail.net.QuetailJson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.charset.Charset
import java.security.GeneralSecurityException
import java.util.Properties
import javax.crypto.KeyGenerator
import javax.mail.Session
import javax.mail.internet.MimeMessage

/** 本地状态与协议共用的边界测试。全部数据是合成的，不初始化 Android 密钥库和真实账号。 */
class MailLocalTest {
    /** 只为构造索引使用，测试不连接此域名。 */
    private val host = MailHost("mail.example.test", 993, true)
    /** 两个不同账户可以出现相同 UID。 */
    private val accounts = listOf("first", "second").map { MailAccount(it, "$it@example.test", "custom", host, host) }
    /** 含临时附件的已保存草稿。 */
    private val draft = MailDraft("first", to = "recipient@example.test", subject = "确认", text = "原文",
        files = listOf(DraftFile("a", "附件.txt", 42)))
    /** 设备重启后必须恢复发送锁。 */
    private val locked = MailCatalog(MailSnapshot(accounts), mapOf("first" to "synthetic-credential"))
        .save(draft).save(draft.copy(pending = "<first@example.test>"))
    /** 合成未读信头。 */
    private val header = MailHeader(MailRef("first", "INBOX", 1, 9), "来信人", "确认", 1, false, false, false, "<test@example.test>")

    /** 每次保存使用不同的随机 IV，文件名或密文被替换时认证必须失败。 */
    @Test fun encryptAndAuthenticate() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = MailCipher(key)
        val bytes = QuetailJson.encodeToString(locked).toByteArray()
        val encrypted = cipher.encrypt("catalog", bytes)
        assertFalse(encrypted.contentEquals(cipher.encrypt("catalog", bytes)))
        assertFalse(String(encrypted).contains("synthetic-credential"))
        assertFalse(locked.toString().contains("synthetic-credential"))
        assertArrayEquals(bytes, cipher.decrypt("catalog", encrypted))
        assertThrows(GeneralSecurityException::class.java) { cipher.decrypt("different", encrypted) }
        encrypted[12] = (encrypted[12].toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { cipher.decrypt("catalog", encrypted) }
    }

    /** 一到三封分别可达，聚合按投递顺序而非邮件日期。iOS: MailRulesTests.swift。 */
    @Test fun noticesSelectOriginalOrHighestUid() {
        val second = header.copy(date = 0, ref = header.ref.copy(uid = 17))
        val third = header.copy(date = 2000, ref = header.ref.copy(uid = 12))
        val fourth = third.copy(ref = header.ref.copy(uid = 15))
        val few = listOf(header, second, third)
        for (n in 0..3) assertEquals(few.take(n), MailRules.noticeItems("first", few.take(n)))
        assertEquals(listOf(second), MailRules.noticeItems("first", few + fourth))
        for (wrong in listOf(header.ref.copy(account = "second"), header.ref.copy(folder = "Sent"),
            header.ref.copy(validity = 2), header.ref.copy(uid = 0))) {
            assertTrue(MailRules.noticeItems("first", few + header.copy(ref = wrong)).isEmpty())
        }
    }

    /** 发件人和秘书同名、标题被截断或正文被系统折叠时，来源仍能从首行认出。 */
    @Test fun singleMailNoticeStartsWithSource() {
        val row = header.copy(sender = "秘书", snippet = "不能展示的正文")
        assertEquals(MailNoticeText("邮件 · 秘书", "确认"), MailRules.noticeText("邮件", row))
        val long = row.copy(sender = "林".repeat(240))
        assertTrue(MailRules.noticeText("邮件", long).title.startsWith("邮件 · 林"))
        assertEquals("邮件 · 小 林", MailRules.noticeText("邮件", row.copy(sender = " 小\r\n\u202E林 ")).title)
    }

    /** 来源本身、已经带来源的姓名和缺失姓名不拼出重复标题或空分隔符。 */
    @Test fun mailSourceAppearsOnlyOnce() {
        for (name in listOf("", "  ", "邮件", "邮件 · 邮件")) {
            assertEquals("邮件", MailRules.noticeText("邮件", header.copy(sender = name)).title)
        }
        assertEquals("邮件 · 邮件管理员", MailRules.noticeText("邮件", header.copy(sender = "邮件管理员")).title)
        assertEquals("Mail", MailRules.noticeText("Mail", header.copy(sender = "mail")).title)
        assertEquals("Mail · Lin", MailRules.noticeText("Mail", header.copy(sender = "MAIL · Lin")).title)
    }

    /** 邮件系统反复加标签或省略分隔空格时，保留真实姓名及其中的间隔号。 */
    @Test fun repeatedMailPrefixesIgnoreSpacing() {
        for (name in listOf("邮件·小林", "邮件 · 邮件·小林", "邮件\u3000·邮件·  小林", "邮\u202E件·小林")) {
            assertEquals("邮件 · 小林", MailRules.noticeText("邮件", header.copy(sender = name)).title)
        }
        assertEquals("邮件", MailRules.noticeText("邮件", header.copy(sender = "邮件·邮件 · ")).title)
        assertEquals("邮件 · 邮件管理员·小林", MailRules.noticeText("邮件", header.copy(sender = "邮件·邮件管理员·小林")).title)
        assertEquals("Mail · Lin", MailRules.noticeText("Mail", header.copy(sender = "Mail · MAIL · mail· Lin")).title)
        assertEquals("Mail · Mailroom", MailRules.noticeText("Mail", header.copy(sender = "Mailroom")).title)
    }

    /** 汇总只带数量，不能把定位用的最新信头、摘要或地址作为额外预览发给系统。 */
    @Test fun groupedNoticeUsesLocalizedCountOnly() {
        val row = header.copy(sender = "sender@example.test", snippet = "私密正文")
        for ((dir, expected) in listOf("values" to "邮件 · 4 封新邮件", "values-en" to "Mail · 4 new messages")) {
            val path = "src/main/res/$dir/strings_mail.xml"
            val xml = listOf(File(path), File("app/$path")).first { it.exists() }.readText()
            // JVM 单测不启动 Android，从打包用的两份资源读实际文案。
            fun value(key: String) = requireNotNull(Regex("<string name=\"$key\">([^<]+)</string>").find(xml)).groupValues[1]
            val count = value("mail_new_count").format(java.util.Locale.ROOT, 4)
            assertEquals(MailNoticeText(expected, null), MailRules.noticeText(value("mail_title"), row, count))
        }
    }

    /** 模拟进程重启，只有原设备、原链接和原定位密文合在一起才可解开，不接受公开链接拼接。 */
    @Test fun notificationSurvivesRestartAndRejectsTampering() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val url = "quetail://mail/random"
        val bytes = MailTap.seal(url, header.ref, MailCipher(key))
        val restored = MailCipher(key)
        assertEquals(header.ref, MailTap(url, bytes.copyOf()).open(restored))
        assertNull(MailTap(url, null).open(restored))
        assertNull(MailTap(url, byteArrayOf(1)).open(restored))
        assertNull(MailTap("quetail://mail/other", bytes).open(restored))
        assertNull(MailTap(url, QuetailJson.encodeToString(header.ref).toByteArray()).open(restored))
        bytes[12] = (bytes[12].toInt() xor 1).toByte()
        assertNull(MailTap(url, bytes).open(restored))
    }

    /** 同号信件按邮箱分开，挤出首页仍可定位。改代、换号、未到达的编号都退回列表。 */
    @Test fun noticeNeedsOriginalAccountAndGeneration() {
        val latest = header.copy(read = true, star = true)
        val other = header.copy(ref = header.ref.copy(account = "second"))
        val page = MailPage(1, listOf(latest), 0, true, 9)
        val state = MailSnapshot(accounts, mapOf("first" to page, "second" to page.copy(rows = listOf(other))))
        assertEquals(latest, state.notice(header.ref)?.row)
        assertEquals(other, state.notice(other.ref)?.row)
        val older = header.ref.copy(uid = 4)
        val missing = requireNotNull(state.notice(older))
        assertEquals(older, missing.ref)
        assertNull(missing.row)
        assertTrue(missing.viaNotice)
        for (wrong in listOf(older.copy(validity = 2), older.copy(uid = 10), older.copy(uid = 0),
            older.copy(account = "third"), older.copy(folder = "Sent"))) assertNull(state.notice(wrong))
        assertNull(state.copy(accounts = accounts.drop(1)).notice(header.ref))
        assertNull(state.copy(inbox = state.inbox - "first").notice(header.ref))
    }

    /** DATA 后断线、进程重启，旧编辑器和跨账号表单均不能覆盖或重投。 */
    @Test fun unresolvedDeliverySurvivesRestart() {
        val restored = QuetailJson.decodeFromString<MailCatalog>(QuetailJson.encodeToString(locked))
        assertEquals(locked, restored)
        val failure = assertThrows(MailFailure::class.java) { restored.save(draft) }
        assertEquals(MailIssue.Uncertain, failure.issue)
        assertThrows(MailFailure::class.java) { restored.save(draft.copy(account = "second")) }
        val sent = restored.finish(draft)
        assertTrue(sent.snapshot.drafts.isEmpty())
        assertThrows(MailFailure::class.java) { sent.save(draft) }
    }

    /** 服务器拒收只解锁当前账号、草稿及投递三者完全一致的记录，不改正文和附件。 */
    @Test fun unlockOnlyExactRejectedAttempt() {
        val id = "<first@example.test>"
        assertSame(locked, locked.rejected(draft, ""))
        assertSame(locked, locked.rejected(draft, "<stale@example.test>"))
        assertSame(locked, locked.rejected(draft.copy(account = "second"), id))
        assertSame(locked, locked.rejected(draft.copy(id = "another"), id))
        val restored = locked.rejected(draft, id)
        assertEquals(listOf(draft), restored.snapshot.drafts)
        val retry = restored.save(draft.copy(pending = "<retry@example.test>"))
        assertSame(retry, retry.rejected(draft, id))
    }

    /** 以服务器的总数为准，不能只数单页；星标、移出和已读不会影响其他账号、目录或旧世代。 */
    @Test fun unreadAcrossAccounts() {
        val first = MailPage(1, listOf(header), 200, true, 9)
        val second = first.copy(unread = 320, rows = listOf(header.copy(ref = header.ref.copy(account = "second"))))
        val s = MailSnapshot(accounts, mapOf("first" to first, "second" to second))
        assertEquals(520, s.unread)
        assertSame(s, s.patch(header.ref.copy(validity = 2)) { null })
        assertSame(s, s.patch(header.ref.copy(folder = "Sent")) { null })
        assertEquals(520, s.patch(header.ref) { it.copy(star = true) }.unread)
        val seen = s.patch(header.ref) { it.copy(read = true) }
        assertEquals(519, seen.unread)
        assertEquals(519, seen.patch(header.ref) { null }.unread)
        assertEquals(519, s.patch(header.ref) { null }.unread)
        assertEquals(second, seen.inbox["second"])
    }

    /** 提取正文与摘要不能夹带隐藏预览文案、追踪图片或被样式隐藏的提示词。 */
    @Test fun hiddenContentAndCharset() {
        val markup = """
            <div class="preheader">hidden1</div><div aria-hidden="true">hidden2</div>
            <p style="color:red; display: None !important">hidden3</p>
            <p style="visibility: hidden">hidden4</p><span style="opacity: 0.00">hidden5</span>
            <img src="https://example.test/pixel"><p>正文</p><span style="opacity:0.5">摘要</span>
        """.trimIndent()
        val text = MailMime.html(markup)
        assertFalse(text.contains("hidden"))
        assertFalse(text.contains("pixel"))
        assertTrue(text.contains("正文"))
        assertTrue(text.contains("摘要"))
        val prefix = "Content-Type: text/html; charset=GBK\r\n\r\n"
        val message = MimeMessage(Session.getInstance(Properties()), (prefix + markup).toByteArray(Charset.forName("GBK")).inputStream())
        assertEquals(text, MailMime.letter(header, message).text)
        assertEquals("正文 摘要", MailMime.snippet(message, 0))
    }

    /** 长邮件包含表情时分段不能截断代理对，也不能删掉换行。 */
    @Test fun paragraphLayoutIsLossless() {
        val text = "a".repeat(1599) + "🍃" + "\n内容".repeat(2500)
        val pieces = MailRules.paragraphs(text)
        assertEquals(text, pieces.joinToString(""))
        assertTrue(pieces.all { it.length <= 1600 && !it.last().isHighSurrogate() && !it.first().isLowSurrogate() })
    }

    /** 同一份协议目录词表覆盖中文、英文，禁止拿当前界面语言判断角色。 */
    @Test fun multilingualServerNames() {
        val p = MailProvider("sample", emptyList(), host, host, emptyMap(), "", "server", 120)
        val entries = listOf("已发送", "草稿箱", "Deleted Items", "垃圾邮件", "归档")
        assertEquals(listOf("sent", "drafts", "trash", "junk", "archive"),
            MailRules.folders(entries.map { it to emptyList() }, p).map { it.role })
    }

    /** 回复全部剔除本人、主收件人及重复地址；转发不可沿用旧的收件人或会话 ID。 */
    @Test fun replyAndForward() {
        val letter = MailLetter(header, "sender@example.test", "first@example.test, sender@example.test",
            "colleague@example.test, COLLEAGUE@example.test", "来信", emptyList(), false)
        val reply = MailRules.reply(letter, false, true, accounts.first().email)
        assertEquals("sender@example.test", reply.to)
        assertEquals("colleague@example.test", reply.cc)
        assertEquals(header.id, reply.replyId)
        val forward = MailRules.reply(letter, true, false, accounts.first().email)
        assertEquals("", forward.to + forward.cc + forward.bcc + forward.replyId)
        assertTrue(forward.files.isEmpty())
    }
}
