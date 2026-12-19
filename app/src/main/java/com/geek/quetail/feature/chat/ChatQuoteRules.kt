// 聊天引用的会话边界（quetail-android#21）。纯判据，不 import android.*。
//
// Bot 消息现在走 `POST /bots/{id}/messages`，契约只有正文；秘书 / 设备会话仍走 WS message 帧、可以带 quote。
// 所以「给不给引用入口」与「乐观气泡画不画引用」都必须按会话名同判，不能只改其中一处：
// 只藏入口会留下重发旧气泡的口子，只不画气泡又会让用户以为引用已经发给 Bot。
package com.geek.quetail.feature.chat

import com.geek.quetail.feature.bot.BotRules

/** 引用能力按会话类型收口：Bot 会话没有引用，秘书 / 设备沿用原有 WS quote。 */
object ChatQuoteRules {
    /** 当前会话的长按菜单是否提供「引用」：输入开着、且不是 Bot 会话才给。 */
    fun menuEnabled(conv: String, inputEnabled: Boolean): Boolean =
        inputEnabled && BotRules.botId(conv) == null

    /** 本条发出消息的乐观气泡能带上的引用；Bot 会话一律丢掉，避免画出服务端收不到的上下文。 */
    fun outgoingQuote(conv: String, quote: ChatQuote?): ChatQuote? =
        if (BotRules.botId(conv) == null) quote else null
}
