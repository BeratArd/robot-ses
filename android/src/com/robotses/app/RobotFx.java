package com.robotses.app;

import java.util.Random;

/**
 * Robot ses efektleri. Saf Java: Android'e bağımlı değil.
 * Girdi ve çıktı -1..1 aralığında mono float örneklerdir.
 */
public final class RobotFx {

    public static final int NONE = 0, VOCODER = 1, CLASSIC = 2, DALEK = 3, METAL = 4, RETRO = 5, GIANT = 6;

    public static final String[] NAMES = {
        "Doğal", "Vocoder robot", "Klasik robot", "Dalek", "Metalik android", "Retro 8-bit", "Dev robot"
    };

    private RobotFx() {}

    /**
     * @param type     efekt tipi
     * @param amount   efekt gücü 0..1 (kuru/ıslak karışım)
     * @param tone     robot perdesi 0..1 (taşıyıcı/modülasyon frekansı)
     * @param echo     uzay yankısı
     */
    public static float[] process(float[] in, int sr, int type, float amount, float tone, boolean echo) {
        float[] wet;
        switch (type) {
            case VOCODER: wet = vocoder(in, sr, 70f + tone * 110f, 0.18f); break;
            case GIANT:   wet = comb(vocoder(in, sr, 38f + tone * 30f, 0.12f), sr, 0.011f, 0.35f); break;
            case CLASSIC: wet = comb(ring(in, sr, 35f + tone * 70f, 0.75f), sr, 0.006f, 0.5f); break;
            case DALEK:   wet = softClip(ring(in, sr, 22f + tone * 25f, 1f), 2.2f); break;
            case METAL:   wet = comb(comb(bitcrush(in, 1, 10), sr, 0.0042f, 0.55f), sr, 0.0105f, 0.4f); break;
            case RETRO:   wet = ring(bitcrush(in, Math.max(2, Math.round(sr / (5200f + tone * 5000f))), 5), sr, 90f + tone * 60f, 0.25f); break;
            default:      wet = in.clone();
        }
        normalize(wet, 0.95f);
        float[] out = new float[in.length];
        float dryPeak = peak(in);
        float dg = dryPeak > 0 ? 0.95f / dryPeak : 1f;
        float a = type == NONE ? 0f : clamp(amount, 0f, 1f);
        for (int i = 0; i < out.length; i++) out[i] = in[i] * dg * (1f - a) + wet[i] * a;
        if (echo) out = echo(out, sr, 0.17f, 0.38f, 0.35f);
        normalize(out, 0.95f);
        return out;
    }

    /* ---------- vocoder ---------- */

    /** Kanal vocoder: konuşmanın spektral zarfını sabit perdeli testere dişi taşıyıcıya uygular. */
    public static float[] vocoder(float[] x, int sr, float pitchHz, float noiseMix) {
        int n = x.length;
        int bands = 24;
        float fMin = 110f, fMax = Math.min(7600f, sr * 0.45f);
        float r = (float) Math.pow(fMax / fMin, 1.0 / (bands - 1));
        float q = (float) (Math.sqrt(r) / (r - 1)) * 1.15f;

        // taşıyıcı: testere dişi + biraz gürültü (ünsüzler için)
        float[] car = new float[n];
        Random rnd = new Random(7);
        double ph = 0, inc = pitchHz / sr;
        for (int i = 0; i < n; i++) {
            ph += inc; if (ph >= 1) ph -= 1;
            car[i] = (float) (2 * ph - 1) * (1f - noiseMix) + (rnd.nextFloat() * 2 - 1) * noiseMix;
        }

        float[] out = new float[n];
        float atk = (float) Math.exp(-1.0 / (sr * 0.003));
        float rel = (float) Math.exp(-1.0 / (sr * 0.018));
        for (int b = 0; b < bands; b++) {
            float f = fMin * (float) Math.pow(r, b);
            Biquad fm = Biquad.bandpass(sr, f, q), fm2 = Biquad.bandpass(sr, f, q);
            Biquad fc = Biquad.bandpass(sr, f, q), fc2 = Biquad.bandpass(sr, f, q);
            float env = 0;
            float tilt = (float) Math.pow(f / 1000f, 0.35); // yüksek bantları hafif öne çıkar: anlaşılırlık
            for (int i = 0; i < n; i++) {
                float m = Math.abs(fm2.run(fm.run(x[i])));
                env = m > env ? atk * env + (1 - atk) * m : rel * env + (1 - rel) * m;
                out[i] += fc2.run(fc.run(car[i])) * env * tilt;
            }
        }
        // ıslıklı sesleri (s, ş, z, ç) orijinalden ekle
        normalize(out, 0.9f);
        Biquad hp = Biquad.highpass(sr, Math.min(4800f, sr * 0.4f), 0.7f), hp2 = Biquad.highpass(sr, Math.min(4800f, sr * 0.4f), 0.7f);
        float pk = peak(x), g = pk > 0 ? 0.9f / pk : 1f;
        for (int i = 0; i < n; i++) out[i] += hp2.run(hp.run(x[i] * g)) * 0.55f;
        return out;
    }

    /* ---------- yardımcı efektler ---------- */

    public static float[] ring(float[] x, int sr, float hz, float mix) {
        float[] y = new float[x.length];
        double w = 2 * Math.PI * hz / sr;
        for (int i = 0; i < x.length; i++) {
            float m = (float) Math.sin(w * i);
            y[i] = x[i] * (1 - mix) + x[i] * m * mix * 1.5f;
        }
        return y;
    }

    public static float[] comb(float[] x, int sr, float sec, float fb) {
        int d = Math.max(1, Math.round(sr * sec));
        float[] y = new float[x.length];
        for (int i = 0; i < x.length; i++) y[i] = x[i] + (i >= d ? y[i - d] * fb : 0);
        return y;
    }

    public static float[] bitcrush(float[] x, int hold, int bits) {
        float[] y = new float[x.length];
        float steps = (float) Math.pow(2, bits - 1);
        float pk = peak(x), g = pk > 0 ? 1f / pk : 1f;
        float v = 0;
        for (int i = 0; i < x.length; i++) {
            if (i % hold == 0) v = Math.round(x[i] * g * steps) / steps;
            y[i] = v;
        }
        return y;
    }

    public static float[] softClip(float[] x, float drive) {
        float[] y = new float[x.length];
        float pk = peak(x), g = pk > 0 ? drive / pk : drive;
        for (int i = 0; i < x.length; i++) y[i] = (float) Math.tanh(x[i] * g);
        return y;
    }

    public static float[] echo(float[] x, int sr, float sec, float fb, float mix) {
        int d = Math.round(sr * sec);
        int tail = d * 4;
        float[] y = new float[x.length + tail];
        float[] e = new float[y.length];
        for (int i = 0; i < y.length; i++) {
            float s = i < x.length ? x[i] : 0;
            e[i] = s + (i >= d ? e[i - d] * fb : 0);
            y[i] = s + (i >= d ? e[i - d] * mix : 0);
        }
        return y;
    }

    /** İki tonlu "bip-bop". */
    public static float[] beep(int sr) {
        int n = Math.round(sr * 0.26f), on = Math.round(sr * 0.2f), half = on / 2;
        float[] y = new float[n];
        for (int i = 0; i < on; i++) {
            double f = i < half ? 880 : 587;
            float env = Math.min(1f, Math.min(i, on - i) / (sr * 0.008f));
            y[i] = (Math.sin(2 * Math.PI * f * i / sr) > 0 ? 0.28f : -0.28f) * env;
        }
        return y;
    }

    public static float[] concat(float[] a, float[] b) {
        float[] y = new float[a.length + b.length];
        System.arraycopy(a, 0, y, 0, a.length);
        System.arraycopy(b, 0, y, a.length, b.length);
        return y;
    }

    /** Ağız ışıkları için 0..1 ses zarfı (pencere başına). */
    public static float[] envelope(float[] x, int win) {
        int m = (x.length + win - 1) / win;
        float[] e = new float[m];
        float mx = 1e-6f;
        for (int k = 0; k < m; k++) {
            double s = 0; int c = 0;
            for (int i = k * win; i < Math.min(x.length, (k + 1) * win); i++) { s += x[i] * x[i]; c++; }
            e[k] = (float) Math.sqrt(s / Math.max(1, c));
            mx = Math.max(mx, e[k]);
        }
        for (int k = 0; k < m; k++) e[k] /= mx;
        return e;
    }

    public static float peak(float[] x) {
        float p = 0;
        for (float v : x) { float a = Math.abs(v); if (a > p) p = a; }
        return p;
    }

    public static void normalize(float[] x, float target) {
        float p = peak(x);
        if (p <= 0 || Float.isNaN(p)) return;
        float g = target / p;
        for (int i = 0; i < x.length; i++) x[i] *= g;
    }

    static float clamp(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }

    /* ---------- WAV ---------- */

    public static final class Pcm {
        public final float[] data; public final int sr;
        public Pcm(float[] d, int s) { data = d; sr = s; }
    }

    /** 16/8 bit PCM WAV dosyasını mono float'a çevirir. */
    public static Pcm readWav(byte[] b) {
        if (b.length < 44 || b[0] != 'R' || b[1] != 'I' || b[2] != 'F' || b[3] != 'F') throw new IllegalArgumentException("WAV değil");
        int sr = 22050, ch = 1, bits = 16, pos = -1, len = 0;
        int o = 12;
        while (o + 8 <= b.length) {
            String id = new String(b, o, 4, java.nio.charset.Charset.forName("US-ASCII"));
            int sz = le32(b, o + 4);
            if (id.equals("fmt ")) {
                ch = le16(b, o + 10); sr = le32(b, o + 12); bits = le16(b, o + 22);
            } else if (id.equals("data")) {
                pos = o + 8;
                len = (sz <= 0 || pos + sz > b.length) ? b.length - pos : sz;
                break;
            }
            if (sz < 0) break;
            o += 8 + sz + (sz & 1);
        }
        if (pos < 0) { pos = 44; len = b.length - 44; }
        int bps = bits / 8 * ch;
        int n = len / Math.max(1, bps);
        float[] x = new float[n];
        for (int i = 0; i < n; i++) {
            int p = pos + i * bps;
            float s;
            if (bits == 8) s = ((b[p] & 0xff) - 128) / 128f;
            else s = (short) ((b[p] & 0xff) | (b[p + 1] << 8)) / 32768f;
            x[i] = s;
        }
        return new Pcm(x, sr);
    }

    public static short[] toShorts(float[] x) {
        short[] s = new short[x.length];
        for (int i = 0; i < x.length; i++) {
            float v = clamp(x[i], -1f, 1f);
            s[i] = (short) Math.round(v * 32767f);
        }
        return s;
    }

    public static byte[] toWav(float[] x, int sr) {
        short[] s = toShorts(x);
        byte[] b = new byte[44 + s.length * 2];
        put(b, 0, "RIFF"); w32(b, 4, 36 + s.length * 2); put(b, 8, "WAVE"); put(b, 12, "fmt ");
        w32(b, 16, 16); w16(b, 20, 1); w16(b, 22, 1); w32(b, 24, sr); w32(b, 28, sr * 2); w16(b, 32, 2); w16(b, 34, 16);
        put(b, 36, "data"); w32(b, 40, s.length * 2);
        for (int i = 0; i < s.length; i++) { b[44 + i * 2] = (byte) s[i]; b[45 + i * 2] = (byte) (s[i] >> 8); }
        return b;
    }

    static int le16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    static int le32(byte[] b, int o) { return le16(b, o) | (le16(b, o + 2) << 16); }
    static void w16(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); }
    static void w32(byte[] b, int o, int v) { w16(b, o, v); w16(b, o + 2, v >> 16); }
    static void put(byte[] b, int o, String s) { for (int i = 0; i < 4; i++) b[o + i] = (byte) s.charAt(i); }

    /* ---------- biquad ---------- */

    static final class Biquad {
        float b0, b1, b2, a1, a2, z1, z2;

        static Biquad bandpass(int sr, float f, float q) {
            double w = 2 * Math.PI * f / sr, al = Math.sin(w) / (2 * q), a0 = 1 + al;
            Biquad k = new Biquad();
            k.b0 = (float) (al / a0); k.b1 = 0; k.b2 = (float) (-al / a0);
            k.a1 = (float) (-2 * Math.cos(w) / a0); k.a2 = (float) ((1 - al) / a0);
            return k;
        }

        static Biquad highpass(int sr, float f, float q) {
            double w = 2 * Math.PI * f / sr, al = Math.sin(w) / (2 * q), c = Math.cos(w), a0 = 1 + al;
            Biquad k = new Biquad();
            k.b0 = (float) ((1 + c) / 2 / a0); k.b1 = (float) (-(1 + c) / a0); k.b2 = k.b0;
            k.a1 = (float) (-2 * c / a0); k.a2 = (float) ((1 - al) / a0);
            return k;
        }

        float run(float x) {
            float y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }
    }
}
