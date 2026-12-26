package com.geek.quetail.feature.writing

import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.Tab
import com.geek.quetail.navigation.needsLogin
import com.geek.quetail.navigation.tab
import com.geek.quetail.net.QuetailJson
import org.junit.Assert.*
import org.junit.Test

/** 对照 iOS 写作助手与 PC channelKit.ts、deliveryView.ts 核验移动交稿边界。 */
class WritingRulesTest {
    /** 用独立版本和虚构账号构造记录，不依赖登录或连接服务器。 */
    private val version = Edition("art", "wechat", 4, 2, "标题", "摘要", "正文", "cover", emptyList(), emptyList(), 10)
    /** 绑定只提供展示字段，状态中没有密钥。 */
    private val account = WritingAccount("binding", "测试号", "wx…1234", true)
    /** 默认微信已验证且无交稿历史。 */
    private val bound = ChannelStatus(true, account, emptyList())

    /** 默认记录属于当前稿，发表地址仅在作者确认后出现。 */
    private fun record(stage: String, revision: Int = 4, time: Long = 42) = Delivery(
        "record", "wechat", "art", "binding", revision, stage, "测试号", "", time,
        if (stage == "published") "https://mp.weixin.qq.com/s/abcdef" else "", "",
    )

    /** 登录闸覆盖整个入口，不允许私图路径或稿件编号跨文章复用。 */
    @Test fun accessAndIdentity() {
        assertTrue(Route.Writing.needsLogin)
        assertEquals(Tab.Tool, Route.Writing.tab)
        assertTrue(WritingRules.valid(version, "art", "wechat"))
        assertFalse(WritingRules.valid(version, "art", "main"))
        assertFalse(WritingRules.valid(version, "other"))
        assertFalse(WritingRules.valid(version.copy(images = listOf(Illustration("../leak", ""))), "art"))
        listOf("..", "", "a/b", "%2e", "foo?x=1", "a".repeat(129)).forEach { assertFalse(WritingRules.id(it)) }
    }

    /** 主稿、人工渠道、未验证账号和异常回执都不能同步到公众号。 */
    @Test fun permitOnlyVerifiedWechat() {
        assertTrue(WritingRules.view(version, bound).canSync)
        assertFalse(WritingRules.view(version.copy(channel = "main"), bound).canRecord)
        assertFalse(WritingRules.view(version, bound.copy(enabled = false)).canSync)
        assertFalse(WritingRules.view(version, bound.copy(account = null)).canSync)
        assertFalse(WritingRules.view(version, bound.copy(account = account.copy(verified = false))).canSync)
        assertFalse(WritingRules.view(version, bound.copy(account = account.copy(label = "换\n行"))).canSync)
        assertFalse(WritingRules.view(version, bound.copy(account = account.copy(app_hint = "wx0123456789abcdef"))).canSync)
        val manual = WritingRules.view(version.copy(channel = "juejin"), ChannelStatus(false, null, emptyList()))
        assertTrue(manual.canRecord)
        assertFalse(manual.canSync)
    }

    /** 旧稿处于待核对时，新稿也不能盲发；之后作者登记了正式链接，可解除之前的待核对。 */
    @Test fun latestPendingAndResolution() {
        for (stage in listOf("syncing", "unknown", "conflict")) {
            val pending = record(stage, 2, 12)
            val view = WritingRules.view(version, bound.copy(records = listOf(record("draft", 1, 1), pending)))
            assertEquals(pending, view.status)
            assertFalse(view.canSync)
            assertEquals(stage != "syncing", view.canRecord)
        }
        val resolved = bound.copy(records = listOf(record("unknown", 1, 3), record("published", 2, 8)))
        assertTrue(WritingRules.view(version, resolved).canSync)
        assertNull(WritingRules.view(version, resolved).status)
        val previous = WritingRules.view(version, bound.copy(records = listOf(record("draft", 2))))
        assertEquals(2, previous.previous?.revision)
        assertTrue(previous.canSync)
    }

    /** 不能把另一账号、版次或渠道的回执冒充成功，同一版已同步后不得重复。 */
    @Test fun receipts() {
        val draft = record("draft")
        assertTrue(WritingRules.matches(version, bound, draft, null))
        for (wrong in listOf(draft.copy(channel = "zhihu"), draft.copy(article_id = "elsewhere"),
            draft.copy(binding_id = "someone"), draft.copy(revision = 2), draft.copy(stage = "newstatus"),
            draft.copy(author = "\nother"), draft.copy(url = "https://example.org/"))) {
            assertFalse(WritingRules.matches(version, bound, wrong, null))
        }
        assertFalse(WritingRules.view(version, bound.copy(records = listOf(draft))).canSync)
        assertTrue(WritingRules.view(version, bound.copy(records = listOf(record("failed")))).canSync)
        val done = record("published")
        assertFalse(WritingRules.matches(version, bound, done, "https://mp.weixin.qq.com/s/otherid"))
        assertTrue(WritingRules.matches(version, bound, done, done.url))
        assertFalse(WritingRules.view(version, bound.copy(records = listOf(done))).canRecord)
        assertNull(WritingRules.view(version, bound.copy(records = listOf(done.copy(binding_id = "another")))).status)
    }

    /** 国内技术平台只接受正式文章路径。去掉分享参数，禁止仿冒域名和任意登录链接。 */
    @Test fun canonicalLinks() {
        for ((key, value) in listOf(
            "wechat" to "https://mp.weixin.qq.com/s/abcdef",
            "zhihu" to "https://zhuanlan.zhihu.com/p/123",
            "zhihu" to "https://www.zhihu.com/question/1/answer/2",
            "juejin" to "https://juejin.cn/post/123",
            "csdn" to "https://blog.csdn.net/Name_X/article/details/123",
        )) {
            assertEquals(value, WritingRules.publishedUrl(key, "$value/?utm_source=test#fragment"))
            assertNull(WritingRules.publishedUrl(key, value.replace("https:", "http:")))
            assertNull(WritingRules.publishedUrl(key, value.replace("https://", "https://test@example.org/")))
            assertNull(WritingRules.publishedUrl(key, value.replace("https://", "https://test@")))
            assertNull(WritingRules.publishedUrl(key, WritingRules.editors.getValue(key)))
        }
        val url = "https://mp.weixin.qq.com/s?__biz=abcd%2Bef%3D&mid=21&idx=1&sn=" + "b".repeat(32)
        assertEquals(url, WritingRules.publishedUrl("wechat", "$url&scene=14"))
        assertNull(WritingRules.publishedUrl("wechat", "$url&mid=22"))
        assertNull(WritingRules.publishedUrl("wechat", "$url&previewkey=x"))
        assertNull(WritingRules.publishedUrl("wechat", "https://mp.weixin.qq.com/s/abcdef?previewkey=x"))
        assertNull(WritingRules.publishedUrl("wechat", "https://mp.weixin.qq.com/s/abcdef?%"))
    }

    /** 按码点与微信上限核对表单。 */
    @Test fun preflight() {
        assertNull(WritingRules.issue(version.copy(title = "𠮷".repeat(32)), "署".repeat(16)))
        assertEquals("title", WritingRules.issue(version.copy(title = "字".repeat(33)), ""))
        assertEquals("summary", WritingRules.issue(version.copy(summary = "摘".repeat(121)), ""))
        assertEquals("author", WritingRules.issue(version, "作\n者"))
        assertEquals("author", WritingRules.issue(version, "名".repeat(17)))
        assertEquals("cover", WritingRules.issue(version.copy(cover_id = ""), ""))
        assertEquals("body", WritingRules.issue(version.copy(body = "文".repeat(20000)), ""))
        assertEquals("source", WritingRules.issue(version.copy(sources = listOf(Reference("", "file:///tmp/x"))), ""))
    }

    /** 只有真的产出文章才开放阅读，阶段未知不能伪报完成。 */
    @Test fun jobAndDecoding() {
        val result = QuetailJson.decodeFromString<WritingJobs>(
            """{"items":[{"task_id":"id","topic":"主题","stage":"review","article_id":"","revision":0,"online":false}]}""")
        val job = result.items.single()
        assertTrue(job.running)
        assertFalse(job.readable)
        assertFalse(job.copy(stage = "draft").readable)
        val ready = job.copy(stage = "draft", article_id = "article", revision = 1)
        assertTrue(ready.readable)
        assertFalse(ready.running)
        assertFalse(ready.copy(stage = "cancelled").readable)
        assertTrue(ready.copy(stage = "outline").readable)
    }
}
