package dev.rakumi.app;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Native manga reader. Long strip (scroll) or one page at a time. Tap the page to show the bars, tap again
 * to hide them. A chapter counts as read (tick, tracker, history) only once you reach its end.
 */
public class ReaderActivity extends Activity {

    static Media media;

    String src = Api.WC, sid, cid;
    boolean text;
    ScrollView textScroll;
    List<Api.Chapter> chapters = new ArrayList<>();
    List<String> pages = new ArrayList<>();
    boolean finished, strip;
    int width, page;
    final Map<Integer, Integer> heights = new HashMap<>();   // known page heights, so the strip doesn't jump

    FrameLayout root, body;
    LinearLayout topBar, bottomBar;
    TextView titleView, pageText, modeBtn;
    ImageView prevBtn, nextBtn;
    SeekBar seek;
    ListView listView;
    ScrollView pageScroll;
    LinearLayout pageBox;
    StripAdapter adapter;
    boolean barsOn = true;
    final Runnable hideBars = () -> bars(false);

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        if (media == null) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String s0 = getIntent().getStringExtra("src");
        if (Api.WT.equals(s0) || Api.VX.equals(s0) || Api.NB.equals(s0) || Api.MW.equals(s0) || Api.MR.equals(s0)) src = s0;
        text = Api.isText(src);
        sid = getIntent().getStringExtra("sid");
        cid = getIntent().getStringExtra("cid");
        width = readWidth();
        strip = !"page".equals(Prefs.readMode());

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        body = new FrameLayout(this);
        root.addView(body, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        buildBars();
        setContentView(root);

        List<Api.Chapter> cached = DetailsActivity.CHAPTERS.get(src + ":" + sid);
        if (cached != null) { chapters = cached; open(cid); }
        else Net.bg(() -> Api.chapters(src, sid), c -> { chapters = c; open(cid); }, e -> message("Couldn't load chapters. Check your connection."));
    }

    /** Long strip: the full width on phones in portrait; a centred column in landscape so pages stay readable. */
    int readWidth() {
        int w = Ui.screenW(this);
        if (Ui.isTv()) return Math.min(w, Ui.dp(900));
        if (Ui.landscape(this)) return Math.min(w, Math.max(Ui.dp(520), Math.round(Ui.screenH(this) * 1.3f)));
        return w;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        int at = page;
        width = readWidth();
        heights.clear();
        if (!pages.isEmpty()) layout(Math.min(at, pages.size()));
    }

    // ---------- Bars ----------
    void buildBars() {
        topBar = Ui.row(this);
        topBar.setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, 0xF507080D, 0xE607080D));
        topBar.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(10), Ui.dp(10));
        Ui.pad(topBar, true, true, true, false);
        topBar.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, 0x00000000, v -> finish()), Ui.lp(Ui.dp(44), Ui.dp(44)));
        LinearLayout tc = Ui.col(this);
        TextView name = Ui.text(this, media.title, 12, Ui.MUTED, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleView = Ui.text(this, "", 15, Ui.TEXT, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tc.addView(titleView);
        tc.addView(name, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(3), 0, 0));
        topBar.addView(tc, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) tc.getLayoutParams()).setMargins(Ui.dp(6), 0, Ui.dp(6), 0);
        modeBtn = Ui.chip(this, "", false, v -> {
            if (text) {
                // Cycle the text size and keep your place.
                int[] sizes = {15, 18, 21, 24};
                int n = sizes[0];
                for (int i = 0; i < sizes.length; i++) if (sizes[i] == Prefs.novelSize()) n = sizes[(i + 1) % sizes.length];
                Prefs.novelSize(n);
                int at = page;
                layout(at);
            } else { strip = !strip; Prefs.readMode(strip ? "strip" : "page"); layout(0); }
            paintMode();
        });
        topBar.addView(modeBtn);
        paintMode();
        root.addView(topBar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        bottomBar = Ui.row(this);
        bottomBar.setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, 0xF507080D, 0xE607080D));
        bottomBar.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(10));
        Ui.pad(bottomBar, true, false, true, true);
        prevBtn = Ui.iconButton(this, R.drawable.ic_prev, Ui.TEXT, Ui.SURFACE2, v -> neighbour(-1));
        nextBtn = Ui.iconButton(this, R.drawable.ic_next, Ui.TEXT, Ui.SURFACE2, v -> neighbour(1));
        bottomBar.addView(prevBtn, Ui.lp(Ui.dp(44), Ui.dp(44)));
        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) jump(p); }
            public void onStartTrackingTouch(SeekBar s) { Net.MAIN.removeCallbacks(hideBars); }
            public void onStopTrackingTouch(SeekBar s) {}
        });
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        bottomBar.addView(seek, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        pageText = Ui.text(this, "", 13, Ui.MUTED, true);
        bottomBar.addView(pageText, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(4), 0, Ui.dp(10), 0));
        bottomBar.addView(nextBtn, Ui.lp(Ui.dp(44), Ui.dp(44)));
        root.addView(bottomBar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
    }

    void paintMode() { modeBtn.setText(text ? "Text size: " + Prefs.novelSize() : strip ? "Long strip" : "Page mode"); }

    /** Shows or hides both bars (and the system bars with them). */
    void bars(boolean on) {
        if (!on && site != null && site.getParent() != null) return;   // MangaRead pages keep the bars
        Net.MAIN.removeCallbacks(hideBars);
        barsOn = on;
        topBar.animate().translationY(on ? 0 : -topBar.getHeight() - 10).setDuration(200).start();
        bottomBar.animate().translationY(on ? 0 : bottomBar.getHeight() + 10).setDuration(200).start();
        Ui.immersive(this, !on);
        if (on && Ui.isTv()) nextBtn.requestFocus();
        if (!on && (topBar.hasFocus() || bottomBar.hasFocus())) (strip && listView != null ? listView : root).requestFocus();
    }
    void peek() { bars(true); Net.MAIN.postDelayed(hideBars, 2500); }

    void message(String s) {
        body.removeAllViews();
        TextView t = Ui.text(this, s, 15, Ui.MUTED, false);
        t.setGravity(Gravity.CENTER);
        body.addView(t, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        bars(true);
    }

    // ---------- Chapters ----------
    int pos() { for (int i = 0; i < chapters.size(); i++) if (chapters.get(i).id.equals(cid)) return i; return -1; }
    Api.Chapter current() { int p = pos(); return p < 0 ? null : chapters.get(p); }
    Api.Chapter next(int dir) { int p = pos() + dir; return p >= 0 && p < chapters.size() && pos() >= 0 ? chapters.get(p) : null; }
    void neighbour(int dir) { Api.Chapter c = next(dir); if (c != null) open(c.id); }

    void open(String chapterId) {
        cid = chapterId;
        finished = false;
        heights.clear();
        Api.Chapter c = current();
        titleView.setText(c != null ? Ui.chapterLabel(c.chapter) : media.title);
        prevBtn.setEnabled(next(-1) != null); prevBtn.setAlpha(prevBtn.isEnabled() ? 1 : .4f);
        nextBtn.setEnabled(next(1) != null); nextBtn.setAlpha(nextBtn.isEnabled() ? 1 : .4f);
        body.removeAllViews();
        ProgressBar pb = new ProgressBar(this);
        body.addView(pb, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        Net.bg(() -> Api.pages(src, sid, chapterId), p -> {
            if (!chapterId.equals(cid)) return;
            if (p.isEmpty()) { message("This chapter has no pages."); return; }
            pages = p;
            if (Api.isPage(src)) {
                sitePage(p.get(0));
                // The site's page can't tell us you reached the end: opening the chapter counts as reading it.
                if (c != null) { Store.saveReading(media, src, sid, c.id, c.chapter); done(); Net.MAIN.removeCallbacks(beat); Net.MAIN.post(beat); }
                return;
            }
            seek.setMax(text ? 100 : pages.size() - 1);
            layout(0);
            peek();
            // Opening a chapter: remember the spot, and put the manga on your list as "Reading".
            if (c != null) Store.saveReading(media, src, sid, c.id, c.chapter);
            if (c != null) { Net.MAIN.removeCallbacks(beat); Net.MAIN.post(beat); }
            JSONObject t = Store.track("manga", media.id);
            if (t == null || "planning".equals(t.optString("status"))) Store.setStatus(media, "current");
        }, e -> message("Couldn't load this chapter. Check your connection."));
    }

    @Override public void onBackPressed() { if (site != null && site.getParent() != null && site.canGoBack()) site.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy() { if (site != null) { site.loadUrl("about:blank"); site.destroy(); } super.onDestroy(); }

    /** MangaRead: their chapter page (their site, images and ads) under the reader's bars, which stay on screen. */
    android.webkit.WebView site;
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    void sitePage(String url) {
        body.removeAllViews();
        modeBtn.setVisibility(View.GONE); seek.setVisibility(View.INVISIBLE); pageText.setText("MangaRead");
        if (site == null) {
            site = new android.webkit.WebView(this);
            site.getSettings().setJavaScriptEnabled(true);
            site.getSettings().setDomStorageEnabled(true);
            site.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
            site.setWebViewClient(new android.webkit.WebViewClient() {
                @Override public android.webkit.WebResourceResponse shouldInterceptRequest(android.webkit.WebView v, android.webkit.WebResourceRequest r) { return AdBlock.check(r); }
                @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView v, android.webkit.WebResourceRequest r) {
                    String host = r.getUrl().getHost() == null ? "" : r.getUrl().getHost();
                    if (host.equals("www.mangaread.org") || host.equals("mangaread.org")) return false;
                    // Other links open in the browser, only when you tap them (not pages that send you away by themselves).
                    if (r.hasGesture()) { try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) {} }
                    return true;
                }
            });
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        body.addView(site, lp);
        Runnable fit = () -> { lp.topMargin = topBar.getHeight(); lp.bottomMargin = bottomBar.getHeight(); site.setLayoutParams(lp); };
        topBar.post(fit);
        site.loadUrl(url);
        bars(true);
    }

    /** While a chapter is open and in front: tell the team's Live view, once a minute. */
    final Runnable beat = new Runnable() {
        @Override public void run() {
            Api.Chapter c = current();
            if (c != null) Account.beat("manga", media, c.chapter);
            Net.MAIN.postDelayed(this, 60_000);
        }
    };
    @Override protected void onPause() { super.onPause(); Net.MAIN.removeCallbacks(beat); Account.beatStop(); }
    @Override protected void onResume() { super.onResume(); if (!pages.isEmpty()) { Net.MAIN.removeCallbacks(beat); Net.MAIN.post(beat); } }

    /** Reached the end: tick the chapter, move the tracker on, add it to history. */
    void done() {
        if (finished) return;
        finished = true;
        Api.Chapter c = current();
        if (c == null) return;
        Store.chapterFinished(media.id, c.chapter);
        try { int n = (int) Math.floor(Double.parseDouble(c.chapter)); if (n > 0) Store.progress(media, n); } catch (Exception ignored) {}
        Store.addHistory(media, "Chapter " + c.chapter);
        Account.status(media, "manga", c.chapter);
        Ui.toast(this, Ui.chapterLabel(c.chapter) + " finished ✓");
    }

    void showProgress(int p) {
        page = p;
        if (text) { pageText.setText(p + "%"); seek.setProgress(p); return; }
        int n = pages.size();
        pageText.setText(Math.min(p + 1, n) + " / " + n);
        seek.setProgress(Math.min(p, n - 1));
        for (int i = p + 1; i <= p + 3 && i < n; i++) Images.prefetch(pages.get(i));
    }

    void jump(int p) {
        if (text) {
            if (textScroll != null) textScroll.post(() -> {
                View c = textScroll.getChildAt(0);
                int max = c == null ? 0 : Math.max(0, c.getHeight() - textScroll.getHeight());
                textScroll.scrollTo(0, Math.round(max * p / 100f));
            });
            showProgress(p);
            return;
        }
        if (strip && listView != null) listView.setSelection(p); else showPage(p);
        showProgress(p);
    }

    // ---------- Layout ----------
    void layout(int at) {
        body.removeAllViews();
        listView = null; pageScroll = null; textScroll = null;
        if (text) buildText(); else if (strip) buildStrip(); else buildPaged();
        jump(at);
    }

    void buildStrip() {
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setSelector(android.R.color.transparent);
        listView.setFocusable(true);
        adapter = new StripAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((p, v, i, id) -> bars(!barsOn));
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int s) { if (s == SCROLL_STATE_TOUCH_SCROLL && barsOn) bars(false); }
            public void onScroll(AbsListView v, int first, int visible, int total) {
                if (pages.isEmpty()) return;
                int mid = v.pointToPosition(v.getWidth() / 2, v.getHeight() / 2);
                if (mid >= 0 && mid < pages.size()) showProgress(mid);
                // The end box is the last row: finished once it is mostly on screen.
                if (first + visible >= total && total > 0) {
                    View last = v.getChildAt(visible - 1);
                    if (last != null && last.getTag() instanceof String && last.getTop() < v.getHeight() - last.getHeight() / 2) { showProgress(pages.size() - 1); done(); }
                }
            }
        });
        body.addView(listView, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        listView.requestFocus();
    }

    class StripAdapter extends BaseAdapter {
        public int getCount() { return pages.size() + 1; }
        public Object getItem(int i) { return i; }
        public long getItemId(int i) { return i; }
        public int getViewTypeCount() { return 2; }
        public int getItemViewType(int i) { return i < pages.size() ? 0 : 1; }
        @Override public boolean isEnabled(int i) { return i < pages.size(); }

        public View getView(int i, View v, ViewGroup parent) {
            if (i >= pages.size()) return endView();
            LinearLayout box = v instanceof LinearLayout ? (LinearLayout) v : Ui.col(ReaderActivity.this);
            box.setLayoutParams(new AbsListView.LayoutParams(Ui.MATCH, Ui.WRAP));
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            fillPage(box, i);
            return box;
        }
    }

    /** Puts page i (as slices) into box; a placeholder of the right size until it's decoded. */
    void fillPage(LinearLayout box, int i) {
        box.removeAllViews();
        box.setTag(i);
        Integer known = heights.get(i);
        ProgressBar pb = new ProgressBar(ReaderActivity.this);
        FrameLayout ph = new FrameLayout(this);
        ph.addView(pb, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        box.addView(ph, new LinearLayout.LayoutParams(width, known != null ? known : Math.round(width * 1.45f)));
        String url = pages.get(i);
        Images.page(url, width, parts -> {
            if (!Integer.valueOf(i).equals(box.getTag())) return;
            box.removeAllViews();
            int full = 0;
            for (Bitmap b : parts) full += Math.round(b.getHeight() * (width / (float) b.getWidth()));
            // Page mode on a wide screen: shrink the page so all of it fits on screen.
            float k = 1f;
            int fit = body.getHeight();
            if (!strip && Ui.wide(this) && fit > 0 && full > fit) k = fit / (float) full;
            int w = Math.round(width * k), total = 0;
            for (Bitmap b : parts) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(b);
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                int h = Math.round(b.getHeight() * (w / (float) b.getWidth()));
                total += h;
                box.addView(iv, new LinearLayout.LayoutParams(w, h));
            }
            if (strip) heights.put(i, total);
        }, e -> {
            if (!Integer.valueOf(i).equals(box.getTag())) return;
            box.removeAllViews();
            TextView t = Ui.button(this, "Page " + (i + 1) + " didn't load · tap to retry", false, x -> fillPage(box, i));
            box.addView(t, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(40), 0, Ui.dp(40)));
        });
    }

    /** Light novels: the chapter as paragraphs in a comfortable column, with the end card under it. */
    void buildText() {
        textScroll = new ScrollView(this);
        textScroll.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.col(this);
        int side = Math.max(Ui.dp(20), (Ui.screenW(this) - Ui.dp(680)) / 2);
        col.setPadding(side, Ui.dp(96), side, 0);
        Api.Chapter c = current();
        TextView h = Ui.heading(this, c != null ? (c.title.isEmpty() ? Ui.chapterLabel(c.chapter) : Ui.chapterLabel(c.chapter) + " · " + c.title) : media.title, 22);
        col.addView(h, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(18)));
        android.graphics.Typeface serif = android.graphics.Typeface.SERIF;
        int words = 0;
        for (String para : pages) {
            TextView t = Ui.text(this, para, Prefs.novelSize(), 0xFFE4E6EF, false);
            t.setTypeface(serif);
            t.setLineSpacing(0, 1.55f);
            t.setTextIsSelectable(false);
            col.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(14)));
            words += para.split(" +").length;
        }
        col.addView(Ui.text(this, Math.max(1, Math.round(words / 230f)) + " min read", 12, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, 0));
        View end = endView();
        end.setLayoutParams(new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        col.addView(end);
        textScroll.addView(col);
        textScroll.setOnClickListener(v -> bars(!barsOn));
        col.setOnClickListener(v -> bars(!barsOn));
        textScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (Math.abs(y - oy) > 4 && barsOn) bars(false);
            int max = Math.max(1, col.getHeight() - textScroll.getHeight());
            showProgress(Math.min(100, Math.round(y * 100f / max)));
            if (y >= max - end.getHeight() / 2) done();
        });
        body.addView(textScroll, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        textScroll.requestFocus();
    }

    View endView() {
        LinearLayout end = Ui.col(this);
        end.setTag("end");
        end.setGravity(Gravity.CENTER);
        end.setPadding(Ui.dp(20), Ui.dp(60), Ui.dp(20), Ui.dp(90));
        end.setBackgroundColor(Ui.BG);
        Api.Chapter c = current();
        ImageView ok = Ui.icon(this, R.drawable.ic_check, android.graphics.Color.WHITE);
        ok.setBackground(Ui.accentButton(99));
        ok.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        end.addView(ok, Ui.lp(Ui.dp(56), Ui.dp(56), 0, 0, 0, Ui.dp(14)));
        TextView done = Ui.heading(this, (c != null ? Ui.chapterLabel(c.chapter) : "Chapter") + " finished", 22);
        done.setGravity(Gravity.CENTER);
        end.addView(done, Ui.lp(Ui.MATCH, Ui.WRAP));
        Api.Chapter nx = next(1);
        if (nx != null) {
            TextView b = Ui.button(this, "Next: " + Ui.chapterLabel(nx.chapter) + " ›", true, v -> open(nx.id));
            end.addView(b, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(16), 0, 0));
        } else end.addView(Ui.text(this, "You're all caught up.", 14, Ui.MUTED, false), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(12), 0, 0));
        end.addView(Ui.button(this, text ? "Back to the novel" : "Back to the manga", false, v -> finish()), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        end.setLayoutParams(new AbsListView.LayoutParams(Ui.MATCH, Ui.WRAP));
        return end;
    }

    // ---------- Page mode ----------
    GestureDetector gestures;

    void buildPaged() {
        pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageBox = Ui.col(this);
        pageBox.setGravity(Gravity.CENTER);
        pageScroll.addView(pageBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        body.addView(pageScroll, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapUp(MotionEvent e) {
                float x = e.getX() / body.getWidth();
                if (x < 0.3f) turn(Prefs.rtl() ? 1 : -1);
                else if (x > 0.7f) turn(Prefs.rtl() ? -1 : 1);
                else bars(!barsOn);
                return true;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(b.getX() - a.getX()) < Ui.dp(60)) return false;
                boolean left = b.getX() < a.getX();
                turn(left != Prefs.rtl() ? 1 : -1);
                return true;
            }
        });
        pageScroll.setOnTouchListener((v, e) -> { gestures.onTouchEvent(e); return false; });
    }

    void showPage(int p) {
        if (pageBox == null) return;
        page = Math.max(0, p);
        pageScroll.scrollTo(0, 0);
        if (page >= pages.size()) {
            pageBox.removeAllViews();
            pageBox.addView(endView(), new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            done();
            return;
        }
        fillPage(pageBox, page);
        showProgress(page);
    }

    void turn(int dir) {
        if (strip) return;
        int n = page + dir;
        if (n < 0) { neighbour(-1); return; }
        if (page >= pages.size() && dir > 0) { neighbour(1); return; }
        showPage(n);
    }

    // ---------- Remote / keyboard ----------
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        boolean inBars = topBar.hasFocus() || bottomBar.hasFocus();
        if (textScroll != null && !inBars) {
            int k = e.getKeyCode(), step = Math.round(textScroll.getHeight() * 0.8f);
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN || k == KeyEvent.KEYCODE_DPAD_RIGHT) { textScroll.smoothScrollBy(0, step); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_PAGE_UP || k == KeyEvent.KEYCODE_DPAD_LEFT) { textScroll.smoothScrollBy(0, -step); return true; }
        }
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (inBars) break;
                bars(!barsOn);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                if (inBars) { bars(false); return true; }
                if (strip && listView != null) { listView.smoothScrollBy(Math.round(listView.getHeight() * 0.8f), 250); return true; }
                if (pageScroll != null && pageScroll.canScrollVertically(1)) { pageScroll.smoothScrollBy(0, Math.round(pageScroll.getHeight() * 0.8f)); return true; }
                turn(1); return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_PAGE_UP:
                if (inBars) break;
                if (strip && listView != null) { listView.smoothScrollBy(-Math.round(listView.getHeight() * 0.8f), 250); return true; }
                if (pageScroll != null && pageScroll.canScrollVertically(-1)) { pageScroll.smoothScrollBy(0, -Math.round(pageScroll.getHeight() * 0.8f)); return true; }
                turn(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (inBars) break;
                if (strip) { listView.smoothScrollBy(Math.round(listView.getHeight() * 0.8f), 250); return true; }
                turn(Prefs.rtl() ? -1 : 1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (inBars) break;
                if (strip) { listView.smoothScrollBy(-Math.round(listView.getHeight() * 0.8f), 250); return true; }
                turn(Prefs.rtl() ? 1 : -1); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                neighbour(1); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                neighbour(-1); return true;
            case KeyEvent.KEYCODE_BACK:
                if (barsOn && inBars) { bars(false); return true; }
                break;
            default:
        }
        return super.dispatchKeyEvent(e);
    }
}
