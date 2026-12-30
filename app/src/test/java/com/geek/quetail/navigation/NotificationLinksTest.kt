package com.geek.quetail.navigation

import com.geek.quetail.feature.chat.ChatStore
import com.geek.quetail.feature.mail.MailNotices
import com.geek.quetail.feature.mail.MailTap
import com.geek.quetail.feature.task.TaskStopRequest
import com.geek.quetail.feature.task.TasksStore
import com.geek.quetail.feature.widget.TaskNotifyIntents
import com.geek.quetail.feature.widget.TaskNotifyRules
import com.geek.quetail.net.AccountSwitchRules
import com.geek.quetail.net.SessionLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test

/** 直接驱动实际通知分发与导航栈，合成登录结果不连接 Android 设备或真实账号。 */
class NotificationLinksTest {
    companion object {
        // kotlinx-coroutines-test 进了 testImplementation 之后（quetail-android#59 的协程时序用例引入），
        // 它的 TestMainDispatcherFactory 接管 `Dispatchers.Main` 的解析：没 setMain 就访问当场抛。
        // 而 `Router()` 在**构造期**（属性初始化）就碰 Main —— @Before 跑在构造之后，来不及；
        // @BeforeClass 在任何实例创建之前，是唯一赶得上的钩子。Unconfined 与本测试「同步执行」的语义一致。
        @OptIn(ExperimentalCoroutinesApi::class)
        @JvmStatic @org.junit.BeforeClass fun setMainDispatcher() = Dispatchers.setMain(Dispatchers.Unconfined)
    }

    /** 测试中同步执行，方便模拟登录回包与点击的先后顺序。 */
    private val router = Router()
    /** 模拟进程刚创建时登录结果未定。 */
    private val gate = MutableStateFlow(SessionLock.Undecided)
    /** 与应用相同的分发器，不启动全局 AppGraph。 */
    private val links = LinkDispatcher(CoroutineScope(Dispatchers.Unconfined), router, gate)

    /** 点击提醒、邮件都不必等登录。晚到的联网结果不应把最后一次点击顶掉。 */
    @Test fun newestLocalTapWinsDuringColdStart() {
        links.receive(Route.TaskDetail("old"))
        links.receive(Route.RemDetail("current"))
        assertEquals(Route.RemDetail("current"), router.top)
        router.enterStandalone()
        assertEquals(Route.RemDetail("current"), router.top)
        links.receive(Route.Mail)
        router.enterStandalone()
        gate.value = SessionLock.Open
        assertEquals(Route.Mail, router.top)
        assertEquals(listOf(Route.Mail), router.stack().toList())
    }

    /** 同一个目标每次点击也需要交付。离开邮件页时不能继续消费前一个编辑器挂起的请求。 */
    @Test fun repeatedWarmTapsAreIndependent() {
        gate.value = SessionLock.Open
        val old = MailTap("quetail://mail/one", null)
        val latest = MailTap("quetail://mail/one", null)
        links.receive(Route.Mail) { MailNotices.requested.value = old }
        links.receive(Route.Mail) { MailNotices.requested.value = latest }
        assertFalse(MailNotices.requested.compareAndSet(old, null))
        assertSame(latest, MailNotices.requested.value)
        assertEquals(1, router.stack().size)
        links.receive(Route.TaskDetail("next"))
        assertNull(MailNotices.requested.value)
        assertEquals(Route.TaskDetail("next"), router.top)
    }

    /** 确认放弃之前不挂停止标记。取消、换号、后点另一条通知均使原回调失效。 */
    @Test fun deferredActionNeedsArrivalAndSameSession() {
        gate.value = SessionLock.Open
        val editor = Route.MoneyAdd(null)
        router.jump(editor)
        var account = "a"
        val job = Route.TaskDetail("job")
        fun stop() = links.receive(job, allowed = { account == "a" }) { TaskStopRequest.request("job") }
        stop()
        assertEquals(editor, router.top)
        assertNull(TaskStopRequest.pending.value)
        val previous = requireNotNull(router.alert)
        links.receive(Route.RemDetail("new"))
        previous.onConfirm()
        assertEquals(editor, router.top)
        assertNull(TaskStopRequest.pending.value)
        requireNotNull(router.alert).onCancel?.invoke()
        router.alert = null
        stop()
        account = "b"
        requireNotNull(router.alert).onConfirm()
        assertEquals(editor, router.top)
        assertNull(TaskStopRequest.pending.value)
        account = "a"
        stop()
        requireNotNull(router.alert).onConfirm()
        assertEquals(job, router.top)
        assertTrue(TaskStopRequest.consume("job"))
        assertFalse(TaskStopRequest.consume("job"))
    }

    /** 提醒详情的就地编辑不会改变路由。再点本条保留编辑，换另一条须先问。 */
    @Test fun inlineEditIsProtectedAndCancellationIsFinal() {
        val current = Route.RemDetail("a")
        router.jump(current)
        router.inlineEditors[current] = {}
        links.receive(current)
        assertNull(router.alert)
        links.receive(Route.RemDetail("b"))
        val dialog = requireNotNull(router.alert)
        router.alert = null
        dialog.onCancel?.invoke()
        dialog.onConfirm()
        assertEquals(current, router.top)
        links.receive(Route.Mail)
        requireNotNull(router.alert).onConfirm()
        assertEquals(Route.Mail, router.top)
    }

    /** 用户停留在同一会话时，任务重新发起也不能覆盖未发送的内容。 */
    @Test fun relaunchRequiresConsentEvenOnSamePage() {
        gate.value = SessionLock.Open
        val chat = Route.ChatThread("assistant")
        router.jump(chat)
        var draft = "原草稿"
        var hasImage = true
        router.inlineEditors[chat] = { hasImage = false }
        links.receive(chat, replacingDraft = { draft.isNotBlank() }) { draft = "新任务" }
        assertEquals("原草稿", draft)
        assertTrue(hasImage)
        requireNotNull(router.alert).onConfirm()
        assertEquals("新任务", draft)
        assertFalse(hasImage)
    }

    /** 未登录丢弃联网点击，后续换号登录不补跳。 */
    @Test fun taskRequiresOpenGateAndSameOwner() {
        val job = Route.TaskDetail("job")
        links.receive(job)
        assertNotEquals(job, router.top)
        gate.value = SessionLock.Locked
        gate.value = SessionLock.Open
        assertNotEquals(job, router.top)
        val owner = AccountSwitchRules.identity("1", "https://example.test")
        assertFalse(TaskNotifyRules.belongsTo(null, null))
        assertFalse(TaskNotifyRules.belongsTo(owner, AccountSwitchRules.identity("2", "https://example.test")))
        assertFalse(TaskNotifyRules.belongsTo(owner, AccountSwitchRules.identity("1", "https://other.test")))
        assertTrue(TaskNotifyRules.belongsTo(owner, owner))
        links.receive(job, allowed = { false })
        assertNotEquals(job, router.top)
        links.receive(job)
        assertEquals(job, router.top)
    }

    /** 「重新发起」和「停止」的结果都只能留在原账号内。 */
    @Test fun signOutClearsTaskAndPrefill() {
        ChatStore.setDraft("未发送的任务原文")
        ChatStore.composerFocusPending.value = true
        ChatStore.ideaBanner.value = "旧账号"
        TaskStopRequest.request("old")
        TasksStore.openTaskDetail("old")
        ChatStore.onLock()
        TasksStore.sessionLocked()
        assertNull(TaskStopRequest.pending.value)
        assertTrue(ChatStore.draft.value.isEmpty())
        assertNull(ChatStore.ideaBanner.value)
        assertFalse(ChatStore.composerFocusPending.value)
    }

    /** 常驻和结果本体进详情，删除后回列表，需确认进秘书会话。 */
    @Test fun taskActionDestinations() {
        fun target(action: String, text: String? = null) = TaskNotifyRules.destination(action, "id", text)
        assertEquals(Route.TaskDetail("id"), target(TaskNotifyIntents.DETAIL))
        assertEquals(Route.TaskDetail("id"), target(TaskNotifyIntents.STOP))
        assertEquals(Route.ChatThread("assistant"), target(TaskNotifyIntents.CONFIRM))
        assertEquals(Route.ChatThread("assistant"), target(TaskNotifyIntents.RELAUNCH, "目标"))
        assertEquals(Route.TaskDetail("id"), target(TaskNotifyIntents.RELAUNCH))
        assertEquals(Route.TaskList, TaskNotifyRules.destination(TaskNotifyIntents.LIST, "", null))
        assertEquals(Route.MeCaps, target(TaskNotifyIntents.CAPS))
        assertNull(TaskNotifyRules.destination(TaskNotifyIntents.STOP, "", null))
        assertNull(target(TaskNotifyIntents.RETRY))
        assertNull(target("unknown"))
    }
}
