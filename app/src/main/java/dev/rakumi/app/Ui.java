package dev.rakumi.app;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Colours, sizes, system-bar spacing and the view builders every screen shares. */
public final class Ui {
    private Ui() {}

    /* The palette: set from the theme (Theme.java) each time a screen starts, so a new theme shows on every screen. */
    public static int BG = 0xFF07080D, SURFACE = 0xFF10121A, SURFACE2 = 0xFF1A1D29, LINE = 0xFF262A3B;
    public static int TEXT = 0xFFF2F3F8, MUTED = 0xFFA3A8BF, FAINT = 0xFF6E7390, ACCENT = 0xFFFF4D6D, ACCENT2 = 0xFFFF7A59;
    public static boolean LIGHT = false;
    /** The page background with the given alpha (0x00-0xFF). */
    public static int bgA(int alpha) { return (alpha << 24) | (BG & 0xFFFFFF); }
    public static int surface2A(int alpha) { return (alpha << 24) | (SURFACE2 & 0xFFFFFF); }
    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static float density = 2f;
    static boolean tv;

    public static void init(Activity a) {
        density = a.getResources().getDisplayMetrics().density;
        UiModeManager m = (UiModeManager) a.getSystemService(Context.UI_MODE_SERVICE);
        tv = m != null && m.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        Prefs.init(a); Store.init(a); Images.init(a); Music.init(a); Account.init(a); Sync.init(a); MalSync.init(a);
        Theme.apply(a);
        a.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        edgeToEdge(a);
        lightBars(a, LIGHT);
    }

    /**
     * Draw behind the status and navigation bars on every phone (Android 15 does this anyway), and let each
     * screen add the bar sizes back as padding where its content must not go. This also covers phones with no
     * visible status bar, punch-hole or under-display cameras, and landscape where the bars sit on the side.
     */
    @SuppressWarnings("deprecation")
    static void edgeToEdge(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) { w.setNavigationBarContrastEnforced(false); w.setStatusBarContrastEnforced(false); }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** Dark status / navigation bar icons on a light theme. */
    @SuppressWarnings("deprecation")
    public static void lightBars(Activity a, boolean light) {
        Window w = a.getWindow();
        w.getDecorView();   // makes the window's views, which the bar settings need
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c == null) return;
            int m = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(light ? m : 0, m);
        } else if (Build.VERSION.SDK_INT >= 23) {
            View d = w.getDecorView();
            int f = d.getSystemUiVisibility();
            int bits = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
            d.setSystemUiVisibility(light ? f | bits : f & ~bits);
        }
    }

    /** Hides (true) or shows the status and navigation bars; swiping from the edge brings them back for a moment. */
    @SuppressWarnings("deprecation")
    public static void immersive(Activity a, boolean on) {
        Window w = a.getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c == null) return;
            if (on) {
                c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            } else c.show(WindowInsets.Type.systemBars());
        } else {
            int base = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            w.getDecorView().setSystemUiVisibility(on ? base | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : base);
        }
    }

    /** System bars + camera cutout, as {left, top, right, bottom} pixels. */
    @SuppressWarnings("deprecation")
    public static int[] bars(WindowInsets in) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets i = in.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            return new int[]{i.left, i.top, i.right, i.bottom};
        }
        int l = in.getStableInsetLeft(), t = in.getStableInsetTop(), r = in.getStableInsetRight(), b = in.getStableInsetBottom();
        if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
            android.view.DisplayCutout c = in.getDisplayCutout();
            l = Math.max(l, c.getSafeInsetLeft()); t = Math.max(t, c.getSafeInsetTop());
            r = Math.max(r, c.getSafeInsetRight()); b = Math.max(b, c.getSafeInsetBottom());
        }
        return new int[]{l, t, r, b};
    }

    public interface OnBars { void on(int[] bars); }

    /** Calls back with the bar sizes now and whenever they change (rotation, keyboard, split screen). */
    public static void onBars(View v, OnBars cb) {
        v.setOnApplyWindowInsetsListener((view, in) -> { cb.on(bars(in)); return in; });
        // Views added after the window is shown (tabs, list headers) need to ask for the sizes themselves.
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View x) { x.requestApplyInsets(); }
            @Override public void onViewDetachedFromWindow(View x) {}
        });
        if (v.isAttachedToWindow()) v.requestApplyInsets();
    }

    /**
     * A dark strip behind the status bar, so content scrolling under it doesn't clash with the clock.
     * Add it last to a FrameLayout; set its alpha to fade it in.
     */
    public static View statusScrim(Context c) {
        View v = new View(c);
        v.setBackground(fade(GradientDrawable.Orientation.TOP_BOTTOM, Ui.bgA(0xF5), Ui.bgA(0xD9)));
        v.setLayoutParams(new FrameLayout.LayoutParams(MATCH, 0, Gravity.TOP));
        onBars(v, b -> { ViewGroup.LayoutParams lp = v.getLayoutParams(); lp.height = b[1]; v.setLayoutParams(lp); });
        return v;
    }

    /** Keeps v's own padding and adds the bar sizes on the chosen sides. */
    public static void pad(View v, boolean left, boolean top, boolean right, boolean bottom) {
        int pl = v.getPaddingLeft(), pt = v.getPaddingTop(), pr = v.getPaddingRight(), pb = v.getPaddingBottom();
        onBars(v, b -> v.setPadding(pl + (left ? b[0] : 0), pt + (top ? b[1] : 0), pr + (right ? b[2] : 0), pb + (bottom ? b[3] : 0)));
    }

    /** Like pad on every side (top only if asked), and stays above the keyboard while you type. */
    @SuppressWarnings("deprecation")
    public static void padKeyboard(View v, boolean top) {
        int pl = v.getPaddingLeft(), pt = v.getPaddingTop(), pr = v.getPaddingRight(), pb = v.getPaddingBottom();
        onBars(v, b -> {
            WindowInsets in = v.getRootWindowInsets();
            int kb = in == null ? 0 : Build.VERSION.SDK_INT >= 30 ? in.getInsets(WindowInsets.Type.ime()).bottom : in.getSystemWindowInsetBottom();
            boolean typing = kb > b[3];
            v.setPadding(pl + b[0], pt + (top ? b[1] : 0), pr + b[2], pb + (typing ? 0 : b[3]));
            // A smaller view, not more padding: scroll views then bring the box you type in into sight.
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            int m = typing ? kb : 0;
            if (lp.bottomMargin != m) { lp.bottomMargin = m; v.setLayoutParams(lp); }
        });
    }

    public static boolean isTv() { return tv; }
    public static boolean landscape(Context c) { return c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }
    /** Side-by-side layouts: landscape phones, tablets and TVs. */
    public static boolean wide(Context c) { return tv || landscape(c); }
    public static int dp(float v) { return Math.round(v * density); }
    public static int screenW(Context c) { return c.getResources().getDisplayMetrics().widthPixels; }
    public static int screenH(Context c) { return c.getResources().getDisplayMetrics().heightPixels; }

    public static GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    public static GradientDrawable fade(GradientDrawable.Orientation o, int... colors) { return new GradientDrawable(o, colors); }

    /** Background that shows a clear ring when focused (TV remote), a ripple when touched. */
    public static Drawable focusable(int color, float radiusDp) {
        GradientDrawable normal = round(color, radiusDp);
        GradientDrawable focused = round(color, radiusDp);
        focused.setStroke(dp(2.5f), Color.WHITE);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, normal);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), s, round(Color.WHITE, radiusDp));
    }

    /** Main buttons: the flat accent colour (no gradient, like the website). */
    public static Drawable accentButton(float radiusDp) {
        GradientDrawable g = round(ACCENT, radiusDp);
        GradientDrawable f = round(ACCENT, radiusDp);
        f.setStroke(dp(2.5f), Color.WHITE);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, f);
        s.addState(new int[]{}, g);
        return new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), s, round(Color.WHITE, radiusDp));
    }

    public static Drawable tinted(Context c, int res, int color, int sizeDp) {
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    public static ImageView icon(Context c, int res, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        return v;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2), 1f);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    public static TextView heading(Context c, String s, float sp) {
        TextView t = text(c, s, sp, TEXT, true);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setLetterSpacing(-0.01f);
        return t;
    }

    public static TextView button(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView b = text(c, label, 14, primary ? Color.WHITE : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(44));
        b.setPadding(dp(18), dp(11), dp(18), dp(11));
        b.setBackground(primary ? accentButton(99) : focusable(SURFACE2, 99));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    /** A pill button with an icon before the label. */
    public static TextView button(Context c, int iconRes, String label, boolean primary, View.OnClickListener l) {
        TextView b = button(c, label, primary, l);
        b.setCompoundDrawablesRelative(tinted(c, iconRes, primary ? Color.WHITE : TEXT, 18), null, null, null);
        b.setCompoundDrawablePadding(dp(8));
        if (label.isEmpty()) { b.setPadding(dp(12), dp(11), dp(12), dp(11)); b.setCompoundDrawablePadding(0); }
        return b;
    }

    /** Round icon-only button (back, favourite…). */
    public static ImageView iconButton(Context c, int res, int color, int bg, View.OnClickListener l) {
        ImageView v = icon(c, res, color);
        v.setPadding(dp(10), dp(10), dp(10), dp(10));
        v.setBackground(focusable(bg, 99));
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnClickListener(l);
        return v;
    }

    public static TextView chip(Context c, String label, boolean on, View.OnClickListener l) {
        TextView b = text(c, label, 13, on ? Color.WHITE : MUTED, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(36));
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setBackground(on ? accentButton(99) : focusable(SURFACE2, 99));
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
    public static View gap(Context c, int dpW) { View v = new View(c); v.setLayoutParams(lp(dp(dpW), 1)); return v; }

    /** Card width for shelves: about 3.2 across a phone, fixed on wide screens. */
    public static int cardWidth(Context c) {
        int w = screenW(c);
        return wide(c) ? dp(tv ? 150 : 132) : Math.min(Math.round(w / 3.25f), dp(150));
    }

    /** A cover card that opens the details page. `badge` shows over the cover (progress, chapter…). */
    public static View card(Activity a, Media m, String badge, int width) {
        LinearLayout box = col(a);
        box.setPadding(dp(5), dp(5), dp(5), dp(8));
        box.setBackground(focusable(Color.TRANSPARENT, 16));
        box.setFocusable(true);
        box.setClickable(true);
        int iw = width - dp(10);
        FrameLayout frame = new FrameLayout(a);
        frame.setBackground(round(SURFACE2, 14));
        frame.setClipToOutline(true);
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
        // Soft shade at the bottom so badges stay readable on bright covers.
        View shade = new View(a);
        shade.setBackground(fade(GradientDrawable.Orientation.BOTTOM_TOP, 0xB0000000, 0x00000000));
        frame.addView(shade, new FrameLayout.LayoutParams(MATCH, iw / 2, Gravity.BOTTOM));
        if (m.score > 0) {
            TextView s = text(a, String.format(Locale.US, "%.1f", m.score / 10.0), 11, Color.WHITE, true);
            s.setCompoundDrawablesRelative(tinted(a, R.drawable.ic_star, 0xFFFFC857, 11), null, null, null);
            s.setCompoundDrawablePadding(dp(3));
            s.setBackground(round(0xB3000000, 99));
            s.setPadding(dp(7), dp(3), dp(7), dp(3));
            FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
            sp.setMargins(dp(6), dp(6), 0, 0);
            frame.addView(s, sp);
        }
        if (badge != null && !badge.isEmpty()) {
            TextView b = text(a, badge, 11, Color.WHITE, true);
            b.setBackground(accentButton(99));
            b.setPadding(dp(8), dp(3), dp(8), dp(3));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.START);
            bp.setMargins(dp(6), 0, 0, dp(6));
            frame.addView(b, bp);
        }
        if (Store.fav(m)) {
            ImageView h = icon(a, R.drawable.ic_heart, ACCENT);
            h.setBackground(round(0xB3000000, 99));
            h.setPadding(dp(4), dp(4), dp(4), dp(4));
            FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END);
            hp.setMargins(0, dp(6), dp(6), 0);
            frame.addView(h, hp);
        }
        box.addView(frame, lp(iw, Math.round(iw * 1.45f)));
        TextView t = text(a, m.title, 13, TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(t, lp(iw, WRAP, dp(2), dp(8), 0, 0));
        String sub = sub(m);
        if (!sub.isEmpty()) {
            TextView s = text(a, sub, 11, FAINT, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(s, lp(iw, WRAP, dp(2), dp(3), 0, 0));
        }
        Images.load(img, m.cover, iw);
        box.setOnClickListener(v -> openDetails(a, m));
        return box;
    }

    static String sub(Media m) {
        StringBuilder b = new StringBuilder();
        if (!m.format.isEmpty()) b.append(pretty(m.format));
        if (m.year > 0) b.append(b.length() > 0 ? " · " : "").append(m.year);
        return b.toString();
    }

    public static void openDetails(Activity a, Media m) {
        a.startActivity(new Intent(a, DetailsActivity.class).putExtra("id", m.id).putExtra("manga", m.manga));
    }

    /** A titled, horizontally scrolling row of cards. */
    public static View shelf(Activity a, String title, List<Media> items, List<String> badges) { return shelf(a, title, items, badges, null); }

    /** A row of covers. With `all`, the heading gets a "See all" link. */
    public static View shelf(Activity a, String title, List<Media> items, List<String> badges, Runnable all) {
        LinearLayout wrap = col(a);
        TextView h = heading(a, title, 19);
        if (all == null) wrap.addView(h, lp(MATCH, WRAP, dp(18), dp(22), dp(16), dp(10)));
        else {
            LinearLayout head = row(a);
            head.addView(h, new LinearLayout.LayoutParams(0, WRAP, 1));
            TextView more = text(a, "See all", 14, ACCENT, true);
            more.setPadding(dp(12), dp(8), dp(12), dp(8));
            more.setFocusable(true); more.setClickable(true);
            more.setBackground(round(0, 18));
            more.setOnFocusChangeListener((v, f) -> v.setBackground(round(f ? SURFACE2 : 0, 18)));
            more.setOnClickListener(v -> all.run());
            head.addView(more);
            wrap.addView(head, lp(MATCH, WRAP, dp(18), dp(16), dp(6), dp(4)));
        }
        HorizontalScrollView sc = new HorizontalScrollView(a);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setClipToPadding(false);
        sc.setPadding(dp(13), 0, dp(13), 0);
        LinearLayout r = row(a);
        r.setGravity(Gravity.TOP);
        int w = cardWidth(a);
        for (int i = 0; i < items.size(); i++) r.addView(card(a, items.get(i), badges == null ? null : badges.get(i), w));
        sc.addView(r);
        wrap.addView(sc);
        return wrap;
    }

    /** "Couldn't load" with a retry button. */
    public static View retry(Activity a, String what, Runnable again) {
        LinearLayout r = row(a);
        r.setPadding(dp(18), dp(14), dp(18), dp(14));
        TextView t = text(a, what, 13, FAINT, false);
        r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1));
        r.addView(button(a, "Retry", false, v -> again.run()));
        return r;
    }

    public static Media slim(JSONObject o) { return Media.fromSlim(o); }

    public static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    /** "5m", "3h", "2d" ago. */
    public static String ago(long at) {
        long s = Math.max(0, (System.currentTimeMillis() - at) / 1000);
        if (s < 3600) return Math.max(1, s / 60) + "m";
        if (s < 86400) return s / 3600 + "h";
        return s / 86400 + "d";
    }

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
