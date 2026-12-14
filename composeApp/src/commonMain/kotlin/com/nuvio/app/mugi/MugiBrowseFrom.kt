package com.nuvio.app.mugi

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Design handoff p.6, gold-hat sheet "Browse from". Owner decision (Dec 14, option A):
 * - AniList supplies Anime; TMDB supplies Movies, TV Shows and Asian Drama, for Watch Home and Search.
 * - Categories stay separate: the picker lists only the providers that support the category on screen.
 * - MAL and Simkl are listed but disabled ("Coming soon"); Simkl sign-in / tracking is unchanged.
 */
object MugiBrowseFrom {
    enum class Provider(val label: String, val categories: Set<MugiAether.Category>, val available: Boolean) {
        ANILIST("AniList", setOf(MugiAether.Category.ANIME), true),
        MAL("MAL", setOf(MugiAether.Category.ANIME), false),
        TMDB("TMDB", setOf(MugiAether.Category.MOVIES, MugiAether.Category.TV, MugiAether.Category.DRAMA), true),
        SIMKL("Simkl", MugiAether.Category.entries.toSet(), false),
    }

    /** The Cinema category on screen (set by the Cinema header). */
    val category = MutableStateFlow(MugiAether.Category.MOVIES)

    /** Providers shown in the picker for [c], available ones first. */
    fun providersFor(c: MugiAether.Category): List<Provider> =
        Provider.entries.filter { c in it.categories }.sortedBy { !it.available }

    /** The provider that supplies [c] (the only available one per category for now). */
    fun active(c: MugiAether.Category): Provider = providersFor(c).first { it.available }

    /** Line under the row, e.g. "TMDB · Movies". */
    fun summary(c: MugiAether.Category): String = active(c).label + " · " + c.label

    /** Search: TMDB adds its own Movies / TV results next to the add-on results. */
    fun tmdbSearch(c: MugiAether.Category): Boolean =
        (c == MugiAether.Category.MOVIES || c == MugiAether.Category.TV) && active(c) == Provider.TMDB
}
