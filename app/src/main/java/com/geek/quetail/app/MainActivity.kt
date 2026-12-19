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
import com.geek.quetail.designsystem.UmbraTheme
import com.geek.quetail.feature.mail.MailNotices
import com.geek.quetail.navigation.AppShell
import com.geek.quetail.navigation.DeepLinkRules
import com.geek.quetail.navigation.DeepLinks
import com.geek.quetail.net.Initiator
import com.geek.quetail.net.Prefs
import kotlinx.coroutines.launch

/**
 * 唯一的 Activity。继承 AppCompatActivity 是为了 App 内切语言（AppCompatDelegate.setApplicationLocales
 * 在 Android 12 及以下要靠 AppCompat 落地）。
 */
class MainActivity : AppCompatActivity() {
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
            UmbraTheme(Appearance.of(prefs[Prefs.K.appearance])) {
                // #34：未同意先上全屏同意页，不挂壳 —— 壳里的一切初始化（页面、轮询）都不会起。
                // 同意键写 DataStore 后 prefs 快照流翻转，这里自动换到壳，不用自己维护状态。
                if (AppGraph.prefs.privacyConsented) {
                    AppShell()
                } else {
                    PrivacyConsentScreen(onAgree = {
                        // 补跑首次启动被同意拦掉的两件事：登录门（_gate 停在 Checking 会永远卡启动页）
                        // 和长连接（AppForeground.onStart 同意前不起，之后也不会再触发）。
                        AppGraph.scope.launch { AppGraph.auth.decideGate() }
                        if (!AppGraph.guard.locked.value) AppGraph.socket.start()
                    })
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

    /** `<scheme>://auth/callback`（新旧 scheme 都收）交给 OIDC；其余深链交给 [DeepLinks]（门未定时先攥着）。 */
    private fun handle(intent: Intent?) {
        val data = intent?.dataString ?: return
        val u = runCatching { java.net.URI(data) }.getOrNull()
        val isCallback = u != null &&
            u.scheme?.lowercase()?.let { it in DeepLinkRules.SCHEMES } == true &&
            u.host?.lowercase() == "auth" && u.path == "/callback"
        if (isCallback) {
            AppGraph.scope.launch { AppGraph.auth.finishOidc(data) }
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
