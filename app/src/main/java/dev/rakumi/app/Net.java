package dev.rakumi.app;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small HTTP helper: background threads for requests, results delivered on the main thread. */
public final class Net {
    private Net() {}

    public static final String SITE = BuildConfig.SITE;
    public static final String PROXY = BuildConfig.PROXY;
    public static final String AL = "https://graphql.anilist.co";
    static final String UA = "RakumiApp-Android/" + BuildConfig.VERSION_NAME;

    static final ExecutorService IO = Executors.newFixedThreadPool(4);
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Done<T> { void ok(T value); }
    public interface Fail { void err(Exception e); }
    interface Job<T> { T run() throws Exception; }

    /** Runs job off the main thread; ok / err come back on the main thread. */
    static <T> void bg(Job<T> job, Done<T> ok, Fail err) {
        IO.execute(() -> {
            try {
                T v = job.run();
                MAIN.post(() -> ok.ok(v));
            } catch (Exception e) {
                android.util.Log.w("Rakumi", "request failed", e);
                if (err != null) MAIN.post(() -> err.err(e));
            }
        });
    }

    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Encoding", "gzip");
        return c;
    }

    static InputStream body(HttpURLConnection c) throws IOException {
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("HTTP " + code);
        InputStream in = c.getInputStream();
        if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new java.util.zip.GZIPInputStream(in);
        return in;
    }

    public static byte[] bytes(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream in = body(c)) { return read(in); } finally { c.disconnect(); }
    }

    /** GET on Rakumi's own proxy (it only answers requests that say they come from the Rakumi site). */
    public static JSONObject proxy(String path) throws Exception {
        HttpURLConnection c = open(PROXY + path);
        c.setRequestProperty("Origin", SITE);
        c.setRequestProperty("Accept", "application/json");
        try (InputStream in = body(c)) {
            return new JSONObject(new String(read(in), StandardCharsets.UTF_8));
        } finally { c.disconnect(); }
    }

    /** AniList GraphQL query; returns the "data" object. */
    public static final String DISCORD = "https://discord.gg/RNv8xqyhFE", SUPPORT = "https://buymeacoffee.com/rakumi";

    public static JSONObject anilist(String query, JSONObject vars) throws Exception {
        // 18+ titles stay hidden unless turned on in Settings: every query says isAdult:false, dropped when it's on.
        if (Prefs.nsfw()) query = query.replaceAll("\\(\\s*isAdult:\\s*false\\s*\\)", "").replaceAll("isAdult:\\s*false", "");
        HttpURLConnection c = open(AL);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        JSONObject req = new JSONObject().put("query", query).put("variables", vars == null ? new JSONObject() : vars);
        try (OutputStream o = c.getOutputStream()) { o.write(req.toString().getBytes(StandardCharsets.UTF_8)); }
        try (InputStream in = body(c)) {
            JSONObject res = new JSONObject(new String(read(in), StandardCharsets.UTF_8));
            JSONArray errs = res.optJSONArray("errors");
            if (errs != null && errs.length() > 0 && res.isNull("data")) throw new IOException(errs.getJSONObject(0).optString("message"));
            return res.getJSONObject("data");
        } finally { c.disconnect(); }
    }

    /** POST a GraphQL query to another public API (AnimeThemes); returns "data". */
    public static JSONObject graphql(String url, String query, JSONObject vars) throws Exception {
        HttpURLConnection c = open(url);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        JSONObject req = new JSONObject().put("query", query).put("variables", vars);
        try (OutputStream o = c.getOutputStream()) { o.write(req.toString().getBytes(StandardCharsets.UTF_8)); }
        try (InputStream in = body(c)) {
            JSONObject res = new JSONObject(new String(read(in), StandardCharsets.UTF_8));
            return res.optJSONObject("data") == null ? new JSONObject() : res.getJSONObject("data");
        } finally { c.disconnect(); }
    }

    public static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }
}
