package dev.rakumi.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The music player (anime openings and endings from AnimeThemes.moe), shared by every screen: one queue, shuffle,
 * repeat, and liked songs kept on the phone. Screens listen for changes to repaint their player bar.
 */
public final class Music {
    private Music() {}

    public static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

    static MediaPlayer mp;
    static final List<Api.Theme> queue = new ArrayList<>();
    static final List<Integer> order = new ArrayList<>();
    static int pos = -1, repeat = REPEAT_OFF;
    static boolean shuffle, prepared, wantPlay;
    static int knownDur;   // ms, read from the end of the Ogg file when the player can't tell
    static String source = "";
    static final List<Runnable> listeners = new ArrayList<>();
    static SharedPreferences p;

    static void init(Context c) {
        if (p != null) return;
        p = c.getApplicationContext().getSharedPreferences("music", Context.MODE_PRIVATE);
        cacheDir = new java.io.File(c.getCacheDir(), "music");
        if (!cacheDir.isDirectory() && !cacheDir.mkdirs()) cacheDir = null;
    }

    public static void listen(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }
    public static void unlisten(Runnable r) { listeners.remove(r); }
    static void changed() { for (Runnable r : new ArrayList<>(listeners)) r.run(); Net.MAIN.removeCallbacks(BEAT); Net.MAIN.post(BEAT); }
    /** Tells the team's Live view what is playing, once a minute while a song plays. */
    static final Runnable BEAT = new Runnable() {
        @Override public void run() {
            Api.Theme t = current();
            if (t == null || !playing()) { Account.beatStop(); return; }
            Account.beat("music", t.al, (t.show.isEmpty() ? "" : t.show + " · ") + t.title, t.cover, "");
            Net.MAIN.postDelayed(this, 60_000);
        }
    };

    public static Api.Theme current() { return pos >= 0 && pos < order.size() ? queue.get(order.get(pos)) : null; }
    public static boolean playing() { return mp != null && prepared && mp.isPlaying(); }
    public static boolean active() { return current() != null; }
    public static int position() {
        if (pendingSeek >= 0) return pendingSeek;
        try { return mp != null && prepared ? mp.getCurrentPosition() : 0; } catch (Exception e) { return 0; }
    }
    public static int duration() {
        int d = 0;
        try { d = mp != null && prepared ? mp.getDuration() : 0; } catch (Exception ignored) {}
        return d > 0 ? d : knownDur;
    }

    /** Streamed Ogg files don't say how long they are. Their last page does: samples played so far, at 48 kHz (Opus). */
    static int oggLength(String url) {
        try {
            java.net.HttpURLConnection c = Net.open(url);
            c.setRequestProperty("Range", "bytes=-65536");
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] b = Net.read(in);
                for (int i = b.length - 27; i >= 0; i--) {
                    if (b[i] == 'O' && b[i + 1] == 'g' && b[i + 2] == 'g' && b[i + 3] == 'S') {
                        long g = 0;
                        for (int k = 7; k >= 0; k--) g = (g << 8) | (b[i + 6 + k] & 0xFF);
                        return g > 0 && g < 48000L * 3600 ? (int) (g * 1000 / 48000) : 0;
                    }
                }
            } finally { c.disconnect(); }
        } catch (Exception ignored) {}
        return 0;
    }

    /** Plays a list from song `at`. `src` names the list, so its big play button can show pause. */
    public static void play(List<Api.Theme> list, int at, String src) {
        queue.clear(); queue.addAll(list);
        order.clear();
        for (int i = 0; i < queue.size(); i++) order.add(i);
        source = src == null ? "" : src;
        if (shuffle) reshuffle(at); else pos = at;
        start();
    }

    static void reshuffle(int first) {
        List<Integer> rest = new ArrayList<>();
        for (int i = 0; i < queue.size(); i++) if (i != first) rest.add(i);
        Collections.shuffle(rest, new Random());
        order.clear(); order.add(first); order.addAll(rest);
        pos = 0;
    }

    public static void setShuffle(boolean on) {
        shuffle = on;
        Api.Theme cur = current();
        if (cur != null) {
            int idx = queue.indexOf(cur);
            if (on) reshuffle(idx);
            else { order.clear(); for (int i = 0; i < queue.size(); i++) order.add(i); pos = idx; }
        }
        changed();
    }

    public static void cycleRepeat() { repeat = (repeat + 1) % 3; changed(); }

    static java.io.File cacheDir;
    static boolean seekable;
    static String localPath;
    static int pendingSeek = -1, gen;

    /** Songs are streamed so they start at once, and saved to the cache meanwhile: streamed Ogg can't seek, the saved copy can. */
    static void start() {
        Api.Theme t = current();
        if (t == null) return;
        int me = ++gen;
        wantPlay = true; knownDur = 0; localPath = null; pendingSeek = -1;
        // Ogg Opus plays on Android 10 and later; older phones get the sound of the WebM video instead (that one can seek).
        String url = Build.VERSION.SDK_INT >= 29 && t.audio != null ? t.audio : t.video;
        boolean ogg = url.endsWith(".ogg");
        java.io.File f = ogg && cacheDir != null ? new java.io.File(cacheDir, Integer.toHexString(url.hashCode()) + ".ogg") : null;
        if (f != null && f.length() > 0) { localPath = f.getPath(); seekable = true; begin(localPath, 0); }
        else {
            seekable = !ogg;
            begin(url, 0);
            if (ogg) Net.bg(() -> oggLength(url), ms -> { if (me == gen && knownDur == 0) { knownDur = ms; changed(); } }, e -> {});
            if (f != null) Net.bg(() -> save(url, f), ok -> {
                if (me != gen || !ok) return;
                localPath = f.getPath();
                if (pendingSeek >= 0) { int at = pendingSeek; pendingSeek = -1; begin(localPath, at); seekable = true; }
            }, e -> {});
        }
        remember(t);
        changed();
    }

    /** Opens `src` and starts it at `at` ms (if it should be playing). */
    static void begin(String src, int at) {
        release();
        mp = new MediaPlayer();
        prepared = false;
        mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        final MediaPlayer me = mp;
        try {
            mp.setDataSource(src);
            mp.setOnPreparedListener(m -> {
                if (m != mp) return;
                prepared = true;
                if (at > 0) m.seekTo(at);
                if (wantPlay) m.start();
                changed();
            });
            mp.setOnCompletionListener(m -> { if (m == mp) next(true); });
            mp.setOnErrorListener((m, w, e) -> { if (m == mp) { prepared = false; Net.MAIN.postDelayed(() -> { if (me == mp) next(true); }, 800); } return true; });
            mp.prepareAsync();
        } catch (Exception e) { Net.MAIN.postDelayed(() -> { if (me == mp) next(true); }, 800); }
    }

    /** Saves a song to the cache (keeps the 30 newest). */
    static boolean save(String url, java.io.File f) {
        try {
            java.io.File tmp = new java.io.File(f.getPath() + ".part");
            java.net.HttpURLConnection c = Net.open(url);
            try (java.io.InputStream in = c.getInputStream(); java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                long total = 0;
                for (int n; (n = in.read(buf)) > 0; ) { out.write(buf, 0, n); total += n; if (total > 40L * 1024 * 1024) return false; }
            } finally { c.disconnect(); }
            if (!tmp.renameTo(f)) return false;
            java.io.File[] all = cacheDir.listFiles();
            if (all != null && all.length > 30) {
                java.util.Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                for (int i = 0; i < all.length - 30; i++) if (!all[i].equals(f)) all[i].delete();
            }
            return true;
        } catch (Exception e) { return false; }
    }

    static void release() {
        if (mp == null) return;
        try { mp.reset(); mp.release(); } catch (Exception ignored) {}
        mp = null; prepared = false;
    }

    public static void toggle() {
        if (mp == null) { if (current() != null) start(); return; }
        if (!prepared) { wantPlay = !wantPlay; changed(); return; }
        if (mp.isPlaying()) mp.pause(); else mp.start();
        wantPlay = mp.isPlaying();
        changed();
    }

    public static void next(boolean auto) {
        if (current() == null) return;
        if (auto && repeat == REPEAT_ONE) { start(); return; }
        int n = pos + 1;
        if (n >= order.size()) { if (repeat != REPEAT_ALL) { if (mp != null && prepared) mp.pause(); wantPlay = false; changed(); return; } n = 0; }
        pos = n; start();
    }

    public static void prev() {
        if (current() == null) return;
        if (position() > 4000) { seek(0); return; }
        pos = Math.max(0, pos - 1); start();
    }

    public static void seek(int ms) {
        if (mp == null) return;
        if (seekable && prepared) mp.seekTo(ms);
        else if (localPath != null) { seekable = true; begin(localPath, ms); }
        else pendingSeek = ms;   // as soon as the song is saved
        changed();
    }

    public static void stop() {
        release();
        queue.clear(); order.clear(); pos = -1; source = "";
        changed();
    }

    // ---------- Liked songs and recently played (kept on the phone) ----------
    static JSONObject pack(Api.Theme t) {
        try {
            return new JSONObject().put("al", t.al).put("slug", t.slug).put("kind", t.kind).put("title", t.title).put("artist", t.artist)
                    .put("episodes", t.episodes).put("audio", t.audio == null ? "" : t.audio).put("video", t.video).put("show", t.show).put("cover", t.cover);
        } catch (Exception e) { return new JSONObject(); }
    }
    static Api.Theme unpack(JSONObject o) {
        Api.Theme t = new Api.Theme();
        t.al = o.optInt("al"); t.slug = o.optString("slug"); t.kind = o.optString("kind"); t.title = o.optString("title"); t.artist = o.optString("artist");
        t.episodes = o.optString("episodes"); t.audio = o.optString("audio"); t.video = o.optString("video"); t.show = o.optString("show"); t.cover = o.optString("cover");
        if (t.audio.isEmpty() || !Api.AT_MEDIA.matcher(t.audio).matches()) t.audio = null;
        return Api.AT_MEDIA.matcher(t.video).matches() && t.al > 0 ? t : null;
    }
    static List<Api.Theme> readList(String k) {
        List<Api.Theme> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(k, "[]"));
            for (int i = 0; i < a.length(); i++) { Api.Theme t = unpack(a.getJSONObject(i)); if (t != null) out.add(t); }
        } catch (Exception ignored) {}
        return out;
    }
    static void writeList(String k, List<Api.Theme> list, int max) {
        JSONArray a = new JSONArray();
        for (int i = 0; i < list.size() && i < max; i++) a.put(pack(list.get(i)));
        p.edit().putString(k, a.toString()).apply();
    }

    public static List<Api.Theme> liked() { return readList("liked"); }
    public static boolean isLiked(Api.Theme t) { for (Api.Theme x : liked()) if (x.key().equals(t.key())) return true; return false; }
    public static boolean toggleLike(Api.Theme t) {
        List<Api.Theme> l = liked();
        boolean was = false;
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).key().equals(t.key())) { l.remove(i); was = true; }
        if (!was) l.add(0, t);
        writeList("liked", l, 500);
        changed();
        return !was;
    }
    public static List<Api.Theme> recent() { return readList("recent"); }
    static void remember(Api.Theme t) {
        if (p == null) return;
        List<Api.Theme> l = recent();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).key().equals(t.key())) l.remove(i);
        l.add(0, t);
        writeList("recent", l, 50);
    }

    public static String time(int ms) { int s = Math.max(0, ms / 1000); return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60); }
}
