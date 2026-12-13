package dev.rakumi.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.Html;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** An anime (episodes) or a manga (chapters): banner, info, favourite, list status. Two panes in landscape. */
public class DetailsActivity extends Activity {

    /** Chapter lists already loaded, by WeebCentral series id (the reader reuses them). */
    static final Map<String, List<Api.Chapter>> CHAPTERS = new HashMap<>();

    int id;
    boolean manga, chaptersLoading;
    Media m;
    String src = Api.WC, sid;
    List<Api.Chapter> chapters = new ArrayList<>();
    final List<Object> rows = new ArrayList<>();   // Integer episode numbers or Api.Chapter (newest first)
    String filter = "";

    FrameLayout root;
    ListView list;
    TextView primary, statusBtn, listNote;
    ImageView favBtn;
    Adapter adapter;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        id = getIntent().getIntExtra("id", 0);
        manga = getIntent().getBooleanExtra("manga", false);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        load();
    }

    void load() {
        root.removeAllViews();
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
        root.addView(pb, new FrameLayout.LayoutParams(Ui.dp(36), Ui.dp(36), Gravity.CENTER));
        backButton();
        Net.bg(() -> Api.one(id), media -> {
            m = media; manga = m.manga; build(); if (manga) loadChapters();
            // A shared episode link (from a chat): straight into the player, at the shared moment.
            int play = getIntent().getIntExtra("play", 0);
            if (play > 0 && !manga) { getIntent().removeExtra("play"); watch(play, getIntent().getIntExtra("t", 0)); }
        }, e -> {
            root.removeAllViews();
            root.addView(Ui.retry(this, "Couldn't load this title. Check your connection.", this::load), new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
            backButton();
        });
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (m != null) build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (m != null && primary != null) { paintActions(); if (adapter != null) adapter.notifyDataSetChanged(); }
    }

    void backButton() {
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, Color.WHITE, 0x80000000, v -> finish());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.TOP | Gravity.START);
        root.addView(back, lp);
        Ui.onBars(back, b -> { lp.leftMargin = Ui.dp(12) + b[0]; lp.topMargin = Ui.dp(8) + b[1]; back.setLayoutParams(lp); });
    }

    void build() {
        root.removeAllViews();
        boolean wide = Ui.wide(this);
        adapter = new Adapter();
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setItemsCanFocus(true);
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        LinearLayout listHead = Ui.col(this);
        if (!wide) {
            buildInfo(listHead, false);
            buildListHead(listHead);
            list.addHeaderView(listHead, null, false);
            list.setAdapter(adapter);
            list.setPadding(0, 0, 0, Ui.dp(96));   // room for the music player bar
            Ui.pad(list, true, false, true, true);
            root.addView(list, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        } else {
            LinearLayout two = Ui.row(this);
            two.setGravity(Gravity.TOP);
            ScrollView left = new ScrollView(this);
            left.setVerticalScrollBarEnabled(false);
            LinearLayout info = Ui.col(this);
            info.setPadding(0, 0, 0, Ui.dp(20));
            buildInfo(info, true);
            left.addView(info);
            Ui.pad(left, true, false, false, true);
            two.addView(left, new LinearLayout.LayoutParams(0, Ui.MATCH, 0.46f));
            buildListHead(listHead);
            listHead.setPadding(0, Ui.dp(14), 0, 0);
            list.addHeaderView(listHead, null, false);
            list.setAdapter(adapter);
            list.setPadding(Ui.dp(4), 0, 0, Ui.dp(16));
            Ui.pad(list, false, true, true, true);
            two.addView(list, new LinearLayout.LayoutParams(0, Ui.MATCH, 0.54f));
            root.addView(two, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        }
        View scrim = Ui.statusScrim(this);
        scrim.setAlpha(0);
        root.addView(scrim);
        root.addView(MusicActivity.playerBar(this), new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        float[] fade = {0, 0};
        Runnable paint = () -> scrim.setAlpha(Math.max(fade[0], fade[1]));
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int st) {}
            public void onScroll(AbsListView v, int first, int visible, int total) {
                View top = v.getChildAt(0);
                fade[0] = first > 0 ? 1f : top == null ? 0 : Math.min(1f, Math.max(0, (wide ? v.getPaddingTop() - top.getTop() : -top.getTop()) / (float) Ui.dp(wide ? 40 : 200)));
                paint.run();
            }
        });
        if (wide) ((View) root.getChildAt(0)).post(() -> {
            View left = ((LinearLayout) root.getChildAt(0)).getChildAt(0);
            left.setOnScrollChangeListener((v, x, y, ox, oy) -> { fade[1] = Math.min(1f, y / (float) Ui.dp(160)); paint.run(); });
        });
        backButton();
        if (manga) { if (!chapters.isEmpty()) { listNote.setText(chapters.size() + " chapters"); fillRows(); } }
        else {
            rows.clear();
            int n = m.available();
            for (int i = n; i >= 1; i--) rows.add(i);
            listNote.setText(n > 0 ? n + (n == 1 ? " episode" : " episodes") + (m.nextEp > 0 ? " · episode " + m.nextEp + " airs next" : "") : "Not out yet.");
            adapter.notifyDataSetChanged();
        }
        paintActions();
        primary.requestFocus();
    }

    static String releaseLabel(String s, boolean manga) {
        switch (s) {
            case "RELEASING": return manga ? "Publishing" : "Airing";
            case "FINISHED": return "Finished";
            case "NOT_YET_RELEASED": return "Coming soon";
            case "HIATUS": return "On hiatus";
            case "CANCELLED": return "Cancelled";
            default: return "";
        }
    }

    TextView pill(String s, int color) {
        TextView t = Ui.text(this, s, 12, color, true);
        t.setBackground(Ui.round(Ui.surface2A(0xCC), 99));
        t.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5));
        return t;
    }

    void buildInfo(LinearLayout into, boolean wide) {
        int bannerH = wide ? Math.round(Ui.screenH(this) * 0.42f) : Ui.dp(250);
        FrameLayout top = new FrameLayout(this);
        ImageView banner = new ImageView(this);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.setBackgroundColor(Ui.SURFACE);
        top.addView(banner, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View shade = new View(this);
        shade.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0x99000000, Ui.bgA(0x33), Ui.bgA(0xCC), Ui.BG));
        top.addView(shade, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        into.addView(top, Ui.lp(Ui.MATCH, bannerH));
        Images.load(banner, m.banner.isEmpty() ? m.cover : m.banner, Ui.screenW(this) / 2);

        LinearLayout info = Ui.row(this);
        info.setGravity(Gravity.BOTTOM);
        info.setPadding(Ui.dp(18), 0, Ui.dp(18), 0);
        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Ui.round(Ui.SURFACE2, 14));
        cover.setClipToOutline(true);
        cover.setElevation(Ui.dp(8));
        int cw = Ui.dp(wide ? 104 : 116);
        info.addView(cover, Ui.lp(cw, Math.round(cw * 1.45f)));
        Images.load(cover, m.cover, cw);
        LinearLayout tcol = Ui.col(this);
        TextView title = Ui.heading(this, m.title, wide ? 20 : 22);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        tcol.addView(title);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout pills = Ui.row(this);
        String rel = releaseLabel(m.status, manga);
        if (!rel.isEmpty()) { pills.addView(pill(rel, "RELEASING".equals(m.status) ? 0xFF4ADE80 : Ui.MUTED)); pills.addView(Ui.gap(this, 6)); }
        if (!m.format.isEmpty()) { pills.addView(pill(Ui.pretty(m.format), Ui.MUTED)); pills.addView(Ui.gap(this, 6)); }
        if (m.year > 0) { pills.addView(pill(String.valueOf(m.year), Ui.MUTED)); pills.addView(Ui.gap(this, 6)); }
        if (m.score > 0) {
            TextView s = pill(String.format(Locale.US, "%.1f", m.score / 10.0), 0xFFFFC857);
            s.setCompoundDrawablesRelative(Ui.tinted(this, R.drawable.ic_star, 0xFFFFC857, 12), null, null, null);
            s.setCompoundDrawablePadding(Ui.dp(4));
            pills.addView(s);
        }
        hs.addView(pills);
        tcol.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        if (!m.genres.isEmpty()) {
            TextView g = Ui.text(this, TextUtils.join(" · ", m.genres.subList(0, Math.min(4, m.genres.size()))), 12, Ui.FAINT, false);
            g.setSingleLine(true);
            g.setEllipsize(TextUtils.TruncateAt.END);
            tcol.addView(g, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(8), 0, 0));
        }
        info.addView(tcol, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) tcol.getLayoutParams()).setMargins(Ui.dp(14), 0, 0, Ui.dp(2));
        into.addView(info, Ui.lp(Ui.MATCH, Ui.WRAP, 0, -Math.round(cw * (wide ? 0.5f : 0.9f)), 0, 0));

        LinearLayout actions = Ui.row(this);
        actions.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), 0);
        primary = Ui.button(this, manga ? R.drawable.ic_book : R.drawable.ic_play, "", true, v -> play());
        actions.addView(primary, new LinearLayout.LayoutParams(0, Ui.dp(50), 1));
        favBtn = Ui.iconButton(this, R.drawable.ic_heart_outline, Ui.TEXT, Ui.SURFACE2, v -> {
            boolean on = Store.toggleFav(m);
            Ui.toast(this, on ? "Added to favourites" : "Removed from favourites");
            paintActions();
        });
        favBtn.setPadding(Ui.dp(13), Ui.dp(13), Ui.dp(13), Ui.dp(13));
        actions.addView(favBtn, Ui.lp(Ui.dp(50), Ui.dp(50), Ui.dp(10), 0, 0, 0));
        into.addView(actions);
        if (!manga) {
            // The show's openings and endings (AnimeThemes.moe): a round button by the heart, shown once we know it has some.
            ImageView songs = Ui.iconButton(this, R.drawable.ic_music, Ui.TEXT, Ui.SURFACE2, v ->
                    startActivity(new Intent(this, MusicActivity.class).putExtra("al", m.id).putExtra("show", m.title).putExtra("cover", m.cover)));
            songs.setPadding(Ui.dp(13), Ui.dp(13), Ui.dp(13), Ui.dp(13));
            songs.setContentDescription("Openings and endings");
            songs.setVisibility(View.GONE);
            actions.addView(songs, 1, Ui.lp(Ui.dp(50), Ui.dp(50), Ui.dp(10), 0, 0, 0));
            Net.bg(() -> Api.themes(m.id), t -> {
                if (t.isEmpty()) return;
                songs.setVisibility(View.VISIBLE);
                songs.setAlpha(0f);
                songs.animate().alpha(1f).setDuration(250).start();
            }, e -> {});
        }

        LinearLayout second = Ui.row(this);
        second.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), 0);
        statusBtn = Ui.button(this, R.drawable.ic_add, "", false, v -> pickStatus());
        second.addView(statusBtn, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        if (m.related != null) {
            Media r = m.related;
            TextView relBtn = Ui.button(this, manga ? R.drawable.ic_play : R.drawable.ic_book, manga ? "The anime" : "The manga", false, v -> Ui.openDetails(this, r));
            second.addView(relBtn, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            ((LinearLayout.LayoutParams) relBtn.getLayoutParams()).setMargins(Ui.dp(10), 0, 0, 0);
        }
        into.addView(second);


        String about = m.description.isEmpty() ? "No description yet." : Html.fromHtml(m.description, Html.FROM_HTML_MODE_LEGACY).toString().trim();
        TextView desc = Ui.text(this, about, 14, Ui.MUTED, false);
        desc.setLineSpacing(Ui.dp(3), 1f);
        desc.setMaxLines(4);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setFocusable(true);
        desc.setBackground(Ui.focusable(Color.TRANSPARENT, 10));
        desc.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        TextView more = Ui.text(this, "More", 13, Ui.ACCENT, true);
        desc.setOnClickListener(v -> { boolean open = desc.getMaxLines() == 4; desc.setMaxLines(open ? 400 : 4); more.setText(open ? "Less" : "More"); });
        more.setOnClickListener(v -> desc.performClick());
        into.addView(desc, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(12), Ui.dp(16), Ui.dp(12), 0));
        into.addView(more, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(18), Ui.dp(2), 0, 0));
    }

    void buildListHead(LinearLayout h) {
        TextView t = Ui.heading(this, manga ? "Chapters" : "Episodes", 20);
        h.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(18), Ui.dp(22), Ui.dp(18), 0));
        listNote = Ui.text(this, manga ? (chaptersLoading || chapters.isEmpty() ? "Loading chapters…" : "") : "", 13, Ui.FAINT, false);
        h.addView(listNote, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(18), Ui.dp(6), Ui.dp(18), Ui.dp(10)));
        // Pick where it plays or reads from, right here (the player and reader start with it).
        LinearLayout picks = Ui.row(this);
        if (!manga) {
            serverValue = new TextView[1]; audioValue = new TextView[1];
            picks.addView(pickBox("SERVER", Servers.label(Prefs.server()), serverValue, v -> pickServer()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            picks.addView(Ui.gap(this, 10));
            picks.addView(pickBox("AUDIO", "en".equals(Prefs.audio()) ? "English dub" : "it".equals(Prefs.audio()) ? "Italiano" : "Japanese · subs", audioValue, v -> pickAudio()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            h.addView(picks, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), 0, Ui.dp(16), Ui.dp(12)));
        } else if (!"NOVEL".equals(m.format)) {
            sourceValue = new TextView[1];
            picks.addView(pickBox("SOURCE", chapters.isEmpty() ? "Finding chapters…" : Api.sourceName(src), sourceValue, v -> pickSource()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            h.addView(picks, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), 0, Ui.dp(16), Ui.dp(12)));
        }
        if (manga) {
            LinearLayout field = Ui.row(this);
            field.setBackground(Ui.round(Ui.SURFACE2, 99));
            field.setPadding(Ui.dp(14), 0, Ui.dp(8), 0);
            field.addView(Ui.icon(this, R.drawable.ic_search, Ui.MUTED), Ui.lp(Ui.dp(18), Ui.dp(18)));
            EditText go = new EditText(this);
            go.setHint("Go to chapter…");
            go.setHintTextColor(Ui.FAINT);
            go.setTextColor(Ui.TEXT);
            go.setTextSize(14);
            go.setSingleLine(true);
            go.setBackground(null);
            go.setText(filter);
            go.setPadding(Ui.dp(10), Ui.dp(12), Ui.dp(8), Ui.dp(12));
            go.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) { filter = s.toString().trim(); fillRows(); }
            });
            field.addView(go, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            h.addView(field, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), 0, Ui.dp(16), Ui.dp(10)));
        }
    }

    TextView[] serverValue, audioValue, sourceValue;
    /** A labelled box that opens a choice (value[0] is its text, to update later). */
    View pickBox(String label, String value, TextView[] out, View.OnClickListener l) {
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
        out[0] = b;
        c.addView(a); c.addView(b, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(2), 0, 0));
        box.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        box.addView(Ui.icon(this, R.drawable.ic_down, Ui.MUTED), Ui.lp(Ui.dp(20), Ui.dp(20)));
        return box;
    }
    void pickServer() {
        String[] labels = new String[Servers.ORDER.length];
        int at = 0;
        for (int i = 0; i < labels.length; i++) { String k = Servers.ORDER[i]; labels[i] = Servers.label(k) + "  —  " + Servers.note(k); if (k.equals(Prefs.server())) at = i; }
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Server")
            .setSingleChoiceItems(labels, at, (d, i) -> { d.dismiss(); Prefs.server(Servers.ORDER[i]); if (serverValue != null) serverValue[0].setText(Servers.label(Servers.ORDER[i])); }).show();
    }
    void pickAudio() {
        String[] labels = {"Japanese · subtitles", "English dub", "Italiano · when there is one"};
        String[] names = {"Japanese · subs", "English dub", "Italiano"};
        String cur = Prefs.audio();
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Audio")
            .setSingleChoiceItems(labels, "en".equals(cur) ? 1 : "it".equals(cur) ? 2 : 0, (d, i) -> { d.dismiss(); Prefs.audio(i == 1 ? "en" : i == 2 ? "it" : "ja"); if (audioValue != null) audioValue[0].setText(names[i]); }).show();
    }
    /** Manga: read from another site. Remembered for this title. */
    static final String[] MANGA_SOURCES = {Api.MW, Api.WC, Api.WT, Api.VX, Api.MR};
    String picked() { return Prefs.p.getString("srcPick:" + m.id, null); }
    void pickSource() {
        String[] labels = new String[MANGA_SOURCES.length];
        int at = -1;
        for (int i = 0; i < labels.length; i++) { labels[i] = Api.sourceName(MANGA_SOURCES[i]) + (Api.MR.equals(MANGA_SOURCES[i]) ? "  —  their page, in the app" : ""); if (MANGA_SOURCES[i].equals(src) && !chapters.isEmpty()) at = i; }
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Read from")
            .setSingleChoiceItems(labels, at, (d, i) -> {
                d.dismiss();
                Prefs.p.edit().putString("srcPick:" + m.id, MANGA_SOURCES[i]).apply();
                chapters = new java.util.ArrayList<>();
                if (sourceValue != null) sourceValue[0].setText("Finding chapters…");
                listNote.setText("Loading chapters…");
                fillRows();
                loadChapters();
            }).show();
    }

    /** Main button: next episode / continue reading / read from chapter 1. Plus the heart and list status. */
    void paintActions() {
        if (primary == null) return;
        JSONObject t = Store.track(m.kind(), m.id);
        boolean fav = Store.fav(m);
        favBtn.setImageResource(fav ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
        favBtn.setImageTintList(ColorStateList.valueOf(fav ? Ui.ACCENT : Ui.TEXT));
        statusBtn.setText(t == null ? "Add to list" : Ui.statusLabel(t.optString("status"), manga));
        statusBtn.setCompoundDrawablesRelative(Ui.tinted(this, t == null ? R.drawable.ic_add : R.drawable.ic_check, t == null ? Ui.TEXT : Ui.ACCENT, 18), null, null, null);
        if (manga) {
            JSONObject r = Store.reading(m.id);
            primary.setText(r != null ? "Continue · Ch " + r.optString("chapter") : "Read chapter 1");
            primary.setEnabled(sid != null && !chapters.isEmpty());
        } else {
            JSONObject w = Store.watching(m.id);
            int next = nextEpisode();
            primary.setText(w != null && w.optInt("ep") == next && w.optDouble("time") > 30 ? "Resume episode " + next : "Play episode " + next);
            primary.setEnabled(m.available() > 0);
        }
        primary.setAlpha(primary.isEnabled() ? 1f : 0.5f);
    }

    int nextEpisode() {
        JSONObject t = Store.track("anime", m.id);
        JSONObject w = Store.watching(m.id);
        int done = t == null ? 0 : t.optInt("progress");
        int n = w != null ? Math.max(w.optInt("ep"), done + 1) : done + 1;
        return Math.max(1, Math.min(n, Math.max(1, m.available())));
    }

    void play() {
        if (!manga) { watch(nextEpisode()); return; }
        if (chapters.isEmpty()) return;
        JSONObject r = Store.reading(m.id);
        String cid = r != null && src.equals(r.optString("src", Api.WC)) ? r.optString("chapterId") : chapters.get(0).id;
        read(cid);
    }

    void watch(int ep) { watch(ep, 0); }
    void watch(int ep, int t) {
        WatchActivity.media = m;
        startActivity(new Intent(this, WatchActivity.class).putExtra("ep", ep).putExtra("t", t));
    }

    void read(String cid) {
        ReaderActivity.media = m;
        startActivity(new Intent(this, ReaderActivity.class).putExtra("src", src).putExtra("sid", sid).putExtra("cid", cid));
    }

    void pickStatus() {
        JSONObject t = Store.track(m.kind(), m.id);
        String[] labels = new String[Store.STATUSES.length + (t != null ? 1 : 0)];
        for (int i = 0; i < Store.STATUSES.length; i++) labels[i] = Ui.statusLabel(Store.STATUSES[i], manga);
        if (t != null) labels[labels.length - 1] = "Remove from list";
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(m.title)
                .setItems(labels, (d, i) -> {
                    if (i == Store.STATUSES.length) Store.untrack(m); else Store.setStatus(m, Store.STATUSES[i]);
                    paintActions();
                }).show();
    }

    void loadChapters() {
        chaptersLoading = true;
        // Light novels come from NovelBuddy; manga, manhwa and manhua from WeebCentral, then WebtoonClub, then Vortex Scans.
        // The source you last read from goes first, so "Continue" lands on the same chapter.
        List<String> order = new ArrayList<>();
        JSONObject last = Store.reading(m.id);
        if ("NOVEL".equals(m.format)) order.add(Api.NB);
        else {
            String pick = picked();
            if (pick != null && java.util.Arrays.asList(MANGA_SOURCES).contains(pick)) order.add(pick);
            String was = last == null ? "" : last.optString("src", Api.WC);
            if ((Api.WT.equals(was) || Api.VX.equals(was) || Api.MW.equals(was) || Api.MR.equals(was)) && !order.contains(was)) order.add(was);
            // Italian chapters (MangaWorld) first when reading in Italian, English sources after.
            if ("it".equals(Prefs.readLang()) && !order.contains(Api.MW)) order.add(Api.MW);
            if (!order.contains(Api.WC)) order.add(Api.WC);
            if (!order.contains(Api.WT)) order.add(Api.WT);
            if (!order.contains(Api.VX)) order.add(Api.VX);
            // MangaRead last: its chapters show as MangaRead's own page in the reader.
            if (!order.contains(Api.MR)) order.add(Api.MR);
        }
        Net.bg(() -> {
            for (String k : order) {
                String s = Api.findSeries(k, m);
                if (s == null) continue;
                List<Api.Chapter> c = Api.chapters(k, s);
                if (c.isEmpty()) continue;
                CHAPTERS.put(k + ":" + s, c);
                src = k; sid = s;
                return c;
            }
            return null;
        }, c -> {
            chaptersLoading = false;
            if (c == null || c.isEmpty()) { listNote.setText("No chapters to read in the app for this title yet."); return; }
            chapters = c;
            listNote.setText(c.size() + " chapters · from " + Api.sourceName(src));
            if (sourceValue != null) sourceValue[0].setText(Api.sourceName(src));
            String pick = picked();
            if (pick != null && !pick.equals(src)) Ui.toast(this, "Not on " + Api.sourceName(pick) + " · showing " + Api.sourceName(src));
            fillRows();
            paintActions();
        }, e -> {
            chaptersLoading = false;
            listNote.setText("Couldn't load chapters. Tap to try again.");
            listNote.setOnClickListener(v -> { listNote.setOnClickListener(null); listNote.setText("Loading chapters…"); loadChapters(); });
        });
    }

    void fillRows() {
        if (!manga || adapter == null) return;
        rows.clear();
        for (int i = chapters.size() - 1; i >= 0; i--) {
            Api.Chapter c = chapters.get(i);
            if (filter.isEmpty() || c.chapter.startsWith(filter) || c.title.toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) rows.add(c);
        }
        adapter.notifyDataSetChanged();
    }

    class Adapter extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = newRow();
            LinearLayout r = (LinearLayout) ((FrameLayout) v).getChildAt(0);
            FrameLayout badge = (FrameLayout) r.getChildAt(0);
            TextView num = (TextView) badge.getChildAt(0);
            ImageView tick = (ImageView) badge.getChildAt(1);
            LinearLayout c = (LinearLayout) r.getChildAt(1);
            TextView a = (TextView) c.getChildAt(0), b = (TextView) c.getChildAt(1);
            Object o = rows.get(i);
            boolean done;
            String n;
            if (o instanceof Integer) {
                int ep = (Integer) o;
                JSONObject t = Store.track("anime", m.id);
                done = t != null && t.optInt("progress") >= ep;
                n = String.valueOf(ep);
                a.setText("Episode " + ep);
                JSONObject w = Store.watching(m.id);
                double time = w == null ? 0 : w.optDouble("time", 0), dur = w == null ? 0 : w.optDouble("dur", 0);
                b.setText(w != null && w.optInt("ep") == ep && time > 30 && !done ? "Stopped at " + (int) (time / 60) + " min" + (dur > 0 ? " of " + (int) (dur / 60) : "") : done ? "Watched" : "");
                r.setOnClickListener(x -> watch(ep));
            } else {
                Api.Chapter ch = (Api.Chapter) o;
                done = Store.chapterDone(m.id, ch.chapter);
                n = ch.chapter.isEmpty() ? "1" : ch.chapter;
                a.setText(Ui.chapterLabel(ch.chapter) + (ch.title.isEmpty() ? "" : " · " + ch.title));
                b.setText((done ? "Read" : "") + (ch.at > 0 ? (done ? " · " : "") + DateUtils.getRelativeTimeSpanString(ch.at) : ""));
                r.setOnClickListener(x -> read(ch.id));
            }
            b.setVisibility(b.getText().length() > 0 ? View.VISIBLE : View.GONE);
            num.setText(n.length() > 4 ? n.substring(0, 4) : n);
            num.setTextSize(n.length() > 3 ? 11 : 13);
            num.setVisibility(done ? View.GONE : View.VISIBLE);
            tick.setVisibility(done ? View.VISIBLE : View.GONE);
            badge.setBackground(done ? Ui.accentButton(99) : Ui.round(Ui.SURFACE2, 99));
            a.setTextColor(done ? Ui.MUTED : Ui.TEXT);
            return v;
        }

        View newRow() {
            LinearLayout r = Ui.row(DetailsActivity.this);
            r.setPadding(Ui.dp(12), Ui.dp(11), Ui.dp(14), Ui.dp(11));
            r.setBackground(Ui.focusable(Ui.SURFACE, 16));
            r.setFocusable(true);
            r.setClickable(true);
            FrameLayout badge = new FrameLayout(DetailsActivity.this);
            TextView num = Ui.text(DetailsActivity.this, "", 13, Ui.MUTED, true);
            num.setGravity(Gravity.CENTER);
            badge.addView(num, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            ImageView tick = Ui.icon(DetailsActivity.this, R.drawable.ic_check, Color.WHITE);
            badge.addView(tick, new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER));
            r.addView(badge, Ui.lp(Ui.dp(38), Ui.dp(38)));
            LinearLayout c = Ui.col(DetailsActivity.this);
            TextView a = Ui.text(DetailsActivity.this, "", 15, Ui.TEXT, true);
            a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
            TextView b = Ui.text(DetailsActivity.this, "", 12, Ui.FAINT, false);
            b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(a);
            c.addView(b, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
            r.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
            ((LinearLayout.LayoutParams) c.getLayoutParams()).setMargins(Ui.dp(12), 0, Ui.dp(8), 0);
            r.addView(Ui.icon(DetailsActivity.this, manga ? R.drawable.ic_next : R.drawable.ic_play, Ui.FAINT), Ui.lp(Ui.dp(20), Ui.dp(20)));
            FrameLayout wrap = new FrameLayout(DetailsActivity.this);
            wrap.setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(14), Ui.dp(4));
            wrap.addView(r, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            wrap.setLayoutParams(new AbsListView.LayoutParams(Ui.MATCH, Ui.WRAP));
            return wrap;
        }
    }
}
