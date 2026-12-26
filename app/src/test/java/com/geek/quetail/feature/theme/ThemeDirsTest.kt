package com.geek.quetail.feature.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 临时目录中验证写入与卸载只处理完整 ID 指定的目录。 */
class ThemeDirsTest {
    private val id = "com.quetail.theme.sea"
    private val data = byteArrayOf(1, 2, 3)

    private fun isolated(test: (File) -> Unit) {
        val root = Files.createTempDirectory("themedirs-test").toFile()
        try { test(root) } finally { root.deleteRecursively() }
    }

    @Test fun `主题只用现行包扩展名`() = isolated { root ->
        ThemeDirs.save(root, data, id, "1.0")
        assertEquals(listOf("package.quetailplugin"), File(root, "$id/1.0").list()?.toList())
        assertTrue(File(root, "$id/1.0/package.quetailplugin").readBytes().contentEquals(data))
    }

    @Test fun `同版本重装替换内容`() = isolated { root ->
        ThemeDirs.save(root, data, id, "1.0")
        ThemeDirs.save(root, byteArrayOf(8), id, "1.0")
        assertTrue(File(root, "$id/1.0/package.quetailplugin").readBytes().contentEquals(byteArrayOf(8)))
    }

    @Test fun `升级只清理当前主题的其他版本`() = isolated { root ->
        ThemeDirs.save(root, data, id, "1.0")
        ThemeDirs.save(root, data, id, "1.1")
        assertEquals(listOf("1.1"), File(root, id).list()?.toList())
    }

    @Test fun `保存不清理其他厂商的同名主题`() = isolated { root ->
        val other = "org.example.theme.sea"
        ThemeDirs.save(root, data, other, "1.0")
        ThemeDirs.save(root, data, id, "1.1")
        assertTrue(File(root, "$other/1.0/package.quetailplugin").isFile)
    }

    @Test fun `保存不迁移或删除其他应用的目录`() = isolated { root ->
        val old = File(root, "com.example.theme.sea/1.0/package.otherplugin")
        old.parentFile!!.mkdirs()
        old.writeBytes(data)
        ThemeDirs.save(root, data, id, "1.1")
        assertTrue(old.readBytes().contentEquals(data))
    }

    @Test fun `卸载只清理精确匹配的目录`() = isolated { root ->
        val other = File(root, "com.example.theme.sea")
        other.mkdirs()
        ThemeDirs.save(root, data, id, "1.0")
        ThemeDirs.uninstall(root, id)
        assertFalse(File(root, id).exists())
        assertTrue(other.isDirectory)
    }

    @Test fun `重复卸载不影响其他主题`() = isolated { root ->
        ThemeDirs.save(root, data, id, "1.0")
        repeat(2) { ThemeDirs.uninstall(root, "org.example.theme.sea") }
        assertTrue(File(root, id).isDirectory)
    }
}
