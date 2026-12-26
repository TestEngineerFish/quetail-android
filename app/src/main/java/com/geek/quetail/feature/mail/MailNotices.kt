package com.geek.quetail.feature.mail

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.MainActivity
import com.geek.quetail.app.NotificationPermission
import com.geek.quetail.app.uiStr
import com.geek.quetail.net.QuetailJson
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

/** 每次点击都是新事件，即使点的是同一个链接也要覆盖上次尚未完成的请求。 */
internal class MailTap(val uri: String, val payload: ByteArray?) {
    /** MainActivity 也接外部链接，只接受与本次随机地址配对的设备密文。 */
    fun open(cipher: MailCipher): MailRef? {
        val bytes = payload ?: return null
        if (bytes.size !in 29..1024) return null
        return runCatching {
            QuetailJson.decodeFromString<MailRef>(cipher.decrypt("notice:$uri", bytes).decodeToString())
        }.getOrNull()
    }

    companion object {
        /** 系统保管不可变的点击 Intent，进程重启后仍有准确坐标。只封装定位字段，不带信头和正文。 */
        fun seal(uri: String, ref: MailRef, cipher: MailCipher): ByteArray =
            cipher.encrypt("notice:$uri", QuetailJson.encodeToString(ref).toByteArray())
    }
}

/** 前台轮询的单封和汇总通知共用同一条阅读路径。 */
internal object MailNotices {
    /** 通知渠道保持不变，保留用户偏好。 */
    private const val CHANNEL = "mail.inbox"
    /** 公开链接只有随机标识，点击参数单独密封。 */
    const val EXTRA_TARGET = "com.geek.quetail.mail.target"
    /** 编辑或尚未载入账号时暂存最新一次，进入邮件页后再消费。 */
    val requested = MutableStateFlow<MailTap?>(null)

    /** 先检查现有系统通知权限，禁止在轮询时申请系统权限。 */
    @SuppressLint("MissingPermission")
    fun post(account: MailAccount, fresh: List<MailHeader>) {
        val rows = MailRules.noticeItems(account.id, fresh)
        if (rows.isEmpty() || NotificationPermission.status() != NotificationPermission.Status.Granted) return
        val ctx = AppGraph.context
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        val source = uiStr(R.string.mail_title)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, source, NotificationManager.IMPORTANCE_DEFAULT))
        val summary = if (rows.size < fresh.size) uiStr(R.string.mail_new_count, fresh.size) else null
        for ((n, item) in rows.withIndex()) {
            val uri = "quetail://mail/${UUID.randomUUID()}"
            val intent = Intent(ctx, MainActivity::class.java).apply {
                data = Uri.parse(uri)
                putExtra(EXTRA_TARGET, MailLocal.sealNotice(uri, item.ref))
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            val text = MailRules.noticeText(source, item, summary)
            val notice = NotificationCompat.Builder(ctx, CHANNEL)
                .setContentTitle(text.title)
                .setContentText(text.subject)
                .setSmallIcon(R.drawable.ic_mail_notification)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(pending).setAutoCancel(true).build()
            runCatching { manager.notify(account.id, n, notice) }
        }
    }

    /** 移除邮箱也清掉逐封发送的三条提醒。已点开的请求由索引重新核对账号。 */
    fun remove(id: String) {
        val manager = AppGraph.context.getSystemService(NotificationManager::class.java)
        repeat(3) { manager?.cancel(id, it) }
    }
}
