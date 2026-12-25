package io.github.cklithium.tally.ui

import kotlinx.serialization.Serializable

@Serializable object TodayRoute
@Serializable object ProgressRoute
@Serializable object FoodsRoute
@Serializable object ShoppingRoute
@Serializable object SettingsRoute
@Serializable data class FoodEditRoute(val id: String? = null)
@Serializable data class RecipeRoute(val id: String)
@Serializable data class RecipeEditRoute(val id: String? = null)
