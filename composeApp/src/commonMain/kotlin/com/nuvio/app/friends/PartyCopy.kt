package com.nuvio.app.friends

/**
 * "Do we play the very same file?" Two copies of one episode often start a second or two apart (another logo, a cut
 * intro), and then no clock can bring picture and sound together. So the host's phone gives short scrambled marks of its
 * file, mixed with the party's own id. A friend's phone makes the same marks for its own sources and takes the one that
 * is equal. The name, size and link themselves never leave the phone.
 */
object PartyCopy {
    /** What tells one file from another. Empty when the source says too little to be sure. */
    fun facts(filename: String?, size: Long?, infoHash: String?, fileIdx: Int?): List<String> = listOfNotNull(
        name(filename)?.takeIf { RELEASE.containsMatchIn(it) && it.length >= 24 }?.let { "n:" + it.plain() },
        // a rounded size ("1.4 GB") says nothing about the exact file
        size?.takeIf { it > 20_000_000L && it % 1000L != 0L && it % 1024L != 0L }?.let { "s:$it" },
        infoHash?.takeIf { it.length >= 32 && fileIdx != null }?.let { "t:${it.lowercase()}:$fileIdx" },
    )

    /** The same makers' release, whatever the episode: the best guess before the host's next episode has opened. */
    fun family(filename: String?): String? {
        val n = name(filename) ?: return null
        val from = RELEASE.find(n)?.range?.first ?: return null
        val tail = n.substring(from).replace(CHECKSUM, "").plain()
        val makers = MAKERS.find(n)?.groupValues?.get(1)?.plain().orEmpty()
        return "f:$makers:$tail".takeIf { tail.length + makers.length >= 10 }
    }

    fun mark(partyId: String, fact: String, sha256: (String) -> String): String = sha256("mugi-party|$partyId|$fact").take(12)

    private fun name(filename: String?): String? =
        filename?.substringAfterLast('/')?.replace(EXTENSION, "")?.lowercase()?.takeIf { it.isNotBlank() }
    private fun String.plain() = filter { it.isLetterOrDigit() }

    private val EXTENSION = Regex("\\.(mkv|mp4|m4v|avi|ts|webm|mov)$", RegexOption.IGNORE_CASE)
    private val RELEASE = Regex("(?<![a-z0-9])(2160p|1440p|1080p|720p|576p|480p|web-?dl|web-?rip|blu-?ray|bdrip|brrip|dvdrip|hdtv|x26[45]|h\\.?26[45]|hevc)(?![a-z0-9])")
    private val CHECKSUM = Regex("\\[[0-9a-f]{8}]")
    private val MAKERS = Regex("^\\[([^]]+)]")
}

/** The host's marks, to look for among your own sources. */
class PartyCopyMarks(val exact: Set<String>, val family: String?, private val mark: (String) -> String) {
    /** 2 = the very same file, 1 = the same release (another episode was marked), 0 = can't tell. */
    fun match(filename: String?, size: Long?, infoHash: String?, fileIdx: Int?): Int = when {
        exact.isNotEmpty() && PartyCopy.facts(filename, size, infoHash, fileIdx).any { mark(it) in exact } -> 2
        family != null && PartyCopy.family(filename)?.let(mark) == family -> 1
        else -> 0
    }
}
