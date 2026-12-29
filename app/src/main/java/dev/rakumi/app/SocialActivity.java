package dev.rakumi.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Chats, groups, friends, playlists, profiles and the forum: the website's pages (built for phones) in the app,
 * with your session and the app's theme. Anything you can watch or read opens in the app's own screens,
 * and an episode shared at a moment starts right there.
 */
public class SocialActivity extends Activity {
    static final String[][] TABS = {{"Forum", "forum.html"}, {"Chats", "chats.html"}, {"Friends", "friends.html"}, {"Levels", "levels.html"}, {"Playlists", "lists.html"}, {"Profile", "profile.html"}};
    static final int[] TAB_ICONS = {R.drawable.ic_forum, R.drawable.ic_chat, R.drawable.ic_heart_outline, R.drawable.ic_trophy, R.drawable.ic_library, R.drawable.ic_person};
    static final int FILE = 41;

    WebView web;
    LinearLayout tabs;
    ProgressBar bar;
    TextView nameView;
    ValueCallback<Uri[]> pickCb;
    String syncedToken = null;

    /** Opens a site page ("chats.html#dm/…") in the app. */
    public static void open(Activity a, String page) { a.startActivity(new Intent(a, SocialActivity.class).putExtra("page", page)); }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        boolean wide = Ui.wide(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);

        // A title and the sections as tabs with icons; no back arrow: the app's bar below takes you anywhere.
        LinearLayout head = Ui.col(this);
        head.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(10));
        LinearLayout titleRow = Ui.row(this);
        titleRow.addView(Ui.heading(this, "Social", 26), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        nameView = Ui.text(this, Account.name(), 13, Ui.MUTED, true);
        titleRow.addView(nameView);
        head.addView(titleRow, Ui.lp(Ui.MATCH, Ui.WRAP));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        tabs = Ui.row(this);
        hs.addView(tabs);
        head.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(12), 0, 0));
        head.setBackgroundColor(Ui.BG);
        root.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        root.addView(line, Ui.lp(Ui.MATCH, 1));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        bar.setVisibility(View.GONE);
        root.addView(bar, Ui.lp(Ui.MATCH, Ui.dp(3)));

        web = new WebView(this);
        web.setBackgroundColor(Ui.BG);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(s.getUserAgentString() + " RakumiApp/" + BuildConfig.VERSION_NAME);
        web.addJavascriptInterface(new Bridge(), "RakumiApp");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return route(r.getUrl()); }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) { bar.setVisibility(View.VISIBLE); }
            @Override public void onPageFinished(WebView v, String url) { bar.setVisibility(View.GONE); if (url.contains("/rewind")) rewind(); sync(); if (edit && url.contains("/profile")) editProfile(); paintTabs(url); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            // Profile pictures and other uploads: the phone's own picker.
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (pickCb != null) pickCb.onReceiveValue(null);
                pickCb = cb;
                try { startActivityForResult(p.createIntent(), FILE); } catch (Exception e) { pickCb = null; return false; }
                return true;
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        // The app's own navigation stays on screen here too, with Social lit.
        LinearLayout nav = navBar(wide);
        LinearLayout outer;
        if (wide) {
            outer = Ui.row(this);
            outer.addView(nav, new LinearLayout.LayoutParams(Ui.WRAP, Ui.MATCH));
            outer.addView(root, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            Ui.pad(nav, true, true, false, true);
            Ui.pad(root, false, true, true, true);
        } else {
            outer = Ui.col(this);
            outer.addView(root, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
            outer.addView(nav, Ui.lp(Ui.MATCH, Ui.WRAP));
            Ui.pad(root, true, true, true, false);
            Ui.pad(nav, true, false, true, true);
        }
        outer.setBackgroundColor(Ui.BG);
        setContentView(outer);
        String page = getIntent().getStringExtra("page");
        edit = getIntent().getBooleanExtra("edit", false);
        web.loadUrl(Net.SITE + "/other/" + (page == null || page.isEmpty() ? "forum.html" : page));
    }

    /** Settings → Change name or picture: opens the profile's own form once the page has it (again if the page reloads right after, to sync). */
    boolean edit;
    void editProfile() {
        web.evaluateJavascript("(function f(n){var b=document.getElementById('pfx-edit');if(b){b.click();RakumiApp.editing()}else if(n<40)setTimeout(function(){f(n+1)},250)})(0)", null);
    }

    /**
     * Rewind is worked out in the page from what this device watched and read: give it the app's history (once; it
     * joins what the page has), and keep the picture it makes, which a web view can't download by itself.
     */
    boolean rewound;
    void rewind() {
        web.evaluateJavascript("(function(){if(window.__card)return;window.__card=1;document.addEventListener('click',function(e){var a=e.target.closest&&e.target.closest('a[download]');if(!a)return;e.preventDefault();e.stopPropagation();"
                + "var i=document.querySelector('.rw-card img');if(!i)return;var c=document.createElement('canvas');c.width=i.naturalWidth;c.height=i.naturalHeight;c.getContext('2d').drawImage(i,0,0);RakumiApp.card(c.toDataURL('image/png'),a.download)},true)})()", null);
        if (rewound) return;
        rewound = true;
        try {
            JSONArray h = (JSONArray) Sync.localData().get("history");
            if (h == null || h.length() == 0) return;
            for (int i = 0; i < h.length(); i++) { JSONObject x = h.getJSONObject(i); if (!x.has("minutes") && x.optInt("dur") > 0) x.put("minutes", x.optInt("dur")); }
            web.evaluateJavascript("(function(app){var k='rakumi:history',w=[];try{w=JSON.parse(localStorage.getItem(k)||'[]')}catch(e){}"
                    + "var id=function(h){return [h.kind,h.id,h.ep,h.chapter].join(':')},seen={},n=0;w.forEach(function(h){seen[id(h)]=1});"
                    + "app.forEach(function(h){if(!seen[id(h)]){seen[id(h)]=1;w.push(h);n++}});if(!n)return;"
                    + "w.sort(function(a,b){return b.at-a.at});localStorage.setItem(k,JSON.stringify(w.slice(0,1000)));location.reload()})(" + h + ")", null);
        } catch (Exception ignored) {}
    }

    /** Saves Rewind's picture to the phone's Pictures. */
    void saveCard(String data, String name) {
        if (android.os.Build.VERSION.SDK_INT < 29) { Ui.toast(this, "Take a screenshot to keep it on this version of Android."); return; }
        Net.bg(() -> {
            byte[] png = android.util.Base64.decode(data.substring(data.indexOf(',') + 1), android.util.Base64.DEFAULT);
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png");
            v.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Rakumi");
            Uri u = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { o.write(png); }
            return u;
        }, u -> {
            Ui.toast(this, "Saved to Pictures");
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share your Rewind"));
        }, e -> Ui.toast(this, "Couldn't save the picture."));
    }

    /** A new name or picture saved in the page: the app shows it too. */
    void takeMe() {
        if (!Account.signedIn()) return;
        web.evaluateJavascript("(function(){try{return localStorage.getItem('rakumi:session')===" + JSONObject.quote(Account.token()) + "?localStorage.getItem('rakumi:me')||'':''}catch(e){return ''}})()", v -> {
            try { String s = new JSONObject("{\"x\":" + v + "}").getString("x"); if (!s.isEmpty() && Account.signedIn()) { Account.setMe(new JSONObject(s)); nameView.setText(Account.name()); } } catch (Exception ignored) {}
        });
    }

    void paintTabs(String url) {
        tabs.removeAllViews();
        String path = Uri.parse(url).getPath();
        for (int i = 0; i < TABS.length; i++) {
            String[] t = TABS[i];
            boolean on = path != null && path.contains(t[1].replace(".html", ""));
            LinearLayout c = Ui.row(this);
            c.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(16), Ui.dp(8));
            c.setMinimumHeight(Ui.dp(38));
            c.setBackground(on ? Ui.accentButton(99) : Ui.focusable(Ui.SURFACE2, 99));
            c.setFocusable(true);
            c.setClickable(true);
            c.addView(Ui.icon(this, TAB_ICONS[i], on ? Color.WHITE : Ui.MUTED), Ui.lp(Ui.dp(18), Ui.dp(18), 0, 0, Ui.dp(7), 0));
            c.addView(Ui.text(this, t[0], 13, on ? Color.WHITE : Ui.TEXT, true));
            c.setOnClickListener(v -> web.loadUrl(Net.SITE + "/other/" + t[1]));
            tabs.addView(c, Ui.lp(Ui.WRAP, Ui.WRAP, i == 0 ? 0 : Ui.dp(8), 0, 0, 0));
        }
    }

    /** The same bar as the main screen: Home, Search, Library, Social (here) and Settings. */
    LinearLayout navBar(boolean wide) {
        LinearLayout nav = wide ? Ui.col(this) : Ui.row(this);
        nav.setBackgroundColor(wide ? Ui.SURFACE : Ui.bgA(0xF7));
        if (wide) { nav.setGravity(Gravity.CENTER_HORIZONTAL); nav.setPadding(Ui.dp(6), Ui.dp(14), Ui.dp(6), Ui.dp(14)); }
        else nav.setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(6), Ui.dp(8));
        String[] names = {"Home", "Search", "Library", "Social", "Settings"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_library, R.drawable.ic_chat, R.drawable.ic_settings};
        int[] tabOf = {0, 1, 2, -1, 3};
        for (int i = 0; i < names.length; i++) {
            final int tab = tabOf[i];
            boolean on = tab < 0;
            LinearLayout b = Ui.col(this);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            b.setBackground(Ui.focusable(Color.TRANSPARENT, 16));
            b.setFocusable(true);
            b.setClickable(true);
            FrameLayout pill = new FrameLayout(this);
            if (on) pill.setBackground(Ui.round(0x33000000 | (Ui.ACCENT & 0xFFFFFF), 99));
            pill.addView(Ui.icon(this, icons[i], on ? Ui.ACCENT : Ui.MUTED), new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
            b.addView(pill, Ui.lp(Ui.dp(56), Ui.dp(30)));
            b.addView(Ui.text(this, names[i], 11, on ? Ui.TEXT : Ui.FAINT, true), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
            b.setOnClickListener(v -> {
                if (tab < 0) { web.loadUrl(Net.SITE + "/other/forum.html"); return; }
                startActivity(new Intent(this, MainActivity.class).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
                overridePendingTransition(0, 0);
            });
            if (wide) nav.addView(b, Ui.lp(Ui.dp(72), Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(4)));
            else nav.addView(b, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
        return nav;
    }

    /** Site links: watch / details / reader open in the app; other Rakumi pages stay here; the rest go to the browser. */
    boolean route(Uri u) {
        String host = u.getHost() == null ? "" : u.getHost();
        if ("rakumi".equals(u.getScheme())) return true;
        boolean ours = host.equals(Uri.parse(Net.SITE).getHost()) || host.equals("www." + Uri.parse(Net.SITE).getHost());
        if (!ours) { try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {} return true; }
        String path = u.getPath() == null ? "" : u.getPath();
        int id = 0;
        try { id = Integer.parseInt(u.getQueryParameter("id")); } catch (Exception ignored) {}
        if (id > 0 && (path.contains("/watch") || path.contains("/anime") || path.contains("/manga_details") || path.contains("/read"))) {
            Intent i = new Intent(this, DetailsActivity.class).putExtra("id", id).putExtra("manga", path.contains("manga") || path.contains("/read"));
            if (path.contains("/watch")) {
                try { i.putExtra("play", Integer.parseInt(u.getQueryParameter("ep"))); } catch (Exception e) { i.putExtra("play", 1); }
                try { i.putExtra("t", Integer.parseInt(u.getQueryParameter("t"))); } catch (Exception ignored) {}
            }
            startActivity(i);
            return true;
        }
        if (path.contains("/music")) { startActivity(new Intent(this, MusicActivity.class)); return true; }
        return false;
    }

    /**
     * Keeps the page and the app on the same account and look: the app's session goes into the page (or a session
     * made in the page, by email, comes to the app), and the page wears the app's theme without saving it.
     */
    void sync() {
        web.evaluateJavascript("(function(){try{return JSON.stringify({t:localStorage.getItem('rakumi:session')||'',me:localStorage.getItem('rakumi:me')||''})}catch(e){return '{}'}})()", v -> {
            try {
                JSONObject o = new JSONObject(new JSONObject("{\"x\":" + v + "}").getString("x"));
                String webTok = o.optString("t"), appTok = Account.token();
                if (!appTok.isEmpty() && !appTok.equals(webTok) && Account.me() != null) {
                    if (appTok.equals(syncedToken)) return;   // tried once already; the page signed itself out
                    syncedToken = appTok;
                    String js = "localStorage.setItem('rakumi:session'," + JSONObject.quote(appTok) + ");localStorage.setItem('rakumi:me'," + JSONObject.quote(Account.me().toString()) + ");location.reload();";
                    web.evaluateJavascript(js, null);
                    return;
                }
                if (appTok.isEmpty() && !webTok.isEmpty() && !o.optString("me").isEmpty()) Account.set(webTok, new JSONObject(o.optString("me")));
                else if (!appTok.isEmpty() && webTok.isEmpty() && appTok.equals(syncedToken)) Account.forget();   // signed out in the page
            } catch (Exception ignored) {}
            JSONObject th = Theme.site();
            try { th.put("accent", Theme.accentHex()); } catch (Exception ignored) {}
            web.evaluateJavascript("try{Theme.visit(" + th + ")}catch(e){}", null);
        });
    }

    class Bridge {
        @JavascriptInterface public void editing() { Net.MAIN.postDelayed(() -> edit = false, 3000); }
        /** The page's "Continue with Google": sign in through the browser. */
        @JavascriptInterface public void signIn() { Net.MAIN.post(() -> Account.signIn(SocialActivity.this)); }
        /** Rewind's picture, as a PNG data address. */
        @JavascriptInterface public void card(String data, String name) {
            if (data == null || !data.startsWith("data:image/png;base64,") || data.length() > 12_000_000) return;
            String n = name != null && name.matches("[\\w.-]{1,60}\\.png") ? name : "rakumi-rewind.png";
            Net.MAIN.post(() -> saveCard(data, n));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == FILE && pickCb != null) { pickCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); pickCb = null; return; }
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String page = i.getStringExtra("page");
        syncedToken = null;
        edit = i.getBooleanExtra("edit", false);
        rewound = false;
        if (page != null && !page.isEmpty()) web.loadUrl(Net.SITE + "/other/" + page);
        else web.reload();
    }

    @Override
    public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    @Override protected void onPause() { super.onPause(); takeMe(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onDestroy() { if (web != null) { web.loadUrl("about:blank"); web.destroy(); } super.onDestroy(); }

    static String b64url(String s) {
        return android.util.Base64.encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
    }
}
