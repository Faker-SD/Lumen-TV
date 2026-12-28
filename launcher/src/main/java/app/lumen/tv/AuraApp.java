package app.lumen.tv;

import android.app.Application;

/**
 * Aura's process, before any of its parts: the problem log and the crash watch go in first, so a
 * crash in the Home button service, the screensaver, the media listener or a background job is
 * kept too, not only one on the home screen.
 */
public class AuraApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Tint.read(this);
        // Light mode known from the process's start, for whatever runs before the home screen does
        // (a job, the screensaver, Control Center's tiles): the home screen applies it again as it opens
        Ui.light = Perf.light(this);
        Words.init(this);
        Trouble.init(this);
        Hang.watch();
        // how much the TV gives Lumen as it opens (the owner, 2026-12-23: it froze as the TV turned on)
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> Mem.noteAll("20 s after opening"), 20_000);
        Safety.watch(this);
        // the owner's own TVs tell of a problem by themselves (his ask, 2026-12-28)
        AutoReport.start(this);
        // phones and computers can play on the TV whenever Aura's process runs (the Home button
        // service keeps it running), not only while home is on screen
        Renderer.apply(this);
        HomeKeys.watchList(this);
        // the process is back (a job, a cast, a remote command) after Android ended it for memory:
        // on Android 11+ that put the Home button service on a "crashed" list, where only a switch
        // off and on brings it back, and waiting for someone to open Aura's home screen could mean
        // a Home button that does nothing for hours. A force-stop (firmware does that in standby)
        // takes the service off the list instead
        if (HomeKeys.wanted(this)) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (!HomeKeys.on(this)) HomeKeys.revive(this);
                else if (android.os.Build.VERSION.SDK_INT >= 30 && !HomeKeys.live && HomeKeys.takeover(this)) HomeKeys.heal(this);
                DailyJob.healing(this, HomeKeys.wanted(this));
            }, 6000);
        }
    }
}
