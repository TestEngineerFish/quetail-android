package com.geek.quetail.feature.writing

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.geek.quetail.R
import com.geek.quetail.app.AppGraph
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.*
import com.geek.quetail.feature.chat.rememberLocalBitmap
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** 编辑会话只在当前账号内存里存续。上传与保存分步去重，避免保存重试重复上传封面。 */
internal class EditSession(val api: WritingApi, val source: Edition, val channel: String) {
    /** 初次另存的内容与审阅过的主稿一致。 */
    var title by mutableStateOf(source.title)
    /** 摘要与正文分栏，避免正文中重复混入。 */
    var summary by mutableStateOf(source.summary)
    /** 保留作者输入的换行和 Markdown。 */
    var body by mutableStateOf(source.body)
    /** 仅保存已经去除相册元数据的候选图。 */
    var image by mutableStateOf<ByteArray?>(null)
    /** 仅当前选图已上传到文章库时有值。 */
    var uploaded: String? = null
    /** 上次请求在失败或中断时留作重试，用户修改后自动换编号。 */
    var attempt: SavePlan? = null
    /** 不主动为未修改的已有稿件产生空版本。 */
    val dirty get() = image != null || title != source.title || summary != source.summary || body != source.body
    /** 标题必填，其余长度与 /articles 的协议一致。 */
    val valid get() = WritingRules.length(title.trim()) in 1..120 && WritingRules.length(summary) <= 500 &&
        WritingRules.length(body) <= 100000

    /** 相册副本先入私有文章库，保存的版本只引用编号。 */
    suspend fun save(): Edition {
        val picked = image
        val cover = if (picked == null) source.cover_id else uploaded ?: api.cover(picked).also { uploaded = it }
        val plan = SavePlan(source, channel, title, summary, body, cover).reuse(attempt)
        attempt = plan
        return api.save(plan)
    }
}

/** 只接受系统相册临时授权的 content 地址。解码时校正方向并限制尺寸，重编码避免上传位置等 EXIF。 */
private suspend fun localCover(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    if (uri.scheme != "content") return@withContext null
    runCatching {
        val src = ImageDecoder.createSource(AppGraph.context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 2048) decoder.setTargetSize(
                (info.size.width * 2048L / longest).toInt().coerceAtLeast(1),
                (info.size.height * 2048L / longest).toInt().coerceAtLeast(1),
            )
        }
        try {
            val out = ByteArrayOutputStream()
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) && out.size() in 1..10 * 1024 * 1024)
                out.toByteArray() else null
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()
}

/** 新建渠道稿和编辑现有稿共享表单，但不会自动提交给外部平台。 */
@Composable
internal fun EditArticle(edit: EditSession, finish: (Edition?) -> Unit) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var decoding by remember { mutableStateOf(false) }
    var problem by remember { mutableIntStateOf(0) }
    val creating = edit.source.channel != edit.channel
    val enabled = !saving && !decoding
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && edit.api.current() && WritingModule.edit === edit) {
            decoding = true
            scope.launch {
                try {
                    val data = localCover(uri)
                    if (data == null) problem = R.string.writing_cover_error
                    else if (edit.api.current() && WritingModule.edit === edit) {
                        edit.image = data
                        edit.uploaded = null
                        problem = 0
                    }
                } finally {
                    decoding = false
                }
            }
        }
    }

    /** 返回时只对实际改动做放弃确认。保存中禁用二次提交和退出。 */
    fun back() {
        if (!enabled) return
        if (!edit.dirty) finish(null)
        else WritingModule.confirm(QuetailAlert(
            uiStr(R.string.writing_discard), uiStr(R.string.writing_discard_message),
            confirmLabel = uiStr(R.string.writing_discard), destructive = true,
        ) { if (edit.api.current()) finish(null) })
    }

    /** 保存失败保留当前表单。冲突必须由作者处理，不自动改用远端版本号。 */
    fun save() {
        if (saving || decoding || !edit.valid || !edit.api.current()) return
        saving = true
        problem = 0
        scope.launch {
            try {
                finish(edit.save())
            } catch (error: WritingFailure) {
                problem = when (error.code) {
                    "conflict" -> R.string.writing_save_conflict
                    "upload" -> R.string.writing_cover_upload
                    else -> R.string.writing_save_error
                }
            } finally {
                saving = false
            }
        }
    }
    BackHandler { back() }
    val heading = uiStr(if (creating) R.string.writing_new_channel else R.string.writing_edit)
    QuetailScreen(heading, onBack = ::back, actions = {
        QuetailTopBarText(uiStr(R.string.writing_save), ::save,
            enabled = enabled && edit.valid && (creating || edit.dirty), strong = true)
    }) {
        item {
            Note(channelName(edit.channel) + " · " + channelName(edit.source.channel) + " " + versionName(edit.source.revision))
        }
        if (problem != 0) item {
            QuetailErrorCard(uiStr(problem))
            if (problem == R.string.writing_save_conflict) {
                CopyActions(edit.api, edit.source.copy(title = edit.title, summary = edit.summary, body = edit.body))
            }
        }
        if (!edit.valid) item { Notice(uiStr(R.string.writing_limit), QuetailIconPaths.alertTriangle) }
        if (saving) item { Notice(uiStr(R.string.writing_saving)) }
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp2)) {
                    QuetailFieldLabel(uiStr(R.string.writing_field_title))
                    QuetailTextField(edit.title, { if (!saving) edit.title = it }, singleLine = false, maxLines = 4)
                    QuetailFieldLabel(uiStr(R.string.writing_field_summary))
                    QuetailTextField(edit.summary, { if (!saving) edit.summary = it }, singleLine = false, maxLines = 5)
                    QuetailFieldLabel(uiStr(R.string.writing_field_body))
                    QuetailTextField(edit.body, { if (!saving) edit.body = it }, singleLine = false, maxLines = 16,
                        minHeight = QuetailDimens.rowMinHSub * 2)
                }
            }
        }
        item {
            QuetailCard {
                Column(verticalArrangement = Arrangement.spacedBy(QuetailDimens.sp3)) {
                    Text(uiStr(R.string.writing_cover), style = QuetailType.rowTitle, color = QuetailTheme.colors.text)
                    val data = edit.image
                    when {
                        decoding -> Loading()
                        data != null -> rememberLocalBitmap(data)?.let {
                            Image(it, uiStr(R.string.writing_cover),
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(QuetailDimens.radiusCard)),
                                contentScale = ContentScale.Fit)
                        }
                        edit.source.cover_id.isNotEmpty() -> Picture(edit.api, edit.source.cover_id, "")
                    }
                    QuetailButton(uiStr(R.string.writing_cover_pick), {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, Modifier.fillMaxWidth(), QuetailButtonKind.Secondary, enabled)
                    Note(uiStr(R.string.writing_cover_hint))
                }
            }
        }
        item { Note(uiStr(R.string.writing_save_hint)) }
    }
}
