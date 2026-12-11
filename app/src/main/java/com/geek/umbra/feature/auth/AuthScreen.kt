package com.geek.umbra.feature.auth

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.umbra.R
import com.geek.umbra.app.uiStr
import com.geek.umbra.app.Brand
import com.geek.umbra.app.AppGraph
import com.geek.umbra.designsystem.UmbraButton
import com.geek.umbra.designsystem.UmbraCard
import com.geek.umbra.designsystem.UmbraErrorCard
import com.geek.umbra.designsystem.UmbraFieldLabel
import com.geek.umbra.designsystem.UmbraStripAction
import com.geek.umbra.designsystem.UmbraTextField
import com.geek.umbra.designsystem.UmbraTheme
import com.geek.umbra.designsystem.UmbraTone
import com.geek.umbra.designsystem.UmbraType
import com.geek.umbra.net.AuthFailure
import com.geek.umbra.net.Gate
import com.geek.umbra.net.HttpResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 登录屏的几种视图（iOS AuthScreen.swift:22-32，grace 合进登录成功的吐司）。 */
private enum class AuthView { Login, Register, VerifySent, VerifyNotSent, Forgot, ResetSent }

/** 主密码最少位数（iOS AuthConst.minPasswordHint）。 */
const val MIN_PASSWORD = 10

/**
 * 登录屏 —— 整屏，不是浮层（iOS Features/Auth/AuthScreen.swift）。
 * 布局：字标 → 卡（错误卡 + 表单 + 主钮 + 「注册新账号 · 忘了密码」）→「先单机使用」+ 说明 → 底部连通行。
 */
@Composable
fun AuthScreen(gate: Gate) {
    val c = UmbraTheme.colors
    val auth = AppGraph.auth
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var config by remember { mutableStateOf(auth.config) }
    var view by remember { mutableStateOf(if (gate == Gate.Register) AuthView.Register else AuthView.Login) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var fail by remember { mutableStateOf<AuthFailure?>(null) }
    var lockLeft by remember { mutableIntStateOf(0) }
    var waitingOidc by remember { mutableStateOf(false) }

    // 登录方式没问到（断网 / 冷启动网还没通）就一直补问：3 → 6 → … 封顶 30 秒。问到一次就停。
    // 不补问的话，问不到时这一屏会一直是账号密码表单，等网好了也不会换成 Casdoor 的那颗钮。
    LaunchedEffect(Unit) {
        var wait = 3_000L
        while (config == null) {
            auth.fetchConfig()?.let { config = it; return@LaunchedEffect }
            delay(wait); wait = (wait * 2).coerceAtMost(30_000L)
        }
    }
    LaunchedEffect(fail) {
        val f = fail
        if (f is AuthFailure.Locked) {
            lockLeft = f.seconds
            while (lockLeft > 0) { delay(1000); lockLeft-- }
        }
    }

    val oidc = config?.isOidc == true
    val firstAccount = gate == Gate.Register

    fun submit() {
        if (busy) return
        busy = true; fail = null
        scope.launch {
            // 还不知道这台服务器怎么登录时，按下去先再问一次：是 Casdoor 就换成开登录页那颗钮，不把账号密码发给不收它的接口。
            if (config == null) auth.fetchConfig()?.let { config = it }
            if (config?.isOidc == true) { busy = false; return@launch }
            when (view) {
                AuthView.Login -> fail = auth.loginLocal(email, password)
                AuthView.Register -> {
                    val (f, sent) = auth.register(email, password, name, invite)
                    fail = f
                    if (f == null) {
                        // 注册成功后直接登录
                        val lf = auth.loginLocal(email, password)
                        if (lf != null) view = if (sent) AuthView.VerifySent else AuthView.VerifyNotSent
                    }
                }
                AuthView.Forgot -> { fail = auth.forgot(email); if (fail == null) view = AuthView.ResetSent }
                else -> Unit
            }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().background(c.bg).statusBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Wordmark()
        UmbraCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (gate == Gate.SessionInvalid && fail == null) {
                    UmbraErrorCard(
                        uiStr(R.string.s_c434db74),
                        body = uiStr(R.string.auth_expired),
                        tone = UmbraTone.Warning,
                    )
                }
                fail?.let { FailCard(it, lockLeft) }
                when {
                    oidc -> {
                        Text(uiStr(R.string.auth_signin_title, Brand.productName), color = c.text, style = UmbraType.sectionTitle)
                        Text(
                            if (waitingOidc) uiStr(R.string.auth_waiting)
                            else uiStr(R.string.auth_flow_hint),
                            color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
                        )
                        UmbraButton(uiStr(R.string.auth_open_login), {
                            val url = config?.let { auth.beginOidc(it) }
                            if (url == null) fail = AuthFailure.Rejected(uiStr(R.string.auth_bad_url))
                            else {
                                waitingOidc = true
                                CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
                            }
                        }, Modifier.fillMaxWidth())
                    }
                    view == AuthView.VerifySent || view == AuthView.VerifyNotSent -> {
                        Text(if (view == AuthView.VerifySent) uiStr(R.string.auth_check_mail) else uiStr(R.string.auth_verify_fail), color = c.text, style = UmbraType.sectionTitle)
                        Text(
                            if (view == AuthView.VerifySent) uiStr(R.string.auth_verify_sent)
                            else uiStr(R.string.auth_verify_never),
                            color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
                        )
                        UmbraButton(uiStr(R.string.auth_back_login), { view = AuthView.Login; fail = null }, Modifier.fillMaxWidth())
                    }
                    view == AuthView.ResetSent -> {
                        Text(uiStr(R.string.auth_reset_sent), color = c.text, style = UmbraType.sectionTitle)
                        Text(uiStr(R.string.auth_reset_hint), color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp))
                        UmbraButton(uiStr(R.string.auth_back_login), { view = AuthView.Login; fail = null }, Modifier.fillMaxWidth())
                    }
                    else -> {
                        val title = when (view) {
                            AuthView.Register -> if (firstAccount) uiStr(R.string.auth_first) else uiStr(R.string.auth_register)
                            AuthView.Forgot -> uiStr(R.string.auth_forgot)
                            else -> uiStr(R.string.account_signin_section)
                        }
                        Text(title, color = c.text, style = UmbraType.sectionTitle)
                        if (view == AuthView.Register && firstAccount) {
                            Text(uiStr(R.string.s_210c7c86), color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp))
                        }
                        if (view == AuthView.Forgot) {
                            Text(uiStr(R.string.s_e9c0adaf), color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp))
                        }
                        UmbraFieldLabel(uiStr(R.string.account_email))
                        UmbraTextField(email, { email = it }, placeholder = "you@example.com", error = fail is AuthFailure.BadCredentials,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        if (view != AuthView.Forgot) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                UmbraFieldLabel(uiStr(R.string.s_c839a8ff), Modifier.weight(1f))
                                UmbraStripAction(if (showPwd) uiStr(R.string.s_bb0e7e01) else uiStr(R.string.s_71b6771b), c.orangeText, { showPwd = !showPwd })
                            }
                            UmbraTextField(
                                password, { password = it }, error = fail is AuthFailure.BadCredentials,
                                visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            )
                            if (view == AuthView.Register) {
                                Text(uiStr(R.string.auth_pw_hint, MIN_PASSWORD), color = c.muted, style = UmbraType.meta)
                            }
                        }
                        if (view == AuthView.Register) {
                            UmbraFieldLabel(uiStr(R.string.s_c10bbf5d))
                            UmbraTextField(name, { name = it })
                            Text(uiStr(R.string.auth_name_hint), color = c.muted, style = UmbraType.meta)
                            if (!firstAccount) {
                                UmbraFieldLabel(uiStr(R.string.auth_invite))
                                UmbraTextField(invite, { invite = it }, error = fail is AuthFailure.BadInvite, mono = true)
                                Text(
                                    if (fail is AuthFailure.BadInvite) uiStr(R.string.auth_invite_bad) else uiStr(R.string.auth_invite_hint),
                                    color = if (fail is AuthFailure.BadInvite) c.dangerText else c.muted, style = UmbraType.meta,
                                )
                            }
                        }
                        // 只要该填的格子都有内容就能点 —— 账号格不要求像邮箱、密码不在端上卡长度，对不对一律交给服务端判
                        // （sam 2026-10-17：「不应在登录时拦截，是否正确由后台校验」；iOS 登录屏同样不做这些拦截）。
                        // 锁定倒计时那几十秒照旧不让点：那是服务端刚说过的「先别试」。
                        val ready = email.isNotBlank() && when (view) {
                            AuthView.Login, AuthView.Register -> password.isNotEmpty()
                            else -> true
                        } && lockLeft == 0
                        UmbraButton(
                            when (view) { AuthView.Register -> uiStr(R.string.auth_register); AuthView.Forgot -> uiStr(R.string.auth_send_reset); else -> if (busy) uiStr(R.string.auth_signing_in) else uiStr(R.string.account_signin_section) },
                            { submit() }, Modifier.fillMaxWidth(), enabled = ready && !busy,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            if (view == AuthView.Login) {
                                UmbraStripAction(uiStr(R.string.auth_new_account), c.orangeText, { view = AuthView.Register; fail = null })
                                Text("·", color = c.faint)
                                UmbraStripAction(uiStr(R.string.auth_forgot), c.orangeText, { view = AuthView.Forgot; fail = null })
                            } else UmbraStripAction(uiStr(R.string.auth_back_login), c.orangeText, { view = AuthView.Login; fail = null })
                        }
                    }
                }
            }
        }
        if (gate != Gate.SessionInvalid) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    uiStr(R.string.s_abf99fa0), color = c.orangeText, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { auth.useStandalone(); AppGraph.router.tab = com.geek.umbra.navigation.Tab.standaloneHome }.padding(horizontal = 12.dp, vertical = 12.dp),
                )
                Text(
                    uiStr(R.string.auth_local_hint, Brand.productName),
                    color = c.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp), textAlign = TextAlign.Center,
                )
            }
        }
        Reachability()
    }
}

@Composable
private fun Wordmark() {
    val c = UmbraTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(c.orange), contentAlignment = Alignment.Center) {
            Text(Brand.monogram, color = c.onAccent, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
        }
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.brand_name), color = c.text, style = TextStyle(fontSize = 17.sp, fontWeight = UmbraType.weight560))
    }
}

@Composable
private fun FailCard(f: AuthFailure, lockLeft: Int) {
    when (f) {
        AuthFailure.Offline -> UmbraErrorCard(uiStr(R.string.auth_server_down), body = uiStr(R.string.auth_server_down_hint))
        AuthFailure.BadCredentials -> UmbraErrorCard(uiStr(R.string.auth_bad_creds), body = uiStr(R.string.auth_bad_creds_hint))
        is AuthFailure.Locked -> UmbraErrorCard(
            uiStr(R.string.auth_locked),
            body = if (lockLeft > 0) uiStr(R.string.auth_locked_secs, lockLeft) else uiStr(R.string.auth_locked_hint),
            tone = UmbraTone.Warning,
        )
        AuthFailure.BadInvite -> Unit // 画在邀请码那一栏下面
        AuthFailure.NoMailer -> UmbraErrorCard(uiStr(R.string.auth_no_mail), body = uiStr(R.string.auth_no_mail_hint), tone = UmbraTone.Warning)
        AuthFailure.NoAccountApi -> UmbraErrorCard(uiStr(R.string.auth_no_accounts), body = uiStr(R.string.auth_no_accounts_hint), tone = UmbraTone.Warning)
        is AuthFailure.Rejected -> UmbraErrorCard(uiStr(R.string.auth_step_fail), body = f.detail)
        is AuthFailure.Other -> UmbraErrorCard(uiStr(R.string.auth_step_fail), body = f.detail ?: "HTTP ${f.status}")
    }
}

/** 底部连通行：直接请求 /health（不带凭证），显示延迟或「连不上 · 地址」。 */
@Composable
private fun Reachability() {
    val c = UmbraTheme.colors
    var text by remember { mutableStateOf("…") }
    var ok by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val t0 = System.currentTimeMillis()
        val r = AppGraph.http.raw("GET", "/health", authed = false)
        ok = r is HttpResult.Ok
        text = if (ok) uiStr(R.string.auth_reachable, System.currentTimeMillis() - t0) else uiStr(R.string.auth_unreachable, AppGraph.prefs.serverUrl)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(if (ok) c.success else c.faint))
        Spacer(Modifier.width(6.dp))
        Text(text, color = c.muted, style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace))
    }
}

