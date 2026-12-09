package dev.rakumi.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Anime music, laid out like a music app: playlists along the top, a big playlist header with play and shuffle,
 * the song list, and a player bar that opens a full "now playing" screen. Songs come from AnimeThemes.moe.
 */
public class MusicActivity extends Activity {

    static final String[][] LISTS = {
            {"season", "This season"}, {"trending", "Trending now"}, {"popular", "All-time hits"}, {"top", "Top rated"},
            {"mine", "Your shows"}, {"liked", "Liked songs"}, {"recent", "Recently played"}
    };
    static final int[][] HUES = {
            {0xFFBE123C, 0xFFFB7185}, {0xFFC2410C, 0xFFFDBA74}, {0xFF1D4ED8, 0xFF67E8F9}, {0xFFA16207, 0xFFFDE047},
            {0xFF15803D, 0xFF86EFAC}, {0xFF4B2BD6, 0xFF9BB4FF}, {0xFF0F766E, 0xFF5EEAD4}
    };

    String list = "season", title = "", sub = "";
    int[] hue = HUES[0];
    List<Api.Theme> tracks = new ArrayList<>();
    int run;

    FrameLayout root;
    ListView listView;
    LinearLayout head, chips;
    FrameLayout hero;
    TextView heroKind, heroTitle, heroSub, heroCount, status;
    ImageView heroArt, bigPlay, shuffleBtn;
    EditText search;
    Adapter adapter;
    final Runnable repaint = this::repaint;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setSelector(android.R.color.transparent);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, Ui.dp(96));
        head = Ui.col(this);
        buildHead();
        listView.addHeaderView(head, null, false);
        adapter = new Adapter();
        listView.setAdapter(adapter);
        root.addView(listView, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        root.addView(playerBar(this), new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        setContentView(root);
        Ui.pad(listView, true, false, true, true);

        Intent in = getIntent();
        int al = in.getIntExtra("al", 0);
        if (al > 0) openAnime(al, in.getStringExtra("show"), in.getStringExtra("cover"));
        else open(in.getStringExtra("list") != null ? in.getStringExtra("list") : "season");
    }

    @Override protected void onResume() { super.onResume(); Music.listen(repaint); repaint(); }
    @Override protected void onPause() { super.onPause(); Music.unlisten(repaint); }

    void repaint() {
        if (adapter != null) adapter.notifyDataSetChanged();
        boolean mine = Music.playing() && Music.source.equals(srcKey());
        if (bigPlay != null) bigPlay.setImageResource(mine ? R.drawable.ic_pause : R.drawable.ic_play);
        if (shuffleBtn != null) shuffleBtn.setImageTintList(android.content.res.ColorStateList.valueOf(Music.shuffle ? Ui.ACCENT : Ui.MUTED));
    }

    String srcKey() { return "list:" + list; }

    // ---------- Header ----------
    void buildHead() {
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(14), Ui.dp(4));
        Ui.pad(top, false, true, false, false);
        top.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, Color.TRANSPARENT, v -> finish()), Ui.lp(Ui.dp(44), Ui.dp(44)));
        TextView h = Ui.heading(this, "Music", 24);
        top.addView(h, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) h.getLayoutParams()).setMargins(Ui.dp(6), 0, 0, 0);
        head.addView(top);

        LinearLayout field = Ui.row(this);
        field.setBackground(Ui.round(Ui.SURFACE2, 99));
        field.setPadding(Ui.dp(14), 0, Ui.dp(8), 0);
        field.addView(Ui.icon(this, R.drawable.ic_search, Ui.MUTED), Ui.lp(Ui.dp(18), Ui.dp(18)));
        search = new EditText(this);
        search.setHint("What do you want to listen to?");
        search.setHintTextColor(Ui.FAINT);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(Ui.dp(10), Ui.dp(12), Ui.dp(8), Ui.dp(12));
        search.setOnEditorActionListener((v, a, e) -> {
            String q = search.getText().toString().trim();
            if (q.isEmpty()) return false;
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
            openSearch(q.length() > 80 ? q.substring(0, 80) : q);
            return true;
        });
        field.addView(search, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        head.addView(field, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(6), Ui.dp(16), Ui.dp(10)));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setPadding(Ui.dp(16), 0, Ui.dp(10), 0);
        chips = Ui.row(this);
        hs.addView(chips);
        head.addView(hs);

        hero = new FrameLayout(this);
        LinearLayout hb = Ui.row(this);
        hb.setGravity(Gravity.BOTTOM);
        hb.setPadding(Ui.dp(18), Ui.dp(26), Ui.dp(18), Ui.dp(18));
        heroArt = new ImageView(this);
        heroArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroArt.setClipToOutline(true);
        heroArt.setBackground(Ui.round(0x33000000, 8));
        heroArt.setElevation(Ui.dp(10));
        hb.addView(heroArt, Ui.lp(Ui.dp(124), Ui.dp(124)));
        LinearLayout ht = Ui.col(this);
        heroKind = Ui.text(this, "PLAYLIST", 11, 0xDDFFFFFF, true);
        heroKind.setLetterSpacing(0.12f);
        heroTitle = Ui.heading(this, "", 28);
        heroTitle.setTextColor(Color.WHITE);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroSub = Ui.text(this, "", 13, 0xDDFFFFFF, false);
        heroSub.setMaxLines(2);
        heroCount = Ui.text(this, "", 12, 0xCCFFFFFF, true);
        ht.addView(heroKind);
        ht.addView(heroTitle, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, Ui.dp(4)));
        ht.addView(heroSub);
        ht.addView(heroCount, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(6), 0, 0));
        hb.addView(ht, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) ht.getLayoutParams()).setMargins(Ui.dp(16), 0, 0, 0);
        hero.addView(hb, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        head.addView(hero, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));

        LinearLayout acts = Ui.row(this);
        acts.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(6));
        bigPlay = new ImageView(this);
        bigPlay.setImageResource(R.drawable.ic_play);
        bigPlay.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        bigPlay.setBackground(Ui.accentButton(99));
        bigPlay.setPadding(Ui.dp(15), Ui.dp(15), Ui.dp(15), Ui.dp(15));
        bigPlay.setFocusable(true);
        bigPlay.setContentDescription("Play");
        bigPlay.setOnClickListener(v -> {
            if (tracks.isEmpty()) return;
            if (Music.source.equals(srcKey()) && Music.active()) Music.toggle(); else Music.play(tracks, 0, srcKey());
            pop(v);
        });
        acts.addView(bigPlay, Ui.lp(Ui.dp(58), Ui.dp(58)));
        shuffleBtn = Ui.iconButton(this, R.drawable.ic_shuffle, Ui.MUTED, Color.TRANSPARENT, v -> {
            if (tracks.isEmpty()) return;
            Music.shuffle = true;
            Music.play(tracks, (int) (Math.random() * tracks.size()), srcKey());
            pop(v);
        });
        shuffleBtn.setContentDescription("Shuffle");
        acts.addView(shuffleBtn, Ui.lp(Ui.dp(48), Ui.dp(48), Ui.dp(14), 0, 0, 0));
        status = Ui.text(this, "", 13, Ui.FAINT, false);
        acts.addView(status, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) status.getLayoutParams()).setMargins(Ui.dp(14), 0, 0, 0);
        head.addView(acts);
    }

    static void pop(View v) { v.animate().scaleX(.9f).scaleY(.9f).setDuration(80).withEndAction(() -> v.animate().scaleX(1).scaleY(1).setDuration(120).start()).start(); }

    void paintChips() {
        chips.removeAllViews();
        for (String[] l : LISTS) {
            TextView c = Ui.chip(this, l[1], l[0].equals(list), v -> { if (!l[0].equals(list)) open(l[0]); });
            chips.addView(c, Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(8), 0));
        }
    }

    void paintHero(String kind, String t, String s, int[] colors, String cover) {
        GradientDrawable g = Ui.fade(GradientDrawable.Orientation.TL_BR, colors[0], colors[1]);
        hero.setBackground(g);
        heroKind.setText(kind);
        heroTitle.setText(t);
        heroSub.setText(s);
        heroSub.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
        heroCount.setText(tracks.isEmpty() ? "" : "Rakumi · " + tracks.size() + " songs");
        heroArt.setImageDrawable(null);
        if (cover != null && !cover.isEmpty()) Images.load(heroArt, cover, Ui.dp(124));
        else { heroArt.setImageResource(R.drawable.ic_music); heroArt.setScaleType(ImageView.ScaleType.CENTER_INSIDE); heroArt.setPadding(Ui.dp(30), Ui.dp(30), Ui.dp(30), Ui.dp(30)); return; }
        heroArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroArt.setPadding(0, 0, 0, 0);
        hero.setAlpha(0f);
        hero.animate().alpha(1f).setDuration(260).start();
    }

    // ---------- Loading lists ----------
    void open(String key) {
        list = key;
        int idx = 0;
        for (int i = 0; i < LISTS.length; i++) if (LISTS[i][0].equals(key)) { idx = i; title = LISTS[i][1]; }
        hue = HUES[idx];
        paintChips();
        sub = describe(key);
        load(() -> {
            if ("liked".equals(list)) return Music.liked();
            if ("recent".equals(list)) return Music.recent();
            return mix(shows(list));
        }, "PLAYLIST");
    }

    void openSearch(String q) {
        list = "search:" + q; title = "“" + q + "”"; sub = "Songs from anime matching your search"; hue = new int[]{0xFF334155, 0xFF94A3B8};
        paintChips();
        load(() -> {
            List<Media> found = Api.list(Api.vars("ANIME", "SEARCH_MATCH").put("search", q));
            return all(found);
        }, "SEARCH");
    }

    void openAnime(int al, String show, String cover) {
        list = "anime:" + al; title = show == null ? "" : show; sub = "Openings and endings"; hue = new int[]{0xFF1F2937, 0xFF4B5563};
        paintChips();
        load(() -> {
            List<Api.Theme> t = Api.themes(al);
            for (Api.Theme x : t) { if (show != null) x.show = show; if (cover != null) x.cover = cover; }
            return t;
        }, "ANIME");
    }

    static String describe(String key) {
        switch (key) {
            case "season": { Calendar c = Calendar.getInstance(); int mo = c.get(Calendar.MONTH); return (mo < 3 ? "Winter " : mo < 6 ? "Spring " : mo < 9 ? "Summer " : "Fall ") + c.get(Calendar.YEAR); }
            case "trending": return "What everyone is watching this week";
            case "popular": return "The most popular anime ever";
            case "top": return "The highest scored anime";
            case "mine": return "Songs from the anime on your list";
            case "liked": return "The openings and endings you saved";
            case "recent": return "What you listened to last";
            default: return "";
        }
    }

    static List<Media> shows(String key) throws Exception {
        switch (key) {
            case "trending": return Api.list(Api.vars("ANIME", "TRENDING_DESC"));
            case "popular": return Api.list(Api.vars("ANIME", "POPULARITY_DESC"));
            case "top": return Api.list(Api.vars("ANIME", "SCORE_DESC"));
            case "mine": {
                JSONArray ids = new JSONArray();
                for (Iterator<String> it = Store.tracker.keys(); it.hasNext(); ) {
                    String k = it.next();
                    if (k.startsWith("anime:") && ids.length() < 24) { try { ids.put(Integer.parseInt(k.substring(6))); } catch (Exception ignored) {} }
                }
                if (ids.length() == 0) return new ArrayList<>();
                return Api.list(Api.vars("ANIME", "POPULARITY_DESC").put("ids", ids));
            }
            default: {
                Calendar c = Calendar.getInstance();
                int mo = c.get(Calendar.MONTH);
                String season = mo < 3 ? "WINTER" : mo < 6 ? "SPRING" : mo < 9 ? "SUMMER" : "FALL";
                return Api.list(Api.vars("ANIME", "POPULARITY_DESC").put("season", season).put("year", c.get(Calendar.YEAR)));
            }
        }
    }

    /** Each show's first opening and first ending (no spoilers), so a playlist plays as a mix. */
    static List<Api.Theme> mix(List<Media> shows) throws Exception {
        Map<Integer, List<Api.Theme>> th = Api.themes(ids(shows));
        List<Api.Theme> out = new ArrayList<>();
        for (Media m : shows) {
            Api.Theme op = null, ed = null;
            List<Api.Theme> ts = th.get(m.id);
            if (ts == null) continue;
            for (Api.Theme t : ts) {
                t.show = m.title; t.cover = m.cover;
                if (t.spoiler) continue;
                if (op == null && "OP".equals(t.kind)) op = t;
                if (ed == null && "ED".equals(t.kind)) ed = t;
            }
            if (op != null) out.add(op);
            if (ed != null) out.add(ed);
        }
        return out;
    }

    static List<Api.Theme> all(List<Media> shows) throws Exception {
        Map<Integer, List<Api.Theme>> th = Api.themes(ids(shows));
        List<Api.Theme> out = new ArrayList<>();
        for (Media m : shows) {
            List<Api.Theme> ts = th.get(m.id);
            if (ts != null) for (Api.Theme t : ts) { t.show = m.title; t.cover = m.cover; out.add(t); }
        }
        return out;
    }

    static List<Integer> ids(List<Media> shows) { List<Integer> ids = new ArrayList<>(); for (Media m : shows) ids.add(m.id); return ids; }

    void load(Net.Job<List<Api.Theme>> job, String kind) {
        int me = ++run;
        tracks = new ArrayList<>();
        adapter.notifyDataSetChanged();
        status.setText("Loading songs…");
        paintHero(kind, title, sub, hue, null);
        Net.bg(job, t -> {
            if (me != run) return;
            tracks = t;
            String cover = null;
            for (Api.Theme x : t) if (x.cover != null && !x.cover.isEmpty()) { cover = x.cover; break; }
            paintHero(kind, title, sub, hue, list.startsWith("liked") || list.startsWith("recent") ? null : cover);
            status.setText(t.isEmpty() ? emptyText() : "");
            adapter.notifyDataSetChanged();
            listView.setSelection(0);
            repaint();
        }, e -> { if (me == run) status.setText("Couldn't load songs. Check your connection."); });
    }

    String emptyText() {
        if ("liked".equals(list)) return "Tap the heart next to a song to save it here.";
        if ("recent".equals(list)) return "Songs you play show up here.";
        if ("mine".equals(list)) return "Add anime to your list and their songs show up here.";
        return "No openings or endings found.";
    }

    // ---------- Song rows ----------
    class Adapter extends BaseAdapter {
        public int getCount() { return tracks.size(); }
        public Object getItem(int i) { return tracks.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View v, ViewGroup parent) {
            View row = trackRow(MusicActivity.this, v, tracks, i, srcKey(), !list.startsWith("anime:"));
            if (v == null && i < 12) { row.setAlpha(0f); row.setTranslationY(Ui.dp(10)); row.animate().alpha(1).translationY(0).setStartDelay(i * 25L).setDuration(240).start(); }
            return row;
        }
    }

    /** One song: cover, title, artist · anime, OP/ED badge, heart. Tap plays the list from here. */
    static View trackRow(Activity a, View reuse, List<Api.Theme> list, int i, String src, boolean showCover) {
        LinearLayout r = reuse instanceof LinearLayout ? (LinearLayout) reuse : null;
        if (r == null) {
            r = Ui.row(a);
            r.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            r.setBackground(Ui.focusable(Color.TRANSPARENT, 0));
            r.setFocusable(true);
            r.setLayoutParams(new AbsListView.LayoutParams(Ui.MATCH, Ui.WRAP));
            ImageView img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setClipToOutline(true);
            img.setBackground(Ui.round(Ui.SURFACE2, 6));
            r.addView(img, Ui.lp(Ui.dp(50), Ui.dp(50)));
            LinearLayout c = Ui.col(a);
            TextView t1 = Ui.text(a, "", 15, Ui.TEXT, true);
            t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            TextView t2 = Ui.text(a, "", 12, Ui.MUTED, false);
            t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(t1); c.addView(t2, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(3), 0, 0));
            r.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            ((LinearLayout.LayoutParams) c.getLayoutParams()).setMargins(Ui.dp(12), 0, Ui.dp(8), 0);
            TextView badge = Ui.text(a, "", 10, Ui.ACCENT, true);
            badge.setPadding(Ui.dp(7), Ui.dp(3), Ui.dp(7), Ui.dp(3));
            r.addView(badge);
            ImageView heart = new ImageView(a);
            heart.setPadding(Ui.dp(11), Ui.dp(11), Ui.dp(11), Ui.dp(11));
            heart.setBackground(Ui.focusable(Color.TRANSPARENT, 99));
            heart.setFocusable(true);
            r.addView(heart, Ui.lp(Ui.dp(44), Ui.dp(44), Ui.dp(4), 0, 0, 0));
        }
        Api.Theme t = list.get(i);
        ImageView img = (ImageView) r.getChildAt(0);
        LinearLayout c = (LinearLayout) r.getChildAt(1);
        TextView t1 = (TextView) c.getChildAt(0), t2 = (TextView) c.getChildAt(1), badge = (TextView) r.getChildAt(2);
        ImageView heart = (ImageView) r.getChildAt(3);
        Api.Theme cur = Music.current();
        boolean on = cur != null && cur.key().equals(t.key());
        t1.setText(t.title);
        t1.setTextColor(on ? Ui.ACCENT : Ui.TEXT);
        String who = t.artist == null || t.artist.isEmpty() ? "Unknown artist" : t.artist;
        t2.setText(showCover && t.show != null && !t.show.isEmpty() ? who + " · " + t.show : who + (t.episodes.isEmpty() ? "" : " · ep. " + t.episodes));
        String b = t.slug.contains("-") ? t.slug.substring(0, t.slug.indexOf('-')) : t.slug;
        badge.setText(b);
        boolean ed = "ED".equals(t.kind);
        badge.setTextColor(ed ? 0xFF9AA8FF : Ui.ACCENT);
        badge.setBackground(Ui.round(ed ? 0x299AA8FF : 0x2EFF4D6D, 6));
        img.setImageDrawable(null);
        if (showCover && t.cover != null && !t.cover.isEmpty()) { img.setVisibility(View.VISIBLE); Images.load(img, t.cover, Ui.dp(50)); }
        else if (showCover) { img.setVisibility(View.VISIBLE); img.setImageResource(R.drawable.ic_music); }
        else img.setVisibility(View.GONE);
        boolean liked = Music.isLiked(t);
        heart.setImageResource(liked ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
        heart.setImageTintList(android.content.res.ColorStateList.valueOf(liked ? Ui.ACCENT : Ui.FAINT));
        heart.setContentDescription(liked ? "Remove from Liked songs" : "Save to Liked songs");
        heart.setOnClickListener(v -> { boolean now = Music.toggleLike(t); pop(v); Ui.toast(a, now ? "Added to Liked songs" : "Removed from Liked songs"); });
        r.setOnClickListener(v -> { if (on) Music.toggle(); else Music.play(list, i, src); });
        return r;
    }

    // ---------- Player bar (also used on the details page) ----------
    static View playerBar(Activity a) {
        FrameLayout outer = new FrameLayout(a);
        outer.setPadding(Ui.dp(8), 0, Ui.dp(8), Ui.dp(8));
        Ui.pad(outer, true, false, true, true);
        LinearLayout bar = Ui.row(a);
        bar.setBackground(Ui.round(0xF5281E2C, 10));
        bar.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(4), Ui.dp(8));
        bar.setElevation(Ui.dp(8));
        bar.setFocusable(true);
        ImageView art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        art.setBackground(Ui.round(Ui.SURFACE2, 6));
        bar.addView(art, Ui.lp(Ui.dp(44), Ui.dp(44)));
        LinearLayout tc = Ui.col(a);
        TextView t1 = Ui.text(a, "", 14, Ui.TEXT, true);
        t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
        TextView t2 = Ui.text(a, "", 12, Ui.MUTED, false);
        t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
        tc.addView(t1); tc.addView(t2);
        bar.addView(tc, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) tc.getLayoutParams()).setMargins(Ui.dp(10), 0, Ui.dp(6), 0);
        ImageView heart = Ui.iconButton(a, R.drawable.ic_heart_outline, Ui.TEXT, Color.TRANSPARENT, v -> { Api.Theme t = Music.current(); if (t != null) { Music.toggleLike(t); pop(v); } });
        bar.addView(heart, Ui.lp(Ui.dp(42), Ui.dp(42)));
        ImageView play = Ui.iconButton(a, R.drawable.ic_play, Ui.TEXT, Color.TRANSPARENT, v -> { Music.toggle(); pop(v); });
        bar.addView(play, Ui.lp(Ui.dp(44), Ui.dp(44)));
        ImageView next = Ui.iconButton(a, R.drawable.ic_next, Ui.TEXT, Color.TRANSPARENT, v -> Music.next(false));
        bar.addView(next, Ui.lp(Ui.dp(42), Ui.dp(42)));
        FrameLayout card = new FrameLayout(a);
        card.addView(bar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        ProgressBar line = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        line.setMax(1000);
        line.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        line.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(2), Gravity.BOTTOM);
        lp.setMargins(Ui.dp(10), 0, Ui.dp(10), 0);
        card.addView(line, lp);
        outer.addView(card, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        bar.setOnClickListener(v -> nowPlaying(a));

        final String[] shown = {""};
        Runnable paint = () -> {
            Api.Theme t = Music.current();
            if (t == null) {
                if (outer.getVisibility() == View.VISIBLE) outer.animate().translationY(Ui.dp(90)).setDuration(200).withEndAction(() -> outer.setVisibility(View.GONE)).start();
                return;
            }
            if (outer.getVisibility() != View.VISIBLE) { outer.setVisibility(View.VISIBLE); outer.setTranslationY(Ui.dp(90)); outer.animate().translationY(0).setDuration(260).start(); }
            if (!shown[0].equals(t.key())) {
                shown[0] = t.key();
                t1.setText(t.title);
                t2.setText((t.artist.isEmpty() ? "" : t.artist + " · ") + t.show);
                art.setImageDrawable(null);
                if (t.cover != null && !t.cover.isEmpty()) Images.load(art, t.cover, Ui.dp(44));
            }
            play.setImageResource(Music.playing() || (Music.wantPlay && !Music.prepared) ? R.drawable.ic_pause : R.drawable.ic_play);
            boolean liked = Music.isLiked(t);
            heart.setImageResource(liked ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
            heart.setImageTintList(android.content.res.ColorStateList.valueOf(liked ? Ui.ACCENT : Ui.TEXT));
        };
        Runnable tick = new Runnable() {
            @Override public void run() {
                int d = Music.duration();
                line.setProgress(d > 0 ? (int) (Music.position() * 1000L / d) : 0);
                if (outer.isAttachedToWindow()) Net.MAIN.postDelayed(this, 500);
            }
        };
        outer.setVisibility(View.GONE);
        outer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { Music.listen(paint); paint.run(); Net.MAIN.post(tick); }
            @Override public void onViewDetachedFromWindow(View v) { Music.unlisten(paint); Net.MAIN.removeCallbacks(tick); }
        });
        return outer;
    }

    // ---------- Now playing ----------
    static void nowPlaying(Activity a) {
        Api.Theme first = Music.current();
        if (first == null) return;
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        View bg = new View(a);
        root.addView(bg, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        LinearLayout col = Ui.col(a);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(24), Ui.dp(12), Ui.dp(24), Ui.dp(24));
        root.addView(col, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        LinearLayout top = Ui.row(a);
        top.addView(Ui.iconButton(a, R.drawable.ic_down, Ui.TEXT, Color.TRANSPARENT, v -> d.dismiss()), Ui.lp(Ui.dp(44), Ui.dp(44)));
        TextView from = Ui.text(a, "", 12, Ui.TEXT, true);
        from.setGravity(Gravity.CENTER);
        from.setSingleLine(true); from.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(from, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        top.addView(Ui.iconButton(a, R.drawable.ic_video, Ui.TEXT, Color.TRANSPARENT, v -> { Api.Theme t = Music.current(); if (t != null) video(a, t); }), Ui.lp(Ui.dp(44), Ui.dp(44)));
        col.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP));
        int size = Math.min(Ui.screenW(a) - Ui.dp(48), Ui.dp(360));
        ImageView art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        art.setBackground(Ui.round(Ui.SURFACE2, 10));
        art.setElevation(Ui.dp(16));
        col.addView(art, Ui.lp(size, size, 0, Ui.dp(28), 0, Ui.dp(28)));
        LinearLayout tr = Ui.row(a);
        LinearLayout tt = Ui.col(a);
        TextView name = Ui.heading(a, "", 22);
        name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END);
        TextView who = Ui.text(a, "", 15, Ui.MUTED, false);
        who.setSingleLine(true); who.setEllipsize(TextUtils.TruncateAt.END);
        tt.addView(name); tt.addView(who, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, 0));
        tr.addView(tt, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ImageView heart = Ui.iconButton(a, R.drawable.ic_heart_outline, Ui.TEXT, Color.TRANSPARENT, v -> { Api.Theme t = Music.current(); if (t != null) { Music.toggleLike(t); pop(v); } });
        tr.addView(heart, Ui.lp(Ui.dp(48), Ui.dp(48)));
        col.addView(tr, Ui.lp(size, Ui.WRAP));
        SeekBar seek = new SeekBar(a);
        seek.setMax(1000);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        col.addView(seek, Ui.lp(size + Ui.dp(16), Ui.WRAP, 0, Ui.dp(18), 0, 0));
        LinearLayout times = Ui.row(a);
        TextView t0 = Ui.text(a, "0:00", 12, Ui.MUTED, false), t1 = Ui.text(a, "0:00", 12, Ui.MUTED, false);
        times.addView(t0, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        times.addView(t1);
        col.addView(times, Ui.lp(size, Ui.WRAP));
        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ImageView sh = Ui.iconButton(a, R.drawable.ic_shuffle, Ui.MUTED, Color.TRANSPARENT, v -> Music.setShuffle(!Music.shuffle));
        ImageView pv = Ui.iconButton(a, R.drawable.ic_prev, Ui.TEXT, Color.TRANSPARENT, v -> Music.prev());
        ImageView pl = new ImageView(a);
        pl.setBackground(Ui.round(Color.WHITE, 99));
        pl.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
        pl.setFocusable(true);
        pl.setOnClickListener(v -> { Music.toggle(); pop(v); });
        ImageView nx = Ui.iconButton(a, R.drawable.ic_next, Ui.TEXT, Color.TRANSPARENT, v -> Music.next(false));
        FrameLayout rpBox = new FrameLayout(a);
        ImageView rp = Ui.iconButton(a, R.drawable.ic_repeat, Ui.MUTED, Color.TRANSPARENT, v -> Music.cycleRepeat());
        TextView one = Ui.text(a, "1", 9, Ui.ACCENT, true);
        rpBox.addView(rp, new FrameLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
        rpBox.addView(one, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END));
        ctl.addView(sh, Ui.lp(Ui.dp(48), Ui.dp(48)));
        ctl.addView(pv, Ui.lp(Ui.dp(56), Ui.dp(56), Ui.dp(12), 0, Ui.dp(12), 0));
        ctl.addView(pl, Ui.lp(Ui.dp(68), Ui.dp(68)));
        ctl.addView(nx, Ui.lp(Ui.dp(56), Ui.dp(56), Ui.dp(12), 0, Ui.dp(12), 0));
        ctl.addView(rpBox);
        col.addView(ctl, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        final boolean[] dragging = {false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) t0.setText(Music.time((int) ((long) p * Music.duration() / 1000))); }
            public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
            public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; Music.seek((int) ((long) s.getProgress() * Music.duration() / 1000)); }
        });
        final String[] shown = {""};
        Runnable paint = () -> {
            Api.Theme t = Music.current();
            if (t == null) { d.dismiss(); return; }
            if (!shown[0].equals(t.key())) {
                shown[0] = t.key();
                name.setText(t.title);
                who.setText(t.artist.isEmpty() ? "Unknown artist" : t.artist);
                from.setText((t.show.isEmpty() ? "" : t.show + " · ") + t.slug);
                art.setImageDrawable(null);
                if (t.cover != null && !t.cover.isEmpty()) Images.load(art, t.cover, size);
                int h = 0x30 + Math.abs(t.show.hashCode() % 0x50);
                bg.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, Color.rgb(h, 0x22, 0x44), Ui.BG, Ui.BG));
                art.setScaleX(.94f); art.setScaleY(.94f); art.setAlpha(.6f);
                art.animate().scaleX(1).scaleY(1).alpha(1).setDuration(300).start();
            }
            boolean on = Music.playing() || (Music.wantPlay && !Music.prepared);
            pl.setImageResource(on ? R.drawable.ic_pause : R.drawable.ic_play);
            pl.setImageTintList(android.content.res.ColorStateList.valueOf(Color.BLACK));
            boolean liked = Music.isLiked(t);
            heart.setImageResource(liked ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
            heart.setImageTintList(android.content.res.ColorStateList.valueOf(liked ? Ui.ACCENT : Ui.TEXT));
            sh.setImageTintList(android.content.res.ColorStateList.valueOf(Music.shuffle ? Ui.ACCENT : Ui.MUTED));
            rp.setImageTintList(android.content.res.ColorStateList.valueOf(Music.repeat != Music.REPEAT_OFF ? Ui.ACCENT : Ui.MUTED));
            one.setVisibility(Music.repeat == Music.REPEAT_ONE ? View.VISIBLE : View.GONE);
        };
        Runnable tick = new Runnable() {
            @Override public void run() {
                int dur = Music.duration(), p = Music.position();
                if (!dragging[0]) { seek.setProgress(dur > 0 ? (int) ((long) p * 1000 / dur) : 0); t0.setText(Music.time(p)); }
                t1.setText(Music.time(dur));
                if (d.isShowing()) Net.MAIN.postDelayed(this, 500);
            }
        };
        d.setContentView(root);
        Ui.pad(col, true, true, true, true);
        d.setOnDismissListener(x -> { Music.unlisten(paint); Net.MAIN.removeCallbacks(tick); });
        Music.listen(paint);
        paint.run();
        d.show();
        Net.MAIN.post(tick);
        root.setTranslationY(Ui.screenH(a));
        root.animate().translationY(0).setDuration(280).start();
    }

    /** The creditless opening/ending video. The song pauses while it plays. */
    static void video(Activity a, Api.Theme t) {
        if (Music.playing()) Music.toggle();
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout box = new FrameLayout(a);
        box.setBackgroundColor(Color.BLACK);
        VideoView vv = new VideoView(a);
        box.addView(vv, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        ProgressBar pb = new ProgressBar(a);
        box.addView(pb, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        ImageView close = Ui.iconButton(a, R.drawable.ic_down, Color.WHITE, 0x66000000, v -> d.dismiss());
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.TOP | Gravity.START);
        cp.setMargins(Ui.dp(12), Ui.dp(36), 0, 0);
        box.addView(close, cp);
        MediaController mc = new MediaController(a);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        vv.setVideoURI(android.net.Uri.parse(t.video));
        vv.setOnPreparedListener(mp -> { pb.setVisibility(View.GONE); vv.start(); });
        vv.setOnErrorListener((mp, w, e) -> { pb.setVisibility(View.GONE); Ui.toast(a, "This video didn't load."); return true; });
        d.setContentView(box);
        d.setOnKeyListener((x, k, e) -> { if (k == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) { d.dismiss(); return true; } return false; });
        d.setOnDismissListener(x -> vv.stopPlayback());
        d.show();
    }
}
