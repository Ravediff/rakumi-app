package dev.rakumi.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Theme studio: light or dark, presets, colours, an anime wallpaper with blur and dim, theme codes, your profile theme. */
public class ThemeActivity extends Activity {
    static final String[] ACCENTS = {"ff4d6d", "ff7eb6", "f43f5e", "fb923c", "fbbf24", "a3e635", "34d399", "0f9f74", "22d3ee", "3b82f6", "8b5cf6", "a78bfa", "e8559a", "c2410c"};
    static final String[] DARK_BG = {"07080d", "000000", "0b0d14", "110a1c", "150a11", "03101a", "06110a", "130806", "0c0a05", "141414"};
    static final String[] LIGHT_BG = {"f5f6fa", "ffffff", "fff4f8", "f1faf6", "f7f3ea", "eef4ff", "f6f0ff", "fff7ed", "eceef3", "f0fdfa"};

    LinearLayout col;
    LinearLayout walls;
    String query = "";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        build();
    }

    /** Redraws the whole screen with the new palette (a theme change shows at once). */
    void build() {
        Ui.init(this);
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(Ui.BG);
        LinearLayout outer = Ui.col(this);
        outer.setGravity(Gravity.CENTER_HORIZONTAL);
        col = Ui.col(this);
        col.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(40));
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, Ui.SURFACE2, v -> finish());
        back.setContentDescription("Back");
        top.addView(back, Ui.lp(Ui.dp(42), Ui.dp(42)));
        top.addView(Ui.heading(this, "Theme studio", 26), Ui.lp(Ui.WRAP, Ui.WRAP, Ui.dp(12), 0, 0, 0));
        col.addView(top);
        col.addView(Ui.text(this, "Make Rakumi yours. Changes show straight away, here and on every screen.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(8), 0, 0));

        LinearLayout mode = section("Mode");
        String[] modes = {"dark", "light", "auto"}, labels = {"Dark", "Light", "Match phone"};
        LinearLayout mr = Ui.row(this);
        for (int i = 0; i < 3; i++) {
            final String m = modes[i];
            mr.addView(Ui.chip(this, labels[i], m.equals(Theme.mode()), v -> {
                boolean wasLight = Ui.LIGHT;
                Theme.put("mode", m); Theme.put("preset", "custom");
                boolean nowLight = "light".equals(m) || ("auto".equals(m) && Theme.isLight(this));
                if (nowLight && !wasLight) { Theme.put("bg", "f5f6fa"); Theme.put("panel", "ffffff"); }
                if (!nowLight && wasLight) { Theme.put("bg", "07080d"); Theme.put("panel", "12141c"); }
                build();
            }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(8), 0));
        }
        mode.addView(mr);

        LinearLayout pre = section("Presets");
        GridLayout g = new GridLayout(this);
        int cols = Ui.wide(this) ? 5 : 3;
        g.setColumnCount(cols);
        int w = (Math.min(Ui.screenW(this), Ui.dp(760)) - Ui.dp(64) - Ui.dp(10) * (cols - 1)) / cols;
        int i = 0;
        for (String name : Theme.PRESETS.keySet()) {
            String[] p = Theme.PRESETS.get(name);
            LinearLayout card = Ui.col(this);
            boolean on = name.equals(Theme.preset());
            card.setBackground(Ui.focusable(on ? Ui.SURFACE2 : Ui.SURFACE, 14));
            card.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            card.setFocusable(true);
            card.setClickable(true);
            View art = new View(this);
            art.setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, Theme.hex(p[0], 0), Theme.hex(p[0], 0), Theme.hex(p[2], 0), Theme.hex(p[3], 0)));
            card.addView(art, Ui.lp(Ui.MATCH, Ui.dp(44)));
            card.addView(Ui.text(this, Theme.NAMES[i], 13, on ? Ui.ACCENT : Ui.TEXT, true), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(6), 0, 0));
            card.setOnClickListener(v -> { Theme.preset(name); build(); });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = w; lp.setMargins(0, 0, (i % cols == cols - 1) ? 0 : Ui.dp(10), Ui.dp(10));
            g.addView(card, lp);
            i++;
        }
        pre.addView(g);

        LinearLayout colours = section("Colours");
        colours.addView(Ui.text(this, "Accent", 14, Ui.TEXT, true));
        colours.addView(swatches(ACCENTS, Theme.accentHex(), c -> { Theme.put("accent", c); Theme.put("preset", "custom"); build(); }));
        colours.addView(Ui.text(this, "Second colour (gradients)", 14, Ui.TEXT, true), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        colours.addView(swatches(ACCENTS, Theme.get("accent2", "a78bfa"), c -> { Theme.put("accent2", c); Theme.put("preset", "custom"); build(); }));
        colours.addView(Ui.text(this, "Background", 14, Ui.TEXT, true), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        colours.addView(swatches(Ui.LIGHT ? LIGHT_BG : DARK_BG, Theme.get("bg", "07080d"), c -> {
            Theme.put("bg", c);
            Theme.put("panel", Ui.LIGHT ? "ffffff" : Theme.hex6(Theme.mix(Theme.hex(c, 0), 0xFFFFFFFF, .05)));
            Theme.put("preset", "custom"); build();
        }));

        LinearLayout wall = section("Wallpaper");
        wall.addView(Ui.text(this, "Anime art behind Home, Search, Library and Settings.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(10)));
        String cur = Theme.wallUrl();
        if (!cur.isEmpty()) {
            ImageView now = new ImageView(this);
            now.setScaleType(ImageView.ScaleType.CENTER_CROP);
            now.setBackground(Ui.round(Ui.SURFACE2, 12));
            now.setClipToOutline(true);
            Images.load(now, cur, Ui.dp(400));
            wall.addView(now, Ui.lp(Ui.MATCH, Ui.dp(90)));
            wall.addView(Ui.button(this, "No wallpaper", false, v -> { Theme.put("wallUrl", ""); build(); }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        }
        EditText q = new EditText(this);
        q.setHint("Search any anime for its art…");
        q.setTextColor(Ui.TEXT);
        q.setHintTextColor(Ui.FAINT);
        q.setSingleLine(true);
        q.setBackground(Ui.round(Ui.SURFACE2, 12));
        q.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        q.setText(query);
        wall.addView(q, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(12), 0, 0));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        walls = Ui.row(this);
        hs.addView(walls);
        wall.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        Runnable[] search = new Runnable[1];
        search[0] = () -> loadWalls(query);
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { query = s.toString().trim(); Net.MAIN.removeCallbacks(search[0]); Net.MAIN.postDelayed(search[0], 450); }
        });
        loadWalls(query);
        wall.addView(slider("Blur", 0, 40, Theme.blur(), "px", v -> Theme.putInt("blur", v)));
        wall.addView(slider("Darken", 0, 95, Theme.dim(), "%", v -> Theme.putInt("dim", v)));

        LinearLayout share = section("Share and profile");
        share.addView(Ui.text(this, "Theme codes work on the website's Theme studio too.", 13, Ui.MUTED, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, 0, Ui.dp(10)));
        LinearLayout r = Ui.row(this);
        r.addView(Ui.button(this, "Copy theme code", false, v -> {
            ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Rakumi theme", Theme.code()));
            Ui.toast(this, "Theme code copied");
        }), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        r.addView(Ui.gap(this, 10));
        r.addView(Ui.button(this, "Paste a theme", false, v -> paste()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        share.addView(r);
        share.addView(Ui.button(this, "Use as my profile theme", true, v -> profileTheme()), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        share.addView(Ui.text(this, Account.signedIn() ? "People who open your profile see it in this theme." : "Sign in (Settings → Account) to show this theme on your profile.", 12, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(8), 0, 0));
        share.addView(Ui.button(this, "Reset to default", false, v -> new AlertDialog.Builder(this).setMessage("Go back to the default theme?")
                .setPositiveButton("Reset", (d, x) -> { Theme.p.edit().clear().apply(); build(); }).setNegativeButton("Cancel", null).show()), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(14), 0, 0));

        outer.addView(col, new LinearLayout.LayoutParams(Ui.wide(this) ? Math.min(Ui.dp(760), Ui.screenW(this) - Ui.dp(100)) : Ui.MATCH, Ui.WRAP));
        sc.addView(outer);
        setContentView(sc);
        Ui.pad(sc, true, true, true, true);
    }

    LinearLayout section(String title) {
        TextView h = Ui.text(this, title.toUpperCase(), 12, Ui.ACCENT, true);
        h.setLetterSpacing(0.1f);
        col.addView(h, Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(6), Ui.dp(22), 0, Ui.dp(8)));
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.round(Ui.SURFACE, 20));
        card.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        col.addView(card, Ui.lp(Ui.MATCH, Ui.WRAP));
        return card;
    }

    interface PickColour { void on(String hex); }
    View swatches(String[] list, String cur, PickColour pick) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(8), 0, Ui.dp(4));
        for (String c : list) {
            FrameLayout f = new FrameLayout(this);
            boolean on = c.equalsIgnoreCase(cur);
            android.graphics.drawable.GradientDrawable d = Ui.round(Theme.hex(c, 0), 99);
            d.setStroke(Ui.dp(on ? 3 : 1), on ? Ui.TEXT : Ui.LINE);
            f.setBackground(d);
            f.setFocusable(true);
            f.setClickable(true);
            f.setContentDescription("#" + c);
            f.setForeground(Ui.focusable(0, 99));
            f.setOnClickListener(v -> pick.on(c));
            r.addView(f, Ui.lp(Ui.dp(38), Ui.dp(38), 0, 0, Ui.dp(10), 0));
        }
        hs.addView(r);
        return hs;
    }

    interface Slide { void on(int v); }
    View slider(String label, int min, int max, int value, String unit, Slide done) {
        LinearLayout box = Ui.col(this);
        TextView t = Ui.text(this, label + " · " + value + unit, 14, Ui.TEXT, true);
        box.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(16), 0, Ui.dp(4)));
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(value - min);
        s.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        s.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean user) { t.setText(label + " · " + (p + min) + unit); }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) { done.on(b.getProgress() + min); }
        });
        box.addView(s);
        return box;
    }

    /** Wide banners from your favourites and what you watch, or any anime you search for. */
    void loadWalls(String q) {
        if (walls == null) return;
        LinearLayout target = walls;
        Net.bg(() -> {
            JSONObject vars = new JSONObject();
            String query;
            if (q.length() >= 2) { vars.put("q", q); query = "query($q:String){ Page(perPage:12){ media(search:$q,type:ANIME,isAdult:false){ id bannerImage } } }"; }
            else {
                JSONArray ids = new JSONArray();
                for (JSONObject f : Store.favs("anime")) { if (ids.length() < 12) ids.put(f.optInt("id")); }
                for (JSONObject h : Store.continueWatching()) { if (ids.length() < 12) ids.put(h.optInt("id")); }
                if (ids.length() == 0) query = "query{ Page(perPage:12){ media(type:ANIME,sort:TRENDING_DESC,isAdult:false){ id bannerImage } } }";
                else { vars.put("ids", ids); query = "query($ids:[Int]){ Page(perPage:12){ media(id_in:$ids,type:ANIME){ id bannerImage } } }"; }
            }
            JSONArray a = Net.anilist(query, vars).getJSONObject("Page").getJSONArray("media");
            List<String> out = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) { String b = a.getJSONObject(i).optString("bannerImage"); if (Theme.ART.matcher(b).matches()) out.add(b); }
            return out;
        }, list -> {
            if (target != walls) return;
            target.removeAllViews();
            if (list.isEmpty()) { target.addView(Ui.text(this, "No art found.", 13, Ui.FAINT, false)); return; }
            for (String u : list) {
                ImageView v = new ImageView(this);
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                boolean on = u.equals(Theme.wallUrl());
                android.graphics.drawable.GradientDrawable d = Ui.round(Ui.SURFACE2, 10);
                if (on) d.setStroke(Ui.dp(3), Ui.ACCENT);
                v.setBackground(d);
                v.setClipToOutline(true);
                v.setPadding(on ? Ui.dp(3) : 0, on ? Ui.dp(3) : 0, on ? Ui.dp(3) : 0, on ? Ui.dp(3) : 0);
                v.setFocusable(true);
                v.setClickable(true);
                v.setOnClickListener(x -> { Theme.put("wallUrl", u); build(); });
                Images.load(v, u, Ui.dp(240));
                target.addView(v, Ui.lp(Ui.dp(200), Ui.dp(64), 0, 0, Ui.dp(10), 0));
            }
        }, e -> { if (target == walls) { target.removeAllViews(); target.addView(Ui.text(this, "Couldn't load art. Check your connection.", 13, Ui.FAINT, false)); } });
    }

    void paste() {
        EditText in = new EditText(this);
        in.setHint("RKT1.…");
        String clip = "";
        try { ClipData c = ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip(); if (c != null && c.getItemCount() > 0) clip = String.valueOf(c.getItemAt(0).coerceToText(this)); } catch (Exception ignored) {}
        if (clip.startsWith("RKT1.")) in.setText(clip);
        new AlertDialog.Builder(this).setTitle("Paste a theme code").setView(in)
                .setPositiveButton("Use it", (d, w) -> { if (Theme.fromCode(in.getText().toString())) { Ui.toast(this, "Theme applied"); build(); } else Ui.toast(this, "That isn't a Rakumi theme code."); })
                .setNegativeButton("Cancel", null).show();
    }

    /** Saves this theme to your profile, so people visiting it on the website or in the app see it. */
    void profileTheme() {
        if (!Account.signedIn()) { Account.signIn(this); return; }
        try {
            JSONObject th = new JSONObject().put("accent", Theme.accentHex()).put("accent2", Theme.get("accent2", "a78bfa"))
                    .put("bg", Theme.hex6(Ui.BG)).put("mode", Ui.LIGHT ? "light" : "dark").put("fx", Theme.get("fx", "none"))
                    .put("blur", Theme.blur()).put("dim", Theme.dim());
            if (!Theme.wallUrl().isEmpty()) th.put("wallUrl", Theme.wallUrl());
            JSONObject body = new JSONObject().put("theme", th);
            Net.bg(() -> Account.call("me", body, true), r -> { Account.setMe(r.optJSONObject("me")); Ui.toast(this, "Saved to your profile"); },
                    e -> Ui.toast(this, "Couldn't save. Check your connection."));
        } catch (Exception ignored) {}
    }
}
