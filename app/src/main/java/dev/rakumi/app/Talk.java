package dev.rakumi.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Comments under an anime, an episode or a manga. They are a thread in Rakumi's forum, the same one the website shows
 * there: "anime21", "anime21e5" or "manga30013". The first comment makes the thread.
 */
public final class Talk extends LinearLayout {
    final Activity a;
    String thread = "", title = "", cover = "", draft = "";
    int seq, re;
    boolean all;
    JSONObject data;
    final TextView head;
    final LinearLayout form, list;
    EditText in;

    public Talk(Activity a) {
        super(a);
        this.a = a;
        setOrientation(VERTICAL);
        head = Ui.heading(a, "Comments", 18);
        addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));
        form = Ui.col(a);
        addView(form, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(10), 0, 0));
        list = Ui.col(a);
        addView(list, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(4), 0, 0));
    }

    /** ep 0: the title itself. */
    public void show(Media m, int ep) {
        String id = m.kind() + m.id + (ep > 0 ? "e" + ep : "");
        if (id.equals(thread)) return;
        thread = id; title = m.title; cover = m.cover; draft = ""; re = 0; all = false; data = null;
        head.setText("Comments");
        list.removeAllViews();
        list.addView(Ui.text(a, "Loading comments…", 13, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(8), 0, 0));
        paintForm();
        load();
    }

    /** Call from onResume: after signing in, the comments show what's yours. */
    boolean in0 = Account.signedIn();
    void resume() { if (in0 != Account.signedIn()) { in0 = !in0; if (!thread.isEmpty()) load(); } }

    void load() {
        final int my = ++seq;
        final String id = thread;
        Net.bg(() -> Account.call("forum/t/" + id + "?about=1", null, Account.signedIn()), d -> { if (my == seq) { data = d; paint(); } }, e -> {
            if (my != seq) return;
            list.removeAllViews();
            boolean closed = "not found".equals(e.getMessage());
            if (closed) form.removeAllViews();
            list.addView(Ui.text(a, closed ? "Comments are closed here." : "Comments didn't load.", 13, Ui.MUTED, false));
            if (!closed) list.addView(Ui.button(a, "Try again", false, v -> load()), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(8), 0, 0));
        });
    }

    void paintForm() {
        form.removeAllViews();
        if (re > 0 && data != null) {
            TextView t = Ui.chip(a, "Replying to " + who(post(re)).optString("name") + "  ✕", false, v -> { re = 0; paintForm(); });
            form.addView(t, Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(8)));
        }
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.BOTTOM);
        in = new EditText(a);
        in.setHint("Write a comment…");
        in.setText(draft);
        in.setSelection(in.length());
        in.setTextSize(15);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMaxLines(6);
        in.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5000)});
        in.setTextColor(Ui.TEXT); in.setHintTextColor(Ui.FAINT);
        in.setBackground(Ui.round(Ui.SURFACE2, 12));
        in.setPadding(Ui.dp(14), Ui.dp(11), Ui.dp(14), Ui.dp(11));
        row.addView(in, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        ImageView send = Ui.iconButton(a, R.drawable.ic_send, Color.WHITE, Ui.ACCENT, null);
        send.setContentDescription("Post comment");
        send.setOnClickListener(v -> post(send));
        row.addView(send, Ui.lp(Ui.dp(44), Ui.dp(44), Ui.dp(8), 0, 0, 0));
        form.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP));
        form.addView(Ui.text(a, "Hide a spoiler: ||like this||", 12, Ui.FAINT, false), Ui.lp(Ui.MATCH, Ui.WRAP, Ui.dp(2), Ui.dp(6), 0, 0));
    }

    void post(View btn) {
        draft = in.getText().toString();
        if (draft.trim().isEmpty()) return;
        // Signed out you can write first; the text stays while you sign in.
        if (!Account.signedIn()) { Ui.toast(a, "Sign in to comment"); Account.signIn(a); return; }
        btn.setEnabled(false);
        final String id = thread;
        try {
            JSONObject b = new JSONObject().put("thread", id).put("body", draft.trim()).put("about", new JSONObject().put("t", title).put("c", cover));
            if (re > 0) b.put("re", re);
            Net.bg(() -> Account.call("forum/reply", b, true), x -> {
                if (!id.equals(thread)) return;
                draft = ""; re = 0;
                ((android.view.inputmethod.InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
                paintForm(); load();
            }, e -> { btn.setEnabled(true); failed(e); });
        } catch (Exception ignored) { btn.setEnabled(true); }
    }

    void failed(Exception e) {
        String m = String.valueOf(e.getMessage());
        Ui.toast(a, m.contains("slow down") ? "Slow down a little and try again." : !Account.signedIn() ? "Sign in again to do that." : "That didn't work. Try again.");
    }

    JSONObject post(int id) {
        JSONArray p = data == null ? null : data.optJSONArray("posts");
        for (int i = 0; p != null && i < p.length(); i++) if (p.optJSONObject(i).optInt("id") == id) return p.optJSONObject(i);
        return null;
    }
    JSONObject who(JSONObject p) {
        JSONObject us = data == null ? null : data.optJSONObject("users"), u = us == null || p == null ? null : us.optJSONObject(p.optString("uid"));
        if (u != null && u.has("code")) return u;
        try { return new JSONObject().put("name", "Deleted user").put("color", "666666"); } catch (Exception e) { return new JSONObject(); }
    }

    void paint() {
        list.removeAllViews();
        JSONArray p = data.optJSONArray("posts"), lk = data.optJSONArray("liked");
        Set<String> liked = new HashSet<>();
        for (int i = 0; lk != null && i < lk.length(); i++) liked.add(lk.optString(i));
        List<JSONObject> live = new ArrayList<>();
        for (int i = p == null ? -1 : p.length() - 1; i >= 0; i--) if (p.optJSONObject(i).optInt("deleted") == 0) live.add(p.optJSONObject(i));
        head.setText(live.isEmpty() ? "Comments" : "Comments · " + live.size());
        if (in != null) in.setHint(live.isEmpty() ? "Be the first to comment…" : "Write a comment…");
        int n = all ? live.size() : Math.min(12, live.size());
        for (int i = 0; i < n; i++) list.addView(row(live.get(i), liked), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        if (n < live.size()) list.addView(Ui.button(a, "Show all " + live.size(), false, v -> { all = true; paint(); }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(14), 0, 0));
        JSONArray near = data.optJSONArray("near");
        if (near != null && near.length() > 0) {
            list.addView(Ui.text(a, "More in the forum", 14, Ui.TEXT, true), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(20), 0, Ui.dp(2)));
            for (int i = 0; i < near.length(); i++) {
                JSONObject x = near.optJSONObject(i);
                TextView t = Ui.text(a, x.optString("title") + "  ·  " + x.optInt("replies"), 14, Ui.MUTED, false);
                t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setPadding(Ui.dp(4), Ui.dp(10), Ui.dp(4), Ui.dp(10));
                t.setBackground(Ui.focusable(Color.TRANSPARENT, 10));
                t.setFocusable(true); t.setClickable(true);
                t.setOnClickListener(v -> SocialActivity.open(a, "forum.html?t=" + Net.enc(x.optString("id"))));
                list.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
        }
    }

    View row(JSONObject p, Set<String> liked) {
        JSONObject u = who(p), me = Account.signedIn() ? Account.me() : null;
        boolean mine = me != null && p.optString("uid").equals(me.optString("id")), team = me != null && "admin".equals(me.optString("role"));
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.TOP);
        View face = face(a, u, 34);
        if (u.has("code")) face.setOnClickListener(v -> SocialActivity.open(a, "profile.html#@" + u.optString("code")));
        r.addView(face, Ui.lp(Ui.dp(34), Ui.dp(34), 0, Ui.dp(2), Ui.dp(12), 0));
        LinearLayout c = Ui.col(a);
        String name = u.optString("name"), tag = u.optBoolean("admin") || u.optInt("admin") == 1 ? "  Team" : "", when = "  " + Ui.ago(p.optLong("created")) + (p.optLong("edited") > 0 ? " · edited" : "");
        SpannableStringBuilder by = new SpannableStringBuilder(name + tag + when);
        by.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, name.length() + tag.length(), 0);
        if (!tag.isEmpty()) by.setSpan(new ForegroundColorSpan(Ui.ACCENT), name.length(), name.length() + tag.length(), 0);
        by.setSpan(new ForegroundColorSpan(Ui.FAINT), name.length() + tag.length(), by.length(), 0);
        TextView nt = Ui.text(a, "", 13, Ui.TEXT, false);
        nt.setText(by);
        c.addView(nt);
        JSONObject q = p.isNull("re") ? null : post(p.optInt("re"));
        if (q != null && q.optInt("deleted") == 0) {
            TextView qt = Ui.text(a, who(q).optString("name") + ": " + q.optString("body").replaceAll("(?s)\\|\\|.*?(\\|\\||$)", "▒▒▒"), 12, Ui.MUTED, false);
            qt.setMaxLines(2); qt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            qt.setBackground(Ui.round(Ui.SURFACE, 8));
            qt.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
            c.addView(qt, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(5), 0, 0));
        }
        TextView body = Ui.text(a, "", 15, Ui.TEXT, false);
        body.setLineSpacing(Ui.dp(2), 1f);
        body(body, p.optString("body"));
        c.addView(body, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(3), 0, 0));
        LinearLayout acts = Ui.row(a);
        boolean on = liked.contains("p:" + p.optInt("id"));
        TextView like = act((on ? "♥ " : "♡ ") + p.optInt("likes"), on ? Ui.ACCENT : Ui.MUTED, null);
        like.setContentDescription("Like");
        if (!mine) like.setOnClickListener(v -> {
            if (!Account.signedIn()) { Account.signIn(a); return; }
            call("forum/like", "post", p.optInt("id"), x -> { boolean yes = x.optBoolean("on"); like.setText((yes ? "♥ " : "♡ ") + x.optInt("n")); like.setTextColor(yes ? Ui.ACCENT : Ui.MUTED); });
        });
        acts.addView(like);
        acts.addView(act("Reply", Ui.MUTED, v -> { draft = in.getText().toString(); re = p.optInt("id"); paintForm(); in.requestFocus(); ((android.view.inputmethod.InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(in, 0); }));
        if (mine || team) acts.addView(act("Delete", Ui.MUTED, v -> new android.app.AlertDialog.Builder(a).setMessage("Delete this comment?")
                .setPositiveButton("Delete", (d, w) -> call("forum/del", "post", p.optInt("id"), x -> load())).setNegativeButton("Cancel", null).show()));
        if (me != null && !mine) acts.addView(act("Report", Ui.MUTED, v -> report(p.optInt("id"))));
        c.addView(acts, Ui.lp(Ui.WRAP, Ui.WRAP, -Ui.dp(8), Ui.dp(2), 0, 0));
        r.addView(c, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        return r;
    }

    void report(int id) {
        String[] why = {"Spam", "Rude or hateful", "Spoiler", "Something else"}, keys = {"spam", "abuse", "spoiler", "other"};
        new android.app.AlertDialog.Builder(a).setTitle("Report this comment").setItems(why, (d, i) -> {
            try {
                JSONObject b = new JSONObject().put("kind", "post").put("target", String.valueOf(id)).put("reason", keys[i]);
                Net.bg(() -> Account.call("report", b, true), x -> Ui.toast(a, "Reported. Thank you."), this::failed);
            } catch (Exception ignored) {}
        }).show();
    }

    TextView act(String s, int color, View.OnClickListener l) {
        TextView t = Ui.text(a, s, 13, color, true);
        t.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        t.setBackground(Ui.focusable(Color.TRANSPARENT, 10));
        t.setFocusable(true); t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    void call(String path, String key, int id, Net.Done<JSONObject> ok) {
        try { JSONObject b = new JSONObject().put(key, id); Net.bg(() -> Account.call(path, b, true), ok, this::failed); } catch (Exception ignored) {}
    }

    static final Pattern PARTS = Pattern.compile("(?s)\\|\\|(.+?)\\|\\||(https?://[^\\s<|]{3,300})");
    /** Plain text with tappable links and ||hidden|| parts shown on tap, like on the website. */
    void body(TextView t, String s) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        Matcher m = PARTS.matcher(s);
        int at = 0;
        boolean taps = false;
        while (m.find()) {
            b.append(s, at, m.start());
            int from = b.length();
            if (m.group(1) != null) {
                b.append(m.group(1));
                int grey = Ui.FAINT;
                BackgroundColorSpan bg = new BackgroundColorSpan(grey);
                ForegroundColorSpan fg = new ForegroundColorSpan(grey);
                ClickableSpan open = new ClickableSpan() {
                    @Override public void onClick(View v) { Spannable x = (Spannable) t.getText(); x.removeSpan(bg); x.removeSpan(fg); x.removeSpan(this); }
                    @Override public void updateDrawState(android.text.TextPaint p) { p.setUnderlineText(false); }
                };
                b.setSpan(open, from, b.length(), 0);
                b.setSpan(bg, from, b.length(), 0);
                b.setSpan(fg, from, b.length(), 0);
            } else {
                String url = m.group(2);
                b.append(url);
                b.setSpan(new android.text.style.URLSpan(url), from, b.length(), 0);
            }
            taps = true;
            at = m.end();
        }
        b.append(s, at, s.length());
        t.setLinkTextColor(Ui.ACCENT);
        t.setText(b, TextView.BufferType.SPANNABLE);
        if (taps) t.setMovementMethod(LinkMovementMethod.getInstance());
    }

    /** A round profile picture, or the first letter on the person's colour. */
    static FrameLayout face(Activity a, JSONObject u, int dp) {
        FrameLayout f = new FrameLayout(a);
        int color;
        try { color = 0xFF000000 | Integer.parseInt(u.optString("color", "666666"), 16); } catch (Exception e) { color = 0xFF666666; }
        f.setBackground(Ui.round(color, 99));
        f.setClipToOutline(true);
        String n = u.optString("name", "?");
        TextView t = Ui.text(a, n.isEmpty() ? "?" : n.substring(0, n.offsetByCodePoints(0, 1)).toUpperCase(), dp * 0.42f, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        f.addView(t, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        if (u.optLong("pic") > 0 && !u.optString("id").isEmpty()) {
            ImageView pic = new ImageView(a);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(pic, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            Images.load(pic, Net.PROXY + "/acct/pic/" + u.optString("id") + "?v=" + u.optLong("pic"), Ui.dp(dp));
        }
        return f;
    }
}
