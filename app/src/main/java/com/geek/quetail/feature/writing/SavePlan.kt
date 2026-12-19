package com.geek.quetail.feature.writing

import kotlinx.serialization.json.*
import java.util.UUID

/** 编辑保存以用户打开的确切版本为基线。新渠道稿只能从主稿创建，不能借此覆盖已有稿。 */
internal data class SavePlan(
    val source: Edition,
    val channel: String,
    val title: String,
    val summary: String,
    val body: String,
    val cover: String,
    val request: String = UUID.randomUUID().toString(),
) {
    /** 服务端按渠道单独编号，不同渠道的预期版本不相互替代。 */
    val expected = if (source.channel == channel) source.revision else 0
    /** 修改已保存的渠道稿时沿用原主稿基线，避免未经审阅就标成跟进了最新版。 */
    val base = if (source.channel == "main") source.revision else source.base_revision

    init {
        require(WritingRules.valid(source, source.article_id) && channel in WritingRules.channels)
        require(channel == source.channel || source.channel == "main")
        require(cover.isEmpty() || WritingRules.id(cover))
    }

    /** 交稿与保存完全分开。未编辑的图片、图注和参考资料要原序保留。 */
    fun payload(): JsonObject = buildJsonObject {
        put("request_id", request)
        put("expected_revision", expected)
        put("base_revision", base)
        put("title", title.trim())
        put("summary", summary)
        put("body", body)
        put("cover_id", cover)
        put("images", Json.encodeToJsonElement(source.images))
        put("sources", Json.encodeToJsonElement(source.sources))
    }

    /** 确认回执就是刚保存的相同内容和下一个版本，不能因 HTTP 成功误报。 */
    fun matches(saved: Edition) = WritingRules.valid(saved, source.article_id, channel) &&
        saved.revision == expected + 1 && saved.base_revision == (if (channel == "main") saved.revision else base) &&
        saved.title == title.trim() && saved.summary == summary && saved.body == body && saved.cover_id == cover &&
        saved.images == source.images && saved.sources == source.sources

    /** 若上次结果未知，内容和目标完全相同的重试复用其请求号。 */
    fun reuse(previous: SavePlan?): SavePlan {
        if (previous == null) return this
        val retry = copy(request = previous.request)
        return if (retry == previous) retry else this
    }
}
