// 商城 + 道具历史（iOS Features/Me/ShopView.swift）。
// 三组商品：会员（月 / 年）、积分充值、重置卡与加量包。前两组付钱（M1 收单，支付宝）：`POST /shop/checkout` 拿 `pay_url`
// 交给系统开（Custom Tab，支付宝 App 接管），本页进「等待支付」态，每 3 秒问一次订单，到账就刷新；收单没接上时这两组灰。
// 第三组用积分买：先问一句，买完**放进「我的道具」**（sam：「购买只是拥有，并不应该直接使用」）；点一行 → 确认 → 使用。
// 三栏（设计侧批次 269 §五稿 04，同 PC shopPage.head、iOS 25215d3）：商品 / 主题 / 我的道具 · N。主题不进商品：商品是消耗品，主题是装了一直用的。
// iOS 32de292 起撤了「商品」一栏（App Store 不许卖数字商品）；Android 照卖，三栏都留（sam 10-21）。
package com.geek.quetail.feature.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailSegment
import com.geek.quetail.designsystem.QuetailSegmentedControl
import com.geek.quetail.feature.theme.shopThemesSection
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSettingRow
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.settingSection
import com.geek.quetail.feature.me.MeRow
import com.geek.quetail.feature.me.introItem
import com.geek.quetail.feature.me.meSection
import com.geek.quetail.feature.me.openWebLink
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import com.geek.quetail.net.ApiResult
import com.geek.quetail.net.BackgroundWork
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

private val router get() = AppGraph.router

/** 等待支付态要记的东西。 */
data class PendingPay(val orderId: Int, val productName: String, val amountCents: Int, val payUrl: String, val expiresAt: Instant)

/**
 * 商城页的数据。进程级：人跳去支付宝付钱时这一页可能被系统回收重建，轮询与「等待支付」那一组不能跟着丢。
 * 一次只允许一笔在等；再下一单先把上一笔的轮询停掉。离开这一页（onDispose）停轮询（iOS onDisappear 同）。
 */
object ShopStore {
    val shop = MutableStateFlow<ShopCatalogDTO?>(null)
    val membership = MutableStateFlow<MembershipDTO?>(null)
    val credits = MutableStateFlow<CreditsDTO?>(null)
    /** 我的道具；null = 还没问到 / 旧服务端没有背包（那一组不画）。 */
    val items = MutableStateFlow<List<ShopItemDTO>?>(null)
    val loaded = MutableStateFlow(false)
    val pending = MutableStateFlow<PendingPay?>(null)
    /** 商城三栏选着哪一栏：0 商品 / 1 主题 / 2 我的道具。进程级：去支付宝付钱回来不跳回第一栏。 */
    val tab = MutableStateFlow(0)
    /** 进商城时要滚到的那一组（「去购买」重置卡落到「重置卡与加量包」）；用一次就清（PC shopNav.takeShopLanding）。 */
    val landing = MutableStateFlow<String?>(null)
    private var buying = false
    private var pollJob: Job? = null

    suspend fun reload() {
        shop.value = AccountApi.shopProducts()
        membership.value = AccountApi.membership()
        credits.value = AccountApi.credits()
        items.value = AccountApi.shopItems()?.items
        loaded.value = true
    }

    /** 守卫「关」：停轮询、清掉上一个账号的数据。 */
    fun clear() {
        stopWaiting()
        shop.value = null; membership.value = null; credits.value = null; items.value = null; loaded.value = false
    }

    fun stopWaiting() {
        pollJob?.cancel(); pollJob = null; pending.value = null
    }

    /** 问一次订单；到了终态就收尾（吐司 + 刷新）。回 true = 已收尾。 */
    suspend fun pollOnce(w: PendingPay): Boolean {
        val status = AccountApi.shopOrder(w.orderId)?.status
        val o = PayRules.outcome(status, Instant.now(), w.expiresAt)
        val text = PayRules.doneText(o) ?: return false
        stopWaiting()
        if (o == PayWait.Paid) reload()
        router.showToast(text)
        return true
    }

    /** 每 3 秒问一次，直到终态或被取消。订单轮询不是人点的：后台路径。 */
    private fun startPolling(w: PendingPay) {
        pollJob?.cancel()
        pollJob = AppGraph.scope.launch {
            while (true) {
                delay(PayRules.POLL_MS)
                if (withContext(BackgroundWork) { pollOnce(w) }) return@launch
            }
        }
    }

    private fun ref() = ShopRules.buyRef(System.currentTimeMillis() / 1000, Random.nextLong(0, 0xFFFFFFFFL))

    /** 付钱的那一件：确认 → 下单 → 开支付页 → 进等待态。 */
    fun checkout(p: ShopProductDTO) {
        if (buying) return
        router.confirm(QuetailAlert(
            title = uiStr(R.string.sv_alipay_q, PayRules.amountText(p.price_cents), p.name),
            message = uiStr(R.string.sv_alipay_hint),
            confirmLabel = uiStr(R.string.sv_pay),
        ) {
            buying = true
            AppGraph.scope.launch {
                try {
                    when (val r = AccountApi.shopCheckout(p.key, ref())) {
                        is ApiResult.Ok -> {
                            val url = PayRules.payUrl(r.value) ?: run { router.showToast(uiStr(R.string.sv_no_url)); return@launch }
                            val expires = PayRules.parseIso(r.value.expires_at) ?: Instant.now().plusMillis(PayRules.FALLBACK_WAIT_MS)
                            val w = PendingPay(r.value.order_id, p.name, r.value.amount_cents, url, expires)
                            pending.value = w
                            startPolling(w)
                            openWebLink(url)
                        }
                        is ApiResult.Err -> router.showToast(PayRules.checkoutFailText(serverLacks = r.status == 503, detail = r.detail.orEmpty()))
                    }
                } finally { buying = false }
            }
        })
    }

    /** 用积分买：确认（写清后果）→ 买 → 刷新。 */
    fun buy(p: ShopProductDTO) {
        if (buying) return
        val charged = ShopRules.chargedPoints(p)
        router.confirm(QuetailAlert(
            title = uiStr(R.string.sv_credits_q, charged, p.name),
            message = (if (charged < p.price_points) uiStr(R.string.sv_member_price, p.price_points) else "") + ShopRules.buyTail(p.kind),
            confirmLabel = uiStr(R.string.sv_buy),
        ) {
            buying = true
            AppGraph.scope.launch {
                try {
                    when (val r = AccountApi.shopBuy(p.key, ref())) {
                        is ApiResult.Ok -> {
                            membership.value = r.value.status
                            credits.value = AccountApi.credits()
                            shop.value = AccountApi.shopProducts()
                            items.value = AccountApi.shopItems()?.items
                            router.showToast(ItemRules.boughtToast(stored = r.value.item != null, discount = r.value.discount, charged = r.value.charged))
                        }
                        is ApiResult.Err -> router.showToast(r.detail?.takeIf { it.isNotEmpty() } ?: uiStr(R.string.sv_buy_fail))
                    }
                } finally { buying = false }
            }
        })
    }

    /** 用一张道具：确认（写清后果）→ 请求 → 刷新；拒了把服务端那句话原样说出来。 */
    fun use(i: ShopItemDTO) {
        if (buying) return
        val q = membership.value?.quota?.get(i.window_kind)
        val at = PayRules.parseIso(q?.resets_at)?.let {
            val z = it.atZone(ZoneId.systemDefault()); uiStr(R.string.sv_time, z.monthValue, z.dayOfMonth, z.hour, z.minute)
        } ?: "—"
        router.confirm(QuetailAlert(title = uiStr(R.string.sv_use_q, i.name), message = ItemRules.confirmBody(i, q, at), confirmLabel = uiStr(R.string.duty_notice_confirmOk)) {
            buying = true
            AppGraph.scope.launch {
                try {
                    when (val r = AccountApi.shopUseItem(i.id)) {
                        is ApiResult.Ok -> { membership.value = r.value.status; router.showToast(uiStr(R.string.sv_used, i.name)) }
                        is ApiResult.Err -> router.showToast(r.detail?.takeIf { it.isNotEmpty() } ?: uiStr(R.string.sv_use_fail))
                    }
                } finally { buying = false }
                reload()
            }
        })
    }
}

@Composable
fun ShopPage() {
    val c = QuetailTheme.colors
    val shop by ShopStore.shop.collectAsState()
    val membership by ShopStore.membership.collectAsState()
    val credits by ShopStore.credits.collectAsState()
    val items by ShopStore.items.collectAsState()
    val loaded by ShopStore.loaded.collectAsState()
    val pending by ShopStore.pending.collectAsState()
    LaunchedEffect(Unit) { ShopStore.reload() }
    DisposableEffect(Unit) { onDispose { ShopStore.stopWaiting() } }
    val now = Instant.now()

    val tab by ShopStore.tab.collectAsState()
    val usableCount = items?.let { ItemRules.split(it).first.size }
    val segs = listOf(
        QuetailSegment(stringResource(R.string.shop_tabGoods)),
        QuetailSegment(stringResource(R.string.shop_tabThemes)),
        QuetailSegment(stringResource(R.string.shop_tabMine), count = usableCount),
    )

    // 「去购买」重置卡：商品栏、那一组滚到顶上。行的顺序在下面写死（tabs、说明、等待支付?、我的?、各组），所以下标算得出来。
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val landing by ShopStore.landing.collectAsState()
    LaunchedEffect(landing, shop) {
        val g = landing ?: return@LaunchedEffect
        val s = shop ?: return@LaunchedEffect
        val groups = listOf("会员", "积分充值", ShopRules.RESET_GROUP).filter { gr -> s.items.any { ShopRules.group(it.kind) == gr } }
        val at = groups.indexOf(g)
        ShopStore.landing.value = null
        if (at < 0) return@LaunchedEffect
        val mineShown = credits != null || membership != null
        listState.animateScrollToItem(2 + (if (pending != null) 1 else 0) + (if (mineShown) 1 else 0) + at)
    }

    QuetailScreen(title = uiStr(R.string.me_shop), onBack = { router.back() }, listState = listState) {
        item(key = "tabs") { QuetailSegmentedControl(segs, tab, { ShopStore.tab.value = it }) }
        when (tab) {
            1 -> { shopThemesSection(); return@QuetailScreen }
            2 -> {
                val all = items
                if (all == null) settingSection("items", uiStr(R.string.shop_tabMine), listOf(QuetailSettingRow(if (loaded) uiStr(R.string.shop_no_items) else uiStr(R.string.duty_loading), enabled = false)))
                else itemsSection(all, membership, now, c.faint, c.orangeText)
                return@QuetailScreen
            }
        }
        introItem(uiStr(R.string.shop_footer))
        pending?.let { w ->
            settingSection("wait", uiStr(R.string.shop_pending), listOf(
                QuetailSettingRow(w.productName, value = PayRules.amountText(w.amountCents), mono = true, valueIcon = QuetailIconPaths.spinnerArc, valueIconSpins = true),
                QuetailSettingRow(uiStr(R.string.shop_order_no), value = w.orderId.toString(), mono = true),
                QuetailSettingRow(uiStr(R.string.shop_paid), tint = c.orangeText, chevron = true, action = { AppGraph.scope.launch { ShopStore.pollOnce(w) } }),
                QuetailSettingRow(uiStr(R.string.shop_reopen_pay), chevron = true, action = { openWebLink(w.payUrl) }),
                QuetailSettingRow(uiStr(R.string.common_cancel), tint = c.muted, action = { ShopStore.stopWaiting() }),
            ), footer = uiStr(R.string.shop_pending_hint))
        }
        // 头一组：手里有什么。买之前先看见余额，不用回账号页查。
        val mine = buildList {
            credits?.let { add(QuetailSettingRow(uiStr(R.string.account_credits_available), value = it.balance.toString(), mono = true)) }
            membership?.let { m ->
                val mem = m.member
                if (mem != null) add(QuetailSettingRow(uiStr(R.string.account_membership_section), value = uiStr(R.string.shop_mem_days_left, mem.tier_name, MembershipRules.daysLeft(mem.end_at, now))))
                else add(QuetailSettingRow(uiStr(R.string.account_membership_section), value = uiStr(R.string.s_9647b856), valueTint = c.muted))
                ShopRules.discountText(m.discount_pct)?.let { add(QuetailSettingRow(uiStr(R.string.account_member_shopping), value = it, mono = true)) }
            }
        }
        if (mine.isNotEmpty()) settingSection("mine", uiStr(R.string.me_title), mine)

        val s = shop
        if (s == null || s.items.isEmpty()) {
            settingSection("goods", uiStr(R.string.shop_tabGoods), listOf(QuetailSettingRow(if (loaded) uiStr(R.string.shop_none) else uiStr(R.string.duty_loading), enabled = false)))
        } else {
            listOf("会员", "积分充值", "重置卡与加量包").forEach { group ->
                val list = s.items.filter { ShopRules.group(it.kind) == group }
                if (list.isNotEmpty()) settingSection("g-$group", ShopRules.groupLabel(group), list.map { productRow(it, s.payment_connected) })
            }
        }
    }
}

/**
 * 「我的道具」一组（设计侧 236）：组头「我的道具 · N 张可用」；能用的一张一行，副行有效期（快过期带三角），
 * 白用的原因并进副行、「使用」变灰；「历史 N 张」一行点进二级页（不就地展开）。全空只剩一句。
 */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsSection(
    all: List<ShopItemDTO>, membership: MembershipDTO?, now: Instant,
    faint: androidx.compose.ui.graphics.Color, orangeText: androidx.compose.ui.graphics.Color,
) {
    val (usable, history) = ItemRules.split(all)
    if (usable.isEmpty() && history.isEmpty()) {
        meSection("items", uiStr(R.string.shop_tabMine), listOf(MeRow(QuetailSettingRow(uiStr(R.string.shop_no_items), sub = uiStr(R.string.shop_items_hint)))))
        return
    }
    val rows = usable.map { i ->
        val why = ItemRules.blocker(i, membership?.quota)
        val (warn, rest) = ItemRules.rowSub(i, now, why)
        // 白用的：「使用」灰掉、原因进副行（iOS 一行放不下「原因 + 灰钮」两段）。
        if (why != null) MeRow(QuetailSettingRow(i.name, sub = rest, value = uiStr(R.string.duty_notice_confirmOk), valueTint = faint), warn = warn)
        else MeRow(QuetailSettingRow(i.name, sub = rest, value = uiStr(R.string.duty_notice_confirmOk), valueTint = orangeText, chevron = true, action = { ShopStore.use(i) }), warn = warn)
    }.toMutableList()
    if (history.isNotEmpty()) rows += MeRow(QuetailSettingRow(uiStr(R.string.shop_history), value = uiStr(R.string.shop_history_count, history.size), chevron = true, action = { router.go(Route.SetShopHistory) }))
    meSection(
        "items", uiStr(R.string.shop_my_items, usable.size), rows,
        footer = if (usable.isEmpty()) null else uiStr(R.string.shop_items_hint),
    )
}

/** 一件商品那一行：付钱的可下单 / 积分的可买 / 都不行就灰字写原因。 */
private fun productRow(p: ShopProductDTO, paymentConnected: Boolean): QuetailSettingRow {
    val price = ShopRules.priceText(p)
    val sub = p.description.ifEmpty { null }
    if (PayRules.canCheckout(p, paymentConnected)) {
        return QuetailSettingRow(p.name, sub = sub, value = price, mono = true, chevron = true, action = { ShopStore.checkout(p) })
    }
    if (!ShopRules.canBuy(p)) {
        return QuetailSettingRow(p.name, sub = sub, value = "$price · ${ShopRules.reasonLabel(p.reason)}", valueTint = null)
    }
    return QuetailSettingRow(p.name, sub = sub, value = price, mono = true, chevron = true, action = { ShopStore.buy(p) })
}

// MARK: - 道具历史（设计侧 236：「历史」一行 push 进这一页，不就地展开）

@Composable
fun ShopHistoryPage() {
    val items by ShopStore.items.collectAsState()
    LaunchedEffect(Unit) { ShopStore.items.value = AccountApi.shopItems()?.items ?: ShopStore.items.value }
    QuetailScreen(title = uiStr(R.string.shop_item_history), onBack = { router.back() }) {
        val all = items
        if (all == null) {
            settingSection("h", null, listOf(QuetailSettingRow(uiStr(R.string.duty_loading), enabled = false)))
            return@QuetailScreen
        }
        val history = ItemRules.split(all).second
        if (history.isEmpty()) {
            settingSection("h", null, listOf(QuetailSettingRow(uiStr(R.string.shop_history_empty), enabled = false)))
            return@QuetailScreen
        }
        // 用过 / 过期 / 退款收回的道具，新到旧。每行「名字 / 时间 / 状态词」。
        settingSection("h", null, history.map { QuetailSettingRow(it.name, sub = ItemRules.historySub(it), value = ItemRules.stateLabel(it.state)) })
    }
}
