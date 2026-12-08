package dev.rakumi.app;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Colours, sizes and the few view builders every screen shares. */
public final class Ui {
    private Ui() {}

    public static final int BG = 0xFF07080D, SURFACE = 0xFF11131C, SURFACE2 = 0xFF1A1D2A, LINE = 0xFF22263A;
    public static final int TEXT = 0xFFEEF0F7, MUTED = 0xFF9AA0B8, FAINT = 0xFF6B7088, ACCENT = 0xFFFF4D6D;
    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static float density = 2f;
    static boolean tv;

    public static void init(Activity a) {
        density = a.getResources().getDisplayMetrics().density;
        UiModeManager m = (UiModeManager) a.getSystemService(Context.UI_MODE_SERVICE);
        tv = m != null && m.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        Prefs.init(a); Store.init(a); Images.init(a);
        a.getWindow().setStatusBarColor(BG);
        a.getWindow().setNavigationBarColor(BG);
    }

    public static boolean isTv() { return tv; }
    public static int dp(float v) { return Math.round(v * density); }

    public static GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Background that shows a clear ring when focused (TV remote), a ripple when touched. */
    public static android.graphics.drawable.Drawable focusable(int color, float radiusDp) {
        GradientDrawable normal = round(color, radiusDp);
        GradientDrawable focused = round(color, radiusDp);
        focused.setStroke(dp(3), Color.WHITE);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, normal);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), s, round(Color.WHITE, radiusDp));
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    public static TextView button(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView b = text(c, label, 15, primary ? Color.WHITE : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(11), dp(18), dp(11));
        b.setBackground(focusable(primary ? ACCENT : SURFACE2, 12));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    public static TextView chip(Context c, String label, boolean on, View.OnClickListener l) {
        TextView b = text(c, label, 13, on ? Color.WHITE : MUTED, true);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setBackground(focusable(on ? ACCENT : SURFACE2, 99));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    public static LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    public static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    public static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    /** Card width: about 3.2 cards across a phone, fixed on tablets and TVs. */
    public static int cardWidth(Context c) {
        int w = c.getResources().getDisplayMetrics().widthPixels;
        return Math.min(Math.round(w / 3.3f), dp(tv ? 150 : 140));
    }

    /** A cover card that opens the details page. `badge` shows over the cover (progress, chapter…). */
    public static View card(Activity a, Media m, String badge, int width) {
        LinearLayout box = col(a);
        box.setPadding(dp(4), dp(4), dp(4), dp(6));
        box.setBackground(focusable(Color.TRANSPARENT, 12));
        box.setFocusable(true);
        box.setClickable(true);
        FrameLayout frame = new FrameLayout(a);
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(round(SURFACE2, 10));
        img.setClipToOutline(true);
        frame.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (badge != null && !badge.isEmpty()) {
            TextView b = text(a, badge, 11, Color.WHITE, true);
            b.setBackground(round(0xCC000000, 6));
            b.setPadding(dp(6), dp(2), dp(6), dp(2));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.START);
            bp.setMargins(dp(6), 0, 0, dp(6));
            frame.addView(b, bp);
        }
        if (Store.fav(m)) {
            TextView h = text(a, "♥", 14, ACCENT, true);
            FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.END);
            hp.setMargins(0, dp(4), dp(8), 0);
            frame.addView(h, hp);
        }
        box.addView(frame, lp(width - dp(8), Math.round((width - dp(8)) * 1.45f)));
        TextView t = text(a, m.title, 13, TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(t, lp(width - dp(8), WRAP, 0, dp(6), 0, 0));
        Images.load(img, m.cover, width);
        box.setOnClickListener(v -> openDetails(a, m));
        return box;
    }

    public static void openDetails(Activity a, Media m) {
        a.startActivity(new Intent(a, DetailsActivity.class).putExtra("id", m.id).putExtra("manga", m.manga));
    }

    /** A titled, horizontally scrolling row of cards. */
    public static View shelf(Activity a, String title, List<Media> items, List<String> badges) {
        LinearLayout wrap = col(a);
        TextView h = text(a, title, 18, TEXT, true);
        wrap.addView(h, lp(MATCH, WRAP, dp(16), dp(18), dp(16), dp(8)));
        HorizontalScrollView sc = new HorizontalScrollView(a);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setClipToPadding(false);
        sc.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout r = row(a);
        r.setGravity(Gravity.TOP);
        int w = cardWidth(a);
        for (int i = 0; i < items.size(); i++) r.addView(card(a, items.get(i), badges == null ? null : badges.get(i), w));
        sc.addView(r);
        wrap.addView(sc);
        return wrap;
    }

    public static Media slim(JSONObject o) { return Media.fromSlim(o); }

    public static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    public static String pretty(String enumName) {
        switch (enumName) {
            case "TV": return "TV";
            case "TV_SHORT": return "TV short";
            case "ONA": case "OVA": return enumName;
            case "ONE_SHOT": return "One-shot";
            default:
                String s = enumName.replace('_', ' ').toLowerCase(Locale.ROOT);
                return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
    }

    public static String statusLabel(String s, boolean manga) {
        switch (s) {
            case "current": return manga ? "Reading" : "Watching";
            case "planning": return manga ? "Plan to read" : "Plan to watch";
            case "completed": return "Completed";
            case "paused": return "Paused";
            case "dropped": return "Dropped";
            default: return s;
        }
    }

    public static String chapterLabel(String n) { return n == null || n.isEmpty() ? "One-shot" : "Chapter " + n; }
}
