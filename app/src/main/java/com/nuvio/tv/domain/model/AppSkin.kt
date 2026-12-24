package com.nuvio.tv.domain.model

/** A theme: how menus, buttons and panels are drawn. The colour theme ([AppTheme]) is picked separately. */
enum class AppSkin {
    CLASSIC,
    GLASS,
    MATERIAL;

    companion object {
        /** The theme saved as [name]; Classic for none, or one this version doesn't have. */
        fun of(name: String?): AppSkin = entries.firstOrNull { it.name == name } ?: CLASSIC
    }
}
