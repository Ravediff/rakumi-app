package dev.rakumi.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** AniList for titles, Rakumi's proxy for WeebCentral chapters and pages. */
public final class Api {
    private Api() {}

    static final String PAGE = "query($page:Int,$type:MediaType,$sort:[MediaSort],$status:MediaStatus,$search:String,$season:MediaSeason,$year:Int,$format:MediaFormat,$country:CountryCode,$ids:[Int]){ "
            + "Page(page:$page,perPage:24){ media(type:$type,sort:$sort,status:$status,search:$search,season:$season,seasonYear:$year,format:$format,countryOfOrigin:$country,id_in:$ids,isAdult:false){ " + Media.FIELDS + " } } }";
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

    // ---------- Recently updated manga ----------
    public static final class Update {
        public Media m;
        public String series, chapterId, chapter;
        public long at;
    }

    static boolean sameTitle(JSONObject media, String title) {
        String want = norm(title);
        if (want.isEmpty()) return false;
        List<String> names = new ArrayList<>();
        JSONObject t = media.optJSONObject("title");
        if (t != null) { names.add(t.optString("romaji")); names.add(t.optString("english")); }
        JSONArray syn = media.optJSONArray("synonyms");
        if (syn != null) for (int i = 0; i < syn.length(); i++) names.add(syn.optString(i));
        for (String n : names) {
            String x = norm(n);
            if (x.isEmpty()) continue;
            if (close(x, want)) return true;
        }
        return false;
    }

    /** WeebCentral's newest chapters, each matched to an AniList manga. Matches are remembered (series → AniList id,
     *  0 = no match, retried after a week), so a normal visit costs one AniList request plus at most one batched search. */
    public static List<Update> latestManga() throws Exception {
        JSONArray items = Net.proxy("/wc/latest").optJSONArray("items");
        List<JSONObject> list = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (items != null) for (int i = 0; i < items.length() && list.size() < 48; i++) {
            JSONObject x = items.getJSONObject(i);
            String s = x.optString("series");
            if (ULID.matcher(s).matches() && seen.add(s)) list.add(x);
        }
        JSONObject known = Store.obj("wcal2");
        long now = System.currentTimeMillis();
        List<JSONObject> unknown = new ArrayList<>();
        for (JSONObject x : list) {
            JSONObject k = known.optJSONObject(x.optString("series"));
            if (k == null || k.optInt("id") == 0 && now - k.optLong("t") > 7 * 86400000L) unknown.add(x);
            if (unknown.size() >= 16) break;
        }
        if (!unknown.isEmpty()) {
            StringBuilder decl = new StringBuilder(), body = new StringBuilder();
            JSONObject vars = new JSONObject();
            for (int j = 0; j < unknown.size(); j++) {
                decl.append(j > 0 ? "," : "").append("$t").append(j).append(":String");
                body.append("a").append(j).append(": Page(perPage:2){ media(search:$t").append(j).append(",type:MANGA,isAdult:false){ id title{romaji english} synonyms } } ");
                vars.put("t" + j, unknown.get(j).optString("title"));
            }
            try {
                JSONObject r = Net.anilist("query(" + decl + "){ " + body + "}", vars);
                for (int j = 0; j < unknown.size(); j++) {
                    JSONObject pg = r.optJSONObject("a" + j);
                    JSONArray ms = pg == null ? null : pg.optJSONArray("media");
                    int id = 0;
                    if (ms != null) for (int i = 0; i < ms.length() && id == 0; i++) if (sameTitle(ms.getJSONObject(i), unknown.get(j).optString("title"))) id = ms.getJSONObject(i).optInt("id");
                    known.put(unknown.get(j).optString("series"), new JSONObject().put("id", id).put("t", now));
                }
                Store.save("wcal2", known);
            } catch (Exception ignored) {}
        }
        JSONArray ids = new JSONArray();
        Set<Integer> idSet = new LinkedHashSet<>();
        for (JSONObject x : list) { int id = known.optJSONObject(x.optString("series")) == null ? 0 : known.optJSONObject(x.optString("series")).optInt("id"); if (id > 0 && idSet.add(id) && idSet.size() <= 24) ids.put(id); }
        List<Update> out = new ArrayList<>();
        if (ids.length() == 0) return out;
        java.util.Map<Integer, Media> byId = new java.util.HashMap<>();
        for (Media m : list(new JSONObject().put("page", 1).put("type", "MANGA").put("ids", ids))) byId.put(m.id, m);
        for (JSONObject x : list) {
            JSONObject k = known.optJSONObject(x.optString("series"));
            Media m = k == null ? null : byId.get(k.optInt("id"));
            if (m == null) continue;
            Update u = new Update();
            u.m = m; u.series = x.optString("series"); u.chapterId = x.optString("chapterId"); u.chapter = x.optString("chapter"); u.at = isoTime(x.optString("date"));
            if (Store.wcId(m.id) == null) Store.wcId(m.id, u.series);
            out.add(u);
        }
        return out;
    }

    // ---------- WeebCentral (through the proxy) ----------
    public static final Pattern WC_IMG = Pattern.compile("^https://[a-z0-9-]+\\.(planeptune|lastation|leanbox|lowee)\\.us/.*");
    static final Pattern ULID = Pattern.compile("^[0-9A-HJKMNP-TV-Z]{26}$");

    static final Set<String> HARMLESS_TAIL = new java.util.HashSet<>(java.util.Arrays.asList(
            "manga", "manhwa", "manhua", "webtoon", "comic", "thecomic", "comics", "official", "novel", "lightnovel", "webnovel", "ln", "wn", "colored", "fullcolor"));

    /** Same normalised title, or the same plus a harmless word ("manhwa", "official"). Empty titles (Korean, Japanese,
     *  Chinese normalise to nothing) never match, and "starts with" alone doesn't either: that picks sequels. */
    static boolean close(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        String s = a.length() < b.length() ? a : b, l = a.length() < b.length() ? b : a;
        return s.length() > 3 && l.startsWith(s) && HARMLESS_TAIL.contains(l.substring(s.length()));
    }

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
                String n = norm(r.optString("title"));
                if (!n.isEmpty() && want.contains(n)) hit = r.optString("id");
            }
            for (int i = 0; i < res.length() && hit == null; i++) {
                String n = norm(res.getJSONObject(i).optString("title"));
                for (String w : want) if (close(w, n)) { hit = res.getJSONObject(i).optString("id"); break; }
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

    // ---------- Every reading source (same as the website) ----------
    public static final String WC = "weebcentral", WT = "webtoonclub", VX = "vortex", NB = "novelbuddy", MW = "mangaworld", MR = "mangaread";
    /** Vortex Scans (manhwa): series by slug, chapters by slug ("chapter-12"); only free chapters are listed. */
    static final Pattern VX_SID = Pattern.compile("^[a-z0-9][a-z0-9!-]{0,149}$"), VX_CID = Pattern.compile("^chapter-[a-z0-9.-]{1,40}$");
    public static final Pattern VX_IMG = Pattern.compile("^https://storage\\.vortexscans\\.org/upload/series/[\\w!./-]{1,300}$");
    /** A MangaRead chapter page. Shown as MangaRead's own page inside the reader (their images only show on their pages). */
    public static final Pattern MR_CH = Pattern.compile("^https://www\\.mangaread\\.org/manga/[a-z0-9-]{1,120}/[a-z0-9-]{1,80}/$");
    public static boolean isPage(String src) { return MR.equals(src); }
    public static final Pattern MW_IMG = Pattern.compile("^https://cdn\\.mangaworld\\.me/chapters/[\\w./-]{1,300}\\.(?:jpe?g|png|webp|avif)$");
    static final Pattern MW_SID = Pattern.compile("^\\d{1,7}\\.[a-z0-9][a-z0-9-]{0,149}$"), HEX24 = Pattern.compile("^[0-9a-f]{24}$");
    public static final Pattern WT_IMG = Pattern.compile("^https://webtoonclub\\.com/uploads/chapters/\\d+/\\d+/[\\w.-]+$");
    static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{0,199}$"), NUM = Pattern.compile("^\\d{1,5}(\\.\\d{1,3})?$");
    static final Pattern NB_SID = Pattern.compile("^[A-Za-z0-9]{4,20}\\.[a-z0-9][a-z0-9-]{0,199}$");
    static final Pattern CH_NUM = Pattern.compile("(?i)(?:chapter|ch\\.?)\\s*(\\d+(?:\\.\\d+)?)");

    public static String sourceName(String src) {
        return WT.equals(src) ? "WebtoonClub" : VX.equals(src) ? "Vortex Scans" : NB.equals(src) ? "NovelBuddy" : MW.equals(src) ? "MangaWorld (Italiano)" : MR.equals(src) ? "MangaRead" : "WeebCentral";
    }
    public static boolean isText(String src) { return NB.equals(src); }

    static Set<String> names(Media m) {
        Set<String> names = new LinkedHashSet<>();
        if (!m.english.isEmpty()) names.add(m.english);
        if (!m.romaji.isEmpty()) names.add(m.romaji);
        names.addAll(m.synonyms);
        return names;
    }

    /** Index of the result whose title (or one of its other names) is the same title, then one that starts the same. */
    static int pick(Set<String> want, List<List<String>> titles) {
        for (int i = 0; i < titles.size(); i++) for (String t : titles.get(i)) { String n = norm(t); if (!n.isEmpty() && want.contains(n)) return i; }
        for (int i = 0; i < titles.size(); i++) for (String t : titles.get(i)) {
            String n = norm(t);
            for (String w : want) if (close(w, n)) return i;
        }
        return -1;
    }

    /** AniList title → the series id on that source, or null (remembered either way). */
    public static String findSeries(String src, Media m) throws Exception {
        if (WC.equals(src)) return findSeries(m);
        String cached = Store.srcId(src, m.id);
        if (cached != null) return cached.isEmpty() ? null : cached;
        Set<String> want = new LinkedHashSet<>();
        for (String n : names(m)) want.add(norm(n));
        String hit = null;
        int tries = 0;
        if (VX.equals(src)) {
            // Vortex: every Latin-script name in one request (one per line), so a title costs one call.
            StringBuilder qs = new StringBuilder();
            int n = 0;
            for (String q : names(m)) if (n < 6 && q.matches("[\\x20-\\x7e\\u00c0-\\u024f\\u2018\\u2019]+")) { if (n++ > 0) qs.append('\n'); qs.append(q); }
            JSONArray res = n == 0 ? null : Net.proxy("/vx/search?title=" + Net.enc(qs.toString())).optJSONArray("results");
            if (res != null) {
                List<List<String>> titles = new ArrayList<>();
                for (int i = 0; i < res.length(); i++) { List<String> t = new ArrayList<>(); t.add(res.getJSONObject(i).optString("title")); titles.add(t); }
                int i = pick(want, titles);
                if (i >= 0) { String id = res.getJSONObject(i).optString("id"); if (VX_SID.matcher(id).matches()) hit = id; }
            }
            Store.srcId(src, m.id, hit);
            return hit;
        }
        for (String q : names(m)) {
            if (tries++ >= 3 || hit != null) break;
            JSONArray res = Net.proxy((WT.equals(src) ? "/wt/search?title=" : MW.equals(src) ? "/mw/search?title=" : MR.equals(src) ? "/mr/search?title=" : "/nb/search?title=") + Net.enc(q)).optJSONArray("results");
            if (res == null) continue;
            List<JSONObject> rows = new ArrayList<>();
            for (int i = 0; i < res.length(); i++) rows.add(res.getJSONObject(i));
            // Novels: human translations before machine-translated (MTL) copies.
            if (NB.equals(src)) java.util.Collections.sort(rows, (a, b) -> Boolean.compare(a.optBoolean("mtl"), b.optBoolean("mtl")));
            List<List<String>> titles = new ArrayList<>();
            for (JSONObject r : rows) {
                List<String> t = new ArrayList<>();
                t.add(r.optString("title").replaceFirst("(?i)^MTL[-\\s]*", "").replaceFirst("(?i)\\s*\\((?:web\\s*novel|light\\s*novel|wn|ln)[^)]*\\)\\s*$", ""));
                JSONArray alt = r.optJSONArray("alt");
                if (alt != null) for (int j = 0; j < alt.length(); j++) t.add(alt.optString(j));
                titles.add(t);
            }
            int i = pick(want, titles);
            if (i < 0) continue;
            JSONObject r = rows.get(i);
            String id = MR.equals(src) ? r.optString("slug") : WT.equals(src) || MW.equals(src) ? r.optString("id") : r.optString("id") + "." + r.optString("slug");
            if (MR.equals(src) ? SLUG.matcher(id).matches() : WT.equals(src) ? SLUG.matcher(id).matches() : MW.equals(src) ? MW_SID.matcher(id).matches() : NB_SID.matcher(id).matches()) hit = id;
        }
        Store.srcId(src, m.id, hit);
        return hit;
    }

    /** Every chapter on that source, oldest first. */
    public static List<Chapter> chapters(String src, String sid) throws Exception {
        if (WC.equals(src)) return chapters(sid);
        List<Chapter> out = new ArrayList<>();
        if (MR.equals(src)) {
            JSONArray a = Net.proxy("/mr/manga/" + Net.enc(sid)).optJSONArray("chapters");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.getJSONObject(i);
                Chapter ch = new Chapter();
                ch.id = c.optString("url");
                if (!MR_CH.matcher(ch.id).matches()) continue;
                String n = c.optString("chapter", "");
                try { double d = Double.parseDouble(n); ch.chapter = d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d); } catch (Exception e) { ch.chapter = n; }
                ch.title = c.optString("label", "").replaceFirst("(?i)^(vol\\.?\\s*[\\w.]+\\s*)?(chapter|ch\\.?)\\s*[\\d.]+\\s*[:\\-–—]?\\s*", "").trim();
                try { ch.at = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, java.util.Locale.US).parse(c.optString("date")).getTime(); } catch (Exception e) { ch.at = 0; }
                out.add(ch);
            }
            java.util.Collections.reverse(out);
            return out;
        }
        if (VX.equals(src)) {
            JSONArray a = Net.proxy("/vx/series/" + Net.enc(sid)).optJSONArray("chapters");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.getJSONObject(i);
                Chapter ch = new Chapter();
                ch.id = c.optString("slug");
                if (!VX_CID.matcher(ch.id).matches()) continue;
                ch.chapter = c.optString("chapter", "");
                ch.title = c.optString("title", "");
                ch.at = isoTime(c.optString("date"));
                out.add(ch);
            }
            java.util.Collections.reverse(out);
            return out;
        }
        boolean nb = NB.equals(src), mw = MW.equals(src);
        JSONArray a = Net.proxy(nb ? "/nb/novel/" + Net.enc(sid.split("\\.")[0]) : mw ? "/mw/manga/" + sid.replace('.', '/') : "/wt/series/" + Net.enc(sid)).optJSONArray("chapters");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.getJSONObject(i);
            Chapter ch = new Chapter();
            if (nb) {
                ch.id = c.optString("slug");
                if (!SLUG.matcher(ch.id).matches()) continue;
                String t = c.optString("title");
                java.util.regex.Matcher mm = CH_NUM.matcher(t);
                if (mm.find()) {
                    double d = Double.parseDouble(mm.group(1));
                    ch.chapter = d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
                    ch.title = t.replaceFirst("(?i)^.*?(?:chapter|ch\\.?)\\s*\\d+(?:\\.\\d+)?\\s*[:\\-–—]?\\s*", "").trim();
                } else { ch.chapter = ""; ch.title = t; }
            } else if (mw) {
                ch.id = c.optString("id");
                if (!HEX24.matcher(ch.id).matches()) continue;
                String n = c.optString("chapter", "");
                try { double d = Double.parseDouble(n); ch.chapter = d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d); } catch (Exception e) { ch.chapter = n; }
                ch.title = c.optString("label", "").replaceFirst("(?i)^capitolo\\s*[\\d.]+\\s*[:\\-–—]?\\s*", "").trim();
                String d = c.optString("date");
                ch.at = d.length() == 10 ? isoTime(d + "T12:00:00") : 0;
                out.add(ch);
                continue;
            } else {
                ch.id = c.optString("chapter");
                if (!NUM.matcher(ch.id).matches()) continue;
                ch.chapter = ch.id;
                ch.title = c.optString("title", "").replaceFirst("(?i)^(chapter|episode)\\s*[\\d.]+\\s*[:\\-–—]?\\s*", "").trim();
            }
            ch.at = isoTime(c.optString("date"));
            out.add(ch);
        }
        // Both sites list the newest chapter first.
        java.util.Collections.reverse(out);
        return out;
    }

    /** Page images (manga sources) or paragraphs (novels). */
    public static List<String> pages(String src, String sid, String cid) throws Exception {
        if (WC.equals(src)) return pages(cid);
        List<String> out = new ArrayList<>();
        if (MR.equals(src)) { if (MR_CH.matcher(cid).matches()) out.add(cid); return out; }
        if (NB.equals(src)) {
            String slug = sid.substring(sid.indexOf('.') + 1);
            JSONArray a = Net.proxy("/nb/chapter/" + Net.enc(slug) + "/" + Net.enc(cid)).optJSONArray("paragraphs");
            if (a != null) for (int i = 0; i < a.length(); i++) { String p = a.optString(i).trim(); if (!p.isEmpty()) out.add(p); }
            return out;
        }
        if (MW.equals(src)) {
            JSONArray a = Net.proxy("/mw/chapter/" + sid.replace('.', '/') + "/" + Net.enc(cid)).optJSONArray("pages");
            if (a != null) for (int i = 0; i < a.length(); i++) { String u = a.optString(i); if (MW_IMG.matcher(u).matches()) out.add(u); }
            return out;
        }
        if (VX.equals(src)) {
            JSONArray a = Net.proxy("/vx/chapter/" + Net.enc(sid) + "/" + Net.enc(cid)).optJSONArray("pages");
            if (a != null) for (int i = 0; i < a.length(); i++) { String u = a.optString(i); if (VX_IMG.matcher(u).matches()) out.add(u); }
            return out;
        }
        JSONArray a = Net.proxy("/wt/chapter/" + Net.enc(sid) + "/" + Net.enc(cid)).optJSONArray("pages");
        if (a != null) for (int i = 0; i < a.length(); i++) { String u = a.optString(i); if (WT_IMG.matcher(u).matches()) out.add(u); }
        return out;
    }

    // ---------- Anime music: openings and endings from AnimeThemes.moe ----------
    public static final class Theme {
        public int al;
        public String slug, kind, title, artist, episodes, audio, video, show = "", cover = "";
        public boolean spoiler;
        public String key() { return al + ":" + slug; }
    }
    static final Pattern AT_MEDIA = Pattern.compile("^https://[av]\\.animethemes\\.moe/[\\w.~-]+\\.(ogg|webm)$");
    static final String AT_Q = "query($ids:[Int!]!){ found: filterAnimeByExternalSite(site: ANILIST, id: $ids) { resources: resourcesV2 { site externalId } animethemes: themes { type slug "
            + "song { title { romaji native } performances: staff { role as alias artist { name { main } } } } "
            + "animethemeentries: entries { episodes spoiler nsfw videos { nodes { link nc audio { link } } } } } } }";
    static final Map<Integer, List<Theme>> THEMES = new HashMap<>();

    public static List<Theme> themes(int anilistId) throws Exception {
        List<Integer> one = new ArrayList<>();
        one.add(anilistId);
        List<Theme> t = themes(one).get(anilistId);
        return t == null ? new ArrayList<>() : t;
    }

    /** Openings and endings for many shows at once (25 per request), remembered while the app runs. */
    public static Map<Integer, List<Theme>> themes(List<Integer> ids) throws Exception {
        List<Integer> want = new ArrayList<>();
        synchronized (THEMES) { for (Integer id : ids) if (!THEMES.containsKey(id) && !want.contains(id)) want.add(id); }
        for (int i = 0; i < want.size(); i += 25) {
            List<Integer> chunk = want.subList(i, Math.min(want.size(), i + 25));
            JSONArray arr = new JSONArray();
            for (Integer id : chunk) arr.put(id);
            JSONObject d = Net.graphql("https://graphql.animethemes.moe/", AT_Q, new JSONObject().put("ids", arr));
            Map<Integer, List<Theme>> got = new HashMap<>();
            for (Integer id : chunk) got.put(id, new ArrayList<>());
            JSONArray found = d.optJSONArray("found");
            if (found != null) for (int j = 0; j < found.length(); j++) {
                JSONObject a = found.getJSONObject(j);
                int al = 0;
                JSONArray nodes = a.optJSONArray("resources");
                if (nodes != null) for (int k = 0; k < nodes.length(); k++) if ("ANILIST".equals(nodes.getJSONObject(k).optString("site"))) al = nodes.getJSONObject(k).optInt("externalId");
                if (!chunk.contains(al)) continue;
                List<Theme> list = parseThemes(a);
                for (Theme t : list) t.al = al;
                got.put(al, list);
            }
            synchronized (THEMES) { THEMES.putAll(got); }
        }
        Map<Integer, List<Theme>> out = new HashMap<>();
        synchronized (THEMES) { for (Integer id : ids) { List<Theme> t = THEMES.get(id); out.put(id, t == null ? new ArrayList<>() : t); } }
        return out;
    }

    static List<Theme> parseThemes(JSONObject anime) {
        List<Theme> out = new ArrayList<>();
        JSONArray ts = anime.optJSONArray("animethemes");
        if (ts == null) return out;
        try {
        for (int i = 0; i < ts.length(); i++) {
            JSONObject th = ts.getJSONObject(i);
            JSONArray es = th.optJSONArray("animethemeentries");
            JSONObject e = null;
            if (es != null) for (int j = 0; j < es.length() && e == null; j++) if (!es.getJSONObject(j).optBoolean("nsfw")) e = es.getJSONObject(j);
            if (e == null) continue;
            JSONArray vs = e.optJSONObject("videos") == null ? null : e.optJSONObject("videos").optJSONArray("nodes");
            JSONObject v = null;
            if (vs != null) for (int j = 0; j < vs.length(); j++) {
                JSONObject x = vs.getJSONObject(j);
                if (!AT_MEDIA.matcher(x.optString("link")).matches()) continue;
                if (v == null || (x.optBoolean("nc") && !v.optBoolean("nc"))) v = x;
            }
            if (v == null) continue;
            Theme t = new Theme();
            t.slug = th.optString("slug");
            t.kind = th.optString("type");
            JSONObject song = th.optJSONObject("song");
            JSONObject title = song == null ? null : song.optJSONObject("title");
            t.title = title == null ? "" : title.optString("romaji", "");
            if ((t.title.isEmpty() || "null".equals(t.title)) && title != null) t.title = title.optString("native", "");
            if (t.title.isEmpty() || "null".equals(t.title)) t.title = "Untitled";
            Set<String> artists = new LinkedHashSet<>();
            JSONArray ps = song == null ? null : song.optJSONArray("performances");
            if (ps != null) for (int j = 0; j < ps.length(); j++) {
                JSONObject p = ps.getJSONObject(j);
                /* Singers only, without composers and the like. */
                if (!"Performance".equals(p.optString("role", "Performance"))) continue;
                String n = p.isNull("as") ? "" : p.optString("as");
                if (n.isEmpty() && !p.isNull("alias")) n = p.optString("alias");
                JSONObject ar = p.optJSONObject("artist");
                if (n.isEmpty() && ar != null && ar.optJSONObject("name") != null) n = ar.optJSONObject("name").optString("main");
                if (!n.isEmpty()) artists.add(n);
            }
            t.artist = android.text.TextUtils.join(", ", artists);
            t.episodes = e.isNull("episodes") ? "" : e.optString("episodes");
            t.spoiler = e.optBoolean("spoiler");
            t.video = v.optString("link");
            JSONObject au = v.optJSONObject("audio");
            t.audio = au != null && AT_MEDIA.matcher(au.optString("link")).matches() ? au.optString("link") : null;
            out.add(t);
        }
        } catch (Exception ignored) {}
        return out;
    }
}
