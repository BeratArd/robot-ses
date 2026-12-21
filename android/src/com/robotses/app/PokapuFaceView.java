package com.robotses.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/** Pokapu'nun yüzü: göz kırpar, konuşurken ağzı sese göre açılıp kapanır. */
public final class PokapuFaceView extends View {

    static final int HEAD = 0xFF2EC4B6, HEAD_D = 0xFF169A8D, EAR = 0xFFFF9F1C, SCREEN = 0xFF173049,
            GLOW = 0xFF8EF6FF, CHEEK = 0x66FF7AA2, BULB = 0xFFFFD23F, BULB_ON = 0xFFFFE680, STICK = 0xFF169A8D;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Random rnd = new Random();
    private final float d;
    private float level = 0, shown = 0;
    private boolean talking = false;
    private long blinkAt, blinkStart = -1;

    public PokapuFaceView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        blinkAt = SystemClock.uptimeMillis() + 2000;
        setContentDescription("Pokapu");
    }

    public void setLevel(float l) { level = l; invalidate(); }

    public void setTalking(boolean t) { talking = t; if (!t) level = 0; invalidate(); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); scheduleBlink(); }

    @Override protected void onDetachedFromWindow() { removeCallbacks(blinker); super.onDetachedFromWindow(); }

    private final Runnable blinker = new Runnable() {
        @Override public void run() { blinkStart = SystemClock.uptimeMillis(); invalidate(); scheduleBlink(); }
    };

    private void scheduleBlink() {
        removeCallbacks(blinker);
        postDelayed(blinker, 2500 + rnd.nextInt(3500));
    }

    @Override protected void onMeasure(int w, int h) {
        int W = MeasureSpec.getSize(w);
        int H = MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : (int) (120 * d);
        setMeasuredDimension(W, H);
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        long now = SystemClock.uptimeMillis();
        boolean anim = false;

        shown += (level - shown) * 0.45f;
        if (Math.abs(level - shown) > 0.01f) anim = true;

        float top = H * 0.18f, bottom = H - 2 * d;
        float hh = bottom - top;
        float hw = Math.min(W * 0.8f, hh * 1.25f);
        float cx = W / 2f, left = cx - hw / 2, right = cx + hw / 2;

        // anten
        p.setStyle(Paint.Style.FILL);
        p.setColor(STICK);
        float sw = Math.max(2 * d, hw * 0.025f);
        float by = top * 0.48f, br = top * 0.42f + (talking ? top * 0.12f * shown : 0);
        c.drawRoundRect(new RectF(cx - sw, by, cx + sw, top + sw * 2), sw, sw, p);
        if (talking) { p.setColor(0x55FFE680); c.drawCircle(cx, by, br * 1.6f, p); }
        p.setColor(talking ? BULB_ON : BULB);
        c.drawCircle(cx, by, br, p);

        // kulaklar
        p.setColor(EAR);
        float ew0 = hw * 0.08f, ey0 = top + hh * 0.31f, eh0 = hh * 0.38f;
        c.drawRoundRect(new RectF(left - ew0, ey0, left + ew0 * 0.6f, ey0 + eh0), ew0 * 0.6f, ew0 * 0.6f, p);
        c.drawRoundRect(new RectF(right - ew0 * 0.6f, ey0, right + ew0, ey0 + eh0), ew0 * 0.6f, ew0 * 0.6f, p);

        // kafa
        float rad = hw * 0.18f;
        r.set(left, top, right, bottom);
        p.setColor(HEAD);
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2 * d, hw * 0.014f));
        p.setColor(HEAD_D);
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);

        // yüz ekranı
        float in = hw * 0.065f;
        RectF sc = new RectF(left + in, top + in, right - in, bottom - in);
        p.setColor(SCREEN);
        c.drawRoundRect(sc, rad * 0.75f, rad * 0.75f, p);
        float sW = sc.width(), sH = sc.height();

        // gözler (kırpma)
        float blink = 1f;
        if (blinkStart > 0) {
            float t = (now - blinkStart) / 170f;
            if (t < 1f) { blink = Math.max(0.08f, Math.abs(1f - 2f * t)); anim = true; }
            else blinkStart = -1;
        }
        float eyY = sc.top + sH * 0.40f, eyX = sW * 0.24f;
        float ew = sW * 0.09f, ehh = sH * (talking ? 0.17f : 0.16f) * blink;
        p.setColor(GLOW);
        c.drawRoundRect(new RectF(cx - eyX - ew, eyY - ehh, cx - eyX + ew, eyY + ehh), ew, ew, p);
        c.drawRoundRect(new RectF(cx + eyX - ew, eyY - ehh, cx + eyX + ew, eyY + ehh), ew, ew, p);
        if (blink > 0.6f) {
            p.setColor(0xCCFFFFFF);
            c.drawCircle(cx - eyX + ew * 0.35f, eyY - ehh * 0.45f, ew * 0.3f, p);
            c.drawCircle(cx + eyX + ew * 0.35f, eyY - ehh * 0.45f, ew * 0.3f, p);
        }

        // yanaklar
        p.setColor(CHEEK);
        float chY = sc.top + sH * 0.66f, chX = sW * 0.37f, chR = sW * 0.055f;
        c.drawCircle(cx - chX, chY, chR, p);
        c.drawCircle(cx + chX, chY, chR, p);

        // ağız
        float my = sc.top + sH * 0.72f, mw = sW * 0.13f;
        p.setColor(GLOW);
        if (talking) {
            float mh = sH * 0.05f + Math.min(1f, shown * 1.2f) * sH * 0.24f;
            c.drawRoundRect(new RectF(cx - mw, my - mh / 2, cx + mw, my + mh / 2), mh / 2 + d, mh / 2 + d, p);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2 * d, sW * 0.03f));
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(new RectF(cx - mw, my - sH * 0.12f, cx + mw, my + sH * 0.08f), 20, 140, false, p);
            p.setStyle(Paint.Style.FILL);
        }

        if (anim) postInvalidateOnAnimation();
    }
}
