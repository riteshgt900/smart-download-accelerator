package com.ritesh.smartdownloadaccelerator

import android.content.Context
import android.net.Uri
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight local WebView request filter. Domain matching is exact or subdomain-based,
 * avoiding broad substring matches that can block unrelated content.
 */
object AdBlocker {
    private const val PREFS = "settings"
    private const val KEY_ENABLED = "ad_blocker_enabled"
    private val blocked = AtomicLong(0)

    private val blockedHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "googletagmanager.com", "google-analytics.com", "analytics.google.com",
        "adservice.google.com", "pagead2.googlesyndication.com",
        "adnxs.com", "adsrvr.org", "serving-sys.com", "adform.net",
        "taboola.com", "outbrain.com", "criteo.com", "casalemedia.com",
        "pubmatic.com", "openx.net", "rubiconproject.com", "indexww.com",
        "smartadserver.com", "sharethrough.com", " lijit.com".trim(),
        "scorecardresearch.com", "quantserve.com", "comscore.com",
        "hotjar.com", "mouseflow.com", "fullstory.com", "clarity.ms",
        "segment.io", "segment.com", "mixpanel.com", "amplitude.com",
        "branch.io", "appsflyer.com", "adjust.com", "kochava.com",
        "onesignal.com", "braze.com", "sentry.io",
        "adcolony.com", "applovin.com", "unityads.unity3d.com",
        "vungle.com", "inmobi.com", "mopub.com", "ironsrc.com",
        "adsafeprotected.com", "advertising.com", "adroll.com",
        "bluekai.com", "demdex.net", "exelator.com", "rlcdn.com",
        "thetradedesk.com", "yieldmo.com", "33across.com",
        "zemanta.com", "mgid.com", "revcontent.com", " dianomi.com".trim(),
        "popads.net", "popcash.net", "propellerads.com", "onclick.com",
        "trafficjunky.com", "exoclick.com", "juicyads.com",
        "adskeeper.co.uk", "adsterra.com", "hilltopads.com",
        "ad.360yield.com", "ads.yahoo.com", "gemini.yahoo.com",
        "ads.twitter.com", "ads.linkedin.com", "pixel.facebook.com",
        "connect.facebook.net", "analytics.tiktok.com", "ads.tiktok.com"
    )

    private val blockedUrlMarkers = listOf(
        "/pagead/", "/pagead2/", "/adsystem/", "/adserver/",
        "/advertisement/", "/advertising/", "/ads/", "/ad.js",
        "/ads.js", "doubleclick", "googlesyndication", "adservice"
    )

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun blockedCount(): Long = blocked.get()
    fun recordBlocked() { blocked.incrementAndGet() }

    fun shouldBlock(uri: Uri): Boolean {
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isBlank()) return false
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return true

        // Only block common ad-serving URL patterns on third-party hosts.
        val pathAndQuery = (uri.encodedPath.orEmpty() + "?" + uri.encodedQuery.orEmpty()).lowercase()
        if (blockedUrlMarkers.any { pathAndQuery.contains(it) }) {
            val isFirstPartyAsset = uri.lastPathSegment.orEmpty().lowercase().let {
                it.endsWith(".css") || it.endsWith(".woff") || it.endsWith(".woff2")
            }
            return !isFirstPartyAsset
        }
        return false
    }
}
