// 密码自动填充的纯判据 —— 照抄 iOS AutoFillExtension/CredentialProviderViewController.swift 的列表那一半
// （matched / candidates / rowTitle / listCaption / emptyText），外加 Android 才有的「按 App 包名匹配」。
// 纯 Kotlin，AutofillRulesTest 有用例。
package com.geek.quetail.feature.autofill

import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.feature.vault.VAccount
import com.geek.quetail.feature.vault.Tree3
import com.geek.quetail.feature.vault.VItem
import com.geek.quetail.feature.vault.VaultAutofill3
import com.geek.quetail.net.QuetailUrl

/** 列表里的一行 = 一条记录里的**一个**账号（quetail-ios#14：一条记录两个账号就是两行）。 */
data class AutofillRow(val item: VItem, val account: VAccount) {
    val id: String get() = item.id + "#" + account.id
}

/** 系统交来的「当前在哪个网站 / App 上要填」。 */
data class AutofillTarget(
    /** 网页里的域名（`ViewNode.webDomain`），已经过 [QuetailUrl.host] 归一；不是网页时为空串。 */
    val domain: String,
    /** 请求填充的那个 App 的包名（网页里是浏览器的包名）。 */
    val packageName: String,
)

object AutofillRules {
    /**
     * 可信浏览器包名（issue #43）：`webDomain` 只在请求方是浏览器时才信。
     * Android 官方自动填充指南：**任何 App 都能 `setWebDomain("paypal.com")`** 把自己的输入框标成任意网站，
     * 只有浏览器上报的域名才算数。名单是「浏览器」不是「域名」—— 不认识的浏览器上报的域名照样不信（保守）。
     * 不在名单里的请求方一律按原生 App 处理（丢域名、只认包名）。
     */
    val TRUSTED_BROWSERS: Set<String> = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "org.chromium.chrome", "com.google.android.apps.chrome",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus", "org.mozilla.klar",
        "com.microsoft.emmx", "com.microsoft.edgemobile",
        "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
        "com.android.browser",
        "com.mi.globalbrowser", "com.miui.browser",
        "com.huawei.browser",
        "com.oppo.browser", "com.vivo.browser", "com.heytap.browser", "com.coloros.browser",
        "com.quark.browser", "com.uc.browser", "com.uc.browser.hd", "com.UCMobile", "com.UCMobile.intl",
        "com.tencent.mtt",
        "com.oupeng.mini.android", "com.opera.browser", "com.opera.mini.native", "com.opera.gx",
        "com.brave.browser", "com.duckduckgo.mobile.android", "com.vivaldi.browser",
    )

    /** 请求方是不是可信浏览器（#43）：只认名单，不猜。 */
    fun trustedBrowser(pkg: String): Boolean = pkg in TRUSTED_BROWSERS

    /**
     * 包名与域名主体的**可直推**匹配（#43）：包名必须以「域名倒序」开头（`com.github.*` ↔ `github.com`）。
     * 任意一段相等（`com.evil.github` ↔ `github.com`）**不算** —— 包名谁都能起，段相等说明不了「属于这个 App」；
     * 那种只进解锁后的挑选面板，不出现在输入框下面。倒序前缀是包名与域名的行业惯例（`com.paypal.android.*`），
     * 包名不标准的正版 App（如 `com.infonow.bofa`）会降级到挑选面板 —— 宁少直推，不错直推。
     */
    fun packageDirect(pkg: String, host: String): Boolean {
        if (pkg.isEmpty() || host.isEmpty()) return false
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return false
        val reversed = labels.reversed().joinToString(".").lowercase()
        val p = pkg.lowercase()
        return p == reversed || p.startsWith("$reversed.")
    }

    /**
     * 输入框下面的**直接建议**只认这两档「确定属于」（#43）：
     * - 域名来自可信浏览器 → 按域名标签边界（[QuetailUrl.sameSite]，防钓鱼）；
     * - 原生 App（没有域名）→ 包名以域名倒序开头（[packageDirect]）。
     * 其它一切（包名任意段相等、名称像、网址空）只进解锁后的挑选面板。
     */
    fun directMatch(target: AutofillTarget, url: String): Boolean {
        if (target.domain.isNotEmpty()) return QuetailUrl.sameSite(QuetailUrl.host(url), target.domain)
        return packageDirect(target.packageName, QuetailUrl.host(url))
    }

    /**
     * App 里的登录框（没有 webDomain）：拿记录网址的主体那一节（`github.com` → `github`）去比包名的各段
     * （`com.github.android` → github）。**按整段比，不按子串**：子串会让 `hub` 命中 `com.github.android`。
     * 这是 Android 才有的一档（iOS 系统直接给关联域名）；判得出才 +2，判不出就当普通记录排在后面，不挡人自己挑。
     */
    fun packageMatches(pkg: String, host: String): Boolean {
        if (pkg.isEmpty() || host.isEmpty()) return false
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return false
        // 主体那一节：去掉末尾的顶级域（以及 com.cn / co.uk 这类两节后缀里的那一节）。
        val tail2 = labels.takeLast(2).joinToString(".")
        val core = if (labels.size >= 3 && tail2 in TWO_PART_SUFFIXES) labels[labels.size - 3] else labels[labels.size - 2]
        if (core.length < 3) return false
        return pkg.lowercase().split('.').any { it == core.lowercase() }
    }

    private val TWO_PART_SUFFIXES = setOf("com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn", "co.uk", "org.uk", "co.jp", "com.hk", "com.tw", "com.au")

    /** 这一行是不是「属于当前站点 / App」：网页按域名标签边界比（防钓鱼），App 按包名段比。 */
    fun sameTarget(target: AutofillTarget, url: String): Boolean {
        val host = QuetailUrl.host(url)
        if (host.isEmpty()) return false
        if (target.domain.isNotEmpty()) return QuetailUrl.sameSite(host, target.domain)
        return packageMatches(target.packageName, host)
    }

    /** 用户**自己动过**搜索框之后的那个词；还停在预填的域名上时是空串（搜索和「属于这个站点」是两件事）。 */
    fun typedQuery(query: String, domain: String): String {
        val q = query.trim()
        if (q.isEmpty()) return ""
        return if (q.equals(domain, ignoreCase = true)) "" else q.lowercase()
    }

    /** 还停在「只看这个站」那一档吗：系统给了域名，搜索框里仍是预填的那个域名、一字未改。清空 = 不再按站收窄。 */
    fun domainScoped(query: String, domain: String): Boolean =
        domain.isNotEmpty() && query.trim().equals(domain, ignoreCase = true)

    /**
     * 某个分类下，按当前搜索框命中的行和分数（没排序）。芯片计数和列表共用这一份。
     * +2 同站（按这一块自己的网址算，不按整条记录）；+1 用户自己打的字命中（记录标题、节点标题、网址、用户名、备注，子串）。
     * 有筛选条件（在搜、或还停在预填的域名上）就只留命中的；搜索框清空了就全给。
     */
    fun matched(items: List<VItem>, target: AutofillTarget, query: String, cat: String): List<Pair<AutofillRow, Int>> {
        val q = typedQuery(query, target.domain)
        var withAccount = items.filter { it.accounts.isNotEmpty() }
        if (cat == "fav") withAccount = withAccount.filter { it.favorite == true }
        else if (cat.isNotEmpty()) withAccount = withAccount.filter { it.typeId == cat }
        val scored = withAccount.flatMap { it ->
            it.accounts.map { acc ->
                var score = 0
                if (sameTarget(target, acc.url)) score += 2
                if (q.isNotEmpty() && listOf(it.title, acc.title, acc.url, acc.user, acc.note).any { h -> h.lowercase().contains(q) }) score += 1
                AutofillRow(it, acc) to score
            }
        }
        val filtering = q.isNotEmpty() || domainScoped(query, target.domain)
        return if (filtering) scored.filter { it.second > 0 } else scored
    }

    /** 可填充的每一个账号一行；先按分数排，再按标题，同分同标题保持记录里的块顺序（稳定排序）。 */
    fun candidates(items: List<VItem>, target: AutofillTarget, query: String, cat: String): List<AutofillRow> =
        matched(items, target, query, cat).sortedWith(compareByDescending<Pair<AutofillRow, Int>> { it.second }.thenBy { it.first.item.title }).map { it.first }

    /** 不用打开面板就能直接给的那几行：**只给「确定属于这里」的**（#43 起按 [directMatch]，
        不按宽松的 [sameTarget] —— 包名段相等、名称像这些判不准的只进挑选面板，不直推）。 */
    fun directSuggestions(items: List<VItem>, target: AutofillTarget, max: Int = 5): List<AutofillRow> =
        items.flatMap { it -> it.accounts.map { acc -> AutofillRow(it, acc) } }
            .filter { directMatch(target, it.account.url) }
            .sortedBy { it.item.title }
            .take(max)

    /** 行标题：「记录 · 节点」。节点标题空或和记录同名时只写记录名，不拼出「GitHub · GitHub」。 */
    fun rowTitle(r: AutofillRow): String {
        val rec = r.item.title.trim()
        val node = r.account.title.trim()
        if (node.isEmpty() || node == rec) return rec
        if (rec.isEmpty()) return node
        return "$rec · $node"
    }

    /** 列表小标题：跟着当前筛选走。 */
    fun listCaption(query: String, domain: String, cat: String, typeName: String?): String {
        if (typedQuery(query, domain).isNotEmpty()) return uiStr(R.string.afr_search_results)
        if (cat == "fav") return uiStr(R.string.afr_fav)
        if (typeName != null) return typeName
        return if (domainScoped(query, domain)) uiStr(R.string.afr_domain_matches, domain) else uiStr(R.string.afr_all_fillable)
    }

    /** 空态文案分几种情况说清楚，别一句「没有记录」打发。 */
    fun emptyText(itemsEmpty: Boolean, query: String, domain: String, cat: String): String {
        if (itemsEmpty) return uiStr(R.string.afr_empty_vault)
        if (typedQuery(query, domain).isNotEmpty()) return uiStr(R.string.afr_no_match)
        if (domainScoped(query, domain)) return uiStr(R.string.afr_no_domain, domain)
        if (cat.isNotEmpty()) return uiStr(R.string.afr_none_in_cat)
        return uiStr(R.string.afr_no_accounted)
    }

    // MARK: 树形库（fmt 3，方案 §五第 4 条；293 §六）
    //
    // 候选来自 [VaultAutofill3.candidates]（acct 节点一条、多账号每条活的条目一条，「参与自动填充」关了的整组跳过）。
    // 两行：第一行账户、第二行「名称 · 路径 › 节点」—— 和 fmt 2 的行序是反的（那边第一行是「记录 · 节点」）。

    /**
     * 这一条是不是「属于当前站点 / App」：有网址照旧（网页按域名标签边界、App 按包名段）；**网址空着按名称匹配**
     * （名称转小写去空白、至少 3 个字，等于目标按 `.` 切开后的某一整段，293 §五第 2 条）。
     */
    fun treeSame(target: AutofillTarget, c: VaultAutofill3.Candidate): Boolean {
        if (c.url.isNotBlank()) return sameTarget(target, c.url)
        val t = target.domain.ifEmpty { target.packageName }
        return t.isNotEmpty() && VaultAutofill3.nameMatches(c.name, t)
    }

    /** 选账号页的命中与分数：+2 同站 / 同 App，+1 用户自己打的字命中名称、网址、账户、备注、第二行（子串）。筛选口径同 [matched]。 */
    fun treeMatched(t: Tree3, target: AutofillTarget, query: String, emptyUser: String = VaultAutofill3.NO_USER): List<Pair<VaultAutofill3.Candidate, Int>> {
        val q = typedQuery(query, target.domain)
        val scored = VaultAutofill3.candidates(t, emptyUser).map { c ->
            var score = 0
            if (treeSame(target, c)) score += 2
            if (q.isNotEmpty() && listOf(c.name, c.url, c.user, c.note, c.line2).any { it.lowercase().contains(q) }) score += 1
            c to score
        }
        val filtering = q.isNotEmpty() || domainScoped(query, target.domain)
        return if (filtering) scored.filter { it.second > 0 } else scored
    }

    /** 选账号页的行：先按分数，同分保持树的前序（稳定排序）。 */
    fun treeCandidates(t: Tree3, target: AutofillTarget, query: String, emptyUser: String = VaultAutofill3.NO_USER): List<VaultAutofill3.Candidate> =
        treeMatched(t, target, query, emptyUser).sortedByDescending { it.second }.map { it.first }

    /** 输入框下面直接给的那几条：**按第二行排**、最多 5 条（方案 §五第 4 条）。
        #43 起只给「确定属于」的：候选网址非空且过 [directMatch]；网址空的候选（只能靠名称匹配）不直推。 */
    fun treeDirect(t: Tree3, target: AutofillTarget, max: Int = 5, emptyUser: String = VaultAutofill3.NO_USER): List<VaultAutofill3.Candidate> =
        VaultAutofill3.candidates(t, emptyUser).filter { it.url.isNotBlank() && directMatch(target, it.url) }.sortedBy { it.line2 }.take(max)
}
