package com.geek.quetail.feature.tool

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

/**
 * 工具页卡底那一行怎么说 —— 照抄 iOS Features/Tool/ToolCardRules.swift。
 * 规矩：拉失败 / 还没拉到 / 不知道的时候**不许说成「还没有」**（台账第五轮「轮扫 Tool」）。
 */
object ToolCardRules {
    enum class Load { Loading, Failed, Loaded }

    fun load(loadedOnce: Boolean, firstLoading: Boolean): Load = when {
        loadedOnce -> Load.Loaded
        firstLoading -> Load.Loading
        else -> Load.Failed
    }

    const val UNKNOWN = "—"
    val FAILED_LINE: String get() = uiStr(R.string.tc_load_fail)

    fun taskSub(load: Load, total: Int, running: Int, failed: Int, resumable: Int, limit: Int): String {
        when (load) {
            Load.Loading -> return UNKNOWN
            Load.Failed -> return FAILED_LINE
            Load.Loaded -> Unit
        }
        if (total == 0) return uiStr(R.string.tc_no_tasks)
        val parts = mutableListOf(uiStr(R.string.tc_running, running), uiStr(R.string.tc_failed, failed))
        if (resumable > 0) parts += uiStr(R.string.tc_resumable, resumable)
        val body = parts.joinToString(" · ")
        return if (total >= limit) uiStr(R.string.tc_recent, limit, body) else body
    }

    fun inspSub(load: Load, total: Int, open: Int): String = when (load) {
        Load.Loading -> UNKNOWN
        Load.Failed -> FAILED_LINE
        Load.Loaded -> if (total == 0) uiStr(R.string.tc_no_insp) else uiStr(R.string.tc_insp, total, open)
    }

    fun phraseSub(count: Int, everSynced: Boolean): String = when {
        count > 0 -> uiStr(R.string.tc_phrases, count)
        everSynced -> uiStr(R.string.tc_no_phrases)
        else -> UNKNOWN
    }

    fun vaultSub(unlocked: Boolean, count: Int, exists: Boolean): String = when {
        unlocked -> uiStr(R.string.tc_vault, count)
        exists -> uiStr(R.string.tc_locked)
        else -> UNKNOWN
    }

    fun moneySub(ledger: String?, ymLabel: String?, expense: String?): String {
        if (ymLabel == null || expense == null) return UNKNOWN
        val scope = ledger?.let { "$it · $ymLabel" } ?: ymLabel
        return "$scope $expense"
    }
}
