package com.myjarvis.assistant

import com.myjarvis.assistant.accessibility.AppCandidate
import com.myjarvis.assistant.accessibility.AppMatchResult
import com.myjarvis.assistant.accessibility.IntentFallbacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictAppMatcherTest {

    private val apps = listOf(
        AppCandidate("YouTube", "com.google.android.youtube"),
        AppCandidate("YouTube Music", "com.google.android.apps.youtube.music"),
        AppCandidate("Google Maps", "com.google.android.apps.maps"),
        AppCandidate("WhatsApp", "com.whatsapp"),
        AppCandidate("Camera", "com.android.camera2"),
        AppCandidate("Calculator", "com.google.android.calculator"),
        AppCandidate("Calendar", "com.google.android.calendar"),
        AppCandidate("Clock", "com.google.android.deskclock")
    )

    @Test
    fun tier1ExactNormalizedLabelWinsOverPrefix() {
        val result = IntentFallbacks.matchAppStrict("youtube!", apps)
        assertTrue(result is AppMatchResult.Matched)
        assertEquals("com.google.android.youtube", (result as AppMatchResult.Matched).app.packageName)
    }

    @Test
    fun tier2MatchesExactPackageAlias() {
        val result = IntentFallbacks.matchAppStrict("deskclock", apps)
        assertTrue(result is AppMatchResult.Matched)
        assertEquals("Clock", (result as AppMatchResult.Matched).app.label)
    }

    @Test
    fun tier3WholeWordMatchWorks() {
        val result = IntentFallbacks.matchAppStrict("maps", apps)
        assertTrue(result is AppMatchResult.Matched)
        assertEquals("Google Maps", (result as AppMatchResult.Matched).app.label)
    }

    @Test
    fun tier4PrefixRequiresMinThreeCharsAndHandlesAmbiguity() {
        val unique = IntentFallbacks.matchAppStrict("wh", apps)
        assertTrue("2-char prefix should not blindly match", unique is AppMatchResult.NotFoundOrAmbiguous)

        val uniqueThree = IntentFallbacks.matchAppStrict("wha", apps)
        assertTrue(uniqueThree is AppMatchResult.Matched)
        assertEquals("WhatsApp", (uniqueThree as AppMatchResult.Matched).app.label)

        val ambiguous = IntentFallbacks.matchAppStrict("cal", apps)
        assertTrue(ambiguous is AppMatchResult.NotFoundOrAmbiguous)
        val suggestions = (ambiguous as AppMatchResult.NotFoundOrAmbiguous).suggestions
        assertTrue(suggestions.contains("Calculator"))
        assertTrue(suggestions.contains("Calendar"))
    }

    @Test
    fun refusesLooseSubstringMatchAndReturnsSuggestions() {
        val loose = IntentFallbacks.matchAppStrict("tube", apps)
        assertTrue(loose is AppMatchResult.NotFoundOrAmbiguous)

        val typo = IntentFallbacks.matchAppStrict("youtbe", apps)
        assertTrue(typo is AppMatchResult.NotFoundOrAmbiguous)
        val suggestions = (typo as AppMatchResult.NotFoundOrAmbiguous).suggestions
        assertTrue(suggestions.isNotEmpty())
        assertTrue(suggestions.contains("YouTube"))
        assertTrue(suggestions.size <= 3)
    }
}
