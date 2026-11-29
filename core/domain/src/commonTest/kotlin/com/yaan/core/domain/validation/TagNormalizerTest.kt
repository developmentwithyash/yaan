package com.yaan.core.domain.validation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TagNormalizerTest {

    @Test
    fun testNormalizeSlugStripsHashLowercasesCollapsesSpacesAndRejectsInvalid() {
        assertEquals("work-items", TagNormalizer.normalize("  #Work   Items  "))
        assertEquals("q4-roadmap", TagNormalizer.normalize("##Q4 Roadmap"))
        assertNull(TagNormalizer.normalize("   #   "))
        assertNull(TagNormalizer.normalize(""))
        assertNull(TagNormalizer.normalize("a".repeat(33)))
        assertEquals("a".repeat(32), TagNormalizer.normalize("a".repeat(32)))

        val deduped = TagNormalizer.normalizeList(
            listOf("#Work", "work", "  Personal   Notes ", "", "#invalid " + "x".repeat(30), "WORK")
        )
        assertEquals(listOf("work", "personal-notes"), deduped)
    }
}
