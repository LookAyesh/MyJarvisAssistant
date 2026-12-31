package com.myjarvis.assistant

import com.myjarvis.assistant.accessibility.ConfirmationGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationGateTest {

    @Test
    fun matchesAllDestructiveAndFinancialKeywords() {
        val gate = ConfirmationGate()
        val guarded = listOf(
            "Send",
            "Pay ₹500",
            "Buy Now",
            "Order food",
            "Delete chat",
            "Remove member",
            "Transfer funds",
            "Confirm booking",
            "Post comment",
            "Uninstall app",
            "Call Mom",
            "Submit form",
            "Approve request"
        )
        guarded.forEach { label ->
            assertTrue("Expected confirmation for '$label'", gate.requiresConfirmation(label))
            assertNotNull(gate.matchedKeyword(label))
        }
    }

    @Test
    fun ignoresSafeNonMatchingLabels() {
        val gate = ConfirmationGate()
        val safe = listOf("Open Settings", "Play Music", "Scroll Down", "Recall note", "Caller ID info", "Read screen")
        safe.forEach { label ->
            assertFalse("Unexpected confirmation for '$label'", gate.requiresConfirmation(label))
        }
    }

    @Test
    fun enforcesSingleUseInMemoryTokens() {
        var now = 1_000L
        val gate = ConfirmationGate(ttlMs = 60_000L, clockMs = { now })
        var executions = 0
        val pending = gate.requestConfirmation("Tap Pay", "Pay ₹200", "Matched pay") {
            executions++
            "done"
        }

        // First use succeeds
        val first = gate.confirmAndExecute(pending.token)
        assertEquals("done", first)
        assertEquals(1, executions)

        // Second replay MUST fail
        val second = gate.confirmAndExecute(pending.token)
        assertNull(second)
        assertEquals(1, executions)

        // Forged/unknown token MUST fail
        assertNull(gate.confirmAndExecute("forged-token-123"))
    }

    @Test
    fun expiresTokensAfterTtl() {
        var now = 10_000L
        val gate = ConfirmationGate(ttlMs = 5_000L, clockMs = { now })
        val pending = gate.requestConfirmation("Delete", "Delete item", "Matched delete") { "deleted" }

        now = 15_001L
        assertFalse(gate.consumeToken(pending.token))
        assertNull(gate.confirmAndExecute(pending.token))
    }

    @Test
    fun cancelPreventsExecution() {
        val gate = ConfirmationGate()
        var ran = false
        val pending = gate.requestConfirmation("Send", "Send email", "Matched send") {
            ran = true
            "sent"
        }
        gate.cancel(pending.token)
        assertNull(gate.confirmAndExecute(pending.token))
        assertFalse(ran)
    }
}
