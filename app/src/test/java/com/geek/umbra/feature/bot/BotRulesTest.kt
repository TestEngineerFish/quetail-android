package com.geek.umbra.feature.bot

import com.geek.umbra.feature.engine.ChainItemWorkspace
import com.geek.umbra.feature.engine.EngineAccount
import com.geek.umbra.feature.engine.EngineModel
import com.geek.umbra.feature.engine.EngineSource
import com.geek.umbra.feature.engine.EngineSummary
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Bot 重整纯判据用例：混排显示名、availability 三档行文案、meta.engine 回复小字、表单必填。 */
class BotRulesTest {
    private fun api() = EngineSummary(
        channel = "api", source = EngineSource("deepseek", "DeepSeek"), model = EngineModel("deepseek-v4-pro", "deepseek-v4-pro"),
        account = EngineAccount(kind = "key", label = "工作用"),
    )
    private fun local(ws: ChainItemWorkspace? = null, online: Boolean = true) = EngineSummary(
        channel = "local_agent", source = EngineSource("cursor", "Cursor"), model = EngineModel("sonnet", "Sonnet 4.5"),
        account = EngineAccount(kind = "device", id = "d1", label = "公司电脑"),
        available = online, unavailableReason = if (online) "" else "公司电脑不在线",
        workspace = ws ?: ChainItemWorkspace("w1", "主仓", "~/Works/main"),
    )

    @Test fun conversationCases() {
        assertEquals("bot:bt_1", BotRules.conversation("bt_1"))
        assertEquals("bt_1", BotRules.botId("bot:bt_1"))
        assertNull(BotRules.botId("assistant"))
    }

    @Test fun validationCases() {
        assertNull(BotRules.validationError("前端"))
        assertEquals("先给 Bot 起个名字", BotRules.validationError("  "))
    }

    @Test fun chainItemLabelCases() {
        // 本机程序那一项：程序 · 模型（设备名）· 工作目录名（派活单「三」S10 逐字）
        assertEquals("Cursor · Sonnet 4.5（公司电脑）· 主仓", BotRules.chainItemLabel(local()))
        // API 模型照旧：来源 · 模型（账号）
        assertEquals("DeepSeek · deepseek-v4-pro（工作用）", BotRules.chainItemLabel(api()))
        // 本机程序没挂工作目录时如实省掉尾段，不编
        assertEquals("Cursor · Sonnet 4.5（公司电脑）", BotRules.chainItemLabel(local(ws = ChainItemWorkspace("w1", "", null))))
    }

    @Test fun currentModelLabelCases() {
        val bot = Bot(id = "b1", name = "前端", chain = listOf(api()))
        assertEquals("DeepSeek · deepseek-v4-pro（工作用）", BotRules.currentModelLabel(bot))
        assertEquals("还没指定", BotRules.currentModelLabel(bot.copy(chain = emptyList())))
        // availability.using 优先于首选：现在用备用时页头跟实际走
        val fb = bot.copy(availability = BotAvailability(state = "fallback", using = local(), reason = "公司电脑不在线"))
        assertEquals("Cursor · Sonnet 4.5（公司电脑）", BotRules.currentModelLabel(fb))
    }

    @Test fun listSecondLineCases() {
        val bot = Bot(id = "b1", name = "前端", roleDesc = "负责 React 界面", chain = listOf(api()))
        // ok 或还没拿到 availability：第二行是岗位描述
        assertEquals("负责 React 界面", BotRules.listSecondLine(bot).text)
        val fb = bot.copy(availability = BotAvailability(state = "fallback", using = local(), reason = ""))
        assertEquals("现在用备用：Cursor · Sonnet 4.5（公司电脑）", BotRules.listSecondLine(fb).text)
        assertEquals(BotLineTone.Muted, BotRules.listSecondLine(fb).tone)
        val off = bot.copy(availability = BotAvailability(state = "unavailable", using = null, reason = "公司电脑不在线"))
        assertEquals("暂时用不了：公司电脑不在线", BotRules.listSecondLine(off).text)
        assertEquals(BotLineTone.Warning, BotRules.listSecondLine(off).tone)
        // 岗位描述为空时退回模型名，不留空行
        assertEquals(BotRules.currentModelLabel(bot), BotRules.listSecondLine(bot.copy(roleDesc = "")).text)
    }

    @Test fun unavailableBannerCases() {
        val bot = Bot(id = "b1", name = "前端", chain = listOf(api()))
        assertNull(BotRules.unavailableBanner(bot))
        val off = bot.copy(availability = BotAvailability(state = "unavailable", using = null, reason = "key 失效"))
        assertEquals("暂时用不了：key 失效", BotRules.unavailableBanner(off))
        // fallback 不出条幅：还能用，只是不是首选
        val fb = bot.copy(availability = BotAvailability(state = "fallback", using = local(), reason = "公司电脑不在线"))
        assertNull(BotRules.unavailableBanner(fb))
    }

    @Test fun replyBylineCases() {
        val meta = buildJsonObject {
            put("engine", buildJsonObject {
                put("channel", "api")
                put("source", buildJsonObject { put("id", "deepseek"); put("label", "DeepSeek") })
                put("model", buildJsonObject { put("id", "deepseek-v4-pro"); put("label", "deepseek-v4-pro") })
                put("account", buildJsonObject { put("kind", "key"); put("label", "工作用") })
            })
        }
        assertEquals("由 DeepSeek · deepseek-v4-pro（工作用） 回复", BotRules.replyByline(meta))
        assertNull(BotRules.replyByline(null))
        assertNull(BotRules.replyByline(buildJsonObject { }))
    }

    @Test fun deviceScopeCases() {
        assertEquals(null, Bot(id = "b1").deviceScope)
    }
}
