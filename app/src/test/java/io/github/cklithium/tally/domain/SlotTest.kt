package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class SlotTest {
    @Test fun `meal slot follows time of day`() {
        assertEquals(Slot.BREAKFAST, defaultSlotFor(LocalTime.of(10, 29)))
        assertEquals(Slot.LUNCH, defaultSlotFor(LocalTime.of(10, 30)))
        assertEquals(Slot.LUNCH, defaultSlotFor(LocalTime.of(14, 59)))
        assertEquals(Slot.SNACK, defaultSlotFor(LocalTime.of(15, 0)))
        assertEquals(Slot.DINNER, defaultSlotFor(LocalTime.of(18, 0)))
        assertEquals(Slot.DINNER, defaultSlotFor(LocalTime.of(23, 59)))
    }
}
