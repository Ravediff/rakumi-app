package dev.rakumi.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * New-episode notifications: every few hours (with a network), asks AniList which episodes of the shows in your
 * Watching and Planning lists aired since the last check, and posts one notification per show for episodes past
 * your progress. Same data as the website's bell; nothing goes through Rakumi's server.
 * The same check also asks Rakumi for new forum replies to you, when you are signed in.
 */
public class EpisodeJob extends JobService {
    static final int JOB_ID = 4107;
    static final String CHANNEL = "episodes";
    static final String Q = "query($ids:[Int],$since:Int,$now:Int){ Page(perPage:50){ airingSchedules(mediaId_in:$ids,airingAt_greater:$since,airingAt_lesser:$now,sort:TIME_DESC){ episode airingAt media{ id isAdult title{ romaji english } } } } }";

    /** Starts (or stops) the periodic check to match the setting. Safe to call on every app start. */
    public static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        Prefs.init(c);
        if (!Prefs.epAlerts() && !Prefs.replyAlerts()) { js.cancel(JOB_ID); return; }
        if (js.getPendingJob(JOB_ID) != null) return;
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, EpisodeJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(3 * 3600_000L)
                .setPersisted(true)
                .build());
    }

    /** Android 13+ asks once before an app may notify: asked the first time there's something on your lists. */
    public static void askPermission(android.app.Activity a) {
        if (Build.VERSION.SDK_INT < 33 || !Prefs.epAlerts() || Prefs.p.getBoolean("notifAsked", false)) return;
        if (a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        if (Store.tracked("anime", "current").isEmpty()) return;
        Prefs.p.edit().putBoolean("notifAsked", true).apply();
        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 41);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try { check(getApplicationContext()); } catch (Exception e) { android.util.Log.w("Rakumi", "episode check", e); }
            try { replies(getApplicationContext()); } catch (Exception e) { android.util.Log.w("Rakumi", "reply check", e); }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }

    static void check(Context c) throws Exception {
        Prefs.init(c);
        Store.init(c);
        if (!Prefs.epAlerts()) return;
        long now = System.currentTimeMillis() / 1000;
        long since = Prefs.p.getLong("epCheckAt", 0);
        // First run: start from now, so installing the app doesn't post a week of old episodes.
        if (since == 0) { Prefs.p.edit().putLong("epCheckAt", now).apply(); return; }
        JSONArray ids = new JSONArray();
        Set<Integer> seen = new HashSet<>();
        for (String st : new String[]{"current", "planning"}) {
            List<JSONObject> l = Store.tracked("anime", st);
            for (JSONObject t : l) { int id = t.optInt("id"); if (id > 0 && id < 900000000 && seen.add(id) && ids.length() < 100) ids.put(id); }
        }
        if (ids.length() == 0) { Prefs.p.edit().putLong("epCheckAt", now).apply(); return; }
        JSONObject d = Net.anilist(Q, new JSONObject().put("ids", ids).put("since", Math.max(since, now - 2 * 86400)).put("now", now + 60));
        JSONObject pg = d.optJSONObject("Page");
        JSONArray list = pg == null ? null : pg.optJSONArray("airingSchedules");
        Prefs.p.edit().putLong("epCheckAt", now).apply();
        if (list == null || list.length() == 0) return;
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "New episodes", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("When a show on your Watching or Planning list gets a new episode.");
            nm.createNotificationChannel(ch);
        }
        Set<Integer> done = new HashSet<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject s = list.getJSONObject(i), m = s.optJSONObject("media");
            if (m == null || (m.optBoolean("isAdult") && !Prefs.nsfw())) continue;
            int id = m.optInt("id"), ep = s.optInt("episode");
            if (!done.add(id)) continue;  // newest first: one notification per show
            JSONObject t = Store.tracker.optJSONObject("anime:" + id);
            if (t != null && t.optInt("progress") >= ep) continue;
            JSONObject title = m.optJSONObject("title");
            String name = title == null ? "" : title.optString("english", "");
            if (name.isEmpty() || "null".equals(name)) name = title == null ? "New episode" : title.optString("romaji", "New episode");
            Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse("https://rakumi.net/other/watch.html?id=" + id + "&ep=" + ep), c, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_play).setContentTitle(name).setContentText("Episode " + ep + " is out")
                    .setContentIntent(pi).setAutoCancel(true).setWhen(s.optLong("airingAt") * 1000).setShowWhen(true);
            nm.notify(CHANNEL, id, b.build());
        }
    }

    /** Forum replies since the last check, one notification per thread. */
    static void replies(Context c) throws Exception {
        Account.init(c);
        if (!Prefs.replyAlerts() || !Account.signedIn()) return;
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        JSONObject d = Account.call("notes", null, true);
        JSONArray list = d.optJSONArray("notes");
        JSONObject users = d.optJSONObject("users");
        long last = Prefs.p.getLong("noteAt", 0), top = last;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (list == null || nm == null) return;
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("replies") == null) {
            NotificationChannel ch = new NotificationChannel("replies", "Forum replies", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("When someone replies to you in the forum.");
            nm.createNotificationChannel(ch);
        }
        Set<String> done = new HashSet<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject n = list.getJSONObject(i);
            long at = n.optLong("at");
            top = Math.max(top, at);
            String thread = n.optString("thread");
            if (at <= last || n.optInt("seen") == 1 || !done.add(thread)) continue;  // newest first
            JSONObject u = users == null ? null : users.optJSONObject(n.optString("by"));
            String who = u == null ? "Someone" : u.optString("name", "Someone");
            Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse("https://rakumi.net/other/forum.html?t=" + Uri.encode(thread)), c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, thread.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "replies") : new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_chat).setContentTitle(who + ("quote".equals(n.optString("kind")) ? " replied to you" : " replied to your thread")).setContentText(n.optString("title"))
                    .setContentIntent(pi).setAutoCancel(true).setWhen(at).setShowWhen(true);
            nm.notify("replies", thread.hashCode(), b.build());
        }
        Prefs.p.edit().putLong("noteAt", top).apply();
    }
}
