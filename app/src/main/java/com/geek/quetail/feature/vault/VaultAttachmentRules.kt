// 保险箱附件应用内预览的纯判据。纯 Kotlin / JVM 可测：能不能预览只看类型与字节，不知道 Android 界面。
package com.geek.quetail.feature.vault

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** 应用内能安全预览的种类。保存 / 分享都会有意把明文带出保险箱，这里不提供那一档。 */
enum class VaultAttachmentPreviewKind { Image, Text, Unsupported }

/** 文本预览结果。[truncated] = 只显示了开头，界面要如实说出来。 */
data class VaultTextPreview(val text: String, val truncated: Boolean)

object VaultAttachmentRules {
    /** 文本预览最多带进界面的字符数：足够看配置 / 证件号，又不把整份大文件塞进一颗 Dialog。 */
    const val TEXT_PREVIEW_CHARS = 50_000

    private val imageExts = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif")
    private val textExts = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "log",
        "sh", "bash", "zsh", "py", "kt", "kts", "java", "js", "ts", "css", "html", "htm", "sql", "plist", "properties", "gradle",
    )
    private val textMimes = setOf(
        "application/json", "application/xml", "application/javascript", "application/x-javascript", "application/yaml",
        "application/x-yaml", "application/toml", "application/csv", "application/x-ndjson", "application/sql",
        "application/x-sh", "application/x-shellscript", "application/x-plist",
    )

    /** MIME 后半段的 charset 不影响类型判断；大小写与空白也别让它长出两套分支。 */
    private fun cleanMime(mime: String?): String = (mime ?: "").substringBefore(';').trim().lowercase()
    /** 文件名最后一个后缀；没有点时整串都不是后缀，避免把「README」当成一种类型。 */
    private fun extOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    /**
     * 这一份字节能不能在**内存里**预览。PDF / Office / 音视频这一轮不假装支持：
     * Android 系统 PDF 与媒体控件普遍要可 seek 的文件或流出口，绕过去就得把明文落到盘上，正是这里不做的事。
     */
    fun previewKind(mime: String?, name: String): VaultAttachmentPreviewKind {
        val m = cleanMime(mime)
        val ext = extOf(name)
        if (m.startsWith("image/") || ext in imageExts) return VaultAttachmentPreviewKind.Image
        if (m.startsWith("text/") || m in textMimes || ext in textExts) return VaultAttachmentPreviewKind.Text
        return VaultAttachmentPreviewKind.Unsupported
    }

    /**
     * 按 UTF-8 解一段文本预览。带 NUL 的字节流按二进制处理；到上限只取开头并标 [VaultTextPreview.truncated]。
     * 上限按字节先截到 4×字符数（UTF-8 单字符最长 4 字节），解码时再按字符截一次；
     * 若字节上限正好切开一个 UTF-8 序列，最多退 3 个字节，不因为一个尾巴把整份预览判死。
     */
    fun textPreview(bytes: ByteArray, maxChars: Int = TEXT_PREVIEW_CHARS): VaultTextPreview? {
        if (maxChars <= 0) return null
        val scanEnd = minOf(bytes.size.toLong(), maxChars.toLong() * 4).toInt()
        for (i in 0 until scanEnd) if (bytes[i].toInt() == 0) return null
        var end = scanEnd
        var decoded: String? = null
        while (end >= 0 && decoded == null) {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoded = runCatching { decoder.decode(ByteBuffer.wrap(bytes, 0, end)).toString() }.getOrNull()
            if (decoded == null) {
                // 只有在「输入还有后面」时才可能是切尾误伤；否则它是真的坏编码。
                if (bytes.size > scanEnd && scanEnd - end < 3) end-- else return null
            }
        }
        val full = decoded ?: return null
        val (text, cut) = takeCodePoints(full, maxChars)
        return VaultTextPreview(text, truncated = bytes.size > end || cut)
    }

    /** 按 Unicode 码点数，不按 UTF-16 单元数：emoji 是一颗字符，不能因为它占两格就把后面的字无声挤掉。 */
    private fun takeCodePoints(s: String, maxChars: Int): Pair<String, Boolean> {
        var i = 0
        var count = 0
        while (i < s.length && count < maxChars) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            count++
        }
        return s.substring(0, i) to (i < s.length)
    }
}
