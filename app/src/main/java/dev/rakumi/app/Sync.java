package dev.rakumi.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps the app and the website on the same library when you're signed in: tracker, favourites, chapters read,
 * where you stopped reading and watching, history, and the theme. Uses the website's cloud save (the same copy the
 * site keeps) and merges item by item, the same way the site does: the newer copy of an item wins, an item only one
 * side has stays if it's newer than the last sync and goes if it's older (it was removed on the other side), and
 * the theme follows whichever side changed it last.
 */
public final class Sync {
    private Sync() {}
    static SharedPreferences p;
    static boolean busy, applying;
    static long checkedAt;
    /** Called on the main thread when the library or theme changed here because of a sync (themeChanged: redraw). */
    public interface Listener { void changed(boolean themeChanged); }
    static Listener listener;

    static void init(Context c) { if (p == null) p = c.getApplicationContext().getSharedPreferences("sync", Context.MODE_PRIVATE); }

    static final Runnable LATER = () -> run(false);
    /** Something in the library or theme changed on this device: upload it in a few seconds. */
    static void dirty() {
        if (applying || p == null || !Account.signedIn()) return;
        if (p.getLong("dirty", 0) == 0) p.edit().putLong("dirty", System.currentTimeMillis()).apply();
        Net.MAIN.removeCallbacks(LATER);
        Net.MAIN.postDelayed(LATER, 4000);
    }
    /** When the theme changes (Theme studio, a copied theme): note when, so the newest theme wins everywhere. */
    static void themeChanged() {
        if (applying || p == null) return;
        p.edit().putLong("themeAt", System.currentTimeMillis()).apply();
        dirty();
    }

    /** On app start and when you come back to it (at most every 20 seconds). */
    public static void check() {
        if (System.currentTimeMillis() - checkedAt < 20_000 && (p == null || p.getLong("dirty", 0) == 0)) return;
        run(false);
    }
    /** Right after signing in: everything from both sides is kept. */
    public static void first() { if (p != null) p.edit().putLong("at", 0).apply(); run(true); }

    static void run(boolean first) {
        if (busy || p == null || !Account.signedIn()) return;
        busy = true;
        checkedAt = System.currentTimeMillis();
        Net.bg(() -> Account.call("save", null, true), r -> {
            try { merge(r, first); } catch (Exception e) { android.util.Log.w("Rakumi", "sync failed", e); busy = false; }
        }, e -> busy = false);
    }

    static final String[] KEYS = {"tracker", "favs", "chread", "reading", "progress", "history"};

    /** On the main thread: merge, keep the result here, upload it if the cloud lacks anything. */
    static void merge(JSONObject r, boolean first) throws Exception {
        long cloudAt = r.optLong("at"), since = first ? 0 : p.getLong("at", 0);
        boolean dirty = first || p.getLong("dirty", 0) != 0;
        if (cloudAt != 0 && cloudAt == since && !dirty) { busy = false; return; }
        JSONObject cloud = r.optJSONObject("data");
        if (cloud == null) cloud = new JSONObject();
        Map<String, Object> local = localData();
        JSONObject out = new JSONObject(cloud.toString());
        boolean changedHere = false, themeHere = false;

        for (String k : KEYS) {
            Object a = local.get(k), b = parse(cloud.optString("rakumi:" + k, ""));
            Object m;
            if (b == null) m = a;
            else if (k.equals("history")) m = mergeHistory((JSONArray) a, (JSONArray) b, since);
            else if (k.equals("chread")) m = mergeChapters((JSONObject) a, (JSONObject) b);
            else m = mergeMap((JSONObject) a, (JSONObject) b, since, k);
            out.put("rakumi:" + k, m.toString());
            if (!m.toString().equals(a.toString())) { setLocal(k, m); changedHere = true; }
        }

        // Theme: inside the site's settings, with themeAt saying when it last changed.
        JSONObject set = parse(cloud.optString("rakumi:settings", "")) instanceof JSONObject ? (JSONObject) parse(cloud.optString("rakumi:settings", "")) : new JSONObject();
        long mine = p.getLong("themeAt", 0), theirs = set.optLong("themeAt", 0);
        if (mine > theirs || (first && theirs == 0)) {
            JSONObject th = set.optJSONObject("theme");
            if (th == null) th = new JSONObject();
            JSONObject app = Theme.site();
            for (Iterator<String> it = app.keys(); it.hasNext(); ) { String key = it.next(); th.put(key, app.get(key)); }
            set.put("theme", th).put("accent", Theme.accentHex()).put("themeAt", Math.max(mine, 1));
            out.put("rakumi:settings", set.toString());
        } else if (theirs > mine && set.optJSONObject("theme") != null) {
            JSONObject th = new JSONObject(set.optJSONObject("theme").toString());
            if (set.has("accent")) th.put("accent", set.optString("accent"));
            applying = true;
            try { Theme.fromJson(th); } finally { applying = false; }
            p.edit().putLong("themeAt", theirs).apply();
            themeHere = true;
        }

        final boolean changed = changedHere, themeNow = themeHere;
        boolean upload = cloudAt == 0 || !same(out, cloud);
        if (!upload) { finish(cloudAt, changed, themeNow); return; }
        JSONObject body = new JSONObject().put("data", out);
        Net.bg(() -> Account.call("save", body, true), x -> finish(x.optLong("at"), changed, themeNow), e -> busy = false);
    }

    static void finish(long at, boolean changed, boolean theme) {
        p.edit().putLong("at", at).putLong("dirty", 0).apply();
        busy = false;
        if ((changed || theme) && listener != null) listener.changed(theme);
    }

    static boolean same(JSONObject a, JSONObject b) {
        if (a.length() != b.length()) return false;
        for (Iterator<String> it = a.keys(); it.hasNext(); ) { String k = it.next(); if (!a.optString(k).equals(b.optString(k, null))) return false; }
        return true;
    }
    static Object parse(String s) {
        if (s == null || s.isEmpty()) return null;
        try { return s.trim().startsWith("[") ? new JSONArray(s) : new JSONObject(s); } catch (Exception e) { return null; }
    }

    // ---------- The app's library, in the website's shape ----------
    static Map<String, Object> localData() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tracker", new JSONObject(Store.tracker.toString()));
        m.put("favs", new JSONObject(Store.favs.toString()));
        m.put("chread", new JSONObject(Store.chread.toString()));
        m.put("reading", new JSONObject(Store.reading.toString()));
        // Where you stopped watching: the site keys it "anime:<id>" and calls the length "duration".
        JSONObject prog = new JSONObject();
        for (Iterator<String> it = Store.watch.keys(); it.hasNext(); ) {
            String id = it.next();
            JSONObject w = new JSONObject(Store.watch.optJSONObject(id).toString());
            w.put("id", Integer.parseInt(id)).put("duration", w.optDouble("dur", 0));
            prog.put("anime:" + id, w);
        }
        m.put("progress", prog);
        // History: the site has the episode or chapter as its own field.
        JSONArray h = new JSONArray();
        for (int i = 0; i < Store.history.length(); i++) {
            JSONObject x = new JSONObject(Store.history.getJSONObject(i).toString());
            String what = x.optString("what");
            if (!x.has("ep") && what.startsWith("Episode ")) { try { x.put("ep", Integer.parseInt(what.substring(8).trim())); } catch (Exception e) { x.put("ep", what.substring(8).trim()); } }
            if (!x.has("chapter") && what.startsWith("Chapter ")) x.put("chapter", what.substring(8).trim());
            h.put(x);
        }
        m.put("history", h);
        return m;
    }

    /** Writes a merged part back into the app's library (without counting it as a change made here). */
    static void setLocal(String k, Object v) throws Exception {
        applying = true;
        try {
            switch (k) {
                case "tracker": Store.tracker = (JSONObject) v; Store.save("tracker", v); break;
                case "favs": Store.favs = (JSONObject) v; Store.save("favs", v); break;
                case "chread": Store.chread = (JSONObject) v; Store.save("chread", v); break;
                case "reading": {
                    JSONObject o = (JSONObject) v;
                    for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                        String id = it.next(); JSONObject x = o.optJSONObject(id);
                        if (x != null) { if (!x.has("id")) try { x.put("id", Integer.parseInt(id)); } catch (Exception ignored) {} if (!x.has("kind")) x.put("kind", "manga"); }
                    }
                    Store.reading = o; Store.save("reading", o); break;
                }
                case "progress": {
                    JSONObject o = (JSONObject) v, w = new JSONObject();
                    for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                        String key = it.next(); JSONObject x = o.optJSONObject(key);
                        if (x == null || !key.startsWith("anime:")) continue;
                        x = new JSONObject(x.toString());
                        if (!x.has("dur")) x.put("dur", x.optDouble("duration", 0));
                        if (!x.has("kind")) x.put("kind", "anime");
                        w.put(key.substring(6), x);
                    }
                    Store.watch = w; Store.save("watch", w); break;
                }
                case "history": {
                    JSONArray a = (JSONArray) v, out = new JSONArray();
                    for (int i = 0; i < a.length(); i++) {
                        JSONObject x = new JSONObject(a.getJSONObject(i).toString());
                        if (!x.has("what")) x.put("what", x.has("chapter") ? "Chapter " + x.optString("chapter") : x.has("ep") ? "Episode " + x.opt("ep") : "");
                        out.put(x);
                    }
                    Store.history = out; Store.save("history", out); break;
                }
            }
        } finally { applying = false; }
    }

    // ---------- Merging (the same rules as the website) ----------
    static long ts(String kind, JSONObject x) {
        if (x == null) return 0;
        switch (kind) {
            case "tracker": return x.optLong("updatedAt", x.optLong("addedAt", 0));
            case "favs": return x.optLong("favAt", 0);
            default: return x.optLong("updatedAt", 0);
        }
    }
    static JSONObject mergeMap(JSONObject a, JSONObject b, long since, String kind) throws Exception {
        JSONObject out = new JSONObject();
        Set<String> keys = new HashSet<>();
        for (Iterator<String> it = a.keys(); it.hasNext(); ) keys.add(it.next());
        for (Iterator<String> it = b.keys(); it.hasNext(); ) keys.add(it.next());
        for (String k : keys) {
            JSONObject x = a.optJSONObject(k), y = b.optJSONObject(k);
            if (x != null && y != null) {
                // Same date on both sides: one side may only have added details (episode length, MAL id), so keep both sides' fields.
                long tx = ts(kind, x), ty = ts(kind, y);
                if (tx != ty) out.put(k, tx > ty ? x : y);
                else { JSONObject u = new JSONObject(y.toString()); for (Iterator<String> it = x.keys(); it.hasNext(); ) { String f = it.next(); u.put(f, x.get(f)); } out.put(k, u); }
            }
            else if (x != null) { if (since == 0 || ts(kind, x) > since) out.put(k, x); }
            else if (y != null) { if (since == 0 || ts(kind, y) > since) out.put(k, y); }
        }
        return out;
    }
    static JSONObject mergeChapters(JSONObject a, JSONObject b) throws Exception {
        JSONObject out = new JSONObject(b.toString());
        for (Iterator<String> it = a.keys(); it.hasNext(); ) {
            String id = it.next();
            Set<String> all = new java.util.LinkedHashSet<>();
            JSONArray x = b.optJSONArray(id), y = a.optJSONArray(id);
            if (x != null) for (int i = 0; i < x.length(); i++) all.add(x.optString(i));
            if (y != null) for (int i = 0; i < y.length(); i++) all.add(y.optString(i));
            out.put(id, new JSONArray(new ArrayList<>(all)));
        }
        return out;
    }
    static String hid(JSONObject h) { return h.optString("kind") + ":" + h.optInt("id") + ":" + h.optString("ep", "") + ":" + h.optString("chapter", ""); }
    static JSONArray mergeHistory(JSONArray a, JSONArray b, long since) throws Exception {
        Set<String> ka = new HashSet<>(), kb = new HashSet<>();
        for (int i = 0; i < a.length(); i++) ka.add(hid(a.getJSONObject(i)));
        for (int i = 0; i < b.length(); i++) kb.add(hid(b.getJSONObject(i)));
        Map<String, JSONObject> seen = new LinkedHashMap<>();
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) all.add(a.getJSONObject(i));
        for (int i = 0; i < b.length(); i++) all.add(b.getJSONObject(i));
        for (JSONObject h : all) {
            String k = hid(h);
            boolean both = ka.contains(k) && kb.contains(k);
            if (!both && since != 0 && h.optLong("at") <= since) continue;
            JSONObject cur = seen.get(k);
            if (cur == null || cur.optLong("at") < h.optLong("at")) seen.put(k, h);
        }
        List<JSONObject> list = new ArrayList<>(seen.values());
        java.util.Collections.sort(list, (x, y) -> Long.compare(y.optLong("at"), x.optLong("at")));
        JSONArray out = new JSONArray();
        for (int i = 0; i < list.size() && i < 1000; i++) out.put(list.get(i));
        return out;
    }
}
