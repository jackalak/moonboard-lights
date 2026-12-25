package local.boardlights;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;

/**
 * Plays the start screen's tracks one after the other, made as they play (Synth.java), and the
 * cheer for a send (Cheer.java). One of each for the whole app, whatever screen is built again.
 */
final class Music {
    /** Told, on the main thread, which track has started. */
    interface Shown {
        void track(int number, String name);
    }

    private static final float VOLUME = 0.7f;       // against the phone's own volume: it is background music
    private static final int CHUNK = 2048;

    private Music() {
    }

    private static final class Play extends Thread {
        volatile boolean stop, skip;
        private final Play before;
        private final int first;
        private final Handler main;
        private final Shown shown;

        Play(Play before, int first, Handler main, Shown shown) {
            super("music");
            setDaemon(true);
            this.before = before;
            this.first = first;
            this.main = main;
            this.shown = shown;
        }

        @Override
        public void run() {
            // One at a time: the one before is fading out.
            if (before != null) {
                try {
                    before.join(2500);
                } catch (InterruptedException e) {
                    return;
                }
            }
            AudioTrack track = null;
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
                track = track(Synth.RATE / 4 * 4, AudioTrack.MODE_STREAM);
                track.play();
                Synth.Song[] songs = Songs.all();
                short[] buf = new short[CHUNK * 2];
                int n = Math.floorMod(first, songs.length);
                while (!stop) {
                    final Synth.Song song = songs[n];
                    final int number = n;
                    main.post(() -> {
                        if (!stop) shown.track(number, song.name);
                    });
                    Synth.Player player = new Synth.Player(song);
                    // Each track comes in over a third of a second: no click, no jump.
                    float gain = 0;
                    boolean more = true;
                    while (more && !stop && !skip) {
                        more = player.render(buf, CHUNK);
                        gain = scale(buf, gain, 1);
                        track.write(buf, 0, buf.length);
                    }
                    // Stopped or skipped: out within a quarter of a second, from where it is.
                    for (int i = 0; i < 8 && gain > 0.003f && (stop || skip); i++) {
                        player.render(buf, CHUNK);
                        gain = scale(buf, gain, 0);
                        track.write(buf, 0, buf.length);
                    }
                    skip = false;
                    n = (n + 1) % songs.length;
                }
            } catch (Throwable t) {
                // No sound, then: the app goes on without it.
            } finally {
                stop = true;
                if (track != null) {
                    try {
                        // What was written is played out first: that is the fade.
                        track.stop();
                        Thread.sleep(320);
                    } catch (RuntimeException | InterruptedException e) {
                        // it was never started, or the app is closing
                    }
                    track.release();
                }
            }
        }

        /** Makes the buffer as loud as gain, moving gain towards the target as it goes. */
        private static float scale(short[] buf, float gain, float target) {
            final float step = 1f / (Synth.RATE * 0.22f);
            for (int i = 0; i < buf.length; i += 2) {
                if (gain < target) gain = Math.min(target, gain + step);
                else if (gain > target) gain = Math.max(target, gain - step);
                float g = gain * VOLUME;
                buf[i] = (short) (buf[i] * g);
                buf[i + 1] = (short) (buf[i + 1] * g);
            }
            return gain;
        }
    }

    private static AudioTrack track(int bytes, int mode) {
        int min = AudioTrack.getMinBufferSize(Synth.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(Synth.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(Math.max(min, bytes))
                .setTransferMode(mode)
                .build();
    }

    private static Play now;
    private static long quietSince;

    static int count() {
        return Songs.all().length;
    }

    static synchronized boolean playing() {
        return now != null && now.isAlive() && !now.stop;
    }

    /** Whether the sound heard right now can still be ours (it takes a moment to fade). */
    static synchronized boolean ours() {
        return (now != null && now.isAlive()) || android.os.SystemClock.uptimeMillis() - quietSince < 1500;
    }

    /** Starts with the track of that number (any number: they go round), if nothing plays yet. */
    static synchronized void start(int first, Handler main, Shown shown) {
        if (playing()) return;
        Play before = now != null && now.isAlive() ? now : null;
        now = new Play(before, first, main, shown);
        now.start();
    }

    static synchronized void stop() {
        if (now != null && !now.stop) {
            now.stop = true;
            quietSince = android.os.SystemClock.uptimeMillis();
        }
    }

    /** On to the next track. */
    static synchronized void next() {
        if (playing()) now.skip = true;
    }

    /**
     * A test, without sound: how fast this device makes a track (from its busy middle), and whether
     * a muted player keeps up for a few seconds. Also how long the cheer takes to make.
     */
    static String test(int number, int seconds) {
        StringBuilder out = new StringBuilder();
        AudioTrack track = null;
        try {
            Synth.Song[] songs = Songs.all();
            Synth.Song song = songs[Math.floorMod(number, songs.length)];
            short[] buf = new short[CHUNK * 2];
            // Making only: 20 seconds of sound from one minute in.
            Synth.Player player = new Synth.Player(song);
            for (int i = 0; i < 60 * Synth.RATE / CHUNK; i++) player.render(buf, CHUNK);
            long t = System.nanoTime();
            int made = 0;
            for (int i = 0; i < 20 * Synth.RATE / CHUNK; i++) {
                player.render(buf, CHUNK);
                made += CHUNK;
            }
            double took = (System.nanoTime() - t) / 1e9;
            out.append("track ").append(Math.floorMod(number, songs.length) + 1).append(" \"").append(song.name).append("\": ")
                    .append(String.format(java.util.Locale.ROOT, "%.1f s of sound made in %.2f s = %.1f times as fast as it plays",
                            made / (double) Synth.RATE, took, made / (double) Synth.RATE / took));
            // Playing, muted: the same loop as the real player.
            track = track(Synth.RATE / 4 * 4, AudioTrack.MODE_STREAM);
            track.setVolume(0f);
            track.play();
            long began = System.nanoTime();
            int written = 0;
            float gain = 0;
            while (written < seconds * Synth.RATE) {
                player.render(buf, CHUNK);
                gain = Play.scale(buf, gain, 1);
                int w = track.write(buf, 0, buf.length);
                if (w < 0) {
                    out.append(" | write failed ").append(w);
                    break;
                }
                written += w / 2;
            }
            double wall = (System.nanoTime() - began) / 1e9;
            out.append(String.format(java.util.Locale.ROOT, " | muted player: %d frames written in %.2f s, %d played, %d times it ran dry",
                    written, wall, track.getPlaybackHeadPosition(), track.getUnderrunCount()));
            t = System.nanoTime();
            short[] c = Cheer.render();
            out.append(String.format(java.util.Locale.ROOT, " | cheer: %.2f s of sound made in %.2f s", c.length / 2.0 / Cheer.RATE,
                    (System.nanoTime() - t) / 1e9));
        } catch (Throwable e) {
            out.append(" | FAILED: ").append(e);
        } finally {
            if (track != null) {
                try {
                    track.stop();
                } catch (RuntimeException e) {
                    // never started
                }
                track.release();
            }
        }
        return out.toString();
    }

    // ------------------------------------------------------------------ the cheer

    private static short[] cheer;

    private static synchronized short[] cheerSound() {
        if (cheer == null) cheer = Cheer.render();
        return cheer;
    }

    /** Makes the cheer ahead of time, so it comes at once when it is wanted. */
    static void prepareCheer() {
        Thread t = new Thread(Music::cheerSound, "cheer-make");
        t.setDaemon(true);
        t.start();
    }

    static void cheer() {
        Thread t = new Thread(() -> {
            AudioTrack track = null;
            try {
                short[] pcm = cheerSound();
                track = track(pcm.length * 2, AudioTrack.MODE_STATIC);
                track.write(pcm, 0, pcm.length);
                track.play();
                Thread.sleep(pcm.length / 2 * 1000L / Cheer.RATE + 250);
            } catch (Throwable e) {
                // no cheer, then
            } finally {
                if (track != null) track.release();
            }
        }, "cheer");
        t.setDaemon(true);
        t.start();
    }
}
