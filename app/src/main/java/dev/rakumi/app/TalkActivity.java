package dev.rakumi.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The comments of an anime or a manga, opened from its page. */
public class TalkActivity extends Activity {
    static Media media;
    Talk talk;

    static void open(Activity a, Media m) { media = m; a.startActivity(new android.content.Intent(a, TalkActivity.class)); }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        if (media == null) { finish(); return; }
        LinearLayout col = Ui.col(this);
        col.setBackgroundColor(Ui.BG);
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(16), Ui.dp(8));
        android.widget.ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, 0, v -> finish());
        back.setContentDescription("Back");
        top.addView(back, Ui.lp(Ui.dp(44), Ui.dp(44), 0, 0, Ui.dp(6), 0));
        TextView t = Ui.heading(this, media.title, 18);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        col.addView(top);
        ScrollView sc = new ScrollView(this);
        talk = new Talk(this);
        talk.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(16), Ui.dp(28));
        sc.addView(talk);
        col.addView(sc, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(col, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        setContentView(root);
        Ui.padKeyboard(col, true);
        talk.show(media, 0);
    }

    @Override protected void onResume() { super.onResume(); if (talk != null) talk.resume(); }
}
