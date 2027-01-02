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
        // brought back for another title, Android showed a picture of how it was left (the last title's page) before
        // the new one's Loading (the owner, 2026-12-24, a video): no such picture kept
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        hub = new PlayHub(this, this::finish, false);
        setContentView(hub.view());
        hub.handle(getIntent());
    }

    @Override
    protected void onStart() {
        super.onStart();
        // back from a film: the posters let go for it come back
        if (hub != null) hub.picturesBack();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // not stopped in between: no onStart
        if (hub != null) hub.postersAgain();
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
        // a title being found, its Loading over the page: a second OK or an arrow doesn't press what's under it
        if (hub != null && hub.loading()) {
            int c = e.getKeyCode();
            if (c >= android.view.KeyEvent.KEYCODE_DPAD_UP && c <= android.view.KeyEvent.KEYCODE_DPAD_CENTER || c == android.view.KeyEvent.KEYCODE_ENTER) return true;
        }
        // the remote's microphone: a title said, looked for in Movies (as on home)
        int k = e.getKeyCode();
        // Volume up over a muted trailer on a title's page or a collection: its sound on, as on home (the owner,
        // 2026-12-25: it stopped)
        if (k == android.view.KeyEvent.KEYCODE_VOLUME_UP && e.getAction() == android.view.KeyEvent.ACTION_DOWN) PlayVideo.unmutePreview();
        if (hub != null && (k == android.view.KeyEvent.KEYCODE_SEARCH || k == android.view.KeyEvent.KEYCODE_VOICE_ASSIST)) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                try {
                    startActivityForResult(new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_say_title)), HomeActivity.REQ_LISTEN);
                } catch (RuntimeException ex) {
                    hub.searchFor(null);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void finish() {
        super.finish();
        // a title's page closing: straight back, no blend of two pictures (the owner, 2026-12-23)
        overridePendingTransition(0, 0);
    }

    @Override
    public void onBackPressed() {
        if (!hub.back()) finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == HomeActivity.REQ_LISTEN) {
            java.util.ArrayList<String> got = data == null || result != RESULT_OK ? null : data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (got != null && !got.isEmpty()) hub.searchFor(got.get(0));
            return;
        }
        hub.result(request, result);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        hub.release();
    }
}
