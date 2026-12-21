package com.lagradost.cloudstream3.network

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * MugiVerse: ad and pop-up blocking for CloudStream add-ons only (this library is used by nothing
 * else). Requests an add-on makes to well-known ad, pop-under and tracking networks get an empty
 * answer instead of going out, both in its own web requests and in the hidden web viewer it uses
 * to read sites. A host is blocked when it is one of these or a subdomain of one.
 */
object CloudStreamAdBlock {
    private val hosts = setOf(
        // pop-under / pop-up networks common on streaming embeds
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "onclickads.net", "onclkds.com",
        "clickadu.com", "adcash.com", "adsterra.com", "adsterratools.com", "highperformanceformat.com",
        "highcpmgate.com", "profitableratecpm.com", "profitablegatecpm.com", "effectivecpmgate.com",
        "monetag.com", "hilltopads.net", "hilltopads.com", "galaksion.com", "zeropark.com", "rollerads.com",
        "richads.com", "pushground.com", "admaven.com", "ad-maven.com", "admaven.net", "yllix.com", "bidgear.com",
        "a-ads.com", "exoclick.com", "exosrv.com", "exdynsrv.com", "juicyads.com", "trafficjunky.net",
        "trafficstars.com", "tsyndicate.com", "inpagepush.com", "acint.net", "pemsrv.com", "dolohen.com",
        "displaycontentnetwork.com", "adskeeper.com", "adskeeper.co.uk", "mgid.com", "revcontent.com",
        "popmyads.com", "popunder.net", "ad-center.com", "adbetclickin.pink", "clickaine.com", "clickadilla.com",
        "realsrv.com", "magsrv.com", "wpadmngr.com", "pushance.com", "notifpush.com", "push-sdk.com",
        "aclickads.com", "adblockanalytics.com", "ad.plus", "vlitag.com", "adtng.com",
        // general ad and tracking networks
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com", "amazon-adsystem.com",
        "adnxs.com", "pubmatic.com", "rubiconproject.com", "criteo.com", "criteo.net", "adform.net",
        "taboola.com", "outbrain.com", "scorecardresearch.com", "histats.com", "dtscout.com", "dtscdn.com",
        "an.yandex.ru", "mc.yandex.ru", "statcounter.com", "quantserve.com", "moatads.com",
        "smartadserver.com", "openx.net", "33across.com", "sharethrough.com", "adcolony.com", "unityads.unity3d.com",
    )

    /** How many requests were blocked since the app started (for the settings line, if wanted). */
    @Volatile var blockedCount: Int = 0
        private set

    fun isAd(host: String?): Boolean {
        val h = host?.trim()?.lowercase()?.removeSuffix(".") ?: return false
        if (h.isEmpty()) return false
        var cur = h
        while (true) {
            if (cur in hosts) return true
            val dot = cur.indexOf('.')
            if (dot < 0 || cur.indexOf('.', dot + 1) < 0) return false // stop at the registrable name
            cur = cur.substring(dot + 1)
        }
    }

    fun isAdUrl(url: String?): Boolean = runCatching {
        val u = url ?: return false
        val host = u.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore(':').substringAfter('@')
        isAd(host)
    }.getOrDefault(false)

    internal fun count() { blockedCount++ }

    /** OkHttp side: an empty answer for ad hosts, so the add-on simply sees nothing there. */
    val interceptor = Interceptor { chain ->
        val req = chain.request()
        if (isAd(req.url.host)) {
            count()
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(204)
                .message("Blocked ad")
                .body(ByteArray(0).toResponseBody(null))
                .build()
        } else {
            chain.proceed(req)
        }
    }
}
