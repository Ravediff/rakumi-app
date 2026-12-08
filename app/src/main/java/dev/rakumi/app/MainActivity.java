package dev.rakumi.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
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
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Home, Search, Library and Settings, switched with the bar at the bottom (or the top on TVs). */
public class MainActivity extends Activity {

    FrameLayout content;
    LinearLayout nav;
    int tab = -1;
    final View[] pages = new View[4];
    static final String[] TABS = {"Home", "Search", "Library", "Settings"};
    static final String[] ICONS = {"⌂", "⌕", "☰", "⚙"};

    // Library / search state
    String libKind = "anime", libFilter = "current";
    boolean searchManga = false;
    String lastQuery = "";
    final Runnable searchRun = this::runSearch;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        content = new FrameLayout(this);
        nav = Ui.row(this);
        nav.setBackgroundColor(Ui.SURFACE);
        nav.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            LinearLayout b = Ui.col(this);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            b.setBackground(Ui.focusable(Ui.SURFACE, 12));
            b.setFocusable(true);
            b.setClickable(true);
            b.addView(Ui.text(this, ICONS[i], 20, Ui.MUTED, true));
            b.addView(Ui.text(this, TABS[i], 11, Ui.MUTED, true));
            b.setOnClickListener(v -> show(k));
            nav.addView(b, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
        if (Ui.isTv()) {           // TVs: the tabs sit on top, where the remote starts
            root.addView(nav, Ui.lp(Ui.MATCH, Ui.WRAP));
            root.addView(content, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        } else {
            root.addView(content, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
            root.addView(nav, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        setContentView(root);
        show(0);
        openLink(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) { super.onNewIntent(intent); openLink(intent); }

    /** Rakumi website links (anime / manga pages) open the matching screen. */
    void openLink(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u == null) return;
        try {
            int id = Integer.parseInt(u.getQueryParameter("id"));
            String path = u.getPath() == null ? "" : u.getPath();
            boolean manga = path.contains("manga") || path.contains("read");
            startActivity(new Intent(this, DetailsActivity.class).putExtra("id", id).putExtra("manga", manga));
        } catch (Exception ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Progress may have changed in the reader or player: rebuild the screens that show it.
        if (tab == 0 && pages[0] != null) refreshContinue();
        if (tab == 2) { pages[2] = null; int t = tab; tab = -1; show(t); }
    }

    void show(int k) {
        if (k == tab) return;
        tab = k;
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout b = (LinearLayout) nav.getChildAt(i);
            int c = i == k ? Ui.ACCENT : Ui.MUTED;
            ((TextView) b.getChildAt(0)).setTextColor(c);
            ((TextView) b.getChildAt(1)).setTextColor(c);
        }
        if (pages[k] == null) pages[k] = k == 0 ? home() : k == 1 ? search() : k == 2 ? library() : settings();
        content.removeAllViews();
        content.addView(pages[k]);
    }

    @Override
    public void onBackPressed() {
        if (tab != 0) show(0); else super.onBackPressed();
    }

    // ---------- Home ----------
    LinearLayout homeList, continueBox;

    View home() {
        ScrollView sc = new ScrollView(this);
        homeList = Ui.col(this);
        homeList.setPadding(0, Ui.dp(8), 0, Ui.dp(24));
        TextView logo = Ui.text(this, "RAKUMI", 26, Ui.TEXT, true);
        logo.setLetterSpacing(0.08f);
        homeList.addView(logo, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(16), Ui.dp(12), 0, 0));
        continueBox = Ui.col(this);
        homeList.addView(continueBox);
        refreshContinue();
        try {
            Calendar c = Calendar.getInstance();
            int mo = c.get(Calendar.MONTH);
            String season = mo < 3 ? "WINTER" : mo < 6 ? "SPRING" : mo < 9 ? "SUMMER" : "FALL";
            shelf("Trending anime", Api.vars("ANIME", "TRENDING_DESC"));
            shelf("Popular this season", Api.vars("ANIME", "POPULARITY_DESC").put("season", season).put("year", c.get(Calendar.YEAR)));
            shelf("Trending manga", Api.vars("MANGA", "TRENDING_DESC"));
            shelf("New chapters coming", Api.vars("MANGA", "POPULARITY_DESC").put("status", "RELEASING"));
            shelf("Top rated anime", Api.vars("ANIME", "SCORE_DESC"));
            shelf("All-time popular manga", Api.vars("MANGA", "POPULARITY_DESC"));
        } catch (Exception ignored) {}
        sc.addView(homeList);
        return sc;
    }

    /** A row that fills itself once AniList answers. */
    void shelf(String title, JSONObject vars) {
        FrameLayout slot = new FrameLayout(this);
        ProgressBar pb = new ProgressBar(this);
        slot.addView(pb, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        homeList.addView(slot, Ui.lp(Ui.MATCH, Ui.dp(60)));
        Net.bg(() -> Api.list(vars), list -> {
            slot.removeAllViews();
            slot.setLayoutParams(Ui.lp(Ui.MATCH, Ui.WRAP));
            if (!list.isEmpty()) slot.addView(Ui.shelf(this, title, list, null));
        }, e -> {
            slot.removeAllViews();
            TextView t = Ui.text(this, title + ": couldn't load. Check your connection.", 13, Ui.FAINT, false);
            slot.addView(t, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER_VERTICAL));
            t.setPadding(Ui.dp(16), 0, 0, 0);
        });
    }

    void refreshContinue() {
        if (continueBox == null) return;
        continueBox.removeAllViews();
        List<Media> w = new ArrayList<>(); List<String> wb = new ArrayList<>();
        for (JSONObject o : Store.continueWatching()) { if (w.size() >= 15) break; w.add(Media.fromSlim(o)); wb.add("EP " + o.optInt("ep")); }
        if (!w.isEmpty()) continueBox.addView(Ui.shelf(this, "Continue watching", w, wb));
        List<Media> r = new ArrayList<>(); List<String> rb = new ArrayList<>();
        for (JSONObject o : Store.continueReading()) { if (r.size() >= 15) break; r.add(Media.fromSlim(o)); rb.add("CH " + o.optString("chapter")); }
        if (!r.isEmpty()) continueBox.addView(Ui.shelf(this, "Continue reading", r, rb));
    }

    // ---------- Search ----------
    EditText q;
    GridLayout results;
    TextView searchNote;
    LinearLayout kindChips;

    View search() {
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), 0);
        q = new EditText(this);
        q.setHint("Search anime and manga");
        q.setHintTextColor(Ui.FAINT);
        q.setTextColor(Ui.TEXT);
        q.setSingleLine(true);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        q.setBackground(Ui.focusable(Ui.SURFACE2, 12));
        q.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
        col.addView(q, Ui.lp(Ui.MATCH, Ui.WRAP));
        kindChips = Ui.row(this);
        col.addView(kindChips, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, Ui.dp(6)));
        paintKindChips();
        searchNote = Ui.text(this, "Type a title.", 13, Ui.FAINT, false);
        col.addView(searchNote, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(4), Ui.dp(4), 0, Ui.dp(4)));
        ScrollView sc = new ScrollView(this);
        results = grid();
        sc.addView(results);
        col.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { Net.MAIN.removeCallbacks(searchRun); Net.MAIN.postDelayed(searchRun, 450); }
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
        View gap = new View(this); kindChips.addView(gap, Ui.lp(Ui.dp(8), 1));
        kindChips.addView(Ui.chip(this, "Manga", searchManga, v -> { searchManga = true; paintKindChips(); lastQuery = ""; runSearch(); }));
    }

    void runSearch() {
        String s = q.getText().toString().trim();
        String key = (searchManga ? "m:" : "a:") + s;
        if (s.length() < 2 || key.equals(lastQuery)) { if (s.length() < 2) { results.removeAllViews(); searchNote.setText("Type a title."); } return; }
        lastQuery = key;
        searchNote.setText("Searching…");
        try {
            JSONObject v = Api.vars(searchManga ? "MANGA" : "ANIME", "SEARCH_MATCH").put("search", s);
            Net.bg(() -> Api.list(v), list -> {
                if (!key.equals(lastQuery)) return;
                searchNote.setText(list.isEmpty() ? "Nothing found for “" + s + "”." : list.size() + " results");
                fill(results, list, null);
            }, e -> searchNote.setText("Couldn't search. Check your connection."));
        } catch (Exception ignored) {}
    }

    GridLayout grid() {
        GridLayout g = new GridLayout(this);
        int w = Ui.cardWidth(this);
        int cols = Math.max(2, getResources().getDisplayMetrics().widthPixels / w);
        g.setColumnCount(cols);
        g.setPadding(0, 0, 0, Ui.dp(24));
        return g;
    }

    void fill(GridLayout g, List<Media> list, List<String> badges) {
        g.removeAllViews();
        int cols = g.getColumnCount();
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(24)) / cols;
        for (int i = 0; i < list.size(); i++) g.addView(Ui.card(this, list.get(i), badges == null ? null : badges.get(i), w));
    }

    // ---------- Library ----------
    View library() {
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), 0);
        LinearLayout kinds = Ui.row(this);
        kinds.addView(Ui.chip(this, "Anime", "anime".equals(libKind), v -> { libKind = "anime"; reloadLibrary(); }));
        kinds.addView(new View(this), Ui.lp(Ui.dp(8), 1));
        kinds.addView(Ui.chip(this, "Manga", "manga".equals(libKind), v -> { libKind = "manga"; reloadLibrary(); }));
        col.addView(kinds);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = Ui.row(this);
        boolean manga = "manga".equals(libKind);
        String[] keys = {"current", "planning", "completed", "paused", "dropped", "fav"};
        for (String k : keys) {
            int n = "fav".equals(k) ? Store.favs(libKind).size() : Store.tracked(libKind, k).size();
            String label = ("fav".equals(k) ? "♥ Favourites" : Ui.statusLabel(k, manga)) + "  " + n;
            filters.addView(Ui.chip(this, label, k.equals(libFilter), v -> { libFilter = k; reloadLibrary(); }));
            filters.addView(new View(this), Ui.lp(Ui.dp(6), 1));
        }
        hs.addView(filters);
        col.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, Ui.dp(8)));
        List<Media> list = new ArrayList<>(); List<String> badges = new ArrayList<>();
        if ("fav".equals(libFilter)) for (JSONObject o : Store.favs(libKind)) { list.add(Media.fromSlim(o)); badges.add(null); }
        else for (JSONObject o : Store.tracked(libKind, libFilter)) {
            list.add(Media.fromSlim(o));
            int p = o.optInt("progress"), tot = o.optInt("total");
            badges.add(p > 0 ? (manga ? "CH " : "EP ") + p + (tot > 0 ? " / " + tot : "") : null);
        }
        if (list.isEmpty()) {
            TextView t = Ui.text(this, "fav".equals(libFilter) ? "Tap ♥ on a title to keep it here." : "Nothing here yet. Titles you start show up by themselves.", 14, Ui.FAINT, false);
            col.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(4), Ui.dp(24), 0, 0));
            return col;
        }
        ScrollView sc = new ScrollView(this);
        GridLayout g = grid();
        fill(g, list, badges);
        sc.addView(g);
        col.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        return col;
    }

    void reloadLibrary() { pages[2] = library(); content.removeAllViews(); content.addView(pages[2]); }

    // ---------- Settings ----------
    View settings() {
        ScrollView sc = new ScrollView(this);
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(32));
        col.addView(Ui.text(this, "Settings", 24, Ui.TEXT, true));
        option(col, "Audio", "Which language episodes start in.", new String[]{"Japanese (subtitles)", "English (dub)"},
                "en".equals(Prefs.audio()) ? 1 : 0, i -> Prefs.audio(i == 1 ? "en" : "ja"));
        option(col, "Titles", "How names are shown.", new String[]{"English", "Romaji"},
                Prefs.englishTitles() ? 0 : 1, i -> Prefs.englishTitles(i == 0));
        option(col, "Manga reader", "Long strip scrolls; page mode turns one page at a time.", new String[]{"Long strip", "One page"},
                "page".equals(Prefs.readMode()) ? 1 : 0, i -> Prefs.readMode(i == 1 ? "page" : "strip"));
        option(col, "Page direction", "For page mode. Most manga read right to left.", new String[]{"Left to right", "Right to left"},
                Prefs.rtl() ? 1 : 0, i -> Prefs.rtl(i == 1));
        option(col, "Switch servers automatically", "If a video server doesn't load, try the next one.", new String[]{"On", "Off"},
                Prefs.autoFailover() ? 0 : 1, i -> Prefs.autoFailover(i == 0));
        String[] names = new String[Servers.ORDER.length];
        int cur = 0;
        for (int i = 0; i < names.length; i++) { names[i] = Servers.name(Servers.ORDER[i]); if (Servers.ORDER[i].equals(Prefs.server())) cur = i; }
        option(col, "First video server", "Where episodes start.", names, cur, i -> Prefs.server(Servers.ORDER[i]));
        col.addView(Ui.text(this, "Your lists, favourites and progress are saved on this device.", 13, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(24), 0, 0));
        TextView site = Ui.button(this, "Open the Rakumi website", false, v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Net.SITE))); } catch (Exception e) { Ui.toast(this, "No browser on this device."); }
        });
        col.addView(site, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(12), 0, 0));
        col.addView(Ui.text(this, "Rakumi " + BuildConfig.VERSION_NAME + " · Rakumi hosts no video or manga files. Streams and pages come from third-party providers.", 12, Ui.FAINT, false),
                Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(20), 0, 0));
        sc.addView(col);
        return sc;
    }

    interface Pick { void on(int i); }

    void option(LinearLayout col, String title, String sub, String[] choices, int selected, Pick pick) {
        col.addView(Ui.text(this, title, 16, Ui.TEXT, true), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(22), 0, 0));
        col.addView(Ui.text(this, sub, 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(2), 0, Ui.dp(8)));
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
                r.addView(new View(this), Ui.lp(Ui.dp(8), 1));
            }
        };
        paint[0].run();
        hs.addView(r);
        col.addView(hs);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // TV: the remote's menu key jumps to the tab bar.
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_MENU) { nav.getChildAt(Math.max(0, tab)).requestFocus(); return true; }
        return super.dispatchKeyEvent(e);
    }
}
