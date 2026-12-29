package com.geek.quetail.app

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.geek.quetail.designsystem.Appearance
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.feature.mail.MailNotices
import com.geek.quetail.navigation.AppShell
import com.geek.quetail.navigation.DeepLinks
import com.geek.quetail.net.Initiator
import com.geek.quetail.net.OidcRules
import com.geek.quetail.net.Prefs
import kotlinx.coroutines.launch

/**
 * 唯一的 Activity。继承 AppCompatActivity 是为了 App 内切语言（AppCompatDelegate.setApplicationLocales
 * 在 Android 12 及以下要靠 AppCompat 落地）。
 */
class MainActivity : AppCompatActivity() {
    /** 同意前收到的 OIDC 回跳只攥在本进程里；同意后补消费一次。进程被杀则让用户重新登录，不把授权码落盘。 */
    private var pendingOidcCallback: String? = null

    override fun onDestroy() {
        if (NotificationPermission.launcher != null && isFinishing) NotificationPermission.launcher = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 通知权限请求器必须在 STARTED 之前注册（只登记，不申请）。**冷启动不问**：新装用户还没理解产品就弹系统框太打扰
        // （sam 2026-11-16）。真正申请只在用到通知的入口：保存提醒后、开启执勤成功后、点「去开启」。
        NotificationPermission.launcher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
            NotificationPermission.onResult(it)
        }
        enableEdgeToEdge()
        // 三键导航时系统会在导航栏上加一层半透明遮罩：关掉，让底栏的 card 底一直铺进导航区（设计侧 199 答复第 1 条）
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // 旋转、切语言、从最近任务恢复都不重放首次点击。新通知即使同页也会走 onNewIntent。
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        setContent {
            val prefs by AppGraph.prefs.snapshot.collectAsState()
            // ⚠️ 同意判断必须消费**已订阅的** `prefs`（#57）：直读 `AppGraph.prefs.privacyConsented`
            // 读的是 `StateFlow.value`，不是 Compose 的订阅 —— 而这个 content lambda 不捕获任何
            // 会变的局部量时，Compose 把它当稳定无参单例：外观没变，`QuetailTheme` 整棵跳过重组，
            // 里头的条件永远不会重新求值，点「同意并继续」写完 DataStore 界面还卡在同意页。
            // `consented` 由快照算出并被 lambda 捕获，快照一翻转它就是新值，重组跳不过去。
            val consented = ConsentRules.consented(prefs[Prefs.K.privacyConsentedAt])
            QuetailTheme(Appearance.of(prefs[Prefs.K.appearance])) {
                // #34：未同意先上全屏同意页，不挂壳 —— 壳里的一切初始化（页面、轮询）都不会起。
                // 同意键写 DataStore 后 prefs 快照流翻转，这里自动换到壳，不用自己维护状态。
                if (consented) {
                    AppShell()
                } else {
                    PrivacyConsentScreen(onAgree = { consumePendingOidc() })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        NotificationPermission.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** 同意落盘后的回调里补消费 OIDC 回跳；只取最新一条，旧的授权码本来也会过期。 */
    private fun consumePendingOidc() {
        val callback = pendingOidcCallback ?: return
        pendingOidcCallback = null
        AppGraph.scope.launch { AppGraph.auth.finishOidc(callback) }
    }

    /** `quetail://auth/callback`交给 OIDC；其余深链交给 [DeepLinks]（门未定时先攥着）。 */
    private fun handle(intent: Intent?) {
        val data = intent?.dataString ?: return
        val u = runCatching { java.net.URI(data) }.getOrNull()
        if (OidcRules.isCallback(u)) {
            // #58：OIDC 令牌端点不走 QuetailHttp，必须在这个入口先挡住；同意前只暂存，绝不调令牌端点。
            if (AppGraph.prefs.privacyConsented) AppGraph.scope.launch { AppGraph.auth.finishOidc(data) }
            else pendingOidcCallback = data
        } else {
            val payload = if (u?.host.equals("mail", true))
                runCatching { intent.getByteArrayExtra(MailNotices.EXTRA_TARGET) }.getOrNull() else null
            DeepLinks.receive(data, payload)
        }
    }

    /** 真实输入探针：作息统计的「人引起的请求」靠它（iOS PresenceInput.swift）。 */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) Initiator.markInput()
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) Initiator.markInput()
        return super.dispatchKeyEvent(event)
    }
}
