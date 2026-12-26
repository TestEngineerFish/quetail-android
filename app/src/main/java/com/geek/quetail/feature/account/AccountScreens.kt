// 账号模块的页面入口（函数签名不改，分发表在调）。对照 iOS Features/Me/AccountViews.swift：
//   set.account     账号页（头卡 + 存储条幅 + 会员 / 商城 / 积分 / 未验证 / 账号 + 使用记录 + 存储卡 + 设备 / 密码 / 注销；登出收在 ⋯）
//   set.password    改登录密码（三格 +「改完之后」三条 + 当前密码错那一档）
//   set.sessions    登录设备
//   set.deactivate  注销（**一屏，不是弹窗** —— 输入框装不进系统弹窗）
// 商城 / 道具历史见 ShopViews.kt，管理存储见 StorageViews.kt。用户可见文案与 PC `account.*` 逐字一致。
package com.geek.quetail.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailErrorCard
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailHeroCard
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailMenuItem
import com.geek.quetail.designsystem.QuetailMoreMenu
import com.geek.quetail.designsystem.QuetailPrompt
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailTextField
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailColorScheme
import com.geek.quetail.designsystem.settingSection
import com.geek.quetail.feature.me.copyPlainText
import com.geek.quetail.feature.me.bleedHorizontal
import com.geek.quetail.feature.me.footnoteItem
import com.geek.quetail.feature.me.introItem
import com.geek.quetail.feature.me.openWebLink
import com.geek.quetail.feature.presence.PresenceRecordSection
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.ApiResult
import com.geek.quetail.net.AuthDevice
import com.geek.quetail.net.AuthUser
import com.geek.quetail.net.LoginState
import com.geek.quetail.net.Prefs
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val router get() = AppGraph.router

/** 账号页大量文案在点击回调与 LazyListScope 里组装，那里不能用 composable stringResource；统一走已按 App 内语言配置的 context。 */
private fun str(id: Int, vararg args: Any): String = AppGraph.context.getString(id, *args)

/** 注销留期（服务端 auth.DEACTIVATE_KEEP_MS 是真值；端上只用来显示）。iOS AuthConst.deactivateKeepDays。 */
private const val DEACTIVATE_KEEP_DAYS = 30

/** 登录密码至少几位（服务端 auth.MIN_PASSWORD 是真值；端上**只提示，不拦截**）。iOS AuthConst.minPasswordHint。 */
private const val MIN_PASSWORD_HINT = 10

/** 毫秒 → 「2026-09-08」。注册于那一行要的是日期不是相对时间：它是一个要被报出去的事实。 */
private fun day(ms: Long?): String {
    if (ms == null || ms <= 0) return "—"
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
}

/** 毫秒 → 「2026-09-08 14:32」（登录设备那一屏要到分钟）。 */
private fun minute(ms: Long?): String {
    if (ms == null || ms <= 0) return "—"
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}

/** ISO（会员到期 / 窗口重置时间）→ 「10-17 17:00」（本地时区）。解析不了回「—」。 */
private fun isoMinute(iso: String): String {
    val d = runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull() ?: return "—"
    return d.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
}

// MARK: - 账号页

@Composable
fun AccountScreen() {
    val colors = QuetailTheme.colors
    val login by AppGraph.auth.login.collectAsState()
    val prefs by AppGraph.prefs.snapshot.collectAsState()
    val scope = rememberCoroutineScope()
    // 积分 / 会员 / 存储：null = 还没问到 / 这台服务器没有这项功能（旧服务端），那一格不画。
    var credits by remember { mutableStateOf<CreditsDTO?>(null) }
    var membership by remember { mutableStateOf<MembershipDTO?>(null) }
    // 在这一页用掉一张重置卡后，用卡接口回的会员状态写进 ShopStore.membership：跟着换，额度那两行当场变回 0%。
    val shopMembership by ShopStore.membership.collectAsState()
    LaunchedEffect(shopMembership) { shopMembership?.let { if (it.quota != null) membership = it } }
    @Suppress("UNUSED_VARIABLE") val cardCounts = ResetCardOffer.counts   // 读一下：张数问到了「重置（N 张）」要跟着重画
    var storage by remember { mutableStateOf<StorageDTO?>(null) }
    // warn 档条幅这一次关掉了没有（「×」）：只活在这一次进账号页里；「不再提示」是另一件事，落在 Prefs。
    var warnClosed by remember { mutableStateOf(false) }
    var resendNote by remember { mutableStateOf("") }
    // OIDC 登录的服务器：验证邮箱、改密码、注销都在 IdP 那边，那几组不画（画了也是 503）。
    // 地基的 auth.config 只在「无令牌问门」时才拉过，登着进来可能是 null —— 这里补问一次。
    var oidc by remember { mutableStateOf(AppGraph.auth.config?.isOidc ?: false) }

    LaunchedEffect(Unit) {
        if (AppGraph.auth.config == null) AppGraph.auth.fetchConfig()?.let { oidc = it.isOidc }
        AppGraph.auth.refresh()
        credits = AccountApi.credits()
        membership = AccountApi.membership()
        // 有一条够 80% 而服务端没给张数（旧服务端）：问一次背包数一数，「重置（N 张）」才写得出数。
        if (membership?.quota?.values?.any { ResetCardRules.canShowReset(it) && it.reset_cards == null } == true) ResetCardOffer.refresh()
        // 存储：优先取 /membership 顺带回的那份，没有再问 /storage；都没有 = 旧服务端，不画那一格。
        storage = membership?.storage ?: (AccountApi.storage() as? ApiResult.Ok)?.value
    }

    val s = login
    if (s !is LoginState.SignedIn) {
        // 还没问出来 / 没登录：**不在这里画一个登录表单** —— 登录屏是这条链路唯一的入口。给的只是一颗钮。
        // 2026-10-12 真机那次：钮按下去毫无反应。现在先再问一次服务端；仍不是登着就清掉本机会话、再放下单机标记，登录屏盖上来。
        val err = AppGraph.auth.lastRefreshError
        QuetailScreen(title = str(R.string.account_title), onBack = { router.back() }) {
            introItem(str(R.string.account_signin_needed_body))
            settingSection("login", str(R.string.account_signin_section), listOf(
                QuetailSettingRow(AppGraph.context.getString(R.string.account_loginAgain), chevron = true, action = {
                    scope.launch {
                        AppGraph.auth.refresh()
                        if (AppGraph.auth.signedIn) return@launch
                        AppGraph.auth.logout()
                        AppGraph.auth.goToLogin()
                    }
                }),
            ), footer = err?.let { AppGraph.context.getString(R.string.account_refreshFailed) + "\n" + it })
        }
        return
    }
    val user = s.user
    val devices = s.devices
    val warnSilenced = prefs[Prefs.K.storageWarnSilenced] ?: false

    /** 「开会员」/「续费会员」去哪：服务端配了商城地址就开它，没配进站内商城页。 */
    val openShop: () -> Unit = {
        val url = MembershipRules.shopUrl(membership?.shop_url)
        if (url != null) openWebLink(url) else router.go(Route.SetShop)
    }

    QuetailScreen(
        title = str(R.string.account_title), onBack = { router.back() },
        actions = {
            // 登出收在右上 ⋯（破坏性动作不占详情页底部）。
            QuetailMoreMenu(listOf(QuetailMenuItem(str(R.string.account_signout_this_device), danger = true) {
                router.confirm(QuetailAlert(
                    title = str(R.string.account_signout_confirm_title),
                    message = str(R.string.account_signout_confirm_body),
                    confirmLabel = str(R.string.account_signout_action), destructive = true,
                ) { AppGraph.scope.launch { AppGraph.auth.logout() } })
            }))
        },
    ) {
        item("hero") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                QuetailHeroCard(
                    QuetailIconPaths.user, user.displayName.ifEmpty { user.email },
                    badge = if (user.deactivating) str(R.string.account_deactivating_badge) else null, badgeOn = false, sub = user.email,
                )
                // 存储的条幅放内容区第一张卡（头卡之后、分组之前，234 §五）。两条互斥。
                storage?.let { st ->
                    if (StorageRules.isOverLimit(st.tier, st.used, st.limit)) {
                        StorageBanner(StorageRules.expiredBanner(st.limit), str(R.string.account_membership_renew), openShop)
                    } else if (!warnClosed && !warnSilenced) {
                        StorageRules.warnBanner(StorageRules.warn(st.warn), st.pct, st.used, st.limit)?.let { text ->
                            // 「不再提示」是一次不可逆的隐藏，所以它必须有家：那一格的用量条和百分比一直都在。
                            StorageBanner(text, str(R.string.account_dont_show_again), { AppGraph.prefs.set(Prefs.K.storageWarnSilenced, true) }, onClose = { warnClosed = true })
                        }
                    }
                }
            }
        }
        beforeSections(user, membership, credits, oidc, colors,
            onRenew = { on -> scope.launch { AccountApi.setAutoRenew(on); membership = AccountApi.membership() } },
            onResend = { scope.launch { resendNote = resend() } })
        // 使用记录（执勤 M0 / 需求 §14.8）：紧跟「账号」那一组之后。组件在 presence 包，已存在于 main。
        item("presence") { androidx.compose.foundation.layout.Box(Modifier.bleedHorizontal(16.dp)) { PresenceRecordSection() } }
        storage?.let { st -> item("storage") { StorageSummaryCard(st, onManage = { router.go(Route.SetStorage) }, onUpgrade = openShop) } }
        afterSections(devices, oidc, colors.dangerText)
        footnoteItem(resendNote.ifEmpty { null }, key = "resend")
    }
}

/** 分组前半段：会员 → 商城 → 积分 → 邮箱未验证 → 账号。「存储」卡夹在中间，后半段见 [afterSections]。 */
private fun androidx.compose.foundation.lazy.LazyListScope.beforeSections(
    user: AuthUser, membership: MembershipDTO?, credits: CreditsDTO?, oidc: Boolean, colors: QuetailColorScheme,
    onRenew: (Boolean) -> Unit, onResend: () -> Unit,
) {
    // 行模板的 tint / valueTint 是数据，在 LazyListScope 里取不到主题 —— 由页面把当前色板传进来。前景字一律 *Text 那一支。
    val orangeTint = colors.orangeText
    val dangerTint = colors.dangerText
    fun toneTint(t: MembershipRules.Tone) = when (t) {
        MembershipRules.Tone.Danger -> colors.dangerText
        MembershipRules.Tone.Warning -> colors.orangeText
        MembershipRules.Tone.Ok -> null
    }
    val now = Instant.now()
    membership?.let { m ->
        val rows = mutableListOf<QuetailSettingRow>()
        val mem = m.member
        if (mem != null) {
            rows += QuetailSettingRow("${mem.tier_name} · ${MembershipRules.srcLabel(mem.src)}", sub = str(R.string.account_membership_expiry, isoMinute(mem.end_at), MembershipRules.daysLeft(mem.end_at, now)))
            for ((label, key) in listOf(str(R.string.android_quota_win5h) to "5h", str(R.string.android_quota_winWeek) to "week")) {
                val w = m.quota?.get(key)
                val pct = MembershipRules.clampPct(w?.pct ?: 0)
                val text = MembershipRules.windowText(pct, w?.resets_at?.let(::isoMinute))
                // 用到 80% 以上（窗口开着）行尾出［重置］：张数知道就写「重置（N 张）」（批次 278，照 PC QuotaRows）。
                // 一行放不下「用量 · 几时重置」和一颗钮：用量挪进副行，值那一格换成那颗钮，整行点了就是它。
                if (ResetCardRules.canShowReset(w)) {
                    val left = w?.reset_cards ?: ResetCardOffer.counts?.get(key)
                    val btn = if (left != null && left > 0) AppGraph.context.getString(R.string.android_quota_resetN, left) else AppGraph.context.getString(R.string.android_quota_reset)
                    rows += QuetailSettingRow(label, sub = text, subWarn = MembershipRules.tone(pct) != MembershipRules.Tone.Ok,
                        value = btn, valueTint = orangeTint, chevron = true, action = { ResetCardOffer.askReset(key) })
                } else {
                    rows += QuetailSettingRow(label, value = text, mono = true, valueTint = toneTint(MembershipRules.tone(pct)))
                }
            }
            // 会员购物折扣：有折才出这一行。
            ShopRules.discountText(m.discount_pct)?.let { rows += QuetailSettingRow(str(R.string.account_member_shopping), value = it, mono = true) }
            rows += QuetailSettingRow(str(R.string.account_auto_renew), toggle = mem.auto_renew, onToggle = { onRenew(!mem.auto_renew) })
            MembershipRules.shopUrl(m.shop_url)?.let { url -> rows += QuetailSettingRow(str(R.string.account_renew_action), tint = orangeTint, chevron = true, action = { openWebLink(url) }) }
        } else {
            rows += QuetailSettingRow(str(R.string.account_no_membership), sub = if (m.trial_days > 0) str(R.string.account_trial_days, m.trial_days) else null)
            MembershipRules.shopUrl(m.shop_url)?.let { url -> rows += QuetailSettingRow(str(R.string.vision_openMembership), tint = orangeTint, chevron = true, action = { openWebLink(url) }) }
        }
        settingSection("member", str(R.string.account_membership_section), rows, footer = str(R.string.account_membership_footer))
        // 商城有自己的一页；这里只留一条门。
        settingSection("shop", str(R.string.me_shop), listOf(
            QuetailSettingRow(str(R.string.account_go_shop), sub = str(R.string.account_shop_footer), chevron = true, action = { router.go(Route.SetShop) }),
        ))
    }
    credits?.let { c ->
        val rows = mutableListOf(QuetailSettingRow(str(R.string.account_credits_available), value = c.balance.toString(), mono = true))
        CreditsRules.topupUrl(c.topup_url)?.let { url -> rows += QuetailSettingRow(str(R.string.vision_topup), tint = orangeTint, chevron = true, action = { openWebLink(url) }) }
        c.ledger.take(5).forEach { e ->
            rows += QuetailSettingRow(CreditsRules.kindLabel(e.kind), sub = e.note.ifEmpty { null }, value = CreditsRules.deltaText(e.delta), mono = true,
                valueTint = if (e.delta < 0) dangerTint else null)
        }
        settingSection("credits", str(R.string.account_credits_section), rows, footer = str(R.string.account_credits_footer))
    }
    // 未验证提示条**不能省**：「忘了密码」只发给验证过的邮箱，这个事实唯一能说出口的地方就是这里。已验证的什么都不显示。
    if (!user.emailVerified && !oidc) {
        settingSection("verify", str(R.string.account_email_unverified), listOf(
            QuetailSettingRow(str(R.string.account_resend_verify), tint = orangeTint, action = onResend),
        ), footer = str(R.string.account_verify_footer))
    }
    settingSection("account", str(R.string.account_title), listOf(
        QuetailSettingRow(str(R.string.account_display_name), value = user.displayName.ifEmpty { str(R.string.account_not_set) }, chevron = true, action = { editName(user) }),
        QuetailSettingRow(str(R.string.account_email), value = user.email, mono = true),
        // ID 给真值：这一行存在的意义就是报给运维。点一下复制（组脚那句的兑现）。
        QuetailSettingRow(str(R.string.account_id), value = user.id.toString(), mono = true, action = { copyPlainText(user.id.toString()); router.showToast(str(R.string.chat_copied)) }),
        QuetailSettingRow(str(R.string.account_created_at), value = day(user.createdAtMs)),
        QuetailSettingRow(str(R.string.account_server), value = AppGraph.prefs.serverUrl, mono = true),
    ), footer = str(R.string.account_footer))
}

/** 分组后半段：设备 → 密码 → 注销（OIDC 不画后两组）。 */
private fun androidx.compose.foundation.lazy.LazyListScope.afterSections(devices: List<AuthDevice>, oidc: Boolean, dangerTint: androidx.compose.ui.graphics.Color) {
    // 「登录设备」和「执行端设备」是两个概念，不许都叫「设备」。
    settingSection("devices", str(R.string.account_devices_section), listOf(
        QuetailSettingRow(str(R.string.account_login_devices), value = str(R.string.account_device_count, devices.size), chevron = true, action = { router.go(Route.SetSessions) }),
    ), footer = str(R.string.account_devices_footer))
    if (oidc) return
    settingSection("password", str(R.string.account_password_section), listOf(
        QuetailSettingRow(str(R.string.account_change_password), chevron = true, action = { router.go(Route.SetPassword) }),
    ), footer = str(R.string.account_change_password_footer))
    // 注销在最下，单开一组，红字。**实心红只出现在注销那一屏底部的最终动作上。**
    settingSection("deactivate", null, listOf(
        QuetailSettingRow(str(R.string.account_deactivate), tint = dangerTint, action = { router.go(Route.SetDeactivate) }),
    ), footer = str(R.string.account_deactivate_footer, DEACTIVATE_KEEP_DAYS))
}

/** 改显示名（iOS alert + TextField）。**只改显示名，不碰邮箱和密码**。失败要出声（台账 deactivate-failure-silent 同形）。 */
private fun editName(user: AuthUser) {
    QuetailPrompt.present(
        title = str(R.string.account_display_name), message = str(R.string.account_display_name_prompt_body),
        initial = user.displayName.takeIf { it != user.email }.orEmpty(), placeholder = str(R.string.account_display_name_placeholder),
        confirmLabel = str(R.string.common_save), allowEmpty = true, cancelLabel = str(R.string.common_cancel),
    ) { name ->
        AppGraph.scope.launch {
            val r = AccountApi.setDisplayName(name)
            if (r is ApiResult.Err) router.showToast(accountFailToast(str(R.string.account_display_name_failed), r))
        }
    }
}

/** 重发验证信。冷却中**明说还要等**（这一条要 Bearer，问的人就是账号本人）。回那句脚注。 */
private suspend fun resend(): String {
    val r = AccountApi.resendVerify()
    if (r !is ApiResult.Ok) return str(R.string.account_verify_send_failed)
    val v = r.value
    return when {
        v.already_verified -> { AppGraph.auth.refresh(); "" }
        v.cooling -> str(R.string.account_verify_cooling)
        v.sent -> str(R.string.account_verify_sent)
        else -> str(R.string.account_verify_send_failed)
    }
}

// MARK: - 商城 / 道具历史 / 管理存储

@Composable
fun ShopScreen() = ShopPage()

@Composable
fun ShopHistoryScreen() = ShopHistoryPage()

@Composable
fun StorageScreen() = StoragePage()

// MARK: - 改登录密码（三格装不进系统弹窗，所以是一屏；底部不给实心红 —— 改密码不是破坏性操作）

@Composable
fun PasswordScreen() {
    val c = QuetailTheme.colors
    var cur by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 两个框对不对得上**在端上比**：服务端只收一个新密码，让用户为打错一个字等一次往返没有必要。
    val mismatch = pw2.isNotEmpty() && pw != pw2
    val ready = cur.isNotEmpty() && pw.isNotEmpty() && !mismatch && !busy

    fun save() {
        if (!ready) return
        busy = true; wrong = false
        scope.launch {
            when (val r = AccountApi.changePassword(cur, pw)) {
                is ApiResult.Ok -> {
                    // 回执给准数：服务端回 logged_out: N。
                    router.showToast(if (r.value > 0) str(R.string.account_password_changed_devices, r.value) else str(R.string.account_password_changed_none))
                    // 不用裸 back()：人可能已经自己返回了，只在眼前仍是这一页时才退（quetail-ios#38）。
                    router.back(ifShowing = Route.SetPassword)
                }
                // 当前密码不对是 400 不是 401 —— 令牌是好的，错的是表单里那一格。
                is ApiResult.Err -> wrong = true
            }
            busy = false
        }
    }

    QuetailScreen(title = str(R.string.account_change_password), onBack = { router.back() }) {
        item("form") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (wrong) {
                    // 第三段那颗钮是「知道了」；正文写明邮件重置那条路改完**所有设备**都会退出。
                    QuetailErrorCard(
                        title = str(R.string.account_current_password_wrong),
                        body = str(R.string.account_current_password_wrong_body),
                        actions = listOf(str(R.string.common_gotIt) to { wrong = false }),
                    )
                }
                SecureField(str(R.string.account_current_password), cur, { cur = it })
                // 新密码那格下面重复一次「和保险箱主密码是两回事」：改密码正是最容易把两把密码想成同一把的时刻。
                SecureField(str(R.string.account_new_password), pw, { pw = it }, hint = str(R.string.account_new_password_hint, MIN_PASSWORD_HINT))
                SecureField(str(R.string.account_password_repeat), pw2, { pw2 = it })
                if (mismatch) Text(str(R.string.account_password_mismatch), color = c.dangerText, style = TextStyle(fontSize = 12.5.sp))
                // 「改完之后」三条。② 是与重置的分歧点，刻意的。
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.track).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuetailFieldLabel(str(R.string.account_after_change))
                    listOf(
                        str(R.string.account_after_change_other_devices),
                        str(R.string.account_after_change_this_device),
                        str(R.string.account_after_change_vault),
                    ).forEach { Text(it, color = c.muted, style = TextStyle(fontSize = 12.5.sp, lineHeight = 21.sp)) }
                }
                QuetailButton(str(R.string.account_change_password_action), { save() }, Modifier.fillMaxWidth(), enabled = ready)
                // 「必答未答时提交键置灰并给一行原因，不弹 alert」是设计稿明写的。
                if (!ready && !busy) Text(if (mismatch) str(R.string.account_password_mismatch) else str(R.string.account_password_all_required), color = c.faint, style = TextStyle(fontSize = 12.sp))
            }
        }
    }
}

/** 一格密码框：字段名 + 高 40 圆角 10 bg 底 1px border 的框 + 可选提示。 */
@Composable
private fun SecureField(label: String, value: String, onChange: (String) -> Unit, hint: String? = null) {
    val c = QuetailTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        QuetailFieldLabel(label)
        QuetailTextField(
            value, onChange, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        if (hint != null) Text(hint, color = c.faint, style = TextStyle(fontSize = 11.5.sp, lineHeight = 19.sp))
    }
}

// MARK: - 登录设备（只有三个字段，没有 IP、没有地理位置；不画「异地登录」，也不给单台踢下线 —— 没那个接口）

@Composable
fun SessionsScreen() {
    val login by AppGraph.auth.login.collectAsState()
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val devices = (login as? LoginState.SignedIn)?.devices.orEmpty()
    QuetailScreen(
        title = str(R.string.account_login_devices), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; AppGraph.auth.refresh(); refreshing = false } },
    ) {
        introItem(str(R.string.account_devices_footer))
        val rows = if (devices.isEmpty()) listOf(QuetailSettingRow(str(R.string.account_sessions_only_this), enabled = false))
        else devices.map { d -> QuetailSettingRow(d.device.ifEmpty { str(R.string.account_device_unnamed) }, sub = str(R.string.account_device_login_active, minute(d.createdAtMs), minute(d.lastSeenMs))) }
        settingSection("sessions", null, rows, footer = str(R.string.account_sessions_footer))
    }
}

// MARK: - 注销（一屏 —— 要打出账号邮箱才能按最终那颗；这一步要挡的是「顺手点下去」）

@Composable
fun DeactivateScreen() {
    val c = QuetailTheme.colors
    val login by AppGraph.auth.login.collectAsState()
    val email = (login as? LoginState.SignedIn)?.user?.email.orEmpty()
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 一字不差打出邮箱（不分大小写、去首尾空白）。
    val ok = email.isNotEmpty() && typed.trim().lowercase() == email.lowercase() && !busy

    QuetailScreen(title = str(R.string.account_deactivate), onBack = { router.back() }) {
        item("body") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 正文只写到留期为止 —— 30 天之后是删号还是只封号，口径没定。
                Text(str(R.string.account_deactivate_intro, DEACTIVATE_KEEP_DAYS),
                    color = c.text, style = TextStyle(fontSize = 14.sp, lineHeight = 24.sp))
                listOf(
                    // 其它设备不是「立即」：鉴权路由发现账号在注销态才拒，离线的设备可能过几小时才知道。
                    str(R.string.account_deactivate_other_devices),
                    str(R.string.account_deactivate_local_data),
                    // 不写「删掉」（不准），也不写「数据还在」（会被读成能找回）。
                    str(R.string.account_deactivate_server_data),
                ).forEach { Text(it, color = c.muted, style = TextStyle(fontSize = 12.5.sp, lineHeight = 21.sp)) }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    QuetailFieldLabel(str(R.string.account_deactivate_type_email, email))
                    QuetailTextField(typed, { typed = it }, mono = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
                }
                // **实心红只出现在这里** —— 这是最终动作。
                QuetailButton(str(R.string.account_deactivate), {
                    if (!ok) return@QuetailButton
                    busy = true
                    scope.launch {
                        // 失败要出声（台账 deactivate-failure-silent）。成功时落「未登录」，登录屏接管。
                        val r = AccountApi.deactivate()
                        if (r is ApiResult.Err) router.showToast(accountFailToast(str(R.string.account_deactivate_failed), r))
                        busy = false
                    }
                }, Modifier.fillMaxWidth(), kind = QuetailButtonKind.DangerSolid, enabled = ok)
                if (!ok && !busy) Text(str(R.string.account_deactivate_type_exact), color = c.muted, style = TextStyle(fontSize = 12.sp))
            }
        }
    }
}

