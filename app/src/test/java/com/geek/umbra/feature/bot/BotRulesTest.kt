package com.geek.umbra.feature.bot

import com.geek.umbra.feature.engine.EngineAccount
import com.geek.umbra.feature.engine.EngineModel
import com.geek.umbra.feature.engine.EngineSource
import com.geek.umbra.feature.engine.EngineSummary
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P3 Bot 会话纯判据用例：契约里的会话名、干活方式、表单必填与「秘书派来的活」卡片。 */
class BotRulesTest {
    @Test fun conversationCases() {
        assertEquals("bot:bt_1", BotRules.conversation("bt_1"))
        assertEquals("bt_1", BotRules.botId("bot:bt_1"))
        assertNull(BotRules.botId("assistant"))
        assertNull(BotRules.botId("device:abc"))
    }

    @Test fun kindAndValidationCases() {
        assertEquals("secretary", BotRules.pickerRole("chat"))
        assertEquals("coding", BotRules.pickerRole("local"))
        assertNull(BotRules.validationError("前端", "chat", null))
        assertNull(BotRules.validationError("前端", "local", "ws_1"))
        assertEquals("先给 Bot 起个名字", BotRules.validationError(" ", "chat", null))
        assertEquals("本机型 Bot 要先选工作目录", BotRules.validationError("前端", "local", null))
    }

    @Test fun displayAndFlagCases() {
        val e = EngineSummary(
            channel = "api", source = EngineSource("deepseek", "DeepSeek"), model = EngineModel("deepseek-v4-pro", "deepseek-v4-pro"),
            account = EngineAccount(kind = "key", label = "工作用"),
        )
        val bot = Bot(id = "b1", name = "前端", chain = listOf(e))
        assertEquals("DeepSeek · deepseek-v4-pro（工作用）", BotRules.currentModelLabel(bot))
        assertEquals("还没指定", BotRules.currentModelLabel(bot.copy(chain = emptyList())))
        assertFalse(BotRules.usesDefault(bot, "coding"))
        assertFalse(BotRules.usesDefault(bot, "review"))
        assertTrue(BotRules.usesDefault(bot.copy(flags = BotFlags(defaultCoding = true)), "coding"))
        val review = bot.copy(flags = BotFlags(defaultReview = true))
        assertTrue(BotRules.usesDefault(review, "review"))
        assertTrue(BotRules.usesDefault(bot.copy(flags = BotFlags(builtinRole = "coding")), "coding"))
    }

    @Test fun delegationCases() {
        val meta = buildJsonObject {
            put("bot_delegation", buildJsonObject {
                put("task_id", "t1"); put("step_id", "s2"); put("goal", "改 React 界面"); put("status", "running")
            })
        }
        val d = BotRules.delegation(meta)
        assertEquals("t1", d?.taskId)
        assertEquals("改 React 界面", d?.goal)
        assertEquals("running", d?.status)
        assertNull(BotRules.delegation(buildJsonObject {}))
    }
}
