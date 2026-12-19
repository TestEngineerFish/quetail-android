// 秘书赋能 P1 的 `/engines/*` 接口模型。字段名照服务端派活单附录逐字对应；
// 只 import kotlinx.serialization，不进 android.* —— 编 release 时 R8 裁剪问题要在纯 Kotlin 层先隔开。
package com.geek.quetail.feature.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 引擎来源（厂商或平台）。 */
@Serializable data class EngineSource(val id: String = "", val label: String = "")

/** 引擎模型。模型名原样显示，不翻译、不改大小写。 */
@Serializable data class EngineModel(val id: String = "", val label: String = "")

/** 引擎账号：平台额度、用户自己的 key，或本机程序所在的设备（P2）。 */
@Serializable data class EngineAccount(val kind: String = "", val id: String? = null, val label: String? = null, val last4: String? = null)

/** chain 里本机程序那一项挂的工作区（程序 × 设备 × 那台设备上的目录）；API 项没有。 */
@Serializable data class ChainItemWorkspace(val id: String = "", val name: String = "", val dir: String? = null)

/** 准入状态。state = passed / unverified / failed。 */
@Serializable data class EngineAdmission(val state: String = "unverified", @SerialName("checked_at_ms") val checkedAtMs: Long? = null)

/** 附录里的「引擎摘要」；三端只按这些结构化字段拼显示名，绝不解析 key 字符串。 */
@Serializable data class EngineSummary(
    val key: String = "",
    val channel: String = "api",
    val source: EngineSource = EngineSource(),
    val model: EngineModel = EngineModel(),
    val account: EngineAccount = EngineAccount(),
    val payer: String = "",
    val rate: Double? = null,
    @SerialName("data_to") val dataTo: String = "",
    val admission: EngineAdmission = EngineAdmission(),
    val available: Boolean = true,
    @SerialName("unavailable_reason") val unavailableReason: String = "",
    @SerialName("cooling_until_ms") val coolingUntilMs: Long? = null,
    val workspace: ChainItemWorkspace? = null,
)

/** 目录里一把 key 与它的模型。 */
@Serializable data class EngineCatalogKey(
    val id: String = "",
    val source: String = "",
    val label: String = "",
    val last4: String = "",
    val status: String = "unchecked",
    @SerialName("status_reason") val statusReason: String = "",
    val models: List<EngineSummary> = emptyList(),
    val manual: Boolean = false,
)

/** `GET /engines/catalog`。 */
@Serializable data class EngineCatalog(
    val role: String = "secretary",
    val channels: List<String> = emptyList(),
    val platform: List<EngineSummary> = emptyList(),
    @SerialName("local_agents") val localAgents: List<EngineSummary> = emptyList(),
    val keys: List<EngineCatalogKey> = emptyList(),
)

/** `GET /engines/chain` / `PUT /engines/chain` 的返回。 */
@Serializable data class EngineChain(val role: String = "secretary", val version: Int = 0, val items: List<EngineSummary> = emptyList())

/** 可连 key 的来源。 */
@Serializable data class EngineConnectSource(val id: String = "", val label: String = "")

/** key 列表一行。 */
@Serializable data class EngineKeyRow(
    val id: String = "",
    val source: String = "",
    val label: String = "",
    val last4: String = "",
    val status: String = "unchecked",
    @SerialName("status_reason") val statusReason: String = "",
    @SerialName("created_at_ms") val createdAtMs: Long? = null,
)

/** 一把 key 的模型列表。 */
@Serializable data class EngineKeyModels(val manual: Boolean = false, val models: List<EngineSummary> = emptyList())

/** 探针结果。 */
@Serializable data class EngineProbeResult(val ok: Boolean = false, val reasons: List<String> = emptyList(), val engine: EngineSummary = EngineSummary())

/** 切换记录一行。task 只有任务来源的切换才有。 */
@Serializable data class EngineSwitchRow(
    val id: String = "",
    @SerialName("at_ms") val atMs: Long = 0,
    @SerialName("scope_kind") val scopeKind: String = "",
    @SerialName("scope_id") val scopeId: String = "",
    val task: EngineSwitchTask? = null,
    val from: EngineSummary = EngineSummary(),
    val to: EngineSummary? = null,
    @SerialName("reason_kind") val reasonKind: String = "",
    @SerialName("reason_text") val reasonText: String = "",
    @SerialName("resets_at_ms") val resetsAtMs: Long? = null,
)

/** 切换记录里的任务摘要。 */
@Serializable data class EngineSwitchTask(val id: String = "", val name: String = "")
