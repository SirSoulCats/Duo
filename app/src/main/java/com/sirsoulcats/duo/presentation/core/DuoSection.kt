package com.sirsoulcats.duo.presentation.core

import com.sirsoulcats.duo.R

/** Все разделы приложения. Заглушки Фазы 0 заменяются реальными экранами по ROADMAP. */
enum class DuoSection(
    val id: String,
    val titleRes: Int,
    val emptyRes: Int,
    val phase: Int,
    val primary: Boolean = false,
) {
    TODAY("today", R.string.section_today, R.string.empty_today, 1, true),
    TASKS("tasks", R.string.section_tasks, R.string.empty_tasks, 2, true),
    SHOPPING("shopping", R.string.section_shopping, R.string.empty_shopping, 3, true),
    RECIPES("recipes", R.string.section_recipes, R.string.empty_recipes, 4, true),
    FINANCE("finance", R.string.section_finance, R.string.empty_finance, 5),
    STATUSES("statuses", R.string.section_statuses, R.string.empty_statuses, 6),
    PROMOCODES("promocodes", R.string.section_promocodes, R.string.empty_promocodes, 7),
    PARCELS("parcels", R.string.section_parcels, R.string.empty_parcels, 8),
    WIKI("wiki", R.string.section_wiki, R.string.empty_wiki, 9),
    MEDICINE("medicine", R.string.section_medicine, R.string.empty_medicine, 9),
    MAINTENANCE("maintenance", R.string.section_maintenance, R.string.empty_maintenance, 9),
    DATES("dates", R.string.section_dates, R.string.empty_dates, 9),
    LINKS("links", R.string.section_links, R.string.empty_links, 10),
    ;

    companion object {
        val secondary: List<DuoSection> = DuoSection.entries.filterNot { it.primary }

        fun fromId(id: String?): DuoSection = DuoSection.entries.firstOrNull { it.id == id } ?: TODAY
    }
}
