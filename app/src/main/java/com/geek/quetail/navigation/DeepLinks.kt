package com.geek.quetail.navigation

import androidx.compose.runtime.snapshotFlow
import com.geek.quetail.app.AppGraph
import com.geek.quetail.feature.mail.MailNotices
import com.geek.quetail.feature.mail.MailTap
import com.geek.quetail.feature.task.TaskStopRequest
import com.geek.quetail.net.DeepLinkAction
import com.geek.quetail.net.SessionGuardRules
import com.geek.quetail.net.SessionLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 所有入口在主线程交给同一处消费，前一次等登录、等确认或等写信结束时，新点击优先。 */
internal class LinkDispatcher(
    private val scope: CoroutineScope,
    private val router: Router,
    private val lock: StateFlow<SessionLock>,
) {
    /** 等待登录的协程不能在用户已经点开另一条通知后抢回页面。 */
    private var waiting: Job? = null
    /** 确认回调可能晚于下一次点击，即使目标相同也要区分。 */
    private var sequence = 0L
    /** 只撤销上一条跳转自己的确认，不撤销用户主动发起的操作。 */
    private var question: QuetailAlert? = null

    /** 本机邮件、提醒可在离线启动时立刻展示。联网入口等本轮登录结果，登出后不补跳。 */
    fun receive(
        route: Route, allowed: () -> Boolean = { true }, replacingDraft: () -> Boolean = { false },
        onArrival: () -> Unit = {},
    ) {
        val ticket = ++sequence
        waiting?.cancel()
        if (router.alert === question) router.alert = null
        question = null
        MailNotices.requested.value = null
        TaskStopRequest.clear()
        waiting = scope.launch {
            if (route != Route.Mail && route.area != RouteArea.Reminder) {
                val settled = lock.first { it != SessionLock.Undecided }
                if (SessionGuardRules.deepLink(settled, route.needsLogin) != DeepLinkAction.Go) return@launch
            }
            // 不让跳转遮住用户已有的弹窗或覆盖其回调，等用户先结束当前操作。
            if (router.alert != null || router.sheets.isNotEmpty()) {
                snapshotFlow { router.alert == null && router.sheets.isEmpty() }.first { it }
            }
            // 跨 Tab 会销毁当前 NavDisplay，当前编辑页与目标 Tab 栈内的编辑页都要保护。
            val replace = replacingDraft()
            val protect = replace || (router.top != route && router.top in router.inlineEditors) ||
                (router.tab != route.tab && router.stack().any { it.isEditor })
            val before = router.alert
            router.jumpIfCurrent(route, protect, {
                sequence == ticket && (!route.needsLogin || lock.value == SessionLock.Open) && allowed()
            }) {
                // 同一个聊天页不会重建，确认换稿后主动清掉上一条待发图片。
                if (replace) router.inlineEditors[route]?.invoke()
                onArrival()
            }
            if (router.alert !== before) question = router.alert
        }
    }
}

/** 公开深链只接受路由表中的页面。任务动作另由不对外导出的通知入口交付。 */
object DeepLinks {
    /** 依赖容器初始化之后才有登录守卫。 */
    internal val dispatcher by lazy { LinkDispatcher(AppGraph.scope, AppGraph.router, AppGraph.guard.lock) }

    /** 邮件只在用户同意离开当前页面后才交付，外部链接没有有效密文只能打开列表。 */
    fun receive(uri: String, mailPayload: ByteArray? = null) {
        val route = DeepLinkRules.route(uri) ?: return
        dispatcher.receive(route) {
            if (route == Route.Mail) MailNotices.requested.value = MailTap(uri, mailPayload)
        }
    }
}
