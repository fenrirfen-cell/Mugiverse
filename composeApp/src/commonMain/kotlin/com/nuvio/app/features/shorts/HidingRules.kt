package com.nuvio.app.features.shorts

/**
 * EasyList's "hide this" rules (the list uBlock Origin and Brave start from), turned into plain CSS for one site.
 * Only ordinary selectors are used; the special ones that need a full blocker engine are skipped.
 */
class HidingRules private constructor(
    private val general: List<String>,
    private val generalCss: String,
    private val only: Map<String, List<String>>,
    private val except: Map<String, Set<String>>,
    private val untouched: Set<String>,
    private val noGeneral: Set<String>,
) {
    val size: Int get() = general.size + only.values.sumOf { it.size }

    /** The CSS for a page on [host]; empty when EasyList says to leave that site alone. */
    fun cssFor(host: String): String {
        val names = parents(host.lowercase())
        if (names.any { it in untouched }) return ""
        val spared = names.flatMap { except[it].orEmpty() }.toSet()
        val own = names.flatMap { only[it].orEmpty() }.filter { it !in spared }
        val all = when {
            names.any { it in noGeneral } -> ""
            spared.isEmpty() -> generalCss
            else -> css(general.filter { it !in spared })
        }
        return all + css(own)
    }

    companion object {
        private const val HIDE = "{display:none!important}"
        private val simple = Regex("[.#][A-Za-z0-9_-]+")
        /** Needs an engine, or could do more than hide. */
        private val special = Regex(":-abp-|:has-text|:xpath|:matches-|:upward|:remove|:style|:min-text|:watch-attr|:nth-ancestor|:contains|[{}]|/\\*|\\\\$|@|<")

        private fun parents(host: String): List<String> = buildList {
            var at = host
            while ('.' in at) { add(at); at = at.substringAfter('.') }
        }

        /** A rule a browser doesn't know only spoils its own line, so unusual ones each get their own. */
        private fun css(selectors: List<String>): String {
            val (plain, other) = selectors.partition { simple.matches(it) }
            return buildString {
                plain.chunked(50).forEach { append(it.joinToString(",")).append(HIDE) }
                other.forEach { append(it).append(HIDE) }
            }
        }

        fun of(lines: Sequence<String>): HidingRules {
            val general = ArrayList<String>()
            val only = HashMap<String, MutableList<String>>()
            val except = HashMap<String, MutableSet<String>>()
            val untouched = HashSet<String>()
            val noGeneral = HashSet<String>()
            lines.forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line[0] == '!' || line[0] == '[') return@forEach
                if (line.startsWith("@@||")) {
                    val options = line.substringAfterLast('$', "").split(',')
                    val site = line.substring(4).takeWhile { it.isLetterOrDigit() || it == '.' || it == '-' }.lowercase()
                    val whole = line.getOrNull(4 + site.length).let { it == '^' || it == '$' || it == null }
                    if (whole && "elemhide" in options) untouched += site
                    if (whole && ("generichide" in options || "ghide" in options)) noGeneral += site
                    return@forEach
                }
                val spare = "#@#" in line
                val mark = if (spare) "#@#" else "##"
                val at = line.indexOf(mark)
                if (at < 0) return@forEach
                val selector = line.substring(at + mark.length).trim()
                if (selector.isEmpty() || selector.length > 300 || selector[0] == '+' || selector[0] == '^' || special.containsMatchIn(selector)) return@forEach
                val domains = line.substring(0, at).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                if (spare) {
                    domains.forEach { except.getOrPut(it.removePrefix("~")) { HashSet() } += selector }
                } else {
                    val yes = domains.filter { it[0] != '~' }
                    domains.filter { it[0] == '~' }.forEach { except.getOrPut(it.drop(1)) { HashSet() } += selector }
                    if (yes.isEmpty()) general += selector else yes.forEach { only.getOrPut(it) { ArrayList() } += selector }
                }
            }
            return HidingRules(general, css(general), only, except, untouched, noGeneral)
        }
    }
}
