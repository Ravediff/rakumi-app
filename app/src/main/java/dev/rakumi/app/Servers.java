package dev.rakumi.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The outside players. Nobody picks one: the app starts with the best that works right now and moves on by itself when
 * one fails. Rakumi's server checks them every 10 minutes; its answer comes with the ping (see Account.ping).
 */
public final class Servers {
    private Servers() {}

    static final List<String> ALL = Arrays.asList("vidrift", "aniembed", "zoko", "megaplay", "anilink", "animo", "vidnest");
    /** The players Rakumi Live can use, whatever the team's order: they start at a given second and report where they are. */
    static final List<String> LIVE = Arrays.asList("zoko", "anilink", "vidrift");

    /** Keeps the server's answer for a day. */
    static void save(org.json.JSONArray a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; a != null && i < a.length(); i++) if (ALL.contains(a.optString(i))) b.append(b.length() > 0 ? "," : "").append(a.optString(i));
        if (b.length() > 0) Prefs.p.edit().putString("srv", b.toString()).putLong("srvAt", System.currentTimeMillis()).apply();
    }

    /** The players that work now, best first. */
    static List<String> order() {
        List<String> l = new ArrayList<>();
        if (System.currentTimeMillis() - Prefs.p.getLong("srvAt", 0) < 86_400_000L)
            for (String k : Prefs.p.getString("srv", "").split(",")) if (ALL.contains(k) && !l.contains(k)) l.add(k);
        if (l.isEmpty()) l.addAll(ALL);
        // Vidrift has subtitles in many languages: first for anyone who doesn't read English ones.
        if (!"en".equals(Prefs.sub()) && l.remove("vidrift")) l.add(0, "vidrift");
        return l;
    }

    /** The best player not in `not`, or null. */
    static String next(java.util.Collection<String> not) {
        for (String k : order()) if (!not.contains(k)) return k;
        return null;
    }
    static String live(java.util.Collection<String> not) {
        List<String> up = order();
        for (String k : LIVE) if (up.contains(k) && !not.contains(k)) return k;
        for (String k : LIVE) if (!not.contains(k)) return k;
        return LIVE.get(0);
    }

    public static String url(String k, Media m, int ep, String audio, int start) {
        String sd = "en".equals(audio) ? "dub" : "sub";
        int e = Math.max(1, ep);
        switch (k) {
            case "aniembed": return "https://aniembed.se/e/" + m.id + "/" + e + "?lang=" + sd + "&autoplay=1" + (start > 10 ? "&t=" + start : "");
            case "zoko": return "https://zokoanime.video/stream/" + (m.idMal > 0 ? "mal/" + m.idMal : "ani/" + m.id) + "/" + e + "/" + sd
                    + "?color=" + Theme.accentHex().replace("#", "") + "&autoplay=1&asi=0&resume=0" + (start > 10 ? "&time=" + start : "");
            case "megaplay": return "https://megaplay.buzz/stream/ani/" + m.id + "/" + e + "/" + sd;
            case "anilink": return "https://anilink.cc/watch/" + m.id + "/" + e + "?variant=" + sd + "&autoplay=1&autonext=0" + (start > 10 ? "&start=" + start : "");
            case "animo": return "https://novuscloud.buzz/embed/hd-2/ani/" + m.id + "/" + e + "/" + sd + "?k=1";
            case "vidnest": return "https://vidnest.fun/anime/" + m.id + "/" + e + "/" + sd + (start > 10 ? "?startAt=" + start : "");
            case "vidrift":
            default: {
                boolean movie = "MOVIE".equals(m.format) && m.episodes <= 1;
                StringBuilder u = new StringBuilder("https://embed.vidrift.net/embed/anilist/").append(m.id);
                if (!movie) u.append('/').append(e);
                u.append("?brand=RAKUMI&brandColor=ff4d6d&font=Inter&title=").append(Net.enc(m.title.length() > 120 ? m.title.substring(0, 120) : m.title));
                if ("en".equals(audio)) u.append("&dub=1");
                if (!Prefs.sub().isEmpty()) u.append("&sub=").append(Prefs.sub());
                if (!m.banner.isEmpty()) u.append("&poster=").append(Net.enc(m.banner));
                return u.toString();
            }
        }
    }
}
