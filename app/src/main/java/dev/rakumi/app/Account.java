package dev.rakumi.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Your Rakumi account in the app. Signing in happens on the website (Google doesn't allow its sign-in inside apps'
 * web views): the app makes a secret, sends only its hash to the site, and after you sign in there it trades the
 * secret for a session (the server keeps the hand-off for 10 minutes). The session is kept on this device.
 */
public final class Account {
    private Account() {}
    static SharedPreferences p;

    static void init(Context c) { if (p == null) p = c.getApplicationContext().getSharedPreferences("account", Context.MODE_PRIVATE); }

    public static String token() { return p == null ? "" : p.getString("token", ""); }
    public static JSONObject me() { try { return new JSONObject(p.getString("me", "")); } catch (Exception e) { return null; } }
    public static boolean signedIn() { return !token().isEmpty() && me() != null; }
    public static String name() { JSONObject m = me(); return m == null ? "" : m.optString("name"); }

    public static void set(String token, JSONObject me) { p.edit().putString("token", token).putString("me", me == null ? "" : me.toString()).apply(); }
    public static void setMe(JSONObject me) { if (me != null) p.edit().putString("me", me.toString()).apply(); }
    public static void forget() { p.edit().remove("token").remove("me").remove("verifier").apply(); }

    /** Step 1: open the website's sign-in page with the hash of a fresh secret. */
    public static void signIn(Activity a) {
        byte[] r = new byte[48];
        new SecureRandom().nextBytes(r);
        String verifier = Base64.encodeToString(r, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        p.edit().putString("verifier", verifier).putLong("verifierAt", System.currentTimeMillis()).apply();
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Net.SITE + "/other/applink.html?c=" + sha256(verifier))));
        } catch (Exception e) { Ui.toast(a, "No browser on this device."); }
    }

    /** Step 2: the site sent us back (rakumi://signed-in): trade the secret for a session. */
    public static void finish(Activity a, Runnable done) {
        String v = p.getString("verifier", "");
        if (v.isEmpty() || System.currentTimeMillis() - p.getLong("verifierAt", 0) > 600_000) { Ui.toast(a, "Sign-in took too long. Try again."); return; }
        Net.bg(() -> call("claim", new JSONObject().put("verifier", v), false), r -> {
            p.edit().remove("verifier").apply();
            set(r.optString("token"), r.optJSONObject("me"));
            Ui.toast(a, "Signed in as " + name());
            if (done != null) done.run();
        }, e -> Ui.toast(a, "Couldn't finish signing in. Try again."));
    }

    public static void signOut(Runnable done) {
        String t = token();
        forget();
        if (!t.isEmpty()) Net.bg(() -> { HttpURLConnection c = conn("logout", t); c.setRequestMethod("POST"); c.setDoOutput(true); try (OutputStream o = c.getOutputStream()) { o.write("{}".getBytes()); } c.getResponseCode(); c.disconnect(); return 0; }, x -> {}, e -> {});
        if (done != null) done.run();
    }

    static HttpURLConnection conn(String path, String token) throws Exception {
        HttpURLConnection c = Net.open(Net.PROXY + "/acct/" + path);
        c.setRequestProperty("Origin", Net.SITE);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Content-Type", "application/json");
        if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
        return c;
    }

    /** One call to the account server (blocking: run it with Net.bg). body == null means GET. */
    public static JSONObject call(String path, JSONObject body, boolean auth) throws Exception {
        HttpURLConnection c = conn(path, auth ? token() : "");
        try {
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            if (code == 401 && auth) forget();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null && "gzip".equalsIgnoreCase(c.getContentEncoding())) in = new java.util.zip.GZIPInputStream(in);
            String txt = in == null ? "{}" : new String(Net.read(in), StandardCharsets.UTF_8);
            if (code >= 400) throw new Exception(new JSONObject(txt).optString("error", "HTTP " + code));
            return new JSONObject(txt);
        } finally { c.disconnect(); }
    }

    /** "Watching Mob Psycho 100 · Episode 5" for friends (only when signed in; the server skips it if you turned sharing off). */
    public static void status(Media m, String kind, String e) {
        if (!signedIn() || m == null) return;
        try {
            JSONObject b = new JSONObject().put("k", kind).put("i", m.id).put("t", m.title).put("c", m.cover == null ? "" : m.cover);
            if (e != null && !e.isEmpty()) b.put("e", e);
            Net.bg(() -> call("status", b, true), x -> {}, err -> {});
        } catch (Exception ignored) {}
    }

    static String sha256(String s) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder b = new StringBuilder();
        for (byte x : h) b.append(String.format("%02x", x));
        return b.toString();
    }
}
