// 保险箱附件的应用内预览：字节只在内存里解密、解码、展示；不落盘、不进下载、不交给分享面板。
// 支持边界由 VaultAttachmentRules 定：图片与 UTF-8 文本这一轮能真正预览，其它类型如实说打不开。
package com.geek.quetail.feature.vault

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailStripAction
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 一份已经解开的图片预览。 */
private data class AttachmentImagePreview(val name: String, val image: ImageBitmap)
/** 一份已经解开的文本预览。 */
private data class AttachmentTextPreview(val name: String, val preview: VaultTextPreview)

/**
 * 一个附件行的打开状态。每次点开都重新走「内联字节 → 云端 fileId」这条链；
 * 没有字节来源和「拉了但解不开」是两种不同的话，不能都装成没反应。
 */
private class VaultAttachmentOpener(private val scope: CoroutineScope) {
    var loading by mutableStateOf(false); private set
    var image by mutableStateOf<AttachmentImagePreview?>(null)
    var text by mutableStateOf<AttachmentTextPreview?>(null)
    var message by mutableStateOf<String?>(null)

    /** 点一行就开一次；正在拉的时候重复点不多开几趟网络请求。 */
    fun open(attId: String, name: String, att: VAtt?) {
        if (loading) return
        VaultSession.touch()
        loading = true
        scope.launch {
            val inline64 = VaultStore.inlineAttachmentBase64(attId)
            val fileId = att?.fileId?.takeIf { it.isNotEmpty() }
            val kind = VaultAttachmentRules.previewKind(att?.mime ?: "", name)
            if (inline64 == null && fileId == null) {
                loading = false
                message = uiStr(R.string.vatt_pc_only)
                return@launch
            }
            if (kind == VaultAttachmentPreviewKind.Unsupported) {
                // 明知道解不了就不拉云端字节：既省流量，也少一份不必要的明文进内存。
                loading = false
                message = uiStr(R.string.vatt_no_preview)
                return@launch
            }
            // 内联 base64 可能是几 MB：快照串在界面线程拿出来，解码别在界面帧上做。云端那条链自己的解密已经在 Default 上。
            val inline = withContext(Dispatchers.Default) { inline64?.let { VaultCrypto.b64Decode(it) } }
            val bytes = inline ?: fileId?.let { VaultStore.attachmentBytes(it) }
            loading = false
            if (bytes == null) {
                message = if (inline64 != null && inline == null && fileId == null) {
                    uiStr(R.string.vatt_undecodable)
                } else {
                    uiStr(R.string.vatt_unfetchable)
                }
                return@launch
            }
            when (kind) {
                VaultAttachmentPreviewKind.Image -> {
                    val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    if (bmp != null) image = AttachmentImagePreview(name, bmp.asImageBitmap())
                    else message = uiStr(R.string.vatt_img_fail)
                }
                VaultAttachmentPreviewKind.Text -> {
                    val preview = VaultAttachmentRules.textPreview(bytes)
                    if (preview != null) text = AttachmentTextPreview(name, preview)
                    else message = uiStr(R.string.vatt_not_text)
                }
                VaultAttachmentPreviewKind.Unsupported -> Unit
            }
        }
    }
}

/** 记住并立刻挂载一个附件打开器。Dialog 跟着保险箱页面组合走，窗口另加 FLAG_SECURE。 */
@Composable
private fun rememberAttachmentOpener(): VaultAttachmentOpener {
    val scope = rememberCoroutineScope()
    val opener = remember(scope) { VaultAttachmentOpener(scope) }
    AttachmentPreviewDialogs(opener)
    return opener
}

/** 附件有没有手机拿得到的字节：旧快照内联字节，或云端 fileId。 */
private fun attachmentBytesAvailable(attId: String, att: VAtt?): Boolean =
    VaultStore.hasInlineAttachment(attId) || !att?.fileId.isNullOrEmpty()

/** 文件 / 图片控件里的一行：保留原来的整项复制文件名，同时整行可点打开。 */
@Composable
internal fun VaultLegacyAttachmentRow(label: String, attId: String, att: VAtt?) {
    val c = QuetailTheme.colors
    val opener = rememberAttachmentOpener()
    val name = att?.name?.ifEmpty { null } ?: VaultStore.attName(attId)
    val canOpen = attachmentBytesAvailable(attId, att)
    var copied by remember { mutableStateOf(false) }
    var copyTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(copyTick) { if (copied) { delay(1_500); copied = false } }
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clickable { opener.open(attId, name, att) }.padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            QuetailFieldLabel(label)
            SelectionContainer { Text(name, color = c.text, style = QuetailType.body, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Text(if (canOpen) uiStr(R.string.vatt_tap_open) else uiStr(R.string.s_7ad22fdd), color = c.faint, style = QuetailType.meta)
        }
        if (opener.loading) CircularProgressIndicator(Modifier.size(18.dp), color = c.muted, strokeWidth = 2.dp)
        Column(
            Modifier.defaultMinSize(QuetailDimens.tapMin, QuetailDimens.tapMin).clickable(role = Role.Button) {
                VaultClipboard.copySensitive(name); copied = true; copyTick++
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val tint = if (copied) c.success else c.muted
            QuetailIcon(if (copied) QuetailIconPaths.check else QuetailIconPaths.copy, tint, size = 19.dp, contentDescription = if (copied) uiStr(R.string.chat_copied) else uiStr(R.string.vatt_copy_name))
            if (copied) Text(uiStr(R.string.chat_copied), color = tint, style = QuetailType.tabLabel.copy(fontWeight = QuetailType.weight560))
        }
    }
}

/** 附件节点里的一行。没有字节也可点：点开要说明为什么只能去电脑上管理。 */
@Composable
internal fun VaultFileAttachmentRow(attId: String, name: String, size: String, att: VAtt?, mark: VaultFindMark?) {
    val c = QuetailTheme.colors
    val opener = rememberAttachmentOpener()
    val canOpen = attachmentBytesAvailable(attId, att)
    val action = if (canOpen) uiStr(R.string.vatt_tap_open) else uiStr(R.string.s_7ad22fdd)
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clickable { opener.open(attId, name, att) }.padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuetailIcon(QuetailIconPaths.file, c.faint, size = 18.dp, strokeWidth = 1.8f)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            SelectionContainer { Text(markedText(name, mark), color = c.text, style = QuetailType.body, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(if (size.isEmpty()) action else "$size · $action", color = c.faint, style = QuetailType.meta)
        }
        if (opener.loading) CircularProgressIndicator(Modifier.size(18.dp), color = c.muted, strokeWidth = 2.dp)
        else QuetailIcon(QuetailIconPaths.chevronRight, c.faint, size = 14.dp, strokeWidth = 2.2f)
    }
}

/** 三类弹窗同一时间只会有一种有内容；关掉哪一种就只清哪一种状态。 */
@Composable
private fun AttachmentPreviewDialogs(opener: VaultAttachmentOpener) {
    opener.image?.let { preview -> ImagePreview(preview.image, preview.name) { opener.image = null } }
    opener.text?.let { preview -> AttachmentTextDialog(preview) { opener.text = null } }
    opener.message?.let { message -> AttachmentMessageDialog(message) { opener.message = null } }
}

/** UTF-8 文本预览。SelectionContainer 仍在 VaultFrame 里面，复制会被改道进敏感剪贴板。 */
@Composable
private fun AttachmentTextDialog(preview: AttachmentTextPreview, onClose: () -> Unit) {
    val c = QuetailTheme.colors
    Dialog(onDismissRequest = onClose, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        val shape = RoundedCornerShape(QuetailDimens.radiusCard)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, c.border, shape),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(QuetailDimens.tapMin).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    QuetailIcon(QuetailIconPaths.x, c.muted, size = 19.dp, strokeWidth = 2f, contentDescription = uiStr(R.string.common_close))
                }
                Text(preview.name, color = c.text, style = QuetailType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                SelectionContainer {
                    Text(preview.preview.text, color = c.text, style = QuetailType.mono)
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (preview.preview.truncated) Text(uiStr(R.string.vatt_truncated), color = c.warningText, style = QuetailType.meta)
                Text(uiStr(R.string.vatt_preview_note), color = c.faint, style = QuetailType.meta)
            }
        }
    }
}

/** 打不开时的说明弹窗。它是保险箱内容的一部分，同样不许被系统截图。 */
@Composable
private fun AttachmentMessageDialog(message: String, onClose: () -> Unit) {
    val c = QuetailTheme.colors
    Dialog(onDismissRequest = onClose, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        val shape = RoundedCornerShape(QuetailDimens.radiusCard)
        Column(Modifier.fillMaxWidth().clip(shape).background(c.card).border(QuetailDimens.borderW, c.border, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(uiStr(R.string.vatt_cant_open), color = c.text, style = QuetailType.rowTitle)
            Text(message, color = c.muted, style = QuetailType.sheetBody)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                QuetailStripAction(uiStr(R.string.kb_reject_ok), c.orangeText, onClose)
            }
        }
    }
}
