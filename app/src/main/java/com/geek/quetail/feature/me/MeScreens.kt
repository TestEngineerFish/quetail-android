// 我模块的页面入口。路由分发表（navigation/RouteScreens.kt）只调这里的函数；函数签名不要改（改了要同步改分发表）。
//
// 对照 iOS Features/Me/MeViews.swift：首页 + 设备与能力 + 设备详情 + 能力 + 连接 / 通知 / 通用 / 关于。
// 与设计稿的差异都是「服务端没有这个数据」而不是漏做（MeViews.swift:10-13）：
//   · 设备详情没有「延迟 / 心跳 / 已注册 / 系统授权」—— /devices/all 只回六项；
//   · 通知页没有分类开关 —— 服务端没有推送订阅接口，这一页只做本机通知权限的入口。
package com.geek.quetail.feature.me

import com.geek.quetail.designsystem.QuetailDateText
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.provider.Settings
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.geek.quetail.app.Brand
import com.geek.quetail.BuildConfig
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.Appearance
import com.geek.quetail.designsystem.QuetailChoice
import com.geek.quetail.designsystem.QuetailChoiceItem
import com.geek.quetail.designsystem.QuetailHeroCard
import com.geek.quetail.designsystem.QuetailTile
import com.geek.quetail.designsystem.QuetailExtraIcons
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailMenuItem
import com.geek.quetail.designsystem.QuetailMoreMenu
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.settingSection
import com.geek.quetail.feature.engine.EngineFeatureState
import com.geek.quetail.feature.engine.EngineStore
import com.geek.quetail.feature.task.TaskTime
import com.geek.quetail.model.KnownDevice
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.ImagePurpose
import com.geek.quetail.net.LoginState
import com.geek.quetail.net.Prefs
import com.geek.quetail.net.ServerSettings
import com.geek.quetail.net.SocketState
import com.geek.quetail.net.QuetailHttp
import kotlinx.coroutines.launch
import java.net.URI

private val router get() = AppGraph.router

/** 「我」页的文案经常在行模型工厂与回调里生成，不都在 composable 直参里；统一走按 App 内语言配置过的 context。 */
private fun str(id: Int, vararg args: Any): String = AppGraph.context.getString(id, *args)

// MARK: - 我 · 首页（iOS MeViews.swift:19）

@Composable
fun MeHomeScreen() {
    val c = QuetailTheme.colors
    val look = appearanceValue()
    // 账号那一行要跟着登录状态变：**订阅它**，登出之后不许还显示上一个人（MeViews.swift:22）。
    val login by AppGraph.auth.login.collectAsState()
    val ws by AppGraph.socket.state.collectAsState()
    val verdict by AppGraph.http.authVerdict.collectAsState()
    val revoked by AppGraph.auth.revoked.collectAsState()
    val devices by DevicesStore.devices.collectAsState()
    val engineFeature by EngineStore.feature.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { DevicesStore.load(); EngineStore.probeFeature() }

    // 「我」首页那一行显示谁登着。**问不出来时留空，不写「未登录」**：启动那一瞬间写死一句会闪一下假话（MeViews.swift:95）。
    val accountValue: String? = when (val s = login) {
        is LoginState.SignedIn -> s.user.displayName.ifEmpty { s.user.email }
        LoginState.Out, LoginState.Invalid -> str(R.string.me_signed_out)
        LoginState.Unknown -> null
    }
    val conn = connRow(ws, verdict, revoked)

    QuetailScreen(
        title = str(R.string.me_home_title),
        refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; DevicesStore.reload(); refreshing = false } },
    ) {
        item(key = "hero") {
            QuetailHeroCard(
                QuetailIconPaths.smartphone, AppGraph.prefs.deviceName,
                badge = str(R.string.me_this_device), badgeOn = false, sub = serverHost(), subMono = true,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        // 账号排在最前：它是「我是谁」，其余是「这台设备怎么用」。它和「连接」是两节，不合并（MeViews.swift:109）。
        settingSection("acct", str(R.string.account_title), listOf(
            QuetailSettingRow(str(R.string.account_title), tile = QuetailTile(QuetailIconPaths.user, c.c1), value = accountValue, chevron = true, action = { router.go(Route.SetAccount) }),
            // 商城（2026-10-11 sam：要独立入口）。联网页：未登录由路由拦截画「要登录」。
            QuetailSettingRow(AppGraph.context.getString(R.string.me_shop), tile = QuetailTile(QuetailIconPaths.star, c.c3), chevron = true, action = { router.go(Route.SetShop) }),
        ))
        settingSection("dev", str(R.string.account_devices_section), listOf(
            QuetailSettingRow(str(R.string.me_devices_capabilities), tile = QuetailTile(QuetailExtraIcons.cpu, c.c7), value = if (devices.isEmpty()) null else str(R.string.me_device_count, devices.size), chevron = true, action = { router.go(Route.MeDevices) }),
        ))
        settingSection("assist", str(R.string.me_assistant), listOf(
            QuetailSettingRow(str(R.string.me_memory), tile = QuetailTile(QuetailIconPaths.memory, c.orange), chevron = true, action = { router.go(Route.MeMemory) }),
            QuetailSettingRow(AppGraph.context.getString(R.string.kb_title), tile = QuetailTile(QuetailExtraIcons.book, c.c5), chevron = true, action = { router.go(Route.KbList) }),
            QuetailSettingRow(AppGraph.context.getString(R.string.duty_title), tile = QuetailTile(QuetailExtraIcons.duty, c.c1), chevron = true, action = { router.go(Route.MeDuty) }),
        ))
        // 秘书赋能 P1：只有服务端明确回 feature_disabled(engine_chains_off) 才整行隐藏；
        // 离线 / 还没问完不隐藏，进去后页面会如实显示拉取失败。
        if (engineFeature != EngineFeatureState.ChainsOff) {
            settingSection("secretary", str(R.string.chat_conv_secretary), listOf(
                QuetailSettingRow(str(R.string.me_model), tile = QuetailTile(QuetailExtraIcons.cpu, c.c4), chevron = true, action = { router.go(Route.MeEngines) }),
            ))
        }
        settingSection("set", str(R.string.me_settings), listOf(
            QuetailSettingRow(
                str(R.string.me_connection), tile = QuetailTile(QuetailIconPaths.link, c.c2), value = conn.text, valueIcon = conn.icon, valueIconSpins = conn.spins,
                valueTint = if (conn.online) c.success else c.muted,
                chevron = true, action = { router.go(Route.SetConn) },
            ),
            QuetailSettingRow(str(R.string.me_notifications), tile = QuetailTile(QuetailIconPaths.bell, c.c4), chevron = true, action = { router.go(Route.SetNotify) }),
            QuetailSettingRow(str(R.string.me_general), tile = QuetailTile(QuetailExtraIcons.sliders, c.c8), chevron = true, action = { router.go(Route.SetGeneral) }),
            // 外观（主题插件化二期，iOS MeViews.swift:143）：浅 / 深 / 跟随系统 + 主题。值写「跟随系统 · 默认」这种两段，两个独立选项一眼都看得见。
            QuetailSettingRow(str(R.string.theme_appearance), tile = QuetailTile(QuetailExtraIcons.palette, c.c6), value = look, chevron = true, action = { router.go(Route.SetAppearance) }),
            // 回收站的正门（原来只能从保险箱里进）。
            QuetailSettingRow(str(R.string.me_trash), tile = QuetailTile(QuetailIconPaths.trash, c.c8), chevron = true, action = { router.go(Route.VaultTrash) }),
            QuetailSettingRow(str(R.string.me_about), tile = QuetailTile(QuetailIconPaths.info, c.c8), chevron = true, action = { router.go(Route.SetAbout) }),
        ))
        footnoteItem(str(R.string.me_home_footnote))
    }
}

/** 「连接」那一行的字与图标。 */
private data class ConnFace(val text: String, val icon: String, val spins: Boolean, val online: Boolean = false)

/**
 * 「连接」那一行四档（MeViews.swift:65-93，设计侧 227 §一4）：已连接 = 对勾、连接中 = 旋转弧、未连接 = 圆叉、
 * 登录失效 = 三角。**「登录失效」不能写成「未连接」** —— 那一档等多久都不会好，他要进去重新登录。
 *
 * iOS 读的是长连接状态；Android 的长连接被 4001 判掉时只落到 Unauthorized，HTTP 那边的「凭证被拒」
 * （authVerdict / revoked）在 iOS 是由 markWebSocketRejected 同步过去的 —— 这里两样一起看，免得长连接还挂着
 * 「连接中」时把一台登录已失效的手机说成在连。
 */
private fun connRow(ws: SocketState, verdict: QuetailHttp.AuthVerdict, revoked: Boolean): ConnFace {
    if (revoked || verdict == QuetailHttp.AuthVerdict.SessionInvalid || ws == SocketState.Unauthorized) {
        return ConnFace(str(R.string.conn_loginNotRecognized), QuetailIconPaths.alertTriangle, false)
    }
    return when (ws) {
        SocketState.Online -> ConnFace(str(R.string.me_conn_connected), QuetailIconPaths.check, false, online = true)
        SocketState.Connecting -> ConnFace(str(R.string.remote_path_connecting), QuetailIconPaths.spinnerArc, true)
        SocketState.Offline -> ConnFace(str(R.string.me_conn_disconnected), QuetailIconPaths.xCircle, false)
        SocketState.Unauthorized -> ConnFace(str(R.string.conn_loginNotRecognized), QuetailIconPaths.alertTriangle, false)
    }
}

/** 服务器 host[:port]（MeViews.swift:54）；解不开回原串。 */
private fun serverHost(): String {
    val raw = AppGraph.prefs.serverUrl
    val u = runCatching { URI(raw) }.getOrNull() ?: return raw
    val h = u.host ?: return raw
    return if (u.port > 0) "$h:${u.port}" else h
}

// MARK: - 设备与能力（MeViews.swift:153）

@Composable
fun DevicesScreen() {
    val devices by DevicesStore.devices.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { DevicesStore.load() }
    QuetailScreen(
        title = str(R.string.me_devices_capabilities), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; DevicesStore.reload(); refreshing = false } },
    ) {
        introItem(str(R.string.me_devices_intro, Brand.displayName))
        val footer = if (devices.isEmpty()) str(R.string.me_devices_empty, Brand.displayName)
        else str(R.string.me_devices_footer)
        if (devices.isEmpty()) {
            item(key = "none") { MeNote(footer) }
        } else {
            settingSection("devs", str(R.string.account_devices_section), devices.map { d ->
                QuetailSettingRow(d.device_name, sub = deviceSub(d), chevron = true, action = { router.go(Route.DeviceDetail(d.device_id)) })
            }, footer = footer)
        }
    }
}

/** 「平台 · 在线/离线 · 最后在线 … · N 个 provider」（MeViews.swift:178）。 */
private fun deviceSub(d: KnownDevice): String {
    val state = if (d.online) str(R.string.me_online) else str(R.string.me_device_offline_last, TaskTime.relative(d.last_seen))
    return str(R.string.me_device_provider_count, d.platform, state, d.providers.size)
}

// MARK: - 设备详情（MeViews.swift:186）

@Composable
fun DeviceDetailScreen(id: String) {
    val c = QuetailTheme.colors
    val devices by DevicesStore.devices.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { DevicesStore.load() }
    val d = devices.firstOrNull { it.device_id == id }
    if (d == null) {
        QuetailScreen(title = str(R.string.account_devices_section), onBack = { router.back() }) {
            introItem(str(R.string.me_device_missing))
        }
        return
    }
    // 「允许在这里直接吩咐它」：工程里是**全局**开关（MeViews.swift:191）—— 一个只存在于这台手机、
    // 服务端不知道的 per-device 开关，价值不足以换一处新的状态源。
    val prefs by AppGraph.prefs.snapshot.collectAsState()
    val allowSend = prefs[Prefs.K.allowDeviceSend] ?: false
    // 「用这台电脑转换文件」（批次 269 §四）：先开系统文件选择器，选完弹面板（电脑已选好）；横条续看也走同一张面板。
    val convert = com.geek.quetail.feature.convert.rememberConvertEntry(d)
    val banners by com.geek.quetail.feature.convert.ConvertCenter.banners.collectAsState()
    QuetailScreen(
        title = d.device_name, onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; DevicesStore.reload(); com.geek.quetail.feature.convert.ConvertCenter.refresh(); refreshing = false } },
        actions = {
            // 破坏性动作收在右上 ⋯（iosShell.toolbar.noDestructiveAtBottom）；点了仍要再过确认弹窗。
            QuetailMoreMenu(listOf(QuetailMenuItem(str(R.string.chat_device_forget), danger = true) {
                router.confirm(QuetailAlert(
                    title = str(R.string.me_device_remove_title, d.device_name),
                    message = str(R.string.me_device_remove_body),
                    confirmLabel = str(R.string.me_remove_action), destructive = true,
                ) {
                    DevicesStore.forget(d.device_id)
                    router.back()
                    router.showToast(str(R.string.me_device_removed))
                })
            }))
        },
    ) {
        // 顶上那一条「X 转好了」+［去看看］：这台手机发起的、在这台电脑上转完还没看过的那件（批次 269 §四）。
        banners[d.device_id]?.let { b ->
            item(key = "convert-banner") {
                com.geek.quetail.feature.convert.ConvertBannerView(b) {
                    com.geek.quetail.feature.convert.ConvertCenter.seen(b.jobId)
                    convert.present(null, resumeJob = b.jobId)
                }
            }
        }
        item(key = "hero") {
            QuetailHeroCard(
                QuetailIconPaths.monitor, d.device_name,
                badge = if (d.online) str(R.string.me_online) else str(R.string.chat_device_offline), badgeOn = d.online,
                sub = if (d.online) str(R.string.me_online_now) else str(R.string.chat_device_lastSeen, TaskTime.relative(d.last_seen)),
            )
        }
        // 远程那一组放最前（§11.2：hero 卡下方就是入口）。远程模块的桩把入口、会话记录、中继用量画在一起。
        item(key = "remote") { com.geek.quetail.feature.remote.RemoteDeviceSections(d) }
        // 「用这台电脑转换文件」：离线时整行置灰、点不动，副行说为什么（转换要那台电脑在线）。
        settingSection("convert", null, listOf(
            QuetailSettingRow(
                AppGraph.context.getString(R.string.convert_entry),
                sub = if (d.online) null else AppGraph.context.getString(R.string.convert_entryOffline),
                tint = if (d.online) null else c.faint, chevron = d.online,
                action = if (d.online) ({ convert.pickFile() }) else null,
            ),
        ))
        settingSection("info", str(R.string.me_info_section), listOf(
            QuetailSettingRow(str(R.string.chat_device_platform), value = d.platform),
            QuetailSettingRow(str(R.string.chat_device_id), value = d.device_id, mono = true, action = {
                copyPlainText(d.device_id); router.showToast(str(R.string.me_device_id_copied))
            }),
            QuetailSettingRow(str(R.string.me_last_online), value = if (d.last_seen == null) "—" else TaskTime.absolute(d.last_seen)),
        ))
        capabilitySection(d)
        settingSection("sess", str(R.string.me_session_section), listOf(
            QuetailSettingRow(
                str(R.string.me_allow_device_send), sub = str(R.string.me_allow_device_send_sub), toggle = allowSend,
                onToggle = { AppGraph.prefs.allowDeviceSend = it },
            ),
        ), footer = str(R.string.me_allow_device_send_footer))
        footnoteItem(str(R.string.me_device_permissions_footnote))
    }
}

/** 「能力」一组（MeViews.swift:266）。 */
private fun androidx.compose.foundation.lazy.LazyListScope.capabilitySection(d: KnownDevice) {
    if (d.providers.isEmpty()) {
        settingSection("caps", str(R.string.chat_device_capabilities), listOf(QuetailSettingRow(str(R.string.me_caps_none_row), enabled = false)), footer = str(R.string.me_caps_none_footer))
        return
    }
    settingSection("caps", str(R.string.chat_device_capabilities), d.providers.map { p ->
        QuetailSettingRow(
            p.display_name.ifEmpty { p.provider },
            sub = str(R.string.me_skill_count, p.kind, p.skills.size),
            value = if (p.available) str(R.string.me_ready) else p.unavailable_reason.ifEmpty { str(R.string.skills_unavailable) },
            chevron = true, action = { router.go(Route.MeCaps) },
        )
    }, footer = str(R.string.me_caps_edit_footer))
}

// MARK: - 能力（只读，MeViews.swift:289）

@Composable
fun CapsScreen() {
    val caps by CapsStore.capabilities.collectAsState()
    val loading by CapsStore.loading.collectAsState()
    val failed by CapsStore.failed.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { CapsStore.load() }
    QuetailScreen(
        title = str(R.string.chat_device_capabilities), onBack = { router.back() }, refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; CapsStore.load(); refreshing = false } },
    ) {
        introItem(str(R.string.me_caps_intro))
        if (caps.isEmpty()) {
            // 「读不出来」和「没有」分开说（台账 capabilities-failure-shown-empty）：拉失败时写「还没有能力上报」，
            // 人会以为电脑那边的引擎出了事，去查一个没坏的东西。
            if (failed && !loading) {
                settingSection("caps", str(R.string.chat_device_capabilities), listOf(QuetailSettingRow(str(R.string.me_caps_not_read), enabled = false)),
                    footer = str(R.string.me_caps_read_failed_footer))
            } else {
                settingSection("caps", str(R.string.chat_device_capabilities), listOf(QuetailSettingRow(if (loading) str(R.string.me_caps_loading) else str(R.string.me_caps_empty), enabled = false)),
                    footer = str(R.string.me_caps_empty_footer))
            }
            return@QuetailScreen
        }
        // 一台设备的一个 provider = 一组。组头带设备名：两台机器可能都有同名 provider（MeViews.swift:318）。
        caps.forEachIndexed { ci, cap ->
            cap.providers.forEachIndexed { pi, p ->
                settingSection(
                    "p-$ci-$pi", "${p.display_name.ifEmpty { p.provider }} · ${cap.device_name}",
                    if (p.skills.isEmpty()) listOf(QuetailSettingRow(str(R.string.me_provider_no_skills), enabled = false))
                    else p.skills.map { s -> QuetailSettingRow(s.name, sub = s.description.ifEmpty { null }, value = if (p.available) str(R.string.me_ready) else str(R.string.skills_unavailable)) },
                    footer = if (p.available) null else p.unavailable_reason.ifEmpty { str(R.string.me_unavailable_now) },
                )
            }
        }
    }
}

// MARK: - 连接（MeViews.swift:340）

@Composable
fun ConnScreen() {
    val c = QuetailTheme.colors
    val ws by AppGraph.socket.state.collectAsState()
    val verdict by AppGraph.http.authVerdict.collectAsState()
    val revoked by AppGraph.auth.revoked.collectAsState()
    val badToken = verdict == QuetailHttp.AuthVerdict.BadToken
    val sessionInvalid = revoked || verdict == QuetailHttp.AuthVerdict.SessionInvalid
    // 服务端不认这台手机带的凭证（总闸 401 或会话失效）：两档的下一步都只有重新登录（MeViews.swift:394）。
    val credentialRejected = sessionInvalid || badToken
    val notRecognized = stringResource(R.string.conn_loginNotRecognized)
    val status = when {
        badToken || sessionInvalid -> notRecognized
        else -> when (ws) {
            SocketState.Online -> str(R.string.me_conn_connected)
            SocketState.Connecting -> str(R.string.remote_path_connecting)
            SocketState.Offline -> str(R.string.me_conn_disconnected)
            SocketState.Unauthorized -> notRecognized
        }
    }
    // 401 那一档必须分成因（MeViews.swift:422）。这两句里不许出现「上面 / 下面」，一律点组名和钮名。
    val why: String? = when {
        badToken -> stringResource(R.string.conn_loginNotRecognizedWhy)
        sessionInvalid -> str(R.string.me_conn_http401)
        ws == SocketState.Unauthorized -> stringResource(R.string.conn_wsLoginNotRecognizedWhy)
        ws == SocketState.Offline -> str(R.string.me_conn_offline_why)
        else -> null
    }
    QuetailScreen(title = str(R.string.me_connection), onBack = { router.back() }) {
        // 地址只读：不给 chevron、不给点击 —— 一个点了没反应的箭头比没有箭头更糟。留在页面上是为了报障。
        settingSection("srv", str(R.string.me_server_section), listOf(
            QuetailSettingRow(str(R.string.me_serverUrl), value = AppGraph.prefs.serverUrl, mono = true),
            QuetailSettingRow(str(R.string.me_conn_status), sub = why, value = status),
        ), footer = str(R.string.me_conn_server_fixed_footer))
        settingSection("act", null, listOf(
            if (credentialRejected) {
                // 凭证被拒那两档的钮是**重新登录**，不是重连（稿 062：标题、原因、钮三样一起跟着分）。
                QuetailSettingRow(str(R.string.auth_sessionRevoked_ok), tint = c.orangeText, action = { goToLogin() })
            } else {
                QuetailSettingRow(str(R.string.remote_ended_retry), tint = c.orangeText, action = {
                    AppGraph.socket.reconnect()
                    router.showToast(str(R.string.me_reconnecting))
                })
            },
        ))
    }
}

/**
 * 「重新登录」（iOS AuthService.goToLogin = signOut）。iOS 文件头那条：不能只 refresh —— 问不到服务器时门是开的，
 * 钮按下去什么都不发生。Android 地基的 `auth.goToLogin()` 只翻单机标记、在「无令牌」时才落登录屏；
 * 凭证被拒时手上还攥着那把服务端已经不认的令牌，所以先 logout（清令牌、落 Out）再 goToLogin，登录屏一定盖上来。
 */
fun goToLogin() {
    AppGraph.scope.launch {
        AppGraph.auth.logout()
        AppGraph.auth.goToLogin()
    }
}

// MARK: - 通知（MeViews.swift:472）

@Composable
fun NotifyScreen() {
    val c = QuetailTheme.colors
    val ctx = AppGraph.context
    // 订阅权限变化（结果回来 / 回到前台）并读它重算状态
    val tick by com.geek.quetail.app.NotificationPermission.tick.collectAsState()
    val status = remember(tick) { com.geek.quetail.app.NotificationPermission.status() }
    var authorized by remember { mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled()) }
    androidx.compose.runtime.LaunchedEffect(tick) { authorized = status == com.geek.quetail.app.NotificationPermission.Status.Granted }
    // 回到前台（从系统设置回来）重读一次 —— iOS onAppear 时 refreshAuthorization。
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) authorized = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    QuetailScreen(title = str(R.string.me_notifications), onBack = { router.back() }) {
        settingSection("perm", str(R.string.me_system_permission), listOf(
            // Android 13+ 是 POST_NOTIFICATIONS 运行时权限；12 及以下默认开、用户可在系统设置里关 —— 两种都由 areNotificationsEnabled 说了算。
            QuetailSettingRow(str(R.string.me_notification_permission), value = if (authorized) str(R.string.me_authorized) else str(R.string.me_unauthorized)),
            // 没问过时写「开启通知」并当场弹授权框；问过了才跳系统设置（iOS 4bad681）
            QuetailSettingRow(
                if (status == com.geek.quetail.app.NotificationPermission.Status.NotAsked) str(R.string.me_enable_notifications) else str(R.string.me_open_system_settings),
                tint = c.orangeText, chevron = true, action = { com.geek.quetail.app.NotificationPermission.enableTapped() },
            ),
        ), footer = str(R.string.me_notification_footer))
        footnoteItem(str(R.string.me_notification_categories_footnote))
    }
}

/** 本 App 的系统通知设置页（iOS openSettingsURLString）。 */
private fun openNotificationSettings() {
    val ctx = AppGraph.context
    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }.onFailure {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

// MARK: - 通用（MeViews.swift:513）

/** 界面语言三档，存 `appLanguage`，取值照 iOS AppLanguage 的 rawValue（system / chinese / english）。 */
enum class AppLanguage(val wire: String) {
    System("system"), Chinese("chinese"), English("english");
    companion object { fun of(s: String?) = entries.firstOrNull { it.wire == s } ?: System }
}

/** 「跟随系统」时实际是哪种（iOS LanguageManager.resolveSystemLanguage）：系统首选英文 → English，其余中文。 */
private fun systemIsEnglish(): Boolean =
    Resources.getSystem().configuration.locales[0]?.language == "en"

/**
 * 切语言：写偏好 + AppCompatDelegate.setApplicationLocales（Android 13+ 走系统的按应用语言，12 及以下由
 * AppCompat 记住，manifest 里已挂 AppLocalesMetadataHolderService autoStoreLocales）。会重建 Activity，立即生效。
 */
fun applyLanguage(l: AppLanguage) {
    AppGraph.prefs.set(Prefs.K.language, l.wire)
    val list = when (l) {
        AppLanguage.System -> LocaleListCompat.getEmptyLocaleList()
        AppLanguage.Chinese -> LocaleListCompat.forLanguageTags("zh-CN")
        AppLanguage.English -> LocaleListCompat.forLanguageTags("en")
    }
    AppCompatDelegate.setApplicationLocales(list)
}

/** 「外观」那一行的值：外观档 · 主题名（两个独立选项，主题插件化二期；iOS MeViews.swift `appearanceValue`）。 */
@Composable
internal fun appearanceValue(): String {
    val prefs by AppGraph.prefs.snapshot.collectAsState()
    val applied by com.geek.quetail.feature.theme.ThemeStore.applied.collectAsState()
    return "${Appearance.of(prefs[Prefs.K.appearance]).label()} · ${com.geek.quetail.feature.theme.ThemeStore.shownName(applied.id, applied.name)}"
}

/** 外观的显示名（iOS QuetailAppearance.label）。 */
internal fun Appearance.label() = when (this) {
    Appearance.Light -> str(R.string.me_appearance_light)
    Appearance.Dark -> str(R.string.me_appearance_dark)
    Appearance.System -> str(R.string.settings_followSystem)
}

@Composable
fun GeneralScreen() {
    val prefs by AppGraph.prefs.snapshot.collectAsState()
    val settings by ServerSettings.settings.collectAsState()
    val tiers by ServerSettings.imageTiers.collectAsState()
    // 这一页原来不碰设置镜像：**不拉的话那一行永远是「还没拉到」**（MeViews.swift:542）。
    LaunchedEffect(Unit) { if (ServerSettings.settings.value == null) ServerSettings.load() }
    val lang = AppLanguage.of(prefs[Prefs.K.language])
    val look = appearanceValue()
    // 「跟随系统」要标出实际解析成了哪种 —— 只写「跟随系统」看不出现在到底是中文还是英文（MeViews.swift:549）。
    val langLabel = when (lang) {
        AppLanguage.Chinese -> str(R.string.me_language_chinese)
        AppLanguage.English -> "English"
        AppLanguage.System -> str(R.string.me_language_follow_system_actual, if (systemIsEnglish()) "English" else str(R.string.me_language_chinese))
    }
    QuetailScreen(title = str(R.string.me_general), onBack = { router.back() }) {
        settingSection("look", str(R.string.me_look_language_section), listOf(
            QuetailSettingRow(str(R.string.me_interface_language), value = langLabel, chevron = true, action = {
                // 设计稿只列了中文 / English，多一项「跟随系统」—— 系统本来就有这一档，藏起来等于把已有能力关掉。
                QuetailChoice.present(
                    title = str(R.string.me_interface_language),
                    items = listOf(
                    QuetailChoiceItem(str(R.string.me_language_chinese), checked = lang == AppLanguage.Chinese) { applyLanguage(AppLanguage.Chinese) },
                    QuetailChoiceItem("English", checked = lang == AppLanguage.English) { applyLanguage(AppLanguage.English) },
                    QuetailChoiceItem(str(R.string.settings_followSystem), checked = lang == AppLanguage.System) { applyLanguage(AppLanguage.System) },
                ),
                    subtitle = str(R.string.me_language_change_now),
                )
            }),
            // 外观（含主题）挪成了一页（主题插件化二期，iOS MeViews.swift:565）：这一行推过去，不再就地弹三档。
            QuetailSettingRow(str(R.string.theme_appearance), value = look, chevron = true, action = { router.go(Route.SetAppearance) }),
        ), footer = str(R.string.me_language_footer))
        // 发图画质自成一组：组尾那三句只跟它有关，挂在「外观与语言」下面会解释错上面两行（MeViews.swift:532）。
        settingSection("img", AppGraph.context.getString(R.string.imgQ_secSend), listOf(
            imageQualityRow(ImagePurpose.Chat, AppGraph.context.getString(R.string.imgQ_rowChat), settings, tiers),
        ), footer = AppGraph.context.getString(R.string.imgQ_foot))
    }
}

// MARK: - 关于（MeViews.swift:601）

@Composable
fun AboutScreen() {
    // 版本号从构建配置读，**不写死** —— 写死的版本号在下一次发版时一定忘了改（MeViews.swift:619）。
    val version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android"
    val name = stringResource(R.string.brand_name)
    val c = QuetailTheme.colors
    QuetailScreen(title = str(R.string.me_about), onBack = { router.back() }) {
        settingSection("about", null, listOf(
            QuetailSettingRow(name, value = version),
            QuetailSettingRow(str(R.string.me_client_id), value = AppGraph.prefs.clientId, mono = true, action = {
                copyPlainText(AppGraph.prefs.clientId); router.showToast(str(R.string.chat_copied))
            }),
        ))
        // #34：隐私政策与用户协议的常驻入口（市场审核要求 App 内可访问；iOS 同，MeViews.swift 关于页）。
        settingSection("legal", null, listOf(
            QuetailSettingRow(str(R.string.privacy_policy_title), tile = QuetailTile(QuetailIconPaths.externalLink, c.c8), action = {
                openLegalUrl("https://www.quetail.com/privacy")
            }),
            QuetailSettingRow(str(R.string.user_agreement_title), tile = QuetailTile(QuetailIconPaths.externalLink, c.c8), action = {
                openLegalUrl("https://www.quetail.com/terms")
            }),
        ))
        // 产品介绍两句（设计侧批次 290 §五 B）：中文带昵称和名字由来；英文不用昵称。鸟的意象一页最多一处，名字由来那句就是这一处。
        // 手写：iOS 关于页这两句也是 Swift 字面拼品牌常量，文案表里没有 key。
        // ⚠️ 稿上还有一颗［检查更新］：Android 现在没有更新渠道（不走应用商店、也没有版本接口），一颗点了什么都不发生的钮比不放更糟，先不放。
        item("intro") {
            val en = QuetailDateText.english
            Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(str(R.string.about_intro, Brand.displayName, Brand.nickname),
                    color = c.text, style = TextStyle(fontSize = 15.sp, lineHeight = 22.sp))
                Text(str(R.string.about_name_origin, Brand.productNameEn),
                    color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp))
            }
        }
        footnoteItem(str(R.string.about_phone_role))
    }
}

/** 打开外部的法律文档页（隐私政策 / 用户协议）。 */
private fun openLegalUrl(url: String) {
    AppGraph.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}
