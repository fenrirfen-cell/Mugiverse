package com.nuvio.app.features.anidrama

/**
 * The one rule for which shelf a TV show belongs on: TV Shows, Anime, or an Asian drama (K / C / J, or another
 * East / Southeast Asian country). Used by the Cinema calendar, the Ani-Drama shelves and Atlas, which used to
 * each have their own version (and disagreed). Only TMDB's own facts: genres, origin countries, original language.
 *
 * - Animation from Japan is Anime. Other animation (SpongeBob, Arcane…) is a TV show.
 * - Live action: the origin country decides (Korea → K-Drama, China / Taiwan / Hong Kong → C-Drama, Japan →
 *   J-Drama, Thailand, the Philippines… → other Asian drama). The language is only used when TMDB lists no country,
 *   so a US show partly in Korean stays a TV show.
 */
enum class MediaClass { TV, ANIME, K_DRAMA, C_DRAMA, J_DRAMA, OTHER_ASIAN_DRAMA;

    val isDrama: Boolean get() = this == K_DRAMA || this == C_DRAMA || this == J_DRAMA || this == OTHER_ASIAN_DRAMA

    /** The Ani-Drama shelf for this class (null: not on Ani-Drama, or no shelf for that country). */
    val aniDramaRegion: AniDramaRegion? get() = when (this) {
        ANIME -> AniDramaRegion.Anime
        K_DRAMA -> AniDramaRegion.KDrama
        C_DRAMA -> AniDramaRegion.CDrama
        J_DRAMA -> AniDramaRegion.JDrama
        else -> null
    }
}

object MediaClassifier {
    const val ANIMATION_GENRE = 16
    private val chinese = setOf("CN", "TW", "HK")
    private val otherAsian = setOf("TH", "PH", "VN", "SG", "MY", "ID")

    /** A film is an anime film when it's animation from Japan (Your Name, Spirited Away). Live-action films stay Movies. */
    fun isAnimeFilm(originCountries: Collection<String>, originalLanguage: String?, genreIds: Collection<Int>): Boolean {
        val countries = originCountries.map { it.uppercase() }.toSet()
        return ANIMATION_GENRE in genreIds && ("JP" in countries || (countries.isEmpty() && originalLanguage?.lowercase() == "ja"))
    }

    fun classifyTv(originCountries: Collection<String>, originalLanguage: String?, genreIds: Collection<Int>): MediaClass {
        val countries = originCountries.map { it.uppercase() }.toSet()
        val lang = originalLanguage?.lowercase()
        val japanese = "JP" in countries || (countries.isEmpty() && lang == "ja")
        if (ANIMATION_GENRE in genreIds) return if (japanese) MediaClass.ANIME else MediaClass.TV
        return when {
            "KR" in countries -> MediaClass.K_DRAMA
            countries.any { it in chinese } -> MediaClass.C_DRAMA
            "JP" in countries -> MediaClass.J_DRAMA
            countries.any { it in otherAsian } -> MediaClass.OTHER_ASIAN_DRAMA
            countries.isNotEmpty() -> MediaClass.TV
            lang == "ko" -> MediaClass.K_DRAMA
            lang == "zh" || lang == "cn" -> MediaClass.C_DRAMA
            lang == "ja" -> MediaClass.J_DRAMA
            lang == "th" || lang == "tl" || lang == "vi" -> MediaClass.OTHER_ASIAN_DRAMA
            else -> MediaClass.TV
        }
    }
}
