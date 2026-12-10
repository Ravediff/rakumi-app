package dev.rakumi.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** The website sends you back here (rakumi://signed-in) after you sign in for the app; this finishes signing in. */
public class AuthActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Account.finish(this, () -> {
            Sync.first();
            startActivity(new Intent(this, SocialActivity.class).putExtra("page", "chats.html").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        });
        // If it can't finish (too late, no connection) there's nothing to show here: back to where you were.
        Net.MAIN.postDelayed(() -> { if (!isFinishing()) finish(); }, 15000);
    }
}
