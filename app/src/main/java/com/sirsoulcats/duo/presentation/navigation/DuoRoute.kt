package com.sirsoulcats.duo.presentation.navigation

object DuoRoute {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val TODAY = "today"
    const val TASKS = "tasks"
    const val SHOPPING = "shopping"
    const val RECIPES = "recipes"
    const val MORE = "more"
    const val SETTINGS = "settings"
    const val SECTION_PATTERN = "section/{sectionId}"
    const val ARG_SECTION_ID = "sectionId"

    fun section(id: String): String = "section/$id"

    val bottomDestinations: List<String> = listOf(TODAY, TASKS, SHOPPING, RECIPES, MORE)
}
