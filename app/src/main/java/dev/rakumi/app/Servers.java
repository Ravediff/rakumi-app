package dev.rakumi.app;

/** The video servers, in the order the app tries them (same as the website). All take an AniList id. */
public final class Servers {
    private Servers() {}

    public static final String[] ORDER = {"animo", "vidrift", "megaplay", "aniembed", "vidnest", "anilink"};

    public static String name(String k) {
        switch (k) {
            case "animo": return "4Animo";
            case "vidrift": return "VidRift";
            case "megaplay": return "MegaPlay";
            case "aniembed": return "AniEmbed";
            case "vidnest": return "VidNest";
            case "anilink": return "AniLink";
            default: return k;
        }
    }

    public static String url(String k, Media m, int ep, String audio, int start) {
        String sd = "en".equals(audio) ? "dub" : "sub";
        int e = Math.max(1, ep);
        switch (k) {
            case "vidrift": {
                boolean movie = "MOVIE".equals(m.format) && m.episodes <= 1;
                StringBuilder u = new StringBuilder("https://embed.vidrift.net/embed/anilist/").append(m.id);
                if (!movie) u.append('/').append(e);
                u.append("?brand=RAKUMI&brandColor=ff4d6d&font=Inter&title=").append(Net.enc(m.title.length() > 120 ? m.title.substring(0, 120) : m.title));
                if ("en".equals(audio)) u.append("&dub=1");
                if (!m.banner.isEmpty()) u.append("&poster=").append(Net.enc(m.banner));
                return u.toString();
            }
            case "megaplay": return "https://megaplay.buzz/stream/ani/" + m.id + "/" + e + "/" + sd;
            case "aniembed": return "https://aniembed.se/e/" + m.id + "/" + e + "?lang=" + sd + "&autoplay=1" + (start > 10 ? "&t=" + start : "");
            case "vidnest": return "https://vidnest.fun/anime/" + m.id + "/" + e + "/" + sd + (start > 10 ? "?startAt=" + start : "");
            case "anilink": return "https://anilink.cc/watch/" + m.id + "/" + e + "?variant=" + sd + "&autoplay=1&autonext=0" + (start > 10 ? "&start=" + start : "");
            case "animo":
            default: return "https://novuscloud.buzz/embed/hd-2/ani/" + m.id + "/" + e + "/" + sd + "?k=1";
        }
    }
}
