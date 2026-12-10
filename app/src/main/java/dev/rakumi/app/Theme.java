package dev.rakumi.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The app's look: light or dark (or follow the phone), colours, an anime wallpaper with blur and dim.
 * Same presets and the same theme codes (RKT1.…) as the website's Theme studio, so a theme moves between them.
 */
public final class Theme {
    private Theme() {}
    static SharedPreferences p;

    /** name → {bg, panel, accent, accent2, mode} */
    static final Map<String, String[]> PRESETS = new LinkedHashMap<>();
    static {
        PRESETS.put("midnight", new String[]{"07080d", "12141c", "ff4d6d", "a78bfa", "dark"});
        PRESETS.put("sakura", new String[]{"150a11", "23121c", "ff7eb6", "ffc2d9", "dark"});
        PRESETS.put("ocean", new String[]{"03101a", "0a1c2b", "22d3ee", "3b82f6", "dark"});
        PRESETS.put("forest", new String[]{"06110a", "0f2016", "34d399", "a3e635", "dark"});
        PRESETS.put("dusk", new String[]{"110a1c", "1d1330", "a78bfa", "f472b6", "dark"});
        PRESETS.put("ember", new String[]{"130806", "22110c", "fb923c", "f43f5e", "dark"});
        PRESETS.put("frost", new String[]{"080e18", "121b2b", "93c5fd", "e0f2fe", "dark"});
        PRESETS.put("neon", new String[]{"05040d", "100c20", "00f5d4", "f15bb5", "dark"});
        PRESETS.put("gold", new String[]{"0c0a05", "1a160c", "fbbf24", "f59e0b", "dark"});
        PRESETS.put("amoled", new String[]{"000000", "0b0b0d", "f43f5e", "fb7185", "dark"});
        PRESETS.put("daylight", new String[]{"f5f6fa", "ffffff", "ff4d6d", "8b5cf6", "light"});
        PRESETS.put("blossom", new String[]{"fff4f8", "ffffff", "e8559a", "f59ac4", "light"});
        PRESETS.put("mint", new String[]{"f1faf6", "ffffff", "0f9f74", "38bdf8", "light"});
        PRESETS.put("paper", new String[]{"f7f3ea", "fffdf8", "c2410c", "a16207", "light"});
    }
    static final String[] NAMES = {"Midnight", "Sakura", "Ocean", "Forest", "Dusk", "Ember", "Frost", "Neon", "Gold", "AMOLED black", "Daylight", "Blossom", "Mint", "Paper"};

    /** Any change to the look is noted for sync (so the newest theme wins on the website too). */
    static void init(Context c) { if (p == null) { p = c.getApplicationContext().getSharedPreferences("theme", Context.MODE_PRIVATE); p.registerOnSharedPreferenceChangeListener(WATCH); } }
    static final SharedPreferences.OnSharedPreferenceChangeListener WATCH = (sp, k) -> Sync.themeChanged();

    public static String get(String k, String def) { return p == null ? def : p.getString(k, def); }
    public static int getInt(String k, int def) { return p == null ? def : p.getInt(k, def); }
    public static void put(String k, String v) { p.edit().putString(k, v).apply(); }
    public static void putInt(String k, int v) { p.edit().putInt(k, v).apply(); }

    public static String mode() { return get("mode", "dark"); }
    public static String preset() { return get("preset", "midnight"); }
    public static String wallUrl() { return get("wallUrl", ""); }
    public static int blur() { return getInt("blur", 14); }
    public static int dim() { return getInt("dim", 70); }

    public static void preset(String name) {
        String[] v = PRESETS.get(name);
        if (v == null) return;
        p.edit().putString("preset", name).putString("bg", v[0]).putString("panel", v[1]).putString("accent", v[2]).putString("accent2", v[3]).putString("mode", v[4]).apply();
    }

    static boolean isLight(Context c) {
        String m = mode();
        if ("auto".equals(m)) return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO;
        return "light".equals(m);
    }

    static int hex(String h, int def) {
        try { return 0xFF000000 | Integer.parseInt(h.replace("#", ""), 16); } catch (Exception e) { return def; }
    }
    static double lum(int c) { return (0.2126 * ((c >> 16) & 255) + 0.7152 * ((c >> 8) & 255) + 0.0722 * (c & 255)) / 255.0; }
    /** a blended toward b by w (0..1). */
    static int mix(int a, int b, double w) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - w) + ((b >> 16) & 255) * w);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - w) + ((b >> 8) & 255) * w);
        int bl = (int) Math.round((a & 255) * (1 - w) + (b & 255) * w);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Fills Ui's palette from the saved theme. Called by Ui.init on every screen. */
    public static void apply(Activity a) {
        init(a);
        boolean light = isLight(a);
        int accent = hex(get("accent", "ff4d6d"), 0xFFFF4D6D), accent2 = hex(get("accent2", "a78bfa"), 0xFFA78BFA);
        int bg = hex(get("bg", "07080d"), 0xFF07080D), panel = hex(get("panel", "12141c"), 0xFF12141C);
        // A background that doesn't fit the mode is swapped for one that does (as on the website).
        if (light && lum(bg) < .5) { bg = mix(accent2, 0xFFFFFFFF, .94); panel = 0xFFFFFFFF; }
        if (!light && lum(bg) >= .5) { bg = 0xFF07080D; panel = 0xFF12141C; }
        Ui.LIGHT = light;
        Ui.BG = bg;
        Ui.ACCENT = accent;
        Ui.ACCENT2 = accent2;
        if (light) {
            Ui.SURFACE = panel;
            Ui.SURFACE2 = mix(panel, 0xFF141828, .06);
            Ui.LINE = mix(panel, 0xFF141828, .12);
            Ui.TEXT = 0xFF16171D; Ui.MUTED = 0xFF555B6B; Ui.FAINT = 0xFF868C9C;
        } else {
            Ui.SURFACE = mix(bg, panel, 1);
            Ui.SURFACE2 = mix(panel, 0xFFFFFFFF, .05);
            Ui.LINE = mix(panel, 0xFFFFFFFF, .12);
            Ui.TEXT = 0xFFF2F3F8; Ui.MUTED = 0xFFA3A8BF; Ui.FAINT = 0xFF6E7390;
        }
    }

    static String hex6(int c) { return String.format("%06x", c & 0xFFFFFF); }

    /** The theme in the website's shape (for theme codes, the in-app pages and your profile theme). */
    public static JSONObject site() {
        JSONObject o = new JSONObject();
        try {
            String wall = wallUrl();
            o.put("preset", PRESETS.containsKey(preset()) ? preset() : "custom").put("mode", mode())
                    .put("bg", hex6(Ui.LIGHT ? hex(get("bg", "f5f6fa"), 0) : Ui.BG)).put("panel", get("panel", "12141c")).put("accent2", get("accent2", "a78bfa"))
                    .put("wall", wall.isEmpty() ? "none" : "anime").put("wallUrl", wall).put("blur", blur()).put("dim", dim())
                    .put("fx", get("fx", "none")).put("gradient", true);
        } catch (Exception ignored) {}
        return o;
    }
    public static String accentHex() { return get("accent", "ff4d6d"); }

    /** "RKT1.<base64 json>": the website's Theme studio makes and reads the same codes. */
    public static String code() {
        try {
            JSONObject o = site().put("accent", accentHex());
            return "RKT1." + Base64.encodeToString(o.toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        } catch (Exception e) { return ""; }
    }

    static final java.util.regex.Pattern HEX = java.util.regex.Pattern.compile("^[0-9a-fA-F]{6}$");
    static final java.util.regex.Pattern ART = java.util.regex.Pattern.compile("^https://(s4\\.anilist\\.co|img\\.anili\\.st)/[\\w./%-]{1,200}$");

    /** Reads a theme code (or a profile theme); only known keys and safe values are kept. */
    public static boolean fromCode(String code) {
        try {
            String s = code == null ? "" : code.trim();
            if (!s.startsWith("RKT1.")) return false;
            return fromJson(new JSONObject(new String(Base64.decode(s.substring(5), Base64.DEFAULT), StandardCharsets.UTF_8)));
        } catch (Exception e) { return false; }
    }
    public static boolean fromJson(JSONObject x) {
        if (x == null) return false;
        SharedPreferences.Editor e = p.edit();
        for (String k : new String[]{"bg", "panel", "accent", "accent2"}) { String v = x.optString(k); if (HEX.matcher(v).matches()) e.putString(k, v.toLowerCase()); }
        String m = x.optString("mode");
        if (m.equals("dark") || m.equals("light") || m.equals("auto")) e.putString("mode", m);
        String w = x.optString("wallUrl");
        e.putString("wallUrl", ART.matcher(w).matches() && !"none".equals(x.optString("wall")) ? w : "");
        if (x.has("blur")) e.putInt("blur", Math.max(0, Math.min(40, x.optInt("blur"))));
        if (x.has("dim")) e.putInt("dim", Math.max(0, Math.min(95, x.optInt("dim"))));
        String fx = x.optString("fx");
        if (fx.matches("none|sakura|snow|stars|fireflies|bubbles")) e.putString("fx", fx);
        e.putString("preset", PRESETS.containsKey(x.optString("preset")) ? x.optString("preset") : "custom");
        e.apply();
        return true;
    }
}
