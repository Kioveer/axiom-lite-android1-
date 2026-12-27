package com.kioveer.axiomlite

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object AxiomAdBlocker {

    private val blockedDomains: Set<String> = hashSetOf(
        // Google / DoubleClick / YouTube Ads
        "doubleclick.net", "ad.doubleclick.net", "stats.g.doubleclick.net",
        "pagead2.googlesyndication.com", "googlesyndication.com", "googleadservices.com",
        "tpc.googlesyndication.com", "adservice.google.com", "adservice.google.ru",
        "google-analytics.com", "ssl.google-analytics.com", "www.google-analytics.com",
        "analytics.google.com", "googletagmanager.com", "www.googletagmanager.com",
        "googletagservices.com", "www.googletagservices.com", "fundingchoicesmessages.google.com",
        "imasdk.googleapis.com", "ade.googlesyndication.com", "partner.googleadservices.com",
        // Yandex Ads / Metrika / Telemetry
        "an.yandex.ru", "ads.yandex.ru", "yabs.yandex.ru", "mc.yandex.ru",
        "mc.yandex.com", "mc.yandex.by", "mc.yandex.kz", "yandexadexchange.net",
        "adfox.ru", "ads.adfox.ru", "banners.adfox.ru", "bs.yandex.ru",
        "clck.yandex.ru", "extmaps-api.yandex.net", "metrika.yandex.ru",
        "startup.mobile.yandex.net", "awaps.yandex.net", "awaps.yandex.ru",
        // VK / Mail.ru / MyTarget
        "top-fwz1.mail.ru", "counter.yadro.ru", "r.mradx.net", "ad.mail.ru",
        "an.mail.ru", "target.my.com", "trg-ad.mail.ru", "rs.mail.ru",
        "vk.com/rtrg", "ads.vk.com", "retarget.vk.com", "pixel.vk.com",
        "mycounter.ua", "hit.gemius.pl", "counter.rambler.ru", "kraken.rambler.ru",
        // Meta / Facebook / Instagram
        "connect.facebook.net", "an.facebook.com", "pixel.facebook.com",
        "tr.facebook.com", "graph.facebook.com", "ads.facebook.com",
        // TikTok / ByteDance / Twitter / X
        "analytics.tiktok.com", "ads.tiktok.com", "business-api.tiktok.com",
        "static.ads-twitter.com", "analytics.twitter.com", "ads-api.twitter.com",
        "t.co", "ads-twitter.com", "ads.pinterest.com", "ct.pinterest.com",
        // Major Ad Networks & SSPs
        "criteo.com", "criteo.net", "static.criteo.net", "bidder.criteo.com",
        "taboola.com", "cdn.taboola.com", "trc.taboola.com", "outbrain.com",
        "widgets.outbrain.com", "log.outbrain.com", "revcontent.com", "mgid.com",
        "servicer.mgid.com", "jsc.mgid.com", "marketgid.com", "adskeeper.co.uk",
        "rubiconproject.com", "fastlane.rubiconproject.com", "pubmatic.com",
        "ads.pubmatic.com", "openx.net", "rtb.openx.net", "adnxs.com",
        "ib.adnxs.com", "secure.adnxs.com", "casalemedia.com", "indexexchange.com",
        "adsrvr.org", "match.adsrvr.org", "bidswitch.net", "smartadserver.com",
        "yieldlab.net", "adform.net", "track.adform.net", "mediamath.com",
        "pixel.mathtag.com", "quantserve.com", "pixel.quantserve.com", "scorecardresearch.com",
        "sb.scorecardresearch.com", "amazon-adsystem.com", "aax.amazon-adsystem.com",
        "fls-na.amazon-adsystem.com", "c.amazon-adsystem.com", "s.amazon-adsystem.com",
        "media.net", "contextual.media.net", "sharethrough.com", "teads.tv",
        "a.teads.tv", "gumgum.com", "sovrn.com", "lijit.com", "33across.com",
        "triplelift.com", "spotxchange.com", "springserve.com", "kargo.com",
        // Mobile & Video Ad SDKs
        "applovin.com", "rt.applovin.com", "ms.applovin.com", "unityads.unity3d.com",
        "config.unityads.unity3d.com", "vungle.com", "ads.vungle.com", "ironsrc.com",
        "chartboost.com", "inmobi.com", "ads.inmobi.com", "adcolony.com",
        "tapjoy.com", "fyber.com", "mopub.com", "startappservice.com",
        // Analytics / Heatmaps / Session Recording / Popunders
        "hotjar.com", "static.hotjar.com", "script.hotjar.com", "mouseflow.com",
        "fullstory.com", "edge.fullstory.com", "clarity.ms", "www.clarity.ms",
        "mixpanel.com", "api.mixpanel.com", "amplitude.com", "api.amplitude.com",
        "segment.io", "api.segment.io", "cdn.segment.com", "heap.io",
        "heapanalytics.com", "newrelic.com", "js-agent.newrelic.com", "bam.nr-data.net",
        "sentry.io", "browser.sentry-cdn.com", "bugsnag.com", "datadoghq.com",
        "onesignal.com", "pushwoosh.com", "popads.net", "popcash.net",
        "propellerads.com", "adsterra.com", "highperformanceformat.com",
        "exoclick.com", "syndication.exoclick.com", "trafficjunky.com", "juicyads.com",
        "liveinternet.ru", "top100.rambler.ru", "openstat.net", "statcounter.com",
        "histats.com", "zedo.com", "serving-sys.com", "adsafeprotected.com",
        "moatads.com", "doubleverify.com", "branch.io", "app.link",
        "adjust.com", "appsflyer.com", "kochava.com", "singular.net"
    )

    private val blockedPathKeywords = listOf(
        "/pagead/", "/adsbygoogle", "/doubleclick", "/adserver", "/adservice",
        "/yandex_direct", "/metrika/tag.js", "/pixel.gif", "/telemetry/", "/banner_ad"
    )

    fun shouldBlock(uri: Uri?): Boolean {
        if (uri == null) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isEmpty()) return false

        // Direct or subdomain match
        var candidate = host
        while (candidate.isNotEmpty()) {
            if (blockedDomains.contains(candidate)) return true
            val dot = candidate.indexOf('.')
            if (dot == -1) break
            candidate = candidate.substring(dot + 1)
        }

        val path = uri.path?.lowercase() ?: ""
        return blockedPathKeywords.any { path.contains(it) }
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun cosmeticHidingJs(): String {
        return """
            (function() {
              try {
                if (window.__axiomCosmeticApplied) return;
                window.__axiomCosmeticApplied = true;
                var style = document.createElement('style');
                style.id = 'axiom-adblock-style';
                style.textContent = [
                  'ins.adsbygoogle',
                  'iframe[src*="doubleclick"]',
                  'iframe[src*="googlesyndication"]',
                  'iframe[id*="google_ads"]',
                  '[id^="yandex_rtb"]',
                  '[class*="yandex-rtb"]',
                  '[data-ad-slot]',
                  '[data-ad-client]',
                  '.ad-banner',
                  '.ads-container',
                  '.adsbygoogle',
                  '.taboola-widget',
                  '.outbrain-widget'
                ].join(',') + ' { display: none !important; visibility: hidden !important; height: 0 !important; }';
                (document.head || document.documentElement).appendChild(style);
              } catch (e) {}
            })();
        """.trimIndent()
    }

    fun privacyJs(gpc: Boolean, dnt: Boolean): String {
        return """
            (function() {
              try {
                ${if (gpc) "Object.defineProperty(navigator, 'globalPrivacyControl', { get: function() { return true; }, configurable: true });" else ""}
                ${if (dnt) "Object.defineProperty(navigator, 'doNotTrack', { get: function() { return '1'; }, configurable: true });" else ""}
              } catch (e) {}
            })();
        """.trimIndent()
    }

    fun resolveUserAgent(mode: String, defaultUa: String): String {
        return when (mode) {
            "Firefox" -> "Mozilla/5.0 (Android 14; Mobile; rv:132.0) Gecko/132.0 Firefox/132.0"
            "Safari iPhone" -> "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1"
            "Desktop Chrome" -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            else -> defaultUa
        }
    }
}
