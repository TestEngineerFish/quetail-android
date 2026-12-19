package com.geek.quetail.app

import com.geek.quetail.feature.chat.ChatModule
import com.geek.quetail.feature.remote.RemoteModule
import com.geek.quetail.feature.presence.PresenceModule
import com.geek.quetail.feature.reminder.ReminderModule
import com.geek.quetail.feature.tool.ToolModule
import com.geek.quetail.feature.task.TaskModule
import com.geek.quetail.feature.inspiration.InspirationModule
import com.geek.quetail.feature.money.MoneyModule
import com.geek.quetail.feature.me.MeModule
import com.geek.quetail.feature.phrases.PhrasesModule
import com.geek.quetail.feature.account.AccountModule
import com.geek.quetail.feature.memory.MemoryModule
import com.geek.quetail.feature.knowledge.KnowledgeModule
import com.geek.quetail.feature.duty.DutyModule
import com.geek.quetail.feature.engine.EngineModule
import com.geek.quetail.feature.vault.VaultModule

/** 各功能模块的守卫登记集中在这一处调用，模块自己的 Store 在各自包里（object 单例，用到才建）。 */
object FeatureGraph {
    fun registerGuards(guard: SessionGuard) {
        // 先于各模块：模块在自己的 register 里往它登记「重连后补一轮」。
        ReconnectCatchUp.start(guard)
        ChatModule.register(guard)
        ReminderModule.register(guard)
        ToolModule.register(guard)
        // 邮箱属于本机，直连生命周期跟随应用前台，只有翻译需长尾雀登录。
        com.geek.quetail.feature.mail.MailStore.install()
        com.geek.quetail.feature.writing.WritingModule.register(guard)
        TaskModule.register(guard)
        InspirationModule.register(guard)
        MoneyModule.register(guard)
        MeModule.register(guard)
        PhrasesModule.register(guard)
        AccountModule.register(guard)
        MemoryModule.register(guard)
        KnowledgeModule.register(guard)
        DutyModule.register(guard)
        VaultModule.register(guard)
        RemoteModule.register(guard)
        EngineModule.register(guard)
        PresenceModule.register(guard)
        com.geek.quetail.feature.widget.WidgetModule.register(guard)
    }
}
