package com.geek.quetail.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #57 的判据面：同意与否由「同意时间 > 0」决定。真正会再坏的边是
 * 「没写过 / 写 0 被当成已同意」（同意页永远不上）或反过来（永远卡在同意页）。
 * 组合那一半（快照订阅驱动重组）只能上模拟器点，这里钉判据本身。
 */
class ConsentRecomposeTest {
    @Test
    fun neverWrittenIsNotConsent() {
        assertFalse(ConsentRules.consented(null))
    }

    @Test
    fun zeroIsNotConsent() {
        assertFalse(ConsentRules.consented(0L))
    }

    @Test
    fun positiveTimestampIsConsent() {
        assertTrue(ConsentRules.consented(1L))
        assertTrue(ConsentRules.consented(1_766_000_000L))
    }

    @Test
    fun negativeIsNotConsent() {
        // 异常数据（时钟回拨写坏了）按未同意处理：多问一次同意页，比放人进壳安全。
        assertFalse(ConsentRules.consented(-1L))
    }
}
