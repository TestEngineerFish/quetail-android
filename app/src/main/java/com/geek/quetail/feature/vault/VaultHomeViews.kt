// 保险箱 · 首页（上锁 / 解锁）—— 照抄 iOS VaultViews.swift:19-1096 `QuetailVaultHomeView`。
package com.geek.quetail.feature.vault

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.app.Brand
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailChoice
import com.geek.quetail.designsystem.QuetailChoiceItem
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailEmptyState
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailFilterChips
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailNotice
import com.geek.quetail.designsystem.QuetailRevealSwipeRow
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSearchField
import com.geek.quetail.designsystem.QuetailStripAction
import com.geek.quetail.designsystem.QuetailSwipeAction
import com.geek.quetail.designsystem.QuetailTagPill
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTopBarIcon
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.designsystem.QuetailExtraIcons
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun VaultHomeContent() {
    val st by VaultStore.state.collectAsState()
    val se by VaultSession.state.collectAsState()
    val locked = !st.unlocked || se.softLocked
    val router = AppGraph.router
    val activity = LocalContext.current.findFragmentActivity()

    var password by rememberSaveable { mutableStateOf("") }
    var secretKey by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    /** "" 全部 / "fav" 收藏 / typeId */
    var cat by rememberSaveable { mutableStateOf("") }
    var wrongPasswordCount by remember { mutableIntStateOf(0) }
    /** 条幅这一次关掉了没有（「×」）。**只活在这一次进保险箱里**；「不再提示」是另一件事，落在会话上。 */
    var noteClosed by remember { mutableStateOf(false) }
    val pwFocus = remember { FocusRequester() }

    // 首页出现就拉一次（解锁态下 pullRecord 自己转去 refreshUnlocked）。
    LaunchedEffect(Unit) { VaultStore.pullRecord() }
    // 离开页面就把「这一趟已经自动识别过」的标记清掉。
    OnLeave { VaultSession.resetVisit() }

    fun startScan() {
        val act = activity ?: return
        if (VaultSession.s.softLocked) {
            VaultSession.scanForSoftUnlock(act)
        } else {
            if (!VaultSession.s.hasBiometricCredential) {
                router.showToast(uiStr(R.string.vaulth_bio_noton, VaultSession.biometryName)); return
            }
            VaultSession.scanForPassword(act) { pw ->
                AppGraph.scope.launch {
                    VaultStore.unlock(pw, "")
                    if (VaultStore.s.unlocked) {
                        VaultSession.markUnlocked()
                        router.showToast(uiStr(R.string.vaulth_unlocked))
                    }
                }
            }
        }
    }

    // 进页面自动刷一次：延迟 420ms 再发起，让转场先走完。上锁状态是异步变的，所以盯着 locked 判。
    LaunchedEffect(locked) {
        if (locked) noteClosed = false
        if (!VaultSession.shouldAutoScan(st.unlocked)) return@LaunchedEffect
        delay(420)
        val now = VaultStore.s
        if ((!now.unlocked || VaultSession.s.softLocked) && VaultSession.s.faceState == FaceState.Idle) startScan()
    }

    fun tapFaceIcon() {
        if (VaultSession.s.faceState == FaceState.Scanning) return
        if (!VaultSession.s.faceIDEnabled) { router.showToast(uiStr(R.string.vaulth_bio_off, VaultSession.biometryName)); return }
        if (!VaultSession.biometryAvailable) { router.showToast(uiStr(R.string.vaulth_bio_none)); return }
        startScan()
    }

    fun submitPassword() {
        val attempted = password
        AppGraph.scope.launch {
            VaultStore.unlock(attempted, secretKey)
            if (VaultStore.s.unlocked) {
                password = ""; secretKey = ""
                VaultSession.markUnlocked()
                offerBiometryIfFirstTime(attempted)
            } else wrongPasswordCount++
        }
    }

    val c = QuetailTheme.colors
    if (locked) {
        QuetailScreen(title = uiStr(R.string.vaulth_title), onBack = { router.back() }) {
            item("locked") {
                LockedBody(
                    st, se, password, { password = it }, secretKey, { secretKey = it }, pwFocus, wrongPasswordCount,
                    onFace = ::tapFaceIcon, onRetryFace = ::startScan, onSubmit = ::submitPassword,
                    onSoftUnlock = { activity?.let { VaultSession.scanForSoftUnlock(it) } },
                    onClearError = { password = ""; VaultStore.clearError(); runCatching { pwFocus.requestFocus() } },
                )
            }
        }
        return
    }

    // 树形（fmt 3）的库走逐层推入那一套（设计侧 293 §九）。
    if (st.tree != null) { VaultTreeHomeContent(st, noteClosed) { noteClosed = true }; return }

    val audit = remember(st.items) { VaultAudit(st.items) }
    val q = query.trim().lowercase()
    val rows = st.items.filter { it ->
        if (cat == "fav" && it.favorite != true) return@filter false
        if (cat.isNotEmpty() && cat != "fav" && it.typeId != cat) return@filter false
        if (q.isEmpty()) true else it.searchHaystack.joinToString(" ").lowercase().contains(q)
    }
    // 分组那一套 UI 画不画：画布版没有分组；过渡期只要还有一条旧记录就照旧画。
    val showsGroups = st.types.isNotEmpty() && st.items.any { !it.isCanvas }
    val groups = buildList {
        val favs = rows.filter { it.favorite == true }
        if (cat.isEmpty() && favs.isNotEmpty()) add(Triple("fav", uiStr(R.string.vaulth_fav), favs))
        if (!showsGroups) {
            val rest = if (cat.isEmpty()) rows.filter { it.favorite != true } else rows
            if (rest.isNotEmpty()) add(Triple("_all", uiStr(R.string.vaulth_records), rest))
        } else {
            for (t in st.types) rows.filter { !it.isCanvas && it.typeId == t.id }.takeIf { it.isNotEmpty() }?.let { add(Triple(t.id, VaultSeedNames.typeDisplay(t.name), it)) }
            val known = st.types.map { it.id }.toSet()
            rows.filter { !it.isCanvas && it.typeId !in known }.takeIf { it.isNotEmpty() }?.let { add(Triple("_orphan", uiStr(R.string.vaulth_ungrouped), it)) }
            rows.filter { it.isCanvas }.takeIf { it.isNotEmpty() }?.let { add(Triple("_canvas", uiStr(R.string.vaulth_records), it)) }
        }
    }
    fun typeName(id: String) = st.types.firstOrNull { it.id == id }?.let { VaultSeedNames.typeDisplay(it.name) } ?: uiStr(R.string.vaulth_ungrouped)
    val isFiltered = query.isNotBlank() || cat.isNotEmpty()
    val signedOut by com.geek.quetail.app.AppGraph.guard.locked.collectAsState()

    QuetailScreen(
        title = uiStr(R.string.vaulth_title),
        onBack = { router.back() },
        refreshing = st.loading,
        onRefresh = { AppGraph.scope.launch { VaultStore.syncNow() } },
        actions = {
            QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.vaulth_new), { router.go(Route.VaultEdit(null)) }, tint = c.orange)
            QuetailTopBarIcon(QuetailExtraIcons.more, uiStr(R.string.vaulth_more), { presentMoreSheet(audit) }, tint = c.orange)
        },
    ) {
        if (VaultLockNote.shows(se.autoLockMinutes, noteClosed, se.lockNoteSilenced)) {
            item("note") { UnlockedNote(se.autoLockMinutes, onSilence = { VaultSession.silenceLockNote() }, onClose = { noteClosed = true }) }
        }
        // 未登录（单机）时本机这份就是全部数据：「离线 / 连上网会补推」都不成立，不画；syncProblem 照旧画。
        // 迁移自检没过时库还是 fmt 2，条幅挂在这一套首页上（296 §三第 2 条）。
        if (st.migrateFailed) item("migrateFailed") { VaultMigrateFailedBanner() }
        if (st.upgradeRequired) item("upgrade") { VaultUpgradeBanner() }
        if ((st.offline && !signedOut) || st.syncProblem.isNotEmpty()) item("offline") { OfflineNote(st) }
        item("profile") { ProfileCard(st) { switchProfile(st) { cat = "" } } }
        item("search") { QuetailSearchField(query, { query = it }, placeholder = uiStr(R.string.vaulth_search)) }
        item("cats") {
            QuetailFilterChips {
                QuetailTagPill(uiStr(R.string.vaulth_all), cat == "", { cat = "" }, count = st.items.size)
                QuetailTagPill(uiStr(R.string.vaulth_fav), cat == "fav", { cat = "fav" }, count = st.items.count { it.favorite == true })
                for (t in st.types) QuetailTagPill(VaultSeedNames.typeDisplay(t.name), cat == t.id, { cat = t.id }, count = st.items.count { it.typeId == t.id })
            }
        }
        item("check") { CheckupLine(audit) }
        if (rows.isEmpty()) {
            item("empty") {
                val qt = query.trim()
                val title = if (qt.isNotEmpty()) uiStr(R.string.vaulth_no_match, qt) else if (st.items.isEmpty()) uiStr(R.string.vaulth_empty) else uiStr(R.string.vaulth_group_empty)
                val hint = if (qt.isEmpty()) uiStr(R.string.vaulth_empty_hint) else uiStr(R.string.vaulth_search_hint)
                if (isFiltered) QuetailEmptyState(QuetailIconPaths.filter, title, hint = hint, action = uiStr(R.string.vaulth_clear_filter), onAction = { query = ""; cat = "" })
                else QuetailEmptyState(QuetailIconPaths.lockKeyhole, title, hint = hint, action = uiStr(R.string.vaulth_add_new), onAction = { router.go(Route.VaultEdit(null)) })
            }
        } else {
            for ((gid, name, items) in groups) {
                item("h-$gid") {
                    Row(Modifier.padding(horizontal = 4.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        QuetailFieldLabel(name, Modifier.weight(1f))
                        Text(uiStr(R.string.vaulth_count, items.size), color = c.faint, style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace))
                    }
                }
                for (it in items) item("r-$gid-${it.id}") {
                    RecordRow(it, showsGroups, typeName(it.typeId), query)
                }
            }
        }
    }
}

/** 页面里清掉错误卡（「重新输入」）。 */
internal fun VaultStore.clearError() = run { setErrorForUi("") }

// MARK: - 上锁态

@Composable
private fun LockedBody(
    st: VaultState, se: VaultSessionState,
    password: String, onPassword: (String) -> Unit, secretKey: String, onSecretKey: (String) -> Unit,
    pwFocus: FocusRequester, wrongCount: Int,
    onFace: () -> Unit, onRetryFace: () -> Unit, onSubmit: () -> Unit, onSoftUnlock: () -> Unit, onClearError: () -> Unit,
) {
    val c = QuetailTheme.colors
    val router = AppGraph.router
    val name = VaultSession.biometryName
    // 软锁只要验身份，不需要存过主密码；硬锁必须有存好的凭证。
    val faceUsable = VaultSession.biometryAvailable && se.faceIDEnabled && (se.hasBiometricCredential || se.softLocked)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FaceIconArea(se.faceState, faceUsable, name, onFace)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val title = when (se.faceState) {
                FaceState.Scanning -> uiStr(R.string.vaulth_scanning)
                FaceState.Failed -> uiStr(R.string.vaulth_face_failed, name)
                FaceState.Idle -> VaultLockNote.LOCKED_TITLE
            }
            val sub = when (se.faceState) {
                // 不写「看一下屏幕」：指纹机上不成立（设计侧 199 答复第 13 条）
                FaceState.Scanning -> uiStr(R.string.vaulth_face_hint)
                FaceState.Failed -> uiStr(R.string.vaulth_face_failed_hint)
                FaceState.Idle -> when {
                    se.softLocked -> VaultLockNote.lockedLine(se.autoLockMinutes)
                    !se.faceIDEnabled -> uiStr(R.string.vaulth_bio_off_hint, name)
                    se.hasBiometricCredential -> uiStr(R.string.vaulth_bio_cred_hint, name)
                    else -> uiStr(R.string.vaulth_pwd_hint)
                }
            }
            Text(title, color = c.text, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold))
            Text(sub, color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 21.sp), textAlign = TextAlign.Center)
        }
        if (!se.softLocked) {
            VaultInput(password, onPassword, Modifier.focusRequester(pwFocus), placeholder = uiStr(R.string.vaulth_pwd), password = true, mono = true, center = true,
                error = st.error.isNotEmpty(), imeDone = onSubmit)
            // 本机第一次解锁要 Secret Key（电脑端 Emergency Kit 里那串）。存过就不再问。
            if (!st.hasSecretKey) {
                VaultInput(secretKey, onSecretKey, placeholder = uiStr(R.string.vaulth_sk), mono = true, fontSize = 14f, allCaps = true)
            }
        }
        val f = se.faceFailure
        if (f != null && se.faceState == FaceState.Failed) FaceErrorCard(name, f, onRetryFace) {
            VaultSession.preferPassword(); runCatching { pwFocus.requestFocus() }
        }
        if (st.error.isNotEmpty()) ErrorCard(st.error, wrongCount, onClearError)
        if (se.softLocked) {
            QuetailButton(uiStr(R.string.vaulth_unlock), onSoftUnlock, Modifier.fillMaxWidth(), height = 52.dp)
            QuetailButton(uiStr(R.string.vaulth_use_pwd), { VaultStore.lock(); VaultSession.markManualLock() }, Modifier.fillMaxWidth(), kind = QuetailButtonKind.Secondary)
        } else {
            QuetailButton(if (st.loading) uiStr(R.string.vaulth_unlocking) else uiStr(R.string.vaulth_unlock), onSubmit, Modifier.fillMaxWidth(), enabled = !st.loading, height = 52.dp)
            // 用不了就不摆这颗按钮 —— 摆一个点了只会弹「已关掉」的按钮比不摆更糟。
            if (faceUsable) {
                val label = when (se.faceState) { FaceState.Scanning -> uiStr(R.string.vaulth_scanning); FaceState.Failed -> uiStr(R.string.vaulth_retry_face); FaceState.Idle -> uiStr(R.string.vaulth_bio_unlock, name) }
                Box(Modifier.heightIn(min = QuetailDimens.tapMin).clickable(enabled = se.faceState != FaceState.Scanning, role = Role.Button, onClick = onFace), contentAlignment = Alignment.Center) {
                    Text(label, color = if (se.faceState == FaceState.Scanning) c.faint else c.orangeText, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560))
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 4.dp)) {
            VaultLinkText(uiStr(R.string.vaulth_newdevice)) { router.go(Route.VaultRecover) }
            VaultLinkText(uiStr(R.string.vaulth_create_link)) { router.go(Route.VaultCreate) }
        }
    }
}

/** 识别图标区：96 / 圆角 26，56 的识别图标。scanning 时呼吸 + 一条扫描线上下走 —— 看起来在动的东西必须真的在动。 */
@Composable
private fun FaceIconArea(state: FaceState, usable: Boolean, name: String, onTap: () -> Unit) {
    val c = QuetailTheme.colors
    val scanning = state == FaceState.Scanning
    val failed = state == FaceState.Failed
    val bg by animateColorAsState(if (scanning) c.orangeSoft else if (failed) c.warningSoft else c.chip, tween(200), label = "fbg")
    val fg = if (scanning) c.orange else if (failed) c.warning else c.faint
    val t = rememberInfiniteTransition(label = "breath")
    val breath by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val line by t.animateFloat(-18f, 18f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "l")
    Box(
        Modifier.size(96.dp).clip(RoundedCornerShape(26.dp)).background(bg).clickable(role = Role.Button, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        // 刷脸走不通时画一把锁 —— 画了识别图标就是在暗示「点我能刷」。
        QuetailIcon(
            if (usable) QuetailIconPaths.faceId else QuetailIconPaths.lock, fg, size = 56.dp, strokeWidth = 1.4f,
            modifier = if (scanning) Modifier.alpha(0.55f + 0.45f * breath).scale(0.97f + 0.06f * breath) else Modifier,
            contentDescription = if (!usable) uiStr(R.string.vaulth_locked) else if (failed) uiStr(R.string.vaulth_retry_face) else uiStr(R.string.vaulth_bio_unlock2, name),
        )
        if (scanning) {
            Box(Modifier.offset(y = line.dp).padding(horizontal = 22.dp).fillMaxWidth().height(2.dp).alpha(0.7f).clip(RoundedCornerShape(1.dp)).background(c.orange))
        }
    }
}

/** 生物识别未通过（琥珀）。三段式。 */
@Composable
private fun FaceErrorCard(name: String, f: VaultBiometricStore.Failure, onRetry: () -> Unit, onPassword: () -> Unit) {
    val c = QuetailTheme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusCard)).background(c.warningSoft).padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 14.dp, strokeWidth = 2.1f)
            Spacer(Modifier.width(7.dp))
            Text(f.title(name), color = c.warningText, style = TextStyle(fontSize = 14.5.sp, fontWeight = QuetailType.weight560))
        }
        Text(f.message(name), color = c.warningText, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            QuetailButton(uiStr(R.string.vaulth_retry), onRetry, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 40.dp)
            QuetailButton(uiStr(R.string.vaulth_unlock_pwd), onPassword, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 40.dp)
        }
    }
}

/** 这条错误是「服务端不认这台手机的登录」（401 / 403 那句）。 */
private fun isLoginProblem(why: String) = why.contains(uiStr(R.string.vh_login))

/** 这条错误是「连接 / 令牌」还是「密码」：两类问题下一步要做的事完全不同，给错按钮比不给更糟。 */
private fun isConnectionProblem(why: String): Boolean =
    isLoginProblem(why) || listOf(uiStr(R.string.vh_token), uiStr(R.string.account_server), uiStr(R.string.vh_unreachable), uiStr(R.string.reminder_place_address), uiStr(R.string.vh_sync_api)).any { why.contains(it) }

/** 主密码错误 / 连接问题（砖红）。第三段按问题类型给不同按钮；连错 3 次改提示 SK 恢复。 */
@Composable
private fun ErrorCard(why: String, wrongCount: Int, onClear: () -> Unit) {
    val c = QuetailTheme.colors
    val router = AppGraph.router
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusCard)).background(c.dangerSoft).padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuetailIcon(QuetailIconPaths.xCircle, c.dangerText, size = 15.dp, strokeWidth = 2.1f)
            Spacer(Modifier.width(7.dp))
            Text(uiStr(R.string.vaulth_unlock_failed), color = c.dangerText, style = TextStyle(fontSize = 14.5.sp, fontWeight = QuetailType.weight560))
        }
        Text(
            if (wrongCount >= 3 && !isConnectionProblem(why)) uiStr(R.string.vaulth_wrong_count, wrongCount, Brand.displayName) else why,
            color = c.dangerText, style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            when {
                isLoginProblem(why) -> {
                    QuetailButton(stringResource(R.string.vault_goAccount), { router.go(Route.SetAccount) }, Modifier.weight(1f), height = 40.dp)
                    QuetailButton(uiStr(R.string.vaulth_reenter), onClear, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 40.dp)
                }
                isConnectionProblem(why) -> {
                    QuetailButton(uiStr(R.string.vaulth_go_conn), { router.go(Route.SetConn) }, Modifier.weight(1f), height = 40.dp)
                    QuetailButton(uiStr(R.string.vaulth_reenter), onClear, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 40.dp)
                }
                else -> {
                    QuetailButton(uiStr(R.string.vaulth_reenter), onClear, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 40.dp)
                    QuetailButton(uiStr(R.string.vaulth_restore), { router.go(Route.VaultRecover) }, Modifier.weight(1f), kind = QuetailButtonKind.Secondary, height = 40.dp)
                }
            }
        }
    }
}

/**
 * 第一次用主密码解锁成功后，问一句要不要开生物识别（sam 2026-10-16）。答应 → 走和设置里那个开关同一条 enableBiometry
 * （当场验主密码 + 刷一次，两关都过才存）；不要 → 说一句以后在哪儿开。问过一次就不再问。
 */
private fun offerBiometryIfFirstTime(password: String) {
    val sp = VaultPrefs.sp
    if (!VaultSession.biometryAvailable || VaultSession.s.hasBiometricCredential || sp.getBoolean(VaultPrefs.FACE_ID_OFFERED, false)) return
    sp.edit().putBoolean(VaultPrefs.FACE_ID_OFFERED, true).apply()
    val name = VaultSession.biometryName
    val router = AppGraph.router
    router.confirm(QuetailAlert(
        title = uiStr(R.string.vaulth_bio_ask_title, name),
        message = uiStr(R.string.vaulth_bio_ask_body, name),
        confirmLabel = uiStr(R.string.vaulth_turn_on), cancelLabel = uiStr(R.string.vaulth_not_now),
        onCancel = { QuetailNotice.present(uiStr(R.string.vaulth_later_title), uiStr(R.string.vaulth_later_body, name)) },
    ) {
        val act = VaultHostActivity.current ?: return@QuetailAlert
        VaultSession.enableBiometry(act, password) { err -> router.showToast(err ?: uiStr(R.string.vaulth_bio_on, name)) }
    })
}

// MARK: - 解锁态

/**
 * 自动锁定那条**条幅**（设计侧 214 §一）：内容区第一张卡，不自动消失；「×」= 这一次关掉，「不再提示」= 以后不出。
 * 文案与 PC 那一句逐字同源（[VaultLockNote.text]）。
 */
@Composable
internal fun UnlockedNote(minutes: Int, onSilence: () -> Unit, onClose: () -> Unit) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, (if (c.isDark) androidx.compose.ui.graphics.Color.Transparent else c.border), shape).padding(start = 13.dp, top = 11.dp, bottom = 3.dp), verticalAlignment = Alignment.Top) {
        QuetailIcon(QuetailIconPaths.info, c.faint, size = 15.dp, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(VaultLockNote.text(minutes), color = c.muted, style = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp))
            Box(Modifier.heightIn(min = QuetailDimens.tapMin).clickable(role = Role.Button, onClick = onSilence), contentAlignment = Alignment.CenterStart) {
                Text(uiStr(R.string.vaulth_no_more), color = c.orangeText, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560))
            }
        }
        Box(Modifier.size(QuetailDimens.tapMin).clickable(role = Role.Button, onClick = onClose), contentAlignment = Alignment.Center) {
            QuetailIcon(QuetailIconPaths.x, c.faint, size = 15.dp, strokeWidth = 2f, contentDescription = uiStr(R.string.vaulth_close))
        }
    }
}

/** 离线 / 没推上去的提示。syncProblem 优先：它是「连着网也推不上去」的那几种，说成「离线」就给错了下一步。 */
@Composable
internal fun OfflineNote(st: VaultState) {
    val c = QuetailTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusControl)).background(c.warningSoft).padding(start = QuetailDimens.sp4, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.Top) {
        QuetailIcon(QuetailIconPaths.alertTriangle, c.warningText, size = 15.dp, strokeWidth = 2f, modifier = Modifier.padding(top = 1.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                if (st.syncProblem.isNotEmpty()) uiStr(R.string.vaulth_unsynced) else if (st.pendingPush) uiStr(R.string.vaulth_offline_unsynced) else uiStr(R.string.vaulth_offline_cache),
                color = c.warningText, style = TextStyle(fontSize = 12.5.sp, fontWeight = QuetailType.weight560),
            )
            Text(
                if (st.syncProblem.isNotEmpty()) st.syncProblem else if (st.pendingPush) uiStr(R.string.vaulth_pending_body) else uiStr(R.string.vaulth_offline_body),
                color = c.warningText, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            )
        }
        when (VaultSyncRules.retryAction(st.needsReunlock)) {
            VaultSyncRules.RetryAction.SyncNow -> QuetailStripAction(uiStr(R.string.vaulth_retry_sync), c.warningText, { AppGraph.scope.launch { VaultStore.syncNow() } })
            VaultSyncRules.RetryAction.Relock -> QuetailStripAction(uiStr(R.string.vaulth_relock), c.warningText, { confirmRelock() })
        }
    }
}

/**
 * 「锁定并重新解锁」先过一道确认（quetail-ios#28）：这批没推上去的改动是旧主密码加的密，换成新主密码之后带不过去。
 * 没有待推改动时不问。
 */
private fun confirmRelock() {
    if (!VaultStore.s.pendingPush) { VaultStore.relockForNewKey(); return }
    AppGraph.router.confirm(QuetailAlert(
        title = uiStr(R.string.vaulth_relock_title),
        message = uiStr(R.string.vaulth_relock_body),
        confirmLabel = uiStr(R.string.vaulth_lock), destructive = true,
    ) { VaultStore.relockForNewKey() })
}

@Composable
internal fun ProfileCard(st: VaultState, onClick: () -> Unit) {
    val c = QuetailTheme.colors
    val cur = st.vaults.firstOrNull { it.id == st.curVaultId }
    val shape = RoundedCornerShape(QuetailDimens.radiusCard)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, (if (c.isDark) androidx.compose.ui.graphics.Color.Transparent else c.border), shape).clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(QuetailDimens.radiusControl)).background(c.orangeSoft), contentAlignment = Alignment.Center) {
            Text((cur?.name ?: uiStr(R.string.vaulth_vault_char)).take(1), color = c.orangeText, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(cur?.name ?: uiStr(R.string.vaulth_default), color = c.text, style = QuetailType.rowTitle)
            Text(st.tree?.let { t -> uiStr(R.string.vaulth_tree_nodes, t.nodes.count { it.live }) } ?: uiStr(R.string.vaulth_tree_items, st.items.size), color = c.faint, style = TextStyle(fontSize = 12.sp))
        }
        Text(uiStr(R.string.vaulth_switch), color = c.orangeText, style = TextStyle(fontSize = 13.sp, fontWeight = QuetailType.weight560))
    }
}

internal fun switchProfile(st: VaultState, onSwitched: () -> Unit) {
    val items = st.vaults.map { v ->
        QuetailChoiceItem(v.name, checked = v.id == st.curVaultId) { VaultStore.switchVault(v.id); onSwitched() }
    } + QuetailChoiceItem(uiStr(R.string.vaulth_manage)) { AppGraph.router.go(Route.VaultProfiles) }
    QuetailChoice.present(title = uiStr(R.string.vaulth_profiles), items = items, subtitle = uiStr(R.string.vaulth_profiles_sub))
}

/** 安全体检的一行细摘要：22 的小分数环 + 一句话，整行可点。有问题时数字用警示色，没问题时整行都是弱色。 */
@Composable
private fun CheckupLine(audit: VaultAudit) {
    val c = QuetailTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = QuetailDimens.tapMin).clickable { AppGraph.router.go(Route.VaultCheck) }.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VaultScoreRing(audit.score, 22.dp)
        Spacer(Modifier.width(8.dp))
        Text(uiStr(R.string.vaulth_audit), color = c.muted, style = TextStyle(fontSize = 13.sp, fontWeight = QuetailType.weight560))
        Spacer(Modifier.width(8.dp))
        Text(if (audit.total == 0) uiStr(R.string.vaulth_audit_clean) else uiStr(R.string.vaulth_audit_issues, audit.total), color = if (audit.total == 0) c.faint else c.warningText,
            style = TextStyle(fontSize = 13.sp), maxLines = 1, modifier = Modifier.weight(1f))
        QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 14.dp, strokeWidth = 2.2f)
    }
}

/** 只有恰好一个账号带密码时才给左滑「复制密码」（多个账号走长按菜单，那里每个账号一项、带着用户名）。 */
private fun passwordOf(it: VItem): String? = it.accounts.map { a -> a.pwd }.filter { p -> p.isNotEmpty() }.singleOrNull()

/** 删除确认。左滑和长按菜单共用这一份。 */
private fun confirmDelete(it: VItem) {
    AppGraph.router.confirm(QuetailAlert(
        title = uiStr(R.string.vaulth_delete_title, it.title),
        message = uiStr(R.string.vaulth_delete_body),
        confirmLabel = uiStr(R.string.vaulth_to_trash), destructive = true,
    ) {
        AppGraph.scope.launch { VaultStore.deleteItem(it.id) }
        AppGraph.router.showToast(uiStr(R.string.vaulth_trashed))
    })
}

/**
 * 一行记录：左滑露出「复制密码（只有一个密码时）/ 删除」两颗钮（**只露钮、不滑到底自动执行**，删除必过确认）；
 * 长按出菜单。副文优先显示账号，**永远不显示密码**。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordRow(it: VItem, showsGroups: Boolean, typeName: String, query: String) {
    val c = QuetailTheme.colors
    val router = AppGraph.router
    val pwd = passwordOf(it)
    val shape = RoundedCornerShape(QuetailDimens.radiusSwipeRow)
    val actions = buildList {
        if (pwd != null) add(QuetailSwipeAction(uiStr(R.string.vaulth_copy_pwd), QuetailIconPaths.copy, c.orange, c.onAccent) {
            VaultClipboard.copySensitive(pwd); router.showToast(uiStr(R.string.vaulth_pwd_copied))
        })
        add(QuetailSwipeAction(uiStr(R.string.vaulth_delete), QuetailIconPaths.trash, c.danger, c.onDanger) { confirmDelete(it) })
    }
    // 左滑走 designsystem 的公共件（只露钮、拖到底不执行；摊开时点行身只合上）。
    QuetailRevealSwipeRow(trailing = actions, resetKey = it.id, modifier = Modifier.fillMaxWidth().clip(shape)) {
        Row(
            Modifier.fillMaxWidth().background(c.card)
                .combinedClickable(
                    onClick = { router.go(Route.VaultRecord(it.id, query)) },
                    onLongClick = { rowMenu(it, showsGroups) },
                )
                .heightIn(min = QuetailDimens.rowMinHSub).padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultRecordIcon(it.icon, it.title.take(1), side = 34.dp, corner = QuetailDimens.radiusControl)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it.title, color = c.text, style = QuetailType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (it.favorite == true) { Spacer(Modifier.width(6.dp)); QuetailIcon(QuetailIconPaths.star, c.orangeText, size = 13.dp, strokeWidth = 2f) }
                }
                val sub = it.accounts.map { a -> a.user }.firstOrNull { u -> u.isNotEmpty() }
                    ?: if (it.isCanvas) uiStr(R.string.vaulth_nodes, it.nodes.size) else typeName
                Text(sub, color = c.muted, style = TextStyle(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (showsGroups && !it.isCanvas) {
                Text(typeName, color = c.faint, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.chip).padding(horizontal = 8.dp, vertical = 2.dp))
                Spacer(Modifier.width(6.dp))
            }
            QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 16.dp, strokeWidth = 2.2f)
        }
    }
}

/** 长按菜单：每个账号各给一组（多个时带上用户名）、收藏、移动到分组、删除。 */
private fun rowMenu(it: VItem, showsGroups: Boolean) {
    val items = mutableListOf<QuetailChoiceItem>()
    val accounts = it.accounts
    for (acc in accounts) {
        val who = if (accounts.size > 1) "（${acc.user.ifEmpty { uiStr(R.string.vaulth_no_account) }}）" else ""
        if (acc.user.isNotEmpty()) items += QuetailChoiceItem(uiStr(R.string.vaulth_copy_user, who)) {
            VaultClipboard.copySensitive(acc.user); AppGraph.router.showToast(uiStr(R.string.vaulth_user_copied))
        }
        if (acc.pwd.isNotEmpty()) items += QuetailChoiceItem(uiStr(R.string.vaulth_copy_pwd2, who)) {
            VaultClipboard.copySensitive(acc.pwd); AppGraph.router.showToast(uiStr(R.string.vaulth_pwd_copied))
        }
    }
    items += QuetailChoiceItem(if (it.favorite == true) uiStr(R.string.vaulth_unfav) else uiStr(R.string.vaulth_fav_add)) { AppGraph.scope.launch { VaultStore.toggleFav(it.id) } }
    if (showsGroups && !it.isCanvas) items += QuetailChoiceItem(uiStr(R.string.vaulth_move)) { movePicker(it) }
    items += QuetailChoiceItem(uiStr(R.string.vaulth_delete), destructive = true) { confirmDelete(it) }
    QuetailChoice.present(title = it.title, items = items)
}

private fun movePicker(it: VItem) {
    QuetailChoice.present(
        title = uiStr(R.string.vaulth_move),
        items = VaultStore.s.types.map { t ->
        QuetailChoiceItem(VaultSeedNames.typeDisplay(t.name), checked = t.id == it.typeId) {
            AppGraph.scope.launch { VaultStore.moveItem(it.id, t.id) }
            AppGraph.router.showToast(uiStr(R.string.vaulth_moved, VaultSeedNames.typeDisplay(t.name)))
        }
    },
    )
}

/** 「⋯」动作面板：每一行带**当下的真实值**（几项待处理、几个分组、几分钟自动锁）。 */
internal fun presentMoreSheet(audit: VaultAudit) {
    val st = VaultStore.s
    val se = VaultSession.s
    val r = AppGraph.router
    val vaultName = st.vaults.firstOrNull { it.id == st.curVaultId }?.name ?: uiStr(R.string.vaulth_default)
    val bio = if (se.faceIDEnabled && se.hasBiometricCredential) uiStr(R.string.vaulth_bio_on_state, VaultSession.biometryName) else uiStr(R.string.vaulth_pwd_only)
    val items = mutableListOf<QuetailChoiceItem>()
    // 树形库的体检还没接（体检按 fmt 2 的记录算，拿树去算会一直说「没有发现问题」，那是假话）：先不给这一行。
    if (st.tree == null) items += QuetailChoiceItem(uiStr(R.string.vaulth_audit), if (audit.total == 0) uiStr(R.string.vaulth_audit_clean) else uiStr(R.string.vaulth_audit_issues, audit.total)) { r.go(Route.VaultCheck) }
    items += QuetailChoiceItem(uiStr(R.string.vaulth_gen), uiStr(R.string.vaulth_gen_sub)) { r.go(Route.VaultGen) }
    // 画布版没有分组：types 为空时这一行不给（给了点进去是一页空的）。
    if (st.types.isNotEmpty()) items += QuetailChoiceItem(uiStr(R.string.vaulth_groups), uiStr(R.string.vaulth_count_ge, st.types.size)) { r.go(Route.VaultGroups) }
    items += listOf(
        QuetailChoiceItem(uiStr(R.string.vaulth_profiles), uiStr(R.string.vaulth_profiles_state, vaultName, st.vaults.size)) { r.go(Route.VaultProfiles) },
        QuetailChoiceItem(uiStr(R.string.vaulth_trash), if (st.trashCount > 0) uiStr(R.string.vaulth_trash_n, st.trashCount) else uiStr(R.string.vaulth_trash_keep)) { r.go(Route.VaultTrash) },
        QuetailChoiceItem(uiStr(R.string.vaulth_import), uiStr(R.string.vaulth_pc_only)) { r.go(Route.VaultImport) },
        QuetailChoiceItem(uiStr(R.string.vaulth_settings), uiStr(R.string.vaulth_settings_sub, se.autoLockMinutes, bio)) { r.go(Route.VaultSettings) },
        QuetailChoiceItem(uiStr(R.string.vaulth_lock_now), uiStr(R.string.vaulth_lock_sub, se.autoLockMinutes)) {
            VaultStore.lock(); VaultSession.markManualLock(); r.showToast(uiStr(R.string.vaulth_relocked))
        },
    )
    QuetailChoice.present(title = uiStr(R.string.vaulth_title), items = items, subtitle = (st.tree?.let { t -> uiStr(R.string.vaulth_nodes2, t.nodes.count { it.live }) } ?: uiStr(R.string.vaulth_items, st.items.size)) + " · $vaultName")
}
