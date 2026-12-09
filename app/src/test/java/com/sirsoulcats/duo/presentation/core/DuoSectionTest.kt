package com.sirsoulcats.duo.presentation.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuoSectionTest {

    @Test
    fun `known id resolves to section`() {
        assertEquals(DuoSection.FINANCE, DuoSection.fromId("finance"))
    }

    @Test
    fun `unknown id falls back to today`() {
        assertEquals(DuoSection.TODAY, DuoSection.fromId("unknown"))
        assertEquals(DuoSection.TODAY, DuoSection.fromId(null))
    }

    @Test
    fun `secondary sections exclude bottom bar destinations`() {
        assertTrue(DuoSection.secondary.isNotEmpty())
        assertFalse(DuoSection.secondary.any { it.primary })
        assertTrue(DuoSection.secondary.contains(DuoSection.PROMOCODES))
    }

    @Test
    fun `every section belongs to a roadmap phase`() {
        assertTrue(DuoSection.entries.all { it.phase in 1..10 })
    }
}
