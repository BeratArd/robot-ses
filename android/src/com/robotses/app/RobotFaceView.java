package com.robotses.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/** Konuşurken ağız ışıkları sese göre yanan robot yüzü. */
public final class RobotFaceView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Random rnd = new Random();
    private final float d;
    private float level = 0, shown = 0;
    private boolean talking = false, busy = false;
    private int led = 0xFF7FD0FF, ledDark = 0xFF2A7DB0, ledLight = 0xFFE8F7FF;
    private long busyStart = 0;
    private final float[] jitter = new float[13];

    public RobotFaceView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    public void setLevel(float l) {
        level = l;
        for (int i = 0; i < jitter.length; i++) jitter[i] = 0.7f + rnd.nextFloat() * 0.3f;
        invalidate();
    }

    public void setTalking(boolean t) { talking = t; if (!t) level = 0; invalidate(); }

    /** Göz ve ağız ışıklarının rengi: ince seste pembe, robotta mavi. */
    public void setPink(boolean pink) {
        if (pink) { led = 0xFFFF9AD5; ledDark = 0xFFC2408A; ledLight = 0xFFFFF0F8; }
        else { led = 0xFF7FD0FF; ledDark = 0xFF2A7DB0; ledLight = 0xFFE8F7FF; }
        invalidate();
    }

    public void setBusy(boolean b) { busy = b; busyStart = System.currentTimeMillis(); invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        int W = MeasureSpec.getSize(w);
        setMeasuredDimension(W, (int) (196 * d));
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        float top = 18 * d;
        // anten
        p.setShader(null);
        p.setColor(0xFF2A2725);
        c.drawRect(W / 2 - 2 * d, 4 * d, W / 2 + 2 * d, top + 2 * d, p);
        p.setColor(talking ? 0xFFFFD23F : (busy ? led : 0xFFFF5A1F));
        c.drawCircle(W / 2, 8 * d, 7 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(0xFF2A2725);
        c.drawCircle(W / 2, 8 * d, 7 * d, p);
        p.setStyle(Paint.Style.FILL);

        // kafa
        r.set(0, top, W, H);
        p.setColor(0xFF2A2725);
        c.drawRoundRect(r, 24 * d, 24 * d, p);
        // kulaklar / vida
        p.setColor(0xFF4A4542);
        c.drawCircle(16 * d, top + 16 * d, 4 * d, p);
        c.drawCircle(W - 16 * d, top + 16 * d, 4 * d, p);

        // gözler
        float ey = top + (H - top) * 0.36f, ex = Math.min(W * 0.2f, 80 * d), er = 22 * d;
        float squint = talking ? 0.8f : 1f;
        if (busy) {
            long t = (System.currentTimeMillis() - busyStart) / 120;
            squint = (t % 6 == 0) ? 0.15f : 1f;
        }
        drawEye(c, W / 2 - ex, ey, er, squint);
        drawEye(c, W / 2 + ex, ey, er, squint);

        // ağız ızgarası
        float mw = Math.min(W * 0.62f, 260 * d), mh = 46 * d, my = top + (H - top) * 0.72f;
        r.set(W / 2 - mw / 2, my - mh / 2, W / 2 + mw / 2, my + mh / 2);
        p.setShader(null);
        p.setColor(0xFF000000);
        c.drawRoundRect(r, 12 * d, 12 * d, p);
        int n = jitter.length;
        float gap = 5 * d, bw = (mw - 24 * d - gap * (n - 1)) / n;
        shown += (level - shown) * 0.6f;
        for (int i = 0; i < n; i++) {
            float k = 1f - Math.abs(i - (n - 1) / 2f) / (n / 2f + 1);
            float bh = 6 * d + (mh - 14 * d) * Math.min(1f, shown * 1.25f) * k * jitter[i];
            float x = r.left + 12 * d + i * (bw + gap);
            p.setColor(talking || busy ? led : (led & 0x00FFFFFF) | 0x88000000);
            if (busy && !talking) {
                long t = (System.currentTimeMillis() / 90) % n;
                if (t == i) bh = 14 * d;
            }
            c.drawRoundRect(new RectF(x, my - bh / 2, x + bw, my + bh / 2), 3 * d, 3 * d, p);
        }
        if (busy) postInvalidateDelayed(60);
    }

    private void drawEye(Canvas c, float x, float y, float rad, float sy) {
        p.setShader(new RadialGradient(x - rad * 0.3f, y - rad * 0.3f * sy, rad * 1.2f,
                new int[]{ledLight, led, ledDark}, new float[]{0.12f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        r.set(x - rad, y - rad * sy, x + rad, y + rad * sy);
        c.drawOval(r, p);
        p.setShader(null);
    }
}
