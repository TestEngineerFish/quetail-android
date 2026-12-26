package com.geek.quetail.feature.theme

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

import java.io.File

/** 目录按完整清单 ID 隔离，不合并或删除其他厂商的同名主题。 */
object ThemeDirs {
    /** 写完临时包再改名，成功后才清理该主题的其他版本。 */
    fun save(root: File, data: ByteArray, id: String, version: String) {
        val idDir = File(root, id)
        val vDir = File(idDir, version)
        if (!vDir.mkdirs() && !vDir.isDirectory) error(uiStr(R.string.tdir_mkdir))
        val tmp = File(vDir, "package.quetailplugin.tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(File(vDir, "package.quetailplugin"))) error(uiStr(R.string.tdir_rename))
        idDir.listFiles().orEmpty().filter { it.name != version }.forEach { it.deleteRecursively() }
    }

    /** 调用方只传入已扫描并校验过的目录 ID。 */
    fun uninstall(root: File, id: String) {
        File(root, id).deleteRecursively()
    }
}
