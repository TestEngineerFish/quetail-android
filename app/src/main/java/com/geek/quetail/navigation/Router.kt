package com.geek.quetail.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 确认弹窗。破坏性动作一律走它（左滑删除也不例外）；`destructive` 时确认钮画红。 */
data class QuetailAlert(
    val title: String,
    val message: String? = null,
    val confirmLabel: String? = null,
    val cancelLabel: String? = null,
    val destructive: Boolean = false,
    val onCancel: (() -> Unit)? = null,
    val onConfirm: () -> Unit,
)

/** 底部弹层：内容自己画，Router 只管叠放顺序。
 *  quetail-android#45：`isDirty` 报「表单里有没存的内容」—— 报了之后，返回 / 下滑 / 点遮罩
 *  都不再直接关，先弹「放弃正在写的内容？」确认（iOS `.interactiveDismissDisabled` 同一条）。
 *  输入型表单必须传；纯展示 / 选择型弹层默认 false（直接关，不多问一句）。 */
class QuetailSheet(val key: String, val isDirty: () -> Boolean = { false }, val content: @Composable (dismiss: () -> Unit) -> Unit)

data class QuetailToast(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null, val id: Long = System.nanoTime())

/**
 * 导航唯一状态源 —— 对应 iOS Navigation/Router.swift。
 *
 * 每个 Tab 一条栈（不含根页，与 iOS `paths` 同义），切 Tab 不丢各自的位置。
 * 放在进程级的 AppGraph 里，旋转屏幕 / 切深色不会丢栈；进程被杀才重置（与 iOS 冷启动一致）。
 */
class Router {
    var tab by mutableStateOf(Tab.Chat)
    val stacks: Map<Tab, SnapshotStateList<Route>> = Tab.entries.associateWith { mutableStateListOf() }
    val sheets = mutableStateListOf<QuetailSheet>()
    var alert by mutableStateOf<QuetailAlert?>(null)
    var toast by mutableStateOf<QuetailToast?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var toastJob: Job? = null

    fun stack(t: Tab = tab): SnapshotStateList<Route> = stacks.getValue(t)

    /** 在详情页内直接编辑时路由不会变化。只登记页面身份，不让输入内容流入路由或 SavedState。 */
    internal val inlineEditors = mutableMapOf<Route, () -> Unit>()

    /** 表单关闭或页面离开即解除保护，普通详情切换无需询问。 */
    @Composable
    internal fun ProtectInlineEdit(route: Route, discard: () -> Unit = {}) {
        val discardNow by androidx.compose.runtime.rememberUpdatedState(discard)
        DisposableEffect(route) {
            inlineEditors[route] = { discardNow() }
            onDispose { inlineEditors.remove(route) }
        }
    }

    /** 当前 Tab 栈顶（没有推入页时是根页）。 */
    val top: Route get() = stack().lastOrNull() ?: tab.root

    fun go(route: Route) {
        stack().add(route)
    }

    fun back() {
        val s = stack()
        if (s.isNotEmpty()) s.removeAt(s.lastIndex)
    }

    /** 异步回包后才退页：只在栈顶仍是这一页时退 —— 用户等不及先返回了，就不能再替他多退一层。 */
    fun back(ifShowing: Route) {
        if (stack().lastOrNull() == ifShowing) back()
    }

    /** 点底栏：点别的 Tab 是切换；再点当前 Tab 清栈回根（iOS 同）。 */
    fun selectTab(t: Tab) {
        if (t == tab) stack(t).clear() else tab = t
    }

    fun root(t: Tab) {
        stack(t).clear(); tab = t
    }

    /** 跨 Tab 跳转，见 [JumpRules]。仅在实际进入后消费通知，取消放弃编辑时不预选邮件。 */
    fun jump(route: Route, onArrival: () -> Unit = {}) = jumpIfCurrent(route, false, { true }, onArrival)

    /** 通知会跨越冷启动及用户的确认弹窗，落栈前要重验请求和账号。 */
    internal fun jumpIfCurrent(
        route: Route, protectDraft: Boolean, current: () -> Boolean, onArrival: () -> Unit,
    ) {
        if (!current()) return
        val t = route.tab
        val plan = JumpRules.plan(route, stack(t))
        var finished = false
        /** 连点确认或延迟到达的回调不能二次覆盖新草稿。 */
        fun arrive() {
            if (finished || !current()) return
            finished = true
            if (plan == JumpPlan.Reveal) tab = t else replaceStack(route)
            onArrival()
        }
        if (!protectDraft && plan != JumpPlan.AskFirst) return arrive()
        confirm(
            QuetailAlert(
                title = com.geek.quetail.app.uiStr(com.geek.quetail.R.string.nav_discard_title),
                message = com.geek.quetail.app.uiStr(com.geek.quetail.R.string.nav_discard_body),
                confirmLabel = com.geek.quetail.app.uiStr(com.geek.quetail.R.string.nav_discard_confirm),
                cancelLabel = com.geek.quetail.app.uiStr(com.geek.quetail.R.string.nav_discard_cancel),
                destructive = true,
                onCancel = { finished = true },
                onConfirm = ::arrive,
            ),
        )
    }

    private fun replaceStack(route: Route) {
        val t = route.tab
        val s = stack(t)
        s.clear()
        if (route != t.root) s.add(route)
        tab = t
    }

    /** 首次进入单机模式时保留已打开的本机邮件页，避免检查登录的回包把用户送回提醒。 */
    fun enterStandalone() {
        if (top != Route.Mail) tab = Tab.standaloneHome
    }

    /** 守卫「关」：清空所有栈与弹层，落到提醒（本地功能）。弹窗不清 —— 「登录已失效」那一句就在弹窗里。 */
    fun resetForSignedOut() {
        stacks.values.forEach { it.clear() }
        sheets.clear()
        tab = Tab.standaloneHome
    }

    /** 保险箱上锁：退掉各栈里保险箱子树的页。 */
    fun popVaultSubtree() {
        stacks.values.forEach { s ->
            val i = s.indexOfFirst { it.isVaultSubtree && it != Route.VaultHome }
            if (i >= 0) while (s.size > i) s.removeAt(s.lastIndex)
        }
    }

    fun present(sheet: QuetailSheet) { sheets.add(sheet) }
    fun popSheet() { if (sheets.isNotEmpty()) sheets.removeAt(sheets.lastIndex) }
    fun closeSheets() = sheets.clear()

    fun confirm(a: QuetailAlert) { alert = a }

    /** 吐司：不带动作 1.8 秒，带动作 3 秒（iOS 同）。 */
    fun showToast(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val t = QuetailToast(text, actionLabel, action)
        toast = t
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(if (action != null) 3000 else 1800)
            if (toast?.id == t.id) toast = null
        }
    }
}
