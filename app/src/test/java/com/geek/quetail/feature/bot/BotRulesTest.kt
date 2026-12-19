// 本机 Bot 纯判据的用例：会话名、创建门控、在线/离线列表行、离线条幅、排队小字、委派卡、方案卡承接人。
package com.geek.quetail.feature.bot

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotRulesTest {
    private fun bot(device: BotDevice?, queued: Int = 0) = Bot(id = "b1", name = "前端", device = device, queuedCount = queued)
    private val online = bot(BotDevice("d1", "公司电脑", online = true))
    private val offline = bot(BotDevice("d2", "家里电脑", online = false))

    @Test fun conversationRoundTrip() {
        assertEquals("bot:b1", BotRules.conversation("b1"))
        assertEquals("b1", BotRules.botId("bot:b1"))
        assertNull(BotRules.botId("secretary"))
        assertNull(BotRules.botId("bot:"))
    }

    @Test fun missingPiecesAll() {
        assertEquals(listOf("起个名字", "选一台电脑", "选工作目录", "至少一个模型"),
            BotRules.missingPieces("", null, null, 0))
    }

    @Test fun missingPiecesPartial() {
        assertEquals(listOf("选工作目录", "至少一个模型"), BotRules.missingPieces("前端", "d1", null, 0))
        assertTrue(BotRules.missingPieces("前端", "d1", "w1", 1).isEmpty())
    }

    @Test fun canCreateGate() {
        assertFalse(BotRules.canCreate("", "d1", "w1", 1))
        assertFalse(BotRules.canCreate("前端", null, "w1", 1))
        assertFalse(BotRules.canCreate("前端", "d1", null, 1))
        assertFalse(BotRules.canCreate("前端", "d1", "w1", 0))
        assertTrue(BotRules.canCreate("前端", "d1", "w1", 1))
    }

    @Test fun missingLineJoins() {
        assertEquals("还差：起个名字、选工作目录", BotRules.missingLine(listOf("起个名字", "选工作目录")))
        assertEquals("", BotRules.missingLine(emptyList()))
    }

    @Test fun statusLineOnline() {
        assertEquals("在线", BotRules.statusLine(online))
        assertTrue(BotRules.online(online))
    }

    @Test fun statusLineOfflinePlain() {
        assertEquals("离线", BotRules.statusLine(offline))
        assertFalse(BotRules.online(offline))
    }

    @Test fun statusLineOfflineQueued() {
        assertEquals("离线 · 有 2 条在排队", BotRules.statusLine(bot(BotDevice("d2", "家里电脑", false), queued = 2)))
    }

    @Test fun statusLineNoDeviceIsOffline() {
        // device 没给当离线：不知道就是不在线，不能乐观写「在线」
        assertEquals("离线", BotRules.statusLine(bot(null)))
    }

    @Test fun offlineBannerOnlyWhenOffline() {
        assertNull(BotRules.offlineBanner(online))
        assertEquals("家里电脑离线。消息会先排队，上线后按顺序处理。", BotRules.offlineBanner(offline))
    }

    @Test fun headerSubtitleIsDeviceName() {
        assertEquals("公司电脑", BotRules.headerSubtitle(online))
        assertEquals("", BotRules.headerSubtitle(bot(null)))
    }

    @Test fun queuedNoteNamesDevice() {
        assertEquals("等家里电脑上线", BotRules.queuedNote(offline))
    }

    @Test fun queueStateParsing() {
        val meta = buildJsonObject { put("queue_state", "queued") }
        assertEquals("queued", BotRules.queueState(meta))
        assertEquals("processing", BotRules.queueState(buildJsonObject { put("queue_state", "processing") }))
        assertNull(BotRules.queueState(buildJsonObject { put("queue_state", "done") }))
        assertNull(BotRules.queueState(JsonObject(emptyMap())))
        assertNull(BotRules.queueState(null))
    }

    @Test fun delegationParsing() {
        val meta = buildJsonObject {
            put("bot_delegation", buildJsonObject {
                put("task_id", "t1"); put("step_id", "s1"); put("goal", "搭页面骨架"); put("status", "running")
            })
        }
        val d = BotRules.delegation(meta)!!
        assertEquals("t1", d.taskId); assertEquals("s1", d.stepId); assertEquals("搭页面骨架", d.goal); assertEquals("running", d.status)
    }

    @Test fun delegationMissingTaskIdIsNull() {
        val meta = buildJsonObject { put("bot_delegation", buildJsonObject { put("goal", "x") }) }
        assertNull(BotRules.delegation(meta))
        assertNull(BotRules.delegation(null))
    }

    @Test fun delegationStatusDefaultsPending() {
        val meta = buildJsonObject { put("bot_delegation", buildJsonObject { put("task_id", "t1") }) }
        assertEquals("pending", BotRules.delegation(meta)!!.status)
    }

    @Test fun planAssigneeParsing() {
        val o = buildJsonObject { put("bot_id", "b1"); put("name", "前端") }
        val a = PlanCardRules.assignee(o)!!
        assertEquals("b1", a.botId); assertEquals("前端", a.name)
        assertNull(PlanCardRules.assignee(buildJsonObject { put("name", "前端") }))
        assertNull(PlanCardRules.assignee(null))
    }

    @Test fun planReviewerLine() {
        assertEquals("验收：验收", PlanCardRules.reviewerLine(PlanAssignee("b2", "验收")))
        assertEquals("验收：秘书", PlanCardRules.reviewerLine(null))
    }

    @Test fun planStepsParse() {
        val arr = listOf(
            buildJsonObject { put("title", "搭骨架"); put("assignee", buildJsonObject { put("bot_id", "b1"); put("name", "前端") }) },
            buildJsonObject { put("title", "补测试") },
        )
        val steps = PlanCardRules.steps(arr)
        assertEquals(2, steps.size)
        assertEquals("前端", steps[0].assignee?.name)
        assertNull(steps[1].assignee)
    }
}
