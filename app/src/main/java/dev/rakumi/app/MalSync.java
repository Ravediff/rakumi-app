package dev.rakumi.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * MyAnimeList sync, like the website's: every status or progress change in the library goes to MAL a few seconds
 * later (changes that could not be sent wait for the next try), connecting brings your MAL list here, and both lists
 * are compared every six hours (the newer side of each title wins; the first time, both sides are combined).
 * Sign-in happens in the browser: MAL sends you to rakumi.net, which hands the code back here (rakumi://mal).
 * MAL refuses apps' direct requests without a server, so calls go through Rakumi's proxy. Tokens stay on this phone.
 * Also sends your list numbers (days watched, mean score…) to your Rakumi profile when they change.
 */
public final class MalSync {
    private MalSync() {}
    static final String CLIENT_ID = "083c38ae5d15a6614600d82fa53a63db", BACK = "https://rakumi.net/other/settings";
    static SharedPreferences p;
    static boolean busy, syncing;
    static Context app;

    static void init(Context c) {
        if (p != null) return;
        app = c.getApplicationContext();
        p = c.getApplicationContext().getSharedPreferences("malsync", Context.MODE_PRIVATE);
        Net.MAIN.postDelayed(() -> {
            if (!on()) { statsLater(); return; }
            flush();
            if (System.currentTimeMillis() - p.getLong("pulled", 0) > 6 * 3600_000L) sync(false, null);
            statsLater();
        }, 8000);
    }

    public static boolean on() { return p != null && !p.getString("token", "").isEmpty(); }
    public static String name() { return p == null ? "" : p.getString("name", ""); }

    static String rnd(int n) {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(abc.charAt(r.nextInt(abc.length())));
        return b.toString();
    }

    /** Opens MAL's sign-in page in the browser. */
    public static void connect(Activity a) {
        String v = rnd(96), st = "app." + rnd(24);
        p.edit().putString("verifier", v).putString("state", st).apply();
        String url = "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=" + CLIENT_ID + "&code_challenge=" + v
                + "&code_challenge_method=plain&state=" + st + "&redirect_uri=" + Net.enc(BACK);
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { Ui.toast(a, "No browser found to sign in to MyAnimeList."); }
    }

    public static void disconnect() { p.edit().clear().apply(); }

    public interface Done { void run(String message); }

    /** Back from the browser with rakumi://mal?code=…&state=… */
    public static void finish(Uri u, Done done) {
        String code = u == null ? null : u.getQueryParameter("code"), st = u == null ? null : u.getQueryParameter("state");
        String want = p.getString("state", ""), v = p.getString("verifier", "");
        if (code == null || st == null || want.isEmpty() || !want.equals(st)) { done.run("Could not connect MyAnimeList. Try again."); return; }
        p.edit().remove("state").apply();
        Net.bg(() -> {
            token(new JSONObject().put("code", code).put("verifier", v).put("redirect", BACK));
            p.edit().putString("name", api(new JSONObject().put("op", "me")).optString("name")).apply();
            return 0;
        }, x -> sync(true, done), e -> done.run("Could not connect MyAnimeList. Try again."));
    }

    // ---------- Proxy calls (blocking: run on Net.IO) ----------
    static class AuthError extends Exception {}
    static class SkipError extends Exception {}

    static JSONObject post(String path, JSONObject body, String bearer) throws Exception {
        HttpURLConnection c = Net.open(Net.PROXY + path);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Origin", Net.SITE);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
        try {
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            if (code == 401) throw new AuthError();
            if (code == 400 || code == 404) throw new SkipError();
            if (code >= 400) throw new Exception("HTTP " + code);
            InputStream in = c.getInputStream();
            if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new java.util.zip.GZIPInputStream(in);
            return new JSONObject(new String(Net.read(in), StandardCharsets.UTF_8));
        } finally { c.disconnect(); }
    }

    static void token(JSONObject body) throws Exception {
        JSONObject d = post("/mal/token", body, null);
        String t = d.optString("access_token");
        if (t.isEmpty()) throw new AuthError();
        p.edit().putString("token", t).putString("refresh", d.optString("refresh_token", p.getString("refresh", "")))
                .putLong("exp", System.currentTimeMillis() + d.optLong("expires_in", 2592000) * 1000).apply();
    }

    static JSONObject api(JSONObject body) throws Exception {
        if (p.getLong("exp", 0) - System.currentTimeMillis() < 60_000) refresh();
        try { return post("/mal/api", body, p.getString("token", "")); }
        catch (AuthError e) { refresh(); return post("/mal/api", body, p.getString("token", "")); }
    }

    static void refresh() throws Exception {
        String r = p.getString("refresh", "");
        if (r.isEmpty()) throw new AuthError();
        token(new JSONObject().put("refresh", r));
    }

    static void lost() {
        disconnect();
        if (app != null) Ui.toast(app, "MyAnimeList disconnected. Connect again in Settings.");
    }

    // ---------- Sending changes ----------
    static final Runnable FLUSH = MalSync::flush;

    static Set<String> queue() { return new HashSet<>(p.getStringSet("q", new HashSet<>())); }

    /** A title changed in the library ("anime:123"): send it in a few seconds. */
    public static void push(String key) {
        if (!on()) return;
        Set<String> q = queue();
        q.add(key);
        p.edit().putStringSet("q", q).apply();
        Net.MAIN.removeCallbacks(FLUSH);
        Net.MAIN.postDelayed(FLUSH, 3000);
    }

    static void flush() {
        if (busy || !on()) return;
        List<JSONObject> items = new ArrayList<>();
        for (String k : queue()) {
            JSONObject x = Store.tracker.optJSONObject(k);
            try { items.add(x == null ? new JSONObject().put("key", k).put("gone", true) : new JSONObject(x.toString()).put("key", k)); } catch (Exception ignored) {}
        }
        if (items.isEmpty()) return;
        busy = true;
        Net.bg(() -> {
            List<String> sent = new ArrayList<>();
            Map<String, Integer> malIds = new HashMap<>();
            boolean auth = false;
            for (JSONObject x : items) {
                String k = x.optString("key");
                if (x.optBoolean("gone")) { sent.add(k); continue; }
                try {
                    int mal = malId(x);
                    if (mal > 0) { set(x, mal); malIds.put(k, mal); }
                    sent.add(k);
                } catch (SkipError e) { sent.add(k); }
                catch (AuthError e) { auth = true; break; }
                catch (Exception e) { break; }
            }
            return new Object[]{sent, malIds, auth};
        }, r -> {
            busy = false;
            @SuppressWarnings("unchecked") List<String> sent = (List<String>) r[0];
            @SuppressWarnings("unchecked") Map<String, Integer> ids = (Map<String, Integer>) r[1];
            if ((Boolean) r[2]) { lost(); return; }
            Set<String> q = queue();
            q.removeAll(sent);
            p.edit().putStringSet("q", q).apply();
            // Remember MAL ids without changing the title's date.
            boolean changed = false;
            for (Map.Entry<String, Integer> e : ids.entrySet()) {
                JSONObject t = Store.tracker.optJSONObject(e.getKey());
                if (t != null && t.optInt("mal") != e.getValue()) { try { t.put("mal", e.getValue()); changed = true; } catch (Exception ignored) {} }
            }
            if (changed) Store.save("tracker", Store.tracker);
        }, e -> busy = false);
    }

    static int malId(JSONObject x) throws Exception {
        if (x.optInt("mal") > 0) return x.optInt("mal");
        JSONObject d = Net.anilist("query($i:Int){Media(id:$i){idMal}}", new JSONObject().put("i", x.optInt("id")));
        JSONObject m = d.optJSONObject("Media");
        return m == null ? 0 : m.optInt("idMal");
    }

    static void set(JSONObject x, int mal) throws Exception {
        boolean manga = "manga".equals(x.optString("kind"));
        String s = x.optString("status", "planning");
        String status = "current".equals(s) ? (manga ? "reading" : "watching") : "completed".equals(s) || "repeating".equals(s) ? "completed"
                : "paused".equals(s) ? "on_hold" : "dropped".equals(s) ? "dropped" : manga ? "plan_to_read" : "plan_to_watch";
        api(new JSONObject().put("op", "set").put("kind", manga ? "manga" : "anime").put("id", mal).put("status", status)
                .put("n", x.optInt("progress")).put("score", x.optInt("rating")).put("re", "repeating".equals(s)));
    }

    // ---------- Bringing your MAL list here ----------
    /** Pulls both MAL lists, merges them into the library and sends back what is newer here. */
    public static void sync(boolean loud, Done done) {
        if (!on() || syncing) { if (done != null) done.run(null); return; }
        syncing = true;
        Set<String> known = new HashSet<>();
        Map<String, Integer> knownIds = new HashMap<>();
        for (Iterator<String> it = Store.tracker.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject t = Store.tracker.optJSONObject(k);
            if (t != null && t.optInt("mal") > 0) { known.add(t.optString("kind") + ":" + t.optInt("mal")); knownIds.put(t.optString("kind") + ":" + t.optInt("mal"), t.optInt("id")); }
        }
        Net.bg(() -> {
            List<JSONObject> out = new ArrayList<>();
            for (String kind : new String[]{"anime", "manga"}) {
                List<JSONObject> items = new ArrayList<>();
                for (int off = 0; off < 20000; off += 1000) {
                    JSONObject d = api(new JSONObject().put("op", "list").put("kind", kind).put("offset", off));
                    JSONArray a = d.optJSONArray("items");
                    for (int i = 0; a != null && i < a.length(); i++) items.add(a.getJSONObject(i));
                    if (!d.optBoolean("more")) break;
                }
                // MAL ids to AniList: titles already in the library are known, the rest are looked up 50 at a time.
                Map<Integer, JSONObject> media = new HashMap<>();
                List<Integer> need = new ArrayList<>();
                for (JSONObject i : items) if (!known.contains(kind + ":" + i.optInt("id"))) need.add(i.optInt("id"));
                for (int i = 0; i < need.size(); i += 50) {
                    JSONArray ids = new JSONArray();
                    for (int j = i; j < Math.min(need.size(), i + 50); j++) ids.put(need.get(j));
                    try {
                        JSONObject d = Net.anilist("query($ids:[Int],$t:MediaType){Page(perPage:50){media(idMal_in:$ids,type:$t){" + Media.FIELDS + "}}}",
                                new JSONObject().put("ids", ids).put("t", kind.toUpperCase()));
                        JSONArray ms = d.getJSONObject("Page").getJSONArray("media");
                        for (int j = 0; j < ms.length(); j++) media.put(ms.getJSONObject(j).optInt("idMal"), ms.getJSONObject(j));
                    } catch (Exception ignored) {}
                }
                for (JSONObject i : items) {
                    JSONObject m = media.get(i.optInt("id"));
                    int id = m != null ? m.optInt("id") : knownIds.containsKey(kind + ":" + i.optInt("id")) ? knownIds.get(kind + ":" + i.optInt("id")) : 0;
                    String s = i.optString("s"), st = "watching".equals(s) || "reading".equals(s) ? "current" : "completed".equals(s) ? "completed" : "on_hold".equals(s) ? "paused"
                            : "dropped".equals(s) ? "dropped" : s.startsWith("plan_to") ? "planning" : null;
                    if (id == 0 || st == null) continue;
                    out.add(new JSONObject().put("kind", kind).put("id", id).put("status", i.optBoolean("re") ? "repeating" : st).put("progress", i.optInt("n"))
                            .put("rating", i.optInt("sc")).put("at", i.optLong("at")).put("media", m == null ? JSONObject.NULL : Media.from(m).slim()));
                }
            }
            return out;
        }, remote -> {
            syncing = false;
            int got = merge(remote);
            flush();
            statsLater();
            if (done != null) done.run(got > 0 ? got + " titles updated from MyAnimeList" : "Your list is in sync with MyAnimeList");
        }, e -> {
            syncing = false;
            if (e instanceof AuthError) lost();
            if (done != null) done.run("Could not reach MyAnimeList. Try again later.");
        });
    }

    /** Same rules as the website. Titles are stamped now, so the cloud save keeps them. */
    static int merge(List<JSONObject> remote) {
        boolean first = p.getLong("pulled", 0) == 0;
        long now = System.currentTimeMillis();
        int got = 0;
        Set<String> there = new HashSet<>(), send = new HashSet<>();
        try {
            for (JSONObject r : remote) {
                String k = r.getString("kind") + ":" + r.getInt("id");
                there.add(k);
                JSONObject cur = Store.tracker.optJSONObject(k), m = r.optJSONObject("media");
                String rs = r.getString("status");
                int rp = r.optInt("progress"), rr = r.optInt("rating");
                if (first && cur != null) {
                    boolean newer = r.optLong("at") > cur.optLong("updatedAt");
                    String cs = cur.optString("status");
                    String st = cs.equals("repeating") || rs.equals("repeating") ? "repeating" : cs.equals("completed") || rs.equals("completed") ? "completed"
                            : cs.equals("current") || rs.equals("current") ? "current" : newer ? rs : cs;
                    int pr = Math.max(cur.optInt("progress"), rp), cr = cur.optInt("rating"), rating = newer ? (rr > 0 ? rr : cr) : (cr > 0 ? cr : rr);
                    if (!st.equals(cs) || pr != cur.optInt("progress") || rating != cr) {
                        cur.put("status", st).put("progress", pr).put("rating", rating).put("updatedAt", now);
                        got++;
                    }
                    if (!st.equals(rs) || pr != rp || (rating > 0 && rating != rr)) send.add(k);
                    continue;
                }
                if (cur == null || r.optLong("at") > cur.optLong("updatedAt")) {
                    if (cur != null && cur.optString("status").equals(rs) && cur.optInt("progress") == rp && (rr == 0 || cur.optInt("rating") == rr)) continue;
                    if (cur == null && m == null) continue;
                    JSONObject x = cur != null ? cur : new JSONObject(m.toString()).put("addedAt", now);
                    if (m != null) for (Iterator<String> it = m.keys(); it.hasNext(); ) { String f = it.next(); x.put(f, m.get(f)); }
                    x.put("status", rs).put("progress", rp).put("rating", rr > 0 ? rr : x.optInt("rating")).put("updatedAt", now);
                    Store.tracker.put(k, x);
                    got++;
                } else if (cur.optLong("updatedAt") > r.optLong("at") + 1000
                        && (!cur.optString("status").equals(rs) || cur.optInt("progress") != rp || (cur.optInt("rating") > 0 && cur.optInt("rating") != rr))) send.add(k);
            }
            if (first) for (Iterator<String> it = Store.tracker.keys(); it.hasNext(); ) { String k = it.next(); if (!there.contains(k)) send.add(k); }
        } catch (Exception ignored) {}
        Store.save("tracker", Store.tracker);
        Set<String> q = queue();
        q.addAll(send);
        p.edit().putStringSet("q", q).putLong("pulled", now).apply();
        return got;
    }

    // ---------- List numbers for the Rakumi profile ----------
    static final Runnable STATS = MalSync::sendStats;

    static void statsLater() { Net.MAIN.removeCallbacks(STATS); Net.MAIN.postDelayed(STATS, 20000); }

    static JSONObject side(String kind) throws Exception {
        int n = 0, c = 0, pl = 0, cm = 0, h = 0, d = 0, r = 0, scn = 0;
        long units = 0, min = 0, sc = 0;
        for (Iterator<String> it = Store.tracker.keys(); it.hasNext(); ) {
            JSONObject x = Store.tracker.optJSONObject(it.next());
            if (x == null || !kind.equals(x.optString("kind"))) continue;
            n++;
            String s = x.optString("status");
            switch (s) { case "current": c++; break; case "planning": pl++; break; case "completed": cm++; break; case "paused": h++; break; case "dropped": d++; break; case "repeating": r++; break; default: break; }
            if (!"planning".equals(s)) { int pr = Math.max(0, x.optInt("progress")); units += pr; int dur = x.optInt("dur"); min += (long) pr * (dur > 0 ? dur : 24); }
            if (x.optInt("rating") > 0) { sc += x.optInt("rating"); scn++; }
        }
        JSONObject o = new JSONObject().put("n", n).put("c", c).put("p", pl).put("cm", cm).put("h", h).put("d", d).put("r", r)
                .put("ms", scn > 0 ? Math.round(sc * 10.0 / scn) / 10.0 : 0);
        if ("anime".equals(kind)) o.put("ep", units).put("min", min); else o.put("ch", units);
        return o;
    }

    static void sendStats() {
        if (!Account.signedIn()) return;
        try {
            JSONObject body = new JSONObject().put("a", side("anime")).put("m", side("manga"));
            String s = body.toString();
            if (s.equals(p.getString("statsSent", ""))) return;
            Net.bg(() -> Account.call("me/stats", body, true), x -> p.edit().putString("statsSent", s).apply(), e -> {});
        } catch (Exception ignored) {}
    }
}
