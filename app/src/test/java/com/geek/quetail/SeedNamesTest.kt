// 种子显示翻译层（#26 第四轮）的钉住测试：
// 1) MoneySeedNames / VaultSeedNames 的对照表必须与落库种子源逐字一致 —— 种子源改了这里没跟，翻译层就静默失效。
//    反向验证抓到过设计缺陷：漏映射时 catDisplay 走「原样返回」，输出与翻译后（JVM 中文回落）同文，
//    光看输出分不出来 —— 所以断言直接钉映射表的键覆盖率与种子原文，不只钉输出。
// 2) 「仍是种子中文名才翻译、用户改过的原样」这条产品原则本身要钉住。
// JVM 下 uiStr 走资源回落、界面语言默认中文，所以翻译后的显示名在 JVM 里与原种子中文逐字相同。
package com.geek.quetail

import com.geek.quetail.feature.money.MoneyLocalRules
import com.geek.quetail.feature.money.MoneySeedNames
import com.geek.quetail.feature.vault.VaultDefaults
import com.geek.quetail.feature.vault.VaultMigrate3
import com.geek.quetail.feature.vault.VaultNodeDefaults
import com.geek.quetail.feature.vault.VaultSeedNames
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

    /** 迁移默认节点标题：TITLES 五个值 + 孤儿附件标题都必须在映射表里；普通标题原样。
     *  「附件」自第八轮起在 kind 限定表 treeAttTitles（只在 img/file 节点认，防其他种类上的用户同名标题被误判）。 */
    @Test
    fun vaultTreeTitlesAllMapped() {
        for ((kind, zh) in VaultNodeDefaults.TITLES) {
            if (zh == "附件") {
                assertTrue("「附件」应在 kind 限定表 treeAttTitles", VaultSeedNames.treeAttTitles.containsKey(zh))
                assertEquals(zh, VaultSeedNames.treeTitleDisplay(zh, kind))
            } else {
                assertTrue("迁移默认标题「$zh」在 VaultSeedNames.treeTitles 里没有映射", VaultSeedNames.treeTitles.containsKey(zh))
                assertEquals(zh, VaultSeedNames.treeTitleDisplay(zh, kind))
            }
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

    /**
     * 迁移后节点标题的旧控件默认名双向识别（#26 第八轮）：label 是建控件当时界面语言的种类名，
     * 中英两份都算默认名。英文默认输入在 JVM 中文回落下必须产出中文——可区分翻译与原样。
     */
    @Test
    fun vaultTreeTitleBlockDefaultsBilingual() {
        // 英文默认名 → 译（JVM 中文回落产出中文种类名）。
        assertEquals("账号", VaultSeedNames.treeTitleDisplay("Username", "acct"))
        assertEquals("密文", VaultSeedNames.treeTitleDisplay("Secret", "text"))
        assertEquals("字段", VaultSeedNames.treeTitleDisplay("Fields", "text"))
        assertEquals("文本", VaultSeedNames.treeTitleDisplay("Text", "text"))
        assertEquals("图片", VaultSeedNames.treeTitleDisplay("Image", "img"))
        assertEquals("文件", VaultSeedNames.treeTitleDisplay("File", "file"))
        // 中文默认名补全：「字段」「文件」此前不在表。
        assertEquals("字段", VaultSeedNames.treeTitleDisplay("字段", "text"))
        assertEquals("文件", VaultSeedNames.treeTitleDisplay("文件", "file"))
        // 附件 kind 限定：img/file 译（英文 Attachments 输入产出中文可区分）；其他 kind 与无 kind 原样。
        assertEquals("附件", VaultSeedNames.treeTitleDisplay("Attachments", "file"))
        assertEquals("附件", VaultSeedNames.treeTitleDisplay("Attachments", "img"))
        assertEquals("Attachments", VaultSeedNames.treeTitleDisplay("Attachments", "text"))
        assertEquals("Attachments", VaultSeedNames.treeTitleDisplay("Attachments", "acct"))
        assertEquals("Attachments", VaultSeedNames.treeTitleDisplay("Attachments"))
        assertEquals("附件", VaultSeedNames.treeTitleDisplay("附件", "text"))
        // 用户改过的标题原样。
        assertEquals("我的服务器", VaultSeedNames.treeTitleDisplay("我的服务器", "acct"))
        assertEquals("Production", VaultSeedNames.treeTitleDisplay("Production", "text"))
    }

    /**
     * 英文默认名的映射键必须是默认名自己的资源键，不是种类键（#26 第九轮验收纠正）：
     * Username 存进库的只可能是英文界面建的控件 label，英文界面要原词显示 Username（s_90138491），
     * 不能显示成种类键的 Account（vtm_kind_acct）。JVM 中文回落下产出看不出英文差别，所以直接钉资源键本身。
     */
    @Test
    fun englishDefaultTitlesMapToOwnKeys() {
        assertEquals(R.string.s_90138491, VaultSeedNames.treeTitles["Username"])
        assertEquals(R.string.s_05811581, VaultSeedNames.treeTitles["Secret"])
        assertEquals(R.string.vrec_fields, VaultSeedNames.treeTitles["Fields"])
        assertEquals(R.string.chat_attach_file, VaultSeedNames.treeTitles["File"])
        // 附件要 reminder_field_atts（英文 Attachments 复数），不是 vtm_kind_file（Attachment 单数）。
        assertEquals(R.string.reminder_field_atts, VaultSeedNames.treeAttTitles["Attachments"])
        assertEquals(R.string.reminder_field_atts, VaultSeedNames.treeAttTitles["附件"])
        // 「账号」（fmt3 新建/迁移缺省的中文）继续走种类键——口径不混。
        assertEquals(R.string.vtm_kind_acct, VaultSeedNames.treeTitles["账号"])
    }

    /** 钉死两对键的英文资源确实不同词——否则上面选哪个键没有意义（资源文件逐字核对，JVM 拿不到英文运行时资源）。 */
    @Test
    fun acctAndAttKeysDifferInEnglish() {
        fun enVal(key: String): String {
            val re = Regex("""<string name="$key">([^<]*)</string>""")
            return re.find(java.io.File("src/main/res/values-en/strings.xml").readText())?.groupValues?.get(1)
                ?: re.find(java.io.File("src/main/res/values-en/strings_ios.xml").readText())?.groupValues?.get(1)
                ?: error("values-en 缺键 $key")
        }
        assertEquals("Username", enVal("s_90138491"))
        assertEquals("Account", enVal("vtm_kind_acct"))
        assertEquals("Attachments", enVal("reminder_field_atts"))
        assertEquals("Attachment", enVal("vtm_kind_file"))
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

    /**
     * 旧控件默认名双向对照（#26 第七轮）：六个类型的中文默认名与中文资源、英文默认名与英文资源逐字一致；
     * 附件兜底同理。对照表与资源漂移了，「仍是默认名」的判定就静默失效。
     */
    @Test
    fun vaultBlockLabelDefaultsMatchResources() {
        fun resVal(file: String, key: String): String? =
            Regex("""<string name="$key">([^<]*)</string>""").find(java.io.File(file).readText())?.groupValues?.get(1)
        fun zhVal(key: String) = resVal("src/main/res/values/strings.xml", key) ?: resVal("src/main/res/values/strings_ios.xml", key)
        fun enVal(key: String) = resVal("src/main/res/values-en/strings.xml", key) ?: resVal("src/main/res/values-en/strings_ios.xml", key)

        assertEquals("控件类型数异常", 6, VaultSeedNames.blockLabelDefaults.size)
        // 硬钉六组对照 + 资源值比对（JVM 拿不到 R 键名，键名在这里写死；资源重命名会在编译期先拦住）。
        val expect = listOf(
            "account" to Triple("账号", "Username", "s_90138491"),
            "secret" to Triple("密文", "Secret", "s_05811581"),
            "field" to Triple("字段", "Fields", "vrec_fields"),
            "text" to Triple("文本", "Text", "s_f1926e9b"),
            "images" to Triple("图片", "Image", "s_be8da62e"),
            "files" to Triple("文件", "File", "chat_attach_file"),
        )
        for ((type, exp) in expect) {
            val actual = VaultSeedNames.blockLabelDefaults[type]
            assertTrue("blockLabelDefaults 缺 $type", actual != null)
            assertEquals("$type 中文默认名", exp.first, actual!!.first)
            assertEquals("$type 英文默认名", exp.second, actual.second)
            assertEquals("$type 中文默认名与中文资源漂移", zhVal(exp.third), actual.first)
            assertEquals("$type 英文默认名与英文资源漂移", enVal(exp.third), actual.second)
        }
        val (azh, aen, _) = VaultSeedNames.attsLabelDefault
        assertEquals("附件中文默认与资源漂移", zhVal("reminder_field_atts"), azh)
        assertEquals("附件英文默认与英文资源漂移", enVal("reminder_field_atts"), aen)
    }

    /** 控件标签显示行为：中文/英文默认名都译（JVM 中文回落下，英文默认输入必须产出中文资源值 —— 能区分），用户改过的原样。 */
    @Test
    fun vaultBlockLabelDisplayBehavior() {
        // 英文默认名输入 → JVM 中文界面回落产出中文种类名：证明英文默认确实被识别并翻译（不是原样透传）。
        assertEquals("账号", VaultSeedNames.blockLabelDisplay("account", "Username"))
        assertEquals("密文", VaultSeedNames.blockLabelDisplay("secret", "Secret"))
        assertEquals("附件", VaultSeedNames.blockLabelDisplay("images", "Attachments"))
        assertEquals("附件", VaultSeedNames.blockLabelDisplay("files", "附件"))
        // 中文默认名同样命中（输出与输入同文，靠上一项的存在证明机制不是恒原样）。
        assertEquals("账号", VaultSeedNames.blockLabelDisplay("account", "账号"))
        // 用户改过的标签原样。
        assertEquals("邮箱密码", VaultSeedNames.blockLabelDisplay("account", "邮箱密码"))
        assertEquals("MyBank", VaultSeedNames.blockLabelDisplay("secret", "MyBank"))
        // 「附件」/Attachments 只在 images/files 上认：其他类型上用户写的同名标签是用户内容，原样返回。
        assertEquals("附件", VaultSeedNames.blockLabelDisplay("text", "附件"))
        assertEquals("Attachments", VaultSeedNames.blockLabelDisplay("field", "Attachments"))
        // 空标签原样（兜底在调用处）。
        assertEquals("", VaultSeedNames.blockLabelDisplay("account", ""))
        // 未知类型：附件不认，默认名也不认，原样。
        assertEquals("Attachments", VaultSeedNames.blockLabelDisplay("weirdtype", "Attachments"))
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
