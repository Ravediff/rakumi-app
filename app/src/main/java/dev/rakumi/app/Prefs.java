package dev.rakumi.app;

import android.content.Context;
import android.content.SharedPreferences;

/** App settings. */
public final class Prefs {
    private Prefs() {}
    static SharedPreferences p;

    public static void init(Context c) { if (p == null) p = c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE); }

    public static boolean englishTitles() { return p == null || p.getBoolean("englishTitles", true); }
    public static void englishTitles(boolean v) { p.edit().putBoolean("englishTitles", v).apply(); }

    /** "ja" (subtitles) or "en" (English dub). */
    public static String audio() { return p.getString("audio", "ja"); }
    public static void audio(String v) { p.edit().putString("audio", v).apply(); }

    /** Subtitle language the player starts with ("" = off): Italian on Italian phones, English elsewhere. */
    public static String sub() { return p.getString("sub", "it".equals(java.util.Locale.getDefault().getLanguage()) ? "it" : "en"); }
    public static void sub(String v) { p.edit().putString("sub", v).apply(); }

    /** Chapter language: "it" (MangaWorld first) or "en". Italian on Italian phones. */
    public static String readLang() { return p.getString("readLang", "it".equals(java.util.Locale.getDefault().getLanguage()) ? "it" : "en"); }
    public static void readLang(String v) { p.edit().putString("readLang", v).apply(); }

    /** "strip" (long strip) or "page" (one page at a time). */
    public static String readMode() { return p.getString("readMode", "strip"); }
    public static void readMode(String v) { p.edit().putString("readMode", v).apply(); }

    /** Right-to-left page turns in page mode. */
    public static boolean rtl() { return p.getBoolean("rtl", false); }
    public static void rtl(boolean v) { p.edit().putBoolean("rtl", v).apply(); }

    /** Show adult (18+) titles. Off unless the person says they're 18 or older. */
    public static boolean nsfw() { return p != null && p.getBoolean("nsfw", false); }
    public static void nsfw(boolean v) { p.edit().putBoolean("nsfw", v).apply(); }

    /** Light novel text size (sp). */
    public static int novelSize() { return p.getInt("novelSize", 18); }
    public static void novelSize(int v) { p.edit().putInt("novelSize", v).apply(); }

    /** Block ads and trackers in the players, Live and MangaRead pages. */
    public static boolean adBlock() { return p == null || p.getBoolean("adBlock", true); }
    public static void adBlock(boolean v) { p.edit().putBoolean("adBlock", v).apply(); }
    /** New-episode notifications for shows on your lists (see EpisodeJob). */
    public static boolean epAlerts() { return p == null || p.getBoolean("epAlerts", true); }
    public static void epAlerts(boolean v) { p.edit().putBoolean("epAlerts", v).apply(); }
    /** Notifications for replies in the forum (see EpisodeJob). */
    public static boolean replyAlerts() { return p == null || p.getBoolean("replyAlerts", true); }
    public static void replyAlerts(boolean v) { p.edit().putBoolean("replyAlerts", v).apply(); }
    public static boolean heroTrailers() { return p == null || p.getBoolean("heroTrailers", true); }
    public static void heroTrailers(boolean v) { p.edit().putBoolean("heroTrailers", v).apply(); }

    public static boolean autoFailover() { return p.getBoolean("autoFailover", true); }
    public static void autoFailover(boolean v) { p.edit().putBoolean("autoFailover", v).apply(); }

    /** First server. Italian subtitles only exist on Coral (vidrift), so it comes first when subtitles are Italian. */
    public static String server() { return p.getString("server", "it".equals(sub()) ? "vidrift" : Servers.ORDER[0]); }
    public static void server(String v) { p.edit().putString("server", v).apply(); }

    /** When the app last asked GitHub for a newer version (ms). */
    public static long updateCheckedAt() { return p.getLong("updateCheckedAt", 0); }
    public static void updateCheckedAt(long v) { p.edit().putLong("updateCheckedAt", v).apply(); }
}
