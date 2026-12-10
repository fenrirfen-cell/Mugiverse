package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Downloadable Knowledge Base corrections without a new APK: a small `corrections.json` (CC0) published next to the KB,
 * with a detached Ed25519 signature (`corrections.json.sig`, base64). Fetched at most once a day over HTTPS, accepted
 * only when the signature verifies with the public key built into the app, then applied as an overlay:
 * - links: add / remove a stated relation between two works (shown with source "MugiVerse KB correction"),
 * - franchise: add / remove an AniList work from a Wikidata franchise.
 * It never overrides your own choices (personal groupings, hidden / muted entries) and can be turned off
 * ([AtlasXStore.Data.correctionsOff]). Without a configured key or a verifier the overlay stays off (fails closed).
 */
object KbCorrections {

    @Serializable
    data class LinkFix(val op: String, val from: String, val to: String, val type: String, val note: String? = null)

    @Serializable
    data class FranchiseFix(val op: String, val franchise: String, val al: Int, val note: String? = null)

    @Serializable
    data class Corrections(val schema: Int = 1, val version: Int = 0, val links: List<LinkFix> = emptyList(), val franchise: List<FranchiseFix> = emptyList())

    const val URL = KnowledgeBase.BASE + "corrections.json"
    const val SOURCE = "MugiVerse KB correction"

    /** Owner's Ed25519 public key (base64, 32 bytes). Empty until the owner publishes signed corrections. */
    var publicKeyB64: String = ""

    /** Signature check, installed by the Android app (java.security Ed25519 where the system provides it). */
    var verifier: ((data: ByteArray, signature: ByteArray, publicKey: ByteArray) -> Boolean)? = null

    private val json = Json { ignoreUnknownKeys = true }
    private var cached: Corrections? = null
    private var checkedAt = 0L

    /** Why the overlay isn't active (shown in Sources checked), or null when it is. */
    var status: String? = "Not loaded yet"
        private set

    /** Pure (tested): parses and sanity-checks a corrections file (unknown ops dropped). */
    fun parse(text: String): Corrections? = runCatching { json.decodeFromString(Corrections.serializer(), text) }.getOrNull()
        ?.takeIf { it.schema == 1 }
        ?.let { c ->
            c.copy(
                links = c.links.filter { (it.op == "add" || it.op == "remove") && runCatching { LinkType.valueOf(it.type) }.isSuccess && it.from != it.to },
                franchise = c.franchise.filter { (it.op == "add" || it.op == "remove") && it.al > 0 },
            )
        }

    /** The verified corrections (at most one download a day), or null. */
    suspend fun current(): Corrections? {
        if (AtlasXStore.data.value.correctionsOff) { status = "Turned off"; return null }
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        if (cached != null && now - checkedAt < AniDramaDiskCache.DAY) return cached
        val key = publicKeyB64.takeIf { it.isNotBlank() }?.let { decodeB64(it) }
        val verify = verifier
        if (key == null || key.size != 32 || verify == null) { status = "No signing key configured yet"; return null }
        val text = runCatching { AniDramaDiskCache.text("kbfix|json", AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText(URL) } }.getOrNull()
        val sig = runCatching { AniDramaDiskCache.text("kbfix|sig", AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText("$URL.sig") } }.getOrNull()?.trim()?.let { decodeB64(it) }
        checkedAt = now
        if (text == null || sig == null) { status = "Couldn't download corrections"; return cached }
        if (!runCatching { verify(text.encodeToByteArray(), sig, key) }.getOrDefault(false)) { status = "Signature didn't verify — ignored"; cached = null; return null }
        cached = parse(text)
        status = if (cached == null) "Unreadable corrections — ignored" else null
        return cached
    }

    /** Pure (tested): the Universe with link corrections applied (only between works it already contains). */
    fun apply(u: Universe, c: Corrections?, nowMs: Long = 0): Universe {
        if (c == null || c.links.isEmpty()) return u
        var links = u.links
        c.links.forEach { f ->
            val t = runCatching { LinkType.valueOf(f.type) }.getOrNull() ?: return@forEach
            if (f.from !in u.nodes || f.to !in u.nodes) return@forEach
            links = if (f.op == "remove") links.filterNot { (it.from == f.from && it.to == f.to) || (it.from == f.to && it.to == f.from) }
            else links + ULink(f.from, f.to, t, SOURCE, retrievedAtMs = nowMs)
        }
        return u.copy(links = links.distinctBy { Triple(it.from, it.to, it.type) })
    }

    /** Pure (tested): franchise membership with corrections applied. */
    fun apply(info: KnowledgeBase.FranchiseInfo?, c: Corrections?): KnowledgeBase.FranchiseInfo? {
        if (info == null || c == null) return info
        val fixes = c.franchise.filter { it.franchise == info.id }
        if (fixes.isEmpty()) return info
        val removed = fixes.filter { it.op == "remove" }.map { it.al }.toSet()
        val added = fixes.filter { it.op == "add" && info.members.none { m -> m.aniListId == it.al } }
            .map { KnowledgeBase.FranchiseMember(it.al, anime = true, series = null, seriesLabel = null, year = null) }
        return info.copy(members = info.members.filter { it.aniListId !in removed } + added)
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun decodeB64(s: String): ByteArray? = runCatching { kotlin.io.encoding.Base64.decode(s) }.getOrNull()
}
