// 周期记账（二期）：规则列表（money.recur）+ 新建/编辑（money.recur.edit），照 iOS Features/Money/MoneyRecurViews.swift。
//
// 触发在服务端（拍板 D5；生活账本由 MoneyLocal 在本机补记）：这两页只管规则的增删改停，
// 到点写流水、停机补记都不是界面的事 —— 这两页没有任何「生成」逻辑。
//
// 编辑器照稿只有 每天/每周/每月/每年 四档（every_n 是服务端备用列，「每 N 个」等设计补稿再放开）。
// 批次 004 补上收入侧：编辑器顶部「记在哪边」分段控件，切了整组换分类芯片、不混排 ——
// 服务端只校 direction 本身合法，「分类属于该方向」这道门就由这个选择器挡。
package com.geek.quetail.feature.money

import com.geek.quetail.R
import com.geek.quetail.app.UiLang
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.QuetailChoice
import com.geek.quetail.designsystem.QuetailChoiceItem
import com.geek.quetail.designsystem.QuetailPickers
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geek.quetail.app.AppGraph
import com.geek.quetail.designsystem.QuetailBottomBar
import com.geek.quetail.designsystem.QuetailButton
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailFieldLabel
import com.geek.quetail.designsystem.QuetailGroupCard
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailMenuItem
import com.geek.quetail.designsystem.QuetailMoreMenu
import com.geek.quetail.designsystem.QuetailRevealSwipeRow
import com.geek.quetail.designsystem.QuetailRowDivider
import com.geek.quetail.designsystem.QuetailScreen
import com.geek.quetail.designsystem.QuetailSegment
import com.geek.quetail.designsystem.QuetailSegmentedControl
import com.geek.quetail.designsystem.QuetailSwipeAction
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailTopBarIcon
import com.geek.quetail.designsystem.QuetailTopBarText
import com.geek.quetail.designsystem.QuetailType
import com.geek.quetail.designsystem.quetailPhaseTop
import com.geek.quetail.designsystem.quetailScreenPhase
import com.geek.quetail.navigation.Route
import com.geek.quetail.navigation.QuetailAlert
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

// MARK: - 展示工具

/**
 * 周期规则的展示工具（iOS MoneyRecurFmt）。公开：首页的周期卡也要用 shortDate / cycleText。
 * 日期一律按**公历**（java.time 的 LocalDate 就是 ISO 历）：日本历 / 佛历手机上拼「年 / 月 / 号」会落到别的年里。
 */
object MoneyRecurFmt {
    /** "2026-09-05" → "9月5日"。列表「下次」与预览句用。iOS: MoneyRecurViews.swift:15 */
    fun shortDate(s: String): String {
        val p = s.split("-")
        val m = p.getOrNull(1)?.toIntOrNull()
        val d = p.getOrNull(2)?.toIntOrNull()
        if (p.size != 3 || m == null || d == null) return s
        return if (UiLang.english) "${Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)} $d" else "${m}月${d}日"
    }

    /** "2026-09-05" → "2026年9月5日"。结束日期要带年 —— 它常在一年以外。 */
    fun fullDate(s: String): String {
        val p = s.split("-")
        val y = p.getOrNull(0)?.toIntOrNull()
        val m = p.getOrNull(1)?.toIntOrNull()
        val d = p.getOrNull(2)?.toIntOrNull()
        if (p.size != 3 || y == null || m == null || d == null) return s
        return if (UiLang.english) "${Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)} $d, $y" else "${y}年${m}月${d}日"
    }

    /** 0 = 周一（规则的 week_day 口径）。 */
    val weekNames = listOf(uiStr(R.string.duty_wd_0), uiStr(R.string.duty_wd_1), uiStr(R.string.duty_wd_2), uiStr(R.string.duty_wd_3), uiStr(R.string.duty_wd_4), uiStr(R.string.duty_wd_5), uiStr(R.string.duty_wd_6))

    /**
     * 规则的周期一句话："每天 08:30" / "每周一 09:00" / "每月 5 号 09:00" / "每年 3月1日 09:00"。
     * every_n > 1 的规则界面还建不了，但服务端存在就要显示得出（"每 3 个月 5 号"）。iOS: MoneyRecurViews.swift:32
     */
    fun cycleText(r: MoneyRecurDTO): String {
        val day = r.first_date.takeLast(2).toIntOrNull() ?: 1
        val mo = r.first_date.drop(5).take(2).toIntOrNull() ?: 1
        val n = r.every_n
        return when (r.cycle) {
            "day" -> if (n > 1) uiStr(R.string.mrc_day_n, n, r.time_hhmm) else uiStr(R.string.mrc_day_1, r.time_hhmm)
            "week" -> if (n > 1) uiStr(R.string.mrc_week_n, n, weekNames[r.week_day.coerceIn(0, 6)], r.time_hhmm) else uiStr(R.string.mrc_week_1, weekNames[r.week_day.coerceIn(0, 6)], r.time_hhmm)
            "year" -> if (n > 1) uiStr(R.string.mrc_year_n, n, mo, day, r.time_hhmm) else uiStr(R.string.mrc_year_1, mo, day, r.time_hhmm)
            else -> if (n > 1) uiStr(R.string.mrc_month_n, n, day, r.time_hhmm) else uiStr(R.string.mrc_month_1, day, r.time_hhmm)
        }
    }

    /**
     * 首次~结束（含当天）里最后一个应记日期；一笔都没有回 null。
     * **必须和服务端 money_recur.last_occur_in_range 算得一样**（服务端是正本，这里只为保存前的当场拦截 ——
     * 拦不住的服务端还会再拦一道 400）。iOS: MoneyRecurViews.swift:47
     */
    fun lastOccur(cycle: String, first: LocalDate, end: LocalDate, weekDay: Int): LocalDate? {
        if (end < first) return null
        return when (cycle) {
            "day" -> end
            "week" -> {
                // DayOfWeek.value：1=周一…7=周日；规则的 0=周一 → +1。
                val target = weekDay + 1
                var d = end
                repeat(7) {
                    if (d.dayOfWeek.value == target) return if (d >= first) d else null
                    d = d.minusDays(1)
                }
                null
            }
            "year" -> {
                for (y in end.year downTo first.year) {
                    val c = monthDay(y, first.monthValue, first.dayOfMonth)
                    if (c <= end && c >= first) return c
                }
                null
            }
            else -> {
                var y = end.year
                var m = end.monthValue
                repeat(25) {
                    val c = monthDay(y, m, first.dayOfMonth)
                    if (c <= end && c >= first) return c
                    m -= 1
                    if (m == 0) { m = 12; y -= 1 }
                }
                null
            }
        }
    }

    /** 某年某月的「d 号」，短月顺延到月底（每月 31 号遇 2 月 → 2/28-29，不跳过）。 */
    private fun monthDay(year: Int, month: Int, day: Int): LocalDate {
        val f = LocalDate.of(year, month, 1)
        return f.withDayOfMonth(minOf(day, f.lengthOfMonth()))
    }

    /**
     * ⚠️ 这两个是**上行字段**（first_date / end_date / time_hhmm），一律走 MoneyWireDate：
     * 系统设成 12 小时制时 time_hhmm 会被写成 `8:30 PM`，阿拉伯语地区是 `٠٨:٣٠`。
     */
    fun dateString(ms: Long): String = MoneyWireDate.dateString(ms)

    fun timeString(ms: Long): String = MoneyWireDate.timeString(ms)

    /** 本地日期 → 线上 "YYYY-MM-DD"（经 MoneyWireDate，不自己拼）。 */
    internal fun wireDate(d: LocalDate): String = dateString(d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())

    /** 本地时刻 → 线上 "HH:mm"（经 MoneyWireDate）。 */
    internal fun wireTime(t: LocalTime): String =
        timeString(LocalDate.now().atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
}

// MARK: - 规则列表（money.recur）

/** 周期记账列表。iOS: MoneyRecurViews.swift:107 QuetailMoneyRecurListView */
@Composable
fun MoneyRecurListView() {
    val c = QuetailTheme.colors
    val rules by MoneyStore.recurRules.watch()
    val firstLoading by MoneyStore.recurFirstLoading.watch()
    val loadedOnce by MoneyStore.recurLoadedOnce.watch()
    val cats by MoneyStore.cats.watch()
    val offline by AppGraph.http.offline.watch()
    val locked by AppGraph.guard.locked.watch()
    val ledger by MoneyStore.ledger.watch()
    val scope = rememberCoroutineScope()

    if (locked && !MoneyStore.isLocal(ledger)) {
        QuetailScreen(uiStr(R.string.s_6bfdd1ac), onBack = { AppGraph.router.back() }) { item(key = "login") { MoneyNeedLogin() } }
        return
    }

    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    val openRow = remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(Unit) { MoneyStore.reloadRecur() }

    // 周期是**单独一条请求**（不在整页成败守门里），所以它有自己的标志位：原来这条请求失败时列表是空的，
    // 画出来就是「还没有周期记账」—— 把「拿不到」说成「你没建过」。
    val phase = remember(rules, firstLoading, loadedOnce, offline) { MoneyStore.recurScreenPhase(offline) }

    fun toggle(r: MoneyRecurDTO) {
        if (busy) return
        busy = true
        MoneyStore.launch {
            val ok = MoneyStore.pauseRecur(r.id, !r.paused)
            busy = false
            AppGraph.router.showToast(if (ok) (if (r.paused) uiStr(R.string.mr_resumed) else uiStr(R.string.mr_stopped)) else uiStr(R.string.mr_save_fail))
        }
    }

    /** 删除确认照稿逐句：已生成的流水**留着不动**（那些是真花过的钱），只是想停一停就用「停止」。 */
    fun confirmDelete(r: MoneyRecurDTO) {
        val body = if (r.done_count > 0) {
            uiStr(R.string.mr_del_body, r.done_count)
        } else {
            uiStr(R.string.mr_del_body2)
        }
        AppGraph.router.confirm(
            QuetailAlert(title = uiStr(R.string.mr_del_q, r.name), message = body, confirmLabel = uiStr(R.string.mr_del_rule), destructive = true) {
                MoneyStore.launch {
                    val ok = MoneyStore.deleteRecur(r.id)
                    AppGraph.router.showToast(if (ok) uiStr(R.string.mr_deleted) else uiStr(R.string.mr_del_fail))
                }
            },
        )
    }

    QuetailScreen(
        title = uiStr(R.string.s_6bfdd1ac),
        onBack = { AppGraph.router.back() },
        actions = { QuetailTopBarIcon(QuetailIconPaths.plus, uiStr(R.string.common_new), { AppGraph.router.go(Route.MoneyRecurEdit(null)) }, tint = c.orange) },
        refreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; MoneyStore.reloadRecur(); refreshing = false } },
        topContent = quetailPhaseTop(phase, live = true) { MoneyStore.launch { MoneyStore.retryRecur() } },
    ) {
        quetailScreenPhase(phase, { MoneyStore.launch { MoneyStore.retryRecur() } }, uiStr(R.string.mr_load_fail)) {
            if (rules.isEmpty()) {
                item(key = "empty") {
                    Text(
                        uiStr(R.string.s_8f6213c1),
                        color = c.muted, style = TextStyle(fontSize = 13.sp, lineHeight = (13 * 1.6).sp),
                        modifier = Modifier.moneyCard().padding(horizontal = 14.dp, vertical = 13.dp),
                    )
                }
            } else {
                item(key = "rules") {
                    QuetailGroupCard {
                        rules.forEachIndexed { i, r ->
                            key(r.id) {
                                if (i > 0) QuetailRowDivider()
                                // iOS swipeActions 声明顺序是 删除、停止（最外侧在前），屏幕上左→右是 停止、删除。
                                QuetailRevealSwipeRow(
                                    trailing = listOf(
                                        QuetailSwipeAction(
                                            if (r.paused) uiStr(R.string.s_79cc871c) else uiStr(R.string.chat_stopReply),
                                            if (r.paused) QuetailIconPaths.play else QuetailIconPaths.ban,
                                            c.warning, c.onWarning,
                                        ) { toggle(r) },
                                        QuetailSwipeAction(uiStr(R.string.chat_menu_delete), QuetailIconPaths.trash, c.danger, c.onDanger) { confirmDelete(r) },
                                    ),
                                    openRow = openRow, rowKey = r.id,
                                ) {
                                    // 分类名 / 图标在这里取：cats 变了（改名、换图标）这一层会重组，行跟着拿到新值。
                                    val k = cats.firstOrNull { it.slug == r.cat }
                                    RuleRow(r, catName = k?.let { MoneySeedNames.catDisplay(it.slug, it.name) } ?: r.cat, catArt = MoneyCatArt.icon(r.cat, k?.icon))
                                }
                            }
                        }
                    }
                }
            }
            item(key = "foot") {
                // 稿的页脚原话（「不推通知」「带周期标记」都是拍板过的行为）。数「在跑」的口径同首页那张卡。
                val live = rules.count { !it.paused && it.next_at_ms > 0 }
                Text(
                    uiStr(R.string.mr_summary, rules.size, live),
                    color = c.faint, style = TextStyle(fontSize = 12.sp, lineHeight = (12 * 1.65).sp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/** 一条规则。分类名查不到时回退成 slug 本身（同 MoneyStore.catName），别让那行消失。iOS: MoneyRecurViews.swift:167 */
@Composable
private fun RuleRow(r: MoneyRecurDTO, catName: String, catArt: String) {
    val c = QuetailTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.card).clickable { AppGraph.router.go(Route.MoneyRecurEdit(r.id)) }
            // 带两行副文，走「独立卡带第二行 60 起」那一档（iosShell.list.row）。
            .defaultMinSize(minHeight = QuetailDimens.rowMinHSub)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .alpha(if (r.paused) 0.62f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // iOS 34 方块、圆角 10（MoneyRecurViews.swift:170）。
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(QuetailDimens.radiusControl)).background(if (r.paused) c.chip else c.orangeSoft),
            contentAlignment = Alignment.Center,
        ) { QuetailIcon(catArt, if (r.paused) c.faint else c.orangeText, size = 17.dp) }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    r.name, color = c.text, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    catName, color = c.muted, style = TextStyle(fontSize = 10.5.sp), maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.chip).padding(horizontal = 7.dp, vertical = 1.dp),
                )
            }
            Text(
                "${MoneyRecurFmt.cycleText(r)} · ${history(r)}", color = c.faint, style = TextStyle(fontSize = 11.5.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                MoneyFmt.yuan(r.cents), color = c.text,
                style = TextStyle(fontSize = 14.5.sp, fontWeight = QuetailType.weight560, fontFamily = FontFamily.Monospace),
            )
            // 停用时给一句完整的说明，别和名称旁的态重复（稿原话）。
            Text(
                nextText(r), color = if (r.paused || r.next_at_ms == 0L) c.faint else c.orangeText,
                style = TextStyle(fontSize = 11.sp),
            )
        }
    }
}

/** 「已自动记 N 笔 · 最近 M月d日」—— 两个值都是服务端从流水现算的**真值**。 */
private fun history(r: MoneyRecurDTO): String {
    if (r.done_count <= 0) return uiStr(R.string.mr_never)
    val d = Instant.ofEpochMilli(r.last_done_ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return uiStr(R.string.mr_done, r.done_count, d.monthValue, d.dayOfMonth)
}

private fun nextText(r: MoneyRecurDTO): String = when {
    r.paused -> uiStr(R.string.mr_stopped)
    r.next_at_ms == 0L -> uiStr(R.string.mr_ended)
    else -> uiStr(R.string.mr_next, MoneyRecurFmt.shortDate(r.next_date))
}

// MARK: - 新建 / 编辑规则（money.recur.edit）

/** 新建 / 编辑一条周期规则。id == null = 新建。iOS: MoneyRecurViews.swift:266 QuetailMoneyRecurEditView */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyRecurEditView(id: String?) {
    val c = QuetailTheme.colors
    val rules by MoneyStore.recurRules.watch()
    val cats by MoneyStore.cats.watch()
    val locked by AppGraph.guard.locked.watch()
    val ledger by MoneyStore.ledger.watch()
    val title = if (id == null) uiStr(R.string.s_3d226f5b) else uiStr(R.string.s_30d3cf90)

    if (locked && !MoneyStore.isLocal(ledger)) {
        QuetailScreen(title, onBack = { AppGraph.router.back() }) { item(key = "login") { MoneyNeedLogin() } }
        return
    }

    val editing = id?.let { rid -> rules.firstOrNull { it.id == rid } }

    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var merchant by remember { mutableStateOf("") }
    /** 记在哪边（批次 004）。切方向时分类跳到那一侧第一个、sub 清空 —— sub 挂在旧分类名下，跟着过去就是脏数据。 */
    var dir by remember { mutableStateOf("expense") }
    var cat by remember { mutableStateOf("housing") }
    /** 编辑时保住原规则的 sub（编辑器没画 sub，不该因为没画就抹掉）；切方向清空。 */
    var sub by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf("month") }
    var weekDay by remember { mutableIntStateOf(0) }
    var firstDate by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
    var time by remember { mutableStateOf(LocalTime.of(9, 0)) }
    var endsOnDate by remember { mutableStateOf(false) }
    var endDate by remember { mutableStateOf(LocalDate.now().plusYears(1)) }
    var showFirstPick by remember { mutableStateOf(false) }
    var showTimePick by remember { mutableStateOf(false) }
    var showEndPick by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var seeded by remember { mutableStateOf(false) }

    // 编辑：拿规则的值灌进表单，只灌一次（规则表是异步拉的，冷进时等它到了再灌）。
    LaunchedEffect(editing != null) {
        val r = editing ?: return@LaunchedEffect
        if (seeded) return@LaunchedEffect
        seeded = true
        name = r.name
        amount = String.format(Locale.ROOT, "%.2f", r.cents / 100.0)
        merchant = r.merchant
        dir = r.direction
        cat = r.cat
        sub = r.sub
        cycle = r.cycle
        weekDay = r.week_day
        // ⚠️ 解析服务端的字段也走 MoneyWireDate：佛历手机把 `2026-09-05` 读成公元 1483 年，人什么都没改、
        // 点一下保存，first_date 就被写回成 `1483-09-05`。
        MoneyWireDate.parse(r.first_date, r.time_hhmm)?.let { ms ->
            val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
            firstDate = t.toLocalDate()
            time = t.toLocalTime().withSecond(0).withNano(0)
        }
        endsOnDate = r.end_kind == "date"
        if (endsOnDate) MoneyWireDate.parse(r.end_date)?.let { ms -> endDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate() }
    }

    /**
     * ⚠️ **一条规则的金额必须大于 0**（`> 0`，不是 `>= 0`）—— 一笔账可以是 0（它真发生过），
     * 一条规则不能是 0：一条每月自动记 ¥0 的规则会一直往账本里灌空行。
     */
    val cents = MoneyAmount.cents(amount)?.takeIf { it > 0 }

    /** 「一笔都记不到」当场拦（稿的两句原话）。服务端还有一道同款 400 兜底。iOS: MoneyRecurViews.swift:544 */
    val endBadText: String? = run {
        if (!endsOnDate) return@run null
        if (MoneyRecurFmt.lastOccur(cycle, firstDate, endDate, weekDay) != null) return@run null
        val f = MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(firstDate))
        if (endDate < firstDate) return@run uiStr(R.string.mr_end_before, f)
        uiStr(R.string.mr_no_occur, f, MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(endDate)))
    }

    val canSave = name.isNotBlank() && cents != null && endBadText == null && !busy

    fun pickWeek() {
        QuetailChoice.present(
            title = uiStr(R.string.duty_edit_weekly),
            items = MoneyRecurFmt.weekNames.mapIndexed { i, w -> QuetailChoiceItem(uiStr(R.string.mr_weekday, w), checked = weekDay == i) { weekDay = i } },
            key = "money-recur-week",
        )
    }

    fun pickEnd() {
        QuetailChoice.present(
            title = uiStr(R.string.duty_card_end),
            items = listOf(
                QuetailChoiceItem(uiStr(R.string.mr_no_end), checked = !endsOnDate) { endsOnDate = false },
                QuetailChoiceItem(uiStr(R.string.mr_end_day), checked = endsOnDate) { endsOnDate = true },
            ),
            key = "money-recur-end",
        )
    }

    fun save() {
        val n = name.trim()
        if (n.isEmpty()) { AppGraph.router.showToast(uiStr(R.string.mr_name_first)); return }
        val cc = cents ?: run { AppGraph.router.showToast(uiStr(R.string.mr_amount_pos)); return }
        endBadText?.let { bad ->
            AppGraph.router.showToast(if (bad.startsWith(uiStr(R.string.mr_end_before2))) uiStr(R.string.mr_end_after) else uiStr(R.string.mr_none_in_range))
            return
        }
        if (busy) return
        val firstWire = MoneyRecurFmt.wireDate(firstDate)
        val timeWire = MoneyRecurFmt.wireTime(time)
        val endWire = if (endsOnDate) MoneyRecurFmt.wireDate(endDate) else ""
        val everyN = editing?.every_n ?: 1
        val tz = MoneyFmt.tzOffsetMin
        // 本地再过一道与服务端 `_validate` 同口径的校验（MoneyLocalRules.validateRule）：上面三句只拦了
        // 看得见的那三种，其余（时刻 / 时区 / 周几越界）理论上到不了这里，真到了就别发一个必然 400 的请求。
        // ⚠️ Android 补的一道，iOS 页面里没有；提示是 Android 自拟的（iOS 没有这一句）。
        val probe = MoneyRecurDTO(
            id = editing?.id ?: "probe", name = n, cents = cc, direction = dir, cat = cat, sub = sub,
            merchant = merchant.trim(), cycle = cycle, every_n = everyN, week_day = weekDay, first_date = firstWire,
            time_hhmm = timeWire, tz_offset_min = tz, end_kind = if (endsOnDate) "date" else "never", end_date = endWire,
        )
        if (runCatching { MoneyLocalRules.validateRule(probe) }.getOrNull() == null) {
            AppGraph.router.showToast(uiStr(R.string.mr_invalid))
            return
        }
        busy = true
        // 字段名照 iOS saveRecur 的 body —— 服务端那张表（本机账本走同一份字段）。
        val body = buildJsonObject {
            put("name", n)
            put("cents", cc)
            put("direction", dir)
            put("cat", cat)
            put("sub", sub)
            put("merchant", merchant.trim())
            put("cycle", cycle)
            put("every_n", everyN)
            put("week_day", weekDay)
            put("first_date", firstWire)
            put("time_hhmm", timeWire)
            put("tz_offset_min", tz)
            put("end_kind", if (endsOnDate) "date" else "never")
            put("end_date", endWire)
        }
        MoneyStore.launch {
            val ok = MoneyStore.saveRecur(editing?.id, body)
            busy = false
            if (!ok) { AppGraph.router.showToast(uiStr(R.string.mr_save_fail)); return@launch }
            AppGraph.router.showToast(if (id == null) uiStr(R.string.mr_created) else uiStr(R.string.mr_saved))
            // ⚠️ 异步回应之后不用裸 back()：请求在飞时人可能已经返回 / 切 tab 推了别的页。只在眼前仍是这一页时才退。
            AppGraph.router.back(ifShowing = Route.MoneyRecurEdit(id))
        }
    }

    fun askDelete() {
        val r = editing ?: return
        val body = if (r.done_count > 0) {
            uiStr(R.string.mr_del_body3)
        } else {
            uiStr(R.string.mr_del_body4)
        }
        AppGraph.router.confirm(
            QuetailAlert(title = uiStr(R.string.mr_del_q, r.name), message = body, confirmLabel = uiStr(R.string.mr_del_rule), destructive = true) {
                MoneyStore.launch {
                    val ok = MoneyStore.deleteRecur(r.id)
                    AppGraph.router.showToast(if (ok) uiStr(R.string.mr_deleted) else uiStr(R.string.mr_del_fail))
                    if (ok) AppGraph.router.back(ifShowing = Route.MoneyRecurEdit(id))
                }
            },
        )
    }

    QuetailScreen(
        title = title,
        onBack = { AppGraph.router.back() },
        leading = { QuetailTopBarText(uiStr(R.string.common_cancel), { AppGraph.router.back() }) },
        actions = {
            // ⋯ 只装破坏性动作（iosShell.toolbar）。新建态没有可删的东西，不出这颗。
            if (editing != null) QuetailMoreMenu(listOf(QuetailMenuItem(uiStr(R.string.s_9d479661), danger = true) { askDelete() }))
        },
        contentPadding = PaddingValues(start = QuetailDimens.pagePadX, end = QuetailDimens.pagePadX, top = QuetailDimens.sp2, bottom = 24.dp),
        spacing = 13.dp,
        bottomBar = {
            // 底部只留「保存」这一颗。「删除」被骨架 iosShell.toolbar.noDestructiveAtBottom 挪进了右上角 ⋯。
            QuetailBottomBar {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuetailButton(if (id == null) uiStr(R.string.mr_create_action) else uiStr(R.string.mr_save_action), { save() }, Modifier.fillMaxWidth(), enabled = canSave)
                    if (editing != null) {
                        Text(uiStr(R.string.s_ea28098e), color = c.muted, style = TextStyle(fontSize = 11.5.sp))
                    }
                }
            }
        },
    ) {
        // MARK: 名字 / 金额 / 备注 / 分类
        item(key = "basic") {
            Column(Modifier.moneyCard()) {
                // 「记在哪边」是词表定稿（记一笔、周期记账、新增分类三处同词）。
                QuetailFieldLabel(uiStr(R.string.mr_side), Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp))
                QuetailSegmentedControl(
                    segments = listOf(QuetailSegment(uiStr(R.string.s_eb515982)), QuetailSegment(uiStr(R.string.s_aaaf7ca1))),
                    selected = if (dir == "income") 1 else 0,
                    onSelect = { i ->
                        val d = if (i == 1) "income" else "expense"
                        if (d != dir) {
                            dir = d
                            cat = MoneyStore.enabledCats(d).firstOrNull()?.slug ?: if (d == "income") "other_in" else "other"
                            sub = ""
                        }
                    },
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 7.dp, bottom = if (dir == "income") 7.dp else 12.dp),
                )
                if (dir == "income") {
                    Text(
                        uiStr(R.string.s_1b43b04c), color = c.muted,
                        style = TextStyle(fontSize = 11.5.sp, lineHeight = (11.5 * 1.55).sp),
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                    )
                }
                QuetailRowDivider()
                FieldRow(uiStr(R.string.duty_edit_name)) { InlineField(name, { name = it }, uiStr(R.string.s_2f1330ef), Modifier.weight(1f)) }
                QuetailRowDivider()
                FieldRow(uiStr(R.string.mr_amount)) {
                    Spacer(Modifier.weight(1f))
                    Text("¥", color = c.muted, style = TextStyle(fontSize = 14.sp))
                    InlineField(
                        amount, { amount = it }, "0.00", Modifier.widthIn(max = 140.dp),
                        mono = true, faint = cents == null, keyboard = KeyboardType.Decimal,
                    )
                }
                QuetailRowDivider()
                FieldRow(uiStr(R.string.s_e0361480)) { InlineField(merchant, { merchant = it }, uiStr(R.string.s_1fae0ef8), Modifier.weight(1f)) }
                QuetailRowDivider()
                // 分类芯片跟着「记在哪边」整组换（批次 004）：数据驱动，含兜底分类 —— 记一笔的选择器就是这个口径。
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    cats.filter { it.direction == dir && it.enabled }.forEach { k ->
                        val on = cat == k.slug
                        val pill = RoundedCornerShape(50)
                        Box(Modifier.heightIn(min = QuetailDimens.tapMin).clickable(role = Role.Button) { cat = k.slug }, contentAlignment = Alignment.Center) {
                            Row(
                                Modifier.height(34.dp).clip(pill).background(if (on) c.orangeSoft else c.card)
                                    .border(if (on) 1.5.dp else QuetailDimens.borderW, if (on) c.orange else c.border, pill).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                QuetailIcon(MoneyCatArt.icon(k.slug, k.icon), if (on) c.orangeText else moneySlotColor(k.slot), size = 13.dp)
                                Text(MoneySeedNames.catDisplay(k.slug, k.name), color = if (on) c.orangeText else c.muted, style = TextStyle(fontSize = 13.sp, fontWeight = QuetailType.weight560))
                            }
                        }
                    }
                }
            }
        }

        // MARK: 周期
        item(key = "cycle") {
            val cycles = listOf("day" to uiStr(R.string.duty_days_everyday), "week" to uiStr(R.string.reminder_rule_weekly), "month" to uiStr(R.string.reminder_rule_monthly), "year" to uiStr(R.string.mr_yearly))
            Column(Modifier.moneyCard()) {
                QuetailSegmentedControl(
                    segments = cycles.map { QuetailSegment(it.second) },
                    selected = cycles.indexOfFirst { it.first == cycle }.coerceAtLeast(0),
                    onSelect = { cycle = cycles[it].first },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
                if (cycle == "week") {
                    QuetailRowDivider()
                    ChipRow(uiStr(R.string.duty_edit_weekly)) { Chip(uiStr(R.string.mr_weekday2, MoneyRecurFmt.weekNames[weekDay.coerceIn(0, 6)])) { pickWeek() } }
                }
                if (cycle == "month" || cycle == "year") {
                    QuetailRowDivider()
                    ChipRow(uiStr(R.string.mr_first_day)) { Chip(MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(firstDate))) { showFirstPick = true } }
                }
                QuetailRowDivider()
                // 首次日期 / 时间是两个值（改时间不动日期），各自单开（批次 007：一个值 = 一个字段）。
                ChipRow(if (cycle == "day") uiStr(R.string.mr_time) else uiStr(R.string.duty_brief_time)) { Chip(MoneyRecurFmt.wireTime(time), mono = true) { showTimePick = true } }
                // 只有落在 29/30/31 号才解释顺延，别在别的日期上唠叨（稿原话）。
                if (cycle == "month" && firstDate.dayOfMonth >= 29) {
                    Text(
                        uiStr(R.string.mr_month_edge, firstDate.dayOfMonth),
                        color = c.muted, style = TextStyle(fontSize = 11.5.sp),
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 11.dp),
                    )
                }
            }
        }

        // MARK: 结束
        item(key = "end") {
            Column(Modifier.moneyCard()) {
                ChipRow(uiStr(R.string.duty_card_end)) { Chip(if (endsOnDate) uiStr(R.string.mr_end_day) else uiStr(R.string.mr_no_end)) { pickEnd() } }
                if (endsOnDate) {
                    QuetailRowDivider()
                    ChipRow(uiStr(R.string.mr_end_date)) { Chip(MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(endDate))) { showEndPick = true } }
                    if (endBadText != null) {
                        Text(
                            endBadText, color = c.dangerText, style = TextStyle(fontSize = 11.5.sp, fontWeight = QuetailType.weight560),
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 11.dp),
                        )
                    } else {
                        Text(
                            uiStr(R.string.s_046ef328), color = c.muted, style = TextStyle(fontSize = 11.5.sp),
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 11.dp),
                        )
                    }
                }
            }
        }

        // MARK: 预览
        item(key = "preview") {
            Row(Modifier.padding(horizontal = 3.dp), verticalAlignment = Alignment.Top) {
                MoneySrc.badge("recur")?.let { QuetailIcon(it.second, c.orangeText, size = 13.dp, modifier = Modifier.padding(top = 2.dp)) }
                Spacer(Modifier.width(8.dp))
                Text(
                    previewText(cycle, weekDay, firstDate, time, endsOnDate, endDate), color = c.muted,
                    style = TextStyle(fontSize = 12.5.sp, lineHeight = (12.5 * 1.55).sp),
                )
            }
        }
    }

    // 暂用 M3 DatePicker/TimePicker；提醒代理在另一分支做 QuetailDateTimePanel，合并后统一替换。
    if (showFirstPick) {
        RecurDatePickerDialog(initial = firstDate, min = null, minNote = null, onDismiss = { showFirstPick = false }) { firstDate = it }
    }
    if (showTimePick) {
        RecurTimePickerDialog(initial = time, onDismiss = { showTimePick = false }) { time = it }
    }
    if (showEndPick) {
        // 结束日期带下界：早于首次日期的日子在面板里就点不动，比事后标红省一步。
        RecurDatePickerDialog(
            initial = endDate, min = firstDate,
            minNote = uiStr(R.string.mr_end_pick_hint, MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(firstDate))),
            onDismiss = { showEndPick = false },
        ) { endDate = it }
    }
}

/**
 * 预览句照稿 mreVM：只排得到一笔时别说「之后每年一笔」—— 那句承诺了循环，跟「最后一笔」自相矛盾。
 * iOS: MoneyRecurViews.swift:561
 */
private fun previewText(cycle: String, weekDay: Int, firstDate: LocalDate, time: LocalTime, endsOnDate: Boolean, endDate: LocalDate): String {
    val t = MoneyRecurFmt.wireTime(time)
    val tail: String
    if (endsOnDate) {
        val lastAt = MoneyRecurFmt.lastOccur(cycle, firstDate, endDate, weekDay)
        if (lastAt != null) {
            if (lastAt == firstDate) {
                return uiStr(R.string.mr_once, MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(firstDate)), t)
            }
            tail = uiStr(R.string.mr_last, MoneyRecurFmt.fullDate(MoneyRecurFmt.wireDate(lastAt)), t)
        } else {
            tail = uiStr(R.string.mr_none)
        }
    } else {
        tail = uiStr(R.string.mr_until_stop)
    }
    val mo = firstDate.monthValue
    val d = firstDate.dayOfMonth
    return when (cycle) {
        "day" -> uiStr(R.string.mr_p_day, t, tail)
        "week" -> uiStr(R.string.mr_p_week, MoneyRecurFmt.weekNames[weekDay.coerceIn(0, 6)], t, tail)
        "year" -> uiStr(R.string.mr_p_year, mo, d, t, tail)
        else -> uiStr(R.string.mr_p_month, mo, d, t, d, tail)
    }
}

// MARK: 小件

/** 表单行：左标签 15 + 右侧内容，行高 48（iOS `.padding(.horizontal, 14).frame(minHeight: 48)`）。 */
@Composable
private fun FieldRow(label: String, trailing: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val c = QuetailTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = QuetailDimens.rowMinH).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, color = c.text, style = TextStyle(fontSize = 15.sp))
        trailing()
    }
}

/** 右对齐的行内输入框（iOS `TextField` + `.multilineTextAlignment(.trailing)`）。 */
@Composable
private fun InlineField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    mono: Boolean = false,
    faint: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    val c = QuetailTheme.colors
    val style = if (mono) {
        TextStyle(fontSize = 15.5.sp, fontWeight = QuetailType.weight560, fontFamily = FontFamily.Monospace, color = if (faint) c.faint else c.text, textAlign = TextAlign.End)
    } else {
        TextStyle(fontSize = 14.5.sp, color = c.text, textAlign = TextAlign.End)
    }
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = true, textStyle = style,
        cursorBrush = SolidColor(c.orange), keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier,
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                if (value.isEmpty()) Text(placeholder, color = c.faint, style = style.copy(color = c.faint))
                inner()
            }
        },
    )
}

/** 「标签 … 芯片」一行，行高 48。 */
@Composable
private fun ChipRow(label: String, chips: @Composable () -> Unit) {
    val c = QuetailTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = QuetailDimens.rowMinH).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = c.text, style = TextStyle(fontSize = 15.sp), modifier = Modifier.weight(1f))
        chips()
    }
}

/** 值芯片：36 高、圆角 10、chip 底；热区补到 44（同 MoneyAddView.timeChip）。 */
@Composable
private fun Chip(label: String, mono: Boolean = false, onClick: () -> Unit) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(QuetailDimens.radiusControl)
    Box(Modifier.heightIn(min = QuetailDimens.tapMin).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.height(36.dp).clip(shape).background(c.chip).border(QuetailDimens.borderW, c.border, shape).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label, color = c.text,
                style = TextStyle(fontSize = 14.sp, fontWeight = QuetailType.weight560, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default),
            )
        }
    }
}

/**
 * 日期选择 —— 走共用的 QuetailDateTimePanel（iOS quetailDatePicker）。弹层由 Router 托管，
 * 所以这里弹出去之后立刻 onDismiss 把「要弹」的旗子放下；取消就是什么都不回。
 */
@Composable
private fun RecurDatePickerDialog(initial: LocalDate, min: LocalDate?, minNote: String?, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    LaunchedEffect(Unit) {
        val zone = ZoneId.systemDefault()
        QuetailPickers.presentDate(
            uiStr(R.string.reminder_sub_date), initial.atStartOfDay(zone).toInstant().toEpochMilli(),
            minDayMs = min?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(), minNote = minNote,
        ) { ms -> onPick(Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()) }
        onDismiss()
    }
}

/** 时刻选择（24 小时制，线上 time_hhmm 也是 24 小时）—— 走共用的 QuetailDateTimePanel 时分滚轮。 */
@Composable
private fun RecurTimePickerDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    LaunchedEffect(Unit) {
        val zone = ZoneId.systemDefault()
        val ms = LocalDate.now(zone).atTime(initial).atZone(zone).toInstant().toEpochMilli()
        QuetailPickers.presentTime(uiStr(R.string.duty_brief_time), ms) { picked -> onPick(Instant.ofEpochMilli(picked).atZone(zone).toLocalTime().withSecond(0).withNano(0)) }
        onDismiss()
    }
}
