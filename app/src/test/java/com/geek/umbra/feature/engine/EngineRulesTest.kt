package com.geek.umbra.feature.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 秘书赋能 P1 纯判据用例。输入输出照抄 iOS Tools/swifttests/EngineRulesTests.swift；改判据先改这里。 */
class EngineRulesTest {
    @Test fun labelCases() {
        assertEquals("DeepSeek · deepseek-v4-pro（工作用）", EngineRules.label("DeepSeek", "deepseek-v4-pro", "工作用"))
        assertEquals("长尾雀 · 模型甲", EngineRules.label("长尾雀", "模型甲"))
        assertEquals("Cursor · Grok 4.7", EngineRules.label("Cursor", "Grok 4.7", " "))
    }

    @Test fun narrowCases() {
        assertEquals("DeepSeek · deepseek-v4-pro", EngineRules.narrowLabel("DeepSeek", "deepseek-v4-pro", "工作用", 26))
        assertEquals("DeepSeek · de…o", EngineRules.narrowLabel("DeepSeek", "deepseek-v4-pro", null, 15))
        assertEquals("很长的来源名 …", EngineRules.narrowLabel("很长的来源名", "abcdef", null, 8))
        assertEquals("ab…ef", EngineRules.middleTruncated("abcdef", 5))
        assertEquals("…", EngineRules.middleTruncated("abcdef", 1))
    }

    @Test fun copyCases() {
        assertEquals("甲额度用完，已按你排的顺序换到乙", EngineRules.switchCopy("quota", "甲", "乙", english = false))
        assertEquals("甲暂时连不上，已按你排的顺序换到乙", EngineRules.switchCopy("server", "甲", "乙", english = false))
        assertEquals("The key for 甲 stopped working. Switched to 乙, as you ordered.", EngineRules.switchCopy("auth", "甲", "乙", english = true))
        assertEquals("甲额度用完，已按你排的顺序换到乙", EngineRules.switchCopy("window", "甲", "乙", english = false))
        assertEquals("暂时连不上", EngineRules.reasonLabel("rate_limited"))
        assertEquals("回到指定", EngineRules.reasonLabel("returned"))
    }

    @Test fun admissionCopyCases() {
        val passedAt = java.util.Calendar.getInstance().apply { set(2025, 11, 6, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        assertEquals("✓ 已通过（12 月 6 日）", EngineRules.admissionCopy("passed", passedAt))
        assertEquals("◷ 未验证", EngineRules.admissionCopy("unverified", null))
        assertEquals("✕ 未通过", EngineRules.admissionCopy("failed", passedAt))
    }

    @Test fun summaryAndMetaCases() {
        val from = EngineSummary(
            key = "api:deepseek/deepseek-v4-pro@key:k_1", channel = "api",
            source = EngineSource(id = "deepseek", label = "DeepSeek"),
            model = EngineModel(id = "deepseek-v4-pro", label = "deepseek-v4-pro"),
            account = EngineAccount(kind = "key", id = "k_1", label = "工作用", last4 = "a1b2"),
            payer = "user_key", rate = null, dataTo = "DeepSeek", admission = EngineAdmission("passed", 1), available = true, unavailableReason = "",
        )
        val to = from.copy(source = EngineSource("zhipu", "智谱"), model = EngineModel("glm-x", "glm-x"), account = EngineAccount(kind = "platform"))
        assertEquals("DeepSeek · deepseek-v4-pro（工作用）", EngineRules.label(from))
        val meta = EngineRules.switchMeta(engineSwitchJson(id = "sw_1", kind = "auth", from = from, to = to))
        assertEquals("sw_1", meta?.id)
        assertEquals("auth", meta?.reasonKind)
        assertEquals("DeepSeek · deepseek-v4-pro（工作用）", meta?.fromLabel)
        assertEquals("智谱 · glm-x", meta?.toLabel)
        assertNull(EngineRules.switchMeta(null))
    }
}

/** 用与线上 meta 相同的嵌套 JsonObject 造一条 engine_switch，避免测试去依赖服务端文本格式以外的工具。 */
private fun engineSwitchJson(id: String, kind: String, from: EngineSummary, to: EngineSummary) = buildJsonObject {
    put("engine_switch", buildJsonObject {
        put("id", id); put("reason_kind", kind)
        put("from", summaryJson(from)); put("to", summaryJson(to))
    })
}

/** 引擎摘要的 meta 形状：测试只放界面要读的结构化字段。 */
private fun summaryJson(e: EngineSummary) = buildJsonObject {
    put("key", e.key); put("channel", e.channel)
    put("source", buildJsonObject { put("id", e.source.id); put("label", e.source.label) })
    put("model", buildJsonObject { put("id", e.model.id); put("label", e.model.label) })
    put("account", buildJsonObject {
        put("kind", e.account.kind); e.account.id?.let { put("id", it) }; e.account.label?.let { put("label", it) }; e.account.last4?.let { put("last4", it) }
    })
}
