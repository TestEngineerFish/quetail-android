package com.geek.quetail.app

// 首次启动的隐私政策同意（#34）。国内安卓市场审核与《个人信息保护法》的常见要求：
// 首次启动先展示隐私政策并取得同意，同意前不收集个人信息、不联网上报设备信息。
// 同意记录走 AppGraph.prefs（App 自己的数据目录）；卸载重装会重新问，符合「同意只在本机」的语义。
// 挡住请求的方式是四层：
//   1. QuetailApp 里 decideGate（会打 /auth/config）只在同意后跑；
//   2. AppForeground.onStart 同意前不起长连接，也不向邮箱等 listeners 投「前台」；
//   3. MainActivity / ShareActivity 未同意不挂会发起请求的界面，OIDC 回跳先攥着；
//   4. QuetailHttp / ChatSocket / MailWire 的出口另有硬闸，入口漏判也不出站。
// 同意当刻补跑被拦掉的登录门与前台周期 —— 同意后 onStart 不会再触发，不补等于没网络功能。

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailWordmark
import kotlinx.coroutines.launch

/** 同意落盘后补跑启动期被拦掉的一套。MainActivity 与 ShareActivity 共用，避免只在主入口补、分享入口没有。 */
private fun completePrivacyConsent() {
    AppGraph.scope.launch { AppGraph.auth.decideGate() }
    AppForeground.notifyConsentGranted()
}

/** 首次启动的全屏同意页。同意 → 记时间、补跑启动，再进壳 / 分享面板；不同意 → 退出（不退出就没有任何可用功能，退出是最诚实的出口）。 */
@Composable
fun PrivacyConsentScreen(onAgree: () -> Unit = {}) {
    val ctx = LocalContext.current
    val c = QuetailTheme.colors
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        QuetailWordmark(size = 44.dp)
        Spacer(Modifier.height(6.dp))
        Text(uiStr(R.string.privacy_consent_heading), color = c.text, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.W600))
        Text(
            uiStr(R.string.privacy_consent_body, Brand.displayName),
            color = c.muted, style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
        )
        Text(
            uiStr(R.string.privacy_policy_title), color = c.orangeText, style = TextStyle(fontSize = 14.sp, textDecoration = TextDecoration.Underline),
            modifier = Modifier.clickable {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.quetail.com/privacy")))
            },
        )
        Text(
            uiStr(R.string.user_agreement_title), color = c.orangeText, style = TextStyle(fontSize = 14.sp, textDecoration = TextDecoration.Underline),
            modifier = Modifier.clickable {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.quetail.com/terms")))
            },
        )
        Text(uiStr(R.string.privacy_consent_confirm_hint), color = c.faint, style = TextStyle(fontSize = 12.sp))
        Spacer(Modifier.height(10.dp))
        QuetailButton(uiStr(R.string.privacy_consent_agree), onClick = {
            AppGraph.prefs.recordPrivacyConsent()
            completePrivacyConsent()
            onAgree()
        })
        QuetailButton(uiStr(R.string.privacy_consent_disagree), onClick = {
            // 退出 App：隐私同意是使用的硬前提，不同意就没有可用的功能。
            (ctx as? android.app.Activity)?.finishAffinity()
        }, kind = QuetailButtonKind.Secondary)
    }
}

