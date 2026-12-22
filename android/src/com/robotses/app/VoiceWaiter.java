package com.robotses.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

/**
 * "Pokapu dinlesin": Yusuf'un konuşmaya başlamasını ve susmasını bekler.
 * Yalnızca ses yüksekliğine bakar; kelime anlamaz, hiçbir şey kaydetmez ya da göndermez.
 * Mikrofon yalnızca bekleme sırasında açıktır.
 */
final class VoiceWaiter {

    interface Callback {
        /** Yusuf konuşmaya başladı. */
        void onVoice();
        /** Bekleme bitti. heard: Yusuf konuştu mu; failed: mikrofon açılamadı. */
        void onDone(boolean heard, boolean failed);
    }

    private static final int SR = 16000, FRAME = SR / 25; // 40 ms
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;

    /**
     * @param delayMs    hoparlördeki son sesin bitmesi için önce beklenecek süre
     * @param maxQuietMs Yusuf hiç konuşmazsa en çok bu kadar beklenir
     */
    void start(final long delayMs, final long maxQuietMs, final Callback cb) {
        new Thread(new Runnable() { @Override public void run() {
            AudioRecord rec = null;
            boolean heard = false, failed = false;
            try {
                Thread.sleep(delayMs);
                if (cancelled) return;
                int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 8));
                if (rec.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("mikrofon");
                rec.startRecording();
                short[] buf = new short[FRAME];

                // ortam gürültüsü: ilk 320 ms içindeki en sessiz an
                double floor = 0;
                boolean first = true;
                for (int i = 0; i < 8 && !cancelled; i++) {
                    double db = db(buf, rec.read(buf, 0, FRAME));
                    if (first || db < floor) { floor = db; first = false; }
                }
                floor = Math.max(floor, -75);
                double on = Math.max(floor + 12, -52), off = Math.max(floor + 6, -58);

                long t0 = System.currentTimeMillis(), started = 0;
                int loud = 0, quietMs = 0;
                while (!cancelled) {
                    double db = db(buf, rec.read(buf, 0, FRAME));
                    long now = System.currentTimeMillis();
                    if (started == 0) {
                        loud = db > on ? loud + 1 : 0;
                        if (loud >= 4) {                       // 160 ms konuşma
                            started = now;
                            heard = true;
                            main.post(new Runnable() { @Override public void run() { if (!cancelled) cb.onVoice(); } });
                        } else if (now - t0 > maxQuietMs) break;
                    } else {
                        quietMs = db < off ? quietMs + 40 : 0;
                        if (quietMs >= 700 || now - started > 15000) break;   // 0,7 sn sustu ya da çok uzun sürdü
                    }
                }
            } catch (Throwable t) {
                failed = true;
            } finally {
                if (rec != null) {
                    try { rec.stop(); } catch (Throwable ignored) {}
                    rec.release();
                }
            }
            final boolean h = heard, f = failed;
            main.post(new Runnable() { @Override public void run() { if (!cancelled) cb.onDone(h, f); } });
        } }, "pokapu-dinle").start();
    }

    void cancel() { cancelled = true; }

    private static double db(short[] b, int n) {
        if (n <= 0) return -90;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += (double) b[i] * b[i];
        double rms = Math.sqrt(sum / n) / 32768.0;
        return rms < 1e-5 ? -100 : 20 * Math.log10(rms);
    }
}
