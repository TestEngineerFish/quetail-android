package com.geek.quetail.feature.autofill

import com.geek.quetail.feature.vault.Tree3
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 树形库的自动填充（方案 §五第 4 条）：树用向量 `autofill.input` 那一棵（与 PC / iOS 同一份）。 */
class AutofillTreeTest {
    private val tree: Tree3 = Tree3.from(Json.parseToJsonElement(
        javaClass.classLoader!!.getResource("vault/vaultTreeVectors.json")!!.readText(),
    ).jsonObject["autofill"]!!.jsonObject["input"]!!.jsonObject)

    private fun web(d: String) = AutofillTarget(d, "com.android.chrome")
    private fun app(p: String) = AutofillTarget("", p)

    @Test fun nameMatchWhenUrlEmpty() {
        // #43：网址空的候选不再**直推**（名称匹配是宽松的，恶意 App 把名字起成目标站就能钓鱼）。
        // 它们仍出现在解锁后的挑选面板里（treeCandidates 不变），只是不出现在输入框下面。
        assertTrue("网址空的 GitLab 不再按名称直推", AutofillRules.treeDirect(tree, web("gitlab.com")).isEmpty())
        assertTrue("网址空的 GitLab 不再按包名直推", AutofillRules.treeDirect(tree, app("com.gitlab.android")).isEmpty())
        assertTrue("有网址的不拿名称凑：Steam 的网址是 store.steampowered.com", AutofillRules.treeDirect(tree, web("steam.com")).isEmpty())
        // 面板一侧照旧：名称匹配仍参与排序（只是不直推）。
        assertTrue(AutofillRules.treeCandidates(tree, web("gitlab.com"), "").isNotEmpty())
    }

    @Test fun directSuggestionsByUrl() {
        val gh = AutofillRules.treeDirect(tree, web("github.com"))
        assertEquals(listOf("gh"), gh.map { it.recordIdentifier })
        assertEquals("sam" to "GitHub · 个人 › 工作", gh[0].line1 to gh[0].line2)
        assertTrue("回收站里 / 自动填充关掉的不出", AutofillRules.treeDirect(tree, web("old.example")).isEmpty() && AutofillRules.treeDirect(tree, web("q.example")).isEmpty())
    }

    @Test fun pickerScoresAndFilters() {
        val all = AutofillRules.treeCandidates(tree, web("aliyun.com"), "")
        assertEquals("清空搜索框看全部，同站的排最前", "cloud:ali", all.first().recordIdentifier)
        assertEquals(7, all.size)
        val scoped = AutofillRules.treeCandidates(tree, web("aliyun.com"), "aliyun.com")
        assertEquals("还停在预填的域名上：只给这个站的", listOf("cloud:ali"), scoped.map { it.recordIdentifier })
        val typed = AutofillRules.treeCandidates(tree, web(""), "jira")
        assertEquals(listOf("deep"), typed.map { it.recordIdentifier })
        assertFalse("密码不参与搜索", AutofillRules.treeCandidates(tree, web(""), "pw-ali").any())
    }
}
