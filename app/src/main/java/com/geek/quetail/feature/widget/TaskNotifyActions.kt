// 任务通知上那几颗动作钮的落点（设计侧第 199 封答复第 9 条）。
//
// 本体和动作都交给未导出的 Activity，外部深链不能伪造内部操作。它只登记本次路由并拉起主界面，
// 真正执行前要等登录守卫确认账号和用户同意退出编辑。
// Android 12+ 禁止「广播接收器 / 服务当通知跳板再起 Activity」，所以要进 App 的动作一律走 Activity，不走广播。
//
// 「重试任务」不进 App：走广播接收器在后台直接 POST /tasks/{id}/retry。
// ⛔ 答复说「失败就打开详情」—— 后台广播里起 Activity 正是 Android 12+ 禁掉的通知跳板，做不到；
// 改成把那条失败通知原地换成重试没成的那句话（TaskRetryOutcome.message），点通知本体照样进详情。
package com.geek.quetail.feature.widget

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.MainActivity
import com.geek.quetail.feature.chat.ChatStore
import com.geek.quetail.feature.task.TaskRetryOutcome
import com.geek.quetail.feature.task.TaskStopRequest
import com.geek.quetail.feature.task.TasksStore
import com.geek.quetail.navigation.DeepLinks
import com.geek.quetail.net.AccountSwitchRules
import com.geek.quetail.net.SessionLock
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 动作名与 extra 键。 */
internal object TaskNotifyIntents {
    const val EXTRA_ACTION = "quetail.task.notify.action"
    const val EXTRA_TASK = "quetail.task.notify.task"
    const val EXTRA_TEXT = "quetail.task.notify.text"

    /** 账号作用域只放在显式、不可变的 Intent 内，不写进公开深链。 */
    const val EXTRA_OWNER = "quetail.task.notify.owner"
    /** 点常驻通知或结果通知。 */
    const val DETAIL = "detail"
    /** 任务已删除时只开列表。 */
    const val LIST = "list"
    const val STOP = "stop"
    const val CONFIRM = "confirm"
    const val RELAUNCH = "relaunch"
    const val CAPS = "caps"
    const val RETRY = "com.geek.quetail.task.RETRY"

    /** 自建无账号服务单独区分。有令牌但无法确认用户时不借用无账号身份。 */
    fun owner(): String? {
        val id = AppGraph.auth.user?.id?.toString()
            ?: if (!AppGraph.auth.hasToken) AccountSwitchRules.LEGACY_SHARED_USER else return null
        return AccountSwitchRules.identity(id, AppGraph.http.server)
    }

    /** 唯一 data 参与 PendingIntent 比较，避免相同 hash 或不同账号的动作相互覆盖。 */
    private fun target(ctx: Context, type: Class<*>, taskId: String) =
        Intent(ctx, type).setData(android.net.Uri.parse("quetail-internal://task/${UUID.randomUUID()}"))
            .putExtra(EXTRA_OWNER, owner()).putExtra(EXTRA_TASK, taskId)

    /** 进入应用的本体和按钮都直接启动 Activity。 */
    fun activity(ctx: Context, action: String, taskId: String, text: String? = null): PendingIntent =
        PendingIntent.getActivity(
            ctx, 0, target(ctx, TaskNotifyActivity::class.java, taskId)
                .putExtra(EXTRA_ACTION, action).putExtra(EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY),
            PendingIntent.FLAG_IMMUTABLE,
        )

    /** 「重试任务」仍在后台发，也要绑定签发账号。 */
    fun retry(ctx: Context, taskId: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 0, target(ctx, TaskNotifyReceiver::class.java, taskId).setAction(RETRY),
            PendingIntent.FLAG_IMMUTABLE,
        )
}

/**
 * 不显示界面的跳板（manifest 里 Theme.NoDisplay、不进最近任务）。在 onCreate 里做完就 finish ——
 * NoDisplay 主题要求在 onResume 之前 finish。
 * 未登录时联网的那几条（停止 / 去确认 / 重新发起 / 去看能力）只把 App 打开、不跳：同 DeepLinks 的「门关时要登录的页丢弃」。
 */
class TaskNotifyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.getStringExtra(TaskNotifyIntents.EXTRA_TASK).orEmpty()
        val owner = intent?.getStringExtra(TaskNotifyIntents.EXTRA_OWNER)
        val action = intent?.getStringExtra(TaskNotifyIntents.EXTRA_ACTION)
        val text = intent?.getStringExtra(TaskNotifyIntents.EXTRA_TEXT)
        val route = TaskNotifyRules.destination(action, id, text)
        val generation = AppGraph.guard.generation
        if (route != null) {
            DeepLinks.dispatcher.receive(route,
                allowed = {
                    generation == AppGraph.guard.generation && !AppGraph.guard.locked.value &&
                        TaskNotifyRules.belongsTo(owner, TaskNotifyIntents.owner())
                },
                replacingDraft = {
                    when {
                        action == TaskNotifyIntents.RELAUNCH && !text.isNullOrBlank() ->
                            ChatStore.draft.value.isNotEmpty() || ChatStore.quote.value != null ||
                                ChatStore.chipAction.value != null || route in AppGraph.router.inlineEditors
                        // 切到秘书会话会清除其他会话的引用。
                        action == TaskNotifyIntents.CONFIRM ->
                            ChatStore.activeConv.value != ChatStore.MAIN_CONV && ChatStore.quote.value != null
                        else -> false
                    }
                },
            ) {
                // 在确认离开编辑页后才允许挂停止标志、替换输入框。确认任务只打开秘书会话。
                if (action == TaskNotifyIntents.STOP) TaskStopRequest.request(id)
                if (action == TaskNotifyIntents.RELAUNCH && !text.isNullOrBlank()) ChatStore.prefillRelaunch(text)
            }
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        )
        finish()
    }
}

/** 「重试任务」的后台接收器。成了：撤掉失败那条（任务回到执行中，常驻那条会接着出来）；没成：失败那条换成没成的那句话。 */
class TaskNotifyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TaskNotifyIntents.RETRY) return
        val id = intent.getStringExtra(TaskNotifyIntents.EXTRA_TASK)?.takeIf { it.isNotEmpty() } ?: return
        val owner = intent.getStringExtra(TaskNotifyIntents.EXTRA_OWNER) ?: return
        val generation = AppGraph.guard.generation
        val pending = goAsync()
        AppGraph.scope.launch {
            try {
                // 广播的可用时间有限，未能确认本轮登录时保留原通知，不能冒用另一账号重试。
                val lock = withTimeoutOrNull(5000) { AppGraph.guard.lock.first { it != SessionLock.Undecided } }
                if (lock != SessionLock.Open || generation != AppGraph.guard.generation ||
                    !TaskNotifyRules.belongsTo(owner, TaskNotifyIntents.owner())) return@launch
                val o = TasksStore.runRetry(id)
                if (generation != AppGraph.guard.generation || AppGraph.guard.locked.value ||
                    !TaskNotifyRules.belongsTo(owner, TaskNotifyIntents.owner())) return@launch
                if (o == TaskRetryOutcome.Ok) TaskProgressNotifier.clearResult(context, id)
                else TaskProgressNotifier.retryFailed(context, id, o.message ?: "", missing = o == TaskRetryOutcome.Missing)
                // 收尾（重拉列表、成功后 2 秒再拉）照详情页那颗钮的做法；重拉会经 WidgetBridge 驱动常驻通知。
                if (o == TaskRetryOutcome.Missing) TasksStore.markGone(id) else if (o.refreshes) TasksStore.loadTasks()
            } finally {
                pending.finish()
            }
        }
    }
}
