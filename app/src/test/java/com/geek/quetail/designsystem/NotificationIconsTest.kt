package com.geek.quetail.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 系统接管通知排版，JVM 直接核对交给它的图标资源和各条通知路径。 */
class NotificationIconsTest {
    /** 兼容 Gradle 从项目根目录或 app 目录执行。 */
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    /** 任务有系统进度、兼容进度和结果三条路径，不能只改其中一条。 */
    @Test fun notificationIconsFollowSource() {
        // 同时检查原生和兼容版 Builder，避免遗漏不同系统版本上的显示路径。
        fun icons(path: String) = Regex("""\.setSmallIcon\(R\.drawable\.(\w+)\)""")
            .findAll(main.resolve("java/com/geek/quetail/feature/$path.kt").readText())
            .map { it.groupValues[1] }.toList()
        assertEquals(listOf("ic_mail_notification"), icons("mail/MailNotices"))
        assertEquals(listOf("ic_reminder_notification"), icons("reminder/ReminderNotifier"))
        assertEquals(List(3) { "ic_task_list_notification" }, icons("widget/TaskProgressNotifier"))
    }

    /** 清单复用应用内的任务线稿，不能把系统主题桌面图标里的小鸟一起替换掉。 */
    @Test fun taskListIsSeparateFromLauncherArtwork() {
        val res = main.resolve("res")
        val task = res.resolve("drawable/ic_task_list_notification.xml").readText()
        assertTrue(task.contains("android:pathData=\"${QuetailIconPaths.task}\""))
        for (name in listOf("ic_launcher", "ic_launcher_round")) {
            val launcher = res.resolve("mipmap-anydpi-v26/$name.xml").readText()
            assertTrue(launcher.contains("@drawable/ic_task_notification\""))
        }
    }
}
