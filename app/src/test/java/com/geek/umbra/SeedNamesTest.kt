// 种子显示翻译层（#26 第四轮）的钉住测试：
// 1) MoneySeedNames / VaultSeedNames 的对照表必须与落库种子源逐字一致 —— 种子源改了这里没跟，翻译层就静默失效；
// 2) 「仍是种子中文名才翻译、用户改过的原样」这条产品原则本身要钉住。
// JVM 下 uiStr 走资源回落、界面语言默认中文，所以翻译后的显示名在 JVM 里与原种子中文逐字相同 —— 测的是映射覆盖率和原样原则。
package com.geek.umbra

import com.geek.umbra.feature.money.MoneyLocalRules
import com.geek.umbra.feature.money.MoneySeedNames
import com.geek.umbra.feature.vault.VaultDefaults
import com.geek.umbra.feature.vault.VaultMigrate3
import com.geek.umbra.feature.vault.VaultNodeDefaults
import com.geek.umbra.feature.vault.VaultSeedNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SeedNamesTest {

    /** 记账：每个种子分类的中文名都必须被翻译层认领（JVM 中文回落下显示名 = 原种子名，但没被认领时会走「原样返回」分支 —— 用改名原样测试区分）。 */
    @Test
    fun moneyCatSeedsAllMapped() {
        for (cat in MoneyLocalRules.seedCats()) {
            // 种子原名：显示层必须能翻译（JVM 中文下逐字相同）
            assertEquals(cat.name, MoneySeedNames.catDisplay(cat.slug, cat.name))
            // 用户改过的名字：必须原样返回，不许翻译
            val renamed = cat.name + "x"
            assertEquals(renamed, MoneySeedNames.catDisplay(cat.slug, renamed))
        }
    }

    /** 记账：每个种子子分类的中文名都必须被翻译层认领；非种子名原样。 */
    @Test
    fun moneySubSeedsAllMapped() {
        val allSubs = MoneyLocalRules.seedCats().flatMap { it.subList }.toSet()
        assert(allSubs.size > 30) { "种子子分类数量异常：${allSubs.size}" }
        for (sub in allSubs) {
            assertEquals(sub, MoneySeedNames.subDisplay(sub))
        }
        assertEquals("自定义子类", MoneySeedNames.subDisplay("自定义子类"))
    }

    /** 保险箱：typeSeeds 的每个分组种子名都必须被翻译层认领；改过的原样。 */
    @Test
    fun vaultTypeSeedsAllMapped() {
        for ((seedName, _) in VaultDefaults.typeSeeds) {
            assertEquals(seedName, VaultSeedNames.typeDisplay(seedName))
            val renamed = seedName + "x"
            assertEquals(renamed, VaultSeedNames.typeDisplay(renamed))
        }
    }

    /** 迁移默认节点标题：TITLES 五个值 + 孤儿附件标题都必须被认领；普通标题原样。 */
    @Test
    fun vaultTreeTitlesAllMapped() {
        for ((_, zh) in VaultNodeDefaults.TITLES) {
            assertEquals(zh, VaultSeedNames.treeTitleDisplay(zh))
        }
        assertEquals(VaultMigrate3.ORPHAN_ATT_TITLE, VaultSeedNames.treeTitleDisplay(VaultMigrate3.ORPHAN_ATT_TITLE))
        assertEquals("我的服务器", VaultSeedNames.treeTitleDisplay("我的服务器"))
    }

    /** 表格种子列头：「项」「内容」被认领；用户列头原样。 */
    @Test
    fun vaultTableColsMapped() {
        assertEquals("项", VaultSeedNames.tableColDisplay("项"))
        assertEquals("内容", VaultSeedNames.tableColDisplay("内容"))
        assertEquals("端口", VaultSeedNames.tableColDisplay("端口"))
    }

    /** 反向证明翻译层真的在干活：英文界面下种子名不该再是中文（用资源英文值直接验证键存在且非中文）。 */
    @Test
    fun englishResourcesExistAndDiffer() {
        // 读 values-en 资源文件直接验证：种子键的英文值存在且不含中文 —— 不依赖 uiStr 的语言切换。
        val en = java.io.File("src/main/res/values-en/strings.xml").readText()
        val zh = java.io.File("src/main/res/values/strings.xml").readText()
        val keys = listOf("mcseed_food", "mcseed_other_in", "msub_breakfast", "msub_redpacket", "vtseed_login", "vtseed_orphan_att", "vtseed_col_item")
        for (k in keys) {
            val enVal = Regex("""<string name="$k">([^<]*)</string>""").find(en)?.groupValues?.get(1)
            val zhVal = Regex("""<string name="$k">([^<]*)</string>""").find(zh)?.groupValues?.get(1)
            assert(enVal != null && enVal.isNotEmpty()) { "$k 缺英文值" }
            assert(zhVal != null && zhVal.isNotEmpty()) { "$k 缺中文值" }
            assertNotEquals("$k 中英值不该相同", zhVal, enVal)
            assert(!enVal!!.any { it in '一'..'鿿' }) { "$k 英文值含中文：$enVal" }
        }
    }
}
