// 保险箱的工具页（iOS VaultToolViews.swift）：生成器、安全体检、分组、身份库、导入、创建、恢复、Secret Key、设置、改主密码，
// 外加自动填充说明页（iOS 那一页是填充面板的形态演示；Android 改成「去系统设置选 Quetail」的说明 + 一颗按钮）。
// 判断标准只有一条：**这台手机上做得到吗。** 做得到就做真的；做不到就给一个说清楚状况、并指出下一步在哪的承接页。
package com.geek.quetail.feature.vault

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.Brand
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailCard
import com.geek.quetail.designsystem.QuetailChoice
import com.geek.quetail.designsystem.QuetailChoiceItem
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailProgressBar
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSectionLabel
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.designsystem.settingSection
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.navigation.QuetailSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 设置页顶上那段说明（iOS QuetailSettingsPage 的 intro / footnote）。 */
@Composable
private fun Intro(text: String) {
    Text(text, color = QuetailTheme.colors.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp), modifier = Modifier.padding(horizontal = 4.dp))
}

// MARK: - 密码生成器（真做）

@Composable
internal fun VaultGenContent() {
    val c = QuetailTheme.colors
    var opts by remember { mutableStateOf(PasswordGen.Options()) }
    var value by rememberSaveable { mutableStateOf("") }
    fun regen() { value = PasswordGen.make(opts) }
    LaunchedEffect(Unit) { if (value.isEmpty()) regen() }
    QuetailScreen(title = uiStr(R.string.vault_gen_title), onBack = { AppGraph.router.back() }) {
        item("value") {
            VaultCardBox(padding = 16.dp) {
                // 不给系统文本选择：系统「复制」走的是普通剪贴板。复制只走敏感入口。
                Text(value, color = c.text, style = TextStyle(fontSize = 17.sp, lineHeight = 29.sp, fontFamily = FontFamily.Monospace))
                Spacer(Modifier.height(11.dp))
                val st = PasswordStrength.of(value)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuetailProgressBar(st.pct / 100f, strengthColor(st.level), Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(uiStr(R.string.vault_gen_strength, PasswordStrength.label(st.level)), color = strengthTextColor(st.level), style = TextStyle(fontSize = 11.5.sp, fontWeight = QuetailType.weight560))
                    Spacer(Modifier.width(8.dp))
                    Text(uiStr(R.string.vault_gen_regen), color = c.orangeText, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560),
                        modifier = Modifier.heightIn(min = QuetailDimens.tapMin).clickable { regen() }.padding(top = 13.dp))
                }
            }
        }
        item("len") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuetailFieldLabel(uiStr(R.string.vault_gen_length), Modifier.weight(1f))
                    Text("${opts.length}", color = c.text, style = TextStyle(fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = QuetailType.weight560))
                }
                Slider(opts.length.toFloat(), { opts = opts.copy(length = it.toInt()); regen() }, valueRange = 8f..40f, steps = 31,
                    colors = SliderDefaults.colors(thumbColor = c.orange, activeTrackColor = c.orange, inactiveTrackColor = c.track, activeTickColor = androidx.compose.ui.graphics.Color.Transparent, inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent))
            }
        }
        settingSection("opts", null, listOf(
            QuetailSettingRow(uiStr(R.string.vault_gen_upper), toggle = opts.upper, onToggle = { opts = opts.copy(upper = it); regen() }),
            QuetailSettingRow(uiStr(R.string.vault_gen_digit), toggle = opts.digit, onToggle = { opts = opts.copy(digit = it); regen() }),
            QuetailSettingRow(uiStr(R.string.vault_gen_symbol), toggle = opts.symbol, onToggle = { opts = opts.copy(symbol = it); regen() }),
            QuetailSettingRow(uiStr(R.string.vault_gen_noambig), toggle = opts.noAmbiguous, onToggle = { opts = opts.copy(noAmbiguous = it); regen() }),
        ))
        item("note") { VaultNote(uiStr(R.string.vault_gen_note)) }
        item("copy") {
            QuetailButton(uiStr(R.string.vault_gen_copy), { VaultClipboard.copySensitive(value); AppGraph.router.showToast(uiStr(R.string.vault_copied_clear)) }, Modifier.fillMaxWidth(), height = 52.dp)
        }
    }
}

// MARK: - 安全体检（真做，全在本机算）

@Composable
internal fun VaultCheckContent() {
    val st by VaultStore.state.collectAsState()
    val c = QuetailTheme.colors
    val audit = remember(st.items) { VaultAudit(st.items) }
    QuetailScreen(title = uiStr(R.string.vault_audit_title), onBack = { AppGraph.router.back() }) {
        item("score") {
            VaultCardBox(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VaultScoreRing(audit.score, 72.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(if (audit.total == 0) uiStr(R.string.vault_audit_clean) else uiStr(R.string.vault_audit_issues, audit.total), color = c.text, style = QuetailType.rowTitle)
                        Text(uiStr(R.string.vault_audit_count, st.items.size), color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp))
                    }
                }
            }
        }
        if (audit.groups.isEmpty()) item("ok") {
            VaultNote(if (st.items.isEmpty()) uiStr(R.string.vault_audit_empty) else uiStr(R.string.vault_audit_allgood), size = 13f)
        }
        for (g in audit.groups) item("g-${g.id}") {
            val (solid, ink) = when (g.tone) {
                VaultAudit.Tone.Danger -> c.danger to c.dangerText
                VaultAudit.Tone.Warning -> c.warning to c.warningText
                VaultAudit.Tone.Muted -> c.muted to c.muted
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuetailIcon(g.icon, solid, size = 14.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(VaultSeedNames.typeDisplay(g.name), color = ink, style = QuetailType.fieldLabel, modifier = Modifier.weight(1f))
                    Text(uiStr(R.string.vault_audit_group_count, g.findings.size), color = c.faint, style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace))
                }
                VaultRowsCard(rows = g.findings.map { f ->
                    @Composable {
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { AppGraph.router.go(Route.VaultRecord(f.item.id)) }.padding(horizontal = 13.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            VaultRecordIcon(null, f.item.title.take(1), side = 30.dp, corner = 9.dp)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(f.item.title, color = c.text, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560))
                                Text(f.why, color = c.faint, style = TextStyle(fontSize = 12.5.sp))
                            }
                            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 15.dp, strokeWidth = 2.2f)
                        }
                    }
                })
            }
        }
        item("tail") { VaultNote(uiStr(R.string.vault_audit_tail)) }
    }
}

// MARK: - 分组（只读 + 移动记录）/ 身份库（只读 + 切换）

@Composable
internal fun VaultGroupsContent() {
    val st by VaultStore.state.collectAsState()
    val faint = QuetailTheme.colors.faint
    QuetailScreen(title = uiStr(R.string.vault_groups_title), onBack = { AppGraph.router.back() }, refreshing = st.loading, onRefresh = { AppGraph.scope.launch { VaultStore.syncNow() } }) {
        item("intro") { Intro(uiStr(R.string.vault_groups_intro)) }
        settingSection("types", uiStr(R.string.vault_groups_count, st.types.size),
            if (st.types.isEmpty()) listOf(QuetailSettingRow(uiStr(R.string.vault_groups_empty), tint = faint))
            else st.types.map { t -> QuetailSettingRow(VaultSeedNames.typeDisplay(t.name), value = uiStr(R.string.vault_group_items, st.items.count { it.typeId == t.id })) },
            footer = uiStr(R.string.vault_groups_footer))
    }
}

@Composable
internal fun VaultProfilesContent() {
    val st by VaultStore.state.collectAsState()
    QuetailScreen(title = uiStr(R.string.vault_profiles_title), onBack = { AppGraph.router.back() }, refreshing = st.loading, onRefresh = { AppGraph.scope.launch { VaultStore.syncNow() } }) {
        item("intro") { Intro(uiStr(R.string.vault_profiles_intro)) }
        settingSection("vaults", uiStr(R.string.vault_profiles_count, st.vaults.size), st.vaults.map { v ->
            val cur = v.id == st.curVaultId
            QuetailSettingRow(v.name, sub = if (cur) uiStr(R.string.vault_profiles_current) else null, value = if (cur) uiStr(R.string.vault_profiles_inuse) else uiStr(R.string.vault_profiles_switch), chevron = !cur) {
                if (!cur) { VaultStore.switchVault(v.id); AppGraph.router.showToast(uiStr(R.string.vault_profiles_switched, v.name)) }
            }
        }, footer = uiStr(R.string.vault_profiles_footer))
    }
}

// MARK: - 导入 / 改主密码（如实说明）

@Composable
internal fun VaultImportContent() {
    QuetailScreen(title = uiStr(R.string.vault_import_title), onBack = { AppGraph.router.back() }) {
        item("intro") { Intro(uiStr(R.string.vault_import_intro)) }
        settingSection("how", uiStr(R.string.vault_howto_on_pc), listOf(
            QuetailSettingRow(uiStr(R.string.vault_import_step1)),
            QuetailSettingRow(uiStr(R.string.vault_import_step2)),
            QuetailSettingRow(uiStr(R.string.vault_import_step3)),
            QuetailSettingRow(uiStr(R.string.vault_import_step4)),
        ))
        item("foot") { VaultNote(uiStr(R.string.vault_import_tail)) }
    }
}

@Composable
internal fun VaultPwdContent() {
    QuetailScreen(title = uiStr(R.string.vault_pwd_title), onBack = { AppGraph.router.back() }) {
        item("intro") { Intro(uiStr(R.string.vault_pwd_intro)) }
        settingSection("how", uiStr(R.string.vault_howto_on_pc), listOf(
            QuetailSettingRow(uiStr(R.string.vault_pwd_step1)),
            QuetailSettingRow(uiStr(R.string.vault_pwd_step2)),
            QuetailSettingRow(uiStr(R.string.vault_pwd_step3)),
        ), footer = uiStr(R.string.vault_pwd_after_footer))
    }
}

// MARK: - 创建保险箱（本机建库）

@Composable
internal fun VaultCreateContent() {
    val c = QuetailTheme.colors
    val router = AppGraph.router
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var fail by remember { mutableStateOf("") }
    /** 建好之后的 Secret Key（只在这一屏的内存里）。 */
    var createdKey by remember { mutableStateOf<String?>(null) }
    var revealed by remember { mutableStateOf(false) }
    val canCreate = VaultAudit.graphemeCount(password) >= 6 && password == confirm && !busy
    QuetailScreen(title = uiStr(R.string.vault_create_title), onBack = { router.back() }) {
        val sk = createdKey
        if (sk != null) {
            item("kit") {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp5)) {
                    VaultNote(uiStr(R.string.vault_create_done_note), size = 12.5f)
                    KeyCard(sk, revealed, { revealed = !revealed })
                    QuetailButton(uiStr(R.string.vault_create_enter), { router.back() }, Modifier.fillMaxWidth(), height = 52.dp)
                }
            }
        } else {
            item("form") {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp4)) {
                    VaultNote(uiStr(R.string.vault_create_note, Brand.displayName), size = 12.5f)
                    QuetailFieldLabel(uiStr(R.string.vault_create_pwd_label))
                    VaultInput(password, { password = it }, placeholder = uiStr(R.string.vault_pwd_placeholder), password = true)
                    QuetailFieldLabel(uiStr(R.string.vault_create_confirm_label))
                    VaultInput(confirm, { confirm = it }, placeholder = uiStr(R.string.vault_create_confirm_label), password = true, error = confirm.isNotEmpty() && confirm != password)
                    if (fail.isNotEmpty()) Text(fail, color = c.dangerText, style = TextStyle(fontSize = 12.5.sp))
                    QuetailButton(if (busy) uiStr(R.string.vault_create_busy) else uiStr(R.string.vault_create_title), {
                        if (!canCreate) return@QuetailButton
                        busy = true; fail = ""
                        AppGraph.scope.launch {
                            // 派生 60 万轮 PBKDF2 要一两秒：在后台算（createLocal 内部切到 Default）。
                            val key = VaultStore.createLocal(password)
                            busy = false
                            if (key == null) { fail = if (VaultStore.s.recordExists) uiStr(R.string.vault_create_exists) else uiStr(R.string.vault_create_failed); return@launch }
                            VaultSession.markUnlocked()
                            password = ""; confirm = ""
                            createdKey = key
                            // 登着就马上推上云端；单机的等登录后自己推（pullRecord 看到本机 pending）。
                            if (!AppGraph.guard.locked.value) AppGraph.scope.launch { VaultStore.syncNow() }
                        }
                    }, Modifier.fillMaxWidth(), enabled = canCreate, height = 52.dp)
                }
            }
        }
    }
}

/** Secret Key 那张卡：遮住 / 显示 / 复制（走敏感剪贴板）。 */
@Composable
private fun KeyCard(sk: String, revealed: Boolean, onToggle: () -> Unit) {
    val c = QuetailTheme.colors
    VaultCardBox {
        Text(if (revealed) sk else "•".repeat(20), color = c.text, style = TextStyle(fontSize = 16.sp, lineHeight = 26.sp, fontFamily = FontFamily.Monospace, fontWeight = QuetailType.weight560))
        Spacer(Modifier.height(11.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuetailButton(if (revealed) uiStr(R.string.vault_mask) else uiStr(R.string.vault_reveal), onToggle, kind = QuetailButtonKind.Secondary, height = 40.dp)
            QuetailButton(uiStr(R.string.vault_copy), { VaultClipboard.copySensitive(sk); AppGraph.router.showToast(uiStr(R.string.vault_sk_copied)) }, kind = QuetailButtonKind.Secondary, height = 40.dp)
        }
    }
}

// MARK: - 用 Secret Key 恢复（真做）

/**
 * 格式只挡一下手滑（真正对不对靠解密结果说话）。⚠️ 这条正则照抄 iOS（VaultToolViews.swift:768），
 * 它描述的是 `A3-7KQP-…` 那种旧形制，和今天 `U1-XXXXX-…` 的 Secret Key 对不上 —— 输入真 SK 时会画红框和提示，
 * 但不挡按钮，照样能恢复。两端一起改之前不在这一端单独改（已在报告里列出）。
 */
private val skPattern = Regex("^[A-Za-z0-9]{2}(-[A-Za-z0-9]{4}){3}\\s+[A-Za-z0-9]{2}(-[A-Za-z0-9]{4}){3}$")

@Composable
internal fun VaultRecoverContent() {
    val st by VaultStore.state.collectAsState()
    val c = QuetailTheme.colors
    val router = AppGraph.router
    val ctx = LocalContext.current
    var key by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val looksValid = skPattern.matches(key.trim())
    QuetailScreen(title = uiStr(R.string.vault_restore_title), onBack = { router.back() }) {
        item("form") {
            Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp5)) {
                VaultNote(uiStr(R.string.vault_restore_note), size = 12.5f)
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    QuetailFieldLabel("Secret Key")
                    VaultInput(key, { key = it }, placeholder = "A3-7KQP-XM4T-9WZR B8-2LNV-6HDC-5FYJ", mono = true, fontSize = 14f, allCaps = true,
                        borderColor = if (key.isEmpty()) null else if (looksValid) c.orange else c.danger)
                    if (key.isNotEmpty() && !looksValid) Text(uiStr(R.string.vault_restore_format), color = c.dangerText, style = TextStyle(fontSize = 12.sp))
                    Text(uiStr(R.string.vault_restore_paste), color = c.orangeText, style = TextStyle(fontSize = 13.sp, fontWeight = QuetailType.weight560),
                        modifier = Modifier.heightIn(min = QuetailDimens.tapMin).clickable {
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.let { key = it }
                        }.padding(top = 13.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    QuetailFieldLabel(uiStr(R.string.vault_pwd_placeholder))
                    VaultInput(password, { password = it }, placeholder = uiStr(R.string.vault_restore_pwd), password = true, mono = true)
                }
                if (st.error.isNotEmpty()) Text(st.error, color = c.dangerText, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp))
                QuetailButton(if (st.loading) uiStr(R.string.vault_restore_busy) else uiStr(R.string.vault_restore_action), {
                    AppGraph.scope.launch {
                        VaultStore.unlock(password, key.trim())
                        if (VaultStore.s.unlocked) {
                            VaultSession.markUnlocked()
                            // 解锁要派生密钥 + 拉快照，好几秒；这期间人可能已经退出这一页 —— 只在眼前仍是恢复页时才退。
                            router.back(ifShowing = Route.VaultRecover)
                            router.showToast(uiStr(R.string.vault_restore_done))
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !st.loading, height = 52.dp)
                VaultNote(uiStr(R.string.vault_restore_tail))
            }
        }
    }
}

// MARK: - Secret Key 查看

@Composable
internal fun VaultKeyContent() {
    var revealed by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) { if (revealed) { delay(8_000); revealed = false } }
    val sk = remember { VaultKeychain.load() }
    QuetailScreen(title = "Secret Key", onBack = { AppGraph.router.back() }) {
        item("intro") { VaultNote(uiStr(R.string.vault_key_intro), size = 12.5f) }
        if (sk != null) {
            item("key") { KeyCard(sk, revealed, { revealed = !revealed; tick++ }) }
            item("note") { VaultNote(uiStr(R.string.vault_key_note)) }
        } else {
            item("none") {
                QuetailCard {
                    Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                        QuetailSectionLabel(uiStr(R.string.vault_key_none))
                        Text(uiStr(R.string.vault_key_none_body), color = QuetailTheme.colors.text, style = QuetailType.body)
                    }
                }
            }
        }
    }
}

// MARK: - 保险箱设置

@Composable
internal fun VaultSettingsContent() {
    val st by VaultStore.state.collectAsState()
    val se by VaultSession.state.collectAsState()
    val c = QuetailTheme.colors
    val router = AppGraph.router
    val name = VaultSession.biometryName
    /** 通用区的条数只有服务端知道；拉不到就先按只有保险箱那部分算（宁可少报也不报一个编出来的数）。 */
    var genericTrash by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { VaultStore.fetchTrash()?.let { genericTrash = it.items.size } }
    val trashN = genericTrash + st.trashCount
    val bioAvailable = VaultSession.biometryAvailable

    val lockRows = buildList {
        add(QuetailSettingRow(uiStr(R.string.vault_autolock), value = uiStr(R.string.vault_minutes, se.autoLockMinutes), chevron = true) {
            QuetailChoice.present(
                title = VaultLockNote.PICKER_TITLE,
                items = listOf(1, 5, 10, 30).map { m ->
                QuetailChoiceItem(uiStr(R.string.vault_minutes_choice, m), checked = se.autoLockMinutes == m) { VaultSession.setAutoLockMinutes(m) }
            },
            )
        })
        // Android 上「遮盖」落成 FLAG_SECURE：切走时任务切换器里看不到内容，也截不了屏。
        add(QuetailSettingRow(uiStr(R.string.vault_mask_toggle), sub = uiStr(R.string.vault_mask_sub), toggle = se.maskEnabled, onToggle = { VaultSession.setMaskEnabled(it) }))
        if (bioAvailable) {
            val on = se.faceIDEnabled && se.hasBiometricCredential
            add(QuetailSettingRow(
                // 标题与副标题是设计侧 199 答复第 13 条定稿
                uiStr(R.string.vault_bio_unlock, name),
                sub = uiStr(R.string.vault_bio_sub),
                toggle = on,
                onToggle = {
                    when {
                        on -> { VaultSession.disableBiometry(); router.showToast(uiStr(R.string.vault_bio_off)) }
                        // 没解锁就没法验主密码对不对（校验值在 record 里）。
                        !st.unlocked -> router.showToast(uiStr(R.string.vault_bio_needunlock))
                        else -> presentPasswordConfirm()
                    }
                },
            ))
        } else {
            // 不可用时不给一个点不动的开关，直接说明为什么。
            add(QuetailSettingRow(uiStr(R.string.vault_bio_unlock, name), sub = uiStr(R.string.vault_bio_none), value = uiStr(R.string.vault_go_settings), tint = c.faint, chevron = true) {
                runCatching { AppGraph.context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
        }
        if (se.hasBiometricCredential) add(QuetailSettingRow(uiStr(R.string.vault_forget_pwd), tint = c.danger) {
            VaultSession.forgetPassword(); router.showToast(uiStr(R.string.vault_forget_done))
        })
        add(QuetailSettingRow(uiStr(R.string.vault_lock_now), tint = c.orange) {
            VaultStore.lock()
            // 主动上锁这一档不自动刷 —— 刚锁完就弹识别面板等于没锁。
            VaultSession.markManualLock()
            router.back()
            router.showToast(uiStr(R.string.vault_locked_toast))
        })
    }

    QuetailScreen(
        title = uiStr(R.string.vault_settings_title), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = {
            AppGraph.scope.launch {
                refreshing = true
                VaultStore.syncNow()
                VaultStore.fetchTrash()?.let { genericTrash = it.items.size }
                refreshing = false
            }
        },
    ) {
        settingSection("lock", uiStr(R.string.vault_section_lock), lockRows, footer = VaultLockNote.SETTINGS_FOOTER)
        settingSection("org", uiStr(R.string.vault_section_org), listOf(
            QuetailSettingRow(uiStr(R.string.vault_groups_title), value = uiStr(R.string.vault_count_ge, st.types.size), chevron = true) { router.go(Route.VaultGroups) },
            QuetailSettingRow(uiStr(R.string.vault_profiles_title), value = uiStr(R.string.vault_count_ge2, st.vaults.size), chevron = true) { router.go(Route.VaultProfiles) },
            QuetailSettingRow(uiStr(R.string.vault_trash), value = if (trashN > 0) uiStr(R.string.vault_trash_count, trashN) else uiStr(R.string.vault_none), chevron = true) { router.go(Route.VaultTrash) },
        ))
        settingSection("pwd", uiStr(R.string.vault_section_pwd), listOf(
            QuetailSettingRow(uiStr(R.string.vault_pwd_title), sub = uiStr(R.string.vault_pc_only), chevron = true) { router.go(Route.VaultPwd) },
            QuetailSettingRow(uiStr(R.string.vault_view_sk), chevron = true) { router.go(Route.VaultKey) },
        ), footer = uiStr(R.string.vault_pwd_never_saved))
        settingSection("io", uiStr(R.string.vault_section_io), listOf(
            QuetailSettingRow(uiStr(R.string.vault_import_row), sub = uiStr(R.string.vault_import_sub), chevron = true) { router.go(Route.VaultImport) },
        ), footer = uiStr(R.string.vault_io_footer))
        settingSection("fill", uiStr(R.string.vault_section_fill), listOf(
            QuetailSettingRow(uiStr(R.string.vault_autofill_row), sub = uiStr(R.string.vault_autofill_sub), chevron = true) { router.go(Route.VaultAutofill) },
        ), footer = uiStr(R.string.vault_fill_footer))
        settingSection("sync", uiStr(R.string.vault_section_sync), listOf(
            QuetailSettingRow(if (st.loading) uiStr(R.string.vault_syncing) else uiStr(R.string.vault_sync_now), value = if (st.pendingPush) uiStr(R.string.vault_pending_push) else null, tint = c.orange) {
                AppGraph.scope.launch {
                    VaultStore.syncNow()
                    val now = VaultStore.s
                    router.showToast(if (now.syncProblem.isNotEmpty()) uiStr(R.string.vault_push_failed) else if (now.pendingPush) uiStr(R.string.vault_push_waiting) else uiStr(R.string.vault_synced))
                }
            },
            QuetailSettingRow(uiStr(R.string.vault_forget_local), sub = uiStr(R.string.vault_forget_local_sub), tint = c.danger) {
                router.confirm(QuetailAlert(
                    title = uiStr(R.string.vault_forget_title),
                    message = uiStr(R.string.vault_forget_body),
                    confirmLabel = uiStr(R.string.vault_forget_action), destructive = true,
                ) {
                    VaultStore.forgetLocalData()
                    VaultSession.forgetPassword()
                    router.back()
                    router.showToast(uiStr(R.string.vault_forget_toast))
                })
            },
        ), footer = if (st.offline) uiStr(R.string.vault_sync_footer_offline)
        else uiStr(R.string.vault_sync_footer))
    }
}

/**
 * 开启生物识别时的主密码确认面板：**先验主密码**（证明是保险箱主人），**再验生物识别**（证明人在跟前），两关都过才写入。
 * iOS 是页面上的浮层；Android 放进底部面板（Router 的确认弹窗里放不下输入框）。
 */
private fun presentPasswordConfirm() {
    // quetail-android#45：密码也是输入 —— 正在输被一把返回关掉照样恼火。
    val hold = androidx.compose.runtime.mutableStateOf("")
    AppGraph.router.present(QuetailSheet("vault-bio-confirm", isDirty = { hold.value.isNotEmpty() }) { dismiss ->
        val c = QuetailTheme.colors
        val name = VaultSession.biometryName
        var pwd by hold
        var err by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        VaultFrame {
            Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text(uiStr(R.string.vault_verify_title), color = c.text, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
                Text(uiStr(R.string.vault_verify_body, name), color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp))
                VaultInput(pwd, { pwd = it }, placeholder = uiStr(R.string.vault_pwd_placeholder), password = true, mono = true, center = true, height = 48.dp, onCard = false, error = err.isNotEmpty())
                if (err.isNotEmpty()) Text(err, color = c.dangerText, style = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    QuetailButton(uiStr(R.string.common_cancel2), dismiss, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 44.dp)
                    QuetailButton(if (busy) uiStr(R.string.vault_verifying) else uiStr(R.string.vault_continue), {
                        val act = VaultHostActivity.current ?: return@QuetailButton
                        busy = true; err = ""
                        VaultSession.enableBiometry(act, pwd) { e ->
                            busy = false
                            if (e != null) err = e else { dismiss(); AppGraph.router.showToast(uiStr(R.string.vault_bio_enabled, name)) }
                        }
                    }, Modifier.weight(1f), enabled = !busy && pwd.isNotEmpty(), height = 44.dp)
                }
            }
        }
    })
}

// MARK: - 自动填充说明页

/**
 * iOS 这一页是「系统填充面板长什么样」的形态演示 + 一颗「去系统设置启用」。Android 的自动填充服务要用户在
 * 系统设置里选成「自动填充服务」才生效：这一页说清楚它做什么、显示当前是不是已经选了 Quetail，并给一颗直达系统设置的按钮
 * （`Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE`）。
 */
@Composable
internal fun VaultAutofillContent() {
    val ctx = LocalContext.current
    val c = QuetailTheme.colors
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    // 从系统设置回来时重查一次。
    LifecycleResumeEffect(Unit) {
        enabled = runCatching { ctx.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() }.getOrNull()
        onPauseOrDispose { }
    }
    QuetailScreen(title = uiStr(R.string.vault_autofill_title), onBack = { AppGraph.router.back() }) {
        item("status") {
            VaultCardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(Modifier.size(34.dp).clip(RoundedCornerShape(QuetailDimens.radiusControl)).background(if (enabled == true) c.successSoft else c.chip),
                        contentAlignment = Alignment.Center) {
                        QuetailIcon(if (enabled == true) QuetailIconPaths.shieldCheck else QuetailIconPaths.key, if (enabled == true) c.success else c.muted, size = 17.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(when (enabled) { null -> uiStr(R.string.vault_af_checking); true -> uiStr(R.string.vault_af_on, Brand.displayName); false -> uiStr(R.string.vault_af_off, Brand.displayName) },
                        color = c.text, style = QuetailType.rowTitle)
                }
            }
        }
        item("btn") {
            QuetailButton(if (enabled == true) uiStr(R.string.vault_af_open) else uiStr(R.string.vault_af_enable), {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).setData(Uri.parse("package:" + ctx.packageName)))
                }.onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
            }, Modifier.fillMaxWidth(), height = 52.dp, external = true)
        }
        settingSection("how", uiStr(R.string.vault_af_how), listOf(
            QuetailSettingRow(uiStr(R.string.vault_af_step1), sub = uiStr(R.string.vault_af_step1sub, Brand.displayName)),
            QuetailSettingRow(uiStr(R.string.vault_af_step2), sub = uiStr(R.string.vault_af_step2sub)),
            QuetailSettingRow(uiStr(R.string.vault_af_step3), sub = uiStr(R.string.vault_af_step3sub)),
        ), footer = uiStr(R.string.vault_af_footer, Brand.displayName), footerTone = null)
        item("tail") { VaultNote(uiStr(R.string.vault_af_tail, Brand.displayName)) }
    }
}

