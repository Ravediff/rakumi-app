package dev.rakumi.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/** Rakumi Live: this week's new episodes on air 24/7, the same line-up and clock as rakumi.net/other/live.html,
 *  so the app and the website show the same episode at the same moment. */
public class LiveActivity extends Activity {
    static final int GAP = 30;   // seconds of "up next" between shows
    static final String Q = "query($from:Int,$to:Int,$page:Int){ Page(page:$page,perPage:50){ pageInfo{ hasNextPage } "
            + "airingSchedules(airingAt_greater:$from,airingAt_lesser:$to,sort:TIME){ episode airingAt media{ " + Media.FIELDS + " popularity isAdult } } } }";

    static final class Slot { Media m; int ep, len, start; }

    final List<Slot> lineup = new ArrayList<>();
    long dayStart;
    int cycle;
    String server = "", curKey = "";
    FrameLayout root, playerBox;
    WebView web;
    LinearLayout page, guide;
    TextView title, sub;
    View progress;
    FrameLayout progressTrack;
    View fullView;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        server = Servers.live(tried);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Music.playing()) Music.toggle();
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        ProgressBar pb = new ProgressBar(this);
        root.addView(pb, new FrameLayout.LayoutParams(Ui.dp(36), Ui.dp(36), Gravity.CENTER));
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        dayStart = c.getTimeInMillis() / 1000;
        Net.bg(this::fetch, ok -> { root.removeAllViews(); if (lineup.isEmpty()) empty("Nothing on the schedule right now."); else build(); },
                e -> { root.removeAllViews(); root.addView(Ui.retry(this, "Rakumi Live didn't load. Check your connection.", this::recreate), new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER)); });
    }

    /** The past seven days of episodes, same filter as the website. */
    Boolean fetch() throws Exception {
        List<Slot> out = new ArrayList<>();
        for (int pg = 1; pg <= 8; pg++) {
            JSONObject vars = new JSONObject().put("from", dayStart - 7 * 86400).put("to", dayStart).put("page", pg);
            JSONObject p = Net.anilist(Q, vars).getJSONObject("Page");
            JSONArray a = p.getJSONArray("airingSchedules");
            for (int i = 0; i < a.length(); i++) {
                JSONObject s = a.getJSONObject(i), mo = s.optJSONObject("media");
                if (mo == null || !"JP".equals(mo.optString("countryOfOrigin"))) continue;
                if (mo.optBoolean("isAdult") && !Prefs.nsfw()) continue;
                int dur = mo.optInt("duration", 24);
                if (dur == 0) dur = 24;
                String f = mo.optString("format");
                if (mo.optInt("popularity") < 4000 || dur < 15 || dur > 30 || !(f.equals("TV") || f.equals("TV_SHORT") || f.equals("ONA"))) continue;
                Slot x = new Slot();
                x.m = Media.from(mo); x.ep = s.optInt("episode", 1); x.len = dur * 60 + GAP;
                out.add(x);
            }
            if (!p.getJSONObject("pageInfo").optBoolean("hasNextPage")) break;
        }
        int at = 0;
        for (Slot x : out) { x.start = at; at += x.len; }
        lineup.clear(); lineup.addAll(out);
        cycle = at;
        return true;
    }

    static long now() { return System.currentTimeMillis() / 1000; }

    /** Index of the show on air at `sec`, and how far into it. */
    int[] onAt(long sec) {
        int into = (int) (((sec - dayStart) % cycle + cycle) % cycle);
        for (int i = 0; i < lineup.size(); i++) { Slot x = lineup.get(i); if (into >= x.start && into < x.start + x.len) return new int[]{i, into - x.start}; }
        return new int[]{0, 0};
    }

    void empty(String msg) {
        TextView t = Ui.text(this, msg, 15, Ui.MUTED, false);
        t.setGravity(Gravity.CENTER);
        root.addView(t, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
    }

    void build() {
        page = Ui.col(this);
        root.addView(page, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(8), Ui.dp(30), Ui.dp(16), Ui.dp(8));
        top.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, 0, v -> finish()), Ui.lp(Ui.dp(44), Ui.dp(44)));
        View dot = new View(this);
        dot.setBackground(Ui.round(0xFFFF3B3B, 6));
        top.addView(dot, Ui.lp(Ui.dp(11), Ui.dp(11), Ui.dp(6), 0, Ui.dp(10), 0));
        top.addView(Ui.heading(this, "Rakumi Live", 22));
        page.addView(top);

        playerBox = new FrameLayout(this);
        playerBox.setBackgroundColor(Color.BLACK);
        int w = Ui.screenW(this);
        page.addView(playerBox, new LinearLayout.LayoutParams(Ui.MATCH, Ui.wide(this) ? Math.round(Ui.screenH(this) * 0.55f) : w * 9 / 16));
        buildWeb();
        progressTrack = new FrameLayout(this);
        progressTrack.setBackgroundColor(Ui.LINE);
        progress = new View(this);
        progress.setBackgroundColor(0xFFFF3B3B);
        progressTrack.addView(progress, new FrameLayout.LayoutParams(0, Ui.MATCH));
        page.addView(progressTrack, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(3)));

        ScrollView sc = new ScrollView(this);
        LinearLayout info = Ui.col(this);
        info.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(28));
        sc.addView(info);
        Ui.padKeyboard(sc, false);
        page.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        LinearLayout row = Ui.row(this);
        TextView badge = Ui.text(this, "● LIVE", 11, Color.WHITE, true);
        badge.setBackground(Ui.round(0xFFFF3B3B, 6));
        badge.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(8), Ui.dp(4));
        row.addView(badge);
        sub = Ui.text(this, "", 13, Ui.MUTED, false);
        row.addView(sub, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(10), 0, 0, 0));
        info.addView(row);
        title = Ui.heading(this, "", 20);
        title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(8), 0, 0));
        info.addView(Ui.text(this, "This week's new episodes, on air 24/7. Everyone watches the same show at the same time, on the app and on rakumi.net.", 13, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
        LinearLayout btns = Ui.row(this);
        btns.addView(Ui.button(this, R.drawable.ic_play, "Back to live", true, v -> { curKey = ""; tick(); }), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        btns.addView(Ui.gap(this, 10));
        btns.addView(Ui.button(this, "Not playing?", false, v -> another()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        info.addView(btns, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(16), 0, 0));
        info.addView(Ui.button(this, R.drawable.ic_info, "Show details", false, v -> {
            Slot x = lineup.get(onAt(now())[0]);
            Ui.openDetails(this, x.m);
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        // Live chat: the same room as rakumi.net. Read every few seconds while this screen is open; post with your account.
        TextView ch = Ui.text(this, "CHAT", 12, Ui.ACCENT, true);
        ch.setLetterSpacing(0.1f);
        info.addView(ch, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), Ui.dp(24), 0, Ui.dp(8)));
        chat = new Chat(this, "", 0, null);
        info.addView(chat, Ui.lp(Ui.MATCH, Ui.WRAP));
        chat.start();
        TextView h = Ui.text(this, "UP NEXT", 12, Ui.ACCENT, true);
        h.setLetterSpacing(0.1f);
        info.addView(h, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), Ui.dp(24), 0, Ui.dp(6)));
        guide = Ui.col(this);
        info.addView(guide);
        Net.MAIN.removeCallbacks(ticker);
        Net.MAIN.post(ticker);
    }

    Chat chat;
    /** Players that didn't work here, since the screen opened. */
    final java.util.Set<String> tried = new java.util.HashSet<>();

    void buildWeb() {
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return r.isForMainFrame(); }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return AdBlock.check(r); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View v, CustomViewCallback cb) {
                fullView = v;
                root.addView(v, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                page.setVisibility(View.GONE);
            }
            @Override public void onHideCustomView() {
                if (fullView != null) root.removeView(fullView);
                fullView = null;
                page.setVisibility(View.VISIBLE);
            }
        });
        playerBox.addView(web, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    final Runnable ticker = new Runnable() { @Override public void run() { tick(); Net.MAIN.postDelayed(this, 1000); } };

    @Override protected void onResume() { super.onResume(); if (!lineup.isEmpty() && page != null) { curKey = ""; Net.MAIN.removeCallbacks(ticker); Net.MAIN.post(ticker); } if (web != null) web.onResume(); if (chat != null) chat.start(); }
    @Override protected void onPause() { super.onPause(); Net.MAIN.removeCallbacks(ticker); if (chat != null) chat.stop(); if (web != null) web.onPause(); Account.beatStop(); }
    @Override protected void onDestroy() { super.onDestroy(); Net.MAIN.removeCallbacks(ticker); if (chat != null) chat.stop(); if (web != null) { web.loadUrl("about:blank"); web.destroy(); } }
    @Override public void onBackPressed() { if (fullView != null) { onHideFull(); return; } super.onBackPressed(); }
    void onHideFull() { if (fullView != null) { root.removeView(fullView); fullView = null; page.setVisibility(View.VISIBLE); } }

    void tick() {
        if (page == null || lineup.isEmpty()) return;
        long n = now();
        int[] at = onAt(n);
        Slot x = lineup.get(at[0]);
        int off = at[1], showLen = x.len - GAP;
        String key = (n - off) + ":" + server;
        if (!key.equals(curKey)) { curKey = key; play(x, off); paintGuide(at[0], n - off); }
        if (off < showLen) { Account.server = server; Account.beat("live", x.m, String.valueOf(x.ep)); }
        progress.getLayoutParams().width = Math.round(progressTrack.getWidth() * Math.min(1f, off / (float) x.len));
        progress.requestLayout();
        sub.setText(off < showLen ? "EP " + x.ep + " · " + Music.time(off * 1000) + " / " + Music.time(showLen * 1000) : "Next show in " + Music.time((x.len - off) * 1000));
    }

    void play(Slot x, int off) {
        title.setText(x.m.title);
        // Coral jumps to the live point once it starts; the other two take a start time in their address.
        String src = Servers.url(server, x.m, x.ep, Prefs.audio(), off > 10 ? off : 0);
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{border:0;width:100%;height:100%}</style></head><body>"
                + "<iframe id=f src=\"" + WatchActivity.attr(src) + "\" allow=\"autoplay; fullscreen; picture-in-picture; encrypted-media\" allowfullscreen referrerpolicy=origin></iframe>"
                + "<script>var f=document.getElementById('f'),t0=Date.now(),at=" + off + ",done=" + (!"vidrift".equals(server) || off <= 10) + ";"
                + "addEventListener('message',function(e){if(done||e.source!==f.contentWindow)return;var d=e.data;if(typeof d==='string'){try{d=JSON.parse(d)}catch(x){return}}"
                + "if(d&&d.type==='vidrift:progress'){done=true;f.contentWindow.postMessage({type:'vidrift:resume',currentTime:at+(Date.now()-t0)/1000},'*')}});"
                + "f.addEventListener('load',function(){f.contentWindow.postMessage({type:'vidrift:get-state'},'*')});"
                + "</script></body></html>";
        web.loadDataWithBaseURL(Net.SITE + "/live", html, "text/html", "utf-8", null);
    }

    void another() {
        tried.add(server);
        Account.ev("fail", server);
        if (tried.size() >= Servers.LIVE.size()) { tried.clear(); tried.add(server); }
        server = Servers.live(tried);
        curKey = "";
        tick();
    }

    void paintGuide(int i, long began) {
        guide.removeAllViews();
        long at = began;
        DateFormat f = android.text.format.DateFormat.getTimeFormat(this);
        for (int k = 0; k < Math.min(12, lineup.size()); k++) {
            Slot x = lineup.get((i + k) % lineup.size());
            LinearLayout r = Ui.row(this);
            r.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            r.setFocusable(true); r.setClickable(true);
            r.setBackground(Ui.round(k == 0 ? 0x22FF3B3B : 0, 12));
            r.setOnClickListener(v -> Ui.openDetails(this, x.m));
            TextView tm = Ui.text(this, k == 0 ? "Now" : f.format(new Date(at * 1000)), 12, k == 0 ? 0xFFFF3B3B : Ui.MUTED, true);
            r.addView(tm, Ui.lp(Ui.dp(54), Ui.WRAP));
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(Ui.round(Ui.SURFACE, 6));
            img.setClipToOutline(true);
            Images.load(img, x.m.cover, Ui.dp(40));
            r.addView(img, Ui.lp(Ui.dp(40), Ui.dp(56)));
            LinearLayout tx = Ui.col(this);
            TextView t = Ui.text(this, x.m.title, 14, Ui.TEXT, true);
            t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t);
            tx.addView(Ui.text(this, "EP " + x.ep + " · " + (x.len - GAP) / 60 + " min", 12, Ui.FAINT, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            lp.setMargins(Ui.dp(12), 0, 0, 0);
            r.addView(tx, lp);
            guide.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
            at += x.len;
        }
    }
}
