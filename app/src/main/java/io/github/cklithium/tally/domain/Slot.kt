package io.github.cklithium.tally.domain

import kotlinx.serialization.Serializable
import java.time.LocalTime

@Serializable
enum class Slot { BREAKFAST, LUNCH, DINNER, SNACK }

private val LUNCH_FROM: LocalTime = LocalTime.of(10, 30)
private val SNACK_FROM: LocalTime = LocalTime.of(15, 0)
private val DINNER_FROM: LocalTime = LocalTime.of(18, 0)

/**
 * Meal slot the add sheet starts on: before 10:30 breakfast, 10:30–15:00 lunch,
 * 15:00–18:00 snack, from 18:00 dinner.
 */
fun defaultSlotFor(time: LocalTime): Slot = when {
    time < LUNCH_FROM -> Slot.BREAKFAST
    time < SNACK_FROM -> Slot.LUNCH
    time < DINNER_FROM -> Slot.SNACK
    else -> Slot.DINNER
}
