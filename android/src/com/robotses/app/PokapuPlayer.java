package com.robotses.app;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pokapu'nun ses dosyalarını (OGG) çözer ve çalar.
 * Ağız animasyonu için ses seviyesini bildirir; Bluetooth hoparlör uyanırken
 * sesin başı kesilmesin diye istenirse başa kısa bir sessizlik ekler.
 */
public final class PokapuPlayer {

    public interface Listener {
        void onPlaying(String key);
        void onLevel(float level);
        /** completed: sona kadar çaldı (durdurulmadı). */
        void onEnd(String key, boolean completed);
        void onError(String key, String message);
    }

    /** Ses kaynağını MediaExtractor'a bağlar (dosya ya da uygulama içi). */
    public interface Source { void open(MediaExtractor ex) throws Exception; }

    static final class Pcm {
        short[] s; int sr; float[] env; int win;
    }

    private final Listener ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final LinkedHashMap<String, Pcm> cache = new LinkedHashMap<String, Pcm>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Pcm> e) { return size() > 12; }
    };
    private volatile int seq = 0;
    private AudioTrack track;
    private Pcm current;

    /** Başa eklenecek sessizlik (ms). */
    public volatile int leadMs = 0;

    public PokapuPlayer(Listener l) { ui = l; }

    public void play(final String key, final String cacheKey, final Source src) {
        final int my = ++seq;
        stopTrack();
        exec.execute(new Runnable() { @Override public void run() {
            if (my != seq) return;
            Pcm p = cache.get(cacheKey);
            if (p == null) {
                try { p = decode(src); }
                catch (final Throwable t) {
                    main.post(new Runnable() { @Override public void run() { ui.onError(key, "Ses dosyası açılamadı."); } });
                    return;
                }
                cache.put(cacheKey, p);
            }
            if (my != seq) return;
            playPcm(key, p, my);
        } });
    }

    public void stop() {
        seq++;
        stopTrack();
    }

    public void release() {
        stop();
        exec.shutdownNow();
    }

    /* ---------------- çözme ---------------- */

    static Pcm decode(Source src) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            src.open(ex);
            int tr = -1; MediaFormat fmt = null; String mime = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { tr = i; fmt = f; mime = m; break; }
            }
            if (tr < 0) throw new Exception("ses izi yok");
            ex.selectTrack(tr);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();
            int sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = Math.max(1, fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
            boolean asFloat = false;
            short[] out = new short[sr * 4];
            int n = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inEos = false, outEos = false;
            long deadline = System.currentTimeMillis() + 30000;
            while (!outEos) {
                if (System.currentTimeMillis() > deadline) throw new Exception("çözme zaman aşımı");
                if (!inEos) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer b = codec.getInputBuffer(ii);
                        int sz = b == null ? -1 : ex.readSampleData(b, 0);
                        if (sz < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inEos = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, sz, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ob.order(ByteOrder.nativeOrder());
                        int frames;
                        if (asFloat) {
                            java.nio.FloatBuffer fb = ob.asFloatBuffer();
                            frames = fb.remaining() / ch;
                            if (n + frames > out.length) out = grow(out, n + frames);
                            for (int i = 0; i < frames; i++) {
                                float acc = 0;
                                for (int c = 0; c < ch; c++) acc += fb.get();
                                float v = acc / ch;
                                out[n++] = (short) Math.max(-32768, Math.min(32767, Math.round(v * 32767f)));
                            }
                        } else {
                            java.nio.ShortBuffer sb = ob.asShortBuffer();
                            frames = sb.remaining() / ch;
                            if (n + frames > out.length) out = grow(out, n + frames);
                            for (int i = 0; i < frames; i++) {
                                int acc = 0;
                                for (int c = 0; c < ch; c++) acc += sb.get();
                                out[n++] = (short) (acc / ch);
                            }
                        }
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outEos = true;
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    asFloat = of.containsKey("pcm-encoding") && of.getInteger("pcm-encoding") == 4;
                }
            }
            Pcm p = new Pcm();
            p.s = n == out.length ? out : java.util.Arrays.copyOf(out, n);
            p.sr = sr;
            p.win = Math.max(1, sr / 25);
            p.env = envelope(p.s, p.win);
            return p;
        } finally {
            if (codec != null) { try { codec.stop(); } catch (Exception ignored) {} codec.release(); }
            ex.release();
        }
    }

    private static short[] grow(short[] a, int need) {
        return java.util.Arrays.copyOf(a, Math.max(need, a.length * 2));
    }

    /** 40 ms'lik pencerelerde ses yüksekliği (0..1). */
    static float[] envelope(short[] s, int win) {
        int m = (s.length + win - 1) / win;
        float[] e = new float[m];
        float peak = 1e-4f;
        for (int k = 0; k < m; k++) {
            double acc = 0; int a = k * win, b = Math.min(s.length, a + win);
            for (int i = a; i < b; i++) { double v = s[i] / 32768.0; acc += v * v; }
            e[k] = (float) Math.sqrt(acc / Math.max(1, b - a));
            peak = Math.max(peak, e[k]);
        }
        for (int k = 0; k < m; k++) e[k] = Math.min(1f, e[k] / peak * 1.15f);
        return e;
    }

    /* ---------------- çalma ---------------- */

    private void playPcm(final String key, Pcm p, int my) {
        int sr = p.sr;
        int lead = (int) ((long) leadMs * sr / 1000);
        int total = lead + p.s.length;
        int min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack t;
        try {
            t = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, 16384), AudioTrack.MODE_STREAM);
        } catch (Exception e) { t = null; }
        if (t == null || t.getState() != AudioTrack.STATE_INITIALIZED) {
            if (t != null) t.release();
            main.post(new Runnable() { @Override public void run() { ui.onError(key, "Ses çıkışı açılamadı."); } });
            return;
        }
        synchronized (this) { track = t; current = p; leadFrames = lead; }
        t.play();
        main.post(new Runnable() { @Override public void run() { ui.onPlaying(key); main.removeCallbacks(meter); main.post(meter); } });
        short[] zero = new short[2048];
        int off = 0;
        while (off < lead && my == seq) {
            int w = t.write(zero, 0, Math.min(zero.length, lead - off));
            if (w <= 0) break;
            off += w;
        }
        off = 0;
        while (off < p.s.length && my == seq) {
            int w = t.write(p.s, off, Math.min(2048, p.s.length - off));
            if (w <= 0) break;
            off += w;
        }
        long deadline = System.currentTimeMillis() + (long) total * 1000L / sr + 1500;
        while (my == seq && System.currentTimeMillis() < deadline) {
            try { if (t.getPlaybackHeadPosition() >= total) break; } catch (Exception e) { break; }
            try { Thread.sleep(20); } catch (InterruptedException e) { break; }
        }
        synchronized (this) {
            try { t.stop(); } catch (Exception ignored) {}
            t.release();
            if (track == t) { track = null; current = null; }
        }
        final boolean completed = my == seq;
        main.post(new Runnable() { @Override public void run() { ui.onLevel(0); ui.onEnd(key, completed); } });
    }

    private int leadFrames = 0;

    private final Runnable meter = new Runnable() {
        @Override public void run() {
            float lv = 0;
            synchronized (PokapuPlayer.this) {
                if (track == null || current == null) { ui.onLevel(0); return; }
                try {
                    int pos = track.getPlaybackHeadPosition() - leadFrames;
                    int k = pos / current.win;
                    if (pos >= 0 && k < current.env.length) lv = current.env[k];
                } catch (Exception ignored) {}
            }
            ui.onLevel(lv);
            main.postDelayed(this, 40);
        }
    };

    private synchronized void stopTrack() {
        if (track != null) {
            try { track.pause(); track.flush(); } catch (Exception ignored) {}
        }
    }
}
