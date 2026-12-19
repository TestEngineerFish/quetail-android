package com.geek.quetail.feature.vault

import org.junit.Assert.assertEquals
import org.junit.Test

/** 附件应用内预览的纯判据：只承诺能真正在内存里预览的类型，不假装打得开。 */
class VaultAttachmentRulesTest {
    @Test fun previewKindByMimeAndExtension() {
        assertEquals(VaultAttachmentPreviewKind.Image, VaultAttachmentRules.previewKind("image/png", "a.bin"))
        assertEquals(VaultAttachmentPreviewKind.Image, VaultAttachmentRules.previewKind("", "photo.JPG"))
        assertEquals(VaultAttachmentPreviewKind.Text, VaultAttachmentRules.previewKind("text/plain", "a.bin"))
        assertEquals(VaultAttachmentPreviewKind.Text, VaultAttachmentRules.previewKind("application/json", "a.bin"))
        assertEquals(VaultAttachmentPreviewKind.Text, VaultAttachmentRules.previewKind("", "notes.MD"))
        assertEquals(VaultAttachmentPreviewKind.Unsupported, VaultAttachmentRules.previewKind("application/pdf", "a.pdf"))
        assertEquals(VaultAttachmentPreviewKind.Unsupported, VaultAttachmentRules.previewKind("application/octet-stream", "a.bin"))
    }

    @Test fun textPreviewDecodesUtf8AndRejectsBinary() {
        val text = VaultAttachmentRules.textPreview("你好，vault".toByteArray(Charsets.UTF_8))
        assertEquals("你好，vault", text?.text)
        assertEquals(false, text?.truncated)
        assertEquals("带 NUL 的字节流不是文本预览", null, VaultAttachmentRules.textPreview(byteArrayOf(65, 0, 66)))
    }

    @Test fun textPreviewMarksTruncation() {
        val text = VaultAttachmentRules.textPreview("abcdef".toByteArray(Charsets.UTF_8), maxChars = 3)
        assertEquals("abc", text?.text)
        assertEquals(true, text?.truncated)
    }
    @Test fun textPreviewUtf8BoundaryAndBadEncoding() {
        val boundary = VaultAttachmentRules.textPreview("😀你你你".toByteArray(Charsets.UTF_8), maxChars = 2)
        assertEquals("字节上限切开 UTF-8 序列时退到上一个完整字符，不把整份预览判死", "😀你", boundary?.text)
        assertEquals(true, boundary?.truncated)
        assertEquals("坏 UTF-8 不冒充文本", null, VaultAttachmentRules.textPreview(byteArrayOf(0xC3.toByte(), 0x28)))
    }

}
