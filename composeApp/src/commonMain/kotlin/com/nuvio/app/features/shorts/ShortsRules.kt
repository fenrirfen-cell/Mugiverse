package com.nuvio.app.features.shorts

/** Shorts: plain rules for links, titles and where a drama site may go. No Android, no network, unit-tested. */
object ShortsRules {
    sealed interface LinkCheck {
        data class Ok(val url: String, val host: String, val name: String) : LinkCheck
        data class Stop(val reason: String) : LinkCheck
    }

    /** What happens when a page tries to go somewhere. */
    enum class Move { STAY, LEAVES_APP, OTHER_SITE }

    private val schemePattern = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val famous = listOf(
        "youtube", "netflix", "google", "facebook", "instagram", "tiktok", "paypal", "amazon", "apple", "microsoft",
        "reelshort", "dramabox", "viki", "iqiyi", "wetv", "bilibili",
    )
    private val storeHosts = setOf("play.google.com", "apps.apple.com", "itunes.apple.com", "appgallery.huawei.com")
    /** Links whose whole job is opening (or installing) an app. */
    private val appLinkDomains = setOf("app.link", "onelink.me", "go.link", "adj.st", "smart.link")

    fun hostOf(url: String): String? {
        val afterScheme = url.substringAfter("://", "").takeIf { it.isNotEmpty() } ?: return null
        val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }
        return authority.substringAfterLast('@').substringBefore(':').trim('.').lowercase().takeIf { it.isNotEmpty() }
    }

    /** "m.watch.example.co.kr" -> "example.co.kr". Good enough to tell "same site" from "somewhere else". */
    fun baseDomain(host: String): String {
        val parts = host.lowercase().split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return parts.joinToString(".")
        val second = parts[parts.size - 2]
        val twoPart = parts.last().length == 2 && second in setOf("co", "com", "net", "org", "gov", "ac", "or", "ne", "go")
        return parts.takeLast(if (twoPart) 3 else 2).joinToString(".")
    }

    fun sameSite(a: String?, b: String?): Boolean = a != null && b != null && baseDomain(a) == baseDomain(b)

    /** Where sites keep their own icon, best first. (Not every site has one: the letter stays then.) */
    fun iconsOf(url: String): List<String> =
        hostOf(url)?.takeIf { hostProblem(it) == null }?.let { listOf("https://$it/apple-touch-icon.png", "https://$it/android-chrome-192x192.png", "https://$it/favicon.ico") }.orEmpty()

    fun siteName(host: String): String =
        baseDomain(host).substringBefore('.').replaceFirstChar { it.uppercase() }

    /** Checks a pasted link before anything is opened. http is moved to https. */
    fun checkLink(raw: String): LinkCheck {
        var text = raw.trim()
        if (text.isEmpty()) return LinkCheck.Stop("Paste a link first")
        if (text.any { it.isWhitespace() }) return LinkCheck.Stop("That isn't a web link")
        text = when {
            text.startsWith("https://", true) -> "https://" + text.substring(8)
            text.startsWith("http://", true) -> "https://" + text.substring(7)
            "://" in text -> return LinkCheck.Stop("Only web links work here")
            schemePattern.containsMatchIn(text) && !Regex("^[^/:]+\\.[^/:]+:\\d+").containsMatchIn(text) -> return LinkCheck.Stop("Only web links work here")
            else -> "https://$text"
        }
        val authority = text.removePrefix("https://").takeWhile { it != '/' && it != '?' && it != '#' }
        if ('@' in authority || '\\' in authority) return LinkCheck.Stop("This link hides where it really goes")
        val host = hostOf(text) ?: return LinkCheck.Stop("That isn't a web link")
        hostProblem(host)?.let { return LinkCheck.Stop(it) }
        return LinkCheck.Ok(text, host, siteName(host))
    }

    fun hostProblem(host: String): String? {
        val h = host.lowercase()
        if (h.startsWith("[") || h.all { it.isDigit() || it == '.' } || h.startsWith("0x")) return "This link is a bare number address, not a named website"
        if ('.' !in h || h.endsWith(".local") || h.endsWith(".localhost") || h.endsWith(".internal") || h.endsWith(".lan")) return "That isn't a website on the internet"
        if (h.any { it.code > 127 } || h.split('.').any { it.startsWith("xn--") }) return "This address uses look-alike letters"
        if (h.any { !(it.isLetterOrDigit() || it == '.' || it == '-') }) return "That isn't a web link"
        val name = baseDomain(h).substringBefore('.')
        val plain = name.replace('0', 'o').replace('1', 'l').replace('3', 'e').replace("rn", "m").replace("vv", "w")
        famous.forEach { f ->
            if (name != f && (plain == f || ('-' in name && f in name.split('-')))) return "This looks like $f but isn't"
        }
        return null
    }

    fun isWeb(url: String): Boolean = url.startsWith("https://", true) || url.startsWith("http://", true)

    fun opensStoreOrApp(url: String): Boolean {
        if (!isWeb(url)) return true
        val host = hostOf(url) ?: return false
        return host in storeHosts || baseDomain(host) in appLinkDomains
    }

    /**
     * A page wants to move to [to]. Other apps and app stores never open by themselves. A different website isn't
     * opened either, not even after a tap (pages lay see-through links over the video): you get "Open it" instead.
     * [arriving]: you opened a site yourself and its server is still passing you on to its real address.
     */
    fun move(from: String?, to: String, arriving: Boolean): Move {
        val scheme = to.substringBefore(':').lowercase()
        if (scheme == "about" || scheme == "blob" || scheme == "data" || scheme == "javascript") return Move.STAY
        if (opensStoreOrApp(to)) return Move.LEAVES_APP
        val here = from?.let(::hostOf) ?: return Move.STAY
        if (sameSite(here, hostOf(to))) return Move.STAY
        return if (arriving && !ShortsGuard.isPopupAdHost(hostOf(to))) Move.STAY else Move.OTHER_SITE
    }

    /** New windows: only a tapped link to the same site is followed (in the same page). */
    fun followsNewWindow(from: String?, to: String, tapped: Boolean): Boolean =
        tapped && isWeb(to) && !opensStoreOrApp(to) && sameSite(from?.let(::hostOf), hostOf(to))

    private val episodePattern = Regex("(?i)\\b(?:episode|ep|e)\\.?\\s*(\\d{1,4})\\b")

    fun episodeOf(title: String): String? = episodePattern.find(title)?.groupValues?.get(1)?.trimStart('0')?.ifEmpty { "0" }?.let { "Episode $it" }

    /** "The Second Vow Episode 14 - ReelHaven" -> "The Second Vow". */
    fun cleanTitle(title: String, site: String): String {
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val siteKey = key(site)
        val parts = title.split(" | ", " - ", " – ", " — ", " · ").map { it.trim() }.filter { it.isNotEmpty() }
        val kept = parts.filter { p -> siteKey.isEmpty() || !key(p).contains(siteKey) }.ifEmpty { parts }
        val name = kept.firstOrNull { key(it.replace(episodePattern, "")).isNotEmpty() } ?: kept.firstOrNull().orEmpty()
        val clean = name.replace(episodePattern, " ").replace(Regex("\\s+"), " ").trim(' ', ',', ':', '-', '|', '(', ')', '[', ']')
        return clean.ifEmpty { site }.take(120)
    }

    private val notDramas = setOf("search", "login", "signin", "signup", "register", "account", "privacy", "terms", "about", "contact", "help", "category", "categories", "genre", "genres", "tag", "tags")

    /** The site's front page, search and account pages aren't something to carry on with. */
    fun isDramaPage(url: String): Boolean {
        if (!isWeb(url)) return false
        val rest = url.substringAfter("://").substringAfter('/', "")
        val first = rest.substringBefore('?').substringBefore('#').split('/').map { it.lowercase() }.filter { it.isNotEmpty() }
        if (first.isEmpty()) return Regex("[?&](v|id|vid|play)=").containsMatchIn(url)
        if (first.size == 1 && first[0].length <= 3) return false // "/en", "/ko"
        return first.none { it in notDramas }
    }
}
