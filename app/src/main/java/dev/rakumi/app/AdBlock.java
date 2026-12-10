package dev.rakumi.app;

import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Ad blocker for the app's web views (video players, Live, MangaRead pages).
 * Requests to well-known ad, pop-up and tracking networks get an empty answer. Switch in Settings → Playback.
 */
public final class AdBlock {
    private AdBlock() {}

    /** Blocked hosts; a host also matches every subdomain (ads.example.com matches example.com). */
    static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
        // Ad networks
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagservices.com", "adservice.google.com",
        "googletagmanager.com", "google-analytics.com", "adnxs.com", "adsrvr.org", "amazon-adsystem.com", "criteo.com", "criteo.net",
        "taboola.com", "outbrain.com", "pubmatic.com", "rubiconproject.com", "openx.net", "casalemedia.com", "smartadserver.com",
        "yieldmo.com", "sharethrough.com", "33across.com", "media.net", "adform.net", "teads.tv", "bidswitch.net", "moatads.com",
        "3lift.com", "triplelift.com", "indexww.com", "sovrn.com", "lijit.com", "gumgum.com", "spotxchange.com", "springserve.com",
        "mgid.com", "revcontent.com", "adsterra.com", "adsterratech.com", "propellerads.com", "propellerclick.com", "popads.net",
        "popcash.net", "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.net", "hilltopads.net", "hilltopads.com",
        "clickadu.com", "adcash.com", "admaven.com", "ad-maven.com", "galaksion.com", "monetag.com", "a-ads.com", "bidvertiser.com",
        "richpartners.co", "pushground.com", "onclickads.net", "onclickalgo.com", "onclickperformance.com", "highperformanceformat.com",
        "profitablegatecpm.com", "highcpmgate.com", "effectivegatecpm.com", "realsrv.com", "tsyndicate.com", "yllix.com",
        "adsco.re", "adskeeper.com", "adskeeper.co.uk", "zeropark.com", "rtmark.net", "dolohen.com", "acint.net", "ezoic.net",
        "vdo.ai", "aniview.com", "primis.tech", "connatix.com", "ex.co", "playwire.com", "sonobi.com", "undertone.com",
        // Seen on MangaRead and the video players
        "pubadx.one", "magsrv.com", "boulder-collide.com", "ecstaticexistence.com", "kindhearthub.com", "diveinthebluesky.biz",
        "metricswpsh.com", "bookmsg.com", "adspector.io", "drimquop.com", "onclckbn.net",
        // Trackers
        "scorecardresearch.com", "quantserve.com", "hotjar.com", "mc.yandex.ru", "mc.yandex.com", "clarity.ms", "facebook.net", "adsafeprotected.com",
        "histats.com", "statcounter.com", "mxpnl.com", "cloudflareinsights.com"
    ));

    static boolean blocked(String host) {
        if (host == null || !Prefs.adBlock()) return false;
        host = host.toLowerCase(java.util.Locale.ROOT);
        for (String h = host; h.contains("."); h = h.substring(h.indexOf('.') + 1)) if (HOSTS.contains(h)) return true;
        // One pop-up network rotates through many "onclck…" domains.
        return host.contains("onclck");
    }

    /** Call from WebViewClient.shouldInterceptRequest: an empty answer for ads, null (load normally) for everything else. */
    public static WebResourceResponse check(WebResourceRequest r) {
        if (!blocked(r.getUrl().getHost())) return null;
        count++;
        return new WebResourceResponse("text/plain", "utf-8", 204, "Blocked", null, new ByteArrayInputStream(new byte[0]));
    }

    /** How many requests were blocked since the app started. */
    public static int count;
}
