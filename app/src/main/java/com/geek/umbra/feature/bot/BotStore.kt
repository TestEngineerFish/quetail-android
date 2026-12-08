// Bot 列表与工作区的共享 store。聊天列表、模型页、Bot 表单与 Bot 会话页共用一份，避免各打一偏接口。
package com.geek.umbra.feature.bot

import com.geek.umbra.app.AppGraph
import com.geek.umbra.app.Brand
import com.geek.umbra.net.ApiResult
import com.geek.umbra.net.BackgroundWork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

object BotStore {
    // 服务端 /bots 尚未部署：部署前 load() / loadWorkspaces() 用这份预览假数据顶住，让 Bot 界面不连服务端也能验收。
    // 服务端上线后要把 load() / loadWorkspaces() / clear() 接回 BotApi 真实接口，并删掉这个函数。
    private fun previewBots(): List<Bot> = listOf(
            Bot(
                id = "b1", name = "前端", roleDesc = "负责 React 界面和小型前端工具", kind = "chat",
                chain = listOf(com.geek.umbra.feature.engine.EngineSummary(
                    key = "api:deepseek/deepseek-v4-pro@key:k1", channel = "api",
                    source = com.geek.umbra.feature.engine.EngineSource("deepseek", "DeepSeek"),
                    model = com.geek.umbra.feature.engine.EngineModel("deepseek-v4-pro", "deepseek-v4-pro"),
                    account = com.geek.umbra.feature.engine.EngineAccount(kind = "key", id = "k1", label = "工作用", last4 = "a1b2"),
                    payer = "user_key", dataTo = "DeepSeek",
                )),
                flags = BotFlags(defaultCoding = true), online = true, lastMessageAtMs = System.currentTimeMillis() - 600_000, unread = true,
            ),
            Bot(
                id = "b2", name = "验收", roleDesc = "只读检查改动，不直接改代码", kind = "local",
                chain = listOf(com.geek.umbra.feature.engine.EngineSummary(
                    key = "local_agent:cursor/sonnet@device:d1", channel = "local_agent",
                    source = com.geek.umbra.feature.engine.EngineSource("cursor", "Cursor"),
                    model = com.geek.umbra.feature.engine.EngineModel("sonnet", "Sonnet 4.5"),
                    account = com.geek.umbra.feature.engine.EngineAccount(kind = "device", id = "d1", label = "这台 Mac"),
                    payer = "user_subscription", dataTo = "Cursor 及其模型提供方",
                )),
                workspace = "w1", flags = BotFlags(defaultReview = true, builtinRole = "review"), online = false,
                lastMessageAtMs = System.currentTimeMillis() - 7_200_000,
            ),
        )


    private val _bots = MutableStateFlow<List<Bot>?>(previewBots())
    val bots: StateFlow<List<Bot>?> = _bots

    private val _workspaces = MutableStateFlow<List<BotWorkspace>>(emptyList())
    val workspaces: StateFlow<List<BotWorkspace>> = _workspaces

    /** null=还没问 / 问失败；空列表=服务端真没有。 */
    suspend fun load() {
        // 预览注入：服务端 /bots 部署前不打接口，直接上预览假数据（见 previewBots 头部的说明）。
        _bots.value = previewBots()
    }

    suspend fun loadWorkspaces() {
        // 预览注入：工作目录名与路径都走 Brand.productName，不写死产品名或内部代号（BrandTest 守着）。
        _workspaces.value = listOf(BotWorkspace(id = "w1", name = Brand.productName, deviceId = "d1", dir = "~/Works/" + Brand.productName, description = "主仓"))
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
        // 预览注入期间不清空：清掉之后界面连预览假数据都没有，验收就看不到东西了。接回真实接口时恢复 _bots / _workspaces 的重置。
    }
}
