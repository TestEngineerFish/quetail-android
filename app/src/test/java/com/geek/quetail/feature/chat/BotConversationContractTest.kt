package com.geek.quetail.feature.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Bot 会话两处 Compose 接线的源码守护。Compose 页面本身不在 JVM 单测里起 Android 视图树；
 * 这两处又不是视觉细节，而是「不许再出现入口 / 不许再用 GlobalScope」的接线约束，所以钉调用点。
 */
class BotConversationContractTest {
    /** 兼容 IDE 从仓根跑、Gradle 从 app/ 跑两种工作目录。 */
    private fun file(rel: String): File =
        listOf(File(rel), File("app/$rel")).firstOrNull { it.exists() } ?: error("读不到 $rel")

    /** 读取 `com.geek.quetail` 下某个源码文件。 */
    private fun src(rel: String): String = file("src/main/java/com/geek/quetail/$rel").readText()

    /** 引用入口与乐观气泡必须走同一条纯判据，防止只修半截。 */
    @Test fun botQuoteMenuAndOptimisticBubbleUseSharedRule() {
        val thread = src("feature/chat/ChatThreadView.kt")
        val store = src("feature/chat/ChatStore.kt")
        assertTrue("Bot 会话的长按引用入口要按会话名走纯判据", thread.contains("ChatQuoteRules.menuEnabled(conv, inputEnabled)"))
        assertTrue("Bot 会话的乐观气泡要用同一条纯判据丢掉引用", store.contains("ChatQuoteRules.outgoingQuote(conv, q)"))
    }

    /** 删除 Bot 只有一个确认实现，且协程挂在 AppGraph 生命周期上。 */
    @Test fun deleteBotUsesAppScopeAndSharedConfirm() {
        val botScreens = src("feature/bot/BotScreens.kt")
        val contacts = src("feature/chat/ChatContactsView.kt")
        assertFalse("Bot 管理页删除不许再用 GlobalScope", botScreens.contains("GlobalScope.launch"))
        assertTrue("Bot 管理页删除要挂 AppGraph.scope", botScreens.contains("AppGraph.scope.launch"))
        assertTrue("删除确认要能从聊天列表复用", botScreens.contains("internal fun confirmDeleteBot"))
        assertTrue("聊天列表删除要复用管理页确认", contacts.contains("confirmDeleteBot(bot)"))
        assertFalse("聊天列表不许再留一份重复确认", contacts.contains("会删掉这个 Bot 和它的会话记录"))
        assertFalse("聊天列表删除不许再用 GlobalScope", contacts.contains("GlobalScope.launch"))
    }
}
