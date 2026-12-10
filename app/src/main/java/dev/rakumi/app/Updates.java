package dev.rakumi.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;

/**
 * Looks for a newer Rakumi on GitHub Releases and installs it. Android always shows its own "Update this
 * app?" screen, and only accepts the new APK if it is signed with the same key as the installed one.
 */
public final class Updates {
    private Updates() {}

    static final String LATEST = "https://api.github.com/repos/Ravediff/rakumi-app/releases/latest";
    static final long EVERY = 6L * 60 * 60 * 1000;
    static boolean busy;
    /** An update waiting for the "install unknown apps" permission: it continues when you come back. */
    static Release pending;

    static final class Release { String version, notes, apk; long size; }

    /** manual = from Settings: always checks, and says so when you're up to date. */
    public static void check(Activity a, boolean manual) {
        if (busy) return;
        long now = System.currentTimeMillis();
        if (!manual && now - Prefs.updateCheckedAt() < EVERY) return;
        Prefs.updateCheckedAt(now);
        if (manual) Ui.toast(a, "Checking for updates…");
        Net.bg(Updates::latest, r -> {
            if (a.isFinishing()) return;
            if (r == null || newer(r.version, BuildConfig.VERSION_NAME) <= 0) { if (manual) Ui.toast(a, "You have the latest version (" + BuildConfig.VERSION_NAME + ")."); return; }
            offer(a, r);
        }, e -> { if (manual && !a.isFinishing()) Ui.toast(a, "Couldn't check for updates. Check your connection."); });
    }

    static Release latest() throws Exception {
        HttpURLConnection c = Net.open(LATEST);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        JSONObject o;
        try (InputStream in = Net.body(c)) { o = new JSONObject(new String(Net.read(in), StandardCharsets.UTF_8)); } finally { c.disconnect(); }
        Release r = new Release();
        r.version = o.optString("tag_name").replaceFirst("^[vV]", "");
        r.notes = o.optString("body");
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) for (int i = 0; i < assets.length(); i++) {
            JSONObject x = assets.getJSONObject(i);
            String url = x.optString("browser_download_url");
            if (x.optString("name").endsWith(".apk") && url.startsWith("https://github.com/Ravediff/rakumi-app/releases/download/")) { r.apk = url; r.size = x.optLong("size"); break; }
        }
        return r.apk == null ? null : r;
    }

    /** >0 when a is a newer version than b ("1.10" > "1.9"). */
    static int newer(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0, q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (p != q) return p - q;
        }
        return 0;
    }

    /** Patch notes, shortened and without Markdown symbols. */
    static String plain(String md) {
        String s = md.replaceAll("(?m)^#+\\s*", "").replaceAll("\\*\\*", "").replaceAll("(?m)^\\s*[-*]\\s+", "• ").trim();
        int cut = s.indexOf("Install\n");
        if (cut > 0) s = s.substring(0, cut).trim();
        return s.length() > 1400 ? s.substring(0, 1400).trim() + "…" : s;
    }

    static void offer(Activity a, Release r) {
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Rakumi " + r.version + " is out")
                .setMessage(plain(r.notes))
                .setPositiveButton("Update now", (d, w) -> download(a, r))
                .setNegativeButton("Later", null)
                .show();
    }

    /** After an update (not a first install): this version's patch notes, once. */
    public static void whatsNew(Activity a) {
        String seen = Prefs.p.getString("seenVersion", "");
        // 1.5 and older didn't note the version: having checked for updates before means this is an update.
        if (seen.isEmpty() && Prefs.updateCheckedAt() > 0) seen = "older";
        Prefs.p.edit().putString("seenVersion", BuildConfig.VERSION_NAME).apply();
        if (seen.isEmpty() || seen.equals(BuildConfig.VERSION_NAME)) return;
        Net.bg(Updates::latest, r -> {
            if (a.isFinishing() || r == null || newer(r.version, BuildConfig.VERSION_NAME) != 0 || r.notes.isEmpty()) return;
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("What's new in Rakumi " + r.version)
                    .setMessage(plain(r.notes))
                    .setPositiveButton("Nice", null)
                    .setNeutralButton("Full notes", (d, w) -> SocialActivity.open(a, "whatsnew.html"))
                    .show();
        }, e -> {});
    }

    /** The Rakumi team's latest announcement (sent from the admin page), shown once. */
    public static void announcement(Activity a) {
        Net.bg(() -> Account.call("announce", null, false).optJSONObject("announce"), x -> {
            if (x == null || a.isFinishing()) return;
            long id = x.optLong("id");
            if (id <= Prefs.p.getLong("annSeen", 0) || x.optString("text").isEmpty()) return;
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("From the Rakumi team")
                    .setMessage(x.optString("text"))
                    .setPositiveButton("OK", (d, w) -> Prefs.p.edit().putLong("annSeen", id).apply())
                    .setOnCancelListener(d -> Prefs.p.edit().putLong("annSeen", id).apply())
                    .show();
        }, e -> {});
    }

    /** Called when the app comes back to the front: carries on with an update that was waiting for permission. */
    public static void resume(Activity a) {
        if (pending == null || busy) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) return;
        Release r = pending;
        pending = null;
        download(a, r);
    }

    static void download(Activity a, Release r) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Allow Rakumi to update itself")
                    .setMessage("Android needs your OK once: turn on \"Allow from this source\" for Rakumi, then come back. The update continues by itself.")
                    .setPositiveButton("Open settings", (d, w) -> {
                        try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); }
                        catch (Exception e) { Ui.toast(a, "Open Settings → Apps → Rakumi → Install unknown apps."); }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            pending = r;
            return;
        }
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(24), Ui.dp(16), Ui.dp(24), Ui.dp(8));
        TextView label = Ui.text(a, "Downloading…", 14, Ui.MUTED, false);
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        box.addView(label);
        box.addView(bar, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(12), 0, 0));
        AlertDialog dlg = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Updating Rakumi").setView(box).setCancelable(false).show();
        busy = true;
        File f = new File(a.getCacheDir(), "update.apk");
        Net.bg(() -> {
            HttpURLConnection c = Net.open(r.apk);
            c.setReadTimeout(60000);
            long total = r.size > 0 ? r.size : c.getContentLengthLong(), got = 0;
            try (InputStream in = Net.body(c); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int n, last = -1;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    got += n;
                    int pct = total > 0 ? (int) (got * 100 / total) : 0;
                    if (pct != last) { last = pct; int p = pct; Net.MAIN.post(() -> bar.setProgress(p)); }
                }
            } finally { c.disconnect(); }
            if (r.size > 0 && f.length() != r.size) throw new IOException("Download incomplete");
            install(a, f);
            return true;
        }, ok -> { busy = false; dlg.dismiss(); }, e -> {
            busy = false; dlg.dismiss();
            Ui.toast(a, "The update didn't download. Try again later.");
        });
    }

    /** Hands the APK to Android's installer; UpdateReceiver shows Android's confirmation screen. */
    static void install(Activity a, File apk) throws IOException {
        PackageInstaller pi = a.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(a.getPackageName());
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("rakumi.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent done = PendingIntent.getBroadcast(a, id, new Intent(a, UpdateReceiver.class).setPackage(a.getPackageName()), flags);
            s.commit(done.getIntentSender());
        }
    }
}
