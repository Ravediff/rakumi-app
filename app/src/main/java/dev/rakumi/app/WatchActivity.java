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
    boolean front, talks;
    View customView;
    WebChromeClient.CustomViewCallback customCb;

    final Runnable watchdog = () -> { if (!alive) failover(false, false); };
    /** The player has the episode but not this language: another one may. */
    boolean noLang;
    final Runnable langCheck = () -> { if (noLang) failover(false, true); };
    final Runnable ticker = new Runnable() {
        @Override public void run() {
            // Backup servers send no progress: count time on screen instead, and call it watched at 70%.
            if (playStart > 0 && !isControl()) { Account.server = server; Account.beat("anime", m, String.valueOf(ep)); }
            if (!isControl() && !talks && playStart > 0 && !marked && m.duration > 0) {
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
        server = jumpTo > 0 ? "vidrift" : Servers.order().get(0);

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
        LinearLayout more = Ui.row(this);
        more.addView(Ui.button(this, R.drawable.ic_info, "Episodes", false, v -> finish()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        more.addView(Ui.gap(this, 10));
        more.addView(Ui.button(this, R.drawable.ic_send, "Send to a friend", false, v -> send()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        info.addView(more, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        info.addView(Ui.text(this, "Tip: turn your phone sideways for full screen.", 12, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(12), 0, 0));

        // Language, and the way out when a player doesn't work. Which player is used is the app's business.
        langRow = Ui.row(this);
        info.addView(langRow, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(20), 0, 0));
        tryBtn = Ui.button(this, "Not playing? Try another player", false, v -> failover(true, false));
        info.addView(tryBtn, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        hint = new TextView(this) {
            @Override protected void onTextChanged(CharSequence t, int a, int b, int c) { super.onTextChanged(t, a, b, c); setVisibility(t.length() == 0 ? GONE : VISIBLE); }
        };
        hint.setTextSize(13);
        hint.setTextColor(Ui.MUTED);
        hint.setVisibility(View.GONE);
        info.addView(hint, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));

        // A new episode has a live chat for 12 hours; the comments are always there.
        tabRow = Ui.row(this);
        tabRow.setVisibility(View.GONE);
        info.addView(tabRow, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(22), 0, 0));
        chatBox = Ui.col(this);
        chatBox.setVisibility(View.GONE);
        info.addView(chatBox, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        talk = new Talk(this);
        info.addView(talk, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(22), 0, 0));

        setContentView(root);
        Ui.padKeyboard(below, false);
        Ui.onBars(playerBox, b -> { boolean ch = b[1] != sys[1]; sys = b; if (ch) fit(getResources().getConfiguration()); });
        fit(getResources().getConfiguration());
        load(false);
        Net.MAIN.postDelayed(ticker, 15000);
    }

    LinearLayout info, langRow, tabRow, chatBox;
    TextView tryBtn;
    Talk talk;
    Chat chat;
    int chatEp;
    long chatEnds;

    /** The live chat of this episode, if it aired in the last 12 hours (the website's rule and rooms). */
    void openChat() {
        if (chatEp == ep) return;
        closeChat();
        final int forEp = ep;
        chatEp = ep;
        boolean movie = "MOVIE".equals(m.format) && m.episodes <= 1;
        boolean fresh = "RELEASING".equals(m.status) || "FINISHED".equals(m.status) && m.year >= java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - 1;
        if (movie || !fresh || ep != m.available()) return;
        Net.bg(() -> {
            JSONObject a = Net.anilist("query($id:Int,$ep:Int){ AiringSchedule(mediaId:$id,episode:$ep){ airingAt } }", new JSONObject().put("id", m.id).put("ep", forEp)).optJSONObject("AiringSchedule");
            return a == null ? 0L : a.optLong("airingAt");
        }, at -> {
            long now = System.currentTimeMillis() / 1000;
            if (forEp != ep || isFinishing() || at <= 0 || at > now || at + 12 * 3600 <= now) return;
            chatEnds = at + 12 * 3600;
            chat = new Chat(this, m.id + "-" + forEp, at, this::closeChat);
            chatBox.removeAllViews();
            long left = chatEnds - now;
            chatBox.addView(Ui.text(this, "Closes in " + (left >= 3600 ? left / 3600 + " h" : Math.max(1, left / 60) + " min"), 12, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), 0, 0, Ui.dp(8)));
            chatBox.addView(chat);
            showTab(true);
        }, e -> {});
    }
    void showTab(boolean live) {
        tabRow.removeAllViews();
        tabRow.addView(Ui.chip(this, "● Live chat", live, v -> showTab(true)));
        tabRow.addView(Ui.gap(this, 8));
        tabRow.addView(Ui.chip(this, "Comments", !live, v -> showTab(false)));
        tabRow.setVisibility(View.VISIBLE);
        chatBox.setVisibility(live ? View.VISIBLE : View.GONE);
        talk.setVisibility(live ? View.GONE : View.VISIBLE);
        if (chat != null) { if (live && front) chat.start(); else chat.stop(); }
    }
    void closeChat() {
        if (chat != null) { chat.stop(); chat = null; }
        chatBox.removeAllViews();
        chatBox.setVisibility(View.GONE);
        tabRow.setVisibility(View.GONE);
        talk.setVisibility(View.VISIBLE);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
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
    int total() { return m.available() > 0 ? m.available() : Integer.MAX_VALUE; }

    void paint() {
        titleView.setText("Episode " + ep);
        prevBtn.setEnabled(ep > 1); prevBtn.setAlpha(ep > 1 ? 1 : .4f);
        boolean hasNext = ep < total();
        nextBtn.setEnabled(hasNext); nextBtn.setAlpha(hasNext ? 1 : .4f);
        langRow.removeAllViews();
        String[] names = {"Japanese", "English dub", "Italiano"}, keys = {"ja", "en", "it"};
        for (int i = 0; i < 3; i++) {
            final String k = keys[i];
            TextView c = Ui.chip(this, names[i], k.equals(Prefs.audio()), v -> language(k));
            c.setSingleLine(true);
            c.setPadding(Ui.dp(6), Ui.dp(11), Ui.dp(6), Ui.dp(11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            if (i > 0) lp.setMargins(Ui.dp(8), 0, 0, 0);
            langRow.addView(c, lp);
        }
        // The Italian dubs are plain files with one source: there is no other player to try.
        tryBtn.setVisibility(itMode ? View.GONE : View.VISIBLE);
        talk.show(m, ep);
        openChat();
    }

    void language(String k) {
        if (k.equals(Prefs.audio())) return;
        Prefs.audio(k);
        server = Servers.order().get(0);
        load(false);
    }

    static String attr(String s) { return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;"); }

    void load(boolean auto) {
        if (!auto) tried.clear();
        alive = false; marked = false; logged = false; talks = false; noLang = false; audioTries = 0;
        Net.MAIN.removeCallbacks(langCheck);
        stopClock();
        Net.MAIN.removeCallbacks(watchdog);
        Net.MAIN.postDelayed(watchdog, 25000);
        hint.setText("");
        if (!wantIt()) itMode = false;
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
        // Players say where they are in different words; the page turns them all into the main player's.
        String src = Servers.url(server, m, ep, "en".equals(Prefs.audio()) ? "en" : "ja", start);
        // A tiny page on the site's own address holds the embed and passes the player's messages to the app.
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{border:0;width:100%;height:100%}</style></head><body>"
                + "<iframe id=f src=\"" + attr(src) + "\" allow=\"autoplay; fullscreen; picture-in-picture; encrypted-media\" allowfullscreen referrerpolicy=origin></iframe>"
                + "<script>var f=document.getElementById('f');"
                + "f.addEventListener('load',function(){RakumiPlayer.loaded()});"
                + "var K='" + server + "',O=new URL(f.src).origin;"
                + "function out(o){o.server=K;RakumiPlayer.msg(JSON.stringify(o))}"
                + "addEventListener('message',function(e){if(e.source!==f.contentWindow&&e.origin!==O)return;try{var d=e.data;if(typeof d==='string'){try{d=JSON.parse(d)}catch(x){return}}"
                + "if(!d||typeof d!=='object')return;"
                + "if(K==='vidrift'){if(typeof d.type==='string'&&d.type.indexOf('vidrift:')===0)out({type:d.type,currentTime:d.currentTime,duration:d.duration,anilist:d.anilist||null,audios:d.audios||null,audio:d.audio});return}"
                + "var i=d.data&&typeof d.data==='object'?d.data:{},v=String(d.event||d.type||d.action||i.event||i.type||'').toLowerCase(),t=Number(d.time??d.currentTime??d.position??i.currentTime??i.time),u=Number(d.duration??i.duration);"
                + "if(K==='zoko'&&v==='complete')return;"
                + "if(/complete|ended|finish/.test(v))out({type:'vidrift:ended'});"
                + "else if(/error|fail/.test(v))out({type:'vidrift:wont-play'});"
                + "else if(isFinite(t)&&t>=0&&(/time|progress|watching|ping|play/.test(v)||isFinite(u)))out({type:'vidrift:progress',currentTime:t,duration:isFinite(u)?u:0})}catch(x){}});"
                + "function audio(v){f.contentWindow.postMessage({type:'vidrift:set',audio:v},'*')}"
                + (isControl() ? "f.addEventListener('load',function(){f.contentWindow.postMessage({type:'vidrift:get-state'},'*')});" : "")
                + "function seek(t){try{f.contentWindow.postMessage({type:'vidrift:resume',currentTime:t},'*')}catch(x){}}"
                + "</script></body></html>";
        web.loadDataWithBaseURL(Net.SITE + "/watch", html, "text/html", "utf-8", null);
    }

    /** The next player nobody tried for this episode. asked: you pressed the button; quiet: it works, but lacks this language. */
    void failover(boolean asked, boolean quiet) {
        Net.MAIN.removeCallbacks(watchdog);
        Net.MAIN.removeCallbacks(langCheck);
        tried.add(server);
        if (!quiet && !(asked && talks && nowSec > 20)) Account.ev("fail", server);
        String next = Servers.next(tried);
        if (next == null && asked) { tried.clear(); tried.add(server); next = Servers.next(tried); }   // all tried: from the first again
        if (next == null) {
            if (!quiet) hint.setText("No player has this episode right now. Try again later, or try another language.");
            return;
        }
        server = next;
        Ui.toast(this, "Trying another player…");
        load(true);
    }

    static final java.util.regex.Pattern JA = java.util.regex.Pattern.compile("japan|日本|\\bjpn?\\b|\\bja\\b|raw|sub", java.util.regex.Pattern.CASE_INSENSITIVE),
            EN = java.util.regex.Pattern.compile("english|\\beng?\\b|dub", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** The main player lists its languages: pick yours, or move on when it isn't there (checked again after a moment, as the list can come in parts). */
    void checkAudio(JSONObject d) {
        org.json.JSONArray a = d.optJSONArray("audios");
        if (a == null || a.length() == 0) return;
        java.util.regex.Pattern re = "en".equals(Prefs.audio()) ? EN : JA;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null || !re.matcher(x.optString("label")).find()) continue;
            noLang = false;
            Net.MAIN.removeCallbacks(langCheck);
            if (!x.optString("value").equals(d.optString("audio")) && audioTries++ < 3) web.evaluateJavascript("audio(" + (x.opt("value") instanceof String ? JSONObject.quote(x.optString("value")) : x.opt("value")) + ")", null);
            return;
        }
        if (!noLang) { noLang = true; Net.MAIN.postDelayed(langCheck, 4000); }
    }
    int audioTries;

    void go(int n) {
        if (n < 1 || n > total()) return;
        ep = n;
        jumpTo = 0; nowSec = 0;
        server = Servers.order().get(0);
        load(false);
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
        // Keep the spot when it's the same episode on another player.
        JSONObject w = Store.watching(m.id);
        if (!isControl() && (w == null || w.optInt("ep") != ep)) Store.saveWatching(m, ep, 0, 0);
    }

    void stopClock() { if (playStart > 0) playedSec += (System.currentTimeMillis() - playStart) / 1000.0; playStart = 0; if (!logged) playedSec = 0; }

    /** Messages from the player page (main thread). */
    void onMsg(JSONObject d) {
        String type = d.optString("type");
        if (!type.startsWith("vidrift:")) return;
        if (!itMode && d.has("server") && !server.equals(d.optString("server"))) return;   // the player before this one
        if ("vidrift:state".equals(type)) checkAudio(d);
        if (!"vidrift:wont-play".equals(type)) { alive = true; Net.MAIN.removeCallbacks(watchdog); }
        switch (type) {
            case "vidrift:wont-play":
                if (itMode) { itMode = false; paint(); hint.setText("The Italian dub didn't load, playing Japanese."); loadFrame(0); return; }
                failover(false, false);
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
                if ((itMode || talks) && ep < total()) go(ep + 1);
                return;
            }
            default:
        }
        if ("vidrift:unpaused".equals(type) || "vidrift:progress".equals(type)) firstPlay();
        double cur = d.optDouble("currentTime", -1), dur = d.optDouble("duration", 0);
        if (cur >= 0) nowSec = cur;
        if ("vidrift:progress".equals(type)) { talks = true; Account.server = itMode ? "itdub" : server; Account.beat("anime", m, String.valueOf(ep)); }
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
                if (isControl()) { Net.MAIN.removeCallbacks(watchdog); if (!alive) Net.MAIN.postDelayed(watchdog, 15000); }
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

    @Override protected void onPause() { super.onPause(); front = false; stopClock(); if (chat != null) chat.stop(); if (web != null) web.onPause(); Account.beatStop(); }
    @Override protected void onResume() { super.onResume(); front = true; if (web == null) return; web.onResume(); talk.resume(); if (chat != null && chatBox.getVisibility() == View.VISIBLE) chat.start(); if (logged && !isControl()) playStart = System.currentTimeMillis(); }

    @Override
    protected void onDestroy() {
        Net.MAIN.removeCallbacks(watchdog);
        Net.MAIN.removeCallbacks(langCheck);
        Net.MAIN.removeCallbacks(ticker);
        if (chat != null) chat.stop();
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
