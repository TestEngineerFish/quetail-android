package com.geek.quetail.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 网络层纯判据用例。输入输出照抄 iOS Tools/swifttests 里对应的用例；改判据先改这里。 */
class NetRulesTest {
    /** 对齐 iOS URLRulesTests，避免误迁移自建服务和跨域放行凭证。 */
    @Test fun officialAddress() {
        val old = "https://umbra.tingyusha.xyz"
        val current = "https://api.quetail.com"
        assertEquals(current, OfficialServer.current)
        for (address in listOf(old, " HTTPS://UMBRA.TINGYUSHA.XYZ:443/// ", "$current/")) {
            assertEquals(current, OfficialServer.migrated(address))
        }
        for (address in listOf("$old.example", "$old/proxy", "$old:8443", "$old@example.org",
                "$old?from=app", "http://localhost:8787", "https://self.example/path/")) {
            assertEquals(address, OfficialServer.migrated(address))
        }
        assertFalse(UmbraUrl.followsRedirect(current, old))
        // #40：debug 包无显式地址也回正式站（原来写死回环预览地址，调试包会静默连本机）。
        assertEquals(current, OfficialServer.effective(null, debug = true))
        assertEquals(current, OfficialServer.effective(null, debug = false))
        assertEquals(current, OfficialServer.effective(old, debug = true))
    }

    /** 对齐 iOS AccountSwitchRulesTests，主题授权同样绑定服务和账号。 */
    @Test fun officialAccount() {
        val old = "https://umbra.tingyusha.xyz"
        val current = "https://api.quetail.com"
        val rules = AccountSwitchRules
        assertEquals(AccountSwitchPlan.Same, rules.plan("7", old, "7", current, 1))
        assertEquals(AccountSwitchPlan.Ask, rules.plan("7", old, "8", current, 1))
        assertTrue(rules.sameSource("7", old, "7", current))
        assertFalse(rules.sameSource("7", old, "8", current))
        assertEquals(rules.identity("7", old), rules.identity("7", current))
        assertEquals(rules.identity("7", current), rules.migratedIdentity("$old\u00007"))
        assertEquals("https://example.org\u00007", rules.migratedIdentity("https://example.org\u00007"))
        assertEquals("malformed", rules.migratedIdentity("malformed"))
    }

    @Test fun encodeURIComponent() {
        assertEquals("a%2Bb%3D%2F%3F%23", UmbraUrl.value("a+b=/?#"))
        assertEquals("-_.!~*'()", UmbraUrl.value("-_.!~*'()"))
        assertEquals("%E4%B8%AD", UmbraUrl.value("中"))
    }

    @Test fun redirectOnlySameHost() {
        assertTrue(UmbraUrl.followsRedirect("http://a.com/x", "https://a.com/x"))
        assertFalse(UmbraUrl.followsRedirect("https://a.com/x", "http://a.com/x"))
        assertFalse(UmbraUrl.followsRedirect("https://a.com/x", "https://b.com/x"))
        assertFalse(UmbraUrl.followsRedirect("http://a.com:8080/x", "https://a.com/x"))
    }

    /** 按字节读的出口据此决定带不带令牌：只给自己的服务端带。 */
    @Test fun isServerOnlyOwnOrigin() {
        val srv = "https://api.umbra.example"
        assertTrue(UmbraUrl.isServer(srv, "https://api.umbra.example/files/abc"))
        assertTrue(UmbraUrl.isServer("$srv/", "https://api.umbra.example/files/abc"))
        assertTrue(UmbraUrl.isServer(srv, "https://api.umbra.example:443/files/abc"))
        assertTrue("http→https 升级算同一家", UmbraUrl.isServer("http://api.umbra.example", "https://api.umbra.example/x"))
        assertTrue("带路径前缀的服务端", UmbraUrl.isServer("https://h.example/umbra", "https://h.example/umbra/files/1"))
        assertFalse("主机名只是前缀相同", UmbraUrl.isServer(srv, "https://api.umbra.example.evil.com/files/abc"))
        assertFalse("别家 CDN", UmbraUrl.isServer(srv, "https://cdn.example.com/theme.umbraplugin"))
        assertFalse("OSS 签名地址", UmbraUrl.isServer(srv, "https://bucket.oss-cn-hangzhou.aliyuncs.com/a?Signature=x"))
        assertFalse("降级到 http 不算", UmbraUrl.isServer(srv, "http://api.umbra.example/files/abc"))
        assertFalse("换端口不算", UmbraUrl.isServer(srv, "https://api.umbra.example:8443/files/abc"))
        assertFalse("没配服务端", UmbraUrl.isServer("", "https://api.umbra.example/files/abc"))
    }

    @Test fun sameSite() {
        assertTrue(UmbraUrl.sameSite("example.com", "login.example.com"))
        assertFalse(UmbraUrl.sameSite("example.com", "ple.com"))
        assertEquals("example.com", UmbraUrl.host("https://www.Example.com./a"))
    }

    @Test fun socketUrl() {
        // 令牌不进网址：没有 token= / session=，有 auth=frame。
        assertEquals("wss://h.x/ws/chat?src=android&auth=frame", UmbraUrl.chatSocket("https://h.x/"))
        assertEquals("ws://h.x/ws/chat?src=android&auth=frame", UmbraUrl.chatSocket("http://h.x"))
    }

    /**
     * 错误头双认（切标识过渡期）：先 X-Quetail-Error，没有或为空回退 X-Umbra-Error；两个都在用新头的值。
     * 旧常量不删、会话头不动（X-Umbra-Session 不换）。
     */
    @Test fun errorHeaderDual() {
        fun headers(vararg kv: Pair<String, String>): (String) -> String? =
            { name -> kv.lastOrNull { it.first.equals(name, true) }?.second }
        assertEquals("X-Umbra-Error", SessionRevokeRules.ERROR_HEADER)
        assertEquals("X-Quetail-Error", SessionRevokeRules.ERROR_HEADER_NEW)
        assertEquals("X-Umbra-Session", SessionRevokeRules.SESSION_HEADER)
        assertEquals("session_invalid", SessionRevokeRules.errorCode(headers("X-Umbra-Error" to "session_invalid")))
        assertEquals("quota_exhausted", SessionRevokeRules.errorCode(headers("X-Quetail-Error" to "quota_exhausted")))
        assertEquals("两个都在用新头", "new_code",
            SessionRevokeRules.errorCode(headers("X-Umbra-Error" to "old_code", "X-Quetail-Error" to "new_code")))
        assertEquals("新头为空回退旧头", "old_code",
            SessionRevokeRules.errorCode(headers("X-Quetail-Error" to "", "X-Umbra-Error" to "old_code")))
        assertNull(SessionRevokeRules.errorCode(headers()))
        // 只回旧头 / 只回新头，会话失效那档都照分
        assertTrue(SessionRevokeRules.http(401, SessionRevokeRules.errorCode(headers("X-Umbra-Error" to "session_invalid")), null))
        assertTrue(SessionRevokeRules.http(401, SessionRevokeRules.errorCode(headers("X-Quetail-Error" to "session_invalid")), null))
    }

    /** OIDC 回调：新旧 scheme 都过校验；对外发的 redirect_uri 仍是 umbra（Passport 白名单还没有新 scheme）。 */
    @Test fun oidcCallbackDualScheme() {
        val tail = "?code=abc&state=st"
        assertEquals("abc", OidcRules.codeFrom("umbra://auth/callback$tail", "st"))
        assertEquals("abc", OidcRules.codeFrom("quetail://auth/callback$tail", "st"))
        assertEquals("scheme 大小写不敏感", "abc", OidcRules.codeFrom("QUETAIL://auth/callback$tail", "st"))
        assertNull(OidcRules.codeFrom("https://auth/callback$tail", "st"))
        assertNull("state 对不上不收", OidcRules.codeFrom("quetail://auth/callback$tail", "other"))
        assertNull("path 不对不收", OidcRules.codeFrom("quetail://auth/other$tail", "st"))
        assertEquals("umbra://auth/callback", OidcRules.REDIRECT)
    }

    @Test fun revoke() {
        assertTrue(SessionRevokeRules.http(401, "session_invalid", null))
        assertFalse(SessionRevokeRules.http(401, "bad_token", null))
        assertTrue(SessionRevokeRules.http(200, null, " Invalid "))
        assertFalse(SessionRevokeRules.stillCurrent("", ""))
        val latch = SessionRevokeLatch()
        assertFalse(latch.accept("old", "new"))
        assertTrue(latch.accept("t", "t"))
        assertFalse(latch.accept("t", "t"))
    }

    @Test fun renewCooldown() {
        val s = SessionRenewState()
        assertEquals(SessionRenewState.Decision.Revoke, s.decide(0, canRenew = false))
        assertEquals(SessionRenewState.Decision.Renew, s.decide(0, true))
        s.record(RenewOutcome.Renewed, 1000)
        assertEquals(SessionRenewState.Decision.Revoke, s.decide(20_000, true))
        assertEquals(SessionRenewState.Decision.Renew, s.decide(40_000, true))
        s.record(RenewOutcome.Unreachable, 50_000)
        assertEquals(SessionRenewState.Decision.Ignore, s.decide(60_000, true))
    }

    @Test fun requestGate() {
        assertFalse(SessionRequestGate.blocks(true, "/auth/login", ""))
        assertFalse(SessionRequestGate.blocks(true, "/health", ""))
        assertTrue(SessionRequestGate.blocks(true, "/tasks", ""))
        assertTrue(SessionRequestGate.blocks(true, "/auth/../tasks", ""))
        assertFalse(SessionRequestGate.blocks(true, "/umbra/auth/me", "/umbra/"))
        assertTrue(SessionRequestGate.blocks(true, "/other/auth/me", "/umbra"))
        assertFalse(SessionRequestGate.blocks(false, "/tasks", ""))
    }

    @Test fun guardSteps() {
        assertEquals(GuardStep.Unlock, SessionGuardRules.step(locked = false, settled = false, target = SessionLock.Open))
        assertEquals(GuardStep.None, SessionGuardRules.step(locked = false, settled = true, target = SessionLock.Open))
        assertEquals(GuardStep.Lock, SessionGuardRules.step(locked = false, settled = true, target = SessionLock.Locked))
        assertEquals(GuardStep.None, SessionGuardRules.step(locked = true, settled = true, target = SessionLock.Locked))
        assertTrue(SessionGuardRules.showsAuthScreen(Gate.SessionInvalid, standalone = true))
        assertFalse(SessionGuardRules.showsAuthScreen(Gate.Login, standalone = true))
    }

    @Test fun socketVerdict() {
        assertEquals(ChatSocketRules.Verdict.SessionInvalid, ChatSocketRules.verdict(4001, "session_invalid"))
        assertEquals(ChatSocketRules.Verdict.GateRejected, ChatSocketRules.verdict(4001, ""))
        assertEquals(ChatSocketRules.Verdict.OfflineRetry, ChatSocketRules.verdict(1006, null))
        // 第一帧没到：退避重连，不登出、不停
        assertEquals(ChatSocketRules.Verdict.OfflineRetry, ChatSocketRules.verdict(4001, "auth_required"))
        assertEquals(listOf(1L, 2, 4, 8, 16, 30, 30), (0..6).map { ChatSocketRules.backoffSeconds(it) })
    }

    @Test fun ledgerPaths() {
        assertTrue(Ledger.matches("/money/entries"))
        assertTrue(Ledger.matches("/money"))
        assertTrue(Ledger.matches("/assist/money-shot"))
        assertFalse(Ledger.matches("/moneyx"))
    }

    @Test fun accountSwitch() {
        assertEquals(AccountSwitchPlan.Adopt, AccountSwitchRules.plan(null, null, "1", "s", 3))
        assertEquals(AccountSwitchPlan.Same, AccountSwitchRules.plan("1", null, "1", "s", 3))
        assertEquals(AccountSwitchPlan.Ask, AccountSwitchRules.plan("1", "s", "2", "s", 3))
        assertEquals(AccountSwitchPlan.Replace, AccountSwitchRules.plan("1", "s", "1", "t", 0))
        assertNull(ReasonKind.of(""))
        assertEquals(ReasonKind.Unknown, ReasonKind.of("weird"))
    }

    /**
     * 会话被吊销 / 全部下线 / 注销之后，半路上的东西作废（refs TestEngineerFish/umbra#134）：
     * 开始时记下的会话代数对不上（哪怕随后又登了另一个号）、或守卫关着，就不展示、不写。
     */
    @Test fun staleSessionDropped() {
        assertTrue("同一代、守卫开着 → 照常", SessionGuardRules.stillCurrent(captured = 3, current = 3, locked = false))
        assertFalse("#134 半路被踢、守卫关着 → 不发", SessionGuardRules.stillCurrent(captured = 3, current = 4, locked = true))
        assertFalse("#134 被踢后马上登了另一个号（守卫又开了）→ 上一代的回包照样作废", SessionGuardRules.stillCurrent(captured = 3, current = 4, locked = false))
        assertFalse("代数没变但守卫关着（冷启动未登录）→ 不发", SessionGuardRules.stillCurrent(captured = 0, current = 0, locked = true))
    }

    /**
     * 接线：判据对了但没被调到等于没修。守卫「关」要加代数；任务通知两处 notify 之前要核；拉任务列表回包要核。
     * 直接读源码（同 DesignSystemCopyTest 的做法）。
     */
    @Test fun staleSessionWiring() {
        fun src(rel: String) = listOf(java.io.File("src/main/java/com/geek/quetail/$rel"), java.io.File("app/src/main/java/com/geek/quetail/$rel"))
            .first { it.exists() }.readText()
        val guard = src("app/SessionGuard.kt")
        assertTrue("守卫「关」没加会话代数", guard.substringAfter("GuardStep.Lock ->").substringBefore("GuardStep.Unlock").contains("generation++"))
        val notifier = src("feature/widget/TaskProgressNotifier.kt")
        for (tag in listOf("TAG_LIVE", "TAG_DONE")) {
            val before = notifier.substringBefore("nm(ctx).notify($tag").takeLast(200)
            assertTrue("$tag 那条通知发之前没核会话代数", "mayPost(" in before)
        }
        val tasks = src("feature/task/TasksStore.kt").substringAfter("suspend fun loadTasks()").substringBefore("_items.value = fetched")
        assertTrue("拉任务列表的回包没核会话代数", "SessionGuardRules.stillCurrent(" in tasks)
    }

    @Test fun authFrameIsJsonWithToken() {
        val o = kotlinx.serialization.json.Json.parseToJsonElement(ChatSocketRules.authFrame("a+b/=\"x")) as kotlinx.serialization.json.JsonObject
        assertEquals(setOf("type", "token"), o.keys)
        assertEquals("auth", (o["type"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("a+b/=\"x", (o["token"] as kotlinx.serialization.json.JsonPrimitive).content)
    }
}
