package com.geek.quetail.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 网络层纯判据用例。输入输出照抄 iOS Tools/swifttests 里对应的用例；改判据先改这里。 */
class NetRulesTest {
    /** 新装及清空配置都使用正式站。显式自建地址不改写。 */
    @Test fun officialAddress() {
        val current = "https://api.quetail.com"
        assertEquals(current, OfficialServer.current)
        assertEquals(current, OfficialServer.effective(null))
        assertEquals(current, OfficialServer.effective(" "))
        assertEquals(current, OfficialServer.effective(" HTTPS://API.QUETAIL.COM:443/// "))
        for (address in listOf("$current.example", "$current/proxy", "$current:8443", "$current@example.org",
                "$current?from=app", "http://localhost:8787", "https://self.example/path/")) {
            assertEquals(address, OfficialServer.effective(address))
        }
        assertFalse(QuetailUrl.followsRedirect(current, "https://previous.example.invalid"))
    }

    /** 账号、主题和账本不再合并新旧站点的身份。 */
    @Test fun officialAccount() {
        val old = "https://previous.example.invalid"
        val current = "https://api.quetail.com"
        val rules = AccountSwitchRules
        assertEquals(AccountSwitchPlan.Ask, rules.plan("7", old, "7", current, 1))
        assertEquals(AccountSwitchPlan.Same, rules.plan("7", "$current/", "7", current, 1))
        assertFalse(rules.sameSource("7", old, "7", current))
        assertFalse(rules.sameSource("7", "", "7", current))
        assertFalse(rules.sameSource("7", current, "8", current))
        assertFalse(rules.identity("7", old) == rules.identity("7", current))
    }

    @Test fun encodeURIComponent() {
        assertEquals("a%2Bb%3D%2F%3F%23", QuetailUrl.value("a+b=/?#"))
        assertEquals("-_.!~*'()", QuetailUrl.value("-_.!~*'()"))
        assertEquals("%E4%B8%AD", QuetailUrl.value("中"))
    }

    @Test fun redirectOnlySameHost() {
        assertTrue(QuetailUrl.followsRedirect("http://a.com/x", "https://a.com/x"))
        assertFalse(QuetailUrl.followsRedirect("https://a.com/x", "http://a.com/x"))
        assertFalse(QuetailUrl.followsRedirect("https://a.com/x", "https://b.com/x"))
        assertFalse(QuetailUrl.followsRedirect("http://a.com:8080/x", "https://a.com/x"))
    }

    /** 按字节读的出口据此决定带不带令牌：只给自己的服务端带。 */
    @Test fun isServerOnlyOwnOrigin() {
        val srv = "https://api.quetail.example"
        assertTrue(QuetailUrl.isServer(srv, "https://api.quetail.example/files/abc"))
        assertTrue(QuetailUrl.isServer("$srv/", "https://api.quetail.example/files/abc"))
        assertTrue(QuetailUrl.isServer(srv, "https://api.quetail.example:443/files/abc"))
        assertTrue("http→https 升级算同一家", QuetailUrl.isServer("http://api.quetail.example", "https://api.quetail.example/x"))
        assertTrue("带路径前缀的服务端", QuetailUrl.isServer("https://h.example/quetail", "https://h.example/quetail/files/1"))
        assertFalse("主机名只是前缀相同", QuetailUrl.isServer(srv, "https://api.quetail.example.evil.com/files/abc"))
        assertFalse("别家 CDN", QuetailUrl.isServer(srv, "https://cdn.example.com/theme.quetailplugin"))
        assertFalse("OSS 签名地址", QuetailUrl.isServer(srv, "https://bucket.oss-cn-hangzhou.aliyuncs.com/a?Signature=x"))
        assertFalse("降级到 http 不算", QuetailUrl.isServer(srv, "http://api.quetail.example/files/abc"))
        assertFalse("换端口不算", QuetailUrl.isServer(srv, "https://api.quetail.example:8443/files/abc"))
        assertFalse("没配服务端", QuetailUrl.isServer("", "https://api.quetail.example/files/abc"))
    }

    @Test fun sameSite() {
        assertTrue(QuetailUrl.sameSite("example.com", "login.example.com"))
        assertFalse(QuetailUrl.sameSite("example.com", "ple.com"))
        assertEquals("example.com", QuetailUrl.host("https://www.Example.com./a"))
    }

    @Test fun socketUrl() {
        // 令牌不进网址：没有 token= / session=，有 auth=frame。
        assertEquals("wss://h.x/ws/chat?src=android&auth=frame", QuetailUrl.chatSocket("https://h.x/"))
        assertEquals("ws://h.x/ws/chat?src=android&auth=frame", QuetailUrl.chatSocket("http://h.x"))
    }

    /** 业务错误只认新头，显式会话失效仍沿用当前服务契约。 */
    @Test fun errorHeader() {
        fun headers(vararg kv: Pair<String, String>): (String) -> String? =
            { name -> kv.lastOrNull { it.first.equals(name, true) }?.second }
        assertEquals("X-Quetail-Error", SessionRevokeRules.ERROR_HEADER)
        assertEquals("X-Quetail-Session", SessionRevokeRules.SESSION_HEADER)
        assertEquals("X-Quetail-Initiator", InitiatorRules.HEADER)
        assertEquals("X-Quetail-Client", QuetailUrl.CLIENT_HEADER)
        assertNull(SessionRevokeRules.errorCode(headers("X-Other-Error" to "session_invalid")))
        assertEquals("quota_exhausted", SessionRevokeRules.errorCode(headers("X-Quetail-Error" to "quota_exhausted")))
        assertEquals("new_code", SessionRevokeRules.errorCode(headers("X-Other-Error" to "old_code", "X-Quetail-Error" to "new_code")))
        assertNull(SessionRevokeRules.errorCode(headers("X-Quetail-Error" to "", "X-Other-Error" to "old_code")))
        assertNull(SessionRevokeRules.errorCode(headers()))
        assertTrue(SessionRevokeRules.http(401, SessionRevokeRules.errorCode(headers("X-Quetail-Error" to "session_invalid")), null))
    }

    /** 授权请求和接收回调都只有一个 scheme。 */
    @Test fun oidcCallback() {
        val tail = "?code=abc&state=st"
        assertNull(OidcRules.codeFrom("otherapp://auth/callback$tail", "st"))
        assertEquals("abc", OidcRules.codeFrom("quetail://auth/callback$tail", "st"))
        assertEquals("scheme 大小写不敏感", "abc", OidcRules.codeFrom("QUETAIL://auth/callback$tail", "st"))
        assertNull(OidcRules.codeFrom("https://auth/callback$tail", "st"))
        assertNull("state 对不上不收", OidcRules.codeFrom("quetail://auth/callback$tail", "other"))
        assertNull("path 不对不收", OidcRules.codeFrom("quetail://auth/other$tail", "st"))
        assertNull(OidcRules.codeFrom("quetail://user@auth/callback$tail", "st"))
        assertNull(OidcRules.codeFrom("quetail://auth:443/callback$tail", "st"))
        assertEquals("quetail://auth/callback", OidcRules.REDIRECT)
        assertEquals("abc", OidcRules.codeFrom(OidcRules.REDIRECT + tail, "st"))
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
        assertFalse(SessionRequestGate.blocks(true, "/quetail/auth/me", "/quetail/"))
        assertTrue(SessionRequestGate.blocks(true, "/other/auth/me", "/quetail"))
        assertFalse(SessionRequestGate.blocks(false, "/tasks", ""))
    }

    /** #58：隐私同意是统一出口最底层的硬闸，连匿名探活和登录接口也不能先出去。 */
    @Test fun requestGatePrivacyConsent() {
        assertTrue(SessionRequestGate.blocks(false, "/health", "", privacyConsented = false))
        assertTrue(SessionRequestGate.blocks(false, "/auth/login", "", privacyConsented = false))
        assertTrue(SessionRequestGate.blocks(false, "/tasks", "", privacyConsented = false))
        assertFalse(SessionRequestGate.blocks(false, "/health", "", privacyConsented = true))
        assertFalse(SessionRequestGate.blocks(false, "/auth/login", "", privacyConsented = true))
        assertFalse(SessionRequestGate.blocks(false, "/tasks", "", privacyConsented = true))
    }

    /** 长连接同一道硬闸：未同意、没令牌、会话被吊销都不许打开 socket。 */
    @Test fun socketConnectGate() {
        assertFalse(ChatSocketRules.mayConnect(privacyConsented = false, hasToken = true, revoked = false))
        assertFalse(ChatSocketRules.mayConnect(privacyConsented = true, hasToken = false, revoked = false))
        assertFalse(ChatSocketRules.mayConnect(privacyConsented = true, hasToken = true, revoked = true))
        assertTrue(ChatSocketRules.mayConnect(privacyConsented = true, hasToken = true, revoked = false))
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
     * 会话被吊销 / 全部下线 / 注销之后，半路上的东西作废（refs TestEngineerFish/quetail-server#134）：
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
