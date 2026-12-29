package dev.rakumi.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * A live chat, the same room as on rakumi.net: Rakumi Live's (room ""), or a new episode's ("21-1100"), which the server
 * closes and deletes 12 hours after the episode aired. Read while the screen is open, less often when nobody is talking.
 */
public final class Chat extends LinearLayout {
    final Activity a;
    final String query;
    final Runnable ended;
    final LinearLayout list, form;
    final ScrollView box;
    TextView empty;
    long since, lastNew;
    boolean on, closed;
    final Set<String> ids = new HashSet<>();
    final Runnable poll = this::poll;

    /** at: when the episode aired (seconds); ended: called when the room has closed. */
    public Chat(Activity a, String room, long at, Runnable ended) {
        super(a);
        this.a = a;
        this.ended = ended;
        query = room.isEmpty() ? "" : "room=" + room + "&at=" + at;
        setOrientation(VERTICAL);
        list = Ui.col(a);
        list.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        empty = Ui.text(a, "No messages yet. Say hi!", 13, Ui.FAINT, false);
        list.addView(empty);
        // Grows with the messages up to a point, then scrolls inside itself, so the box to write in stays near.
        box = new ScrollView(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(Ui.dp(300), MeasureSpec.AT_MOST)); }
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                if (canScrollVertically(1) || canScrollVertically(-1)) getParent().requestDisallowInterceptTouchEvent(true);
                return super.onInterceptTouchEvent(e);
            }
        };
        box.setBackground(Ui.round(Ui.SURFACE, 14));
        box.addView(list);
        addView(box, Ui.lp(Ui.MATCH, Ui.WRAP));
        form = Ui.row(a);
        addView(form, Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(8), 0, 0));
        paintForm();
    }

    /** Call from onResume and onPause. */
    public void start() { if (closed) return; on = true; if (Account.signedIn() != (form.getChildCount() > 1)) paintForm(); lastNew = System.currentTimeMillis(); Net.MAIN.removeCallbacks(poll); Net.MAIN.post(poll); }
    public void stop() { on = false; Net.MAIN.removeCallbacks(poll); }

    void paintForm() {
        form.removeAllViews();
        if (!Account.signedIn()) {
            form.addView(Ui.button(a, R.drawable.ic_person, "Sign in to chat", false, v -> Account.signIn(a)), new LayoutParams(Ui.MATCH, Ui.WRAP));
            return;
        }
        EditText in = new EditText(a);
        in.setHint("Say something…");
        in.setSingleLine(true);
        in.setTextSize(15);
        in.setTextColor(Ui.TEXT); in.setHintTextColor(Ui.FAINT);
        in.setBackground(Ui.round(Ui.SURFACE2, 12));
        in.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(200)});
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        Runnable send = () -> {
            String text = in.getText().toString().trim();
            if (text.isEmpty()) return;
            in.setEnabled(false);
            Net.bg(() -> post(text), code -> {
                in.setEnabled(true);
                if (code == 200) { in.setText(""); lastNew = System.currentTimeMillis(); Net.MAIN.removeCallbacks(poll); poll(); }
                else if (code == 410) end();
                else if (code == 429) Ui.toast(a, "Slow down a little.");
                else if (code == 401) Ui.toast(a, "Sign in again to chat.");
                else Ui.toast(a, "Message not sent. Check your connection.");
            }, e -> { in.setEnabled(true); Ui.toast(a, "Message not sent. Check your connection."); });
        };
        in.setOnEditorActionListener((v, id, ev) -> { send.run(); return true; });
        form.addView(in, new LayoutParams(0, Ui.WRAP, 1));
        android.widget.ImageView b = Ui.iconButton(a, R.drawable.ic_send, Ui.TEXT, Ui.SURFACE2, v -> send.run());
        b.setContentDescription("Send");
        form.addView(b, Ui.lp(Ui.dp(44), Ui.dp(44), Ui.dp(8), 0, 0, 0));
    }

    /** Posts a message; returns the HTTP status (200 sent, 401 signed out, 410 closed, 429 too fast). */
    int post(String text) throws Exception {
        HttpURLConnection c = Net.open(Net.PROXY + "/live/chat" + (query.isEmpty() ? "" : "?" + query));
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Origin", Net.SITE);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + Account.token());
            try (java.io.OutputStream o = c.getOutputStream()) { o.write(new JSONObject().put("text", text).toString().getBytes(StandardCharsets.UTF_8)); }
            return c.getResponseCode();
        } finally { c.disconnect(); }
    }

    void end() { if (closed) return; closed = true; stop(); if (ended != null) ended.run(); }

    void poll() {
        if (closed) return;
        String path = "/live/chat?since=" + since + (query.isEmpty() ? "" : "&" + query);
        Net.bg(() -> Net.proxy(path), d -> { add(d.optJSONArray("list")); again(); },
                e -> { if (String.valueOf(e.getMessage()).contains("410")) end(); else again(); });
    }
    /** Every 5 seconds in a conversation, every 15 when it has been quiet for two minutes. */
    void again() { Net.MAIN.removeCallbacks(poll); if (on && !closed) Net.MAIN.postDelayed(poll, System.currentTimeMillis() - lastNew < 120_000 ? 5000 : 15_000); }

    void add(JSONArray l) {
        boolean end = !box.canScrollVertically(1), any = false;   // reading older messages: stay there
        for (int i = 0; l != null && i < l.length(); i++) {
            JSONObject m = l.optJSONObject(i);
            if (m == null || !ids.add(m.optString("id"))) continue;
            since = Math.max(since, m.optLong("at"));
            lastNew = System.currentTimeMillis();
            any = true;
            if (empty != null) { list.removeView(empty); empty = null; }
            JSONObject u = m.optJSONObject("u");
            String name = u == null ? "?" : u.optString("name", "?");
            int color;
            try { color = 0xFF000000 | Integer.parseInt(u == null ? "aaaaaa" : u.optString("color", "aaaaaa"), 16); } catch (Exception e) { color = Ui.MUTED; }
            SpannableStringBuilder sb = new SpannableStringBuilder(name + "  " + m.optString("text"));
            sb.setSpan(new ForegroundColorSpan(color), 0, name.length(), 0);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, name.length(), 0);
            TextView t = Ui.text(a, "", 14, Ui.TEXT, false);
            t.setText(sb);
            list.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP, 0, list.getChildCount() == 0 ? 0 : Ui.dp(6), 0, 0));
        }
        while (list.getChildCount() > 80) list.removeViewAt(0);
        if (any && end) box.post(() -> box.scrollTo(0, list.getHeight()));
    }
}
