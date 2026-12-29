package com.geek.quetail.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class QuetailApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        AppForeground.install()
        // #34：同意前不发任何请求 —— 登录门（decideGate 会打 /auth/config 等）只在同意之后跑。
        if (AppGraph.prefs.privacyConsented) AppGraph.scope.launch { AppGraph.auth.decideGate() }
    }
}

/**
 * 前后台。长连接在前台时保持；退到后台 60 秒后断开 —— Android 不像 iOS 会冻结进程，
 * 一直连着会持续耗电，而没有服务端推送（FCM 待服务端）时后台连着也收不到可显示的东西。
 * 回前台立刻重连并补拉。
 */
object AppForeground {
    @Volatile var isForeground = false; private set
    private var stopJob: Job? = null
    /** 已投递给 listeners 的前台状态；初始 false，同意回调重复补发 true 时不会让邮箱同步两轮。 */
    private var deliveredForeground = false
    val listeners = mutableListOf<(Boolean) -> Unit>()

    /** 只在状态翻转时投递。同意前一次 true 都没投过，onStop 的 false 也不必专门补。 */
    private fun dispatch(foreground: Boolean) {
        if (deliveredForeground == foreground) return
        deliveredForeground = foreground
        listeners.forEach { runCatching { it(foreground) } }
    }

    /** 同意后进入前台该做的一套：起长连接，并把这个前台周期补投给邮箱等监听者。 */
    private fun foregroundAfterConsent() {
        if (!AppGraph.prefs.privacyConsented) return
        if (!AppGraph.guard.locked.value) AppGraph.socket.start()
        dispatch(true)
    }

    /** 同意动作发生在已经前台展示的同意页里；onStart 不会再触发，这里补一个前台周期。 */
    fun notifyConsentGranted() {
        if (isForeground) foregroundAfterConsent()
    }

    fun install() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isForeground = true
                stopJob?.cancel()
                // #34/#58：同意前既不起长连接，也不向 listeners 投「前台」——邮箱收到这个信号会立刻 IMAP 同步。
                // 同意动作发生在本周期内时，由 notifyConsentGranted 补投。
                foregroundAfterConsent()
            }

            override fun onStop(owner: LifecycleOwner) {
                isForeground = false
                stopJob = AppGraph.scope.launch { delay(60_000); if (!isForeground) AppGraph.socket.stop() }
                dispatch(false)
            }
        })
    }
}
