package dev.rakumi.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** rakumi.net sends you back here (rakumi://mal?code=…) after you allow Rakumi on MyAnimeList: connects and brings your list. */
public class MalActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        Ui.toast(this, "Connecting MyAnimeList…");
        MalSync.finish(getIntent().getData(), msg -> {
            if (msg != null) Ui.toast(getApplicationContext(), msg);
            startActivity(new Intent(this, MainActivity.class).putExtra("tab", 3).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        });
    }
}
