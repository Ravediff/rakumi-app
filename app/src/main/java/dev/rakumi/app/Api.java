package dev.rakumi.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** AniList for titles, Rakumi's proxy for WeebCentral chapters and pages. */
public final class Api {
    private Api() {}

    static final String PAGE = "query($page:Int,$type:MediaType,$sort:[MediaSort],$status:MediaStatus,$search:String,$season:MediaSeason,$year:Int){ "
            + "Page(page:$page,perPage:24){ media(type:$type,sort:$sort,status:$status,search:$search,season:$season,seasonYear:$year,isAdult:false){ " + Media.FIELDS + " } } }";
    static final String ONE = "query($id:Int){ Media(id:$id){ " + Media.FIELDS + " description(asHtml:false) "
            + "relations{ edges{ relationType node{ id type title{romaji english} coverImage{large} } } } } }";

    public static List<Media> list(JSONObject vars) throws Exception {
        JSONArray a = Net.anilist(PAGE, vars).getJSONObject("Page").getJSONArray("media");
        List<Media> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) out.add(Media.from(a.getJSONObject(i)));
        return out;
    }

    public static JSONObject vars(String type, String sort) throws Exception {
        JSONObject v = new JSONObject().put("page", 1).put("type", type);
        if (sort != null) v.put("sort", new JSONArray().put(sort));
        return v;
    }

    public static Media one(int id) throws Exception {
        JSONObject o = Net.anilist(ONE, new JSONObject().put("id", id)).getJSONObject("Media");
        Media m = Media.from(o);
        // The anime of a manga (or the source manga of an anime), for the "Watch the anime" / "Read the manga" button.
        JSONObject rel = o.optJSONObject("relations");
        JSONArray edges = rel == null ? null : rel.optJSONArray("edges");
        if (edges != null) for (int i = 0; i < edges.length(); i++) {
            JSONObject e = edges.getJSONObject(i), n = e.getJSONObject("node");
            String rt = e.optString("relationType");
            if (m.manga && "ADAPTATION".equals(rt) && "ANIME".equals(n.optString("type")) || !m.manga && "SOURCE".equals(rt) && "MANGA".equals(n.optString("type"))) {
                m.related = Media.from(n);
                break;
            }
        }
        return m;
    }

    // ---------- WeebCentral (through the proxy) ----------
    public static final Pattern WC_IMG = Pattern.compile("^https://[a-z0-9-]+\\.(planeptune|lastation|leanbox|lowee)\\.us/.*");
    static final Pattern ULID = Pattern.compile("^[0-9A-HJKMNP-TV-Z]{26}$");

    static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD).replaceAll("[^a-z0-9]+", "");
    }

    /** AniList manga → WeebCentral series id, or null when it isn't there (remembered either way). */
    public static String findSeries(Media m) throws Exception {
        String cached = Store.wcId(m.id);
        if (cached != null) return cached.isEmpty() ? null : cached;
        Set<String> names = new LinkedHashSet<>();
        if (!m.english.isEmpty()) names.add(m.english);
        if (!m.romaji.isEmpty()) names.add(m.romaji);
        names.addAll(m.synonyms);
        Set<String> want = new LinkedHashSet<>();
        for (String n : names) want.add(norm(n));
        String hit = null;
        int tries = 0;
        for (String q : names) {
            if (tries++ >= 3) break;
            JSONArray res = Net.proxy("/wc/search?title=" + Net.enc(q)).optJSONArray("results");
            if (res == null) continue;
            for (int i = 0; i < res.length() && hit == null; i++) {
                JSONObject r = res.getJSONObject(i);
                if (want.contains(norm(r.optString("title")))) hit = r.optString("id");
            }
            for (int i = 0; i < res.length() && hit == null; i++) {
                String n = norm(res.getJSONObject(i).optString("title"));
                for (String w : want) if (w.length() > 5 && n.length() > 5 && (n.startsWith(w) || w.startsWith(n))) { hit = res.getJSONObject(i).optString("id"); break; }
            }
            if (hit != null) break;
        }
        if (hit != null && !ULID.matcher(hit).matches()) hit = null;
        Store.wcId(m.id, hit);
        return hit;
    }

    public static final class Chapter {
        public String id, chapter, title;
        public long at;
    }

    /** Every chapter, oldest first. */
    public static List<Chapter> chapters(String sid) throws Exception {
        JSONArray a = Net.proxy("/wc/series/" + Net.enc(sid)).optJSONArray("chapters");
        List<Chapter> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject c = a.getJSONObject(i);
            String id = c.optString("id");
            if (!ULID.matcher(id).matches()) continue;
            Chapter ch = new Chapter();
            ch.id = id;
            String n = c.optString("chapter", "");
            try { double d = Double.parseDouble(n); ch.chapter = d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d); } catch (Exception e) { ch.chapter = n; }
            ch.title = c.optString("label", "").replaceFirst("(?i)^(chapter|episode)\\s*[\\d.]+\\s*[:\\-–—]?\\s*", "").trim();
            ch.at = isoTime(c.optString("date"));
            out.add(ch);
        }
        return out;
    }

    static long isoTime(String s) {
        if (s == null || s.length() < 19) return 0;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(s.substring(0, 19));
            return d == null ? 0 : d.getTime();
        } catch (Exception e) { return 0; }
    }

    public static List<String> pages(String cid) throws Exception {
        JSONArray a = Net.proxy("/wc/chapter/" + Net.enc(cid)).optJSONArray("pages");
        List<String> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) { String u = a.optString(i); if (WC_IMG.matcher(u).matches()) out.add(u); }
        return out;
    }
}
