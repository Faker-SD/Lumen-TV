package androidx.media3.common; public interface Player {
    final class PositionInfo { }
 int DISCONTINUITY_REASON_SEEK = 1;
    int STATE_IDLE=1, STATE_BUFFERING=2, STATE_READY=3, STATE_ENDED=4, REPEAT_MODE_ONE=1; default void setRepeatMode(int m){} interface Listener {
        default void onPositionDiscontinuity(PositionInfo was, PositionInfo is, int why) { } default void onPlaybackStateChanged(int s){} default void onIsPlayingChanged(boolean on){} default void onPlayWhenReadyChanged(boolean on, int why){} default void onPlayerError(PlaybackException e){} default void onVideoSizeChanged(VideoSize v){} default void onTracksChanged(Tracks t){} default void onCues(androidx.media3.common.text.CueGroup g){} default void onRenderedFirstFrame(){} } }