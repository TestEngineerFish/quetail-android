package com.geek.quetail.feature.mail

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.geek.quetail.app.AppGraph
import com.geek.quetail.net.QuetailJson
import kotlinx.serialization.Serializable
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 每次点开独立读信，通知复用当前信头；缓存外的旧信由 IMAP 在同一连接补读。 */
internal class MailOpen(val ref: MailRef, val row: MailHeader?, val viaNotice: Boolean)

/** 只向界面提供本机账号及必要信头，不要把授权码、完整正文或附件字节塞进 UI 数据。 */
@Serializable
internal data class MailSnapshot(
    val accounts: List<MailAccount> = emptyList(),
    val inbox: Map<String, MailPage> = emptyMap(),
    val drafts: List<MailDraft> = emptyList(),
) {
    /** 汇总只数账号的 INBOX，不能把 Gmail 的「所有邮件」重复计入。 */
    val unread get() = inbox.values.sumOf { it.unread }

    /** 首页只缓存最近一页，已见过的 UID 可以按原编号找回。iOS: MailIndex.acceptsNotice。 */
    fun acceptsNotice(ref: MailRef): Boolean {
        val page = inbox[ref.account] ?: return false
        return accounts.any { it.id == ref.account } && ref.folder == "INBOX" &&
            ref.validity == page.validity && ref.validity in 1..0xffffffffL &&
            ref.uid in 1..minOf(page.high, 0xffffffffL)
    }

    /** 两个邮箱可能有相同 UID，只能用完整标识取当前已读和星标状态。 */
    fun notice(ref: MailRef): MailOpen? {
        if (!acceptsNotice(ref)) return null
        return MailOpen(ref, inbox[ref.account]?.rows?.find { it.ref == ref }, viaNotice = true)
    }

    /** 修改单封信头时必须精确匹配账号、目录、世代和 UID。 */
    fun patch(ref: MailRef, change: (MailHeader) -> MailHeader?): MailSnapshot {
        val page = inbox[ref.account] ?: return this
        val old = page.rows.find { it.ref == ref } ?: return this
        val next = change(old)
        val count = page.unread + (if (next?.read == false) 1 else 0) - (if (old.read) 0 else 1)
        val updated = page.copy(rows = page.rows.mapNotNull { if (it.ref == ref) next else it }, unread = count.coerceAtLeast(0))
        return copy(inbox = inbox + (ref.account to updated))
    }
}

/** 账号、设备授权码与草稿同一次原子提交，避免断电留下不匹配的凭据或待发状态。 */
@Serializable
internal data class MailCatalog(
    val snapshot: MailSnapshot = MailSnapshot(),
    val secrets: Map<String, String> = emptyMap(),
    val sent: List<String> = emptyList(),
) {
    /** 防止调试时意外输出授权或信件内容。 */
    override fun toString() = "MailCatalog"

    /** 只有全新草稿或同一账号的正常草稿可以保存。回执未知的草稿不能被另一个旧编辑页覆盖。 */
    fun save(draft: MailDraft): MailCatalog {
        val old = snapshot.drafts.find { it.id == draft.id }
        if (draft.id in sent || old != null && (old.account != draft.account || old.pending.isNotEmpty()))
            throw MailFailure(MailIssue.Uncertain)
        if (snapshot.accounts.none { it.id == draft.account }) throw MailFailure(MailIssue.Changed)
        return copy(snapshot = snapshot.copy(drafts = listOf(draft) + snapshot.drafts.filterNot { it.id == draft.id }))
    }

    /** 服务器明确拒收时，只能解除本次发送写入的锁。旧连接的迟到响应不得解锁另一个账号或新一轮投递。 */
    fun rejected(draft: MailDraft, messageId: String): MailCatalog {
        if (messageId.isBlank()) return this
        val locked = snapshot.drafts.find {
            it.account == draft.account && it.id == draft.id && it.pending == messageId
        } ?: return this
        return copy(snapshot = snapshot.copy(drafts = snapshot.drafts.map {
            if (it == locked) it.copy(pending = "") else it
        }))
    }

    /** 明确投递成功后留有限去重记录，快速双击或迟到回调不能发第二次。 */
    fun finish(draft: MailDraft): MailCatalog = copy(
        snapshot = snapshot.copy(drafts = snapshot.drafts.filterNot { it.id == draft.id }),
        sent = (listOf(draft.id) + sent).take(128),
    )
}

/** AES-GCM 把逻辑文件名作为关联数据，防止调换草稿附件与主索引。 */
internal class MailCipher(private val key: SecretKey) {
    /** 依赖密钥库为每次写入生成新的随机 IV。 */
    fun encrypt(name: String, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key)
        c.updateAAD(name.toByteArray())
        return c.iv + c.doFinal(plain)
    }

    /** 无法解密时向上报告，禁止以空存储覆盖损坏文件。 */
    fun decrypt(name: String, sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        c.updateAAD(name.toByteArray())
        return c.doFinal(sealed, 12, sealed.size - 12)
    }
}

/** 使用不可备份目录和专用 Keystore 密钥，邮箱不依赖长尾雀登录或保险箱常驻解锁。 */
internal object MailLocal {
    /** 只存密文，不向相册和通用文件池写附件。 */
    private val directory get() = File(AppGraph.context.noBackupFilesDir, "mail")
    /** 专用别名与登录会话的密钥分开。 */
    private const val ALIAS = "mail.device.v1"
    /** 只在设备上确实有数据或发生首次保存时才创建密钥。 */
    private val cipher by lazy {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = (ks.getKey(ALIAS, null) as? SecretKey) ?: run {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generator.generateKey()
        }
        MailCipher(key)
    }

    /** 只在轮询和点击时通过设备密钥封装、核验通知，磁盘索引的格式不变。 */
    fun sealNotice(uri: String, ref: MailRef) = MailTap.seal(uri, ref, cipher)

    /** 未知链接没有加密定位信息，避免仅为打开列表初始化密钥。 */
    fun openNotice(tap: MailTap): MailRef? = if (tap.payload == null) null else tap.open(cipher)

    /** 只接受内部生成的随机标识，拒绝把任何文件名或用户输入拼到磁盘路径中。
     *  `body…` 是 quetail-android#54 的正文缓存（ref 哈希命名，非随机 —— 但同样完全由本模块生成）。 */
    private fun file(id: String): AtomicFile {
        require(id == "catalog" || id.matches(Regex("[a-f0-9-]{36}")) || id.matches(Regex("body[0-9a-f]{32}")))
        return AtomicFile(File(directory, id))
    }

    /** 载入失败必须保留现有文件及凭据。启动时只清理未被保存草稿引用的临时附件。
     *  正文缓存（`body…`）不匹配草稿附件的 UUID 形、不归这条清理管 —— 它有自己的 LRU（#54）。 */
    fun load(): MailCatalog {
        val target = file("catalog")
        val model = if (target.baseFile.exists() || File(directory, "catalog.bak").exists())
            QuetailJson.decodeFromString<MailCatalog>(String(read("catalog"), Charsets.UTF_8))
        else MailCatalog()
        val referenced = model.snapshot.drafts.flatMap { draft -> draft.files.map { it.id } }.toSet()
        directory.listFiles()?.filter { it.name.matches(Regex("[a-f0-9-]{36}")) && it.name !in referenced }
            ?.forEach { it.delete() }
        sweepBodies()   // 启动顺手裁一轮：上一 session 写超了的不带到这次
        return model
    }

    /** 密封整个索引，信头缓存和本机草稿不会出现明文临时副本。 */
    fun save(catalog: MailCatalog) = write("catalog", QuetailJson.encodeToString(catalog).toByteArray())

    /** 原子提交，磁盘写入失败不替换原件。 */
    fun write(id: String, data: ByteArray) {
        val target = file(id)
        val bytes = cipher.encrypt(id, data)
        val out = target.startWrite()
        try {
            out.write(bytes)
            out.fd.sync()
            target.finishWrite(out)
        } catch (e: Exception) {
            target.failWrite(out)
            throw e
        }
    }

    /** 只在用户打开草稿附件或发信时解密需要的字节。 */
    fun read(id: String) = cipher.decrypt(id, file(id).readFully())

    // ── quetail-android#54：正文缓存（iOS: MailPersistence 正文缓存同形）──
    // 三不：不缓存附件字节、缓存缺失/损坏不算错误（回 null 让调用方走网）、不动草稿语义。
    // 文件按最后访问做 LRU：读命中就摸一下 mtime，写新/启动时裁到总量上限。

    /** 写一封正文缓存。单封超上限的不写（MailCacheRules.cacheable 已在调用方判过，这里再兜一道）。 */
    fun writeBody(name: String, data: ByteArray) {
        if (!MailCacheRules.cacheable(data.size)) return
        runCatching { write(name, data) }
        sweepBodies()
    }

    /** 读正文缓存：不存在、损坏、解不开都回 null —— 缓存是提速不是事实源，丢了就走网。 */
    fun readBody(name: String): ByteArray? {
        val f = file(name)
        if (!f.baseFile.exists()) return null
        val bytes = runCatching { read(name) }.getOrNull() ?: run {
            // 密文损坏留着只会每次白解密一遍 —— 缓存的处置权在缓存自己手里，删。
            runCatching { remove(name) }
            return null
        }
        // LRU 时钟：命中即摸到最新。摸失败无所谓，反正下次裁剪最多早删一点。
        runCatching { f.baseFile.setLastModified(System.currentTimeMillis()) }
        return bytes
    }

    /** 移动/删除让缓存失效（#54 与 iOS#178 同一条：缓存宁可多丢不可错给）。 */
    fun dropBody(name: String) = runCatching { remove(name) }

    /** LRU 裁剪：按 mtime 升序删最老，留到总量 ≤ 上限。 */
    fun sweepBodies() {
        val files = directory.listFiles()?.filter { it.name.matches(Regex("body[0-9a-f]{32}")) } ?: return
        val ordered = files.sortedBy { it.lastModified() }.map { it.name to it.length() }
        val victims = MailCacheRules.lruVictims(ordered)
        files.filter { it.name in victims }.forEach { runCatching { it.delete() } }
    }

    /** 清理已经不再引用的附件，禁止通过本方法删除索引。 */
    fun remove(id: String) {
        if (id != "catalog") file(id).delete()
    }
}
