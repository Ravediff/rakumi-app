package dev.rakumi.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One anime or manga from AniList, plus the small JSON copy kept in the library. */
public final class Media {
    public int id;
    public boolean manga;
    public String title = "", romaji = "", english = "", nativeTitle = "";
    public String trailer = "", cover = "", banner = "", format = "", status = "", description = "", country = "";
    public int episodes, chapters, score, year, duration, nextEp, idMal;
    public List<String> genres = new ArrayList<>();
    public List<String> synonyms = new ArrayList<>();
    /** The anime of a manga, or the manga an anime comes from (details page only). */
    public Media related;

    /** Fields every query asks for. */
    public static final String FIELDS = "id idMal type format status episodes chapters duration averageScore seasonYear startDate{year} "
            + "title{romaji english native} synonyms coverImage{large extraLarge} bannerImage genres nextAiringEpisode{episode} countryOfOrigin trailer{id site}";

    public static Media from(JSONObject o) {
        Media m = new Media();
        m.id = o.optInt("id");
        m.manga = "MANGA".equals(o.optString("type")) || o.has("kind") && "manga".equals(o.optString("kind"));
        JSONObject t = o.optJSONObject("title");
        if (t != null) {
            m.romaji = str(t, "romaji"); m.english = str(t, "english"); m.nativeTitle = str(t, "native");
            m.title = Prefs.englishTitles() && !m.english.isEmpty() ? m.english : !m.romaji.isEmpty() ? m.romaji : m.english;
        } else m.title = o.optString("title");
        JSONObject c = o.optJSONObject("coverImage");
        m.cover = c != null ? (str(c, "large").isEmpty() ? str(c, "extraLarge") : str(c, "large")) : o.optString("cover");
        m.banner = o.has("bannerImage") ? str(o, "bannerImage") : o.optString("banner");
        m.format = str(o, "format");
        m.status = str(o, "status");
        m.country = o.has("countryOfOrigin") ? str(o, "countryOfOrigin") : o.optString("country", "");
        m.description = str(o, "description");
        m.episodes = o.optInt("episodes");
        m.chapters = o.optInt("chapters");
        m.duration = o.optInt("duration", o.optInt("dur"));
        m.idMal = o.optInt("idMal", o.optInt("mal"));
        m.score = o.optInt("averageScore");
        m.year = o.optInt("seasonYear");
        JSONObject sd = o.optJSONObject("startDate");
        if (m.year == 0 && sd != null) m.year = sd.optInt("year");
        if (m.year == 0) m.year = o.optInt("year");
        JSONObject na = o.optJSONObject("nextAiringEpisode");
        m.nextEp = na != null ? na.optInt("episode") : 0;
        JSONObject tr = o.optJSONObject("trailer");
        if (tr != null && "youtube".equals(tr.optString("site")) && tr.optString("id").matches("[\\w-]{6,20}")) m.trailer = tr.optString("id");
        JSONArray g = o.optJSONArray("genres");
        if (g != null) for (int i = 0; i < g.length(); i++) m.genres.add(g.optString(i));
        JSONArray s = o.optJSONArray("synonyms");
        if (s != null) for (int i = 0; i < s.length(); i++) m.synonyms.add(s.optString(i));
        return m;
    }

    static String str(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k, ""); }

    /** The series has ended (not still airing or publishing), so it can be completed. */
    public boolean ended() { return "FINISHED".equals(status) || "CANCELLED".equals(status); }

    public String kind() { return manga ? "manga" : "anime"; }

    /** Episodes you can watch now: aired ones for airing shows. */
    public int available() {
        if (manga) return chapters;
        if (nextEp > 1) return nextEp - 1;
        if (episodes > 0) return episodes;
        return "NOT_YET_RELEASED".equals(status) ? 0 : 1;
    }

    /** Manga, Manhwa (Korea), Manhua (China) and Light Novel are named apart; anime shows its format. */
    public String kindLabel() {
        if (!manga) return format.isEmpty() ? "" : Ui.pretty(format);
        if ("NOVEL".equals(format)) return "Light Novel";
        String k = "KR".equals(country) ? "Manhwa" : "CN".equals(country) || "TW".equals(country) || "HK".equals(country) ? "Manhua" : "Manga";
        return "ONE_SHOT".equals(format) ? k + " · One-shot" : k;
    }

    public String meta() {
        StringBuilder b = new StringBuilder();
        b.append(kindLabel());
        if (year > 0) b.append(b.length() > 0 ? " · " : "").append(year);
        if (score > 0) b.append(b.length() > 0 ? " · " : "").append("★ ").append(score / 10.0);
        return b.toString();
    }

    /** The copy stored in the library (tracker, favourites, history). */
    public JSONObject slim() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id).put("kind", kind()).put("title", title).put("cover", cover).put("banner", banner)
             .put("format", format).put("year", year).put("total", manga ? chapters : episodes).put("mstatus", status).put("score", score).put("country", country);
            if (idMal > 0) o.put("mal", idMal);
            if (duration > 0) o.put("dur", duration);
        } catch (Exception ignored) {}
        return o;
    }

    public static Media fromSlim(JSONObject o) {
        Media m = new Media();
        m.id = o.optInt("id");
        m.manga = "manga".equals(o.optString("kind"));
        m.title = o.optString("title");
        m.cover = o.optString("cover");
        m.banner = o.optString("banner");
        m.format = o.optString("format");
        m.year = o.optInt("year");
        m.status = o.optString("mstatus", "");
        m.score = o.optInt("score");
        m.country = o.optString("country", "");
        if (m.manga) m.chapters = o.optInt("total"); else m.episodes = o.optInt("total");
        return m;
    }
}
