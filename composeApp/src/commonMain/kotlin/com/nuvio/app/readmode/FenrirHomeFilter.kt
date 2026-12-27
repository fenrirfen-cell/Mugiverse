package com.nuvio.app.readmode

import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeUiState
import com.nuvio.app.features.home.RowRepeats
import com.nuvio.app.features.home.hiddenRows
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.home.toCompare
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fenrir: Nuvio home lists, cleaned up.
 * - The same list from two add-ons (or an add-on added twice) shows once.
 * - Only the main lists start switched on (Spanish / Portuguese ones aren't among them).
 */
object FenrirHomeFilter {
    // ---------------------------------------------------------------- which Home lists start on

    /** Profiles whose Home lists were already set to Fenrir's picks once (then the user decides). */
    private var curated: Set<Int> = emptySet()
    private var persistCurated: ((String) -> Unit)? = null

    fun installCurated(saved: String?, persist: (String) -> Unit) {
        persistCurated = persist
        curated = saved.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
    }

    fun needsCuration(profileIndex: Int): Boolean = persistCurated != null && profileIndex !in curated

    fun markCurated(profileIndex: Int) {
        if (profileIndex in curated) return
        curated = curated + profileIndex
        persistCurated?.invoke(curated.sorted().joinToString(","))
    }

    private fun kindOf(title: String): String? {
        val t = title.lowercase()
        return when {
            "trending" in t -> "trending"
            "popular" in t -> "popular"
            "top rated" in t || "top-rated" in t || "best rated" in t -> "top"
            "featured" in t -> "featured"
            "new" in t.split(Regex("[^a-z]+")) || "latest" in t || "recent" in t || "in theaters" in t -> "new"
            else -> null
        }
    }

    /**
     * Lists that start switched on (everything else starts off; turn more on in Settings → Homescreen):
     * the main English lists (trending, popular, top rated, new, featured), one of each per
     * movies / series.
     */
    fun startsOn(
        lists: List<Triple<String, String, String>>, // key, title, type
    ): Set<String> {
        val nameOnly = { title: String ->
            HomeCatalogSection(key = "", title = title, subtitle = "", addonName = "", target = com.nuvio.app.features.catalog.CatalogTarget.Addon("", "", ""), items = emptyList())
        }
        val picked = linkedMapOf<String, String>()
        lists.forEach { (key, title, type) ->
            if (isSpanish(nameOnly(title))) return@forEach
            val kind = kindOf(title) ?: return@forEach
            picked.getOrPut("$kind|$type") { key }
        }
        return picked.values.toSet()
    }

    // Spanish and Portuguese words in list names ("Películas populares", "Tendências", "Ano", "Idioma"…)
    private val foreignWords = setOf(
        "películas", "pelicula", "película", "peliculas", "pelis", "español", "espanol", "latino", "castellano",
        "estrenos", "populares", "tendencias", "tendencia", "tendências", "tendência", "valoradas", "valorados",
        "novedades", "recomendadas", "recomendados", "doramas", "telenovelas", "emisión", "emision", "visto", "vistos",
        "clásicos", "clasicos", "infantil", "documentales", "temporada", "temporadas", "idioma", "idiomas", "año", "ano",
        "años", "anos", "género", "genero", "gênero", "géneros", "generos", "gêneros", "filmes", "séries", "lançamentos",
        "lancamentos", "destaques", "década", "décadas", "animación", "animação", "comedia", "comédia", "acción", "ação",
        "ficción", "ficção", "suspenso", "misterio", "mistério", "família", "familia", "crimen", "mejores", "melhores",
        "nuevos", "novos", "nuevas", "novas", "cine", "más", "mais", "em", "alta", "estreias", "dublado", "dublados",
        "legendado", "legendados", "doblaje", "doblada", "doblado", "subtitulada", "subtitulado",
    )
    private val foreignTags = Regex("""(\(es\)|\[es]|\(pt\)|\[pt]|\(br\)|\[br]|🇪🇸|🇲🇽|🇦🇷|🇧🇷|🇵🇹)""", RegexOption.IGNORE_CASE)

    /** A list in Spanish (or Portuguese), going by its name (kept out of the lists that start on). */
    fun isSpanish(section: HomeCatalogSection): Boolean {
        val name = "${section.title} ${section.subtitle}"
        if (foreignTags.containsMatchIn("$name ${section.addonName}")) return true
        val words = name.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotBlank() }
        if (words.any { it in foreignWords && it != "em" && it != "alta" && it != "mais" } ||
            (words.contains("em") && words.contains("alta"))
        ) {
            return true
        }
        val langs = section.items.mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() } }
        return langs.size >= 3 && langs.count { it.startsWith("es") || it.startsWith("spa") || it.startsWith("pt") || it.startsWith("por") } * 2 > langs.size
    }

    class Filtered(val state: HomeUiState, val hidden: List<com.nuvio.app.features.home.HiddenRow>)

    /** Rows that only repeat one above them are skipped, whichever add-on they came from; [keep] ones always stay. */
    fun apply(state: HomeUiState, keep: Set<String> = emptySet(), page: RowRepeats.Page = RowRepeats.Page()): Filtered {
        val split = page.split(state.sections.map { it.toCompare(keep) }, emptyList(), keep, state.isLoading) { it.key }
        if (split.hidden.isEmpty()) return Filtered(state, emptyList())
        val keptKeys = split.kept.flatMapTo(HashSet()) { s -> s.items.map { it.stableKey() } }
        val hero = state.heroItems.filter { it.stableKey() in keptKeys }.ifEmpty { state.heroItems }
        return Filtered(state.copy(sections = split.kept, heroItems = hero), split.hiddenRows())
    }
}
