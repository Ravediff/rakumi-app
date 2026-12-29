package dev.rakumi.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Home, Search, Library and Settings. A bar at the bottom in portrait, a rail on the side in landscape and on TVs. */
public class MainActivity extends Activity {

    FrameLayout content;
    LinearLayout nav;
    View scrim;
    float homeScrim = 0;
    int tab = 0, shown = -1;
    final View[] pages = new View[4];
    static final String[] TABS = {"Home", "Search", "Library", "Settings"};
    static final int[] ICONS = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_library, R.drawable.ic_settings};
    /** Home rows already loaded this session: rotating or coming back doesn't download them again. */
    static final Map<String, List<Media>> SHELVES = new HashMap<>();

    String libKind = "anime", libFilter = "current";
    boolean searchManga = false;
    String searchText = "", lastQuery = "";
    List<Media> searchResults = new ArrayList<>();
    final Runnable searchRun = this::runSearch;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Account.track(this);
        // Library or theme changed by a sync with the website: redraw what shows it.
        Sync.listener = theme -> {
            if (isFinishing()) return;
            if (theme) { Ui.init(this); themeSig = Theme.code(); java.util.Arrays.fill(pages, null); build(); return; }
            int s = shown; java.util.Arrays.fill(pages, null); shown = -1; show(s < 0 ? 0 : s);
        };
        build();
        openLink(getIntent());
        Net.MAIN.postDelayed(() -> { if (!isFinishing()) Updates.check(this, false); }, 2500);
        EpisodeJob.schedule(this);
        Net.MAIN.postDelayed(() -> { if (!isFinishing()) EpisodeJob.askPermission(this); }, 4000);
        Updates.whatsNew(this);
        Updates.announcement(this);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (q != null) searchText = q.getText().toString();
        Arrays.fill(pages, null);
        build();
    }

    void build() {
        boolean wide = Ui.wide(this);
        content = new FrameLayout(this);
        nav = wide ? Ui.col(this) : Ui.row(this);
        nav.setBackgroundColor(wide ? Ui.SURFACE : Ui.bgA(0xF7));
        if (wide) {
            nav.setGravity(Gravity.CENTER_HORIZONTAL);
            nav.setPadding(Ui.dp(6), Ui.dp(14), Ui.dp(6), Ui.dp(14));
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.mipmap.ic_launcher);
            logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            logo.setBackground(Ui.round(Ui.BG, 99));
            logo.setClipToOutline(true);
            nav.addView(logo, Ui.lp(Ui.dp(40), Ui.dp(40), 0, 0, 0, Ui.dp(18)));
        } else nav.setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(6), Ui.dp(8));
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            if (i == 3) addNavButton(wide, R.drawable.ic_chat, "Social", "social", v -> SocialActivity.open(this, "forum.html"));
            LinearLayout b = Ui.col(this);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            b.setBackground(Ui.focusable(Color.TRANSPARENT, 16));
            b.setFocusable(true);
            b.setClickable(true);
            b.setTag("tab");
            FrameLayout pill = new FrameLayout(this);
            ImageView ic = Ui.icon(this, ICONS[i], Ui.MUTED);
            pill.addView(ic, new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
            b.addView(pill, Ui.lp(Ui.dp(56), Ui.dp(30)));
            TextView label = Ui.text(this, TABS[i], 11, Ui.FAINT, true);
            b.addView(label, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
            b.setOnClickListener(v -> show(k));
            if (wide) nav.addView(b, Ui.lp(Ui.dp(72), Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(4)));
            else nav.addView(b, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
        LinearLayout root;
        if (wide) {
            root = Ui.row(this);
            root.setGravity(Gravity.TOP);
            root.addView(nav, new LinearLayout.LayoutParams(Ui.WRAP, Ui.MATCH));
            root.addView(content, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
            Ui.pad(nav, true, true, false, true);
            Ui.pad(content, false, false, true, true);
        } else {
            root = Ui.col(this);
            root.addView(content, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
            root.addView(nav, Ui.lp(Ui.MATCH, Ui.WRAP));
            Ui.pad(nav, true, false, true, true);
            Ui.pad(content, true, false, true, false);
        }
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        themeSig = Theme.code();
        wallpaper(frame);
        frame.addView(root, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        scrim = Ui.statusScrim(this);
        frame.addView(scrim);
        setContentView(frame);
        shown = -1;
        show(tab);
    }

    @Override
    protected void onNewIntent(Intent intent) { super.onNewIntent(intent); openLink(intent); }

    String themeSig = "";

    /** Your anime wallpaper (Theme studio) behind the tabs: blurred on Android 12+, darkened by the theme's colour. */
    void wallpaper(FrameLayout frame) {
        String url = Theme.wallUrl();
        if (url.isEmpty() || Ui.isTv()) return;
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (Build.VERSION.SDK_INT >= 31 && Theme.blur() > 0)
            img.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(Ui.dp(Theme.blur()) / 2f, Ui.dp(Theme.blur()) / 2f, android.graphics.Shader.TileMode.CLAMP));
        Images.load(img, url, Ui.screenW(this));
        frame.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View dim = new View(this);
        int a = Math.round(Math.max(Theme.dim(), Ui.LIGHT ? 75 : 0) * 2.55f);
        dim.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, Ui.bgA(Math.round(a * .85f)), Ui.bgA(a), Ui.bgA(Math.min(255, a + 30))));
        frame.addView(dim, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    /**
     * Rakumi website links open the matching screen: anime / manga pages, a shared episode (at its moment),
     * and chats, friends, playlists and profiles in the Social screen.
     */
    void openLink(Intent i) {
        // From the Social screen's bar: switch to that tab.
        int want = i == null ? -1 : i.getIntExtra("tab", -1);
        if (want >= 0 && want < TABS.length && nav != null) { i.removeExtra("tab"); if (want == 3) { pages[3] = null; shown = -1; } show(want); return; }
        Uri u = i == null ? null : i.getData();
        if (u == null) return;
        String path = u.getPath() == null ? "" : u.getPath();
        for (String p : new String[]{"chats", "friends", "lists", "profile", "forum", "levels", "rewind", "calendar", "whatsnew"}) {
            if (path.contains("/" + p)) {
                String page = p + ".html" + (u.getEncodedQuery() != null ? "?" + u.getEncodedQuery() : "") + (u.getEncodedFragment() != null ? "#" + u.getEncodedFragment() : "");
                SocialActivity.open(this, page);
                return;
            }
        }
        try {
            int id = Integer.parseInt(u.getQueryParameter("id"));
            boolean manga = path.contains("manga") || path.contains("read");
            Intent d = new Intent(this, DetailsActivity.class).putExtra("id", id).putExtra("manga", manga);
            if (path.contains("watch")) {
                try { d.putExtra("play", Integer.parseInt(u.getQueryParameter("ep"))); } catch (Exception e) { d.putExtra("play", 1); }
                try { d.putExtra("t", Integer.parseInt(u.getQueryParameter("t"))); } catch (Exception ignored) {}
            }
            startActivity(d);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        Updates.resume(this);
        Sync.check();
        // Back from the Theme studio with a new look: redraw everything in it.
        if (!themeSig.equals(Theme.code())) { Ui.init(this); Arrays.fill(pages, null); build(); return; }
        if (shown == 3) { pages[3] = null; shown = -1; show(3); }
        // Progress may have changed in the reader or player: rebuild what shows it.
        if (shown == 0 && pages[0] != null) refreshContinue();
        if (shown == 0 && pages[0] != null && trailerView == null) armTrailer();
        if (shown == 2) { pages[2] = null; shown = -1; show(2); }
    }

    /** A bar button that opens another screen rather than switching tabs. */
    void addNavButton(boolean wide, int iconRes, String label, String tag, View.OnClickListener l) {
        LinearLayout b = Ui.col(this);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
        b.setBackground(Ui.focusable(Color.TRANSPARENT, 16));
        b.setFocusable(true);
        b.setClickable(true);
        b.setTag(tag);
        FrameLayout pill = new FrameLayout(this);
        pill.addView(Ui.icon(this, iconRes, Ui.MUTED), new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
        b.addView(pill, Ui.lp(Ui.dp(56), Ui.dp(30)));
        b.addView(Ui.text(this, label, 11, Ui.FAINT, true), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
        b.setOnClickListener(l);
        if (wide) nav.addView(b, Ui.lp(Ui.dp(72), Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(4)));
        else nav.addView(b, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
    }

    void show(int k) {
        if (k == shown) return;
        tab = shown = k;
        if (k != 0) dropTrailer(); else if (trailerView == null && heroPick != null) armTrailer();
        int n = 0;
        for (int i = 0; i < nav.getChildCount(); i++) {
            View c = nav.getChildAt(i);
            if (!"tab".equals(c.getTag())) continue;
            LinearLayout b = (LinearLayout) c;
            boolean on = n++ == k;
            FrameLayout pill = (FrameLayout) b.getChildAt(0);
            pill.setBackground(on ? Ui.round(0x33000000 | (Ui.ACCENT & 0xFFFFFF), 99) : null);
            ((ImageView) pill.getChildAt(0)).setImageTintList(ColorStateList.valueOf(on ? Ui.ACCENT : Ui.MUTED));
            ((TextView) b.getChildAt(1)).setTextColor(on ? Ui.TEXT : Ui.FAINT);
        }
        if (pages[k] == null) pages[k] = k == 0 ? home() : k == 1 ? search() : k == 2 ? library() : settings();
        content.removeAllViews();
        content.addView(pages[k]);
        scrim.setAlpha(k == 0 ? homeScrim : 1f);
    }

    @Override
    public void onBackPressed() {
        if (shown != 0) show(0); else super.onBackPressed();
    }

    /** A page with the status-bar height added on top. */
    LinearLayout page(int sidePad) {
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(sidePad), Ui.dp(14), Ui.dp(sidePad), 0);
        Ui.pad(col, false, true, false, false);
        return col;
    }

    // ---------- Home ----------
    LinearLayout homeList, continueBox;
    FrameLayout hero;
    static boolean homeManga = false;
    static List<Api.Update> LATEST;

    void setHomeManga(boolean m) {
        if (homeManga == m) return;
        homeManga = m;
        pages[0] = null; shown = -1; show(0);
    }

    /** Newest chapters on WeebCentral, matched to AniList: tap opens the manga page. */
    void latestShelf() {
        FrameLayout slot = new FrameLayout(this);
        homeList.addView(slot, Ui.lp(Ui.MATCH, Ui.WRAP));
        fillLatest(slot);
    }

    void fillLatest(FrameLayout slot) {
        slot.removeAllViews();
        if (LATEST != null) { if (!LATEST.isEmpty()) slot.addView(latestView(LATEST)); return; }
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
        slot.addView(pb, new FrameLayout.LayoutParams(Ui.dp(28), Ui.dp(28), Gravity.CENTER));
        slot.setMinimumHeight(Ui.dp(80));
        Net.bg(Api::latestManga, list -> {
            LATEST = list;
            slot.removeAllViews();
            slot.setMinimumHeight(0);
            if (!list.isEmpty()) slot.addView(latestView(list));
        }, e -> { slot.removeAllViews(); slot.addView(Ui.retry(this, "Recently updated didn't load.", () -> fillLatest(slot))); });
    }

    View latestView(List<Api.Update> list) {
        List<Media> ms = new ArrayList<>(); List<String> bs = new ArrayList<>();
        for (Api.Update u : list) { ms.add(u.m); bs.add("CH " + u.chapter + (u.at > 0 ? " · " + Ui.ago(u.at) : "")); }
        return Ui.shelf(this, "Recently updated", ms, bs, () -> allUpdates(list));
    }

    /** Every recently updated chapter, newest first, as a full-screen list. */
    void allUpdates(List<Api.Update> list) {
        android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout col = Ui.col(this);
        col.setBackgroundColor(Ui.BG);
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(8), Ui.dp(28), Ui.dp(16), Ui.dp(8));
        top.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, 0, v -> d.dismiss()), Ui.lp(Ui.dp(44), Ui.dp(44)));
        LinearLayout titles = Ui.col(this);
        titles.addView(Ui.heading(this, "Recently updated", 22));
        titles.addView(Ui.text(this, list.size() + " new chapters · from WeebCentral", 12, Ui.FAINT, false));
        top.addView(titles, Ui.lp(0, Ui.WRAP, Ui.dp(8), 0, 0, 0));
        ((LinearLayout.LayoutParams) titles.getLayoutParams()).weight = 1;
        col.addView(top);
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout rows = Ui.col(this);
        rows.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(24));
        for (Api.Update u : list) {
            LinearLayout r = Ui.row(this);
            r.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            r.setFocusable(true); r.setClickable(true);
            r.setBackground(Ui.round(0, 14));
            r.setOnFocusChangeListener((v, f) -> v.setBackground(Ui.round(f ? Ui.SURFACE2 : 0, 14)));
            r.setOnClickListener(v -> { d.dismiss(); Ui.openDetails(this, u.m); });
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(Ui.round(Ui.SURFACE, 8));
            img.setClipToOutline(true);
            Images.load(img, u.m.cover, Ui.dp(60));
            r.addView(img, Ui.lp(Ui.dp(60), Ui.dp(86)));
            LinearLayout info = Ui.col(this);
            TextView t = Ui.text(this, u.m.title, 15, Ui.TEXT, true);
            t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(t);
            TextView ch = Ui.text(this, "Chapter " + u.chapter, 13, Ui.ACCENT, true);
            info.addView(ch, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
            info.addView(Ui.text(this, (u.at > 0 ? Ui.ago(u.at) + " ago · " : "") + u.m.kindLabel(), 12, Ui.FAINT, false));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            ip.setMargins(Ui.dp(14), 0, 0, 0);
            r.addView(info, ip);
            rows.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        sc.addView(rows);
        col.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        d.setContentView(col);
        d.show();
    }

    // ---------- Rakumi's pulse: online count and most-played anime (same data as the website) ----------
    static JSONObject PULSE;
    static long PULSE_AT;
    TextView onlineTv;
    String topPeriod = "week";

    void withPulse(Net.Done<JSONObject> use) {
        if (PULSE != null && System.currentTimeMillis() - PULSE_AT < 60_000) { use.ok(PULSE); return; }
        Net.bg(() -> Account.call("pulse", null, false), d -> { PULSE = d; PULSE_AT = System.currentTimeMillis(); use.ok(d); }, e -> {});
    }

    void showOnline(JSONObject d) {
        if (onlineTv == null) return;
        int n = d.optInt("online"), w = d.optInt("watching");
        if (n <= 0) { onlineTv.setVisibility(View.GONE); return; }
        android.text.SpannableString sp = new android.text.SpannableString("● " + n + " online" + (w > 0 && Ui.screenW(this) >= Ui.dp(420) ? " · " + w + " watching" : ""));
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xFF4ADE80), 0, 1, 0);
        onlineTv.setText(sp);
        onlineTv.setVisibility(View.VISIBLE);
    }

    /** "Top on Rakumi": a ranked list (not another shelf) of the anime played most on Rakumi. */
    void rakumiTop() {
        LinearLayout box = Ui.col(this);
        homeList.addView(box, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(22), Ui.dp(16), 0));
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.heading(this, "Top on Rakumi", 18), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        LinearLayout seg = Ui.row(this);
        seg.setBackground(Ui.round(Ui.SURFACE, 99));
        seg.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        head.addView(seg);
        box.addView(head);
        LinearLayout list = Ui.col(this);
        box.addView(list, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            seg.removeAllViews();
            String[][] ps = {{"day", "Today"}, {"week", "Week"}, {"month", "Month"}};
            for (String[] p : ps) seg.addView(segment(p[1], p[0].equals(topPeriod), v -> { topPeriod = p[0]; draw[0].run(); }));
            list.removeAllViews();
            ProgressBar pb = new ProgressBar(this);
            pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
            list.addView(pb, Ui.lp(Ui.dp(28), Ui.dp(28), 0, Ui.dp(16), 0, Ui.dp(16)));
            final String period = topPeriod;
            withPulse(d -> {
                org.json.JSONArray top = d.optJSONObject("top") == null ? null : d.optJSONObject("top").optJSONArray(period);
                if (top == null || top.length() < 3) { if (period.equals(topPeriod)) { list.removeAllViews(); list.addView(Ui.text(this, "Not enough plays yet for this period.", 13, Ui.FAINT, false)); } return; }
                java.util.List<Integer> ids = new java.util.ArrayList<>();
                java.util.Map<Integer, Integer> plays = new java.util.HashMap<>();
                for (int i = 0; i < Math.min(10, top.length()); i++) { org.json.JSONObject x = top.optJSONObject(i); if (x != null && x.optInt("i") > 0) { ids.add(x.optInt("i")); plays.put(x.optInt("i"), x.optInt("n")); } }
                Net.bg(() -> {
                    org.json.JSONArray a = new org.json.JSONArray();
                    for (int id : ids) a.put(id);
                    java.util.Map<Integer, Media> by = new java.util.HashMap<>();
                    for (Media m : Api.list(Api.vars("ANIME", null).put("ids", a))) by.put(m.id, m);
                    java.util.List<Media> out = new java.util.ArrayList<>();
                    for (int id : ids) if (by.containsKey(id)) out.add(by.get(id));
                    return out;
                }, ms -> {
                    if (!period.equals(topPeriod)) return;
                    list.removeAllViews();
                    int max = 1;
                    for (Media m : ms) max = Math.max(max, plays.get(m.id));
                    for (int i = 0; i < ms.size(); i++) list.addView(topRow(i + 1, ms.get(i), plays.get(ms.get(i).id), max), Ui.lp(Ui.MATCH, Ui.WRAP, 0, i == 0 ? 0 : Ui.dp(6), 0, 0));
                }, e -> { if (period.equals(topPeriod)) { list.removeAllViews(); list.addView(Ui.retry(this, "Top on Rakumi didn't load.", draw[0])); } });
            });
        };
        draw[0].run();
    }

    String boardBy = "week";

    /** The user leaderboard (top 5 by XP), like on rakumi.net's Home. Hides itself if the account server can't be reached. */
    void rakumiBoard() {
        LinearLayout box = Ui.col(this);
        homeList.addView(box, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(22), Ui.dp(16), 0));
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.heading(this, "Leaderboard", 18), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        LinearLayout seg = Ui.row(this);
        seg.setBackground(Ui.round(Ui.SURFACE, 99));
        seg.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        head.addView(seg);
        box.addView(head);
        LinearLayout list = Ui.col(this);
        box.addView(list, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        TextView all = Ui.text(this, "See all, quests and badges", 14, Ui.ACCENT, true);
        all.setPadding(0, Ui.dp(10), 0, Ui.dp(4));
        all.setFocusable(true); all.setClickable(true);
        all.setOnClickListener(v -> SocialActivity.open(this, "levels.html"));
        box.addView(all);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            seg.removeAllViews();
            String[][] ps = {{"week", "Week"}, {"all", "All time"}};
            for (String[] p : ps) seg.addView(segment(p[1], p[0].equals(boardBy), v -> { boardBy = p[0]; draw[0].run(); }));
            list.removeAllViews();
            ProgressBar pb = new ProgressBar(this);
            pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
            list.addView(pb, Ui.lp(Ui.dp(28), Ui.dp(28), 0, Ui.dp(16), 0, Ui.dp(16)));
            final String by = boardBy;
            Net.bg(() -> Account.call("leaderboard?by=" + by, null, Account.signedIn()), d -> {
                if (!by.equals(boardBy)) return;
                list.removeAllViews();
                org.json.JSONArray a = d.optJSONArray("list");
                if (a == null || a.length() == 0) { list.addView(Ui.text(this, "No one yet. Watch something to be first.", 13, Ui.FAINT, false)); return; }
                JSONObject me = Account.me();
                for (int i = 0; i < Math.min(5, a.length()); i++) {
                    JSONObject r = a.optJSONObject(i);
                    if (r == null || r.optJSONObject("user") == null) continue;
                    list.addView(boardRow(i + 1, r, me != null && me.optString("id").equals(r.optJSONObject("user").optString("id")), "all".equals(by)), Ui.lp(Ui.MATCH, Ui.WRAP, 0, i == 0 ? 0 : Ui.dp(6), 0, 0));
                }
            }, e -> { if (by.equals(boardBy)) homeList.removeView(box); });
        };
        draw[0].run();
    }

    /** Someone's profile picture, over their initial (which stays if there's no picture or it doesn't load). */
    FrameLayout face(JSONObject u) {
        String name = u.optString("name", "?");
        TextView av = Ui.text(this, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(), 14, Color.WHITE, true);
        av.setGravity(Gravity.CENTER);
        int col = Ui.ACCENT;
        try { if (u.optString("color").matches("[0-9a-fA-F]{6}")) col = 0xFF000000 | Integer.parseInt(u.optString("color"), 16); } catch (Exception ignored) {}
        av.setBackground(Ui.round(col, 99));
        FrameLayout face = new FrameLayout(this);
        face.addView(av, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        if (u.has("pic") && u.optString("id").matches("[0-9a-zA-Z]{6,40}")) {
            // Their profile picture, over the initial (which stays if it doesn't load).
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackground(Ui.round(0, 99));
            pic.setClipToOutline(true);
            face.addView(pic, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            Images.load(pic, Net.PROXY + "/acct/pic/" + u.optString("id") + "?v=" + u.optLong("pic"), Ui.dp(32));
        }
        return face;
    }

    /** Rewind, your year in slides: on Home from 31 December to the end of January, if there is something to look back on. */
    void rewindCard() {
        Calendar c = Calendar.getInstance();
        int mo = c.get(Calendar.MONTH), y = mo == Calendar.JANUARY ? c.get(Calendar.YEAR) - 1 : mo == Calendar.DECEMBER && c.get(Calendar.DAY_OF_MONTH) == 31 ? c.get(Calendar.YEAR) : 0;
        if (y == 0 || !Store.anyIn(y)) return;
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        row.setBackground(Ui.accentButton(14));
        row.setFocusable(true); row.setClickable(true);
        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, "Your " + y + " Rewind is here", 16, Color.WHITE, true));
        t.addView(Ui.text(this, "What you watched and read this year", 13, 0xE6FFFFFF, false), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(2), 0, 0));
        row.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        row.addView(Ui.icon(this, R.drawable.ic_play, Color.WHITE), Ui.lp(Ui.dp(22), Ui.dp(22)));
        row.setOnClickListener(v -> SocialActivity.open(this, "rewind.html"));
        homeList.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(16), Ui.dp(16), 0));
    }

    /** "From the forum": the question of the week, and the latest threads. It comes with the pulse. */
    void rakumiForum() {
        LinearLayout box = Ui.col(this);
        homeList.addView(box, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(22), Ui.dp(16), 0));
        box.setVisibility(View.GONE);
        withPulse(d -> {
            JSONObject f = d.optJSONObject("forum");
            if (f == null) return;
            box.removeAllViews();
            box.setVisibility(View.VISIBLE);
            box.addView(Ui.heading(this, "From the forum", 18));
            JSONObject w = f.optJSONObject("week"), users = f.optJSONObject("users");
            if (w != null) {
                LinearLayout q = Ui.col(this);
                q.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
                q.setBackground(Ui.focusable(Ui.SURFACE2, 14));
                q.setFocusable(true); q.setClickable(true);
                q.addView(Ui.text(this, "Question of the week", 12, Ui.ACCENT, true));
                q.addView(Ui.text(this, w.optString("title"), 16, Ui.TEXT, true), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(3), 0, Ui.dp(3)));
                int n = w.optInt("replies");
                q.addView(Ui.text(this, n > 0 ? "Answers: " + n : "Be the first to answer", 12, Ui.MUTED, false));
                q.setOnClickListener(v -> SocialActivity.open(this, "forum.html?t=" + Uri.encode(w.optString("id"))));
                box.addView(q, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
            }
            org.json.JSONArray a = f.optJSONArray("threads");
            for (int i = 0, n = 0; a != null && i < a.length() && n < 3; i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null || (w != null && x.optString("id").equals(w.optString("id")))) continue;
                String by = x.isNull("lastuid") || x.optString("lastuid").isEmpty() ? x.optString("uid") : x.optString("lastuid");
                JSONObject u = users == null ? null : users.optJSONObject(by);
                if (u == null) u = new JSONObject();
                View row = forumRow(face(u), x.optString("title"), (u.has("code") || "rakumi".equals(u.optString("id")) ? u.optString("name") : "Deleted user") + " · Replies: " + x.optInt("replies"), "forum.html?t=" + Uri.encode(x.optString("id")));
                box.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
                n++;
            }
            box.addView(forumRow(Ui.icon(this, R.drawable.ic_forum, Ui.ACCENT), "Start a thread", "Ask something, recommend a show", "forum.html?new=1"), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
        });
    }

    View forumRow(View lead, String title, String sub, String page) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        row.setBackground(Ui.focusable(Ui.SURFACE, 14));
        row.setFocusable(true); row.setClickable(true);
        row.setOnClickListener(v -> SocialActivity.open(this, page));
        int s = lead instanceof FrameLayout ? 34 : 24, m = (34 - s) / 2;
        row.addView(lead, Ui.lp(Ui.dp(s), Ui.dp(s), Ui.dp(m), 0, Ui.dp(12 + m), 0));
        LinearLayout c = Ui.col(this);
        TextView t = Ui.text(this, title, 14, Ui.TEXT, true);
        t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t);
        c.addView(Ui.text(this, sub, 12, Ui.MUTED, false));
        row.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        return row;
    }

    /** legend: the All time board, where the top 3 get more (a halo in their metal, a faster shine, a sparkle). */
    View boardRow(int rank, JSONObject r, boolean mine, boolean legend) {
        JSONObject u = r.optJSONObject("user");
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        row.setBackground(mine ? Ui.round(Ui.SURFACE2, 14) : Ui.focusable(Ui.SURFACE, 14));
        row.setFocusable(true); row.setClickable(true);
        row.setOnClickListener(v -> SocialActivity.open(this, "profile.html#@" + u.optString("code")));
        TextView n = Ui.text(this, String.valueOf(rank), 15, rank <= 3 ? Ui.ACCENT : Ui.MUTED, true);
        n.setGravity(Gravity.CENTER);
        row.addView(n, Ui.lp(Ui.dp(26), Ui.WRAP));
        String name = u.optString("name", "?");
        FrameLayout face = face(u);
        row.addView(face, Ui.lp(Ui.dp(32), Ui.dp(32), Ui.dp(6), 0, Ui.dp(10), 0));
        // The name and its effects, as on rakumi.net: a gold/silver/bronze shine for the top 3 (a crown on #1),
        // a fire aura for long streaks, a petal for owners, then the streak and one tag (Owner, Team or Founder).
        LinearLayout who = Ui.row(this);
        who.setGravity(Gravity.CENTER_VERTICAL);
        int st = r.optInt("streak");
        boolean owner = r.optBoolean("owner"), founder = r.optBoolean("founder"), team = u.optBoolean("admin");
        TextView nm = Ui.text(this, (rank == 1 ? "👑 " : "") + (owner ? "🌸 " : "") + name, 14, Ui.TEXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        nm.setMaxWidth(Ui.dp(150));  // leaves room for the streak and tag after a long name
        int metal = rank == 1 ? 0xFFF5C542 : rank == 2 ? 0xFFB8C2CF : 0xFFD98A45, light = rank == 1 ? 0xFFFFF7CF : rank == 2 ? 0xFFFFFFFF : 0xFFFFE0C2;
        boolean legendTop = legend && rank <= 3;
        if (rank <= 3) shine(nm, metal, light, rank * 600L, legendTop ? 2000 : 3200);
        if (st >= 7) aura(nm, st >= 30);
        else if (legendTop) halo(nm, metal);
        who.addView(nm, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) nm.getLayoutParams()).weight = 0;
        ((LinearLayout.LayoutParams) nm.getLayoutParams()).width = Ui.WRAP;
        if (legendTop) {
            TextView sp = Ui.text(this, "✦", 11, light, true);
            sp.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            who.addView(sp, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(3), 0, 0, 0));
            android.animation.ObjectAnimator tw = android.animation.ObjectAnimator.ofPropertyValuesHolder(sp,
                    android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 0.15f, 1f, 0.15f), android.animation.PropertyValuesHolder.ofFloat(View.ROTATION, 0f, 90f, 180f),
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 0.5f, 1.15f, 0.5f), android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.5f, 1.15f, 0.5f));
            tw.setDuration(2400); tw.setStartDelay(rank * 500L); tw.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            loop(sp, tw);
        }
        if (st >= 3) {
            TextView fire = Ui.text(this, "🔥" + st, 12, 0xFFFF9A3C, true);
            fire.setContentDescription(st + "-day streak");
            who.addView(fire, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(6), 0, 0, 0));
            android.animation.ObjectAnimator f = android.animation.ObjectAnimator.ofPropertyValuesHolder(fire,
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.1f, 0.96f, 1f), android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.1f, 0.96f, 1f));
            f.setDuration(1300); f.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            loop(fire, f);
        }
        String tag = owner ? "OWNER" : team ? "TEAM" : founder ? "FOUNDER" : null;
        if (tag != null) {
            TextView tg = Ui.text(this, tag, 9, Color.WHITE, true);
            tg.setLetterSpacing(0.08f);
            tg.getPaint().setTextSkewX(-0.2f);
            tg.setBackground(Ui.round(owner ? 0xFFFF5C8A : team ? Ui.ACCENT : 0xFFF54242, 4));
            tg.setPadding(Ui.dp(6), Ui.dp(1), Ui.dp(7), Ui.dp(1));
            who.addView(tg, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(6), 0, 0, 0));
        }
        row.addView(who, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView lv = Ui.text(this, "Lv " + r.optInt("level", 1), 12, Ui.TEXT, true);
        lv.setBackground(Ui.round(Ui.SURFACE2, 99));
        lv.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        row.addView(lv, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(8), 0, Ui.dp(10), 0));
        row.addView(Ui.text(this, String.format(java.util.Locale.US, "%,d XP", r.optLong("score")), 13, Ui.MUTED, true));
        return row;
    }

    /** Runs an animation while the view is on screen (and not when the phone asks for less motion). */
    void loop(View v, android.animation.Animator an) {
        if (android.provider.Settings.Global.getFloat(getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return;
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View x) { if (!an.isStarted()) an.start(); }
            @Override public void onViewDetachedFromWindow(View x) { an.cancel(); }
        });
        if (v.isAttachedToWindow()) an.start();
    }

    /** A metal shine sweeping across the text. */
    void shine(TextView t, int base, int light, long delay, long dur) {
        t.setTextColor(base);
        android.graphics.Matrix mx = new android.graphics.Matrix();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(-1f, 2f);
        a.setDuration(dur); a.setStartDelay(delay); a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        a.setInterpolator(new android.view.animation.LinearInterpolator());
        a.addUpdateListener(an -> {
            float w = Math.max(1, t.getWidth());
            if (!(t.getPaint().getShader() instanceof android.graphics.LinearGradient))
                t.getPaint().setShader(new android.graphics.LinearGradient(0, 0, w * 0.5f, 0, new int[]{base, light, base}, new float[]{0.2f, 0.5f, 0.8f}, android.graphics.Shader.TileMode.CLAMP));
            mx.setTranslate((float) an.getAnimatedValue() * w - w * 0.25f, 0);
            t.getPaint().getShader().setLocalMatrix(mx);
            t.invalidate();
        });
        loop(t, a);
    }

    /** A slow glow in the name's metal colour, for the all-time top 3. */
    void halo(TextView t, int metal) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(2f, 9f);
        a.setDuration(2600); a.setRepeatCount(android.animation.ValueAnimator.INFINITE); a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        a.addUpdateListener(an -> t.setShadowLayer((float) an.getAnimatedValue(), 0, 0, (metal & 0x00FFFFFF) | 0xD0000000));
        loop(t, a);
    }

    /** A flickering fire glow around the name for long streaks. */
    void aura(TextView t, boolean big) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(big ? 3f : 1.5f, big ? 12f : 7f);
        a.setDuration(big ? 1100 : 1600); a.setRepeatCount(android.animation.ValueAnimator.INFINITE); a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        a.addUpdateListener(an -> t.setShadowLayer((float) an.getAnimatedValue(), 0, 0, big ? 0xF2FF3C1E : 0xD9FF781E));
        loop(t, a);
    }

    View topRow(int rank, Media m, int plays, int max) {
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        r.setBackground(Ui.focusable(Ui.SURFACE, 14));
        r.setFocusable(true); r.setClickable(true);
        r.setOnClickListener(v -> Ui.openDetails(this, m));
        int rc = rank == 1 ? 0xFFF5C451 : rank == 2 ? 0xFFC9D1DC : rank == 3 ? 0xFFE0975A : Ui.FAINT;
        TextView num = Ui.text(this, String.valueOf(rank), 22, rc, true);
        num.setGravity(Gravity.CENTER);
        r.addView(num, Ui.lp(Ui.dp(38), Ui.WRAP));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(Ui.round(Ui.SURFACE2, 8));
        img.setClipToOutline(true);
        Images.load(img, m.cover, Ui.dp(44));
        r.addView(img, Ui.lp(Ui.dp(44), Ui.dp(62)));
        LinearLayout info = Ui.col(this);
        TextView t = Ui.text(this, m.title, 14, Ui.TEXT, true);
        t.setMaxLines(1); t.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(t);
        TextView mt = Ui.text(this, m.meta(), 12, Ui.FAINT, false);
        mt.setMaxLines(1); mt.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(mt);
        FrameLayout bar = new FrameLayout(this);
        bar.setBackground(Ui.round(Ui.SURFACE2, 2));
        View fill = new View(this);
        fill.setBackground(Ui.round(Ui.ACCENT, 2));
        bar.addView(fill, new FrameLayout.LayoutParams(0, Ui.MATCH));
        float frac = Math.max(0.06f, plays / (float) max);
        bar.post(() -> { fill.getLayoutParams().width = Math.round(bar.getWidth() * frac); fill.requestLayout(); });
        info.addView(bar, Ui.lp(Ui.MATCH, Ui.dp(4), 0, Ui.dp(6), 0, 0));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
        ip.setMargins(Ui.dp(12), 0, Ui.dp(12), 0);
        r.addView(info, ip);
        LinearLayout pc = Ui.col(this);
        pc.setGravity(Gravity.END);
        pc.addView(Ui.text(this, String.valueOf(plays), 15, Ui.TEXT, true));
        pc.addView(Ui.text(this, "plays", 11, Ui.FAINT, false));
        r.addView(pc);
        return r;
    }

    View home() {
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        // The strip behind the status bar fades in as the banner scrolls away.
        homeScrim = 0;
        sc.setOnScrollChangeListener((v, x, y, ox, oy) -> { homeScrim = Math.min(1f, y / (float) Ui.dp(220)); if (shown == 0) scrim.setAlpha(homeScrim); });
        homeList = Ui.col(this);
        homeList.setPadding(0, 0, 0, Ui.dp(28));
        buildHero();
        rewindCard();
        continueBox = Ui.col(this);
        homeList.addView(continueBox);
        refreshContinue();
        try {
            Calendar c = Calendar.getInstance();
            int mo = c.get(Calendar.MONTH);
            String season = mo < 3 ? "WINTER" : mo < 6 ? "SPRING" : mo < 9 ? "SUMMER" : "FALL";
            if (!homeManga) {
                shelf("Trending anime", Api.vars("ANIME", "TRENDING_DESC"), true);
                rakumiForum();
                rakumiTop();
                rakumiBoard();
                shelf("Popular this season", Api.vars("ANIME", "POPULARITY_DESC").put("season", season).put("year", c.get(Calendar.YEAR)), false);
                shelf("Airing now", Api.vars("ANIME", "POPULARITY_DESC").put("status", "RELEASING"), false, () -> SocialActivity.open(this, "calendar.html"));
                shelf("Top rated anime", Api.vars("ANIME", "SCORE_DESC"), false);
                shelf("Movies", Api.vars("ANIME", "POPULARITY_DESC").put("format", "MOVIE"), false);
                shelf("All-time popular anime", Api.vars("ANIME", "POPULARITY_DESC"), false);
            } else {
                latestShelf();
                shelf("Trending manga", Api.vars("MANGA", "TRENDING_DESC"), true);
                shelf("Popular manga", Api.vars("MANGA", "POPULARITY_DESC").put("country", "JP"), false);
                shelf("Popular manhwa", Api.vars("MANGA", "POPULARITY_DESC").put("country", "KR"), false);
                shelf("Popular manhua", Api.vars("MANGA", "POPULARITY_DESC").put("country", "CN"), false);
                shelf("Light novels", Api.vars("MANGA", "POPULARITY_DESC").put("format", "NOVEL"), false);
                shelf("Top rated manga", Api.vars("MANGA", "SCORE_DESC"), false);
            }
        } catch (Exception ignored) {}
        // Community card at the bottom of Home.
        LinearLayout cc = Ui.col(this);
        cc.setBackground(Ui.round(Ui.SURFACE, 20));
        cc.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
        cc.addView(Ui.heading(this, "Join the Rakumi community", 18));
        cc.addView(Ui.text(this, "News, requests and help on Discord. Like Rakumi? A coffee keeps it free.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(14)));
        cc.addView(communityButtons(), Ui.lp(Ui.MATCH, Ui.WRAP));
        homeList.addView(cc, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(28), Ui.dp(16), 0));
        sc.addView(homeList);
        return sc;
    }

    /** The big banner at the top: the #1 trending anime. */
    void buildHero() {
        boolean wide = Ui.wide(this);
        hero = new FrameLayout(this);
        int h = wide ? Math.round(Ui.screenH(this) * 0.66f) : Math.round(Ui.screenW(this) * 1.0f);
        homeList.addView(hero, Ui.lp(Ui.MATCH, h));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(Ui.SURFACE);
        hero.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View shade = new View(this);
        shade.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, Ui.LIGHT ? Ui.bgA(0xC8) : 0x99000000, Ui.LIGHT ? Ui.bgA(0x40) : 0x00000000, Ui.bgA(0x66), Ui.BG));
        hero.addView(shade, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View edge = new View(this);
        edge.setBackgroundColor(Ui.BG);
        hero.addView(edge, new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(3), Gravity.BOTTOM));
        if (wide) {
            View side = new View(this);
            side.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, Ui.bgA(0xF2), Ui.bgA(0x99), Ui.bgA(0x00)));
            hero.addView(side, new FrameLayout.LayoutParams(Math.round(Ui.screenW(this) * 0.62f), Ui.MATCH));
        }
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(18), Ui.dp(12), Ui.dp(18), 0);
        Ui.pad(top, false, true, false, false);
        LinearLayout brand = Ui.col(this);
        boolean roomy = Ui.screenW(this) >= Ui.dp(420);
        TextView logo = Ui.text(this, "RAKUMI", roomy ? 22 : 18, Ui.TEXT, true);
        logo.setLetterSpacing(roomy ? 0.18f : 0.08f);
        logo.setMaxLines(1);
        logo.setAutoSizeTextTypeUniformWithConfiguration(11, roomy ? 22 : 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        brand.addView(logo, Ui.lp(Ui.MATCH, Ui.dp(roomy ? 30 : 26)));
        onlineTv = Ui.text(this, "", 11, Ui.LIGHT ? Ui.MUTED : 0xDDFFFFFF, true);
        onlineTv.setVisibility(View.GONE);
        brand.addView(onlineTv);
        top.addView(brand, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        withPulse(this::showOnline);
        LinearLayout seg = Ui.row(this);
        seg.setBackground(Ui.round(Ui.LIGHT ? 0xB3FFFFFF : 0x66000000, 99));
        seg.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        seg.addView(segment("Anime", !homeManga, v -> setHomeManga(false)));
        seg.addView(segment("Manga", homeManga, v -> setHomeManga(true)));
        top.addView(seg, Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(8), 0));
        ImageView music = Ui.iconButton(this, R.drawable.ic_music, Ui.TEXT, Ui.LIGHT ? 0xB3FFFFFF : 0x55000000, v -> startActivity(new Intent(this, MusicActivity.class)));
        music.setContentDescription("Music");
        top.addView(music, Ui.lp(Ui.dp(42), Ui.dp(42), 0, 0, Ui.dp(8), 0));
        TextView live = Ui.text(this, "● LIVE", 12, Color.WHITE, true);
        live.setGravity(Gravity.CENTER);
        live.setBackground(Ui.round(0xFFFF3B3B, 19));
        live.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        live.setFocusable(true); live.setClickable(true);
        live.setContentDescription("Rakumi Live");
        live.setOnClickListener(v -> startActivity(new Intent(this, LiveActivity.class)));
        // Search lives in the bottom bar, so the top bar keeps to the kind switch, music and Live.
        top.addView(live, Ui.lp(Ui.WRAP, Ui.dp(38)));
        hero.addView(top, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));
        LinearLayout info = Ui.col(this);
        info.setPadding(Ui.dp(20), 0, Ui.dp(20), Ui.dp(wide ? 22 : 8));
        hero.addView(info, new FrameLayout.LayoutParams(wide ? Math.round(Ui.screenW(this) * 0.5f) : Ui.MATCH, Ui.WRAP, Gravity.BOTTOM | Gravity.START));
        List<Media> cached = SHELVES.get(homeManga ? "Trending manga" : "Trending anime");
        if (cached != null) fillHero(cached);
    }

    void fillHero(List<Media> list) {
        if (hero == null || list.isEmpty()) return;
        Media m = list.get(0);
        for (Media x : list) if (!x.banner.isEmpty()) { m = x; break; }
        final Media pick = m;
        ImageView img = (ImageView) hero.getChildAt(0);
        boolean wide = Ui.wide(this);
        // A tall phone banner looks best with the cover art; wide screens use the banner.
        Images.load(img, wide && !pick.banner.isEmpty() ? pick.banner : pick.cover, Ui.screenW(this));
        LinearLayout info = (LinearLayout) hero.getChildAt(hero.getChildCount() - 1);
        info.removeAllViews();
        TextView tag = Ui.text(this, "#1 TRENDING " + (pick.manga ? pick.kindLabel().toUpperCase() : "ANIME"), 11, Ui.ACCENT, true);
        tag.setLetterSpacing(0.12f);
        info.addView(tag);
        TextView title = Ui.heading(this, pick.title, wide ? 26 : 28);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (!Ui.LIGHT) title.setShadowLayer(Ui.dp(8), 0, 0, 0x99000000);
        info.addView(title, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
        String meta = pick.meta() + (pick.genres.isEmpty() ? "" : " · " + TextUtils.join(", ", pick.genres.subList(0, Math.min(3, pick.genres.size()))));
        TextView mt = Ui.text(this, meta, 13, Ui.MUTED, false);
        mt.setSingleLine(true);
        mt.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(mt, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
        LinearLayout btns = Ui.row(this);
        btns.addView(Ui.button(this, R.drawable.ic_play, pick.manga ? "Read now" : "Watch now", true, v -> Ui.openDetails(this, pick)));
        btns.addView(Ui.button(this, R.drawable.ic_info, "Details", false, v -> Ui.openDetails(this, pick)), Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(10), 0, 0, 0));
        info.addView(btns, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        heroPick = pick;
        armTrailer();
    }

    // ---------- Muted trailer behind the home banner (like the website) ----------
    Media heroPick;
    android.webkit.WebView trailerView;
    ImageView muteBtn;
    boolean trailerMuted = true;
    final android.os.Handler trailerH = new android.os.Handler(android.os.Looper.getMainLooper());

    void armTrailer() {
        dropTrailer();
        Media pick = heroPick;
        if (hero == null || pick == null || pick.manga || pick.trailer.isEmpty() || !Prefs.heroTrailers()) return;
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm != null && cm.isActiveNetworkMetered() && cm.getRestrictBackgroundStatus() == android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) return;
        trailerH.postDelayed(() -> {
            if (hero == null || heroPick != pick || trailerView != null || isFinishing()) return;
            android.webkit.WebView w = new android.webkit.WebView(this);
            w.setBackgroundColor(Color.TRANSPARENT);
            w.setAlpha(0f);
            w.setFocusable(false);
            w.setVerticalScrollBarEnabled(false); w.setHorizontalScrollBarEnabled(false);
            w.setOnTouchListener((v, e) -> true);   // the banner stays the thing you tap, not YouTube's player
            w.getSettings().setJavaScriptEnabled(true);
            w.getSettings().setMediaPlaybackRequiresUserGesture(false);
            w.setWebViewClient(new android.webkit.WebViewClient() {
                @Override public android.webkit.WebResourceResponse shouldInterceptRequest(android.webkit.WebView v, android.webkit.WebResourceRequest r) { return AdBlock.check(r); }
                @Override public void onPageFinished(android.webkit.WebView v, String u) {
                    trailerH.postDelayed(() -> { if (trailerView == v) { v.animate().alpha(1f).setDuration(1200).start(); if (muteBtn != null) muteBtn.setVisibility(View.VISIBLE); } }, 4500);  // after YouTube hides its own title and buttons
                }
            });
            String src = "https://www.youtube-nocookie.com/embed/" + pick.trailer + "?autoplay=1&mute=1&controls=0&loop=1&playlist=" + pick.trailer
                    + "&playsinline=1&modestbranding=1&rel=0&iv_load_policy=3&disablekb=1&enablejsapi=1&origin=https%3A%2F%2Frakumi.net";
            String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'><style>html,body{margin:0;height:100%;overflow:hidden;background:transparent}"
                    + "iframe{position:absolute;top:50%;left:50%;border:0;width:max(100vw,calc(100vh*16/9));aspect-ratio:16/9;transform:translate(-50%,-50%) scale(1.15)}</style></head>"
                    + "<body><iframe id=t src='" + src + "' allow='autoplay; encrypted-media'></iframe></body></html>";
            w.loadDataWithBaseURL("https://rakumi.net/", html, "text/html", "utf-8", null);
            trailerView = w;
            trailerMuted = true;
            hero.addView(w, 1, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            muteBtn = Ui.iconButton(this, R.drawable.ic_mute, Color.WHITE, 0x66000000, v -> {
                trailerMuted = !trailerMuted;
                if (trailerView != null) trailerView.evaluateJavascript("document.getElementById('t').contentWindow.postMessage(JSON.stringify({event:'command',func:'" + (trailerMuted ? "mute" : "unMute") + "',args:''}),'*')", null);
                muteBtn.setImageResource(trailerMuted ? R.drawable.ic_mute : R.drawable.ic_volume);
                muteBtn.setContentDescription(trailerMuted ? "Unmute trailer" : "Mute trailer");
            });
            muteBtn.setContentDescription("Unmute trailer");
            muteBtn.setVisibility(View.GONE);
            FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(Ui.dp(40), Ui.dp(40), Gravity.TOP | Gravity.END);
            mp.setMargins(0, Ui.dp(118), Ui.dp(18), 0);
            hero.addView(muteBtn, hero.getChildCount() - 1, mp);
        }, 2500);
    }

    void dropTrailer() {
        trailerH.removeCallbacksAndMessages(null);
        if (trailerView != null) {
            if (trailerView.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) trailerView.getParent()).removeView(trailerView);
            trailerView.destroy();
            trailerView = null;
        }
        if (muteBtn != null && muteBtn.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) muteBtn.getParent()).removeView(muteBtn);
        muteBtn = null;
    }

    @Override
    protected void onPause() { super.onPause(); dropTrailer(); }

    /** A row that fills itself once AniList answers (or straight away when already loaded). */
    void shelf(String title, JSONObject vars, boolean isHero) { shelf(title, vars, isHero, null); }

    /** With `all`, the heading gets a "See all" link (Airing now → the weekly schedule). */
    void shelf(String title, JSONObject vars, boolean isHero, Runnable all) {
        FrameLayout slot = new FrameLayout(this);
        homeList.addView(slot, Ui.lp(Ui.MATCH, Ui.WRAP));
        fillShelf(slot, title, vars, isHero, all);
    }

    void fillShelf(FrameLayout slot, String title, JSONObject vars, boolean isHero, Runnable all) {
        slot.removeAllViews();
        List<Media> cached = SHELVES.get(title);
        if (cached != null) { if (!cached.isEmpty()) slot.addView(Ui.shelf(this, title, cached, null, all)); return; }
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
        slot.addView(pb, new FrameLayout.LayoutParams(Ui.dp(28), Ui.dp(28), Gravity.CENTER));
        slot.setMinimumHeight(Ui.dp(80));
        Net.bg(() -> Api.list(vars), list -> {
            SHELVES.put(title, list);
            slot.removeAllViews();
            slot.setMinimumHeight(0);
            if (!list.isEmpty()) slot.addView(Ui.shelf(this, title, list, null, all));
            if (isHero) fillHero(list);
        }, e -> {
            slot.removeAllViews();
            slot.addView(Ui.retry(this, title + " didn't load.", () -> fillShelf(slot, title, vars, isHero, all)));
        });
    }

    void refreshContinue() {
        if (continueBox == null) return;
        continueBox.removeAllViews();
        List<Media> w = new ArrayList<>(); List<String> wb = new ArrayList<>();
        if (!homeManga) for (JSONObject o : Store.continueWatching()) { if (w.size() >= 15) break; w.add(Media.fromSlim(o)); wb.add("EP " + o.optInt("ep")); }
        if (!w.isEmpty()) continueBox.addView(Ui.shelf(this, "Continue watching", w, wb));
        List<Media> r = new ArrayList<>(); List<String> rb = new ArrayList<>();
        if (homeManga) for (JSONObject o : Store.continueReading()) { if (r.size() >= 15) break; r.add(Media.fromSlim(o)); String ch = o.optString("chapter"); rb.add(ch.isEmpty() ? "READING" : "CH " + ch); }
        if (!r.isEmpty()) continueBox.addView(Ui.shelf(this, "Continue reading", r, rb));
    }

    // ---------- Search ----------
    EditText q;
    GridLayout results;
    TextView searchNote;
    LinearLayout kindChips;

    View search() {
        LinearLayout col = page(16);
        col.addView(Ui.heading(this, "Search", 28), Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), Ui.dp(6), 0, Ui.dp(14)));
        LinearLayout field = Ui.row(this);
        field.setBackground(Ui.round(Ui.SURFACE2, 99));
        field.setPadding(Ui.dp(16), 0, Ui.dp(8), 0);
        field.addView(Ui.icon(this, R.drawable.ic_search, Ui.MUTED), Ui.lp(Ui.dp(20), Ui.dp(20)));
        q = new EditText(this);
        q.setHint("Titles, in any language");
        q.setHintTextColor(Ui.FAINT);
        q.setTextColor(Ui.TEXT);
        q.setTextSize(15);
        q.setSingleLine(true);
        q.setBackground(null);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        q.setPadding(Ui.dp(12), Ui.dp(14), Ui.dp(8), Ui.dp(14));
        q.setText(searchText);
        field.addView(q, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        col.addView(field, Ui.lp(Ui.MATCH, Ui.WRAP));
        kindChips = Ui.row(this);
        col.addView(kindChips, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(12), 0, Ui.dp(4)));
        paintKindChips();
        searchNote = Ui.text(this, "Type at least two letters.", 13, Ui.FAINT, false);
        col.addView(searchNote, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(4), Ui.dp(10), 0, Ui.dp(6)));
        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);
        results = new GridLayout(this);
        results.setPadding(0, 0, 0, Ui.dp(24));
        sc.addView(results, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        col.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        if (!searchResults.isEmpty()) { searchNote.setText(searchResults.size() + " results"); fill(results, searchResults, null); }
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { searchText = s.toString(); Net.MAIN.removeCallbacks(searchRun); Net.MAIN.postDelayed(searchRun, 400); }
        });
        q.setOnEditorActionListener((v, id, ev) -> {
            Net.MAIN.removeCallbacks(searchRun); runSearch();
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(q.getWindowToken(), 0);
            return true;
        });
        return col;
    }

    void paintKindChips() {
        kindChips.removeAllViews();
        kindChips.addView(Ui.chip(this, "Anime", !searchManga, v -> { searchManga = false; paintKindChips(); lastQuery = ""; runSearch(); }));
        kindChips.addView(Ui.gap(this, 8));
        kindChips.addView(Ui.chip(this, "Manga", searchManga, v -> { searchManga = true; paintKindChips(); lastQuery = ""; runSearch(); }));
    }

    void runSearch() {
        if (q == null) return;
        String s = q.getText().toString().trim();
        String key = (searchManga ? "m:" : "a:") + s;
        if (s.length() < 2) { results.removeAllViews(); searchResults.clear(); searchNote.setText("Type at least two letters."); lastQuery = ""; return; }
        if (key.equals(lastQuery)) return;
        lastQuery = key;
        searchNote.setText("Searching…");
        try {
            JSONObject v = Api.vars(searchManga ? "MANGA" : "ANIME", "SEARCH_MATCH").put("search", s);
            Net.bg(() -> Api.list(v), list -> {
                if (!key.equals(lastQuery)) return;
                searchResults = list;
                searchNote.setText(list.isEmpty() ? "Nothing found for “" + s + "”." : list.size() + " results");
                fill(results, list, null);
            }, e -> { lastQuery = ""; searchNote.setText("Couldn't search. Check your connection."); });
        } catch (Exception ignored) {}
    }

    /** Fills a grid with as many columns as fit the current width (more in landscape). */
    void fill(GridLayout g, List<Media> list, List<String> badges) {
        int w = g.getWidth() - g.getPaddingLeft() - g.getPaddingRight();
        if (w <= 0) { g.post(() -> { if (g.getWidth() > 0) fill(g, list, badges); }); return; }
        g.removeAllViews();
        int target = Ui.dp(Ui.wide(this) ? 140 : 116);
        int cols = Math.max(2, w / target);
        g.setColumnCount(cols);
        int cw = w / cols;
        for (int i = 0; i < list.size(); i++) g.addView(Ui.card(this, list.get(i), badges == null ? null : badges.get(i), cw));
    }

    // ---------- Library ----------
    View library() {
        LinearLayout col = page(16);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.heading(this, "Library", 28), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        LinearLayout seg = Ui.row(this);
        seg.setBackground(Ui.round(Ui.SURFACE2, 99));
        seg.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        seg.addView(segment("Anime", "anime".equals(libKind), v -> { libKind = "anime"; reloadLibrary(); }));
        seg.addView(segment("Manga", "manga".equals(libKind), v -> { libKind = "manga"; reloadLibrary(); }));
        head.addView(seg);
        col.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), Ui.dp(6), 0, 0));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = Ui.row(this);
        boolean manga = "manga".equals(libKind);
        String[] keys = {"current", "planning", "completed", "paused", "dropped", "fav"};
        for (String k : keys) {
            int n = "fav".equals(k) ? Store.favs(libKind).size() : Store.tracked(libKind, k).size();
            String label = ("fav".equals(k) ? "Favourites" : Ui.statusLabel(k, manga)) + "  " + n;
            filters.addView(Ui.chip(this, label, k.equals(libFilter), v -> { libFilter = k; reloadLibrary(); }));
            filters.addView(Ui.gap(this, 8));
        }
        hs.addView(filters);
        col.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(16), 0, Ui.dp(10)));
        List<Media> list = new ArrayList<>(); List<String> badges = new ArrayList<>();
        if ("fav".equals(libFilter)) for (JSONObject o : Store.favs(libKind)) { list.add(Media.fromSlim(o)); badges.add(null); }
        else for (JSONObject o : Store.tracked(libKind, libFilter)) {
            list.add(Media.fromSlim(o));
            int p = o.optInt("progress"), tot = o.optInt("total");
            badges.add(p > 0 ? (manga ? "CH " : "EP ") + p + (tot > 0 ? " / " + tot : "") : null);
        }
        if (list.isEmpty()) {
            LinearLayout empty = Ui.col(this);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Ui.dp(24), Ui.dp(48), Ui.dp(24), Ui.dp(48));
            ImageView ic = Ui.icon(this, "fav".equals(libFilter) ? R.drawable.ic_heart_outline : R.drawable.ic_library, Ui.LINE);
            empty.addView(ic, Ui.lp(Ui.dp(56), Ui.dp(56)));
            TextView t = Ui.text(this, "fav".equals(libFilter) ? "Tap the heart on a title to keep it here." : "Nothing here yet. Titles you start watching or reading show up by themselves.", 14, Ui.MUTED, false);
            t.setGravity(Gravity.CENTER);
            empty.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));
            col.addView(empty, Ui.lp(Ui.MATCH, Ui.WRAP));
            return col;
        }
        ScrollView sc = new ScrollView(this);
        GridLayout g = new GridLayout(this);
        g.setPadding(0, 0, 0, Ui.dp(24));
        sc.addView(g, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        col.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        fill(g, list, badges);
        return col;
    }

    TextView segment(String label, boolean on, View.OnClickListener l) {
        TextView t = Ui.chip(this, label, on, l);
        if (!on) t.setBackground(Ui.focusable(Color.TRANSPARENT, 99));
        return t;
    }

    void reloadLibrary() { pages[2] = library(); content.removeAllViews(); content.addView(pages[2]); }

    // ---------- Settings ----------
    View settings() {
        ScrollView sc = new ScrollView(this);
        LinearLayout outer = Ui.col(this);
        outer.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout col = page(16);
        col.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(32));
        col.addView(Ui.heading(this, "Settings", 28), Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), Ui.dp(6), 0, Ui.dp(8)));
        LinearLayout acct = section(col, "Account");
        if (Account.signedIn()) {
            org.json.JSONObject me = Account.me();
            acct.addView(Ui.text(this, "Signed in as " + Account.name(), 16, Ui.TEXT, true));
            acct.addView(Ui.text(this, "Friend code " + me.optString("code") + " · chats, groups, playlists, your profile and the forum are in Social.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(12)));
            LinearLayout ar = Ui.row(this);
            ar.addView(Ui.button(this, R.drawable.ic_chat, "Chats", true, v -> SocialActivity.open(this, "chats.html")), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            ar.addView(Ui.gap(this, 10));
            ar.addView(Ui.button(this, R.drawable.ic_person, "My profile", false, v -> SocialActivity.open(this, "profile.html")), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            acct.addView(ar);
            acct.addView(Ui.button(this, "Change name or picture", false, v -> startActivity(new Intent(this, SocialActivity.class).putExtra("page", "profile.html").putExtra("edit", true))), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
            acct.addView(Ui.button(this, "Sign out", false, v -> new android.app.AlertDialog.Builder(this).setMessage("Sign out of Rakumi on this device?")
                    .setPositiveButton("Sign out", (d, w) -> Account.signOut(() -> { android.webkit.CookieManager.getInstance().removeAllCookies(null); android.webkit.WebStorage.getInstance().deleteAllData(); pages[3] = null; shown = -1; show(3); }))
                    .setNegativeButton("Cancel", null).show()), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        } else {
            acct.addView(Ui.text(this, "Chat with friends, make playlists, earn levels and post in the forum.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(12)));
            acct.addView(Ui.button(this, R.drawable.ic_person, "Sign in with Google or email", true, v -> Account.signIn(this)), Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        LinearLayout mal = section(col, "MyAnimeList");
        if (MalSync.on()) {
            mal.addView(Ui.text(this, "Connected as " + MalSync.name(), 16, Ui.TEXT, true));
            mal.addView(Ui.text(this, "Your list goes to MyAnimeList by itself: status and episode or chapter changes are sent a few seconds later, and both lists are compared every six hours.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(12)));
            LinearLayout mr = Ui.row(this);
            mr.addView(Ui.button(this, "Sync now", true, v -> { v.setEnabled(false); MalSync.sync(true, msg -> { if (msg != null) Ui.toast(this, msg); v.setEnabled(true); }); }), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            mr.addView(Ui.gap(this, 10));
            mr.addView(Ui.button(this, "Disconnect", false, v -> new android.app.AlertDialog.Builder(this).setMessage("Disconnect MyAnimeList on this device? Your lists stay as they are.")
                    .setPositiveButton("Disconnect", (d, w) -> { MalSync.disconnect(); pages[3] = null; shown = -1; show(3); }).setNegativeButton("Cancel", null).show()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            mal.addView(mr);
        } else {
            mal.addView(Ui.text(this, "Keep your list in sync with MyAnimeList.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(12)));
            mal.addView(Ui.button(this, "Connect MyAnimeList", false, v -> MalSync.connect(this)), Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        LinearLayout lookT = section(col, "Theme");
        lookT.addView(Ui.text(this, "Light or dark, colours and wallpapers.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(12)));
        lookT.addView(Ui.button(this, R.drawable.ic_palette, "Open the Theme studio", false, v -> startActivity(new Intent(this, ThemeActivity.class))), Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout play = section(col, "Watching");
        option(play, "Language", "Episodes start in this language. Italian when there is a dub.", new String[]{"Japanese", "English dub", "Italiano"},
                "en".equals(Prefs.audio()) ? 1 : "it".equals(Prefs.audio()) ? 2 : 0, i -> Prefs.audio(i == 1 ? "en" : i == 2 ? "it" : "ja"));
        String[] subCodes = {"it", "en", "es", "fr", "de", "pt", ""};
        int subAt = java.util.Arrays.asList(subCodes).indexOf(Prefs.sub());
        option(play, "Subtitles", "Language the subtitles start in. English is always there; others where the player has them.", new String[]{"Italiano", "English", "Español", "Français", "Deutsch", "Português", "Off"},
                Math.max(0, subAt), i -> Prefs.sub(subCodes[i]));
        option(play, "Block ads", "Inside the video players and reader.", new String[]{"On", "Off"},
                Prefs.adBlock() ? 0 : 1, i -> Prefs.adBlock(i == 0));
        option(play, "Trailers on Home", "Muted, behind the Home banner.", new String[]{"On", "Off"},
                Prefs.heroTrailers() ? 0 : 1, i -> Prefs.heroTrailers(i == 0));
        option(play, "New-episode alerts", "A notification when a show on your Watching or Planning list gets a new episode.", new String[]{"On", "Off"},
                Prefs.epAlerts() ? 0 : 1, i -> {
                    Prefs.epAlerts(i == 0);
                    EpisodeJob.schedule(this);
                    if (i == 0 && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 41);
                });
        option(play, "Forum reply alerts", "A notification when someone replies to you in the forum.", new String[]{"On", "Off"},
                Prefs.replyAlerts() ? 0 : 1, i -> {
                    Prefs.replyAlerts(i == 0);
                    EpisodeJob.schedule(this);
                    if (i == 0 && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 41);
                });
        LinearLayout read = section(col, "Reading");
        option(read, "Chapter language", "Falls back to English when there's no Italian.", new String[]{"English", "Italiano"},
                "it".equals(Prefs.readLang()) ? 1 : 0, i -> Prefs.readLang(i == 1 ? "it" : "en"));
        option(read, "Reader", "Long strip scrolls; page mode turns one page at a time.", new String[]{"Long strip", "One page"},
                "page".equals(Prefs.readMode()) ? 1 : 0, i -> Prefs.readMode(i == 1 ? "page" : "strip"));
        option(read, "Page direction", "For page mode. Most manga read right to left.", new String[]{"Left to right", "Right to left"},
                Prefs.rtl() ? 1 : 0, i -> Prefs.rtl(i == 1));
        LinearLayout look = section(col, "Display");
        option(look, "Titles", "How names are shown.", new String[]{"English", "Romaji"},
                Prefs.englishTitles() ? 0 : 1, i -> { Prefs.englishTitles(i == 0); SHELVES.clear(); pages[0] = null; });
        LinearLayout content18 = section(col, "Content");
        option(content18, "Show 18+ titles", "Adult (NSFW) anime and manga appear on Home, in search and in lists.", new String[]{"Off", "On"},
                Prefs.nsfw() ? 1 : 0, i -> {
                    if (i == 0) { Prefs.nsfw(false); SHELVES.clear(); pages[0] = null; return; }
                    if (Prefs.nsfw()) return;
                    new android.app.AlertDialog.Builder(this)
                            .setTitle("Show 18+ titles?")
                            .setMessage("Only turn this on if you are 18 or older.")
                            .setPositiveButton("I'm 18 or older", (d, w) -> { Prefs.nsfw(true); SHELVES.clear(); pages[0] = null; })
                            .setNegativeButton("Cancel", (d, w) -> { pages[3] = null; shown = -1; show(3); })
                            .setOnCancelListener(d -> { pages[3] = null; shown = -1; show(3); })
                            .show();
                });
        LinearLayout community = section(col, "Community");
        community.addView(Ui.text(this, "Chat with other fans, suggest features and hear about updates first. Rakumi is free; a coffee helps keep it running.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(12)));
        community.addView(communityButtons(), Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout about = section(col, "App");
        about.addView(Ui.text(this, "Rakumi " + BuildConfig.VERSION_NAME, 16, Ui.TEXT, true));
        about.addView(Ui.text(this, "The app checks for new versions by itself and offers to install them.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(12)));
        LinearLayout ab = Ui.row(this);
        ab.addView(Ui.button(this, R.drawable.ic_download, "Check for updates", true, v -> Updates.check(this, true)));
        ab.addView(Ui.gap(this, 10));
        ab.addView(Ui.button(this, "What's new", false, v -> SocialActivity.open(this, "whatsnew.html")));
        about.addView(ab);
        TextView site = Ui.button(this, "Open the Rakumi website", false, v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Net.SITE))); } catch (Exception e) { Ui.toast(this, "No browser on this device."); }
        });
        about.addView(site, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        col.addView(Ui.text(this, "Your lists, favourites and progress are saved on this device. Rakumi hosts no video or manga files: streams and pages come from third-party providers.", 12, Ui.FAINT, false),
                Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(4), Ui.dp(20), Ui.dp(4), 0));
        outer.addView(col, new LinearLayout.LayoutParams(Ui.wide(this) ? Math.min(Ui.dp(760), Ui.screenW(this) - Ui.dp(100)) : Ui.MATCH, Ui.WRAP));
        sc.addView(outer);
        return sc;
    }

    /** "Join the Discord" and "Buy me a coffee", side by side. */
    View communityButtons() {
        LinearLayout r = Ui.row(this);
        TextView dc = Ui.button(this, "Join the Discord", true, v -> openLink(Net.DISCORD));
        TextView bm = Ui.button(this, "Buy me a coffee", false, v -> openLink(Net.SUPPORT));
        r.addView(dc, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        r.addView(Ui.gap(this, 10));
        r.addView(bm, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        return r;
    }

    void openLink(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { Ui.toast(this, "No browser on this device."); }
    }

    LinearLayout section(LinearLayout col, String title) {
        TextView h = Ui.text(this, title.toUpperCase(), 12, Ui.ACCENT, true);
        h.setLetterSpacing(0.1f);
        col.addView(h, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(6), Ui.dp(22), 0, Ui.dp(8)));
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.round(Ui.SURFACE, 20));
        card.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        col.addView(card, Ui.lp(Ui.MATCH, Ui.WRAP));
        return card;
    }

    interface Pick { void on(int i); }

    void option(LinearLayout card, String title, String sub, String[] choices, int selected, Pick pick) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.LINE);
            card.addView(line, Ui.lp(Ui.MATCH, 1, 0, Ui.dp(14), 0, Ui.dp(14)));
        }
        card.addView(Ui.text(this, title, 15, Ui.TEXT, true));
        card.addView(Ui.text(this, sub, 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(10)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        int[] sel = {selected};
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            r.removeAllViews();
            for (int i = 0; i < choices.length; i++) {
                final int k = i;
                r.addView(Ui.chip(this, choices[i], i == sel[0], v -> { sel[0] = k; pick.on(k); paint[0].run(); r.getChildAt(k * 2).requestFocus(); }));
                r.addView(Ui.gap(this, 8));
            }
        };
        paint[0].run();
        hs.addView(r);
        card.addView(hs);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // TV: the remote's menu key jumps to the tabs.
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_MENU) {
            for (int i = 0, n = 0; i < nav.getChildCount(); i++) if ("tab".equals(nav.getChildAt(i).getTag()) && n++ == tab) { nav.getChildAt(i).requestFocus(); break; }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
