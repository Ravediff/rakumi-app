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

import org.json.JSONObject;

/**
 * Chats, groups, friends, playlists, profiles and the forum: the website's pages (built for phones) in the app,
 * with your session and the app's theme. Anything you can watch or read opens in the app's own screens,
 * and an episode shared at a moment starts right there.
 */
public class SocialActivity extends Activity {
    static final String[][] TABS = {{"Chats", "chats.html"}, {"Friends", "friends.html"}, {"Playlists", "lists.html"}, {"Profile", "profile.html"}, {"Forum", "forum.html"}};
    static final int FILE = 41;

    WebView web;
    LinearLayout tabs;
    ProgressBar bar;
    ValueCallback<Uri[]> pickCb;
    String syncedToken = null;

    /** Opens a site page ("chats.html#dm/…") in the app. */
    public static void open(Activity a, String page) { a.startActivity(new Intent(a, SocialActivity.class).putExtra("page", page)); }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(8), Ui.dp(6));
        android.widget.ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, Ui.SURFACE2, v -> finish());
        back.setContentDescription("Back");
        head.addView(back);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        tabs = Ui.row(this);
        hs.addView(tabs);
        head.addView(hs, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        root.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));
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
            @Override public void onPageFinished(WebView v, String url) { bar.setVisibility(View.GONE); sync(); paintTabs(url); }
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
        setContentView(root);
        Ui.pad(root, true, true, true, true);
        String page = getIntent().getStringExtra("page");
        web.loadUrl(Net.SITE + "/other/" + (page == null || page.isEmpty() ? "chats.html" : page));
    }

    void paintTabs(String url) {
        tabs.removeAllViews();
        String path = Uri.parse(url).getPath();
        for (String[] t : TABS) {
            boolean on = path != null && path.contains(t[1].replace(".html", ""));
            TextView c = Ui.chip(this, t[0], on, v -> web.loadUrl(Net.SITE + "/other/" + t[1]));
            tabs.addView(c, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(6), 0, 0, 0));
        }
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
        /** The page's "Continue with Google": sign in through the browser. */
        @JavascriptInterface public void signIn() { Net.MAIN.post(() -> Account.signIn(SocialActivity.this)); }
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
        if (page != null && !page.isEmpty()) web.loadUrl(Net.SITE + "/other/" + page);
        else web.reload();
    }

    @Override
    public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    @Override protected void onPause() { super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onDestroy() { if (web != null) { web.loadUrl("about:blank"); web.destroy(); } super.onDestroy(); }

    static String b64url(String s) {
        return android.util.Base64.encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
    }
}
