package com.geek.umbra.feature.engine

import com.geek.umbra.app.SessionGuard

/** 引擎设置是联网功能：登出 / 会话失效时清掉上一个账号的目录与 key 列表。 */
object EngineModule {
    fun register(guard: SessionGuard) {
        guard.register("engine", onLock = { EngineStore.clear() }, onUnlock = {})
    }
}
