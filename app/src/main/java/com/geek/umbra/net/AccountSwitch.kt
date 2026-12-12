package com.geek.umbra.net

import com.geek.umbra.R
import com.geek.umbra.app.uiStr

/**
 * 换账号 / 换服务器时本机待推数据怎么办 —— 对应 iOS Networking/AccountSwitchRules.swift（umbra-ios#89/#93）。
 * **不能静默合并两个人的数据**：有没推上去的就问（带过去 / 丢掉 / 以后再说）。比较身份时连服务器地址一起比。
 * 记账（生活账本）和灵感共用一次询问。
 */
enum class AccountSwitchPlan { Adopt, Same, Replace, Ask }
enum class AccountSwitchChoice { Carry, Drop, Later }

object AccountSwitchRules {
    /** 老版本共享密钥时代的占位用户名：遇到它当「没记过」。 */
    const val LEGACY_SHARED_USER = "shared"

    fun plan(lastUser: String?, lastServer: String?, user: String, server: String, pending: Int): AccountSwitchPlan {
        if (lastUser.isNullOrEmpty() || lastUser == LEGACY_SHARED_USER) return AccountSwitchPlan.Adopt
        if (lastUser == user && (lastServer == null || lastServer == server)) return AccountSwitchPlan.Same
        return if (pending > 0) AccountSwitchPlan.Ask else AccountSwitchPlan.Replace
    }

    fun identity(user: String, server: String) = server + "\u0000" + user
    fun key(from: String, to: String) = from + "\u0001" + to

    val TITLE: String get() = uiStr(R.string.asw_title)
    fun body(money: Int, insp: Int): String {
        val parts = buildList {
            if (money > 0) add(uiStr(R.string.asw_money, money))
            if (insp > 0) add(uiStr(R.string.asw_insp, insp))
        }
        val list = if (parts.isEmpty()) uiStr(R.string.asw_some) else parts.joinToString("，")
        return uiStr(R.string.asw_body, list)
    }
    val CARRY_LABEL: String get() = uiStr(R.string.asw_bring)
    val DROP_LABEL: String get() = uiStr(R.string.asw_discard)
    val LATER_LABEL: String get() = uiStr(R.string.asw_later)
    val LATER_NOTE: String get() = uiStr(R.string.asw_banner)
}
