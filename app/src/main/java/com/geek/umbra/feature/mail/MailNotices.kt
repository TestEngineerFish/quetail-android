package com.geek.umbra.feature.mail

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.geek.umbra.R
import com.geek.umbra.app.AppGraph
import com.geek.umbra.app.MainActivity
import com.geek.umbra.app.NotificationPermission
import com.geek.umbra.app.uiStr
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

/** 前台轮询通知只显示发件人和主题，点击通过随机标识回到本机已知的精确版本。 */
internal object MailNotices {
    /** 不携带邮箱地址、信头或 UID 的系统通知渠道。 */
    private const val CHANNEL = "mail.inbox"
    /** 通知映射仅存于进程内；进程被回收后点击仍能打开统一收件箱。 */
    private val links = linkedMapOf<String, MailHeader>()
    /** 邮件页收到点击后消费一次。 */
    val requested = MutableStateFlow<MailHeader?>(null)

    /** 先检查现有系统通知权限，禁止在轮询时申请系统权限。 */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun post(account: MailAccount, fresh: List<MailHeader>) {
        if (fresh.isEmpty() || NotificationPermission.status() != NotificationPermission.Status.Granted) return
        val ctx = AppGraph.context
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, uiStr(R.string.mail_title), NotificationManager.IMPORTANCE_DEFAULT))
        val grouped = fresh.size > 3
        for ((n, row) in fresh.take(if (grouped) 1 else 3).withIndex()) {
            val key = UUID.randomUUID().toString()
            if (!grouped) links[key] = row
            while (links.size > 64) links.remove(links.keys.first())
            val intent = Intent(ctx, MainActivity::class.java).apply {
                data = Uri.parse("quetail://mail/$key")
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notice = NotificationCompat.Builder(ctx, CHANNEL)
                .setContentTitle(if (grouped) uiStr(R.string.mail_title) else row.sender)
                .setContentText(if (grouped) uiStr(R.string.mail_received, fresh.size) else row.subject)
                .setSmallIcon(R.drawable.ic_task_notification)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(pending).setAutoCancel(true).build()
            runCatching { manager.notify(account.id, n, notice) }
        }
    }

    /** 未知链接只能打开邮箱首页，不能借深链触发读、写或删除。 */
    @Synchronized
    fun open(key: String) {
        requested.value = links.remove(key)
    }

    /** 设备移除邮箱时连同已显示的提醒和点击映射一起撤回。 */
    @Synchronized
    fun remove(id: String) {
        links.entries.removeAll { it.value.ref.account == id }
        if (requested.value?.ref?.account == id) requested.value = null
        val manager = AppGraph.context.getSystemService(NotificationManager::class.java)
        repeat(3) { manager?.cancel(id, it) }
    }
}
