// 秘书赋能 P2 委派时间线纯判据用例。
package com.geek.quetail.feature.task

import com.geek.quetail.feature.engine.EngineAccount
import com.geek.quetail.feature.engine.EngineModel
import com.geek.quetail.feature.engine.EngineSource
import com.geek.quetail.feature.engine.EngineSummary
import com.geek.quetail.model.TaskDelegation
import com.geek.quetail.model.TaskDelegationAttempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDelegationRulesTest {
    private fun engine(source: String = "Cursor", model: String = "Grok 4.7") = EngineSummary(
        channel = "local_agent", source = EngineSource(source.lowercase(), source), model = EngineModel(model, model),
        account = EngineAccount(kind = "device", id = "d1", label = "这台 Mac"),
    )

    @Test fun labelsAndLines() {
        assertEquals("编码", TaskDelegationRules.roleLabel("coding"))
        assertEquals("验收", TaskDelegationRules.roleLabel("review"))
        val a1 = TaskDelegationAttempt(no = 1, engine = engine(), status = "failed", failureKind = "subscription_limit", startedAtMs = 1_000, endedAtMs = 61_000)
        val a2 = TaskDelegationAttempt(no = 2, engine = engine("Codex", "GPT-5"), status = "done", startedAtMs = 62_000, endedAtMs = 122_000)
        val d = TaskDelegation(id = "dl_1", stepId = "s_2", role = "coding", status = "done", attempts = listOf(a1, a2))
        assertEquals("编码 · Codex · GPT-5（这台 Mac）", TaskDelegationRules.title(d))
        assertTrue(TaskDelegationRules.showsAttempts(d))
        assertEquals("1 分钟", TaskDelegationRules.durationText(a1))
        assertEquals("额度用完", TaskDelegationRules.failureLabel("subscription_limit"))
    }

    @Test fun singleAttemptDoesNotExpand() {
        val a = TaskDelegationAttempt(no = 1, engine = engine(), status = "done", startedAtMs = 0, endedAtMs = 10_000)
        val d = TaskDelegation(role = "review", status = "done", attempts = listOf(a), sameRunner = true)
        assertFalse(TaskDelegationRules.showsAttempts(d))
        assertEquals("实施和验收是同一家", TaskDelegationRules.sameRunnerHint(d))
    }
}
