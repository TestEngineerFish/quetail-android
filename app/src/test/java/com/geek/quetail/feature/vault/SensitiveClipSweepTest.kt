/**
 * quetail-android#59：敏感剪贴板 60 秒清扫的两层用例 —
 * 纯判据 [SensitiveClip.shouldClear] 的黑白单，与 [SensitiveClipSweeper] 「新一代取代旧一代」的协程时序。
 *
 * 原单的洞：60 秒内连复制两条敏感内容，先复制那一条的协程到点在后台提前清空新内容；
 * 以及复制瞬间失焦读不到初始时间戳时永不清理，把明文留在剪贴板上。
 */
package com.geek.quetail.feature.vault

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SensitiveClipSweepTest {

    // ── 判据：到点清不清 ────────────────────────────────────────────────

    @Test
    fun `时间戳没变说明还是我们那份 - 清`() {
        assertEquals(true, SensitiveClip.shouldClear(placedStamp = 1000L, nowStamp = 1000L))
    }

    @Test
    fun `用户中途复制过别的 - 不动`() {
        assertEquals(false, SensitiveClip.shouldClear(placedStamp = 1000L, nowStamp = 2000L))
    }

    @Test
    fun `后台读不到 - 宁可误清也不留明文`() {
        assertEquals(true, SensitiveClip.shouldClear(placedStamp = 1000L, nowStamp = null))
    }

    @Test
    fun `复制瞬间就没读到初始时间戳 - 到点照样清`() {
        // 原单第二洞：老判据 stamp != null 才清，这一档永不触发，明文永远留在剪贴板上。
        assertEquals(true, SensitiveClip.shouldClear(placedStamp = null, nowStamp = null))
        assertEquals(true, SensitiveClip.shouldClear(placedStamp = null, nowStamp = 2000L))
    }

    // ── 时序：新一代取代旧一代（issue 给的剧本逐拍走） ──────────────────

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `t0复制A_t50复制B_t60不清_t110才清`() = runTest {
        val sweeps = mutableListOf<String>()
        val sweeper = SensitiveClipSweeper()
        val ttl = 60_000L

        // t=0 复制 A：60 秒后（t=60）该清的是 A。
        sweeper.rearm(this, ttl) { sweeps.add("A") }
        // t=50 复制 B：A 那一代必须作废，B 的到点是 t=110。
        advanceTimeBy(50_000L)
        sweeper.rearm(this, ttl) { sweeps.add("B") }

        // t=60（复制 B 才 10 秒）：什么都不许清 —— 原单正是在这一刻把 B 提前清了。
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals("t=60 不许清任何东西", emptyList<String>(), sweeps)

        // t=110：B 到点，清一次，而且只清 B 这一次（A 那一代死了不能复活）。
        advanceTimeBy(50_000L)
        runCurrent()
        assertEquals(listOf("B"), sweeps)
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals("清扫只发生一次", listOf("B"), sweeps)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `不复制第二条时原有一代照常到点清扫`() = runTest {
        val sweeps = mutableListOf<String>()
        val sweeper = SensitiveClipSweeper()
        sweeper.rearm(this, 60_000L) { sweeps.add("only") }
        advanceTimeBy(59_999L)
        runCurrent()
        assertEquals(emptyList<String>(), sweeps)
        advanceTimeBy(2L)
        runCurrent()
        assertEquals(listOf("only"), sweeps)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `cancel 作废当前这一代 - 锁定后不再清扫`() = runTest {
        val sweeps = mutableListOf<String>()
        val sweeper = SensitiveClipSweeper()
        sweeper.rearm(this, 60_000L) { sweeps.add("x") }
        advanceTimeBy(30_000L)
        sweeper.cancel()
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(emptyList<String>(), sweeps)
    }
}
