package com.geek.quetail.feature.vault

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 保险箱附件拉取必须带 `followHttpsAway = true`：服务端对 OSS 上的文件回 302 到签名 URL（跨源），
 * 没开的话跨源 3xx 当失败，附件在手机上永远「暂时看不了」（与 iOS 端同根因，iOS 由 swiftcheck 钉住）。
 * 系统接管网络与解密，JVM 上直接核对调用点形状。
 */
class VaultAttachmentDownloadTest {
    /** 兼容 Gradle 从项目根目录或 app 目录执行。 */
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    @Test fun attachmentBytesFollowsHttpsAway() {
        val src = main.resolve("java/com/geek/quetail/feature/vault/VaultStore.kt").readText()
        // 取 attachmentBytes 函数体：从函数签名到下一个 suspend fun / 文件段落标记。
        val fn = Regex("""suspend fun attachmentBytes\(fileId: String\): ByteArray\? \{([\s\S]*?)(?=\n    suspend fun|\n    // MARK|\n\})""")
            .find(src)?.groupValues?.get(1) ?: ""
        assertTrue("attachmentBytes 没带 followHttpsAway = true（跨源 302 拿不到 OSS 附件）", fn.contains("followHttpsAway = true"))
        assertTrue("attachmentBytes 拉的是 /files/{fileId} 下载路由", fn.contains("http.bytes(\"/files/\" + QuetailUrl.segment(fileId)"))
    }
}
