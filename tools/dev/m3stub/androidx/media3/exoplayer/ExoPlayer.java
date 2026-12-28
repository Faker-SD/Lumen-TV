package androidx.media3.exoplayer; import androidx.media3.common.*; public interface ExoPlayer extends Player {
    androidx.media3.common.Format getVideoFormat();
    androidx.media3.common.Format getAudioFormat();
    long getTotalBufferedDuration();

  final class Builder { public Builder(android.content.Context c, DefaultRenderersFactory r){} public Builder setLoadControl(DefaultLoadControl l){return this;} public ExoPlayer build(){return null;} }
  void setAudioAttributes(AudioAttributes a, boolean f); void setVideoSurfaceView(android.view.SurfaceView v); void setVideoTextureView(android.view.TextureView v); void setVolume(float f); void addListener(Player.Listener l); void removeListener(Player.Listener l);
  void seekToDefaultPosition(); void prepare(); void setMediaSource(androidx.media3.exoplayer.source.MediaSource m); void setMediaSource(androidx.media3.exoplayer.source.MediaSource m, long startMs); void setPlayWhenReady(boolean b);
  boolean getPlayWhenReady(); long getCurrentPosition(); androidx.media3.common.VideoSize getVideoSize(); long getDuration(); boolean isCurrentMediaItemLive(); long getBufferedPosition(); int getPlaybackState(); void stop(); void release(); boolean isCurrentMediaItemSeekable(); void seekTo(long p);
  Tracks getCurrentTracks(); TrackSelectionParameters getTrackSelectionParameters(); void setTrackSelectionParameters(TrackSelectionParameters p); void setPlaybackSpeed(float s); PlaybackException getPlayerError(); void setSeekParameters(SeekParameters p); SeekParameters getSeekParameters(); }