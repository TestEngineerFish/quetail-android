package com.geek.quetail.feature.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * #9：主题包互认前缀（`com.umbra.*` ↔ `com.quetail.*`）不能在盘上留下双目录。
 * 直接跑生产路径 [ThemeDirs]：临时目录里造两棵互认目录树，验证 save 收敛、卸载全清、扫描合并。
 */
class ThemeDirsTest {

    /** 造一棵 `<id>/<version>/package.umbraplugin` 目录树，回临时根。 */
    private fun tree(root: File, id: String, version: String) {
        val vDir = File(File(root, id), version)
        vDir.mkdirs()
        File(vDir, "package.umbraplugin").writeBytes(byteArrayOf(1, 2, 3))
    }

    private fun freshRoot(): File = Files.createTempDirectory("themedirs-test").toFile()

    private fun themeDirs(root: File): List<String> =
        root.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }.sorted()

    @Test fun `save 写新前缀后旧前缀目录被清掉，只剩一个目录`() {
        val root = freshRoot()
        tree(root, "com.umbra.theme.sea", "1.0")
        tree(root, "com.quetail.theme.sea", "1.1")
        ThemeDirs.save(root, byteArrayOf(9), "com.quetail.theme.sea", "1.2")
        assertEquals(listOf("com.quetail.theme.sea"), themeDirs(root))
        // 写进去的版本在，同 id 的旧版本照旧删掉
        assertTrue(File(root, "com.quetail.theme.sea/1.2/package.umbraplugin").isFile)
        assertFalse(File(root, "com.quetail.theme.sea/1.1").exists())
    }

    @Test fun `save 清单仍是旧 id 时写进旧目录，新前缀目录被清掉`() {
        val root = freshRoot()
        tree(root, "com.umbra.theme.sea", "1.0")
        tree(root, "com.quetail.theme.sea", "1.1")
        ThemeDirs.save(root, byteArrayOf(9), "com.umbra.theme.sea", "1.1")
        assertEquals(listOf("com.umbra.theme.sea"), themeDirs(root))
    }

    @Test fun `save 不碰互认族以外的目录`() {
        val root = freshRoot()
        tree(root, "com.umbra.theme.sea", "1.0")
        tree(root, "com.quetail.theme.sea", "1.1")
        tree(root, "org.example.theme.other", "2.0")
        ThemeDirs.save(root, byteArrayOf(9), "com.quetail.theme.sea", "1.2")
        assertEquals(listOf("com.quetail.theme.sea", "org.example.theme.other"), themeDirs(root))
        assertTrue(File(root, "org.example.theme.other/2.0/package.umbraplugin").isFile)
    }

    @Test fun `卸载把互认的全部目录删掉，一个不留`() {
        for (uninstallId in listOf("com.quetail.theme.sea", "com.umbra.theme.sea")) {
            val root = freshRoot()
            tree(root, "com.umbra.theme.sea", "1.0")
            tree(root, "com.quetail.theme.sea", "1.1")
            tree(root, "org.example.theme.other", "2.0")
            ThemeDirs.deleteAllAliases(root, uninstallId)
            assertEquals("用 $uninstallId 卸载", listOf("org.example.theme.other"), themeDirs(root))
        }
    }

    @Test fun `扫描合并：同族只留一条，能用的优先`() {
        data class Row(val id: String, val ok: Boolean)
        val rows = listOf(
            Row("com.umbra.theme.sea", false),   // 旧前缀、坏的
            Row("com.quetail.theme.sea", true),  // 新前缀、能用
            Row("org.example.theme.other", true),
        )
        val merged = ThemeDirs.mergeByFamily(rows, { it.id }, { it.ok })
        assertEquals(2, merged.size)
        assertTrue(merged.any { it.id == "com.quetail.theme.sea" })
        assertTrue(merged.any { it.id == "org.example.theme.other" })
    }

    @Test fun `扫描合并：两条都能用时新前缀优先；只有旧前缀时留旧前缀`() {
        data class Row(val id: String, val ok: Boolean)
        val both = ThemeDirs.mergeByFamily(
            listOf(Row("com.umbra.theme.sea", true), Row("com.quetail.theme.sea", true)), { it.id }, { it.ok },
        )
        assertEquals(listOf("com.quetail.theme.sea"), both.map { it.id })
        // 商店包还没切新 id 的过渡期：盘上只有旧目录，绝不能被合并掉
        val onlyOld = ThemeDirs.mergeByFamily(listOf(Row("com.umbra.theme.sea", true)), { it.id }, { it.ok })
        assertEquals(listOf("com.umbra.theme.sea"), onlyOld.map { it.id })
    }

    @Test fun `扫描合并：族键与新旧前缀顺序无关`() {
        assertEquals(ThemeDirs.familyKey("com.umbra.theme.sea"), ThemeDirs.familyKey("com.quetail.theme.sea"))
        assertTrue(ThemeDirs.familyKey("org.example.theme.other") == "org.example.theme.other")
    }
}
