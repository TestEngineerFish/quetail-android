package com.geek.quetail.feature.mail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailButtonKind
import com.geek.quetail.feature.vault.Node3
import com.geek.quetail.feature.vault.VaultState
import com.geek.quetail.feature.vault.VaultStore
import com.geek.quetail.feature.vault.vBool
import com.geek.quetail.feature.vault.vString

/** 对齐 iOS MailVaultRules。只在用户解锁的当前库中查找 PC 的邮箱类别，匹配阶段不取密码。 */
internal fun mailVaultMatch(state: VaultState, email: String, providerId: String): Node3? {
    if (!state.unlocked || state.needsReunlock) return null
    val nodes = state.tree?.nodes ?: return null
    val address = email.trim().lowercase()
    val parts = address.split('@')
    if (parts.size != 2 || parts.any { it.isEmpty() }) return null
    // 自定义主机不允许接收保险箱副本，已知邮箱域名只能选自己的平台。
    val trusted = when (parts.last()) {
        "gmail.com", "googlemail.com" -> "gmail"
        "qq.com", "foxmail.com", "vip.qq.com" -> "qq"
        else -> "aliyun-qiye"
    }
    if (providerId != trusted) return null
    val homes = nodes.filter { it.live && it.parent == null && it.kind == "cat" && it.data["mailHome"].vBool }
        .map { it.id }.toSet()
    return nodes.singleOrNull { it.live && it.kind == "acct" && it.parent in homes && it.title.lowercase() == address }
}

/** 点击时重新读取锁状态，避免锁屏或切库时把旧副本填入。 */
@Composable
internal fun MailVaultButton(email: String, providerId: String, use: (String) -> Unit) {
    val state by VaultStore.state.collectAsStateWithLifecycle()
    if (mailVaultMatch(state, email, providerId) == null) return
    QuetailButton(uiStr(R.string.mail_fillFromVault), {
        val node = mailVaultMatch(VaultStore.state.value, email, providerId) ?: return@QuetailButton
        node.data["pwd"].vString.takeIf { it.isNotEmpty() }?.let(use)
    }, kind = QuetailButtonKind.Secondary)
}
