package com.geek.quetail.feature.mail

import org.junit.Assert.*
import org.junit.Test

/** 正文缓存判据（quetail-android#54）：文件名确定性、单封上限、LRU 裁剪裁决。
 *  纯判据不碰磁盘 —— 磁盘那一半的正确性靠这些裁决的输入输出形状钉。iOS: MailCacheSweepTests.swift。 */
class MailCacheRulesTest {
    private val ref = MailRef("first", "INBOX", 7, 42)

    /** 同 ref 同名（命中即缓存的关键）；四元组任一变就变名（世代换代旧文件成孤儿）。 */
    @Test fun fileNameDeterministicPerRef() {
        val a = MailCacheRules.fileName(ref)
        assertEquals(a, MailCacheRules.fileName(ref.copy()))
        assertTrue(a.matches(Regex("body[0-9a-f]{32}")))
        for (wrong in listOf(
            ref.copy(account = "second"), ref.copy(folder = "Sent"),
            ref.copy(validity = 8), ref.copy(uid = 43))) {
            assertNotEquals(a, MailCacheRules.fileName(wrong))
        }
    }

    /** 单封超上限不进缓存：缓存是秒开手段，不是给超大营销信做副本。 */
    @Test fun singleCap() {
        assertTrue(MailCacheRules.cacheable(MailCacheRules.SINGLE_CAP_BYTES.toInt()))
        assertFalse(MailCacheRules.cacheable(MailCacheRules.SINGLE_CAP_BYTES.toInt() + 1))
    }

    /** LRU 裁决：总量不超一个不删；超了从最老删起，删到不超为止；最新的必须留下。 */
    @Test fun lruVictimsDropOldestFirst() {
        val cap = 100L
        // mtime 升序（最老在前）排好进来 —— 排序是调用方的事，裁决只认顺序。
        val files = listOf("a-old" to 40L, "b-mid" to 40L, "c-new" to 40L)
        // 总量 120：cap 100 → 删一个最老就到 80 收工；cap 70 → 得再删一个到 40。
        assertEquals(listOf("a-old"), MailCacheRules.lruVictims(files, cap))
        assertEquals(listOf("a-old", "b-mid"), MailCacheRules.lruVictims(files, 70L))
        assertEquals(emptyList<String>(), MailCacheRules.lruVictims(files, 120L))
        assertEquals(emptyList<String>(), MailCacheRules.lruVictims(files, 200L))
        // 全部删完也不够：照单全收（宁缺毋超）。
        assertEquals(files.map { it.first }, MailCacheRules.lruVictims(files, 10L))
        // 单封就超 cap 的极端：也照删 —— 上限就是上限。
        assertEquals(listOf("huge"), MailCacheRules.lruVictims(listOf("huge" to 500L), 100L))
    }

    /** 对齐三端账本：总量上限 100 MiB、预取个数与 iOS/pc 同量级。 */
    @Test fun capsAlignedWithSiblingPlatforms() {
        assertEquals(100L * 1024 * 1024, MailCacheRules.TOTAL_CAP_BYTES)
        assertTrue(MailCacheRules.SINGLE_CAP_BYTES in 1..(8 * 1024 * 1024))
        assertTrue(MailCacheRules.PREFETCH_AFTER_SYNC in 1..5)
    }
}
