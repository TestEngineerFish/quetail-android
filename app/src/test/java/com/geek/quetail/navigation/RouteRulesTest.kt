package com.geek.quetail.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 路由判据用例：照抄 iOS Tools/swifttests/RouteRulesTests.swift 的要点。 */
class RouteRulesTest {
    @Test fun deepLinks() {
        assertEquals(Route.TaskList, DeepLinkRules.route("umbra://tasks"))
        assertEquals(Route.TaskDetail("abc_1-2"), DeepLinkRules.route("umbra://task/abc_1-2"))
        assertEquals(Route.TaskList, DeepLinkRules.route("umbra://task/bad%20id"))
        assertEquals(Route.RemDetail("r1"), DeepLinkRules.route("umbra://reminder/r1"))
        assertEquals(Route.MoneyAdd(null), DeepLinkRules.route("umbra://money/add"))
        assertEquals(Route.MoneyHome, DeepLinkRules.route("umbra://money"))
        assertEquals(Route.InspEdit(null), DeepLinkRules.route("umbra://inspiration/new"))
        assertNull(DeepLinkRules.route("umbra://nope"))
        assertNull(DeepLinkRules.route("https://tasks"))
        // 新旧 scheme 同一路由（旧 umbra:// 不许丢；新发的写 quetail://）
        assertEquals(Route.TaskList, DeepLinkRules.route("quetail://tasks"))
        assertEquals(Route.TaskDetail("abc_1-2"), DeepLinkRules.route("quetail://task/abc_1-2"))
        assertEquals(Route.RemDetail("r1"), DeepLinkRules.route("quetail://reminder/r1"))
        assertEquals(Route.MoneyAdd(null), DeepLinkRules.route("quetail://money/add"))
        assertEquals(Route.MoneyHome, DeepLinkRules.route("quetail://money"))
        assertEquals(Route.InspEdit(null), DeepLinkRules.route("quetail://inspiration/new"))
        assertEquals(Route.TaskList, DeepLinkRules.route("quetail://task/bad%20id"))
        assertNull(DeepLinkRules.route("quetail://nope"))
        assertEquals("scheme 大小写不敏感", Route.TaskList, DeepLinkRules.route("QUETAIL://tasks"))
    }

    @Test fun mailNotificationDuringStandaloneStartup() {
        assertEquals(Route.Mail, DeepLinkRules.route("quetail://mail"))
        assertEquals(Route.Mail, DeepLinkRules.route("quetail://mail/unknown"))
        assertNull(DeepLinkRules.route("https://mail/unknown"))
        assertFalse(Route.Mail.needsLogin)
        assertEquals(Tab.Tool, Route.Mail.tab)
        val router = Router()
        router.enterStandalone()
        assertEquals(Route.RemList, router.top)
        router.jump(Route.Mail)
        router.enterStandalone()
        assertEquals(Route.Mail, router.top)
        router.resetForSignedOut()
        assertEquals(Route.RemList, router.top)
        assertTrue(router.stack(Tab.Tool).isEmpty())
    }

    @Test fun mailNotificationWaitsForDiscardChoice() {
        val router = Router()
        val editor = Route.MoneyAdd(null)
        router.jump(editor)
        var opened = 0
        val onArrival = {
            assertEquals(Route.Mail, router.top)
            opened += 1
        }
        router.jump(Route.Mail, onArrival)
        val cancelled = requireNotNull(router.alert)
        router.alert = null
        cancelled.onCancel?.invoke()
        assertEquals(editor, router.top)
        assertEquals(0, opened)
        router.jump(Route.Mail, onArrival)
        val accepted = requireNotNull(router.alert)
        router.alert = null
        assertEquals(0, opened)
        accepted.onConfirm()
        assertEquals(1, opened)
        router.jump(Route.Mail, onArrival)
        assertEquals(2, opened)
        assertEquals(listOf(Route.Mail), router.stack().toList())
    }

    @Test fun loginAndTabs() {
        assertTrue(Route.ChatContacts.needsLogin)
        assertFalse(Route.RemList.needsLogin)
        assertFalse(Route.VaultHome.needsLogin)
        assertFalse(Route.MoneyHome.needsLogin)
        assertEquals(Tab.Tool, Route.VaultHome.tab)
        assertEquals(Tab.Me, Route.VaultTrash.tab)
        assertTrue(Route.VaultTrash.isVaultSubtree)
    }

    @Test fun jump() {
        assertEquals(JumpPlan.Reveal, JumpRules.plan(Route.RemList, emptyList()))
        assertEquals(JumpPlan.Replace, JumpRules.plan(Route.RemDetail("a"), listOf(Route.RemDetail("b"))))
        assertEquals(JumpPlan.AskFirst, JumpRules.plan(Route.RemDetail("a"), listOf(Route.RemEdit(null))))
        assertEquals(JumpPlan.Reveal, JumpRules.plan(Route.RemDetail("a"), listOf(Route.RemDetail("a"))))
    }
}
