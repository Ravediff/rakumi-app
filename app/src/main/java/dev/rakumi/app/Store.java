package dev.rakumi.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Your library, kept on the device: tracker (status + progress), favourites, chapters finished,
 * where you stopped reading, and history. JSON in SharedPreferences, cached in memory.
 */
public final class Store {
    private Store() {}
    static SharedPreferences p;
    static JSONObject tracker, favs, chread, reading, wcmap, watch;
    static JSONArray history;

    public static final String[] STATUSES = {"current", "planning", "completed", "paused", "dropped"};

    public static void init(Context c) {
        if (p != null) return;
        p = c.getApplicationContext().getSharedPreferences("library", Context.MODE_PRIVATE);
        tracker = obj("tracker"); favs = obj("favs"); chread = obj("chread"); reading = obj("reading");
        wcmap = obj("wcmap2"); watch = obj("watch");
        try { history = new JSONArray(p.getString("history", "[]")); } catch (Exception e) { history = new JSONArray(); }
    }

    static JSONObject obj(String k) { try { return new JSONObject(p.getString(k, "{}")); } catch (Exception e) { return new JSONObject(); } }
    static void save(String k, Object v) { p.edit().putString(k, v.toString()).apply(); Sync.dirty(); if ("tracker".equals(k)) MalSync.statsLater(); }
    static String key(Media m) { return m.kind() + ":" + m.id; }
    static String key(String kind, int id) { return kind + ":" + id; }

    // ---------- Tracker ----------
    public static JSONObject track(String kind, int id) { return tracker.optJSONObject(key(kind, id)); }

    public static void setStatus(Media m, String status) {
        try {
            JSONObject t = track(m.kind(), m.id);
            if (t == null) t = m.slim().put("progress", 0).put("addedAt", now());
            t.put("status", status).put("updatedAt", now());
            int total = t.optInt("total");
            if ("completed".equals(status) && total > 0) t.put("progress", total);
            tracker.put(key(m), t);
            save("tracker", tracker);
            MalSync.push(key(m));
        } catch (Exception ignored) {}
    }

    public static void untrack(Media m) { tracker.remove(key(m)); save("tracker", tracker); }

    /** An episode or chapter was finished: moves progress forward and the status along with it. */
    public static void progress(Media m, int n) {
        try {
            JSONObject t = track(m.kind(), m.id);
            if (t != null && t.optInt("progress") >= n && !"planning".equals(t.optString("status"))) return;
            if (t == null) t = m.slim().put("addedAt", now());
            int total = m.manga ? m.chapters : m.episodes;
            if (total == 0) total = t.optInt("total");
            // Reaching the latest episode / chapter of a series that is still coming out keeps it in Watching / Reading.
            boolean ended = m.status.isEmpty() ? "FINISHED".equals(t.optString("mstatus")) || "CANCELLED".equals(t.optString("mstatus")) : m.ended();
            String st = total > 0 && n >= total && ended ? "completed" : "current";
            if (!m.status.isEmpty()) t.put("mstatus", m.status);
            t.put("progress", Math.max(n, t.optInt("progress"))).put("status", st).put("updatedAt", now());
            if (total > 0) t.put("total", total);
            tracker.put(key(m), t);
            save("tracker", tracker);
            MalSync.push(key(m));
        } catch (Exception ignored) {}
    }

    public static List<JSONObject> tracked(String kind, String status) {
        List<JSONObject> out = new ArrayList<>();
        for (Iterator<String> it = tracker.keys(); it.hasNext(); ) {
            JSONObject t = tracker.optJSONObject(it.next());
            if (t != null && kind.equals(t.optString("kind")) && (status == null || status.equals(t.optString("status")))) out.add(t);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.optLong("updatedAt"), a.optLong("updatedAt")));
        return out;
    }

    // ---------- Favourites ----------
    public static boolean fav(Media m) { return favs.has(key(m)); }
    public static boolean toggleFav(Media m) {
        try {
            boolean on = !favs.has(key(m));
            if (on) favs.put(key(m), m.slim().put("favAt", now())); else favs.remove(key(m));
            save("favs", favs);
            return on;
        } catch (Exception e) { return false; }
    }
    public static List<JSONObject> favs(String kind) {
        List<JSONObject> out = new ArrayList<>();
        for (Iterator<String> it = favs.keys(); it.hasNext(); ) {
            JSONObject f = favs.optJSONObject(it.next());
            if (f != null && (kind == null || kind.equals(f.optString("kind")))) out.add(f);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.optLong("favAt"), a.optLong("favAt")));
        return out;
    }

    // ---------- Chapters finished (reached the end), by chapter number ----------
    public static boolean chapterDone(int mangaId, String chapter) {
        JSONArray a = chread.optJSONArray(String.valueOf(mangaId));
        if (a == null) return false;
        // Finishing chapter 70 counts every chapter numbered below it as read too.
        double n = num(chapter), top = -1;
        for (int i = 0; i < a.length(); i++) {
            if (chapter.equals(a.optString(i))) return true;
            top = Math.max(top, num(a.optString(i)));
        }
        return n >= 0 && n <= top;
    }
    static double num(String s) {
        try { return s == null || s.isEmpty() ? -1 : Double.parseDouble(s); } catch (Exception e) { return -1; }
    }
    public static void chapterFinished(int mangaId, String chapter) {
        if (chapterDone(mangaId, chapter)) return;
        try {
            JSONArray a = chread.optJSONArray(String.valueOf(mangaId));
            if (a == null) { a = new JSONArray(); chread.put(String.valueOf(mangaId), a); }
            a.put(chapter);
            save("chread", chread);
        } catch (Exception ignored) {}
    }

    // ---------- Where you stopped reading ----------
    public static JSONObject reading(int id) { return reading.optJSONObject(String.valueOf(id)); }
    public static void saveReading(Media m, String src, String sid, String chapterId, String chapter) {
        try {
            reading.put(String.valueOf(m.id), m.slim().put("src", src).put("s", sid).put("chapterId", chapterId).put("chapter", chapter).put("updatedAt", now()));
            save("reading", reading);
        } catch (Exception ignored) {}
    }
    public static List<JSONObject> continueReading() {
        List<JSONObject> out = new ArrayList<>();
        for (Iterator<String> it = reading.keys(); it.hasNext(); ) out.add(reading.optJSONObject(it.next()));
        Collections.sort(out, (a, b) -> Long.compare(b.optLong("updatedAt"), a.optLong("updatedAt")));
        return out;
    }

    // ---------- Where you stopped watching (episode + seconds) ----------
    public static JSONObject watching(int id) { return watch.optJSONObject(String.valueOf(id)); }
    public static void saveWatching(Media m, int ep, double time, double dur) {
        try {
            watch.put(String.valueOf(m.id), m.slim().put("ep", ep).put("time", time).put("dur", dur).put("updatedAt", now()));
            save("watch", watch);
        } catch (Exception ignored) {}
    }
    public static List<JSONObject> continueWatching() {
        List<JSONObject> out = new ArrayList<>();
        for (Iterator<String> it = watch.keys(); it.hasNext(); ) out.add(watch.optJSONObject(it.next()));
        Collections.sort(out, (a, b) -> Long.compare(b.optLong("updatedAt"), a.optLong("updatedAt")));
        return out;
    }

    // ---------- AniList manga → WeebCentral series ----------
    public static String wcId(int id) { return wcmap.has(String.valueOf(id)) ? wcmap.optString(String.valueOf(id), "") : null; }
    /** Series id on another reading source ("" = not there), kept next to the WeebCentral ones. */
    public static String srcId(String src, int id) { String k = src + ":" + id; return wcmap.has(k) ? wcmap.optString(k, "") : null; }
    public static void srcId(String src, int id, String sid) { try { wcmap.put(src + ":" + id, sid == null ? "" : sid); save("wcmap2", wcmap); } catch (Exception ignored) {} }
    public static void wcId(int id, String sid) { try { wcmap.put(String.valueOf(id), sid == null ? "" : sid); save("wcmap2", wcmap); } catch (Exception ignored) {} }

    // ---------- History ----------
    public static void addHistory(Media m, String what) {
        try {
            JSONArray next = new JSONArray();
            JSONObject h = m.slim().put("what", what).put("at", now());
            // The episode or chapter as its own field too, as the website keeps it (for sync).
            if (what.startsWith("Episode ")) { try { h.put("ep", Integer.parseInt(what.substring(8).trim())); } catch (Exception e) { h.put("ep", what.substring(8).trim()); } }
            else if (what.startsWith("Chapter ")) h.put("chapter", what.substring(8).trim());
            next.put(h);
            // For Rewind: how long it ran and its genres, as the website keeps them.
            if (!m.manga) h.put("minutes", m.duration > 0 ? m.duration : 24);
            if (!m.genres.isEmpty()) h.put("genres", new JSONArray(m.genres));
            for (int i = 0; i < history.length() && next.length() < 1000; i++) {
                JSONObject o = history.getJSONObject(i);
                if (o.optInt("id") == m.id && o.optString("kind").equals(m.kind()) && o.optString("what").equals(what)) continue;   // seen again: one entry, the newest
                next.put(o);
            }
            history = next;
            save("history", history);
        } catch (Exception ignored) {}
    }

    /** Anything watched or read in that year. */
    static boolean anyIn(int year) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int i = 0; i < history.length(); i++) {
            JSONObject h = history.optJSONObject(i);
            if (h == null) continue;
            c.setTimeInMillis(h.optLong("at"));
            if (c.get(java.util.Calendar.YEAR) == year) return true;
        }
        return false;
    }

    static long now() { return System.currentTimeMillis(); }
}
