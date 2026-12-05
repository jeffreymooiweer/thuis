package nl.thuis.launcher;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.SystemClock;

/** Preloaded, separate cues keep the dot click aligned with its visual pop. */
final class StartupSound {
    private final Context context;
    private SoundPool pool;
    private int reveal, dot, revealStream, dotStream, pending;
    private long requested;
    private boolean revealLoaded, dotLoaded, used, dotUsed, cancelled;
    StartupSound(Context context) {
        this.context = context;
        pool = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        pool.setOnLoadCompleteListener((p, id, status) -> {
            if (status != 0 || pool == null) return;
            if (id == reveal) revealLoaded = true;
            if (id == dot) dotLoaded = true;
            // Do not play a delayed click after its matching visual has passed.
            if (pending == id && !cancelled && SystemClock.uptimeMillis() - requested < 220) start(id);
        });
        reveal = pool.load(context, R.raw.startup, 1);
        dot = pool.load(context, R.raw.startup_dot, 1);
    }
    void play(String cue, boolean preview) {
        if (pool == null) return;
        int id;
        if ("reveal".equals(cue)) {
            if (preview) { stop(); used = false; }
            if (used) return;
            used = true; dotUsed = false; cancelled = false;
            AudioManager audio = (AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
            if (audio != null && audio.isMusicActive()) { cancelled = true; return; }
            id = reveal;
        } else if ("dot".equals(cue) && used && !dotUsed && !cancelled) {
            dotUsed = true; id = dot;
        } else return;
        pending = id; requested = SystemClock.uptimeMillis();
        if ((id == reveal && revealLoaded) || (id == dot && dotLoaded)) start(id);
    }
    private void start(int id) {
        pending = 0;
        int stream = pool.play(id, .6f, .6f, 1, 0, 1f);
        if (id == reveal) revealStream = stream; else dotStream = stream;
    }
    void stop() {
        cancelled = true; pending = 0;
        if (pool != null) {
            if (revealStream != 0) pool.stop(revealStream);
            if (dotStream != 0) pool.stop(dotStream);
        }
        revealStream = dotStream = 0;
    }
    void close() { stop(); if (pool != null) {pool.release(); pool = null;} }
}
