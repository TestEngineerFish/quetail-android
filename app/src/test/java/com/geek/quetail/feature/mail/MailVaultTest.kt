package com.geek.quetail.feature.mail

import com.geek.quetail.feature.vault.Node3
import com.geek.quetail.feature.vault.Tree3
import com.geek.quetail.feature.vault.VaultState
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 只构造空记录测试定位，不读写设备凭据。 */
class MailVaultTest {
    /** 与 iOS 共用地址、类别及删除用例，另覆盖锁定和重新解锁。 */
    @Test fun matchesOnlyOneLiveAccountInUnlockedMailHome() {
        val home = Node3("mail", "cat", data = mapOf("mailHome" to JsonPrimitive(true)))
        val account = Node3("item", "acct", "demo@qq.com", parent = "mail")
        val unlocked = VaultState(unlocked = true, tree = Tree3(listOf(home, account)))
        val address = "Demo@qq.com"
        assertEquals(account, mailVaultMatch(unlocked, address, "qq"))
        for (provider in listOf("custom", "gmail", "aliyun-qiye")) assertNull(mailVaultMatch(unlocked, address, provider))
        assertNull(mailVaultMatch(unlocked, "another@qq.com", "qq"))
        assertNull(mailVaultMatch(unlocked.copy(unlocked = false), address, "qq"))
        assertNull(mailVaultMatch(unlocked.copy(needsReunlock = true), address, "qq"))
        for (nodes in listOf(listOf(account), listOf(home, account, account), listOf(home, account.copy(gone = true)))) {
            assertNull(mailVaultMatch(unlocked.copy(tree = Tree3(nodes)), address, "qq"))
        }
    }
}
