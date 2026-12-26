// 任务「重试」的判据 + 字面：出不出钮、出哪颗、失败怎么分档、每一档写什么（iOS: Features/Task/TaskRetryRules.swift）。
// 任务详情底部动作条、聊天任务卡、任务列表「已不在」那一行、任务通知四处共用这一份。
// 聊天包从前另抄过一份（ChatTaskKit），字面与判据逐条一致，已合并到这里（开发文档第五节技术债）。
//
// 出处：设计侧批次 222 §二。条件和字面都同 PC 221（quetail-pc/src/features/tasks/taskRetry.ts、zh-CN.json 的 tasks.retry*）。
// **钮名也住在这里**：发请求的路径（retryPath）和钮名放在同一个文件，视图一律引用 TaskRetryCopy，不手写这四个字。
// 纯 Kotlin，配 JUnit 用例（TaskRetryRulesTest.kt，照抄 iOS Tools/swifttests/TaskRetryRulesTests.swift）。
package com.geek.quetail.feature.task

import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.net.TaskFailAction
import com.geek.quetail.net.QuetailUrl

/** 重试相关的全部字面。除了两句灰色提示，其余逐字同 PC（带参数的两句保留 PC i18n 的 `{{…}}` 占位原样）。 */
object TaskRetryCopy {
    val retry: String get() = uiStr(R.string.try_retry)
    val retrying: String get() = uiStr(R.string.try_retrying)
    val relaunch: String get() = uiStr(R.string.try_relaunch)
    val goneDismiss: String get() = uiStr(R.string.try_ok)

    val missing: String get() = uiStr(R.string.try_gone)
    val wrongStatus: String get() = uiStr(R.string.try_wrong_status)
    val nothingToRetry: String get() = uiStr(R.string.try_all_done)
    val operate: String get() = uiStr(R.string.try_computer_restart)
    val notRetryableTemplate: String get() = uiStr(R.string.try_cannot)
    val offline: String get() = uiStr(R.string.try_offline)
    val serverErrorTemplate: String get() = uiStr(R.string.try_server_err)

    /** 钮下的灰色提示。iOS 独有（Android 沿用），不参与两端比对。已取消的任务没有「失败的那一步」，所以分两句。 */
    val hintFailed: String get() = uiStr(R.string.try_from_fail)
    val hintCancelled: String get() = uiStr(R.string.try_from_stop)
}

/** 一次 `POST /tasks/{id}/retry`（或 /resume）的回应，只留分档要用的几样。status 0 = 根本没拿到响应。 */
data class TaskRetryResponse(val status: Int, val code: String?, val state: String?, val detail: String)

/** 重试分档结果。每一档的字面、留不留钮、要不要重拉都由它说，视图只管摆。 */
sealed interface TaskRetryOutcome {
    data object Ok : TaskRetryOutcome
    /** 任务已不在（404，或引擎侧 state: missing）。 */
    data object Missing : TaskRetryOutcome
    data object WrongStatus : TaskRetryOutcome
    data object NothingToRetry : TaskRetryOutcome
    /** 服务端说这是电脑操作任务（端上没挡住的那种）：换「重新发起」。 */
    data object Operate : TaskRetryOutcome
    data class NotRetryable(val detail: String) : TaskRetryOutcome
    data object Offline : TaskRetryOutcome
    data class ServerError(val code: Int) : TaskRetryOutcome
    /** 服务端以后新加、端上还不认识的 state，以及其它说不清的失败：**摆服务端原话**。 */
    data class Unknown(val detail: String) : TaskRetryOutcome

    /** 写在钮下那一行的话；Ok 没有（成功不提示，222 §二：不弹吐司）。 */
    val message: String?
        get() = when (this) {
            Ok -> null
            Missing -> TaskRetryCopy.missing
            WrongStatus -> TaskRetryCopy.wrongStatus
            NothingToRetry -> TaskRetryCopy.nothingToRetry
            Operate -> TaskRetryCopy.operate
            is NotRetryable -> TaskRetryCopy.notRetryableTemplate.replace("{{detail}}", detail)
            Offline -> TaskRetryCopy.offline
            is ServerError -> TaskRetryCopy.serverErrorTemplate.replace("{{code}}", code.toString())
            is Unknown -> detail
        }

    /** 这一档之后还给不给「重试任务」（同 PC retryable）：说死的几档收掉，过时 / 断网 / 5xx / 未知留着。 */
    val keepsRetry: Boolean
        get() = when (this) {
            Ok, WrongStatus, Offline, is ServerError, is Unknown -> true
            Missing, NothingToRetry, Operate, is NotRetryable -> false
        }

    /** 顺手重拉一次：成功了要看到运行中；状态过时说明本端看到的已经旧了。 */
    val refreshes: Boolean get() = this == Ok || this == WrongStatus
}

/** 一颗重试类的钮：从中间接着跑，或（电脑操作任务）把原目标重新发一次。 */
enum class TaskRetryButton { Retry, Relaunch }

/** 聊天任务卡收尾那颗钮（222 §二 2e）。 */
sealed interface TaskCardAction {
    data object Retry : TaskCardAction
    data object Relaunch : TaskCardAction
    data class Topup(val url: String) : TaskCardAction
    data object ViewResult : TaskCardAction
}

object TaskRetryRules {
    /** 发重试的路径。id 按**一个路径段**编码：带 `/` 的 id 不许多切出一段路径（台账 deeplink-task-id-unescaped）。 */
    fun retryPath(id: String): String = "/tasks/${QuetailUrl.segment(id)}/retry"

    /** 是不是电脑操作任务：**只看 executor == "operate"**，null / 不认识的值一律按普通任务。 */
    fun isOperate(executor: String?): Boolean = executor == "operate"

    /** 把一次回应分档。**只按 state 分，不读 detail 那句中文**（同 PC retryOutcome）。 */
    fun outcome(r: TaskRetryResponse): TaskRetryOutcome {
        if (r.status in 200..299) return TaskRetryOutcome.Ok
        if (r.status == 404 || r.state == "missing") return TaskRetryOutcome.Missing
        if (r.status == 409 && r.code == "state_conflict") {
            return when (r.state) {
                "wrong_status" -> TaskRetryOutcome.WrongStatus
                "nothing_to_retry" -> TaskRetryOutcome.NothingToRetry
                "operate" -> TaskRetryOutcome.Operate
                "not_retryable" -> TaskRetryOutcome.NotRetryable(r.detail)
                else -> TaskRetryOutcome.Unknown(r.detail)
            }
        }
        if (r.status == 0) return TaskRetryOutcome.Offline
        if (r.status >= 500) return TaskRetryOutcome.ServerError(r.status)
        return TaskRetryOutcome.Unknown(r.detail)
    }

    /**
     * 详情底部动作条出不出重试类的钮、出哪颗：失败 / 已取消才出；原因类别要 AsBefore；上一次重试已被说死不出；
     * 电脑操作任务换「重新发起」。
     */
    fun button(status: String, fail: TaskFailAction, blocked: Boolean, operate: Boolean, fixable: Boolean = false): TaskRetryButton? {
        if (status != "failed" && status != "cancelled") return null
        if (blocked) return null
        // 补救完能接着跑的三类（PC `retryAfterFix`，批次 278）：额度用完（就地用了重置卡）、没会员、欠费 —— 补救之后原样再跑一次就行，
        // 不给这颗钮的话「用重置卡」成功吐司里那句「点『重试任务』接着跑」就指向一颗不存在的钮。
        if (fail != TaskFailAction.AsBefore && !(fixable && status == "failed")) return null
        return if (operate) TaskRetryButton.Relaunch else TaskRetryButton.Retry
    }

    /** 补救完能接着跑的类别（PC `retryAfterFix`）：额度用完 / 没会员 / 欠费。 */
    fun retryAfterFix(reasonKind: String?): Boolean = reasonKind in setOf("quota_exhausted", "need_membership", "insufficient_balance")

    /**
     * 聊天任务卡上要不要在原来那颗钮之外**再给一颗「重试任务」**（PC 聊天任务卡 `retryHere`，批次 278）：
     * 补救类失败（额度用完 / 没会员 / 欠费）原来那颗是「去买」/「查看结果」，人补救完（就地用了重置卡）得有地方点重试。
     * 原来那颗已经是重试 / 重新发起、上一次重试被说死、任务已经不在了 —— 都不再加。
     */
    fun cardFixRetry(status: String, reasonKind: String?, blocked: Boolean, gone: Boolean, base: TaskCardAction?): Boolean =
        status == "failed" && retryAfterFix(reasonKind) && !blocked && !gone && base != TaskCardAction.Retry && base != TaskCardAction.Relaunch

    /** 钮下的灰色提示。电脑操作任务没有这行：那是从头再来，不是「接着跑」。 */
    fun hint(status: String, button: TaskRetryButton?): String? {
        if (button != TaskRetryButton.Retry) return null
        return if (status == "cancelled") TaskRetryCopy.hintCancelled else TaskRetryCopy.hintFailed
    }

    /** 聊天任务卡那颗钮。null = 不给钮（已不在、或上一次重试已被说死）。 */
    fun cardAction(status: String, fail: TaskFailAction, blocked: Boolean, operate: Boolean, gone: Boolean): TaskCardAction? {
        if (gone) return null
        if (status != "failed" && status != "cancelled") return TaskCardAction.ViewResult
        return when (fail) {
            is TaskFailAction.Topup -> TaskCardAction.Topup(fail.url)
            TaskFailAction.NoRetry -> TaskCardAction.ViewResult
            TaskFailAction.AsBefore -> when (button(status, fail, blocked, operate)) {
                TaskRetryButton.Retry -> TaskCardAction.Retry
                TaskRetryButton.Relaunch -> TaskCardAction.Relaunch
                null -> null
            }
        }
    }

    /** 「重新发起」填进输入框的那段：goal 优先、没有退回 name；空的就不跳（跳过去面对空输入框等于什么都没做）。 */
    fun relaunchText(goal: String, name: String?): String? {
        val g = goal.trim()
        if (g.isNotEmpty()) return g
        val n = (name ?: "").trim()
        return n.ifEmpty { null }
    }
}
