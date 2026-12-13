package dev.rakumi.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/**
 * Episode player. The video itself comes from the embed servers, so it plays in a WebView; everything
 * around it (servers, episodes, tracking, failover) is native.
 */
public class WatchActivity extends Activity {

    static Media media;

    Media m;
    int ep;
    /** A moment to start at (seconds), from a shared link; and where the video is now. */
    int jumpTo;
    double nowSec;
    String server;
    /* Italian dub (AnimeUnion's files, played in a plain <video> inside the same WebView). */
    boolean itMode;
    int loadSeq;
    final Set<String> tried = new HashSet<>();
    boolean alive, marked, logged;
    long lastSave, playStart;
    double playedSec;

    FrameLayout root, playerBox;
    WebView web;
    ScrollView below;
    TextView titleView, hint, prevBtn, nextBtn;
    LinearLayout serverRow;
    View customView;
    WebChromeClient.CustomViewCallback customCb;

    final Runnable watchdog = () -> { if (!alive) failover(); };
    final Runnable ticker = new Runnable() {
        @Override public void run() {
            // Backup servers send no progress: count time on screen instead, and call it watched at 70%.
            if (playStart > 0 && !isControl()) Account.server = server; Account.beat("anime", m, String.valueOf(ep));
            if (!isControl() && playStart > 0 && !marked && m.duration > 0) {
                double sec = playedSec + (System.currentTimeMillis() - playStart) / 1000.0;
                if (sec > m.duration * 60 * 0.7) markWatched();
            }
            Net.MAIN.postDelayed(this, 15000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        m = media;
        if (m == null) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Music.playing()) Music.toggle();   // an episode and a song at once is no fun
        ep = Math.max(1, getIntent().getIntExtra("ep", 1));
        jumpTo = Math.max(0, getIntent().getIntExtra("t", 0));
        // A shared moment starts on Vidrift, the player that can jump to a moment.
        server = jumpTo > 0 ? "vidrift" : Prefs.server();

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout page = Ui.col(this);
        root.addView(page, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        playerBox = new FrameLayout(this);
        playerBox.setBackgroundColor(Color.BLACK);
        page.addView(playerBox, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        buildWeb();

        below = new ScrollView(this);
        info = Ui.col(this);
        info.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(24));
        below.addView(info);
        page.addView(below, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));

        titleView = Ui.heading(this, "", 22);
        info.addView(titleView);
        TextView show = Ui.text(this, m.title, 14, Ui.MUTED, false);
        show.setMaxLines(2);
        info.addView(show, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
        LinearLayout nav = Ui.row(this);
        prevBtn = Ui.button(this, R.drawable.ic_prev, "Previous", false, v -> go(ep - 1));
        nextBtn = Ui.button(this, R.drawable.ic_next, "Next episode", true, v -> go(ep + 1));
        nav.addView(prevBtn, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        nav.addView(nextBtn, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) nextBtn.getLayoutParams()).setMargins(Ui.dp(10), 0, 0, 0);
        info.addView(nav, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(16), 0, 0));
        info.addView(Ui.button(this, R.drawable.ic_info, "Episodes and details", false, v -> finish()), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        info.addView(Ui.button(this, R.drawable.ic_send, "Send to a friend", false, v -> send()), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        info.addView(Ui.text(this, "Tip: turn your phone sideways for full screen.", 12, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(12), 0, 0));

        // Server and audio: two dropdowns side by side, like on the website.
        serverRow = Ui.row(this);
        info.addView(serverRow, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(22), 0, 0));
        hint = Ui.text(this, "", 13, Ui.MUTED, false);
        info.addView(hint, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        info.addView(Ui.text(this, "If a server doesn't play, pick another one.", 12, Ui.FAINT, false),
                Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));

        // Episode comments, the same ones as under the episode on rakumi.net (The Anime Community). Loaded on tap.
        talkBtn = Ui.button(this, R.drawable.ic_chat, "Episode comments", false, v -> { talkOpen = !talkOpen; talk(); });
        info.addView(talkBtn, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(22), 0, 0));

        setContentView(root);
        Ui.pad(below, true, false, true, true);
        Ui.onBars(playerBox, b -> { boolean ch = b[1] != sys[1]; sys = b; if (ch) fit(getResources().getConfiguration()); });
        fit(getResources().getConfiguration());
        load(false);
        Net.MAIN.postDelayed(ticker, 15000);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    LinearLayout info;
    TextView talkBtn;
    WebView talkWeb;
    boolean talkOpen;
    int talkFor = -1;

    static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    /** Shows or hides the comments for this episode (the embed loads only when opened, and again when the episode changes). */
    @SuppressLint("SetJavaScriptEnabled")
    void talk() {
        talkBtn.setText(talkOpen ? "Hide comments" : "Episode comments");
        if (!talkOpen) { if (talkWeb != null) talkWeb.setVisibility(View.GONE); return; }
        if (talkWeb == null) {
            talkWeb = new WebView(this);
            talkWeb.setBackgroundColor(Ui.BG);
            WebSettings s = talkWeb.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setSupportMultipleWindows(false);
            talkWeb.setWebViewClient(new WebViewClient() {
                // Links (profiles, signing in to comment) open in the browser.
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    if (!r.isForMainFrame()) return false;
                    try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) {}
                    return true;
                }
            });
            // Scrolls inside itself instead of moving the page around it.
            talkWeb.setOnTouchListener((v, e) -> { v.getParent().requestDisallowInterceptTouchEvent(e.getAction() != android.view.MotionEvent.ACTION_UP && e.getAction() != android.view.MotionEvent.ACTION_CANCEL); return false; });
            info.addView(talkWeb, Ui.lp(Ui.MATCH, Ui.dp(560), 0, Ui.dp(12), 0, 0));
        }
        talkWeb.setVisibility(View.VISIBLE);
        if (talkFor == ep) return;
        talkFor = ep;
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>body{margin:0;background:" + hex(Ui.BG) + ";color:" + hex(Ui.TEXT) + ";font-family:sans-serif}</style></head><body>"
                + "<div id='anime-community-comment-section'></div><script>window.theAnimeCommunityConfig={AniList_ID:'" + m.id + "',episodeChapterNumber:'" + ep
                + "',mediaType:'anime',removeBorder:'true',colorScheme:{primaryColor:'" + hex(Ui.ACCENT) + "',backgroundColor:'" + hex(Ui.BG) + "',dropDownTextColor:'" + hex(Ui.TEXT)
                + "',strongTextColor:'" + hex(Ui.TEXT) + "',primaryTextColor:'" + hex(Ui.TEXT) + "',secondaryTextColor:'" + hex(Ui.MUTED) + "',iconColor:'" + hex(Ui.MUTED)
                + "',accentColor:'rgba(255,255,255,0.08)'}};</script><script src='https://theanimecommunity.com/embed.js' defer></script></body></html>";
        talkWeb.loadDataWithBaseURL(Net.SITE + "/other/watch.html", html, "text/html", "utf-8", null);
    }

    void buildWeb() {
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);   // pop-up ads go nowhere
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
        web.addJavascriptInterface(new Bridge(), "RakumiPlayer");
        web.setWebViewClient(new WebViewClient() {
            // The wrapper page never navigates away; embeds that try to redirect the top page are ignored.
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return r.isForMainFrame(); }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return AdBlock.check(r); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view; customCb = cb;
                root.addView(view, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                immersive(true);
                if (!Ui.isTv()) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }
            @Override public void onHideCustomView() { exitFullscreen(); }
        });
        playerBox.addView(web, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    void exitFullscreen() {
        if (customView == null) return;
        root.removeView(customView);
        customView = null;
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        immersive(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
    }

    /** Portrait: a 16:9 player with the controls under it. Landscape or TV: the player fills the screen. */
    int[] sys = new int[4];

    void fit(Configuration c) {
        boolean full = Ui.isTv() || c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        int w = getResources().getDisplayMetrics().widthPixels;
        // Portrait: the video starts under the status bar (or camera). Landscape: edge to edge.
        int top = full ? 0 : sys[1];
        playerBox.setPadding(0, top, 0, 0);
        playerBox.getLayoutParams().height = full && !Ui.isTv() ? Ui.MATCH : Math.round(w * 9 / 16f) + top;
        if (Ui.isTv()) playerBox.getLayoutParams().height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.72f);
        playerBox.requestLayout();
        below.setVisibility(full && !Ui.isTv() ? View.GONE : View.VISIBLE);
        immersive(full && !Ui.isTv());
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        fit(c);
    }

    void immersive(boolean on) { Ui.immersive(this, on); }

    boolean isControl() { return itMode || "vidrift".equals(server); }
    static boolean wantIt() { return "it".equals(Prefs.audio()); }
    static String audioLabel() { String a = Prefs.audio(); return "en".equals(a) ? "English dub" : "it".equals(a) ? "Italiano" : "Japanese · subtitles"; }
    int total() { return m.available() > 0 ? m.available() : Integer.MAX_VALUE; }

    void paint() {
        titleView.setText("Episode " + ep);
        prevBtn.setEnabled(ep > 1); prevBtn.setAlpha(ep > 1 ? 1 : .4f);
        boolean hasNext = ep < total();
        nextBtn.setEnabled(hasNext); nextBtn.setAlpha(hasNext ? 1 : .4f);
        serverRow.removeAllViews();
        serverRow.addView(dropdown("SERVER", itMode ? "AnimeUnion" : Servers.label(server), v -> { if (!itMode) pickServer(); else Ui.toast(this, "The Italian dub has one source. Pick Japanese or English to choose a server."); }), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        View aud = dropdown("AUDIO", audioLabel(), v -> pickAudio());
        serverRow.addView(aud, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) aud.getLayoutParams()).setMargins(Ui.dp(10), 0, 0, 0);
    }

    /** A labelled box that opens a list, with a down arrow. */
    View dropdown(String label, String value, View.OnClickListener l) {
        LinearLayout box = Ui.row(this);
        box.setBackground(Ui.focusable(Ui.SURFACE2, 12));
        box.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(10), Ui.dp(10));
        box.setFocusable(true);
        box.setClickable(true);
        box.setOnClickListener(l);
        LinearLayout c = Ui.col(this);
        TextView a = Ui.text(this, label, 10, Ui.ACCENT, true);
        a.setLetterSpacing(0.1f);
        TextView b = Ui.text(this, value, 14, Ui.TEXT, true);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(a); c.addView(b, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(2), 0, 0));
        box.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        box.addView(Ui.icon(this, R.drawable.ic_down, Ui.MUTED), Ui.lp(Ui.dp(20), Ui.dp(20)));
        return box;
    }

    void pickServer() {
        String[] labels = new String[Servers.ORDER.length];
        int at = 0;
        for (int i = 0; i < labels.length; i++) {
            String k = Servers.ORDER[i];
            labels[i] = Servers.label(k) + "  —  " + Servers.note(k) + (tried.contains(k) && !k.equals(server) ? " · didn't load" : "");
            if (k.equals(server)) at = i;
        }
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Server")
                .setSingleChoiceItems(labels, at, (d, i) -> {
                    d.dismiss();
                    String k = Servers.ORDER[i];
                    if (!k.equals(server)) { server = k; Prefs.server(k); tried.clear(); load(false); }
                }).show();
    }

    void pickAudio() {
        String[] labels = {"Japanese · subtitles", "English dub", "Italiano · when there is one"};
        String cur = Prefs.audio();
        int at = "en".equals(cur) ? 1 : "it".equals(cur) ? 2 : 0;
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Audio")
                .setSingleChoiceItems(labels, at, (d, i) -> {
                    d.dismiss();
                    String a = i == 1 ? "en" : i == 2 ? "it" : "ja";
                    if (!a.equals(Prefs.audio())) { Prefs.audio(a); tried.clear(); load(false); Ui.toast(this, i == 1 ? "English dub · not every episode has one" : i == 2 ? "Italian dub · from AnimeUnion, when there is one" : "Japanese with subtitles"); }
                }).show();
    }

    static String attr(String s) { return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;"); }

    void load(boolean auto) {
        if (!auto) tried.clear();
        alive = false; marked = false; logged = false;
        stopClock();
        Net.MAIN.removeCallbacks(watchdog);
        if (Prefs.autoFailover()) Net.MAIN.postDelayed(watchdog, 25000);
        hint.setText("");
        paint();

        JSONObject w = Store.watching(m.id);
        int start = jumpTo;
        if (start == 0 && w != null && w.optInt("ep") == ep) {
            double t = w.optDouble("time", 0), d = w.optDouble("dur", 0);
            if (t > 10 && (d <= 0 || t / d < 0.92)) start = (int) t;
        }
        final int seq = ++loadSeq, from = start;
        if (wantIt()) {
            Net.bg(this::itdub, url -> {
                if (seq != loadSeq) return;
                if (!url.isEmpty()) { itMode = true; paint(); loadVideo(url, from); }
                else { itMode = false; paint(); hint.setText("No Italian dub for this episode, playing Japanese."); loadFrame(from); }
            }, e -> { if (seq == loadSeq) { itMode = false; paint(); loadFrame(from); } });
            return;
        }
        itMode = false;
        loadFrame(start);
    }

    /** The Italian-dub MP4 for this episode from Rakumi's proxy, or "" when AnimeUnion has none. */
    String itdub() throws Exception {
        StringBuilder q = new StringBuilder("/itdub?id=").append(m.id).append("&ep=").append(ep);
        for (String t : new String[]{m.english, m.romaji, m.title}) if (t != null && !t.isEmpty()) q.append("&q=").append(java.net.URLEncoder.encode(t, "UTF-8"));
        String u = Net.proxy(q.toString()).optString("url", "");
        return u.matches("https://[^/\\s\"'<>]+/[^\\s\"'<>]+\\.mp4") ? u : "";
    }

    /** The Italian dub in a plain video tag; its events go to the app in the same shape as the main player's. */
    void loadVideo(String url, int start) {
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}video{width:100%;height:100%;background:#000}</style></head><body>"
                + "<video id=v src=\"" + attr(url) + "\" controls autoplay playsinline preload=metadata></video>"
                + "<script>var v=document.getElementById('v'),last=0,st=" + start + ";"
                + "function send(t){RakumiPlayer.msg(JSON.stringify({type:t,currentTime:v.currentTime,duration:isFinite(v.duration)?v.duration:0}))}"
                + "v.addEventListener('loadedmetadata',function(){if(st>5&&st<v.duration-10)v.currentTime=st});"
                + "v.addEventListener('play',function(){send('vidrift:unpaused')});"
                + "v.addEventListener('pause',function(){if(!v.ended)send('vidrift:paused')});"
                + "v.addEventListener('timeupdate',function(){var n=Date.now();if(n-last>1000){last=n;send('vidrift:progress')}});"
                + "v.addEventListener('ended',function(){send('vidrift:ended')});"
                + "v.addEventListener('error',function(){RakumiPlayer.msg(JSON.stringify({type:'vidrift:wont-play'}))});"
                + "function seek(t){v.currentTime=t}"
                + "</script></body></html>";
        web.loadDataWithBaseURL(Net.SITE + "/watch", html, "text/html", "utf-8", null);
    }

    void loadFrame(int start) {
        String src = Servers.url(server, m, ep, "en".equals(Prefs.audio()) ? "en" : "ja", start);
        // A tiny page on the site's own address holds the embed and passes the player's messages to the app.
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{border:0;width:100%;height:100%}</style></head><body>"
                + "<iframe id=f src=\"" + attr(src) + "\" allow=\"autoplay; fullscreen; picture-in-picture; encrypted-media\" allowfullscreen referrerpolicy=origin></iframe>"
                + "<script>var f=document.getElementById('f');"
                + "f.addEventListener('load',function(){RakumiPlayer.loaded()});"
                + "addEventListener('message',function(e){if(e.source!==f.contentWindow)return;try{var d=e.data;if(typeof d==='string'){try{d=JSON.parse(d)}catch(x){return}}"
                + "if(d&&typeof d==='object'&&typeof d.type==='string')RakumiPlayer.msg(JSON.stringify({type:d.type,currentTime:d.currentTime,duration:d.duration,anilist:d.anilist||null}))}catch(x){}});"
                + (isControl() ? "f.addEventListener('load',function(){f.contentWindow.postMessage({type:'vidrift:get-state'},'*')});" : "")
                + "function seek(t){try{f.contentWindow.postMessage({type:'vidrift:resume',currentTime:t},'*')}catch(x){}}"
                + "</script></body></html>";
        web.loadDataWithBaseURL(Net.SITE + "/watch", html, "text/html", "utf-8", null);
    }

    /** Next server nobody tried for this episode. */
    void failover() {
        Net.MAIN.removeCallbacks(watchdog);
        if (!Prefs.autoFailover()) return;
        tried.add(server);
        Account.ev("fail", server);
        String next = null;
        for (String k : Servers.ORDER) if (!tried.contains(k)) { next = k; break; }
        if (next == null) { hint.setText("None of the servers played this episode. Try again later, or switch audio in Settings."); return; }
        String from = Servers.name(server);
        server = next;
        Ui.toast(this, from + " didn't load · switched to " + Servers.name(next));
        load(true);
    }

    void go(int n) {
        if (n < 1 || n > total()) return;
        ep = n;
        jumpTo = 0; nowSec = 0;
        load(false);
        if (talkOpen) talk();
        below.scrollTo(0, 0);
    }

    static String clock(int sec) { return sec >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60) : String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60); }

    /** Shares this episode, at the moment you're at, with a friend or a group (in Chats). */
    void send() {
        try {
            JSONObject it = new JSONObject().put("k", "anime").put("i", m.id).put("t", m.title).put("c", m.cover).put("e", String.valueOf(ep));
            if (nowSec > 5) it.put("ts", (int) nowSec);
            SocialActivity.open(this, "chats.html#send/" + SocialActivity.b64url(it.toString()));
        } catch (Exception ignored) {}
    }

    void markWatched() {
        if (marked) return;
        marked = true;
        JSONObject t = Store.track("anime", m.id);
        int have = t == null ? 0 : t.optInt("progress", 0);
        if (ep > have) Store.progress(m, ep);
    }

    void firstPlay() {
        if (logged) return;
        logged = true;
        Store.addHistory(m, "Episode " + ep);
        Account.status(m, "anime", String.valueOf(ep));
        JSONObject t = Store.track("anime", m.id);
        if (t == null || "planning".equals(t.optString("status"))) Store.setStatus(m, "current");
        if (!isControl()) Store.saveWatching(m, ep, 0, 0);
    }

    void stopClock() { if (playStart > 0) playedSec += (System.currentTimeMillis() - playStart) / 1000.0; playStart = 0; if (!logged) playedSec = 0; }

    /** Messages from the player page (main thread). */
    void onMsg(JSONObject d) {
        String type = d.optString("type");
        if (!type.startsWith("vidrift:")) return;
        if (!"vidrift:wont-play".equals(type)) { alive = true; Net.MAIN.removeCallbacks(watchdog); }
        switch (type) {
            case "vidrift:wont-play":
                if (itMode) { itMode = false; paint(); hint.setText("The Italian dub didn't load, playing Japanese."); loadFrame(0); return; }
                failover();
                return;
            case "vidrift:episode":
            case "vidrift:unpaused": {
                JSONObject al = d.optJSONObject("anilist");
                if (al != null && al.optInt("id") == m.id && al.optInt("episode", ep) != ep) { ep = al.optInt("episode"); marked = false; logged = false; paint(); }
                break;
            }
            case "vidrift:ended": {
                markWatched();
                if (ep < total()) Store.saveWatching(m, ep + 1, 0, 0);
                if (itMode && ep < total()) go(ep + 1);
                return;
            }
            default:
        }
        if ("vidrift:unpaused".equals(type) || "vidrift:progress".equals(type)) firstPlay();
        double cur = d.optDouble("currentTime", -1), dur = d.optDouble("duration", 0);
        if (cur >= 0) nowSec = cur;
        if ("vidrift:progress".equals(type)) Account.server = server; Account.beat("anime", m, String.valueOf(ep));
        if ("vidrift:paused".equals(type)) Account.beatStop();
        // A shared moment: once the main player is playing, jump there (other servers took it in their address).
        if (jumpTo > 0 && isControl() && "vidrift:progress".equals(type)) { web.evaluateJavascript("seek(" + jumpTo + ")", null); Ui.toast(this, "Jumped to " + clock(jumpTo)); jumpTo = 0; }
        if (("vidrift:progress".equals(type) || "vidrift:paused".equals(type)) && dur > 0 && cur >= 0) {
            long now = System.currentTimeMillis();
            if (!"vidrift:progress".equals(type) || now - lastSave > 5000) {
                lastSave = now;
                if (cur > 10) Store.saveWatching(m, ep, cur, dur);
            }
            if (cur / dur > 0.85) markWatched();
        }
    }

    class Bridge {
        @JavascriptInterface public void loaded() {
            Net.MAIN.post(() -> {
                if (isControl()) { Net.MAIN.removeCallbacks(watchdog); if (Prefs.autoFailover()) Net.MAIN.postDelayed(watchdog, 15000); }
                else {
                    // Backup players don't talk to us: a page that loads counts as working.
                    alive = true; Net.MAIN.removeCallbacks(watchdog);
                    playStart = System.currentTimeMillis();
                    firstPlay();
                }
            });
        }
        @JavascriptInterface public void msg(String json) {
            try { JSONObject d = new JSONObject(json); Net.MAIN.post(() -> onMsg(d)); } catch (Exception ignored) {}
        }
    }

    @Override protected void onPause() { super.onPause(); stopClock(); web.onPause(); Account.beatStop(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); if (logged && !isControl()) playStart = System.currentTimeMillis(); }

    @Override
    protected void onDestroy() {
        Net.MAIN.removeCallbacks(watchdog);
        Net.MAIN.removeCallbacks(ticker);
        if (web != null) { web.loadUrl("about:blank"); web.destroy(); }
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_MEDIA_NEXT: go(ep + 1); return true;
                case KeyEvent.KEYCODE_MEDIA_PREVIOUS: go(ep - 1); return true;
                case KeyEvent.KEYCODE_BACK:
                    if (customView != null) { exitFullscreen(); return true; }
                    if (!Ui.isTv() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                        Net.MAIN.postDelayed(() -> setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED), 1500);
                        return true;
                    }
                    break;
                default:
            }
        }
        return super.dispatchKeyEvent(e);
    }

}
