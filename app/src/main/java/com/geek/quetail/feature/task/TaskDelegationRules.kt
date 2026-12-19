// 秘书赋能 P2：任务详情里的委派 / 尝试行怎么写。纯 Kotlin，配 TaskDelegationRulesTest。
package com.geek.quetail.feature.task

import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.feature.engine.EngineRules
import com.geek.quetail.model.TaskDelegation
import com.geek.quetail.model.TaskDelegationAttempt

object TaskDelegationRules {
    /** 岗位中文名；认不出的岗位原样显示，不把它吞掉。 */
    fun roleLabel(role: String): String = EngineRules.roleTitle(role)

    /** 委派行标题取当前（最后一次）尝试的引擎；还没有尝试就如实只写岗位。 */
    fun title(d: TaskDelegation): String {
        val e = d.attempts.lastOrNull()?.engine ?: return roleLabel(d.role)
        return "${roleLabel(d.role)} · ${EngineRules.label(e)}"
    }

    /** 尝试行只在重试过时展开；一次就过的委派不增加噪音。 */
    fun showsAttempts(d: TaskDelegation): Boolean = d.attempts.size > 1

    /** 用时只按起止毫秒差写粗粒度，不把没给的 usage 编成 0。 */
    fun durationText(a: TaskDelegationAttempt): String? {
        val start = a.startedAtMs ?: return null
        val end = a.endedAtMs ?: return null
        val seconds = ((end - start) / 1000).coerceAtLeast(0)
        if (seconds < 60) return uiStr(R.string.td_secs, seconds)
        val minutes = seconds / 60
        if (minutes < 60) return uiStr(R.string.td_mins, minutes)
        return uiStr(R.string.td_hrs, minutes / 60, minutes % 60)
    }

    /** 失败类别的人话；认不出的用服务端原值兜底。 */
    fun failureLabel(kind: String): String = when (kind) {
        "subscription_limit" -> uiStr(R.string.td_quota)
        "auth" -> uiStr(R.string.td_not_logged_in)
        "offline" -> uiStr(R.string.td_offline)
        "timeout" -> uiStr(R.string.td_timeout)
        "violation" -> uiStr(R.string.td_readonly)
        "unsupported" -> uiStr(R.string.td_unsupported)
        "crashed" -> uiStr(R.string.td_interrupted)
        "" -> ""
        else -> kind
    }


    /** 用量是各程序自报的零散键值；只把简单数字 / 文本摆出来，对象与缺省不写。 */
    fun usageText(usage: kotlinx.serialization.json.JsonObject?): String? {
        val obj = usage ?: return null
        val parts = obj.entries.mapNotNull { (k, v) ->
            val p = v as? kotlinx.serialization.json.JsonPrimitive ?: return@mapNotNull null
            val text = p.content.takeIf { it.isNotEmpty() && it != "0" } ?: return@mapNotNull null
            "$k $text"
        }.take(2)
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** 验收委派行下的提示；只在服务端明确标了同一家时出现。 */
    fun sameRunnerHint(d: TaskDelegation): String? = if (d.sameRunner) uiStr(R.string.td_same_provider) else null
}
