package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatTest {
    @Test fun `decimal comma and point both parse`() {
        assertEquals(1.5, parseDecimal("1,5")!!, 1e-9)
        assertEquals(1.5, parseDecimal(" 1.5 ")!!, 1e-9)
        assertEquals(150.0, parseDecimal("150")!!, 1e-9)
        assertNull(parseDecimal(""))
        assertNull(parseDecimal("1.2.3"))
        assertNull(parseDecimal("abc"))
    }

    @Test fun `numbers and portions read naturally`() {
        assertEquals("2,300", formatKcal(2304.0))
        assertEquals("1.5", formatNumber(1.5))
        assertEquals("2", formatNumber(2.0))
        assertEquals("½ portion", formatPortions(0.5))
        assertEquals("1 portion", formatPortions(1.0))
        assertEquals("1½ portions", formatPortions(1.5))
        assertEquals("4 portions", formatPortions(4.0))
        assertEquals("¾ portion", formatPortions(0.75))
        assertEquals("1¼ portions", formatPortions(1.25))
        assertEquals("2.2 portions", formatPortions(2.2))
        assertEquals("1 of 3 portions", formatPortionsOf(1.0, 3))
        assertEquals("½ of 1 portion", formatPortionsOf(0.5, 1))
        assertEquals("+1.2", formatSigned(1.2))
        assertEquals("−0.8", formatSigned(-0.8))
    }
}
