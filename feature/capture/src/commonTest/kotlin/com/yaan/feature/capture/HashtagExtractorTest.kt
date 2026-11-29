package com.yaan.feature.capture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HashtagExtractorTest {

    @Test
    fun extractsBasicHashtagsInOrderAndNormalizesLowercase() {
        val tags = HashtagExtractor.extractTags("Review auth flow #security #Release")
        assertEquals(listOf("security", "release"), tags)
    }

    @Test
    fun deduplicatesRepeatedTagsCaseInsensitively() {
        val tags = HashtagExtractor.extractTags("Check #Security #security #SECURITY today")
        assertEquals(listOf("security"), tags)
    }

    @Test
    fun ignoresEmailAddressesMidWordHashesUrlFragmentsAndPureNumbers() {
        val input = "Email ops@yaan.ai#team, check https://yaan.ai/docs#security, fix #74 and item#abc, keep #valid_tag-2"
        val tags = HashtagExtractor.extractTags(input)
        assertEquals(listOf("valid_tag-2"), tags)
    }

    @Test
    fun extractsTagsWrappedInParenthesesBracketsOrTrailingPunctuation() {
        val tags = HashtagExtractor.extractTags("(#urgent), [#release] and #roadmap!")
        assertEquals(listOf("urgent", "release", "roadmap"), tags)
    }

    @Test
    fun returnsEmptyListForBlankOrTaglessInput() {
        assertTrue(HashtagExtractor.extractTags("").isEmpty())
        assertTrue(HashtagExtractor.extractTags("   \n\t  ").isEmpty())
        assertTrue(HashtagExtractor.extractTags("Just a # standalone hash and #123").isEmpty())
    }
}
