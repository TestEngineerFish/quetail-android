package com.geek.quetail.feature.tool

import com.geek.quetail.app.SessionGuard

/**
 * 工具模块的进程级入口：在会话守卫上登记联网部分的「关 / 开」（本地功能不登记）。
 * AppGraph 初始化时由 FeatureGraph 调一次。
 */
object ToolModule {
    fun register(guard: SessionGuard) {}
}
