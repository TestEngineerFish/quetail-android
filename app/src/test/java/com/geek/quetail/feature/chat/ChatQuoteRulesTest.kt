package com.geek.quetail.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bot 会话引用入口的纯判据：服务端 `POST /bots/{id}/messages` 目前只收正文，端上不能先画一个会丢掉的引用。 */
class ChatQuoteRulesTest {
    /** 只有 Bot 会话隐藏「引用」；输入关闭时所有会话都不给。 */
    @Test fun quoteMenuHiddenOnlyForBotConversations() {
        assertFalse(ChatQuoteRules.menuEnabled("bot:b1", inputEnabled = true))
        assertTrue(ChatQuoteRules.menuEnabled("secretary", inputEnabled = true))
        assertTrue(ChatQuoteRules.menuEnabled("device:d1", inputEnabled = true))
        assertFalse(ChatQuoteRules.menuEnabled("secretary", inputEnabled = false))
    }

    /** 只有 Bot 会话丢掉 outgoing quote；秘书 / 设备的引用原样保留。 */
    @Test fun outgoingQuoteDroppedOnlyForBotConversations() {
        val quote = ChatQuote.make(7, "assistant", "被引用的回复")
        assertNull(ChatQuoteRules.outgoingQuote("bot:b1", quote))
        assertEquals(quote, ChatQuoteRules.outgoingQuote("secretary", quote))
        assertEquals(quote, ChatQuoteRules.outgoingQuote("device:d1", quote))
        assertNull(ChatQuoteRules.outgoingQuote("secretary", null))
    }
}
