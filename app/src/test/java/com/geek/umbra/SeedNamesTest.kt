// 种子显示翻译层（#26 第四轮）的钉住测试：
// 1) MoneySeedNames / VaultSeedNames 的对照表必须与落库种子源逐字一致 —— 种子源改了这里没跟，翻译层就静默失效。
//    反向验证抓到过设计缺陷：漏映射时 catDisplay 走「原样返回」，输出与翻译后（JVM 中文回落）同文，
//    光看输出分不出来 —— 所以断言直接钉映射表的键覆盖率与种子原文，不只钉输出。
// 2) 「仍是种子中文名才翻译、用户改过的原样」这条产品原则本身要钉住。
// JVM 下 uiStr 走资源回落、界面语言默认中文，所以翻译后的显示名在 JVM 里与原种子中文逐字相同。
package com.geek.umbra

import com.geek.umbra.feature.money.MoneyLocalRules
import com.geek.umbra.feature.money.MoneySeedNames
import com.geek.umbra.feature.vault.VaultDefaults
import com.geek.umbra.feature.vault.VaultMigrate3
import com.geek.umbra.feature.vault.VaultNodeDefaults
import com.geek.umbra.feature.vault.VaultSeedNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedNamesTest {

    /** 记账：每个种子分类 slug 都必须有映射、且映射里的种子中文名与落库种子源逐字一致；用户改过的名字原样。 */
    @Test
    fun moneyCatSeedsAllMapped() {
        for (cat in MoneyLocalRules.seedCats()) {
            val entry = MoneySeedNames.cats[cat.slug]
            assertTrue("MoneySeedNames.cats 缺 slug=${cat.slug} 的映射", entry != null)
            assertEquals("slug=${cat.slug} 的种子中文名与落库种子源不一致", cat.name, entry!!.first)
            assertEquals(cat.name, MoneySeedNames.catDisplay(cat.slug, cat.name))
            val renamed = cat.name + "x"
            assertEquals(renamed, MoneySeedNames.catDisplay(cat.slug, renamed))
        }
    }

    /** 记账：每个种子子分类的中文名都必须在映射表里；非种子名原样。 */
    @Test
    fun moneySubSeedsAllMapped() {
        val allSubs = MoneyLocalRules.seedCats().flatMap { it.subList }.toSet()
        assertTrue("种子子分类数量异常：${allSubs.size}", allSubs.size > 30)
        for (sub in allSubs) {
            assertTrue("种子子分类「$sub」在 MoneySeedNames.subs 里没有映射", MoneySeedNames.subs.containsKey(sub))
            assertEquals(sub, MoneySeedNames.subDisplay(sub))
        }
        assertEquals("自定义子类", MoneySeedNames.subDisplay("自定义子类"))
    }

    /** 保险箱：typeSeeds 的每个分组种子名都必须在映射表里；改过的原样。 */
    @Test
    fun vaultTypeSeedsAllMapped() {
        for ((seedName, _) in VaultDefaults.typeSeeds) {
            assertTrue("保险箱分组种子「$seedName」在 VaultSeedNames.typeSeedsMap 里没有映射", VaultSeedNames.typeSeedsMap.containsKey(seedName))
            assertEquals(seedName, VaultSeedNames.typeDisplay(seedName))
            val renamed = seedName + "x"
            assertEquals(renamed, VaultSeedNames.typeDisplay(renamed))
        }
    }

    /** 迁移默认节点标题：TITLES 五个值 + 孤儿附件标题都必须在映射表里；普通标题原样。 */
    @Test
    fun vaultTreeTitlesAllMapped() {
        for ((_, zh) in VaultNodeDefaults.TITLES) {
            assertTrue("迁移默认标题「$zh」在 VaultSeedNames.treeTitles 里没有映射", VaultSeedNames.treeTitles.containsKey(zh))
            assertEquals(zh, VaultSeedNames.treeTitleDisplay(zh))
        }
        // fmt2 分组种子四值也必须在：迁移会把 type 名复制成 fmt3 cat 节点标题，同样是没改过的内置种子名。
        for ((seedName, _) in VaultDefaults.typeSeeds) {
            assertTrue("cat 节点标题「$seedName」（fmt2 分组迁移而来）没有映射", VaultSeedNames.treeTitles.containsKey(seedName))
        }
        assertTrue("孤儿附件标题没有映射", VaultSeedNames.treeTitles.containsKey(VaultMigrate3.ORPHAN_ATT_TITLE))
        // 迁移 278/285 行另外两个落库默认标题（#26 第五轮验收点名）。
        assertTrue("迁移默认标题「密文」没有映射", VaultSeedNames.treeTitles.containsKey("密文"))
        assertTrue("迁移默认标题「未知控件」没有映射", VaultSeedNames.treeTitles.containsKey("未知控件"))
        assertEquals(VaultMigrate3.ORPHAN_ATT_TITLE, VaultSeedNames.treeTitleDisplay(VaultMigrate3.ORPHAN_ATT_TITLE))
        assertEquals("我的服务器", VaultSeedNames.treeTitleDisplay("我的服务器"))
    }

    /** 表格种子列头：「项」「内容」在映射表里；用户列头原样。 */
    @Test
    fun vaultTableColsMapped() {
        assertTrue("列头「项」没有映射", VaultSeedNames.tableCols.containsKey("项"))
        assertTrue("列头「内容」没有映射", VaultSeedNames.tableCols.containsKey("内容"))
        assertEquals("项", VaultSeedNames.tableColDisplay("项"))
        assertEquals("内容", VaultSeedNames.tableColDisplay("内容"))
        assertEquals("端口", VaultSeedNames.tableColDisplay("端口"))
    }

    /** 反向证明翻译层真的在干活：种子键的英文资源值存在、非空、不含中文，且与中英不同。 */
    @Test
    fun englishResourcesExistAndDiffer() {
        val en = java.io.File("src/main/res/values-en/strings.xml").readText()
        val zh = java.io.File("src/main/res/values/strings.xml").readText()
        val keys = listOf("mcseed_food", "mcseed_other_in", "msub_breakfast", "msub_redpacket", "vtseed_login", "vtseed_orphan_att", "vtseed_col_item")
        for (k in keys) {
            val enVal = Regex("""<string name="$k">([^<]*)</string>""").find(en)?.groupValues?.get(1)
            val zhVal = Regex("""<string name="$k">([^<]*)</string>""").find(zh)?.groupValues?.get(1)
            assertTrue("$k 缺英文值", enVal != null && enVal.isNotEmpty())
            assertTrue("$k 缺中文值", zhVal != null && zhVal.isNotEmpty())
            assertNotEquals("$k 中英值不该相同", zhVal, enVal)
            assertTrue("$k 英文值含中文：$enVal", !enVal!!.any { it in '一'..'鿿' })
        }
    }
}
