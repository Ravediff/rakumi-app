package dev.rakumi.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** An anime (episodes) or a manga (chapters): cover, info, favourite, list status. */
public class DetailsActivity extends Activity {

    /** Chapter lists already loaded, by WeebCentral series id (the reader reuses them). */
    static final Map<String, List<Api.Chapter>> CHAPTERS = new HashMap<>();

    int id;
    boolean manga;
    Media m;
    String sid;
    List<Api.Chapter> chapters = new ArrayList<>();
    final List<Object> rows = new ArrayList<>();   // Integer episode numbers or Api.Chapter (newest first)
    String filter = "";

    ListView list;
    LinearLayout header;
    TextView primary, favBtn, statusBtn, listNote;
    Adapter adapter;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        id = getIntent().getIntExtra("id", 0);
        manga = getIntent().getBooleanExtra("manga", false);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        ProgressBar pb = new ProgressBar(this);
        root.addView(pb, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        setContentView(root);
        Net.bg(() -> Api.one(id), media -> { m = media; manga = m.manga; build(root); }, e -> {
            root.removeAllViews();
            TextView t = Ui.text(this, "Couldn't load this title. Check your connection.", 15, Ui.MUTED, false);
            t.setGravity(Gravity.CENTER);
            root.addView(t, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (m != null) { paintActions(); if (adapter != null) adapter.notifyDataSetChanged(); }
    }

    void build(FrameLayout root) {
        root.removeAllViews();
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setItemsCanFocus(true);
        list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        header = Ui.col(this);
        list.addHeaderView(header, null, false);
        buildHeader();
        adapter = new Adapter();
        list.setAdapter(adapter);
        root.addView(list, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        if (manga) loadChapters();
        else {
            int n = m.available();
            for (int i = n; i >= 1; i--) rows.add(i);
            listNote.setText(n > 0 ? n + (n == 1 ? " episode" : " episodes") + (m.nextEp > 0 ? " · episode " + m.nextEp + " is next" : "") : "Not out yet.");
            adapter.notifyDataSetChanged();
        }
        primary.requestFocus();
    }

    void buildHeader() {
        FrameLayout top = new FrameLayout(this);
        ImageView banner = new ImageView(this);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.setAlpha(0.45f);
        top.addView(banner, new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(190)));
        Images.load(banner, m.banner.isEmpty() ? m.cover : m.banner, getResources().getDisplayMetrics().widthPixels / 2);
        LinearLayout info = Ui.row(this);
        info.setGravity(Gravity.BOTTOM);
        info.setPadding(Ui.dp(16), Ui.dp(90), Ui.dp(16), 0);
        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Ui.round(Ui.SURFACE2, 10));
        cover.setClipToOutline(true);
        info.addView(cover, Ui.lp(Ui.dp(110), Ui.dp(160)));
        Images.load(cover, m.cover, Ui.dp(110));
        LinearLayout tcol = Ui.col(this);
        TextView title = Ui.text(this, m.title, 21, Ui.TEXT, true);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        tcol.addView(title);
        tcol.addView(Ui.text(this, m.meta(), 13, Ui.MUTED, false), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
        if (!m.genres.isEmpty()) tcol.addView(Ui.text(this, TextUtils.join(" · ", m.genres.subList(0, Math.min(4, m.genres.size()))), 12, Ui.FAINT, false), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(4), 0, 0));
        info.addView(tcol, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ((LinearLayout.LayoutParams) tcol.getLayoutParams()).setMargins(Ui.dp(14), 0, 0, Ui.dp(4));
        top.addView(info, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        header.addView(top);

        LinearLayout actions = Ui.row(this);
        actions.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), 0);
        primary = Ui.button(this, "", true, v -> play());
        actions.addView(primary);
        favBtn = Ui.button(this, "♥", false, v -> {
            boolean on = Store.toggleFav(m);
            Ui.toast(this, on ? "Added to favourites" : "Removed from favourites");
            paintActions();
        });
        actions.addView(favBtn, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(8), 0, 0, 0));
        statusBtn = Ui.button(this, "", false, v -> pickStatus());
        actions.addView(statusBtn, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(8), 0, 0, 0));
        header.addView(actions);
        if (m.related != null) {
            Media r = m.related;
            TextView rel = Ui.button(this, manga ? "▶ Watch the anime" : "📖 Read the manga", false, v -> Ui.openDetails(this, r));
            header.addView(rel, Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(16), Ui.dp(10), 0, 0));
        }
        paintActions();

        String about = m.description.isEmpty() ? "No description yet." : Html.fromHtml(m.description, Html.FROM_HTML_MODE_LEGACY).toString().trim();
        TextView desc = Ui.text(this, about, 14, Ui.MUTED, false);
        desc.setLineSpacing(0, 1.15f);
        desc.setMaxLines(4);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setFocusable(true);
        desc.setBackground(Ui.focusable(Color.TRANSPARENT, 8));
        desc.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        desc.setOnClickListener(v -> desc.setMaxLines(desc.getMaxLines() == 4 ? 200 : 4));
        header.addView(desc, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(12), Ui.dp(14), Ui.dp(12), 0));

        TextView h = Ui.text(this, manga ? "Chapters" : "Episodes", 18, Ui.TEXT, true);
        header.addView(h, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(20), Ui.dp(16), 0));
        listNote = Ui.text(this, manga ? "Loading chapters…" : "", 13, Ui.FAINT, false);
        header.addView(listNote, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(2), Ui.dp(16), Ui.dp(6)));
        if (manga) {
            EditText go = new EditText(this);
            go.setHint("Go to chapter…");
            go.setHintTextColor(Ui.FAINT);
            go.setTextColor(Ui.TEXT);
            go.setSingleLine(true);
            go.setBackground(Ui.focusable(Ui.SURFACE2, 12));
            go.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
            go.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) { filter = s.toString().trim(); fillRows(); }
            });
            header.addView(go, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(8)));
        }
    }

    /** Main button: next episode / continue reading / read from chapter 1. Plus the heart and list status. */
    void paintActions() {
        JSONObject t = Store.track(m.kind(), m.id);
        boolean fav = Store.fav(m);
        favBtn.setText(fav ? "♥" : "♡");
        favBtn.setTextColor(fav ? Ui.ACCENT : Ui.TEXT);
        statusBtn.setText(t == null ? "+ Add to list" : Ui.statusLabel(t.optString("status"), manga) + " ▾");
        if (manga) {
            JSONObject r = Store.reading(m.id);
            primary.setText(r != null ? "📖 Continue · Ch " + r.optString("chapter") : "📖 Read chapter 1");
            primary.setEnabled(sid != null && !chapters.isEmpty());
            primary.setAlpha(primary.isEnabled() ? 1f : 0.5f);
        } else {
            JSONObject w = Store.watching(m.id);
            int next = nextEpisode();
            primary.setText(w != null && w.optInt("ep") == next && w.optDouble("time") > 30 ? "▶ Resume EP " + next : "▶ Play EP " + next);
            primary.setEnabled(m.available() > 0);
            primary.setAlpha(primary.isEnabled() ? 1f : 0.5f);
        }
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
        String cid = r != null ? r.optString("chapterId") : chapters.get(0).id;
        read(cid);
    }

    void watch(int ep) {
        WatchActivity.media = m;
        startActivity(new Intent(this, WatchActivity.class).putExtra("ep", ep));
    }

    void read(String cid) {
        ReaderActivity.media = m;
        startActivity(new Intent(this, ReaderActivity.class).putExtra("sid", sid).putExtra("cid", cid));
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
        Net.bg(() -> {
            String s = Api.findSeries(m);
            if (s == null) return null;
            List<Api.Chapter> c = Api.chapters(s);
            CHAPTERS.put(s, c);
            sid = s;
            return c;
        }, c -> {
            if (c == null || c.isEmpty()) { listNote.setText("No chapters to read in the app for this title yet."); return; }
            chapters = c;
            listNote.setText(c.size() + " chapters · ✓ = finished");
            fillRows();
            paintActions();
        }, e -> listNote.setText("Couldn't load chapters. Check your connection."));
    }

    void fillRows() {
        if (!manga) return;
        rows.clear();
        for (int i = chapters.size() - 1; i >= 0; i--) {
            Api.Chapter c = chapters.get(i);
            if (filter.isEmpty() || c.chapter.startsWith(filter) || c.title.toLowerCase().contains(filter.toLowerCase())) rows.add(c);
        }
        adapter.notifyDataSetChanged();
    }

    class Adapter extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View v, ViewGroup parent) {
            LinearLayout r;
            if (v == null) {
                r = Ui.row(DetailsActivity.this);
                r.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
                r.setBackground(Ui.focusable(Ui.SURFACE, 12));
                r.setFocusable(true);
                r.setClickable(true);
                TextView tick = Ui.text(DetailsActivity.this, "", 16, Ui.ACCENT, true);
                tick.setGravity(Gravity.CENTER);
                r.addView(tick, Ui.lp(Ui.dp(26), Ui.WRAP));
                LinearLayout c = Ui.col(DetailsActivity.this);
                TextView a = Ui.text(DetailsActivity.this, "", 15, Ui.TEXT, true);
                a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
                TextView b = Ui.text(DetailsActivity.this, "", 12, Ui.FAINT, false);
                b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END);
                c.addView(a); c.addView(b);
                r.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
                AbsListView.LayoutParams lp = new AbsListView.LayoutParams(Ui.MATCH, Ui.WRAP);
                r.setLayoutParams(lp);
                FrameLayout wrap = new FrameLayout(DetailsActivity.this);
                wrap.setPadding(Ui.dp(12), Ui.dp(3), Ui.dp(12), Ui.dp(3));
                wrap.addView(r);
                v = wrap;
            }
            r = (LinearLayout) ((FrameLayout) v).getChildAt(0);
            TextView tick = (TextView) r.getChildAt(0);
            LinearLayout c = (LinearLayout) r.getChildAt(1);
            TextView a = (TextView) c.getChildAt(0), b = (TextView) c.getChildAt(1);
            Object o = rows.get(i);
            boolean done;
            if (o instanceof Integer) {
                int ep = (Integer) o;
                JSONObject t = Store.track("anime", m.id);
                done = t != null && t.optInt("progress") >= ep;
                a.setText("Episode " + ep);
                JSONObject w = Store.watching(m.id);
                b.setText(w != null && w.optInt("ep") == ep && w.optDouble("dur") > 0 ? "Stopped at " + (int) (w.optDouble("time") / 60) + " min" : "");
                b.setVisibility(b.getText().length() > 0 ? View.VISIBLE : View.GONE);
                r.setOnClickListener(x -> watch(ep));
            } else {
                Api.Chapter ch = (Api.Chapter) o;
                done = Store.chapterDone(m.id, ch.chapter);
                a.setText(Ui.chapterLabel(ch.chapter) + (ch.title.isEmpty() ? "" : " · " + ch.title));
                b.setText(ch.at > 0 ? DateUtils.getRelativeTimeSpanString(ch.at).toString() : "");
                b.setVisibility(ch.at > 0 ? View.VISIBLE : View.GONE);
                r.setOnClickListener(x -> read(ch.id));
            }
            tick.setText(done ? "✓" : "•");
            tick.setTextColor(done ? Ui.ACCENT : Ui.LINE);
            a.setTextColor(done ? Ui.MUTED : Ui.TEXT);
            return v;
        }
    }
}
