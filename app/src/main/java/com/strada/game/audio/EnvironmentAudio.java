package com.strada.game.audio;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;

import java.io.IOException;

/** Music and ambience playback from bundled assets. */
public final class EnvironmentAudio {
    public static final String[] TRACKS = {"audio/Afterglow.mp3", "audio/Highline.mp3"};

    private final AssetManager assets;
    private MediaPlayer player;
    private int trackIndex;
    private boolean started;
    private float volume = .6f;

    public void setVolume(float v) {
        volume = Math.max(0, Math.min(1, v));
        if (player != null) {
            try { player.setVolume(volume, volume); } catch (IllegalStateException ignored) { }
        }
    }

    public EnvironmentAudio(Context context) {
        assets = context.getAssets();
    }

    public void play(int index) {
        trackIndex = ((index % TRACKS.length) + TRACKS.length) % TRACKS.length;
        stop();
        try (AssetFileDescriptor fd = assets.openFd(TRACKS[trackIndex])) {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            mp.setLooping(true);
            mp.prepare();
            mp.setVolume(volume, volume);
            mp.start();
            player = mp;
            started = true;
        } catch (IOException | RuntimeException e) {
            player = null;
        }
    }

    public void next() { play(trackIndex + 1); }

    public void pause() {
        if (player != null && started) {
            try { player.pause(); } catch (IllegalStateException ignored) { }
        }
    }

    public void resume() {
        if (player != null && started) {
            try { player.start(); } catch (IllegalStateException ignored) { }
        }
    }

    public void stop() {
        started = false;
        if (player != null) {
            try { player.stop(); } catch (IllegalStateException ignored) { }
            player.release();
            player = null;
        }
    }
}
