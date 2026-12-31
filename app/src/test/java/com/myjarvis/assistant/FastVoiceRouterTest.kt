package com.myjarvis.assistant

import android.graphics.Rect
import com.myjarvis.assistant.accessibility.AppCandidate
import com.myjarvis.assistant.accessibility.AppMatchResult
import com.myjarvis.assistant.accessibility.ConfirmationGate
import com.myjarvis.assistant.accessibility.FastRouteResult
import com.myjarvis.assistant.accessibility.FastVoiceCommand
import com.myjarvis.assistant.accessibility.FastVoiceRouter
import com.myjarvis.assistant.accessibility.ScreenNode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastVoiceRouterTest {

    private fun sampleNode(
        id: Int,
        text: String,
        contentDescription: String = "",
        clickable: Boolean = true
    ) = ScreenNode(
        id = id,
        className = "android.widget.Button",
        text = text,
        contentDescription = contentDescription,
        bounds = Rect(),
        clickable = clickable,
        scrollable = false,
        editable = false
    )

    @Test
    fun parsesEnglishAndHinglishCommands() {
        val router = FastVoiceRouter(ConfirmationGate())
        assertEquals(FastVoiceCommand.Scroll("down"), router.parseCommand("scroll down"))
        assertEquals(FastVoiceCommand.Scroll("down"), router.parseCommand("neeche scroll karo"))
        assertEquals(FastVoiceCommand.Scroll("up"), router.parseCommand("Upar scroll karo!"))
        assertEquals(FastVoiceCommand.GoBack, router.parseCommand("go back"))
        assertEquals(FastVoiceCommand.GoBack, router.parseCommand("back karo"))
        assertEquals(FastVoiceCommand.GoHome, router.parseCommand("home jao"))
        assertEquals(FastVoiceCommand.Tap("settings"), router.parseCommand("Tap Settings."))
        assertEquals(FastVoiceCommand.Tap("next"), router.parseCommand("click next"))
        assertEquals(FastVoiceCommand.OpenApp("youtube"), router.parseCommand("open YouTube"))
        assertEquals(FastVoiceCommand.OpenApp("camera"), router.parseCommand("Camera kholo"))
    }

    @Test
    fun ignoresConversationalMultiClauseSentences() {
        val router = FastVoiceRouter(ConfirmationGate())
        assertNull(router.parseCommand("scroll down and then explain what is there"))
        assertNull(router.parseCommand("open youtube aur search music"))
        assertNull(router.parseCommand("what does tap settings mean"))
        assertNull(router.parseCommand("explain this screen"))
    }

    @Test
    fun blocksAllOnScreenActionsOnBankingAndNullPackages() = runTest {
        val router = FastVoiceRouter(ConfirmationGate())
        var scrolled = false
        var backed = false
        var tapped = false

        val blockedResult = router.routeAndExecute(
            rawTranscript = "scroll down",
            activePackageName = "com.google.android.apps.nbu.paisa.user", // GPay
            customBlockedPackages = emptySet(),
            nodesProvider = { listOf(sampleNode(1, "Next")) },
            onScroll = { scrolled = true; true },
            onBack = { backed = true; true },
            onHome = { true },
            onTapNode = { tapped = true; true },
            onOpenApp = { AppMatchResult.Matched(AppCandidate("Settings", "com.android.settings")) }
        )
        assertTrue(blockedResult is FastRouteResult.Blocked)
        assertEquals(false, scrolled)

        val nullPkgResult = router.routeAndExecute(
            rawTranscript = "go back",
            activePackageName = null,
            customBlockedPackages = emptySet(),
            nodesProvider = { emptyList() },
            onScroll = { true },
            onBack = { backed = true; true },
            onHome = { true },
            onTapNode = { tapped = true; true },
            onOpenApp = { AppMatchResult.NotFoundOrAmbiguous("nope", emptyList()) }
        )
        assertTrue(nullPkgResult is FastRouteResult.Blocked)
        assertEquals(false, backed)
        assertEquals(false, tapped)
    }

    @Test
    fun gatesDestructiveAndFinancialTapBehindConfirmationGate() = runTest {
        var now = 10_000L
        val gate = ConfirmationGate(clockMs = { now })
        val router = FastVoiceRouter(gate, clockMs = { now })
        var tapExecuted = false

        val res = router.routeAndExecute(
            rawTranscript = "tap pay now",
            activePackageName = "com.example.shop",
            customBlockedPackages = emptySet(),
            nodesProvider = { listOf(sampleNode(7, "Pay Now")) },
            onScroll = { true },
            onBack = { true },
            onHome = { true },
            onTapNode = { tapExecuted = true; true },
            onOpenApp = { AppMatchResult.NotFoundOrAmbiguous("none", emptyList()) }
        )

        assertTrue(res is FastRouteResult.AwaitingConfirmation)
        assertEquals(false, tapExecuted)
        val prompt = gate.activePrompt.value
        assertNotNull(prompt)
        assertEquals("Pay Now", prompt?.targetLabel)

        // Confirm once executes the tap; second reuse fails.
        val confirmedMsg = gate.confirmAndExecute(prompt!!.token)
        assertEquals("Tapped 'Pay Now'.", confirmedMsg)
        assertEquals(true, tapExecuted)
        assertNull(gate.confirmAndExecute(prompt.token))
    }

    @Test
    fun deduplicatesRepeatedTranscriptWithinWindow() = runTest {
        var now = 5_000L
        val router = FastVoiceRouter(ConfirmationGate(), clockMs = { now })
        var scrollCount = 0

        val first = router.routeAndExecute(
            rawTranscript = "scroll down",
            activePackageName = "com.example.news",
            customBlockedPackages = emptySet(),
            nodesProvider = { emptyList() },
            onScroll = { scrollCount++; true },
            onBack = { true },
            onHome = { true },
            onTapNode = { true },
            onOpenApp = { AppMatchResult.NotFoundOrAmbiguous("none", emptyList()) }
        )
        assertTrue(first is FastRouteResult.Executed)

        now += 400L // Within 1.2s dedupe window
        val dup = router.routeAndExecute(
            rawTranscript = "scroll down",
            activePackageName = "com.example.news",
            customBlockedPackages = emptySet(),
            nodesProvider = { emptyList() },
            onScroll = { scrollCount++; true },
            onBack = { true },
            onHome = { true },
            onTapNode = { true },
            onOpenApp = { AppMatchResult.NotFoundOrAmbiguous("none", emptyList()) }
        )
        assertEquals(FastRouteResult.NotHandled, dup)
        assertEquals(1, scrollCount)

        now += 1_500L // Outside dedupe window
        val second = router.routeAndExecute(
            rawTranscript = "scroll down",
            activePackageName = "com.example.news",
            customBlockedPackages = emptySet(),
            nodesProvider = { emptyList() },
            onScroll = { scrollCount++; true },
            onBack = { true },
            onHome = { true },
            onTapNode = { true },
            onOpenApp = { AppMatchResult.NotFoundOrAmbiguous("none", emptyList()) }
        )
        assertTrue(second is FastRouteResult.Executed)
        assertEquals(2, scrollCount)
    }

    @Test
    fun openAppRunsEvenWhenBlockedAppIsInForeground() = runTest {
        val router = FastVoiceRouter(ConfirmationGate())
        val res = router.routeAndExecute(
            rawTranscript = "open notes",
            activePackageName = "com.phonepe.app",
            customBlockedPackages = emptySet(),
            nodesProvider = { emptyList() },
            onScroll = { true },
            onBack = { true },
            onHome = { true },
            onTapNode = { true },
            onOpenApp = { AppMatchResult.Matched(AppCandidate("Notes", "com.example.notes")) }
        )
        assertTrue(res is FastRouteResult.Executed)
        assertEquals("Opened Notes.", (res as FastRouteResult.Executed).message)
    }
}
