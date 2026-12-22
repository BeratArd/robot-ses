package com.robotses.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.io.File;

/**
 * Kesintisiz dönen arka plan sesi: cevap beklenirken sahnenin ortam sesi ve uyku modu.
 * Sesin yüksekliği dosyanın içinde hazırdır; burada yalnızca yumuşak açılıp kapanır.
 */
final class BgLoop {

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaPlayer mp;
    private String name;
    private float vol = 0f, from = 0f, to = 0f;
    private long rampStart, rampMs;
    private Runnable onFaded;
    private float master = 1f;   // uygulamanın kendi ses ayarı

    BgLoop(Context c) { ctx = c.getApplicationContext(); }

    void setMaster(float g) { master = g; apply(); }

    private void apply() { if (mp != null) { try { mp.setVolume(vol * master, vol * master); } catch (Exception ignored) {} } }

    /** Çalan sesin adı (çalmıyorsa null). */
    String playing() { return mp != null ? name : null; }

    /**
     * Sesi başlatır (aynı ses zaten çalıyorsa yalnızca yüksekliği ayarlar).
     * @param file   indirilmiş dosya; null ise uygulama içindeki pokapu/AD.ogg
     * @param wake   ekran kapansa da çalsın (uyku modu)
     */
    boolean start(String key, File file, int fadeMs, boolean wake) {
        if (mp != null && key.equals(name)) { fade(1f, fadeMs, null); return true; }
        stopNow();
        MediaPlayer p = new MediaPlayer();
        try {
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            if (file != null) p.setDataSource(file.getAbsolutePath());
            else {
                AssetFileDescriptor fd = ctx.getAssets().openFd("pokapu/" + key + ".ogg");
                try { p.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); }
                finally { fd.close(); }
            }
            if (wake) p.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK);
            p.setLooping(true);
            p.prepare();
            p.setVolume(0f, 0f);
            p.start();
        } catch (Exception e) {
            p.release();
            return false;
        }
        mp = p;
        name = key;
        vol = 0f;
        fade(1f, fadeMs, null);
        return true;
    }

    /** Yüksekliği yavaşça değiştirir (0..1); bitince done çalışır. */
    void fade(float target, long ms, Runnable done) {
        if (mp == null) { if (done != null) done.run(); return; }
        from = vol;
        to = target;
        rampMs = Math.max(1, ms);
        rampStart = SystemClock.uptimeMillis();
        onFaded = done;
        h.removeCallbacks(tick);
        h.post(tick);
    }

    /** Yavaşça susar ve kapanır. */
    void stop(long ms) {
        if (mp == null) return;
        fade(0f, ms, new Runnable() { @Override public void run() { stopNow(); } });
    }

    void stopNow() {
        h.removeCallbacks(tick);
        onFaded = null;
        if (mp != null) {
            try { mp.stop(); } catch (Exception ignored) {}
            mp.release();
            mp = null;
        }
        name = null;
        vol = 0f;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (mp == null) return;
            float k = Math.min(1f, (SystemClock.uptimeMillis() - rampStart) / (float) rampMs);
            // eşit güçte geçiş: kulak doğrusal değil
            float s = (float) Math.sin(k * Math.PI / 2);
            vol = from + (to - from) * (to > from ? s : 1 - (float) Math.cos(k * Math.PI / 2));
            apply();
            if (k < 1f) h.postDelayed(this, rampMs > 20000 ? 500 : 30);
            else if (onFaded != null) { Runnable r = onFaded; onFaded = null; r.run(); }
        }
    };
}
