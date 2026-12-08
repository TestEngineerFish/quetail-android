// Bot 列表与工作区的共享 store。聊天列表、模型页、Bot 表单与 Bot 会话页共用一份，避免各打一偏接口。
package com.geek.umbra.feature.bot

import com.geek.umbra.app.AppGraph
import com.geek.umbra.app.Brand
import com.geek.umbra.feature.engine.ChainItemWorkspace
import com.geek.umbra.feature.engine.EngineAccount
import com.geek.umbra.feature.engine.EngineModel
import com.geek.umbra.feature.engine.EngineSource
import com.geek.umbra.feature.engine.EngineSummary
import com.geek.umbra.net.ApiResult
import com.geek.umbra.net.BackgroundWork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object BotStore {
    // 服务端 /bots 尚未部署：部署前 load() / loadWorkspaces() 用这份预览假数据顶住，让 Bot 界面不连服务端也能验收。
    // 服务端上线后要把 load() / loadWorkspaces() / clear() 接回 BotApi 真实接口，并删掉这个函数。
    // 预览覆盖重整的三档 availability：前端=ok（混排链）、验收=fallback（本机程序设备离线改用 API）、调研=unavailable。
    private fun previewApi(label: String = "工作用") = EngineSummary(
        key = "api:deepseek/deepseek-v4-pro@key:k1", channel = "api",
        source = EngineSource("deepseek", "DeepSeek"), model = EngineModel("deepseek-v4-pro", "deepseek-v4-pro"),
        account = EngineAccount(kind = "key", id = "k1", label = label, last4 = "a1b2"),
        payer = "user_key", dataTo = "DeepSeek",
    )
    private fun previewLocal(device: String, deviceId: String, ws: ChainItemWorkspace, online: Boolean) = EngineSummary(
        key = "local_agent:cursor/sonnet@device:$deviceId", channel = "local_agent",
        source = EngineSource("cursor", "Cursor"), model = EngineModel("sonnet", "Sonnet 4.5"),
        account = EngineAccount(kind = "device", id = deviceId, label = device),
        payer = "user_subscription", dataTo = "Cursor 及其模型提供方",
        available = online, unavailableReason = if (online) "" else device + "不在线",
        workspace = ws,
    )

    private fun previewBots(): List<Bot> {
        val wsMain = ChainItemWorkspace("w1", Brand.productName, "~/Works/" + Brand.productName)
        return listOf(
            Bot(
                id = "b1", name = "前端", roleDesc = "负责 React 界面和小型前端工具",
                chain = listOf(
                    previewLocal("公司电脑", "d1", wsMain, online = true),
                    previewApi(),
                ),
                availability = BotAvailability(state = "ok", using = null),
                lastMessageAtMs = System.currentTimeMillis() - 600_000, unread = true,
            ),
            Bot(
                id = "b2", name = "验收", roleDesc = "只读检查别人做完的活，列出缺口",
                chain = listOf(
                    previewLocal("家里电脑", "d2", ChainItemWorkspace("w2", "验收工作区", "~/Works/review"), online = false),
                    previewApi(),
                ),
                availability = BotAvailability(state = "fallback", using = previewApi(), reason = "家里电脑不在线"),
                lastMessageAtMs = System.currentTimeMillis() - 7_200_000,
            ),
            Bot(
                id = "b3", name = "调研", roleDesc = "查资料、做对比、写结论",
                chain = listOf(previewApi().copy(available = false, unavailableReason = "key 失效")),
                availability = BotAvailability(state = "unavailable", using = null, reason = "key 失效"),
                lastMessageAtMs = System.currentTimeMillis() - 86_400_000,
            ),
        )
    }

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
        // 预览注入：两台设备各一个工作区（多设备选择器的验收点）；名字与路径走 Brand.productName，不写死（BrandTest 守着）。
        _workspaces.value = listOf(
            BotWorkspace(id = "w1", name = Brand.productName, deviceId = "d1", dir = "~/Works/" + Brand.productName, description = "公司电脑的主仓"),
            BotWorkspace(id = "w2", name = "验收工作区", deviceId = "d2", dir = "~/Works/review", description = "家里电脑"),
        )
    }

    /** `bots_availability` 推送帧：按 id 把新 availability 合进列表。 */
    fun applyAvailability(rows: JsonArray) {
        val cur = _bots.value ?: return
        val byId = rows.mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val av = o["availability"] as? JsonObject ?: return@mapNotNull null
            id to av
        }.toMap()
        if (byId.isEmpty()) return
        _bots.value = cur.map { bot ->
            val av = byId[bot.id] ?: return@map bot
            val state = (av["state"] as? JsonPrimitive)?.content ?: "ok"
            val reason = (av["reason"] as? JsonPrimitive)?.content ?: ""
            val using = (av["using"] as? JsonObject)?.let { com.geek.umbra.feature.engine.EngineRules.parseSummary(it) }
            bot.copy(availability = BotAvailability(state = state, using = using, reason = reason))
        }
    }

    fun bot(id: String?): Bot? = _bots.value.orEmpty().firstOrNull { it.id == id }
    fun botForConversation(conv: String): Bot? = bot(BotRules.botId(conv))

    suspend fun save(id: String?, name: String, roleDesc: String, chain: List<EngineSummary>, deviceScope: List<String>?): ApiResult<Bot> {
        val r = withContext(BackgroundWork) { BotApi.save(id, name, roleDesc, chain, deviceScope) }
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
