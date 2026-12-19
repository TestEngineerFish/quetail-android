package com.geek.quetail.feature.writing

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** 版本保存必须和平台同步相互独立，检验提交语义及回执的一致性。 */
class SavePlanTest {
    /** 主稿已经历多次修订，带原始配图和来源。 */
    private val main = Edition("article", "main", 4, 4, "旧题目", "原摘要", "正文", "old",
        listOf(Illustration("img", "图注")), listOf(Reference("来源", "https://example.org/source")), 1L)

    /** 使用固定输入验证同一主稿可以分别创建多个渠道的第一版。 */
    @Test fun creationKeepsReferencesAndDoesNotDeliver() {
        for (channel in WritingRules.editors.keys) {
            val plan = SavePlan(main, channel, " 新标题 ", "摘要", "改过的正文", "new")
            val payload = plan.payload()
            assertEquals(0, payload.getValue("expected_revision").jsonPrimitive.int)
            assertEquals(4, payload.getValue("base_revision").jsonPrimitive.int)
            assertEquals("新标题", payload.getValue("title").jsonPrimitive.content)
            assertEquals("new", payload.getValue("cover_id").jsonPrimitive.content)
            assertEquals(Json.encodeToJsonElement(main.images), payload["images"])
            assertEquals(Json.encodeToJsonElement(main.sources), payload["sources"])
            assertTrue(payload.keys.none { it in setOf("confirmed", "binding_id", "author", "url") })
            val result = main.copy(channel = channel, title = "新标题", revision = 1,
                summary = "摘要", body = "改过的正文", cover_id = "new")
            assertTrue(plan.matches(result))
            assertFalse(plan.matches(result.copy(images = emptyList())))
            assertFalse(plan.matches(result.copy(revision = 2)))
            assertFalse(plan.matches(result.copy(article_id = "other")))
            assertFalse(plan.matches(result.copy(channel = "main")))
        }
    }

    /** 渠道修订维持之前审阅过的主稿基线，主稿修订则跟进当前版次。 */
    @Test fun updateVersionIsNotAChannelMigration() {
        val channel = main.copy(channel = "wechat", revision = 2, base_revision = 3)
        val plan = SavePlan(channel, channel.channel, "新标题", "", "", "old")
        assertEquals(2, plan.expected)
        assertEquals(3, plan.base)
        assertTrue(plan.matches(channel.copy(revision = 3, title = "新标题", summary = "", body = "")))
        assertTrue(runCatching { SavePlan(channel, "csdn", "标题", "", "", "") }.isFailure)
        val mainPlan = SavePlan(main, "main", "标题", "", "文字", "img")
        assertEquals(4, mainPlan.expected)
        assertEquals(4, mainPlan.base)
        val newMain = main.copy(revision = 5, base_revision = 5, title = "标题", summary = "", body = "文字", cover_id = "img")
        assertTrue(mainPlan.matches(newMain))
        assertFalse(mainPlan.matches(newMain.copy(base_revision = 4)))
    }

    /** 超时重试保持请求编号，编辑或切换渠道则使用新编号。 */
    @Test fun sameRequestOnly() {
        val original = SavePlan(main, "wechat", "标题", "摘要", "正文", "img")
        val next = SavePlan(main, "wechat", "标题", "摘要", "正文", "img")
        assertNotEquals(original.request, next.request)
        assertEquals(original.request, next.reuse(original).request)
        assertNotEquals(original.request, next.copy(title = "新标题").reuse(original).request)
        assertNotEquals(original.request, next.copy(cover = "other").reuse(original).request)
        assertNotEquals(original.request, next.copy(channel = "zhihu").reuse(original).request)
    }
}
