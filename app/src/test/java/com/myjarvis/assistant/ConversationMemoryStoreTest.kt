package com.myjarvis.assistant

import com.myjarvis.assistant.core.ConversationMemoryStore
import com.myjarvis.assistant.core.MemoryTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMemoryStoreTest {

    @Test
    fun trimsToMaxTurnLimitKeepingMostRecent() {
        val turns = (1..12).map { MemoryTurn("user", "msg $it", it.toLong()) }
        val trimmed = ConversationMemoryStore.trimTurns(turns, maxTurns = 8)
        assertEquals(8, trimmed.size)
        assertEquals("msg 5", trimmed.first().text)
        assertEquals("msg 12", trimmed.last().text)
    }

    @Test
    fun roundTripsSerializationAndFormatsRestorePrompt() {
        val original = listOf(
            MemoryTurn("user", "Hello Jarvis", 100L),
            MemoryTurn("assistant", "Namaste! How can I help?", 200L)
        )
        val json = ConversationMemoryStore.serializeTurns(original)
        val restored = ConversationMemoryStore.deserializeTurns(json)
        assertEquals(original, restored)

        val prompt = ConversationMemoryStore.formatForPrompt(restored)!!
        assertTrue(prompt.contains("user: Hello Jarvis"))
        assertTrue(prompt.contains("assistant: Namaste!"))
    }

    @Test
    fun handlesMalformedJsonAndEmptyListGracefully() {
        assertTrue(ConversationMemoryStore.deserializeTurns("not-json").isEmpty())
        assertNull(ConversationMemoryStore.formatForPrompt(emptyList()))
    }
}
