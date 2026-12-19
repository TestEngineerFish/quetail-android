// Bot 列表与工作区的共享 store。聊天列表、模型页、Bot 表单与 Bot 会话页共用一份。
package com.geek.quetail.feature.bot

import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.Brand
import com.geek.quetail.feature.engine.EngineAccount
import com.geek.quetail.feature.engine.EngineModel
import com.geek.quetail.feature.engine.EngineSource
import com.geek.quetail.feature.engine.EngineSummary
import com.geek.quetail.net.ApiResult
import com.geek.quetail.net.BackgroundWork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object BotStore {
    // 服务端 /bots 尚未部署：部署前 load() / loadWorkspaces() 用这份预览假数据顶住，让 Bot 界面不连服务端也能验收。
    // 服务端上线后要把 load() / loadWorkspaces() / clear() 接回 BotApi 真实接口，并删掉这个函数。
    // 预览覆盖本机 Bot 的状态面：前端=公司电脑在线；验收=家里电脑离线且有 2 条排队；调研=在线无排队。
    private fun previewApi(label: String = "工作用") = EngineSummary(
        key = "api:deepseek/deepseek-v4-pro@key:k1", channel = "api",
        source = EngineSource("deepseek", "DeepSeek"), model = EngineModel("deepseek-v4-pro", "deepseek-v4-pro"),
        account = EngineAccount(kind = "key", id = "k1", label = label, last4 = "a1b2"),
        payer = "user_key", dataTo = "DeepSeek",
    )
    private fun previewLocal(program: String, programLabel: String, modelId: String, modelLabel: String, device: String, deviceId: String) = EngineSummary(
        key = "local_agent:$program/$modelId@device:$deviceId", channel = "local_agent",
        source = EngineSource(program, programLabel), model = EngineModel(modelId, modelLabel),
        account = EngineAccount(kind = "device", id = deviceId, label = device),
        payer = "user_subscription", dataTo = "$programLabel 及其模型提供方",
    )

    private fun previewBots(): List<Bot> {
        val wsMain = BotWorkspaceRef("w1", Brand.displayName, "~/Works/" + Brand.displayName)
        return listOf(
            Bot(
                id = "b1", name = "前端", roleDesc = "负责 React 界面和小型前端工具",
                chain = listOf(
                    previewLocal("claude_code", "Claude Code", "sonnet", "Sonnet", "公司电脑", "d1"),
                    previewApi(),
                ),
                device = BotDevice("d1", "公司电脑", online = true),
                workspace = wsMain,
                lastMessageAtMs = System.currentTimeMillis() - 600_000, unread = true,
            ),
            Bot(
                id = "b2", name = "验收", roleDesc = "只读检查别人做完的活，列出缺口",
                chain = listOf(previewApi()),
                device = BotDevice("d2", "家里电脑", online = false),
                workspace = BotWorkspaceRef("w2", "验收工作区", "~/Works/review"),
                queuedCount = 2,
                lastMessageAtMs = System.currentTimeMillis() - 7_200_000,
            ),
            Bot(
                id = "b3", name = "调研", roleDesc = "查资料、读文档、给结论",
                chain = listOf(previewApi()),
                device = BotDevice("d1", "公司电脑", online = true),
                workspace = wsMain,
                lastMessageAtMs = System.currentTimeMillis() - 86_400_000,
            ),
        )
    }

    private fun previewWorkspaces(): List<BotWorkspace> = listOf(
        BotWorkspace("w1", Brand.displayName, "d1", "~/Works/" + Brand.displayName),
        BotWorkspace("w1b", "杂项", "d1", "~/Works/misc"),
        BotWorkspace("w2", "验收工作区", "d2", "~/Works/review"),
    )

    private val _bots = MutableStateFlow<List<Bot>>(emptyList())
    val bots: StateFlow<List<Bot>> = _bots
    private val _workspaces = MutableStateFlow<List<BotWorkspace>>(emptyList())
    val workspaces: StateFlow<List<BotWorkspace>> = _workspaces

    suspend fun load() = withContext(BackgroundWork) {
        // 预览替身：接回真实接口时恢复 `BotApi.list()?.let { _bots.value = it }` 并删除上一行。
        _bots.value = previewBots()
    }

    suspend fun loadWorkspaces() = withContext(BackgroundWork) {
        // 预览替身：接回真实接口时恢复 `_workspaces.value = BotApi.workspaces()`。
        _workspaces.value = previewWorkspaces()
    }

    fun bot(id: String): Bot? = _bots.value.firstOrNull { it.id == id }

    suspend fun save(id: String?, name: String, roleDesc: String, chain: List<EngineSummary>, deviceId: String?, workspaceId: String?): ApiResult<Bot> {
        val r = BotApi.save(id, name, roleDesc, chain, deviceId, workspaceId)
        if (r is ApiResult.Ok) load()
        return r
    }

    suspend fun delete(id: String): Boolean {
        val r = BotApi.delete(id)
        if (r is ApiResult.Ok) load()
        return r is ApiResult.Ok
    }

    /** `bots_state` 推送帧（替代 Bot 重整的 `bots_availability`）：按 id 刷在线与排队数。 */
    fun applyBotsState(frame: JsonObject) {
        val arr = frame["bots"] as? JsonArray ?: return
        val byId = arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
            val online = (o["online"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
            val q = (o["queued_count"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            id to (online to q)
        }.toMap()
        if (byId.isEmpty()) return
        _bots.value = _bots.value.map { b ->
            val hit = byId[b.id] ?: return@map b
            b.copy(device = b.device?.copy(online = hit.first), queuedCount = hit.second)
        }
    }

    /** 退出登录清内存态。预览替身：接回真实接口时恢复 `_bots.value = emptyList()`。 */
    fun clear() {
        _bots.value = previewBots()
        _workspaces.value = emptyList()
    }
}
