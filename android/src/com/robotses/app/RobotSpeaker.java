package com.robotses.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Türkçe metni telefonun ses motoruyla üretir, robot efektinden geçirip çalar. */
public final class RobotSpeaker {

    public static final Locale TR = new Locale("tr", "TR");
    public static final String GOOGLE_TTS = "com.google.android.tts";

    public static final int ST_LOADING = 0, ST_READY = 1, ST_NO_DATA = 2, ST_NO_TURKISH = 3, ST_FAIL = 4;

    public interface Listener {
        void onState(int state, String message);
        void onPlaying(boolean playing);
        void onBusy(boolean busy);
        void onLevel(float level);
        void onSaved(byte[] wav, String text);
        void onError(String message);
        /** Bir cümle sonuna kadar çalındı (durdurulmadan). */
        void onDone();
    }

    /** Ses ayarları. */
    public static final class Settings {
        public String voice = "";
        public float rate = 0.95f, pitch = 0.85f, amount = 0.9f, tone = 0.4f;
        /** Çalma hızı çarpanı: 1'den büyükse ses incelir (minik yaratık sesi). */
        public float shift = 1f;
        public int fx = RobotFx.VOCODER;
        public boolean beep = true, echo = false;

        String rawKey(String text) { return text + "\u0001" + voice + "\u0001" + rate + "\u0001" + pitch; }
    }

    private static final int PLAY = 0, SAVE = 1, WARM = 2;

    private static final class Req {
        final String text, key; final int mode; final int seq; final Settings s;
        Req(String text, Settings s, int mode, int seq) { this.text = text; this.s = s; this.key = s.rawKey(text); this.mode = mode; this.seq = seq; }
    }

    private final Context ctx;
    private final Listener ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final ArrayDeque<Req> queue = new ArrayDeque<Req>();
    private final Map<String, Req> pending = new HashMap<String, Req>();
    private final LinkedHashMap<String, RobotFx.Pcm> cache = new LinkedHashMap<String, RobotFx.Pcm>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, RobotFx.Pcm> e) { return size() > 60; }
    };

    private TextToSpeech tts;
    private boolean triedDefault = false, synthBusy = false;
    private volatile int playSeq = 0;
    private int state = ST_LOADING, idCounter = 0;
    private List<Voice> trVoices = new ArrayList<Voice>();
    private String engineName = "";

    private AudioTrack track;
    private float[] env; private int envWin = 1; private int trackFrames = 0;

    public RobotSpeaker(Context c, Listener l) {
        ctx = c.getApplicationContext();
        ui = l;
        start(hasGoogle() ? GOOGLE_TTS : null);
    }

    public boolean hasGoogle() {
        try { ctx.getPackageManager().getPackageInfo(GOOGLE_TTS, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    private void start(final String engine) {
        setState(ST_LOADING, "Ses motoru açılıyor…");
        TextToSpeech.OnInitListener l = new TextToSpeech.OnInitListener() {
            @Override public void onInit(final int status) {
                main.post(new Runnable() { @Override public void run() { onInitDone(status, engine); } });
            }
        };
        tts = engine == null ? new TextToSpeech(ctx, l) : new TextToSpeech(ctx, l, engine);
    }

    private void onInitDone(int status, String engine) {
        if (status != TextToSpeech.SUCCESS) {
            if (engine != null && !triedDefault) { triedDefault = true; try { tts.shutdown(); } catch (Exception ignored) {} start(null); return; }
            setState(ST_FAIL, "Telefonun ses motoru açılamadı. Google Konuşma Hizmetleri'ni yükleyin veya güncelleyin.");
            return;
        }
        try { engineName = tts.getDefaultEngine(); } catch (Exception e) { engineName = ""; }
        if (engine != null) engineName = engine;
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(final String id) { main.post(new Runnable() { @Override public void run() { synthDone(id, true); } }); }
            @Override public void onError(final String id) { main.post(new Runnable() { @Override public void run() { synthDone(id, false); } }); }
        });
        int r = tts.setLanguage(TR);
        loadVoices();
        if (r == TextToSpeech.LANG_NOT_SUPPORTED && trVoices.isEmpty()) {
            setState(ST_NO_TURKISH, hasGoogle()
                ? "Ses motorunda Türkçe yok. Türkçe ses paketini indirin, sonra uygulamayı yeniden açın."
                : "Bu telefonun ses motoru Türkçe bilmiyor. Google Konuşma Hizmetleri'ni (Speech Services by Google) yükleyin.");
            return;
        }
        if (r == TextToSpeech.LANG_MISSING_DATA) {
            setState(ST_NO_DATA, "Türkçe ses paketi eksik görünüyor. Ses gelmezse aşağıdaki düğmeden indirin.");
            pump();
            return;
        }
        setState(ST_READY, "Hazır");
        pump();
    }

    private void loadVoices() {
        trVoices = new ArrayList<Voice>();
        try {
            Set<Voice> all = tts.getVoices();
            if (all != null) for (Voice v : all) {
                Locale l = v.getLocale();
                if (l != null && "tr".equalsIgnoreCase(l.getLanguage())) trVoices.add(v);
            }
        } catch (Exception ignored) {}
        Collections.sort(trVoices, new Comparator<Voice>() {
            @Override public int compare(Voice a, Voice b) {
                int s = score(b) - score(a);
                return s != 0 ? s : a.getName().compareTo(b.getName());
            }
        });
    }

    private static int score(Voice v) {
        int s = v.getQuality();
        if (!v.isNetworkConnectionRequired()) s += 1000;
        Set<String> f = v.getFeatures();
        if (f != null && f.contains("notInstalled")) s -= 2000;
        return s;
    }

    public List<Voice> voices() { return trVoices; }
    public String engine() { return engineName; }
    public int state() { return state; }

    private void setState(final int s, final String msg) {
        state = s;
        ui.onState(s, msg);
    }

    /* ---------- istekler ---------- */

    public void speak(String text, Settings s) { enqueue(text, s, PLAY, true); }
    public void save(String text, Settings s) { enqueue(text, s, SAVE, true); }
    public void warm(String text, Settings s) { if (!cache.containsKey(s.rawKey(text))) enqueue(text, s, WARM, false); }

    private Settings copy(Settings s) {
        Settings c = new Settings();
        c.voice = s.voice; c.rate = s.rate; c.pitch = s.pitch; c.amount = s.amount; c.tone = s.tone; c.fx = s.fx; c.beep = s.beep; c.echo = s.echo; c.shift = s.shift;
        return c;
    }

    private void enqueue(String text, Settings s, int mode, boolean front) {
        text = text.trim();
        if (text.length() == 0) return;
        int seq = mode == PLAY ? ++playSeq : playSeq;
        if (mode == PLAY) stopTrack();
        Req r = new Req(text, copy(s), mode, seq);
        RobotFx.Pcm pcm = cache.get(r.key);
        if (pcm != null) { if (mode != WARM) handle(r, pcm); return; }
        if (mode == PLAY) { // eski oynatma isteklerini at
            ArrayList<Req> keep = new ArrayList<Req>();
            for (Req q : queue) if (q.mode != PLAY) keep.add(q);
            queue.clear(); queue.addAll(keep);
        }
        if (front) queue.addFirst(r); else queue.addLast(r);
        if (mode != WARM) ui.onBusy(true);
        pump();
    }

    private void pump() {
        if ((state != ST_READY && state != ST_NO_DATA) || synthBusy || queue.isEmpty()) return;
        Req r = queue.pollFirst();
        if (cache.containsKey(r.key)) { if (r.mode != WARM) handle(r, cache.get(r.key)); pump(); return; }
        applyVoice(r.s);
        String id = "u" + (++idCounter);
        File f = new File(ctx.getCacheDir(), id + ".wav");
        pending.put(id, r);
        synthBusy = true;
        Bundle b = new Bundle();
        int res;
        try { res = tts.synthesizeToFile(r.text, b, f, id); } catch (Exception e) { res = TextToSpeech.ERROR; }
        if (res != TextToSpeech.SUCCESS) { synthDone(id, false); }
    }

    private void applyVoice(Settings s) {
        try {
            Voice chosen = null;
            if (s.voice.length() > 0) for (Voice v : trVoices) if (v.getName().equals(s.voice)) chosen = v;
            if (chosen == null && !trVoices.isEmpty()) {
                Voice d = null;
                try { d = tts.getDefaultVoice(); } catch (Exception ignored) {}
                chosen = (d != null && d.getLocale() != null && "tr".equalsIgnoreCase(d.getLocale().getLanguage())) ? d : trVoices.get(0);
            }
            if (chosen != null) tts.setVoice(chosen); else tts.setLanguage(TR);
        } catch (Exception e) { tts.setLanguage(TR); }
        tts.setSpeechRate(s.rate);
        tts.setPitch(s.pitch);
    }

    private void synthDone(String id, boolean ok) {
        Req r = pending.remove(id);
        synthBusy = false;
        File f = new File(ctx.getCacheDir(), id + ".wav");
        if (r != null) {
            if (ok && f.exists()) {
                try {
                    byte[] b = readAll(f);
                    RobotFx.Pcm pcm = RobotFx.readWav(b);
                    if (pcm.data.length > 0) {
                        cache.put(r.key, pcm);
                        if (r.mode != WARM) handle(r, pcm);
                    } else if (r.mode != WARM) fail("Ses motoru boş ses döndürdü. Başka bir ses seçmeyi deneyin.");
                } catch (Exception e) {
                    if (r.mode != WARM) fail("Ses okunamadı: " + e.getMessage());
                }
            } else if (r.mode != WARM) {
                fail("Ses üretilemedi. Türkçe ses paketinin yüklü olduğundan emin olun.");
            }
        }
        f.delete();
        pump();
    }

    private void fail(String m) { ui.onBusy(false); ui.onError(m); }

    private static byte[] readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[(int) f.length()];
            int o = 0, n;
            while (o < b.length && (n = in.read(b, o, b.length - o)) > 0) o += n;
            return b;
        } finally { in.close(); }
    }

    /* ---------- işleme ve çalma ---------- */

    private float[] render(Req r, RobotFx.Pcm pcm) {
        float[] y = RobotFx.process(pcm.data, pcm.sr, r.s.fx, r.s.amount, r.s.tone, r.s.echo);
        if (r.s.beep) y = RobotFx.concat(RobotFx.beep(pcm.sr), y);
        return y;
    }

    private void handle(final Req r, final RobotFx.Pcm pcm) {
        if (r.mode == PLAY && r.seq != playSeq) return;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (r.mode == PLAY && r.seq != playSeq) return;
                    final float[] y = render(r, pcm);
                    if (r.mode == SAVE) {
                        final byte[] wav = RobotFx.toWav(y, outSr(pcm.sr, r.s));
                        main.post(new Runnable() { @Override public void run() { ui.onBusy(false); ui.onSaved(wav, r.text); } });
                    } else {
                        main.post(new Runnable() { @Override public void run() { ui.onBusy(false); } });
                        play(y, outSr(pcm.sr, r.s), r.seq);
                    }
                } catch (final Throwable t) {
                    main.post(new Runnable() { @Override public void run() { fail("Efekt uygulanamadı: " + t); } });
                }
            }
        });
    }

    /** Bluetooth hoparlörler uykudan uyanırken sesin başını yutmasın diye başa eklenen sessizlik (ms). */
    public volatile int leadMs = 0;

    private static int outSr(int sr, Settings s) {
        float k = s.shift < 0.5f || s.shift > 2f ? 1f : s.shift;
        return Math.min(48000, Math.round(sr * k));
    }

    /** Hazır bir sesi (ör. hayvan sesi) çalar; bitince onDone çağrılır. */
    public void playPcm(final float[] y, final int sr) {
        final int seq = ++playSeq;
        stopTrack();
        ArrayList<Req> keep = new ArrayList<Req>();
        for (Req q : queue) if (q.mode != PLAY) keep.add(q);
        queue.clear(); queue.addAll(keep);
        ui.onBusy(false);
        exec.execute(new Runnable() { @Override public void run() { play(y, sr, seq); } });
    }

    private void play(float[] y, int sr, int seq) {
        if (seq != playSeq) return;
        int lead = (int) ((long) leadMs * sr / 1000);
        if (lead > 0) { float[] z = new float[lead + y.length]; System.arraycopy(y, 0, z, lead, y.length); y = z; }
        short[] s = RobotFx.toShorts(y);
        int min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, 16384), AudioTrack.MODE_STREAM);
        if (t.getState() != AudioTrack.STATE_INITIALIZED) { t.release(); main.post(new Runnable() { @Override public void run() { ui.onError("Ses çıkışı açılamadı."); } }); return; }
        synchronized (this) {
            track = t; env = RobotFx.envelope(y, Math.max(1, sr / 25)); envWin = Math.max(1, sr / 25); trackFrames = s.length;
        }
        t.play();
        main.post(new Runnable() { @Override public void run() { ui.onPlaying(true); main.removeCallbacks(meter); main.post(meter); } });
        int off = 0;
        while (off < s.length && seq == playSeq) {
            int n = Math.min(2048, s.length - off);
            int w = t.write(s, off, n);
            if (w <= 0) break;
            off += w;
        }
        long deadline = System.currentTimeMillis() + (long) (s.length * 1000L / sr) + 1500;
        while (seq == playSeq && System.currentTimeMillis() < deadline) {
            try { if (t.getPlaybackHeadPosition() >= s.length) break; } catch (Exception e) { break; }
            try { Thread.sleep(20); } catch (InterruptedException e) { break; }
        }
        synchronized (this) {
            try { t.stop(); } catch (Exception ignored) {}
            t.release();
            if (track == t) track = null;
        }
        final boolean completed = seq == playSeq;
        main.post(new Runnable() { @Override public void run() { if (track == null) { ui.onPlaying(false); ui.onLevel(0); } if (completed) ui.onDone(); } });
    }

    private final Runnable meter = new Runnable() {
        @Override public void run() {
            float lv = 0;
            synchronized (RobotSpeaker.this) {
                if (track == null) { ui.onLevel(0); return; }
                try {
                    int k = track.getPlaybackHeadPosition() / envWin;
                    if (env != null && k < env.length) lv = env[k];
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

    public void stop() {
        playSeq++;
        stopTrack();
        ArrayList<Req> keep = new ArrayList<Req>();
        for (Req q : queue) if (q.mode == WARM) keep.add(q);
        queue.clear(); queue.addAll(keep);
        ui.onBusy(false);
        ui.onPlaying(false);
        ui.onLevel(0);
    }

    public void clearCache() { cache.clear(); }

    public void shutdown() {
        stop();
        exec.shutdownNow();
        try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {}
    }
}
