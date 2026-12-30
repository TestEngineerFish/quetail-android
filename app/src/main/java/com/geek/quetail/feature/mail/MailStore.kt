package com.geek.quetail.feature.mail

import android.net.Uri
import android.provider.OpenableColumns
import com.geek.quetail.app.AppForeground
import com.geek.quetail.app.AppGraph
import com.geek.quetail.net.QuetailJson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 邮箱是设备功能，不随长尾雀账号登出。只有用户点击的在线翻译经过长尾雀会话。 */
internal object MailStore {
    /** 对外不暴露凭据。数据尚未读到时和没有邮箱严格区分。 */
    private val current = MutableStateFlow<MailSnapshot?>(null)
    /** 供工具页、统一列表、账号与草稿页订阅。 */
    val snapshot: StateFlow<MailSnapshot?> = current
    /** 密钥不可用、密文损坏不能当作空账号覆盖。 */
    val storageError = MutableStateFlow(false)
    /** 前台轮询按账号记录错误，不用局部失败清空其他邮箱。 */
    val failures = MutableStateFlow<Map<String, MailIssue>>(emptyMap())
    /** 同步中仅影响该邮箱的列表，阅读使用单独只读连接。 */
    val refreshing = MutableStateFlow<Set<String>>(emptySet())
    /** 磁盘提交成功后才替换本机快照。 */
    @Volatile private var catalog = MailCatalog()
    /** 单账号串行化水位、修改、移除和投递。 */
    private val locks = ConcurrentHashMap<String, Mutex>()
    /** 多账号初次打开时限制同时握手数量。 */
    private val slots = Semaphore(3)
    /** 回到前台即补查一次，退到后台取消后续轮询。 */
    private val foreground = MutableStateFlow(false)
    /** 三端使用同一份预设，变更由跨仓测试提示。 */
    val providers by lazy {
        val raw = AppGraph.context.assets.open("mail/providers.json").bufferedReader().use { it.readText() }
        QuetailJson.decodeFromString<List<MailProvider>>(raw)
    }

    /** 整个模块只在进程初始化时注册一次，不申请后台常驻。 */
    fun install() {
        AppForeground.listeners += { foreground.value = it }
        load()
        AppGraph.scope.launch {
            combine(foreground, current.map { it?.accounts.orEmpty() }.distinctUntilChanged()) { on, list ->
                if (on) list else emptyList()
            }.collectLatest { accounts ->
                coroutineScope {
                    accounts.forEach { a ->
                        launch {
                            val interval = providers.first { it.id == a.provider }.pollSec
                            while (isActive && foreground.value) {
                                sync(a.id)
                                delay(interval * 1000L)
                            }
                        }
                    }
                }
            }
        }
    }

    /** 加密索引失败时由用户原地重试，旧内容保留。 */
    fun load() {
        if (current.value != null) return
        storageError.value = false
        AppGraph.scope.launch(Dispatchers.IO) {
            try {
                val data = MailLocal.load()
                check(data.snapshot.accounts.all { a -> providers.any { it.id == a.provider } })
                synchronized(this@MailStore) {
                    if (current.value == null) {
                        catalog = data
                        current.value = data.snapshot
                    }
                }
            } catch (_: Exception) {
                storageError.value = true
            }
        }
    }

    /** 不能在主线程解密或执行网络请求，异常永远只返回固定分类。 */
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: MailFailure) {
            throw e
        } catch (_: Exception) {
            throw MailFailure(MailIssue.Storage)
        }
    }

    /** 只串行化本机事务，不持磁盘锁等网络。 */
    @Synchronized
    private fun commit(edit: (MailCatalog) -> MailCatalog) {
        if (current.value == null) throw MailFailure(MailIssue.Storage)
        val next = edit(catalog)
        if (next == catalog) return
        try {
            MailLocal.save(next)
        } catch (_: Exception) {
            throw MailFailure(MailIssue.Storage)
        }
        catalog = next
        current.value = next.snapshot
    }

    /** 找不到账号时不得把正在处理的操作切换给另一个邮箱。 */
    private fun account(id: String): MailAccount =
        catalog.snapshot.accounts.find { it.id == id } ?: throw MailFailure(MailIssue.Changed)

    /** 网络操作只接受本机已保存的服务端参数。 */
    private fun wire(id: String): MailWire {
        val a = account(id)
        val secret = catalog.secrets[id] ?: throw MailFailure(MailIssue.Credentials)
        return MailWire(a, providers.first { it.id == a.provider }, secret, consented = { AppGraph.prefs.privacyConsented })
    }

    /** 修改互斥按账号分离，读正文不必排在耗时的列表和附件之前。 */
    private suspend fun <T> serial(id: String, block: () -> T): T =
        locks.computeIfAbsent(id) { Mutex() }.withLock { io(block) }

    /** 新账号需先验证两个协议。更新授权码时只允许原账号和原服务器。 */
    suspend fun add(a: MailAccount, secret: String, renew: Boolean) = serial(a.id) {
        val p = providers.firstOrNull { it.id == a.provider } ?: throw MailFailure(MailIssue.Invalid)
        if (a.provider != "custom" && (a.imap != p.imap || a.smtp != p.smtp)) throw MailFailure(MailIssue.Invalid)
        if (renew && a != account(a.id)) throw MailFailure(MailIssue.Changed)
        if (catalog.snapshot.accounts.any { it.id != a.id && it.email.equals(a.email, true) }) throw MailFailure(MailIssue.Duplicate)
        MailWire(a, p, secret, consented = { AppGraph.prefs.privacyConsented }).verify()
        commit { old ->
            val items = old.snapshot.accounts
            if (!renew && items.any { it.email.equals(a.email, true) }) throw MailFailure(MailIssue.Duplicate)
            old.copy(snapshot = old.snapshot.copy(accounts = if (renew) items else items + a), secrets = old.secrets + (a.id to secret))
        }
        if (renew) AppGraph.scope.launch { sync(a.id) }
    }

    /** 只改本设备的邮件提醒偏好。 */
    suspend fun reminders(id: String, enable: Boolean) = serial(id) {
        commit { old ->
            old.copy(snapshot = old.snapshot.copy(accounts = old.snapshot.accounts.map { if (it.id == id) it.copy(notify = enable) else it }))
        }
    }

    /** 本机移除不给邮件服务器发送删除命令，同时清理本机草稿和通知。 */
    suspend fun remove(id: String) = serial(id) {
        val old = catalog.snapshot.drafts.filter { it.account == id }
        commit { data ->
            val s = data.snapshot
            data.copy(snapshot = s.copy(accounts = s.accounts.filterNot { it.id == id },
                drafts = s.drafts.filterNot { it.account == id }, inbox = s.inbox - id), secrets = data.secrets - id)
        }
        old.flatMap { it.files }.forEach { MailLocal.remove(it.id) }
        failures.update { it - id }
        MailNotices.remove(id)
    }

    /** 前台同步只取最近信头；UIDVALIDITY 改变后旧缓存无条件失效，首次同步不提醒。 */
    suspend fun sync(id: String) {
        // #58：IMAP 不走统一 HTTP 出口，隐私同意前在同步入口直接返回；MailWire 建连接前还有兜底。
        if (!AppGraph.prefs.privacyConsented) return
        synchronized(refreshing) {
            if (id in refreshing.value) return
            refreshing.value += id
        }
        try {
            slots.withPermit {
                serial(id) {
                    val a = account(id)
                    val old = catalog.snapshot.inbox[id]
                    val page = wire(id).page()
                    val cached = old?.rows.orEmpty().associateBy { it.ref }
                    val result = page.copy(rows = page.rows.map { it.copy(snippet = cached[it.ref]?.snippet.orEmpty()) })
                    commit { it.copy(snapshot = it.snapshot.copy(inbox = it.snapshot.inbox + (id to result))) }
                    failures.update { it - id }
                    if (a.notify && foreground.value) MailNotices.post(a, MailRules.arrived(old, result))
                    // #54：同步完低优先级预取最新几封正文 —— 用户点开的大概率就是它们。
                    prefetch(id, result.rows.take(MailCacheRules.PREFETCH_AFTER_SYNC))
                }
            }
        } catch (e: MailFailure) {
            if (catalog.snapshot.accounts.any { it.id == id }) failures.update { it + (id to e.issue) }
        } finally {
            refreshing.update { it - id }
        }
    }

    /** 前台手动下拉刷新，可以并行加载多个邮箱。 */
    suspend fun refresh() = coroutineScope {
        current.value?.accounts.orEmpty().forEach { launch { sync(it.id) } }
    }

    /** 根据当前选择加载目录、下一页或服务端搜索。 */
    suspend fun page(id: String, path: String, limit: Int, query: String) = slots.withPermit {
        io { wire(id).page(path, limit, query).also { account(id) } }
    }

    /** 账号目录仅在作者打开时请求。 */
    suspend fun folders(id: String) = io { wire(id).folders().also { account(id) } }

    /** 仅在已载入账号、已结束编辑后才解析通知。损坏或过期链接统一回到收件箱。 */
    suspend fun notice(tap: MailTap): MailOpen? = io {
        if (catalog.snapshot.accounts.isEmpty()) return@io null
        val ref = runCatching { MailLocal.openNotice(tap) }.getOrNull() ?: return@io null
        catalog.snapshot.notice(ref)
    }

    /** 只读请求完成后再次检查账号及世代，避免拉取途中移除邮箱或重建收件箱。
     *  quetail-android#54：先查磁盘正文缓存（命中秒开）， miss 才走 IMAP 整封；
     *  拉到即落缓存（单封超上限不写），并低优先级预取相邻几封。 */
    suspend fun read(target: MailOpen): MailLetter = io {
        val ref = target.ref
        if (target.viaNotice && !catalog.snapshot.acceptsNotice(ref)) throw MailFailure(MailIssue.Changed)
        val name = MailCacheRules.fileName(ref)
        MailLocal.readBody(name)?.let { bytes ->
            runCatching { QuetailJson.decodeFromString<MailLetter>(String(bytes, Charsets.UTF_8)) }.getOrNull()
                ?.takeIf { it.header.ref == ref }   // 哈希撞了或世代错位：宁可走网不可错给
                ?.also { if (target.viaNotice && !catalog.snapshot.acceptsNotice(ref)) throw MailFailure(MailIssue.Changed) }
                ?.let { return@io it }
        }
        val client = wire(ref.account)
        val letter = target.row?.let(client::read) ?: client.readInbox(ref)
        account(ref.account)
        if (letter.header.ref != ref || (target.viaNotice && !catalog.snapshot.acceptsNotice(ref)))
            throw MailFailure(MailIssue.Changed)
        val bytes = QuetailJson.encodeToString(MailLetter.serializer(), letter).toByteArray()
        if (MailCacheRules.cacheable(bytes.size)) MailLocal.writeBody(name, bytes)
        prefetchNeighbors(ref)
        letter
    }

    /** 打开一封后低优先级预取相邻几封（#54）：失败静默、不占阅读这条连接。 */
    private fun prefetchNeighbors(ref: MailRef) {
        val rows = catalog.snapshot.inbox[ref.account]?.rows ?: return
        val at = rows.indexOfFirst { it.ref == ref }
        if (at < 0) return
        val want = rows.filterIndexed { i, _ -> i in (at - MailCacheRules.PREFETCH_NEIGHBORS)..(at + MailCacheRules.PREFETCH_NEIGHBORS) && i != at }
        prefetch(ref.account, want)
    }

    /** 预取共用入口：跳过已有缓存的，逐封慢慢拉 —— 让行用户操作是第一原则（pc#214 同条）。 */
    private fun prefetch(accountId: String, rows: List<MailHeader>) {
        if (rows.isEmpty()) return
        if (!AppGraph.prefs.privacyConsented) return   // #58 同一条闸：同意前一格都不放
        AppGraph.scope.launch(Dispatchers.IO) {
            for (row in rows) {
                if (!isActive) return@launch
                runCatching {
                    val name = MailCacheRules.fileName(row.ref)
                    if (MailLocal.readBody(name) != null) return@runCatching
                    val letter = wire(accountId).read(row)
                    account(accountId)   // 拉完账号还在才算数
                    val bytes = QuetailJson.encodeToString(MailLetter.serializer(), letter).toByteArray()
                    if (MailCacheRules.cacheable(bytes.size)) MailLocal.writeBody(name, bytes)
                }
            }
        }
    }

    /** 索引只缓存摘要；不覆盖标志、位置或新一代目录中的同号邮件。 */
    suspend fun snippets(id: String, rows: List<MailHeader>): Map<MailRef, String> = slots.withPermit {
        io {
            val found = wire(id).snippets(rows)
            commit { data ->
                val page = data.snapshot.inbox[id] ?: return@commit data
                val items = page.rows.map { h -> found[h.ref]?.let { h.copy(snippet = it) } ?: h }
                data.copy(snapshot = data.snapshot.copy(inbox = data.snapshot.inbox + (id to page.copy(rows = items))))
            }
            found
        }
    }

    /** 单项设置已读或星标，操作成功再更新内存和加密缓存。 */
    suspend fun flag(ref: MailRef, star: Boolean, value: Boolean) = serial(ref.account) {
        wire(ref.account).flag(ref, star, value)
        commit { data -> data.copy(snapshot = data.snapshot.patch(ref) { if (star) it.copy(star = value) else it.copy(read = value) }) }
    }

    /** 移动与删除共用一条校验链，移入 INBOX 后另补拉信头。
     *  #54：移动即让正文缓存失效 —— 缓存宁可多丢不可错给（iOS#178 同一条）。 */
    suspend fun move(ref: MailRef, target: MailFolder?) = serial(ref.account) {
        wire(ref.account).move(ref, target)
        commit { data -> data.copy(snapshot = data.snapshot.patch(ref) { null }) }
        MailLocal.dropBody(MailCacheRules.fileName(ref))
        if (target?.role == "inbox") AppGraph.scope.launch { sync(ref.account) }
    }

    /** 下载仅写系统选择器返回的目标文件，不接受网页或原邮件提供的本机地址。 */
    suspend fun download(ref: MailRef, part: MailPart, uri: Uri) = io {
        if (uri.scheme != "content") throw MailFailure(MailIssue.Storage)
        val bytes = wire(ref.account).file(ref, part)
        account(ref.account)
        AppGraph.context.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) }
            ?: throw MailFailure(MailIssue.Storage)
    }

    /** 从用户选择的文档读一个附件，立即密封到临时草稿区。 */
    suspend fun attach(uri: Uri, remaining: Int): DraftFile = io {
        if (uri.scheme != "content") throw MailFailure(MailIssue.Storage)
        val resolver = AppGraph.context.contentResolver
        val column = OpenableColumns.DISPLAY_NAME
        val name = resolver.query(uri, arrayOf(column), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }.orEmpty()
        val stream = resolver.openInputStream(uri) ?: throw MailFailure(MailIssue.Missing)
        stash(name, MailRules.bytes(stream, remaining))
    }

    /** 用户明确要求转发附件时才读取。 */
    suspend fun forward(ref: MailRef, part: MailPart, remaining: Int) = io {
        val bytes = wire(ref.account).file(ref, part)
        if (bytes.size > remaining) throw MailFailure(MailIssue.TooLarge)
        stash(part.name, bytes)
    }

    /** 附件编号与用户输入、磁盘文件名无关。 */
    private fun stash(name: String, data: ByteArray): DraftFile {
        val file = DraftFile(UUID.randomUUID().toString(), MailRules.fileName(name), data.size)
        MailLocal.write(file.id, data)
        return file
    }

    /** 只移除不再被本机草稿引用的临时文件。 */
    suspend fun cleanup(files: List<DraftFile>) = io {
        val used = catalog.snapshot.drafts.flatMap { it.files }.map { it.id }.toSet()
        files.filterNot { it.id in used }.forEach { MailLocal.remove(it.id) }
    }

    /** 草稿只存在此设备的加密区，不进入长尾雀云端。 */
    suspend fun save(draft: MailDraft) = serial(draft.account) {
        val old = catalog.snapshot.drafts.find { it.id == draft.id }
        commit { it.save(draft) }
        old?.files?.filterNot { it in draft.files }?.forEach { MailLocal.remove(it.id) }
    }

    /** 用户确认后删除本机草稿，不影响远端同名目录。 */
    suspend fun discard(draft: MailDraft) = serial(draft.account) {
        commit { old ->
            if (draft !in old.snapshot.drafts) throw MailFailure(MailIssue.Changed)
            old.copy(snapshot = old.snapshot.copy(drafts = old.snapshot.drafts - draft))
        }
        draft.files.forEach { MailLocal.remove(it.id) }
    }

    /** 发送先保存草稿，再在 DATA 前原子写入 Message-ID。失败分清未投递与结果未知。 */
    suspend fun send(draft: MailDraft) = withContext(NonCancellable) {
        serial(draft.account) {
            val id = draft.account
            val client = wire(id)
            commit { it.save(draft) }
            var pendingId = ""
            val sent = try {
                client.send(draft, { MailLocal.read(it.id) }) { messageId ->
                    commit { it.save(draft.copy(pending = messageId)) }
                    pendingId = messageId
                }
            } catch (failure: MailFailure) {
                // 明确未投递才恢复可编辑状态。DATA 之后断线等一切不确定情形，保留持久化防重锁。
                if (failure.issue == MailIssue.Smtp && pendingId.isNotEmpty()) {
                    commit { it.rejected(draft, pendingId) }
                }
                throw failure
            }
            try {
                commit { it.finish(draft) }
            } catch (_: Exception) {
                throw MailFailure(MailIssue.Uncertain)
            }
            draft.files.forEach { runCatching { MailLocal.remove(it.id) } }
            if (providers.find { it.id == account(id).provider }?.sentCopy == "auto") {
                AppGraph.scope.launch {
                    try {
                        for (wait in listOf(3000L, 5000L, 1500L)) {
                            delay(wait)
                            if (serial(id) { wire(id).copyIfMissing(sent, wait == 1500L) }) break
                        }
                    } catch (_: MailFailure) {
                        if (catalog.snapshot.accounts.any { it.id == id }) failures.update { it + (id to MailIssue.Copy) }
                    }
                }
            }
        }
    }
}
