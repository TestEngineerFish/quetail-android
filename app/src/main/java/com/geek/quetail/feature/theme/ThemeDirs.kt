// 主题落盘目录的别名管理（#9）：`com.umbra.*` / `com.quetail.*` 互认的同一主题，盘上只应有一个目录。
// PR #8 把互认做进了比较层（[PluginId.same]），但落盘与扫描仍按「目录名 = 清单 id」各管各的：
// 包一切新前缀，更新 / 重下就会写出第二个目录，卸载只删一个、扫描把两条都列出来。这里把三件事收拢：
//   ① save 收敛 —— 写包之后把互认的其它前缀目录整棵删掉，盘上只留刚写入的那一个；
//   ② 扫描合并 —— 同族只出一条（存量双目录的兜底展示，盘上不动）；
//   ③ 卸载全清 —— 互认的所有目录一起删，不留残根被下次扫描再扫出来。
// 纯 Kotlin（不 import android.*），好让 JVM 测试直接跑生产路径；族关系全部走 [PluginId.aliases]，不另立口径。
package com.geek.quetail.feature.theme

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

import java.io.File

object ThemeDirs {
    /** 别名族的稳定键：族内字典序最小者，同族共键（`com.quetail.` 排在 `com.umbra.` 前，正好规范前缀优先）。 */
    fun familyKey(id: String): String = PluginId.aliases(id).min()

    /**
     * 校验过的包落盘：`<id>/<version>/package.umbraplugin`。先写临时文件再改名（原子替换）。
     * 同一 id 的旧版本删掉；写完把互认的其它前缀目录整棵删掉 —— 同一主题盘上只留刚写入的这个目录（#9 ①）。
     * 不动族以外的目录；清单仍是旧 id 时写进旧目录、删的是新前缀目录，规则同一条，不另开分支。
     */
    fun save(root: File, data: ByteArray, id: String, version: String) {
        val idDir = File(root, id)
        val vDir = File(idDir, version)
        if (!vDir.mkdirs() && !vDir.isDirectory) error(uiStr(R.string.tdir_mkdir))
        val tmp = File(vDir, "package.umbraplugin.tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(File(vDir, "package.umbraplugin"))) error(uiStr(R.string.tdir_rename))
        idDir.listFiles().orEmpty().filter { it.name != version }.forEach { it.deleteRecursively() }
        for (alias in PluginId.aliases(id)) {
            if (alias != id) File(root, alias).deleteRecursively()
        }
    }

    /** 卸载调（#9 ③）：互认的全部目录都删掉，一个不留 —— 否则留下的那个下次扫描又冒出来。族以外的目录不碰。 */
    fun deleteAllAliases(root: File, id: String) {
        for (alias in PluginId.aliases(id)) File(root, alias).deleteRecursively()
    }

    /**
     * 扫描合并（#9 ②）：同一别名族只留一条。能用的（`usable`）优先；都能用 / 都不能用时规范前缀（`com.quetail.`）优先；
     * 再并列取先扫到的（sortedWith 稳定）。族以外的 id 自成一组，行为与从前一样。
     * 只合并列表、不动盘上目录 —— 「未更新、清单仍是旧 id」时旧前缀目录照常留在盘上并被列出来。
     */
    fun <T> mergeByFamily(list: List<T>, idOf: (T) -> String, usable: (T) -> Boolean): List<T> {
        val groups = linkedMapOf<String, MutableList<T>>()
        for (t in list) groups.getOrPut(familyKey(idOf(t))) { mutableListOf() } += t
        return groups.values.map { g ->
            g.sortedWith(compareBy({ if (usable(it)) 0 else 1 }, { if (PluginId.isCanonical(idOf(it))) 0 else 1 })).first()
        }
    }
}
