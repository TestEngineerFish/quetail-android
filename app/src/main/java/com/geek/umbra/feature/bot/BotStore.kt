// Bot 列表与工作区的共享 store。聊天列表、模型页、Bot 表单与 Bot 会话页共用一份，避免各打一偏接口。
package com.geek.umbra.feature.bot

import com.geek.umbra.app.AppGraph
import com.geek.umbra.net.ApiResult
import com.geek.umbra.net.BackgroundWork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

object BotStore {
    private val _bots = MutableStateFlow<List<Bot>?>(null)
    val bots: StateFlow<List<Bot>?> = _bots

    private val _workspaces = MutableStateFlow<List<BotWorkspace>>(emptyList())
    val workspaces: StateFlow<List<BotWorkspace>> = _workspaces

    /** null=还没问 / 问失败；空列表=服务端真没有。 */
    suspend fun load() {
        val rows = withContext(BackgroundWork) { BotApi.list() }
        if (rows != null) _bots.value = rows
    }

    suspend fun loadWorkspaces() {
        _workspaces.value = withContext(BackgroundWork) { BotApi.workspaces() }
    }

    fun bot(id: String?): Bot? = _bots.value.orEmpty().firstOrNull { it.id == id }
    fun botForConversation(conv: String): Bot? = bot(BotRules.botId(conv))

    suspend fun save(id: String?, name: String, roleDesc: String, kind: String, chain: List<String>, workspace: String?, flags: BotFlags): ApiResult<Bot> {
        val r = withContext(BackgroundWork) { BotApi.save(id, name, roleDesc, kind, chain, workspace, flags) }
        if (r is ApiResult.Ok) load()
        return r
    }

    suspend fun delete(id: String): ApiResult<kotlinx.serialization.json.JsonObject> {
        val r = withContext(BackgroundWork) { BotApi.delete(id) }
        if (r is ApiResult.Ok) load()
        return r
    }

    /** 登出 / 换号时清掉上一账号的 Bot。 */
    fun clear() {
        _bots.value = null
        _workspaces.value = emptyList()
    }
}
