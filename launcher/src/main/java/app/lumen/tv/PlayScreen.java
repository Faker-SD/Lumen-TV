package app.lumen.tv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Play on a screen of its own, for the Play tile and what opens it from outside home (a link
 * to a title). Home shows the same panel over its photograph instead ({@link HomeActivity}).
 */
public class PlayScreen extends Activity {
    private PlayHub hub;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        hub = new PlayHub(this, this::finish, false);
        setContentView(hub.view());
        hub.handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        hub.handle(intent);
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (hub != null && hub.grabbed(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (!hub.back()) finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        hub.result(request, result);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        hub.release();
    }
}
