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

private val DEFAULT_SLOT_TAGS: Map<Slot, Set<String>> = mapOf(
    Slot.BREAKFAST to setOf("breakfast"),
    Slot.LUNCH to setOf("lunch"),
    Slot.DINNER to setOf("dinner"),
    Slot.SNACK to setOf("snack", "dessert"),
)

/** Recipe tags that place a recipe in [slot]: the built-in ones plus the user's own name for the slot. */
fun slotTags(slot: Slot, userName: String? = null): Set<String> =
    DEFAULT_SLOT_TAGS.getValue(slot) + listOfNotNull(userName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() })

/** Slots a recipe with [tags] is meant for, given the user's slot names. */
fun slotsForTags(tags: List<String>, slotName: (Slot) -> String? = { null }): Set<Slot> {
    val t = tags.map { it.trim().lowercase() }.toSet()
    return Slot.entries.filter { s -> slotTags(s, slotName(s)).any { it in t } }.toSet()
}
