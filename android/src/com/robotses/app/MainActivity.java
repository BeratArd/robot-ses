package com.robotses.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Pokapu: Bluetooth hoparlörlü robot kafası için hazır sesli konuşma düğmeleri. */
public final class MainActivity extends Activity implements PokapuPlayer.Listener {

    /* renkler */
    static final int BG = 0xFFFFF7EC, CARD = 0xFFFFFFFF, INK = 0xFF1E2A3A, SOFT = 0xFF6B7280, LINE = 0xFFEDE3D3,
            TEAL = 0xFF2EC4B6, TEAL_D = 0xFF169A8D, STAGE = 0xFFE3F6F3, RED = 0xFFE63946, YELLOW = 0xFFFFE08A,
            YES = 0xFFB9F3C9, NO = 0xFFFFD1D1;

    /* içerik */
    static final class Clip {
        String n, f, t, ask; Clip[] then;
    }

    static final class Section {
        String h; int c; boolean seq; Clip[] items;
    }

    final ArrayList<Section> sections = new ArrayList<Section>();
    Section dock;
    int contentVersion = 0;

    /* durum */
    PokapuPlayer player;
    SharedPreferences prefs;
    float dp;
    boolean btLead = true, keepScreen = true;
    String playingKey = null, waitingKey = null, askOpen = null;
    final HashMap<Section, Integer> nextIdx = new HashMap<Section, Integer>();
    final HashSet<String> asked = new HashSet<String>();
    final HashMap<String, ArrayList<Button>> buttons = new HashMap<String, ArrayList<Button>>();
    Updater.Release pending;
    Object deviceCallback;

    /* görünümler */
    PokapuFaceView face;
    TextView subtitle, btChip, updText, settingsInfo;
    Button stopBtn, updBtn;
    LinearLayout body, dockBox, updBanner;
    ScrollView scroll;

    /* ================= yaşam döngüsü ================= */

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("pokapu", MODE_PRIVATE);
        btLead = prefs.getBoolean("btLead", true);
        keepScreen = prefs.getBoolean("keepScreen", true);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        styleWindow();
        cleanupOldFiles();
        loadContent();
        player = new PokapuPlayer(this);
        buildUi();
        renderAll();
        applyKeepScreen();
        watchAudioDevices();
        checkUpdates(false);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshBt();
    }

    @Override protected void onDestroy() {
        if (player != null) player.release();
        if (Build.VERSION.SDK_INT >= 23 && deviceCallback != null) {
            try { ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).unregisterAudioDeviceCallback((AudioDeviceCallback) deviceCallback); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    void styleWindow() {
        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(CARD);
        if (Build.VERSION.SDK_INT >= 23) w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }

    /** Eski sürümlerden kalan indirilmiş dosyaları siler (yer açmak için). */
    void cleanupOldFiles() {
        if (prefs.getBoolean("cleaned3", false)) return;
        try {
            new File(getFilesDir(), "content.json").delete();
            deleteDir(new File(getFilesDir(), "sounds"));
            deleteDir(new File(getFilesDir(), "songs"));
            getSharedPreferences("robotses", MODE_PRIVATE).edit().clear().apply();
        } catch (Exception ignored) {}
        prefs.edit().putBoolean("cleaned3", true).apply();
    }

    static void deleteDir(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) { if (f.isDirectory()) deleteDir(f); else f.delete(); }
        d.delete();
    }

    /* ================= arayüz ================= */

    int px(float v) { return Math.round(v * dp); }

    void buildUi() {
        LinearLayout root = col();
        root.setBackgroundColor(BG);

        // üst çubuk
        LinearLayout top = row();
        top.setPadding(px(18), px(6), px(10), px(2));
        TextView title = text("Pokapu", 24, INK, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        btChip = text("", 13, INK, false);
        btChip.setPadding(px(12), px(7), px(12), px(7));
        btChip.setBackground(ripple(CARD, 18, 1, LINE));
        btChip.setSingleLine(true);
        btChip.setEllipsize(TextUtils.TruncateAt.END);
        btChip.setMaxWidth(px(170));
        btChip.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openBtSettings(); } });
        top.addView(btChip, new LinearLayout.LayoutParams(-2, -2));
        Button gear = button("⚙", CARD, INK);
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        gear.setPadding(0, 0, 0, 0);
        gear.setContentDescription("Ayarlar");
        gear.setBackground(ripple(CARD, 22, 1, LINE));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(44), px(44));
        gl.leftMargin = px(8);
        top.addView(gear, gl);
        gear.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showSettings(); } });
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        // güncelleme şeridi
        updBanner = row();
        updBanner.setBackground(round(YELLOW, 16, 0, 0));
        updBanner.setPadding(px(14), px(10), px(10), px(10));
        updText = text("", 14, INK, false);
        updBanner.addView(updText, new LinearLayout.LayoutParams(0, -2, 1));
        updBtn = button("Güncelle", INK, Color.WHITE);
        updBtn.setTypeface(Typeface.DEFAULT_BOLD);
        updBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startUpdate(); } });
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, px(42));
        ul.leftMargin = px(8);
        updBanner.addView(updBtn, ul);
        updBanner.setVisibility(View.GONE);
        LinearLayout.LayoutParams ubl = new LinearLayout.LayoutParams(-1, -2);
        ubl.setMargins(px(12), px(6), px(12), 0);
        root.addView(updBanner, ubl);

        // sahne: solda yüz, sağda altyazı ve dur düğmesi
        LinearLayout stage = row();
        stage.setBackground(round(STAGE, 24, 0, 0));
        stage.setPadding(px(6), px(8), px(12), px(8));
        face = new PokapuFaceView(this);
        stage.addView(face, new LinearLayout.LayoutParams(px(136), px(108)));
        LinearLayout side = col();
        subtitle = text("Bir düğmeye bas, Pokapu konuşsun!", 15, INK, false);
        subtitle.setMaxLines(3);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setGravity(Gravity.CENTER_VERTICAL);
        side.addView(subtitle, new LinearLayout.LayoutParams(-1, 0, 1));
        stopBtn = button("■  Dur", RED, Color.WHITE);
        stopBtn.setTypeface(Typeface.DEFAULT_BOLD);
        stopBtn.setBackground(ripple(RED, 20, 0, 0));
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-2, px(40));
        stl.gravity = Gravity.END;
        side.addView(stopBtn, stl);
        stopBtn.setVisibility(View.INVISIBLE);
        stopBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { stopAll(); } });
        face.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (playingKey != null) stopAll(); } });
        LinearLayout.LayoutParams sdl = new LinearLayout.LayoutParams(0, px(108), 1);
        sdl.leftMargin = px(4);
        stage.addView(side, sdl);
        LinearLayout.LayoutParams stg = new LinearLayout.LayoutParams(-1, -2);
        stg.setMargins(px(12), px(6), px(12), 0);
        root.addView(stage, stg);

        // bölümler
        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        body = col();
        body.setPadding(px(12), px(4), px(12), px(16));
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // tepkiler (hep altta)
        dockBox = col();
        dockBox.setBackgroundColor(CARD);
        dockBox.setElevation(px(8));
        dockBox.setPadding(px(10), px(6), px(10), px(8));
        root.addView(dockBox, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    void renderAll() { renderBody(); renderDock(); refreshBt(); }

    void renderBody() {
        buttons.clear();
        body.removeAllViews();
        if (sections.isEmpty()) {
            body.addView(text("Pokapu'nun sesleri yüklenemedi. İnternete bağlanıp uygulamayı yeniden açın.", 16, SOFT, false), lp(-1, -2, 16));
        }
        for (final Section s : sections) {
            LinearLayout card = col();
            card.setBackground(round(CARD, 22, 1, LINE));
            card.setPadding(px(14), px(12), px(14), px(14));
            body.addView(card, lp(-1, -2, 12));

            LinearLayout head = row();
            View dot = new View(this);
            dot.setBackground(round(darker(s.c), 6, 0, 0));
            head.addView(dot, new LinearLayout.LayoutParams(px(12), px(12)));
            TextView h = text(s.h, 18, INK, true);
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1);
            hl.leftMargin = px(8);
            head.addView(h, hl);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            if (s.seq) {
                int done = 0;
                for (Clip c : s.items) if (asked.contains(c.f)) done++;
                TextView prog = text(done + " / " + s.items.length, 14, SOFT, false);
                head.addView(prog);
                Button reset = button("Baştan", CARD, TEAL_D);
                reset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                reset.setBackground(ripple(CARD, 16, 1, LINE));
                reset.setPadding(px(12), 0, px(12), 0);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, px(36));
                rl.leftMargin = px(8);
                head.addView(reset, rl);
                reset.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                    for (Clip c : s.items) asked.remove(c.f);
                    nextIdx.put(s, 0);
                    renderBody();
                } });

                final int ni = nextIndex(s);
                Button next;
                if (ni >= 0) {
                    next = button("▶  Sıradaki soru\n" + s.items[ni].n, TEAL, Color.WHITE);
                    next.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { tap(s, s.items[ni], v); } });
                } else {
                    next = button("✓  Hepsi soruldu · Baştan başla", TEAL, Color.WHITE);
                    next.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                        for (Clip c : s.items) asked.remove(c.f);
                        nextIdx.put(s, 0);
                        renderBody();
                    } });
                }
                next.setTypeface(Typeface.DEFAULT_BOLD);
                next.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                next.setGravity(Gravity.CENTER);
                next.setBackground(ripple(TEAL, 18, 0, 0));
                next.setPadding(px(12), px(10), px(12), px(10));
                next.setMinHeight(px(64));
                card.addView(next, lp(-1, -2, 10));
            }

            int cols = s.items.length == 1 ? 1 : s.items.length == 3 ? 3 : 2;
            LinearLayout grid = col();
            card.addView(grid, lp(-1, -2, 10));
            grid(grid, s, s.items, cols, s.c, s.items.length == 1 ? 18 : 16);

            for (final Clip c : s.items) {
                if (c.then == null || !c.f.equals(askOpen)) continue;
                LinearLayout fb = col();
                fb.setBackground(round(0xFFF4FBFA, 18, 2, TEAL));
                fb.setPadding(px(12), px(10), px(12), px(12));
                TextView q = text(c.ask != null && c.ask.length() > 0 ? c.ask : "Cevabı seç:", 15, INK, true);
                fb.addView(q);
                LinearLayout g2 = col();
                fb.addView(g2, lp(-1, -2, 8));
                grid(g2, s, c.then, Math.min(3, c.then.length), 0, 17);
                card.addView(fb, lp(-1, -2, 12));
            }
        }
        TextView tip = text("İpucu: Yusuf anlatırken alttaki tepki düğmelerine basın. Çalan düğmeye yeniden basınca susar.", 13, SOFT, false);
        tip.setGravity(Gravity.CENTER);
        body.addView(tip, lp(-1, -2, 16));
        highlight();
    }

    void renderDock() {
        dockBox.removeAllViews();
        if (dock == null) { dockBox.setVisibility(View.GONE); return; }
        dockBox.setVisibility(View.VISIBLE);
        TextView h = text(dock.h, 13, SOFT, true);
        h.setPadding(px(4), 0, 0, 0);
        dockBox.addView(h);
        LinearLayout g = col();
        dockBox.addView(g, lp(-1, -2, 6));
        grid(g, dock, dock.items, 4, dock.c, 13);
        ((LinearLayout.LayoutParams) g.getLayoutParams()).topMargin = px(4);
        highlight();
    }

    /** Düğmeleri sütunlara dizer. */
    void grid(LinearLayout box, final Section s, final Clip[] items, int cols, int color, int sp) {
        LinearLayout r = null;
        int gap = px(8);
        for (int i = 0; i < items.length; i++) {
            if (i % cols == 0) {
                r = row();
                r.setGravity(Gravity.FILL_VERTICAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rl.topMargin = gap;
                box.addView(r, rl);
            }
            final Clip c = items[i];
            int bg = color != 0 ? color : (c.f.endsWith("hayir") ? NO : YES);
            boolean done = s.seq && asked.contains(c.f);
            final Button b = button((done ? "✓ " : "") + c.n, bg, INK);
            b.setTag(new int[]{bg});
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setGravity(Gravity.CENTER);
            b.setPadding(px(6), px(6), px(6), px(6));
            b.setMinHeight(px(sp <= 13 ? 48 : 56));
            b.setMinimumHeight(px(sp <= 13 ? 48 : 56));
            b.setMinWidth(0); b.setMinimumWidth(0);
            if (done) b.setAlpha(0.6f);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { tap(s, c, v); } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % cols != 0) l.leftMargin = gap;
            r.addView(b, l);
            ArrayList<Button> list = buttons.get(c.f);
            if (list == null) { list = new ArrayList<Button>(); buttons.put(c.f, list); }
            list.add(b);
        }
        int rest = items.length % cols;
        if (rest != 0 && r != null) for (int j = rest; j < cols; j++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, 1, 1);
            l.leftMargin = gap;
            r.addView(new View(this), l);
        }
    }

    /** Çalan düğmeyi belirgin yapar. */
    void highlight() {
        for (java.util.Map.Entry<String, ArrayList<Button>> e : buttons.entrySet()) {
            boolean on = e.getKey().equals(playingKey) || e.getKey().equals(waitingKey);
            for (Button b : e.getValue()) {
                int bg = ((int[]) b.getTag())[0];
                b.setBackground(ripple(bg, 16, on ? 3 : 0, TEAL_D));
                b.setElevation(on ? px(4) : 0);
            }
        }
    }

    /* ================= düğmeler ve çalma ================= */

    int nextIndex(Section s) {
        Integer k = nextIdx.get(s);
        int start = k == null ? 0 : k;
        for (int i = 0; i < s.items.length; i++) {
            int j = (start + i) % s.items.length;
            if (!asked.contains(s.items[j].f)) return j;
        }
        return -1;
    }

    void tap(Section s, Clip c, View v) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (c.f.equals(playingKey) || c.f.equals(waitingKey)) { stopAll(); return; }
        boolean rerender = false;
        if (s.seq) {
            asked.add(c.f);
            for (int i = 0; i < s.items.length; i++) if (s.items[i] == c) nextIdx.put(s, (i + 1) % s.items.length);
            rerender = true;
        }
        if (c.then != null) { askOpen = c.f; rerender = true; }
        else if (s != dock && askOpen != null && !isAnswerOf(askOpen, c)) { askOpen = null; rerender = true; }
        play(c);
        if (rerender) renderBody();
    }

    boolean isAnswerOf(String parent, Clip c) {
        for (Section s : sections) for (Clip p : s.items) if (p.f.equals(parent) && p.then != null)
            for (Clip t : p.then) if (t == c) return true;
        return false;
    }

    void stopAll() {
        waitingKey = null;
        player.stop();
        highlight();
    }

    File clipFile(String f) {
        File df = new File(new File(getFilesDir(), "pokapu"), f + ".ogg");
        return df.exists() ? df : null;
    }

    boolean inAssets(String f) {
        try { getAssets().openFd("pokapu/" + f + ".ogg").close(); return true; } catch (Exception e) { return false; }
    }

    void play(final Clip c) {
        final String f = c.f;
        if (!f.matches(Updater.NAME_RE)) return;
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) toast("Telefonun medya sesi kapalı. Ses açma tuşuna basın.");
        subtitle.setTextColor(INK);
        subtitle.setText("“" + (c.t != null && c.t.length() > 0 ? c.t : c.n) + "”");
        final File df = clipFile(f);
        if (df == null && !inAssets(f)) {
            player.stop();
            waitingKey = f;
            highlight();
            subtitle.setText("Pokapu'nun sesi indiriliyor…");
            Updater.fetchClip(f, new Updater.Result<byte[]>() {
                public void ok(byte[] b) {
                    if (saveClip(f, b) && f.equals(waitingKey)) { waitingKey = null; play(c); }
                }
                public void fail(String m) {
                    if (!f.equals(waitingKey)) return;
                    waitingKey = null; highlight();
                    subtitle.setTextColor(RED);
                    subtitle.setText("Ses indirilemedi: " + m);
                }
            });
            return;
        }
        waitingKey = null;
        player.leadMs = btLead && bluetoothOut() ? 450 : 0;
        String cacheKey = df != null ? f + "@" + df.lastModified() : f + "@app";
        player.play(f, cacheKey, new PokapuPlayer.Source() {
            @Override public void open(MediaExtractor ex) throws Exception {
                if (df != null) ex.setDataSource(df.getAbsolutePath());
                else {
                    AssetFileDescriptor fd = getAssets().openFd("pokapu/" + f + ".ogg");
                    try { ex.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); }
                    finally { fd.close(); }
                }
            }
        });
    }

    boolean saveClip(String f, byte[] b) {
        try {
            File dir = new File(getFilesDir(), "pokapu");
            dir.mkdirs();
            File tmp = new File(dir, f + ".tmp");
            FileOutputStream os = new FileOutputStream(tmp);
            try { os.write(b); } finally { os.close(); }
            return tmp.renameTo(new File(dir, f + ".ogg"));
        } catch (Exception e) { return false; }
    }

    @Override public void onPlaying(String key) {
        playingKey = key;
        stopBtn.setVisibility(View.VISIBLE);
        face.setTalking(true);
        highlight();
    }

    @Override public void onLevel(float level) { face.setLevel(level); }

    @Override public void onEnd(String key, boolean completed) {
        if (key.equals(playingKey)) {
            playingKey = null;
            stopBtn.setVisibility(View.INVISIBLE);
            face.setTalking(false);
            highlight();
        }
    }

    @Override public void onError(String key, String message) {
        if (key.equals(playingKey)) playingKey = null;
        stopBtn.setVisibility(View.INVISIBLE);
        face.setTalking(false);
        subtitle.setTextColor(RED);
        subtitle.setText(message);
        highlight();
    }

    /* ================= içerik ================= */

    void loadContent() {
        String asset = null, saved = null;
        try { asset = new String(readStream(getAssets().open("pokapu.json")), "UTF-8"); } catch (Exception ignored) {}
        try {
            File f = new File(getFilesDir(), "pokapu.json");
            if (f.exists()) saved = new String(readStream(new FileInputStream(f)), "UTF-8");
        } catch (Exception ignored) {}
        int av = -1, sv = -1;
        try { if (asset != null) av = Updater.validate(asset); } catch (Exception ignored) {}
        try { if (saved != null) sv = Updater.validate(saved); } catch (Exception ignored) {}
        if (!(sv > av && parse(saved))) parse(asset);
    }

    static byte[] readStream(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        } finally { in.close(); }
    }

    boolean parse(String js) {
        if (js == null) return false;
        try {
            JSONObject o = new JSONObject(js);
            ArrayList<Section> list = new ArrayList<Section>();
            JSONArray secs = o.getJSONArray("sections");
            for (int i = 0; i < secs.length(); i++) list.add(section(secs.getJSONObject(i)));
            JSONObject d = o.optJSONObject("dock");
            sections.clear();
            sections.addAll(list);
            dock = d == null ? null : section(d);
            contentVersion = o.optInt("version", 0);
            nextIdx.clear();
            return true;
        } catch (Exception e) { return false; }
    }

    Section section(JSONObject o) throws Exception {
        Section s = new Section();
        s.h = o.optString("h", "");
        s.c = parseColor(o.optString("c", "#FFFFFF"));
        s.seq = o.optBoolean("seq", false);
        s.items = clips(o.getJSONArray("items"));
        return s;
    }

    Clip[] clips(JSONArray a) throws Exception {
        Clip[] r = new Clip[a.length()];
        for (int i = 0; i < r.length; i++) {
            JSONObject x = a.getJSONObject(i);
            Clip c = new Clip();
            c.n = x.getString("n");
            c.f = x.getString("f");
            c.t = x.optString("t", "");
            c.ask = x.optString("ask", "");
            JSONArray th = x.optJSONArray("then");
            if (th != null) c.then = clips(th);
            r[i] = c;
        }
        return r;
    }

    static int parseColor(String s) { try { return Color.parseColor(s); } catch (Exception e) { return 0xFFFFFFFF; } }

    static int darker(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(1f, hsv[1] + 0.25f);
        hsv[2] = hsv[2] * 0.8f;
        return Color.HSVToColor(hsv);
    }

    /** Telefonda olmayan sesleri sırayla indirir. */
    void prefetch() {
        final ArrayList<String> need = new ArrayList<String>();
        ArrayList<Section> all = new ArrayList<Section>(sections);
        if (dock != null) all.add(dock);
        for (Section s : all) for (Clip c : s.items) {
            need.add(c.f);
            if (c.then != null) for (Clip t : c.then) need.add(t.f);
        }
        prefetchNext(need, 0);
    }

    void prefetchNext(final List<String> need, final int i) {
        if (i >= need.size()) return;
        final String f = need.get(i);
        if (!f.matches(Updater.NAME_RE) || clipFile(f) != null || inAssets(f)) { prefetchNext(need, i + 1); return; }
        Updater.fetchClip(f, new Updater.Result<byte[]>() {
            public void ok(byte[] b) { saveClip(f, b); prefetchNext(need, i + 1); }
            public void fail(String m) { prefetchNext(need, i + 1); }
        });
    }

    /* ================= Bluetooth ================= */

    String bluetoothName() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return null;
            if (Build.VERSION.SDK_INT >= 23) {
                for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                    if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
                        CharSequence n = d.getProductName();
                        return n == null || n.length() == 0 ? "Bluetooth" : n.toString();
                    }
                return null;
            }
            return am.isBluetoothA2dpOn() ? "Bluetooth" : null;
        } catch (Exception e) { return null; }
    }

    boolean bluetoothOut() { return bluetoothName() != null; }

    void refreshBt() {
        if (btChip == null) return;
        String n = bluetoothName();
        if (n != null) {
            btChip.setText("🔵  " + n);
            btChip.setBackground(ripple(0xFFDDF4FF, 18, 1, 0xFF9BD3F5));
        } else {
            btChip.setText("📱  Telefon hoparlörü");
            btChip.setBackground(ripple(CARD, 18, 1, LINE));
        }
    }

    void watchAudioDevices() {
        if (Build.VERSION.SDK_INT < 23) return;
        try {
            AudioDeviceCallback cb = new AudioDeviceCallback() {
                @Override public void onAudioDevicesAdded(AudioDeviceInfo[] a) { refreshBt(); }
                @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] r) { refreshBt(); }
            };
            ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).registerAudioDeviceCallback(cb, null);
            deviceCallback = cb;
        } catch (Exception ignored) {}
    }

    void openBtSettings() {
        try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); }
        catch (Exception e) { toast("Bluetooth ayarları açılamadı."); }
    }

    /* ================= ayarlar ================= */

    void showSettings() {
        LinearLayout box = col();
        box.setPadding(px(20), px(8), px(20), px(4));

        final CheckBox lead = check("Bluetooth hoparlörde sesin başı kesilmesin", btLead);
        lead.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { btLead = c; prefs.edit().putBoolean("btLead", c).apply(); }
        });
        box.addView(lead, lp(-1, -2, 4));
        TextView leadInfo = text("Hoparlör uykudan uyanırken ilk heceyi yutuyorsa açık kalsın. Konuşmanın başına yarım saniye bekleme ekler.", 13, SOFT, false);
        leadInfo.setPadding(px(32), 0, 0, 0);
        box.addView(leadInfo);

        final CheckBox ks = check("Uygulama açıkken ekran kapanmasın", keepScreen);
        ks.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { keepScreen = c; prefs.edit().putBoolean("keepScreen", c).apply(); applyKeepScreen(); }
        });
        box.addView(ks, lp(-1, -2, 12));

        Button bt = button("Bluetooth ayarlarını aç", STAGE, INK);
        bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openBtSettings(); } });
        box.addView(bt, lp(-1, px(48), 14));

        Button upd = button("Güncellemeleri denetle", STAGE, INK);
        upd.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { checkUpdates(true); } });
        box.addView(upd, lp(-1, px(48), 8));

        settingsInfo = text("Sürüm " + myVersionName() + " · içerik " + contentVersion, 14, SOFT, false);
        box.addView(settingsInfo, lp(-1, -2, 10));
        TextView about = text("Pokapu'nun sesi: Fish Audio “Çocuk Sesi”. Yeni cümleler internetten kendiliğinden gelir.", 13, SOFT, false);
        box.addView(about, lp(-1, -2, 6));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Ayarlar")
            .setView(sv)
            .setPositiveButton("Tamam", null)
            .setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface d) { settingsInfo = null; } })
            .show();
    }

    void applyKeepScreen() {
        if (keepScreen) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /* ================= güncelleme ================= */

    int myVersionCode() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Exception e) { return 0; }
    }

    String myVersionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    void info(String m) { if (settingsInfo != null) settingsInfo.setText(m); }

    void checkUpdates(final boolean manual) {
        if (manual) info("Denetleniyor…");
        Updater.fetchContent(new Updater.Result<String>() {
            public void ok(String js) {
                try {
                    int v = Updater.validate(js);
                    if (v > contentVersion) {
                        FileOutputStream os = new FileOutputStream(new File(getFilesDir(), "pokapu.json"));
                        try { os.write(js.getBytes("UTF-8")); } finally { os.close(); }
                        if (playingKey == null && parse(js)) {
                            askOpen = null;
                            renderAll();
                            toast("Pokapu'ya yeni sözler geldi!");
                        }
                    }
                } catch (Exception ignored) {}
                prefetch();
                checkRelease(manual);
            }
            public void fail(String m) { if (manual) info("Denetlenemedi: " + m); }
        });
    }

    void checkRelease(final boolean manual) {
        Updater.fetchRelease(new Updater.Result<Updater.Release>() {
            public void ok(Updater.Release r) {
                if (r.code > myVersionCode()) {
                    pending = r;
                    updText.setText("Yeni sürüm hazır: " + r.name);
                    updBanner.setVisibility(View.VISIBLE);
                    info("Yeni sürüm " + r.name + " bulundu. Üstteki “Güncelle”ye basın.");
                } else {
                    pending = null;
                    updBanner.setVisibility(View.GONE);
                    info("Uygulama güncel. Sürüm " + myVersionName() + " · içerik " + contentVersion);
                }
            }
            public void fail(String m) { if (manual) info("Denetlenemedi: " + m); }
        });
    }

    boolean canInstall() {
        if (Build.VERSION.SDK_INT < 26) return true;
        try { return (Boolean) getPackageManager().getClass().getMethod("canRequestPackageInstalls").invoke(getPackageManager()); }
        catch (Exception e) { return true; }
    }

    void startUpdate() {
        final Updater.Release r = pending;
        if (r == null) return;
        if (!canInstall()) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Bir kez izin gerekiyor")
                .setMessage("Android, Pokapu'nun kendi güncellemesini kurabilmesi için izin istiyor. Açılan ekranda “Bu kaynaktan izin ver”i açın, sonra geri dönüp yine “Güncelle”ye basın.")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Ayarları aç", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try { startActivity(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:" + getPackageName()))); }
                        catch (Exception e) { toast("Ayar ekranı açılamadı."); }
                    }
                }).show();
            return;
        }
        updBtn.setEnabled(false);
        updBtn.setText("İndiriliyor…");
        Updater.downloadApk(r, ApkProvider.file(this), new Updater.Result<File>() {
            public void ok(File f) {
                updBtn.setEnabled(true);
                updBtn.setText("Güncelle");
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(ApkProvider.URI, "application/vnd.android.package-archive");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception e) { toast("Yükleyici açılamadı: " + e.getMessage()); }
            }
            public void fail(String m) {
                updBtn.setEnabled(true);
                updBtn.setText("Güncelle");
                toast("Güncelleme indirilemedi: " + m);
            }
        });
    }

    /* ================= küçük yardımcılar ================= */

    void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }

    LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    LinearLayout.LayoutParams lp(int w, int h, int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.topMargin = px(topDp);
        return l;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    CheckBox check(String s, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        c.setTextColor(INK);
        c.setChecked(on);
        c.setButtonTintList(ColorStateList.valueOf(TEAL_D));
        return c;
    }

    GradientDrawable round(int color, int radiusDp, int strokeDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radiusDp));
        if (strokeDp > 0) g.setStroke(px(strokeDp), strokeColor);
        return g;
    }

    RippleDrawable ripple(int color, int radiusDp, int strokeDp, int strokeColor) {
        return new RippleDrawable(ColorStateList.valueOf(0x33169A8D), round(color, radiusDp, strokeDp, strokeColor), null);
    }

    Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setBackground(ripple(bg, 16, 0, 0));
        b.setPadding(px(16), 0, px(16), 0);
        b.setStateListAnimator(null);
        return b;
    }
}
