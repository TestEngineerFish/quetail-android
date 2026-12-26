// 回收站（iOS VaultToolViews.swift:321 `QuetailVaultTrashView`）。挂在「我」Tab（路由区 VaultTrash）。
//
// **界面一页，存储两套**：通用区（灵感 / 任务 / 提醒 / 记账 / 常用语 / 知识库 / 记忆）存在服务端，走 /trash 三个接口；
// 保险箱区端到端加密，走 VaultStore，服务端连它有几条都不知道 —— 锁着时读不出标题，只显示本机缓存里那个明文条数。
// 手机上刻意**不做多选**：每张卡自带「找回 / 彻底删除」。
package com.geek.quetail.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailCard
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailEmptyState
import com.geek.quetail.designsystem.QuetailIconBlock
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSectionLabel
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.model.TrashItem
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Calendar

/** 发回服务端时的形状。灵感那一路要还原成整数，别把 "12" 发过去。 */
internal fun TrashItem.entry(): JsonObject = JsonObject(mapOf(
    "kind" to JsonPrimitive(kind),
    "id" to if (kind == "idea") JsonPrimitive(id.toLongOrNull() ?: 0L) else JsonPrimitive(id),
))

/**
 * 服务端的 kind 全集在 `trash.py` 的 `KINDS`：idea / task / reminder / money / phrase / kb_doc / memory。
 * **每一种都显式列一格，default 不给真实类型**：原来 default 是「任务」，phrase 被当成任务显示了很久 —— 显示成了别的东西，比不显示更难查。
 */
private fun kindIcon(kind: String) = when (kind) {
    "idea" -> QuetailIconPaths.bulb; "task" -> QuetailIconPaths.task; "reminder" -> QuetailIconPaths.bell
    "money" -> QuetailIconPaths.wallet; "phrase" -> QuetailIconPaths.messageText; "kb_doc" -> QuetailIconPaths.file
    "memory" -> QuetailIconPaths.memory; else -> QuetailIconPaths.helpCircle
}

@Composable
private fun kindName(kind: String) = when (kind) {
    "idea" -> uiStr(R.string.duty_sec_inspirations); "task" -> uiStr(R.string.chat_status_task); "reminder" -> uiStr(R.string.reminder_notif_dueTitle); "money" -> uiStr(R.string.duty_sec_money); "phrase" -> uiStr(R.string.s_a45eeaf5)
    "kb_doc" -> stringResource(R.string.kb_trash_kind); "memory" -> uiStr(R.string.me_memory); else -> uiStr(R.string.vtrash_unknown_type)
}

/** 删除时刻 → 「今天 14:02删除」「昨天 22:10删除」「8月17日删除」「2025年8月17日删除」。 */
private fun whenText(ms: Double): String {
    if (ms <= 0) return ""
    val d = Calendar.getInstance().apply { timeInMillis = ms.toLong() }
    val now = Calendar.getInstance()
    val yest = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val hm = "%02d:%02d".format(d.get(Calendar.HOUR_OF_DAY), d.get(Calendar.MINUTE))
    return when {
        same(d, now) -> uiStr(R.string.vtrash_when_today, hm)
        same(d, yest) -> uiStr(R.string.vtrash_when_yesterday, hm)
        d.get(Calendar.YEAR) == now.get(Calendar.YEAR) -> uiStr(R.string.vtrash_when_md, d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH))
        else -> uiStr(R.string.vtrash_when_ymd, d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH))
    }
}

@Composable
internal fun VaultTrashContent() {
    val st by VaultStore.state.collectAsState()
    val c = QuetailTheme.colors
    val router = AppGraph.router
    var generic by remember { mutableStateOf<List<TrashItem>>(emptyList()) }
    var keepDays by remember { mutableIntStateOf(30) }
    var loading by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    suspend fun reload() {
        loading = true
        VaultStore.fetchTrash()?.let { generic = it.items; keepDays = it.keep_days ?: 30 }
        loading = false
    }
    LaunchedEffect(tick) { reload() }
    @Suppress("UNUSED_VARIABLE") val snapTick = st.snapTick
    val vaultRows = if (st.unlocked) VaultStore.trashRows() else emptyList()
    val vaultCount = if (st.unlocked) vaultRows.size else st.trashCount
    val empty = generic.isEmpty() && vaultCount == 0

    QuetailScreen(title = uiStr(R.string.me_trash), onBack = { router.back() }, refreshing = loading && generic.isNotEmpty(), onRefresh = { tick++ }) {
        if (!empty) item("intro") {
            Text(uiStr(R.string.vtrash_intro, keepDays),
                color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp), modifier = Modifier.padding(horizontal = 4.dp))
        }
        if (empty && !loading) {
            item("empty") {
                QuetailEmptyState(QuetailIconPaths.trash, uiStr(R.string.vtrash_empty), hint = uiStr(R.string.vtrash_empty_hint, keepDays))
            }
            return@QuetailScreen
        }
        // 通用区
        item("gh") {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                QuetailSectionLabel(uiStr(R.string.me_general))
                Spacer(Modifier.width(8.dp))
                Text(uiStr(R.string.vtrash_count, generic.size), color = c.faint, style = TextStyle(fontSize = 12.sp), modifier = Modifier.weight(1f))
                if (generic.isNotEmpty()) Text(uiStr(R.string.presence_clearOk), color = c.dangerText, style = TextStyle(fontSize = 13.sp),
                    modifier = Modifier.heightIn(min = QuetailDimens.tapMin).clickable { askPurgeAll(generic.size, vaultCount) { tick++ } }.padding(top = 13.dp))
            }
        }
        if (generic.isEmpty()) item("gEmpty") {
            QuetailCard { Text(uiStr(R.string.s_c12add31), color = c.faint, style = TextStyle(fontSize = 13.sp), modifier = Modifier.fillMaxWidth()) }
        } else for (it in generic) item("g-${it.kind}:${it.id}") {
            TrashCard(kindIcon(it.kind), it.title, "${kindName(it.kind)} · ${whenText(it.deleted_at_ms)}", it.left_days,
                onRestore = {
                    router.confirm(QuetailAlert(
                        title = uiStr(R.string.vtrash_restore_title, it.title),
                        // 知识库文档的恢复说的是另一件事：回到库里原位（同名就换个名字），不用重新解析。
                        message = if (it.kind == "kb_doc") AppGraph.context.getString(R.string.kb_trash_restoreBody) else uiStr(R.string.vtrash_restore_body),
                        confirmLabel = uiStr(R.string.s_dace87c2),
                    ) {
                        AppGraph.scope.launch {
                            // 按服务端说的**找回了几条**说话：200 + restored: 0 不是「已找回」。
                            val n = VaultStore.restoreGenericTrash(listOf(it.entry()))
                            if (n == null) { router.showToast(uiStr(R.string.vtrash_restore_fail)); return@launch }
                            tick++
                            router.showToast(if (n > 0) uiStr(R.string.vtrash_restored, it.title) else uiStr(R.string.vtrash_restore_rejected, it.title))
                        }
                    })
                },
                onPurge = {
                    router.confirm(QuetailAlert(title = uiStr(R.string.vtrash_purge_title, it.title), message = uiStr(R.string.vtrash_purge_body), confirmLabel = uiStr(R.string.s_8c0b37b6), destructive = true) {
                        AppGraph.scope.launch { VaultStore.purgeGenericTrash(listOf(it.entry())); tick++; router.showToast(uiStr(R.string.vtrash_purged)) }
                    })
                })
        }
        // 保险箱区：条数为 0 就整区不画。
        if (vaultCount > 0) {
            item("vh") {
                Row(Modifier.padding(horizontal = 4.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    QuetailSectionLabel(uiStr(R.string.s_0b34d73b))
                    Spacer(Modifier.width(8.dp))
                    Text(uiStr(R.string.vtrash_vault_count, vaultCount), color = c.faint, style = TextStyle(fontSize = 12.sp))
                }
            }
            if (st.unlocked) {
                for (r in vaultRows) item("v-${r.id}") {
                    TrashCard(QuetailIconPaths.lock, r.title, "${r.from} · ${whenText(r.deletedAtMs)}", r.leftDays,
                        onRestore = {
                            router.confirm(QuetailAlert(title = uiStr(R.string.vtrash_restore_title, r.title), message = when {
                                // 树形库整组回来（293 §八）；组根原来的上一层不在了，就落到最上层（tree 现算生效父节点）。
                                r.tree && r.descendants > 0 -> uiStr(R.string.vtrash_restore_tree, r.descendants)
                                r.tree -> uiStr(R.string.vtrash_restore_pos)
                                else -> uiStr(R.string.vtrash_restore_group)
                            }, confirmLabel = uiStr(R.string.s_dace87c2)) {
                                AppGraph.scope.launch { VaultStore.restoreTrash(r.vaultId, r.itemId) }
                            })
                        },
                        onPurge = {
                            router.confirm(QuetailAlert(title = uiStr(R.string.vtrash_purge_title, r.title), message = uiStr(R.string.vtrash_purge_vault_body),
                                confirmLabel = uiStr(R.string.s_8c0b37b6), destructive = true) {
                                AppGraph.scope.launch { VaultStore.purgeTrash(r.vaultId, r.itemId); router.showToast(uiStr(R.string.vtrash_purged)) }
                            })
                        })
                }
            } else {
                item("vLocked") {
                    QuetailCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            QuetailIconBlock(QuetailIconPaths.lock, block = 34.dp, icon = 17.dp)
                            Spacer(Modifier.width(QuetailDimens.sp3))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(uiStr(R.string.vtrash_locked_count, st.trashCount), color = c.text, style = TextStyle(fontSize = 14.5.sp, fontWeight = QuetailType.weight560))
                                Text(uiStr(R.string.s_b81e2523), color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp))
                            }
                            Text(uiStr(R.string.s_eb7cf7b7), color = c.orangeText, style = TextStyle(fontSize = 14.sp, fontWeight = QuetailType.weight560),
                                modifier = Modifier.heightIn(min = QuetailDimens.tapMin).clickable { router.go(Route.VaultHome) }.padding(top = 12.dp))
                        }
                    }
                }
            }
        }
        item("foot") { VaultNote(uiStr(R.string.vtrash_footer)) }
    }
}

/** 一张条目卡：图标块 + 标题 + 「来源 · 何时删除 · 还剩 N 天」（≤ 7 天转 warning —— 这一页唯一的紧迫信号）+ 两颗钮。 */
@Composable
private fun TrashCard(icon: String, title: String, meta: String, leftDays: Int, onRestore: () -> Unit, onPurge: () -> Unit) {
    val c = QuetailTheme.colors
    QuetailCard {
        Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QuetailIconBlock(icon, block = 34.dp, icon = 17.dp)
                Spacer(Modifier.width(QuetailDimens.sp3))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, color = c.text, style = QuetailType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(uiStr(R.string.vtrash_meta, meta, leftDays), color = if (leftDays <= 7) c.warningText else c.faint, style = TextStyle(fontSize = 12.5.sp), maxLines = 1)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuetailButton(uiStr(R.string.s_dace87c2), onRestore, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 44.dp)
                QuetailButton(uiStr(R.string.s_8c0b37b6), onPurge, Modifier.weight(1f), kind = QuetailButtonKind.DangerOutline, height = 44.dp)
            }
        }
    }
}

/** 清空：保险箱那一区要解锁后单独清 —— 不是界面上的取舍，是服务端确实碰不到那一区。 */
private fun askPurgeAll(genericCount: Int, vaultCount: Int, onDone: () -> Unit) {
    val body = if (vaultCount > 0) uiStr(R.string.vtrash_clear_body_mixed, genericCount, vaultCount)
    else uiStr(R.string.vtrash_clear_body, genericCount)
    AppGraph.router.confirm(QuetailAlert(title = uiStr(R.string.vtrash_clear_title), message = body, confirmLabel = uiStr(R.string.presence_clearOk), destructive = true) {
        AppGraph.scope.launch { VaultStore.purgeAllGenericTrash(); onDone(); AppGraph.router.showToast(uiStr(R.string.vtrash_cleared)) }
    })
}
