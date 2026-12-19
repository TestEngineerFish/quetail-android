package com.geek.quetail.net

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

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
        if (sameSource(lastUser, lastServer, user, server)) return AccountSwitchPlan.Same
        return if (pending > 0) AccountSwitchPlan.Ask else AccountSwitchPlan.Replace
    }

    /** iOS: AccountSwitchRules.swift。换号和增量同步都要核对账号与来源，不误清离线改动。 */
    fun sameSource(lastUser: String?, lastServer: String?, user: String, server: String): Boolean =
        (lastUser == null || lastUser == user) && (lastServer == null || OfficialServer.same(lastServer, server))

    /** 同一账号换官方地址时，换号决定和主题授权仍归原用户。 */
    fun identity(user: String, server: String) = OfficialServer.migrated(server) + "\u0000" + user

    /** 主题授权文件存的是服务地址和账号的组合，只迁移分隔符前的地址。 */
    fun migratedIdentity(stored: String): String {
        val split = stored.indexOf('\u0000')
        return if (split < 0) stored else OfficialServer.migrated(stored.take(split)) + stored.substring(split)
    }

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
