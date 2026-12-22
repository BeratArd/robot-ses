package com.robotses.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
import android.widget.SeekBar;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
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
        String n, f, t, ask; Clip[] then; int c;
        String[] alt;      // aynı düğmenin başka söyleyişleri: her basışta biri rastgele çalar
        Step[] auto;
        boolean keepSub;   // efekt: altyazı değişmesin
    }

    /** Akışa eklenebilen etkinlik. */
    static final class Act {
        String id, n; Step[] steps; double est;
    }

    /** Kendiliğinden akan programın bir adımı: ses çal (f) ya da bekle. */
    static final class Step {
        String f; float sec; boolean answer;
        String bg;        // arka plan sesi: başlat (ad) ya da kapat ("")
        boolean sleep;    // uyku sesi: sec boyunca çalar, sonunda yavaşça kapanır
        /* seçim: f = soru cümlesi (olmayabilir), opts/of = düğmeler ve yolları, off = seçim kapalıyken ya da "Geç" */
        String[] opts; Step[][] of; Step[] off;
        String id, ask, own;     // own: Pokapu seçince söylediği cümle
        float limit;             // bu kadar sn seçilmezse kendiliğinden sürer
        Step qs, cs;             // düz programdaki karşılıkları: soru ve bekleme
        String by;               // önceki seçime göre değişen bölüm: of[o seçim]
        Step pauseStep() { Step w = new Step(); w.sec = sec; w.answer = true; w.bg = bg; return w; }
        int rnd;                 // of içinden rastgele bu kadarı, rastgele sırayla
        boolean plain() { return opts == null && by == null && rnd == 0; }
    }

    /** Uyku modunun seçenekleri (içerikten gelir). */
    static final class SleepCfg {
        String[] names, files; int[] mins; String intro, story;
    }

    static final class Section {
        String h, next, g; int c, cols; boolean seq; Clip[] items, head, foot; int tab = -1;   // g: oyun grubu; head/foot: Başlat / Bitti
    }

    static final class Tab {
        String h, e; int c;
    }

    final ArrayList<Tab> tabs = new ArrayList<Tab>();
    final ArrayList<Section> sections = new ArrayList<Section>();
    final ArrayList<Section> more = new ArrayList<Section>();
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
    /* çalan düğmeyi işaretlemek için: ana bölüm, alt şerit ve "Daha fazla" paneli ayrı tutulur */
    final HashMap<String, ArrayList<Button>> bodyBtns = new HashMap<String, ArrayList<Button>>(),
            dockBtns = new HashMap<String, ArrayList<Button>>(), sheetBtns = new HashMap<String, ArrayList<Button>>();
    int curTab = 0;

    /* kendiliğinden akan program */
    static final int REQ_MIC = 7;
    final Handler autoH = new Handler(Looper.getMainLooper());
    final HashMap<String, String> texts = new HashMap<String, String>();
    Clip autoItem;
    Step[] autoSteps;
    int autoIdx, autoGen;
    /* seçimli program: ham adımlar + yapılan seçimler → düz autoSteps */
    Step[] rawSteps;
    int[] rawAct, stepPick;      // stepPick: adım kaçıncı seçime ait (soru/bekleme), yoksa -1
    final ArrayList<Integer> picks = new ArrayList<Integer>();
    static final int OWN = 100, SKIP = -1;   // OWN + n: Pokapu seçti; SKIP: seçilmeden geçildi
    boolean chooseOn = true, progChoose = true;
    int asked2 = -1;             // sorusu ikinci kez sorulan seçim
    String ownClip, faceClip;
    /* duraklatma */
    boolean paused;
    double pausePos, pauseLen;
    Clip curClip;
    Button pauseBtn;
    /* seçim penceresi */
    FrameLayout popBox;
    int popAt = -1;              // hangi seçim için açık
    long popEnd;
    ProgressBar popBar;
    String autoClipKey;
    VoiceWaiter waiter;
    boolean listenOn = false;
    final HashMap<String, Double> durs = new HashMap<String, Double>();
    final ArrayList<Act> acts = new ArrayList<Act>();
    final ArrayList<String> flow = new ArrayList<String>();
    int flowTab = -1;
    final Clip flowItem = new Clip();
    Button flowBtn;
    double[] stepEst;
    int[] stepAct;
    String[] actNames;
    double totalEst;
    long stepStart, lastAudioEnd;
    final Handler tickH = new Handler(Looper.getMainLooper());
    final Runnable ticker = new Runnable() { @Override public void run() {
        updateProgress();
        if (!paused && (autoItem != null || playingKey != null)) tickH.postDelayed(this, 200);
    } };
    BgLoop bg;
    final HashMap<String, String> hashes = new HashMap<String, String>();
    final HashSet<String> staleOk = new HashSet<String>();
    SleepCfg sleepCfg;
    final Clip sleepItem = new Clip();
    Button sleepBtn;
    long clipLeadMs;
    /* oynatma çubuğu: sarma ve durdurma */
    LinearLayout ctrlRow;
    TextView progLabel, progTime;
    SeekBar seekBar;
    boolean dragging;
    double stepOff;        // sarılan adımın başından atlanan süre (sn)
    int playId = -1;       // çalan sesin sırası (PokapuPlayer.play)
    Runnable bgLead;       // bekleme sesini sesin sonuna doğru başlatan iş
    /* uygulamanın kendi ses ayarı */
    int volume = 100;
    Button volBtn;
    LinearLayout volRow;
    SeekBar volBar;
    Updater.Release pending;
    Object deviceCallback;

    /* görünümler */
    PokapuFaceView face;
    TextView subtitle, btChip, updText, settingsInfo;
    Button stopBtn, updBtn;
    LinearLayout body, dockBox, updBanner, tabBar;
    Dialog moreDialog;
    ScrollView scroll;

    /* ================= yaşam döngüsü ================= */

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("pokapu", MODE_PRIVATE);
        btLead = prefs.getBoolean("btLead", true);
        keepScreen = prefs.getBoolean("keepScreen", true);
        curTab = prefs.getInt("tab", 0);
        listenOn = prefs.getBoolean("listen", false) && micGranted();
        chooseOn = prefs.getBoolean("secim", true);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        styleWindow();
        cleanupOldFiles();
        loadContent();
        player = new PokapuPlayer(this);
        bg = new BgLoop(this);
        volume = Math.max(0, Math.min(100, prefs.getInt("ses", 100)));
        sleepItem.n = "🌙 Uyku modu";
        buildUi();
        setVolume(volume);
        renderAll();
        applyKeepScreen();
        watchAudioDevices();
        checkUpdates(false);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshBt();
    }

    @Override public void onBackPressed() {
        if (popAt >= 0) stopAll(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        cancelAuto();
        if (bg != null) bg.stopNow();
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
        top.setPadding(px(16), px(6), px(10), px(2));
        TextView title = text("Pokapu", 24, INK, true);
        title.setSingleLine(true);
        top.addView(title, new LinearLayout.LayoutParams(-2, -2));
        volBtn = button("", CARD, INK);
        volBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        volBtn.setTypeface(Typeface.DEFAULT_BOLD);
        volBtn.setSingleLine(true);
        volBtn.setPadding(px(10), 0, px(10), 0);
        volBtn.setMinWidth(0); volBtn.setMinimumWidth(0);
        volBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            volRow.setVisibility(volRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            showVolume();
        } });
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, px(44));
        vl.leftMargin = px(10);
        top.addView(volBtn, vl);
        btChip = text("", 13, INK, false);
        btChip.setPadding(px(12), px(7), px(12), px(7));
        btChip.setBackground(ripple(CARD, 18, 1, LINE));
        btChip.setSingleLine(true);
        btChip.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout chipBox = row();
        chipBox.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        chipBox.addView(btChip, new LinearLayout.LayoutParams(-2, -2));
        btChip.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openBtSettings(); } });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1);
        cl.leftMargin = px(8);
        top.addView(chipBox, cl);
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

        // Pokapu'nun ses ayarı (üstteki 🔊 düğmesiyle açılır)
        volRow = row();
        volRow.setBackground(round(CARD, 18, 1, LINE));
        volRow.setPadding(px(6), px(4), px(6), px(4));
        volRow.addView(stepBtn("−", "Sesi kıs", new View.OnClickListener() { @Override public void onClick(View v) { setVolume(volume - 5); } }), new LinearLayout.LayoutParams(px(44), px(44)));
        volBar = seek(100);
        volBar.setContentDescription("Pokapu'nun sesi");
        volBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) setVolume(v); }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) {}
        });
        volRow.addView(volBar, new LinearLayout.LayoutParams(0, px(44), 1));
        volRow.addView(stepBtn("+", "Sesi aç", new View.OnClickListener() { @Override public void onClick(View v) { setVolume(volume + 5); } }), new LinearLayout.LayoutParams(px(44), px(44)));
        volRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams vrl = new LinearLayout.LayoutParams(-1, -2);
        vrl.setMargins(px(12), px(6), px(12), 0);
        root.addView(volRow, vrl);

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

        // sahne: solda yüz, sağda altyazı; ses çalarken altta sarma çubuğu ve dur düğmesi.
        // Yüksekliği sabittir: çubuk çıkınca yüz küçülür, aşağıdaki düğmeler yerinden oynamaz.
        LinearLayout stage = col();
        stage.setBackground(round(STAGE, 24, 0, 0));
        stage.setPadding(px(6), px(6), px(10), px(6));
        LinearLayout upper = row();
        face = new PokapuFaceView(this);
        upper.addView(face, new LinearLayout.LayoutParams(px(136), -1));
        LinearLayout side = col();
        side.setGravity(Gravity.CENTER_VERTICAL);
        progLabel = text("", 12, TEAL_D, true);
        progLabel.setSingleLine(true);
        progLabel.setEllipsize(TextUtils.TruncateAt.END);
        progLabel.setVisibility(View.GONE);
        side.addView(progLabel);
        subtitle = text("Bir düğmeye bas ya da kafama dokun!", 14, INK, false);
        subtitle.setMaxLines(3);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        side.addView(subtitle);
        LinearLayout.LayoutParams sdl = new LinearLayout.LayoutParams(0, -2, 1);
        sdl.leftMargin = px(4);
        upper.addView(side, sdl);
        stage.addView(upper, new LinearLayout.LayoutParams(-1, 0, 1));

        ctrlRow = row();
        ctrlRow.addView(stepBtn("⏪", "Geri sar", new View.OnClickListener() { @Override public void onClick(View v) { skip(-1); } }), new LinearLayout.LayoutParams(px(42), px(42)));
        seekBar = seek(1000);
        seekBar.setContentDescription("Sar");
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (user) progTime.setText(mmss(lengthSec() * (1 - v / 1000.0)));
            }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) {
                dragging = false;
                seekToSec(lengthSec() * b.getProgress() / 1000.0);
            }
        });
        ctrlRow.addView(seekBar, new LinearLayout.LayoutParams(0, px(42), 1));
        progTime = text("", 13, TEAL_D, true);
        progTime.setSingleLine(true);
        progTime.setGravity(Gravity.CENTER);
        progTime.setMinWidth(px(34));
        ctrlRow.addView(progTime, new LinearLayout.LayoutParams(-2, -2));
        ctrlRow.addView(stepBtn("⏩", "İleri sar", new View.OnClickListener() { @Override public void onClick(View v) { skip(1); } }), new LinearLayout.LayoutParams(px(42), px(42)));
        pauseBtn = stepBtn("⏸", "Duraklat", new View.OnClickListener() { @Override public void onClick(View v) { if (paused) resume(); else pause(); } });
        LinearLayout.LayoutParams pbl = new LinearLayout.LayoutParams(px(46), px(42));
        pbl.leftMargin = px(4);
        ctrlRow.addView(pauseBtn, pbl);
        stopBtn = button("■", RED, Color.WHITE);
        stopBtn.setContentDescription("Dur");
        stopBtn.setTypeface(Typeface.DEFAULT_BOLD);
        stopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        stopBtn.setSingleLine(true);
        stopBtn.setPadding(0, 0, 0, 0);
        stopBtn.setMinWidth(0); stopBtn.setMinimumWidth(0);
        stopBtn.setBackground(ripple(RED, 20, 0, 0));
        stopBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { stopAll(); } });
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(px(42), px(42));
        stl.leftMargin = px(4);
        ctrlRow.addView(stopBtn, stl);
        ctrlRow.setVisibility(View.GONE);
        stage.addView(ctrlRow, new LinearLayout.LayoutParams(-1, -2));
        // kafasına dokununca kendini tanıtır; başka bir şey çalarken (ya da duraklatılmışken) dokunmak bir şeyi bozmaz
        face.setContentDescription("Pokapu. Dokununca kendini tanıtır.");
        face.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            if (faceClip == null) return;
            if (faceClip.equals(playingKey) && autoItem == null) { stopAll(); return; }
            if (playingKey != null || waitingKey != null || autoItem != null || paused) return;
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            Clip c = new Clip();
            c.n = "Pokapu"; c.f = faceClip; c.t = texts.get(faceClip);
            play(c);
        } });
        LinearLayout.LayoutParams stg = new LinearLayout.LayoutParams(-1, px(132));
        stg.setMargins(px(12), px(6), px(12), 0);
        root.addView(stage, stg);

        // sekmeler, bölümler ve tepkiler; seçim penceresi bunların üstünde açılır (sarma çubuğu açıkta kalır)
        LinearLayout page = root;
        FrameLayout lower = new FrameLayout(this);
        root = col();
        lower.addView(root, new FrameLayout.LayoutParams(-1, -1));
        popBox = new FrameLayout(this);
        popBox.setBackgroundColor(0xB31E2A3A);
        popBox.setClickable(true);
        popBox.setElevation(px(12));
        popBox.setVisibility(View.GONE);
        lower.addView(popBox, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams lwl = new LinearLayout.LayoutParams(-1, 0, 1);
        page.addView(lower, lwl);

        tabBar = row();
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(-1, -2);
        tbl.setMargins(px(12), px(8), px(12), 0);
        root.addView(tabBar, tbl);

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

        setContentView(page);
    }

    /** Pokapu'nun kendi sesi (0..100). Telefonun ses tuşlarından bağımsızdır, hatırlanır. */
    void setVolume(int v) {
        volume = Math.max(0, Math.min(100, v));
        prefs.edit().putInt("ses", volume).apply();
        float x = volume / 100f, g = x * x;   // kulağa eşit adımlarla azalsın
        player.setGain(g);
        bg.setMaster(g);
        showVolume();
    }

    void showVolume() {
        if (volBtn == null) return;
        volBtn.setText((volume == 0 ? "🔇" : volume < 35 ? "🔈" : volume < 70 ? "🔉" : "🔊") + " " + volume);
        volBtn.setContentDescription("Pokapu'nun sesi yüzde " + volume);
        boolean open = volRow.getVisibility() == View.VISIBLE;
        volBtn.setBackground(ripple(open ? STAGE : CARD, 22, open ? 2 : 1, open ? TEAL : LINE));
        if (volBar.getProgress() != volume) volBar.setProgress(volume);
    }

    SeekBar seek(int max) {
        SeekBar b = new SeekBar(this);
        b.setMax(max);
        b.setPadding(px(14), 0, px(14), 0);
        b.setProgressTintList(ColorStateList.valueOf(TEAL_D));
        b.setThumbTintList(ColorStateList.valueOf(TEAL_D));
        b.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF8FCFC7));
        return b;
    }

    Button stepBtn(String t, String desc, final View.OnClickListener l) {
        Button b = button(t, CARD, INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0);
        b.setBackground(ripple(CARD, 21, 1, LINE));
        b.setContentDescription(desc);
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            l.onClick(v);
        } });
        return b;
    }

    void renderAll() { renderTabs(); renderBody(); renderDock(); refreshBt(); }

    void renderTabs() {
        tabBar.removeAllViews();
        if (tabs.isEmpty()) { tabBar.setVisibility(View.GONE); return; }
        tabBar.setVisibility(View.VISIBLE);
        if (curTab < 0 || curTab >= tabs.size()) curTab = 0;
        for (int i = 0; i < tabs.size(); i++) {
            final int idx = i;
            Tab t = tabs.get(i);
            boolean on = i == curTab;
            Button b = button((t.e.length() > 0 ? t.e + "\n" : "") + t.h, CARD, on ? INK : SOFT);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            fitWords(b, 13, (screenW() - px(24) - px(4) * (tabs.size() - 1)) / (float) tabs.size() - px(2));
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, px(4), 0, px(4));
            b.setMaxLines(2);
            b.setMinWidth(0); b.setMinimumWidth(0);
            b.setMinHeight(px(54)); b.setMinimumHeight(px(54));
            b.setBackground(on ? ripple(t.c, 16, 2, darker(t.c)) : ripple(CARD, 16, 1, LINE));
            b.setElevation(on ? px(2) : 0);
            b.setContentDescription(t.h + (on ? ", seçili" : ""));
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                if (idx == curTab) return;
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                curTab = idx;
                prefs.edit().putInt("tab", idx).putString("sekme", tabs.get(idx).h).apply();
                renderTabs();
                renderBody();
                renderDock();
                scroll.scrollTo(0, 0);
            } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) l.leftMargin = px(4);
            tabBar.addView(b, l);
        }
    }

    /** Bölüm hangi sekmede? Sekmesi yazılmamışsa ilk sekmede görünür. */
    boolean onCurrentTab(Section s) {
        if (tabs.isEmpty()) return true;
        int t = s.tab >= 0 && s.tab < tabs.size() ? s.tab : 0;
        return t == curTab;
    }

    /** Bu sekmedeki oyun grupları (sırasıyla); grubu olmayan sekmede boş. */
    ArrayList<String> tabGroups() {
        ArrayList<String> r = new ArrayList<String>();
        boolean auto = curTab == flowTab;
        if (auto && !acts.isEmpty()) r.add(G_FLOW);
        for (Section s : sections) if (onCurrentTab(s) && s.g != null && !r.contains(s.g)) r.add(s.g);
        if (auto && sleepCfg != null) r.add(G_SLEEP);
        return r;
    }

    /* Otomatik sekmesinde uygulamanın kendi bölümleri */
    static final String G_FLOW = "🧩 Akışım", G_SLEEP = "🌙 Uyku";

    /** Seçilen bölüm sekmenin adıyla hatırlanır (sekme sırası değişse de karışmaz). */
    String groupKey() { return "grup_" + (curTab < tabs.size() ? tabs.get(curTab).h : ""); }

    String curGroup(ArrayList<String> gs) {
        if (gs.isEmpty()) return null;
        String g = prefs.getString(groupKey(), null);
        return g != null && gs.contains(g) ? g : gs.get(0);
    }

    /** Ekranda gösterilecek mi: bu sekmede ve (grup seçiciyse) seçili grupta. */
    boolean visible(Section s, String grp) {
        return onCurrentTab(s) && (grp == null || s.g == null || s.g.equals(grp));
    }

    void renderBody() {
        bodyBtns.clear();
        body.removeAllViews();
        answerBox = null;
        if (sections.isEmpty()) {
            body.addView(text("Pokapu'nun sesleri yüklenemedi. İnternete bağlanıp uygulamayı yeniden açın.", 16, SOFT, false), lp(-1, -2, 16));
        }
        final ArrayList<String> groups = tabGroups();
        final String grp = curGroup(groups);
        if (groups.size() > 1) body.addView(groupBar(groups, grp), lp(-1, -2, 4));
        boolean hasAuto = false;
        for (Section s : sections) if (visible(s, grp)) for (Clip c : s.items) if (c.auto != null) hasAuto = true;
        boolean flowHere = curTab == flowTab && !acts.isEmpty();
        dlLine = null;
        if (flowHere && prefetching && dlTotal > 0) {
            dlLine = text("", 13, TEAL_D, true);
            dlLine.setGravity(Gravity.CENTER);
            body.addView(dlLine, lp(-1, -2, 4));
            updateDl();
        }
        if (hasAuto || flowHere && G_FLOW.equals(grp)) body.addView(listenCard(), lp(-1, -2, 10));
        flowBtn = null;
        if (flowHere && G_FLOW.equals(grp)) body.addView(flowCard(), lp(-1, -2, 10));
        sleepBtn = null;
        if (curTab == flowTab && G_SLEEP.equals(grp)) body.addView(sleepCard(), lp(-1, -2, 10));
        for (final Section s : sections) {
            if (!visible(s, grp)) continue;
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
            boolean alone = grp != null && !s.seq;
            boolean same = !s.seq && s.items.length == 1 && s.items[0].n.endsWith(s.h);   // “Nasılsın?” bölümünde tek “Nasılsın?” düğmesi
            for (Section o : sections) if (o != s && visible(o, grp)) alone = false;
            if (!alone && !same) card.addView(head, new LinearLayout.LayoutParams(-1, -2));   // tek bölümde üstteki seçili düğme zaten başlıktır

            if (s.head != null) {
                LinearLayout hg = col();
                card.addView(hg, lp(-1, -2, 10));
                grid(hg, s, s.head, Math.min(2, s.head.length), darker(s.c), 16, bodyBtns, null);
            }

            if (s.seq) {
                int done = 0;
                for (Clip c : s.items) if (asked.contains(c.f)) done++;
                TextView prog = text(done + " / " + s.items.length, 14, SOFT, false);
                head.addView(prog);
                final int ni = nextIndex(s);
                Button next;
                if (ni >= 0) {
                    next = button("▶  " + s.next + "\n" + s.items[ni].n, TEAL, Color.WHITE);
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
                // sıralı bölümde cevap kutusu "Sıradaki" düğmesinin hemen altında
                addAnswerBox(card, s, true);
            }

            int cols = s.cols >= 1 && s.cols <= 4 ? s.cols : s.items.length == 1 ? 1 : s.items.length == 3 ? 3 : 2;
            LinearLayout grid = col();
            card.addView(grid, lp(-1, -2, card.getChildCount() == 0 ? 0 : 10));
            grid(grid, s, s.items, cols, s.c, s.items.length == 1 ? 18 : cols >= 3 ? 15 : 16, bodyBtns, null);

            if (!s.seq) addAnswerBox(card, s, false);

            if (s.foot != null) {
                LinearLayout fg = col();
                card.addView(fg, lp(-1, -2, 12));
                grid(fg, s, s.foot, Math.min(2, s.foot.length), darker(s.c), 16, bodyBtns, null);
            }
        }
        if (curTab == flowTab) { highlight(); return; }
        TextView tip = text("İpucu: Yusuf anlatırken alttaki tepkilere basın; daha fazlası “➕ Daha fazla”da. Çalan düğmeye yeniden basınca susar.", 13, SOFT, false);
        tip.setGravity(Gravity.CENTER);
        body.addView(tip, lp(-1, -2, 16));
        highlight();
    }

    View answerBox;

    /** Cevap düğmeleri ekranın altında kaldıysa görünecek kadar kaydırır. */
    void revealAnswers() {
        final View b = answerBox;
        if (b == null) return;
        scroll.post(new Runnable() { @Override public void run() {
            if (b != answerBox || b.getHeight() == 0) return;
            android.graphics.Rect r = new android.graphics.Rect(0, 0, b.getWidth(), b.getHeight());
            scroll.offsetDescendantRectToMyCoords(b, r);
            int bottom = r.bottom + px(16), h = scroll.getHeight();
            if (bottom > scroll.getScrollY() + h) scroll.smoothScrollTo(0, Math.min(r.top, bottom - h));
        } });
    }

    /** Açık sorunun cevap düğmeleri (ör. Günaydın → Evet / Hayır, hayvan → Bildi / İpucu …). */
    void addAnswerBox(LinearLayout card, Section s, boolean showName) {
        for (final Clip c : s.items) {
            if (c.then == null || !c.f.equals(askOpen)) continue;
            LinearLayout fb = col();
            fb.setBackground(round(0xFFF4FBFA, 18, 2, TEAL));
            fb.setPadding(px(12), px(10), px(12), px(12));
            String ask = c.ask != null && c.ask.length() > 0 ? c.ask : "Cevabı seç:";
            fb.addView(text(showName ? c.n + "  ·  " + ask : ask, 15, INK, true));
            LinearLayout g2 = col();
            fb.addView(g2, lp(-1, -2, 8));
            int cols = c.then.length == 4 ? 2 : Math.min(3, c.then.length);
            grid(g2, s, c.then, cols, 0, 17, bodyBtns, null);
            card.addView(fb, lp(-1, -2, 12));
            answerBox = fb;
        }
    }

    void renderDock() {
        dockBtns.clear();
        dockBox.removeAllViews();
        // Otomatik sekmesinde tepkiye basmak çalan programı durdururdu; yeri programlara kalsın
        if (dock == null || curTab == flowTab) { dockBox.setVisibility(View.GONE); return; }
        dockBox.setVisibility(View.VISIBLE);
        TextView h = text(dock.h, 13, SOFT, true);
        h.setPadding(px(4), 0, 0, 0);
        dockBox.addView(h);
        LinearLayout g = col();
        dockBox.addView(g, lp(-1, -2, 6));
        Button moreBtn = null;
        if (!more.isEmpty()) {
            moreBtn = button("➕ Daha fazla", STAGE, TEAL_D);
            moreBtn.setTag(new int[]{STAGE});
            moreBtn.setContentDescription("Daha fazla tepki");
            moreBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                showMore();
            } });
        }
        grid(g, dock, dock.items, 4, dock.c, 13, dockBtns, moreBtn);
        ((LinearLayout.LayoutParams) g.getLayoutParams()).topMargin = px(4);
        highlight();
    }

    /** Düğmeleri sütunlara dizer. */
    void grid(LinearLayout box, final Section s, final Clip[] items, int cols, int color, int sp,
              HashMap<String, ArrayList<Button>> map, Button extra) {
        LinearLayout r = null;
        int gap = px(8);
        int total = items.length + (extra != null ? 1 : 0);
        // bir düğmenin yazıya kalan genişliği: ekran − (kenarlar + kart ve cevap kutusu boşluğu)
        int side = map == dockBtns ? 20 : items != s.items && items != s.head && items != s.foot ? 80 : 54;
        float avail = (screenW() - px(side) - gap * (cols - 1)) / (float) cols - px(8);
        for (int i = 0; i < total; i++) {
            if (i % cols == 0) {
                r = row();
                r.setGravity(Gravity.FILL_VERTICAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rl.topMargin = gap;
                box.addView(r, rl);
            }
            if (i >= items.length) {
                styleGridButton(extra, sp, avail);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                if (i % cols != 0) l.leftMargin = gap;
                r.addView(extra, l);
                continue;
            }
            final Clip c = items[i];
            int bg = c.c != 0 ? c.c : color != 0 ? color : (c.f.endsWith("hayir") ? NO : YES);
            boolean done = s.seq && asked.contains(c.f);
            String label = c.auto != null && cols > 1 ? c.n.replace(" · ", "\n") : c.n;   // süre kendi satırında
            final Button b = button((done ? "✓ " : "") + label, bg, INK);
            b.setTag(new int[]{bg});
            styleGridButton(b, sp, avail);
            if (done) b.setAlpha(0.6f);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { tap(s, c, v); } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % cols != 0) l.leftMargin = gap;
            r.addView(b, l);
            ArrayList<Button> list = map.get(c.f);
            if (list == null) { list = new ArrayList<Button>(); map.put(c.f, list); }
            for (String a : alts(c.f)) map.put(a, list);   // hangisi çalarsa çalsın düğme parlasın
            list.add(b);
        }
        int rest = total % cols;
        if (rest != 0 && r != null) for (int j = rest; j < cols; j++) {
            // yüksekliği MATCH_PARENT olmalı: sabit yükseklik verilirse satır o kadar kalır, düğmeler görünmez
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            l.leftMargin = gap;
            r.addView(new View(this), l);
        }
    }

    /** Yazıyı, en uzun kelimesi verilen genişliğe sığacak kadar küçültür (kelimeler ortadan bölünmesin). */
    void fitWords(TextView b, int sp, float avail) {
        android.text.TextPaint p = new android.text.TextPaint();
        p.setTypeface(Typeface.DEFAULT_BOLD);
        float size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics());
        p.setTextSize(size);
        float w = 1;
        for (String x : b.getText().toString().split("\\s+")) w = Math.max(w, p.measureText(x));
        if (w > avail - 2) size = Math.max(px(9), size * (avail - 2) / w);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    }

    int screenW() { return getResources().getDisplayMetrics().widthPixels; }

    void styleGridButton(Button b, int sp, float avail) {
        b.setTypeface(Typeface.DEFAULT_BOLD);
        fitWords(b, sp, avail);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(4), px(6), px(4), px(6));
        b.setMinHeight(px(sp <= 13 ? 48 : 56));
        b.setMinimumHeight(px(sp <= 13 ? 48 : 56));
        b.setMinWidth(0); b.setMinimumWidth(0);
    }

    /** "Daha fazla" paneli: alttan açılır, bir tepkiye basınca ses çalar ve panel kapanır. */
    void showMore() {
        if (more.isEmpty() || moreDialog != null) return;
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = col();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        float r = px(24);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(bg);
        sheet.setPadding(px(14), px(8), px(14), px(16));

        View handle = new View(this);
        handle.setBackground(round(LINE, 3, 0, 0));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(px(44), px(5));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle, hl);

        LinearLayout head = row();
        head.addView(text("Daha fazla tepki", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        Button close = button("✕", STAGE, INK);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        close.setPadding(0, 0, 0, 0);
        close.setMinWidth(0); close.setMinimumWidth(0);
        close.setBackground(ripple(STAGE, 22, 0, 0));
        close.setContentDescription("Kapat");
        close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        head.addView(close, new LinearLayout.LayoutParams(px(44), px(44)));
        sheet.addView(head, lp(-1, -2, 6));

        ScrollView sv = new ScrollView(this);
        LinearLayout inner = col();
        sheetBtns.clear();
        for (final Section g : more) {
            TextView h = text(g.h, 14, SOFT, true);
            inner.addView(h, lp(-1, -2, 12));
            LinearLayout gr = col();
            inner.addView(gr, lp(-1, -2, 6));
            grid(gr, g, g.items, g.items.length % 3 == 0 ? 3 : 2, g.c, 15, sheetBtns, null);
        }
        sv.addView(inner, new FrameLayout.LayoutParams(-1, -2));
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        d.setContentView(sheet);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        d.setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface di) {
            sheetBtns.clear();
            moreDialog = null;
        } });
        moreDialog = d;
        highlight();
        d.show();
    }

    /** Çalan düğmeyi belirgin yapar. */
    void highlight() { highlight(bodyBtns); highlight(dockBtns); highlight(sheetBtns); }

    void highlight(HashMap<String, ArrayList<Button>> map) {
        for (java.util.Map.Entry<String, ArrayList<Button>> e : map.entrySet()) {
            boolean on = e.getKey().equals(playingKey) || e.getKey().equals(waitingKey)
                    || (autoItem != null && e.getKey().equals(autoItem.f));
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
        if (autoItem != null) {
            boolean same = autoItem == c;
            stopAll();
            if (same) return;
        }
        if (c.auto != null) { startAuto(c); return; }
        if (mine(c, playingKey) || mine(c, waitingKey)) { stopAll(); return; }
        paused = false;
        boolean rerender = false;
        if (s.seq && java.util.Arrays.asList(s.items).contains(c)) {
            asked.add(c.f);
            for (int i = 0; i < s.items.length; i++) if (s.items[i] == c) nextIdx.put(s, (i + 1) % s.items.length);
            rerender = true;
        }
        if (c.then != null) { askOpen = c.f; rerender = true; }
        else if (sections.contains(s) && askOpen != null && !isAnswerOf(askOpen, c)) { askOpen = null; rerender = true; }
        play(variant(c));
        if (rerender) renderBody();
        if (c.then != null) revealAnswers();
        if (moreDialog != null && more.contains(s)) moreDialog.dismiss();
    }

    boolean mine(Clip c, String key) {
        if (key == null) return false;
        if (c.f.equals(key)) return true;
        for (String a : alts(c.f)) if (a.equals(key)) return true;
        return false;
    }

    final java.util.Random rnd = new java.util.Random();
    final HashMap<String, String> lastAlt = new HashMap<String, String>();

    final HashMap<String, String[]> altMap = new HashMap<String, String[]>();   // ses adı -> başka söyleyişleri
    static final String[] NONE = new String[0];

    String[] alts(String f) { String[] a = altMap.get(f); return a != null ? a : NONE; }

    /** Başka söyleyişi olan ses için bir öncekinden farklı birini seçer. */
    String pick(String f) {
        String[] alt = alts(f);
        if (alt.length == 0) return f;
        ArrayList<String> all = new ArrayList<String>();
        all.add(f);
        for (String a : alt) if (a.matches(Updater.NAME_RE) && (clipFile(a) != null || inAssets(a))) all.add(a);   // inmemiş olan beklenmez
        String last = lastAlt.get(f);
        if (last != null && all.size() > 1) all.remove(last);
        String p = all.get(rnd.nextInt(all.size()));
        lastAlt.put(f, p);
        return p;
    }

    Clip variant(Clip c) {
        String p = pick(c.f);
        if (p.equals(c.f)) return c;
        Clip v = new Clip();
        v.n = c.n; v.f = p; v.keepSub = c.keepSub;
        String t = texts.get(p);
        v.t = t != null ? t : c.t;
        return v;
    }

    boolean isAnswerOf(String parent, Clip c) {
        for (Section s : sections) for (Clip p : s.items) if (p.f.equals(parent) && p.then != null)
            for (Clip t : p.then) if (t == c) return true;
        return false;
    }

    void stopAll() {
        cancelAuto();
        paused = false;
        waitingKey = null;
        player.stop();
        showControls();
        highlight();
    }

    /* ================= kendiliğinden akan program ================= */

    void startAuto(Clip c) {
        int[] sa = new int[c.auto.length];
        startProgram(c, c.auto, sa, new String[]{ c.n.replaceAll(" · \\d+ dk$", "") });
    }

    void startProgram(Clip item, Step[] steps, int[] sa, String[] names) {
        stopAll();
        // programlar da her seferinde biraz farklı olsun: söyleyişler ve rastgele bölümler baştan seçilir
        ArrayList<Step> raw = new ArrayList<Step>();
        ArrayList<Integer> ra = new ArrayList<Integer>();
        for (int i = 0; i < steps.length; i++) for (Step x : prep(new Step[]{steps[i]})) { raw.add(x); ra.add(sa[i]); }
        rawSteps = raw.toArray(new Step[0]);
        rawAct = ints(ra);
        picks.clear();
        progChoose = chooseOn;
        asked2 = -1;
        autoItem = item;
        actNames = names;
        build();
        autoIdx = 0;
        final int g = ++autoGen;
        showControls();
        updateFlowBtn();
        highlight();
        runStep(g);
        tickH.removeCallbacks(ticker);
        tickH.post(ticker);
    }

    static int[] ints(ArrayList<Integer> a) { int[] r = new int[a.size()]; for (int i = 0; i < r.length; i++) r[i] = a.get(i); return r; }

    /** Adımların bu çalışa özel kopyası: söyleyişler seçilir, rastgele bölümler karıştırılır. */
    Step[] prep(Step[] in) {
        ArrayList<Step> r = new ArrayList<Step>();
        if (in != null) for (Step st : in) {
            if (st.rnd > 0) {
                ArrayList<Step[]> all = new ArrayList<Step[]>(java.util.Arrays.asList(st.of));
                java.util.Collections.shuffle(all, rnd);
                for (int i = 0; i < Math.min(st.rnd, all.size()); i++) java.util.Collections.addAll(r, prep(all.get(i)));
                continue;
            }
            Step x = new Step();
            x.f = st.f != null ? pick(st.f) : null;
            x.sec = st.sec; x.answer = st.answer; x.bg = st.bg; x.sleep = st.sleep;
            x.opts = st.opts; x.id = st.id; x.ask = st.ask; x.limit = st.limit; x.by = st.by;
            if (st.of != null) { x.of = new Step[st.of.length][]; for (int i = 0; i < x.of.length; i++) x.of[i] = prep(st.of[i]); }
            if (st.off != null) x.off = prep(st.off);
            if (st.opts != null) {
                if (ownClip != null) x.own = pick(ownClip);
                if (x.f != null) { x.qs = new Step(); x.qs.f = x.f; }
                x.cs = new Step();
                x.cs.opts = x.opts; x.cs.ask = x.ask; x.cs.limit = x.limit; x.cs.off = x.off; x.cs.of = x.of; x.cs.bg = x.bg;
                x.cs.sec = CHOICE_SEC;
            }
            r.add(x);
        }
        return r.toArray(new Step[0]);
    }

    static final float CHOICE_SEC = 6;   // seçim için sayılan süre (yalnızca süre göstergesinde)

    /** Ham programı yapılan seçimlere göre düz adımlara çevirir. Seçilmemiş yer için ilk yol varsayılır. */
    void build() {
        ArrayList<Step> out = new ArrayList<Step>();
        ArrayList<Integer> oa = new ArrayList<Integer>(), op = new ArrayList<Integer>();
        HashMap<String, Integer> seen = new HashMap<String, Integer>();
        int[] n = {0};
        for (int i = 0; i < rawSteps.length; i++) flat(new Step[]{rawSteps[i]}, rawAct[i], out, oa, op, seen, n);
        autoSteps = out.toArray(new Step[0]);
        stepAct = ints(oa);
        stepPick = ints(op);
        stepEst = new double[autoSteps.length];
        totalEst = 0;
        for (int i = 0; i < autoSteps.length; i++) { stepEst[i] = est(autoSteps[i]); totalEst += stepEst[i]; }
    }

    void flat(Step[] in, int a, ArrayList<Step> out, ArrayList<Integer> oa, ArrayList<Integer> op, HashMap<String, Integer> seen, int[] n) {
        for (Step st : in) {
            if (st.plain()) { put(st, a, -1, out, oa, op); continue; }
            if (st.by != null) {
                Integer p = seen.get(a + ":" + st.by);
                flat(st.of[p != null && p >= 0 && p < st.of.length ? p : 0], a, out, oa, op, seen, n);
                continue;
            }
            int k = n[0];
            if (!progChoose && st.off != null) {          // seçim kapalı oyun: bekler, kendisi sürdürür
                if (st.qs != null) put(st.qs, a, -1, out, oa, op);
                if (st.sec > 0) { Step w = st.pauseStep(); put(w, a, -1, out, oa, op); }
                flat(st.off, a, out, oa, op, seen, n);
                continue;
            }
            n[0]++;
            if (!progChoose && k >= picks.size()) picks.add(OWN + freePick(st));   // seçim kapalı hikaye: Pokapu seçer
            if (progChoose) {
                if (st.qs != null) put(st.qs, a, k, out, oa, op);
                put(st.cs, a, k, out, oa, op);
            }
            int p = k < picks.size() ? picks.get(k) : st.off != null ? SKIP : 0;
            if (p == SKIP) { flat(st.off, a, out, oa, op, seen, n); continue; }
            if (p >= OWN) {
                p -= OWN;
                if (st.own != null) { Step o = new Step(); o.f = st.own; put(o, a, -1, out, oa, op); }
            }
            if (st.id != null) seen.put(a + ":" + st.id, p);
            flat(st.of[p], a, out, oa, op, seen, n);
        }
    }

    static void put(Step st, int a, int k, ArrayList<Step> out, ArrayList<Integer> oa, ArrayList<Integer> op) { out.add(st); oa.add(a); op.add(k); }

    /** Pokapu'nun kendi seçimi: geçen seferkinden farklı bir yol. */
    int freePick(Step st) {
        String key = "yol_" + (st.f != null ? st.f : st.id);
        int last = prefs.getInt(key, -1), p = rnd.nextInt(st.of.length);
        if (p == last && st.of.length > 1) p = (p + 1 + rnd.nextInt(st.of.length - 1)) % st.of.length;
        prefs.edit().putInt(key, p).apply();
        return p;
    }

    /** Ekrandan (ya da süre dolunca kendiliğinden) seçim yapılır, program o yoldan sürer. */
    void choose(int p) {
        if (popAt < 0 || autoItem == null) return;
        int k = popAt, at = -1;
        for (int i = 0; i < stepPick.length; i++) if (stepPick[i] == k) at = i;   // seçimin bekleme adımı
        if (at < 0) return;
        if (p == OWN) p = OWN + freePick(autoSteps[at]);
        hidePopup();
        while (picks.size() > k) picks.remove(picks.size() - 1);
        picks.add(p);
        build();
        goToStep(at + 1, 0);
        updateProgress();
    }

    double est(Step st) {
        if (st.f == null) return st.sec;
        Double d = durs.get(st.f);
        return (d != null ? d : 2.0) + 0.25;
    }

    /** Bir etkinliğin yaklaşık süresi: seçimlerde yolların ortalaması alınır. */
    double est(Step[] steps) {
        double t = 0;
        if (steps != null) for (Step st : steps) {
            if (st.plain()) { t += est(st); continue; }
            double sum = 0;
            for (Step[] x : st.of) sum += est(x);
            double avg = sum / Math.max(1, st.of.length);
            if (st.rnd > 0) { t += avg * Math.min(st.rnd, st.of.length); continue; }
            if (st.opts != null) {
                if (st.f != null) t += est(st);
                t += !chooseOn && st.off != null ? st.sec : CHOICE_SEC;
                if (!chooseOn && st.off != null) avg = est(st.off);
            }
            t += avg;
        }
        return t;
    }

    static boolean hasChoice(Step[] steps) {
        if (steps != null) for (Step st : steps) {
            if (st.opts != null) return true;
            if (st.of != null) for (Step[] x : st.of) if (hasChoice(x)) return true;
        }
        return false;
    }

    static String mmss(double sec) {
        int s = (int) Math.round(Math.max(0, sec));
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** Çubuk, bir ses ya da program çalarken görünür. */
    void showControls() {
        boolean on = playingKey != null || autoItem != null || paused;
        pauseBtn.setText(paused ? "▶" : "⏸");
        pauseBtn.setContentDescription(paused ? "Sürdür" : "Duraklat");
        pauseBtn.setBackground(ripple(paused ? YELLOW : CARD, 21, 1, LINE));
        ctrlRow.setVisibility(on ? View.VISIBLE : View.GONE);
        subtitle.setMaxLines(on && getResources().getConfiguration().fontScale > 1.1f ? 2 : 3);
        if (autoItem == null) progLabel.setVisibility(View.GONE);
        if (on) { tickH.removeCallbacks(ticker); tickH.post(ticker); }
    }

    /** Çalanın toplam süresi (sn): program ya da tek cümle. */
    double lengthSec() {
        if (autoItem != null) return totalEst;
        if (paused) return pauseLen;
        return Math.max(0, player.durationMs() / 1000.0);
    }

    /** Şu an neresindeyiz (sn). */
    double positionSec() {
        if (paused) return pausePos;
        if (autoItem == null || autoSteps == null)
            return playingKey != null && player.ended(playId) ? lengthSec() : Math.max(0, player.positionMs() / 1000.0);
        int cur = autoIdx - 1;
        double t = 0;
        for (int i = 0; i < cur; i++) t += stepEst[i];
        if (cur < 0) return 0;
        double in;
        if (autoSteps[cur].f == null) in = (SystemClock.uptimeMillis() - stepStart) / 1000.0;
        else if (autoClipKey == null || player.ended(playId)) in = stepEst[cur];          // cümle bitti, sıradaki adım geliyor
        else in = Math.max(0, player.positionMs() / 1000.0);
        return t + Math.min(stepEst[cur], in);
    }

    void updateProgress() {
        if (autoItem != null && autoSteps != null) {
            int cur = autoIdx - 1;
            int a = cur >= 0 && cur < stepAct.length ? stepAct[cur] : 0;
            String name = actNames[Math.min(a, actNames.length - 1)];
            progLabel.setText(actNames.length > 1 ? (a + 1) + "/" + actNames.length + " · " + name : name);
            progLabel.setVisibility(View.VISIBLE);
        }
        if (popAt >= 0 && popBar != null) popBar.setProgress((int) Math.max(0, Math.min(1000, popEnd > 0 ? 1000 * (popEnd - SystemClock.uptimeMillis()) / popLen : 1000)));
        if (dragging) return;
        double len = lengthSec(), pos = positionSec();
        progTime.setText(mmss(len - pos));
        seekBar.setProgress(len > 0 ? (int) Math.round(1000 * pos / len) : 0);
    }

    /** ⏪ / ⏩: uzun programda 10, kısa cümlede 3 saniye. */
    void skip(int dir) { seekToSec(positionSec() + dir * (lengthSec() >= 30 ? 10 : 3)); }

    void seekToSec(double t) {
        double len = lengthSec();
        if (len <= 0) return;
        t = Math.max(0, Math.min(len, t));
        if (paused) { pausePos = t; updateProgress(); return; }
        if (autoItem == null) {
            if (playingKey != null) player.seekTo(Math.round(t * 1000));
            updateProgress();
            return;
        }
        int k = 0;
        while (k < autoSteps.length - 1 && t >= stepEst[k]) { t -= stepEst[k]; k++; }
        // henüz yapılmamış seçimin ötesine sarılamaz: soruya gidilir
        for (int i = 0; i < k; i++) if (stepPick[i] >= picks.size() && stepPick[i] >= 0) {
            if (popAt == stepPick[i]) return;   // zaten soruyor
            k = i; t = 0;
            break;
        }
        if (k == autoIdx - 1 && autoSteps[k].f != null && autoClipKey != null && player.positionMs() >= 0) {
            player.seekTo(Math.round(t * 1000));   // aynı cümlenin içinde
            if (bg.playing() != null) bg.stop(200);
            scheduleBg();
        } else goToStep(k, t);
        updateProgress();
    }

    /** Programı verilen adımın içinden sürdürür. */
    void goToStep(int k, double off) {
        final int g = ++autoGen;
        autoH.removeCallbacksAndMessages(null);
        if (waiter != null) { waiter.cancel(); waiter = null; }
        if (k >= autoSteps.length || stepPick[k] < 0 || stepPick[k] != popAt) hidePopup();
        autoClipKey = null;
        waitingKey = null;
        player.stop();
        if (k >= autoSteps.length) { autoIdx = k; runStep(g); return; }
        endSleepScreen();
        String want = null;   // beklemeye sarıldıysa sahnenin ortam sesi de gelsin
        if (autoSteps[k].f == null && !autoSteps[k].sleep)
            for (int i = k - 1; i >= 0 && autoSteps[i].f == null; i--) if (autoSteps[i].bg != null) { want = autoSteps[i].bg; break; }
        if (want != null && want.length() > 0) startBg(want, false, 300);
        else if (bg.playing() != null && !autoSteps[k].sleep) bg.stop(200);
        autoIdx = k;
        stepOff = off;
        runStep(g);
    }

    void runStep(final int g) {
        if (g != autoGen || autoItem == null) return;
        if (autoIdx >= autoSteps.length) { cancelAuto(); showControls(); highlight(); return; }
        int ord = stepPick[autoIdx];
        if (ord >= 0 && picks.size() > ord) {   // geri sarıldı: bu seçim (ve sonrakiler) yeniden sorulur
            while (picks.size() > ord) picks.remove(picks.size() - 1);
            build();
        }
        Step st = autoSteps[autoIdx++];
        final double skipSec = stepOff;
        stepOff = 0;
        stepStart = SystemClock.uptimeMillis() - Math.round(skipSec * 1000);
        if (st.sleep) { runSleep(st, g, skipSec); return; }
        if (st.bg != null) {
            if (st.bg.length() == 0) bg.stop(600); else startBg(st.bg, false, 300);
        }
        if (st.f != null) {
            if (bg.playing() != null) bg.stop(900);   // Pokapu konuşuyor: bekleme sesi yavaşça çekilir
            Clip c = new Clip();
            c.f = st.f;
            c.n = autoItem.n;
            String t = texts.get(st.f);
            c.t = t != null ? t : "";
            c.keepSub = st.f.startsWith("sfx_");
            int cur = autoIdx - 1;
            if (c.keepSub && (cur == 0 || stepAct[cur] != stepAct[cur - 1])) {   // etkinlik efektle başlıyor
                subtitle.setTextColor(INK);
                subtitle.setText(actNames[stepAct[cur]]);
            }
            autoClipKey = st.f;
            play(c, Math.round(skipSec * 1000));
            if (ord >= 0) showPopup(ord, autoSteps[autoIdx], c.t);   // soru sorulurken de seçilebilsin
            return;
        }
        face.setTalking(false);
        if (st.opts != null) { waitChoice(st, ord, g); return; }
        long ms = Math.max(0, Math.round((st.sec - skipSec) * 1000));
        if (st.answer && listenOn && micGranted()) {
            subtitle.setTextColor(TEAL_D);
            subtitle.setText("👂 Pokapu dinliyor… Sıra Yusuf'ta!");
            final VoiceWaiter w = new VoiceWaiter();
            waiter = w;
            w.start(bluetoothOut() ? 450 : 250, Math.max(4000, ms + 2000), new VoiceWaiter.Callback() {
                @Override public void onVoice() {
                    if (g == autoGen) subtitle.setText("👂 Yusuf konuşuyor…");
                }
                @Override public void onDone(boolean heard, boolean failed) {
                    if (g != autoGen) return;
                    waiter = null;
                    if (failed) {   // mikrofon açılamadı: süreyle bekle
                        autoH.postDelayed(new Runnable() { @Override public void run() { runStep(g); } }, Math.round(autoSteps[autoIdx - 1].sec * 1000));
                    } else runStep(g);
                }
            });
        } else {
            if (st.answer) {
                subtitle.setTextColor(TEAL_D);
                subtitle.setText("⏳ Sıra Yusuf'ta…");
            }
            autoH.postDelayed(new Runnable() { @Override public void run() { runStep(g); } }, ms);
        }
    }

    /** Seçim beklenir. Seçilmezse soru bir kez yinelenir, sonra Pokapu seçer (oyunda: cevabı söyleyip sürer). */
    void waitChoice(final Step st, final int ord, final int g) {
        showPopup(ord, st, null);
        subtitle.setTextColor(TEAL_D);
        subtitle.setText("🙋 Sıra Yusuf'ta… Dediğini ekrandan seçin.");
        popLen = Math.round((st.limit > 0 ? st.limit : 25) * 1000);
        popEnd = SystemClock.uptimeMillis() + popLen;
        final int q = autoIdx - 2;
        final boolean again = st.off == null && q >= 0 && stepPick[q] == ord && asked2 != ord;
        autoH.postDelayed(new Runnable() { @Override public void run() {
            if (g != autoGen || popAt != ord) return;
            if (again) { asked2 = ord; popEnd = 0; goToStep(q, 0); }
            else choose(st.off != null ? SKIP : OWN);
        } }, popLen);
    }

    long popLen = 1;

    void showPopup(int ord, final Step st, String question) {
        if (popAt == ord) return;
        popAt = ord;
        popEnd = 0;
        popBox.removeAllViews();
        LinearLayout card = col();
        card.setBackground(round(CARD, 26, 0, 0));
        card.setPadding(px(16), px(14), px(16), px(12));
        TextView h = text(st.ask != null && st.ask.length() > 0 ? st.ask : "🙋 Yusuf hangisini seçti?", 20, INK, true);
        h.setGravity(Gravity.CENTER);
        card.addView(h, new LinearLayout.LayoutParams(-1, -2));
        int n = st.opts.length, cols = n >= 4 ? 2 : 1;
        LinearLayout r = null;
        int[] colors = {0xFFFFE9A8, 0xFFCFE8FF, 0xFFC9F0D8, 0xFFFFD9E8, 0xFFE3E0FF, 0xFFFFD6A8};
        for (int i = 0; i < n; i++) {
            final int p = i;
            if (i % cols == 0) { r = row(); r.setGravity(Gravity.FILL_VERTICAL); card.addView(r, lp(-1, -2, 10)); }
            int cc = st.opts[i].startsWith("✅") ? YES : st.opts[i].startsWith("❌") ? NO : colors[i % colors.length];
            Button b = button(st.opts[i], cc, INK);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            fitWords(b, cols == 1 ? 22 : 18, (screenW() - px(64) - px(10) * (cols - 1)) / (float) cols - px(16));
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(px(68)); b.setMinimumHeight(px(68));
            b.setBackground(ripple(cc, 20, 0, 0));
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                choose(p);
            } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % cols != 0) l.leftMargin = px(10);
            r.addView(b, l);
        }
        popBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        popBar.setMax(1000);
        popBar.setProgress(1000);
        popBar.setProgressTintList(ColorStateList.valueOf(TEAL));
        card.addView(popBar, lp(-1, px(8), 12));
        Button own = button(st.off != null ? "⏭ Seçmeden devam et" : "🎲 Pokapu seçsin", STAGE, TEAL_D);
        own.setTypeface(Typeface.DEFAULT_BOLD);
        own.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        own.setBackground(ripple(STAGE, 18, 0, 0));
        own.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            choose(st.off != null ? SKIP : OWN);
        } });
        card.addView(own, lp(-1, px(48), 8));
        ScrollView sv = new ScrollView(this);   // çok küçük ekranda da hepsine ulaşılsın
        sv.addView(card, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        l.setMargins(px(16), px(8), px(16), px(8));
        popBox.addView(sv, l);
        popBox.setVisibility(View.VISIBLE);
    }

    void hidePopup() {
        popAt = -1;
        popEnd = 0;
        popBar = null;
        if (popBox != null) { popBox.removeAllViews(); popBox.setVisibility(View.GONE); }
    }

    /* ================= duraklat / sürdür ================= */

    void pause() {
        if (paused || (playingKey == null && waitingKey == null && autoItem == null)) return;
        double pos = positionSec(), len = lengthSec();
        if (autoItem != null) {
            autoGen++;
            autoH.removeCallbacksAndMessages(null);
            if (waiter != null) { waiter.cancel(); waiter = null; }
            autoClipKey = null;
            hidePopup();
            if (bg.playing() != null) bg.stop(250);
            endSleepScreen();
        } else if (curClip == null) return;
        pausePos = pos;
        pauseLen = len;
        paused = true;
        waitingKey = null;
        player.stop();
        face.setTalking(false);
        showControls();
        updateProgress();
    }

    void resume() {
        if (!paused) return;
        paused = false;
        if (autoItem != null) {
            seekToSec(pausePos);
            tickH.removeCallbacks(ticker);
            tickH.post(ticker);
        } else if (curClip != null) play(curClip, Math.round(pausePos * 1000));
        showControls();
        updateProgress();
    }

    void cancelAuto() {
        autoGen++;
        paused = false;
        hidePopup();
        autoH.removeCallbacksAndMessages(null);
        if (waiter != null) { waiter.cancel(); waiter = null; }
        if (bg != null && bg.playing() != null) bg.stop(400);
        endSleepScreen();
        boolean was = autoItem != null;
        autoItem = null;
        autoSteps = null;
        autoClipKey = null;
        tickH.removeCallbacks(ticker);
        if (was && subtitle != null) subtitle.setTextColor(INK);
        if (was) { updateFlowBtn(); updateSleepBtn(); }
    }

    /* ================= arka plan sesi ve uyku modu ================= */

    /** Bekleme sesini (ya da uyku sesini) başlatır; telefonda yoksa önce indirir. */
    void startBg(final String name, final boolean wake, final int fadeMs) {
        if (!name.matches(Updater.NAME_RE)) return;
        File df = clipFile(name);
        boolean asset = df == null && inAssets(name);
        if ((df != null || asset) && (staleOk.contains(name) || (df != null ? fresh(name, df) : assetFresh(name)))) {
            bg.start(name, df, fadeMs, wake);
            return;
        }
        final int g = autoGen;
        final File old = df;
        final boolean oldAsset = asset;
        Updater.fetchClip(name, new Updater.Result<byte[]>() {
            public void ok(byte[] b) {
                saveClip(name, b);
                if (g == autoGen && autoItem != null) bg.start(name, clipFile(name), fadeMs, wake);
            }
            public void fail(String m) {
                staleOk.add(name);
                if (g == autoGen && autoItem != null && (old != null || oldAsset)) bg.start(name, old, fadeMs, wake);
            }
        });
    }

    /** Uyku sesi: süre boyunca çalar, son 3 dakikada yavaşça kısılıp kapanır. */
    void runSleep(Step st, final int g, double skipSec) {
        face.setTalking(false);
        subtitle.setTextColor(TEAL_D);
        subtitle.setText("🌙 İyi uykular Yusuf…");
        startBg(st.bg, true, 4000);
        long full = Math.round(st.sec * 1000), total = Math.max(1000, full - Math.round(skipSec * 1000));
        final long fm = Math.min(total - 500, Math.min(180000, full / 3));
        autoH.postDelayed(new Runnable() { @Override public void run() { if (g == autoGen) bg.fade(0f, fm, null); } }, total - fm);
        autoH.postDelayed(new Runnable() { @Override public void run() { runStep(g); } }, total + 500);
        // ekran: kararır ve kendiliğinden kapanabilir; ses telefon uyusa da sürer
        WindowManager.LayoutParams a = getWindow().getAttributes();
        a.screenBrightness = 0.01f;
        getWindow().setAttributes(a);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    void endSleepScreen() {
        WindowManager.LayoutParams a = getWindow().getAttributes();
        if (a.screenBrightness >= 0) {
            a.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            getWindow().setAttributes(a);
            applyKeepScreen();
        }
    }

    void startSleep() {
        if (sleepCfg == null) return;
        int si = Math.max(0, Math.min(sleepCfg.files.length - 1, prefs.getInt("uykuSes", 0)));
        int mi = Math.max(0, Math.min(sleepCfg.mins.length - 1, prefs.getInt("uykuDk", 1)));
        ArrayList<Step> st = new ArrayList<Step>();
        ArrayList<Integer> sa = new ArrayList<Integer>();
        ArrayList<String> names = new ArrayList<String>();
        Act story = sleepCfg.story != null && prefs.getBoolean("uykuMasal", true) ? act(sleepCfg.story) : null;
        if (story != null) {
            names.add(story.n);
            for (Step x : story.steps) { st.add(x); sa.add(0); }
            Step p = new Step(); p.sec = 1.5f; st.add(p); sa.add(0);
        }
        int k = names.size();
        names.add("🌙 " + sleepCfg.names[si].replaceAll("^\\S+\\s+", ""));
        if (sleepCfg.intro != null) { Step i = new Step(); i.f = sleepCfg.intro; st.add(i); sa.add(k); }
        Step s = new Step();
        s.sleep = true; s.bg = sleepCfg.files[si]; s.sec = sleepCfg.mins[mi] * 60f;
        st.add(s); sa.add(k);
        int[] arr = new int[sa.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = sa.get(i);
        startProgram(sleepItem, st.toArray(new Step[0]), arr, names.toArray(new String[0]));
        updateSleepBtn();
    }

    void updateSleepBtn() {
        if (sleepBtn == null) return;
        boolean running = autoItem == sleepItem;
        sleepBtn.setText(running ? "■  Durdur" : "🌙  Uyku modunu başlat");
        sleepBtn.setBackground(ripple(running ? RED : 0xFF3D4A8F, 18, 0, 0));
    }

    View chip(String t, boolean on, float avail, View.OnClickListener l) {
        Button b = button(t, on ? 0xFF3D4A8F : STAGE, on ? Color.WHITE : INK);
        fitWords(b, 15, avail - px(6));
        b.setPadding(px(3), px(4), px(3), px(4));
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(px(44)); b.setMinimumHeight(px(44));
        b.setBackground(ripple(on ? 0xFF3D4A8F : STAGE, 16, 0, 0));
        b.setOnClickListener(l);
        return b;
    }

    float chipW(int n) { return (screenW() - px(52) - px(6) * (n - 1)) / (float) n; }

    /** Bölüm seçici: sekmedeki bütün bölümler en çok iki satırda, kaydırmadan görünür. */
    View groupBar(ArrayList<String> groups, String cur) {
        LinearLayout box = col();
        int n = groups.size(), cols = n <= 3 ? n : (n + 1) / 2;
        LinearLayout r = null;
        for (int i = 0; i < n; i++) {
            if (i % cols == 0) { r = row(); r.setGravity(Gravity.FILL_VERTICAL); box.addView(r, lp(-1, -2, i > 0 ? 6 : 0)); }
            final String g = groups.get(i);
            boolean on = g.equals(cur);
            Button b = button(g, on ? TEAL : CARD, on ? Color.WHITE : INK);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            int inRow = Math.min(cols, n - i / cols * cols);   // son satır da eni doldurur
            fitWords(b, 14, (screenW() - px(24) - px(6) * (inRow - 1)) / (float) inRow - px(8));
            b.setGravity(Gravity.CENTER);
            b.setMaxLines(2);
            b.setPadding(px(4), px(4), px(4), px(4));
            b.setMinWidth(0); b.setMinimumWidth(0);
            b.setMinHeight(px(44)); b.setMinimumHeight(px(44));
            b.setBackground(ripple(on ? TEAL : CARD, 16, on ? 0 : 1, LINE));
            b.setContentDescription(g + (on ? ", seçili" : ""));
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                prefs.edit().putString(groupKey(), g).apply();
                askOpen = null;
                renderBody();
                if (scroll != null) scroll.scrollTo(0, 0);
            } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % cols != 0) l.leftMargin = px(6);
            r.addView(b, l);
        }
        return box;
    }

    View sleepCard() {
        LinearLayout card = col();
        card.setBackground(round(0xFFEEF0FB, 22, 2, 0xFF9AA5E0));
        card.setPadding(px(14), px(12), px(12), px(14));
        card.addView(text("🌙 Uyku modu", 18, INK, true));
        card.addView(text("Seçtiğiniz ses çalar, son 3 dakikada yavaşça kısılıp kapanır. Ekran kararır; telefonu şarja takmanız iyi olur.", 13, SOFT, false), lp(-1, -2, 4));
        int si = prefs.getInt("uykuSes", 0), mi = prefs.getInt("uykuDk", 1);
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < sleepCfg.names.length; i++) {
            final int k = i;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) l.leftMargin = px(6);
            r1.addView(chip(sleepCfg.names[i].replaceFirst(" ", "\n"), i == si, chipW(sleepCfg.names.length), new View.OnClickListener() { @Override public void onClick(View v) {
                if (autoItem == sleepItem) stopAll();
                prefs.edit().putInt("uykuSes", k).apply(); renderBody(); } }), l);
        }
        card.addView(r1, lp(-1, -2, 10));
        LinearLayout r2 = row();
        for (int i = 0; i < sleepCfg.mins.length; i++) {
            final int k = i;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(44), 1);
            if (i > 0) l.leftMargin = px(6);
            r2.addView(chip(sleepCfg.mins[i] + " dk", i == mi, chipW(sleepCfg.mins.length), new View.OnClickListener() { @Override public void onClick(View v) {
                if (autoItem == sleepItem) stopAll();
                prefs.edit().putInt("uykuDk", k).apply(); renderBody(); } }), l);
        }
        card.addView(r2, lp(-1, -2, 8));
        Act story = sleepCfg.story != null ? act(sleepCfg.story) : null;
        if (story != null) {
            CheckBox cb = check("Önce masal: " + story.n.replaceAll("^\\S+\\s+", ""), prefs.getBoolean("uykuMasal", true));
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton b, boolean c) { prefs.edit().putBoolean("uykuMasal", c).apply(); }
            });
            card.addView(cb, lp(-1, -2, 6));
        }
        Button go = button("", 0xFF3D4A8F, Color.WHITE);
        go.setTypeface(Typeface.DEFAULT_BOLD);
        go.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        go.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (autoItem == sleepItem) stopAll(); else startSleep();
        } });
        card.addView(go, new LinearLayout.LayoutParams(-1, px(52)));
        ((LinearLayout.LayoutParams) go.getLayoutParams()).topMargin = px(10);
        sleepBtn = go;
        updateSleepBtn();
        return card;
    }

    /* ================= Akışım ================= */

    Act act(String id) { for (Act a : acts) if (a.id.equals(id)) return a; return null; }

    void saveFlow() { prefs.edit().putString("flow", TextUtils.join(",", flow)).apply(); }

    void loadFlow(JSONArray def) {
        flow.clear();
        String saved = prefs.getString("flow", null);
        if (saved != null) { for (String id : saved.split(",")) if (act(id) != null) flow.add(id); }
        else if (def != null) for (int i = 0; i < def.length(); i++) { String id = def.optString(i); if (act(id) != null) flow.add(id); }
    }

    double flowEst() {
        double t = 0;
        for (int i = 0; i < flow.size(); i++) t += act(flow.get(i)).est + (i > 0 ? 1.0 : 0);
        return t;
    }

    void startFlow() {
        if (flow.isEmpty()) { toast("Önce akışa etkinlik ekleyin."); return; }
        ArrayList<Step> st = new ArrayList<Step>();
        ArrayList<Integer> sa = new ArrayList<Integer>();
        String[] names = new String[flow.size()];
        for (int i = 0; i < flow.size(); i++) {
            Act a = act(flow.get(i));
            names[i] = a.n;
            if (i > 0) { Step p = new Step(); p.sec = 1.0f; st.add(p); sa.add(i); }
            for (Step x : a.steps) { st.add(x); sa.add(i); }
        }
        int[] arr = new int[sa.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = sa.get(i);
        flowItem.f = "__akis";
        flowItem.n = "🧩 Akışım";
        startProgram(flowItem, st.toArray(new Step[0]), arr, names);
    }

    void updateFlowBtn() {
        if (flowBtn == null) return;
        boolean running = autoItem == flowItem;
        flowBtn.setText(running ? "■  Durdur" : "▶  Başlat · " + mmss(flowEst()));
        int bg = running ? RED : TEAL;
        flowBtn.setTag(new int[]{bg});
        flowBtn.setBackground(ripple(bg, 18, 0, 0));
    }

    View smallBtn(String t, boolean enabled, View.OnClickListener l) {
        Button b = button(t, STAGE, INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0);
        b.setBackground(ripple(STAGE, 14, 0, 0));
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.3f);
        b.setOnClickListener(l);
        return b;
    }

    View flowCard() {
        LinearLayout card = col();
        card.setBackground(round(CARD, 22, 2, 0xFFFFD45A));
        card.setPadding(px(14), px(12), px(12), px(14));
        LinearLayout head = row();
        head.addView(text("🧩 Akışım", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(text("Toplam ⏱ " + mmss(flowEst()), 15, TEAL_D, true));
        card.addView(head);
        if (flow.isEmpty()) {
            card.addView(text("“➕ Ekle” ile etkinlikleri seçin; Pokapu hepsini sırayla, kendiliğinden oynatır.", 13, SOFT, false), lp(-1, -2, 6));
        }
        for (int i = 0; i < flow.size(); i++) {
            final int idx = i;
            Act a = act(flow.get(i));
            LinearLayout r = row();
            TextView nm = text((i + 1) + ". " + a.n, 15, INK, false);
            nm.setMaxLines(2);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
            TextView d = text(mmss(a.est), 13, SOFT, false);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
            dl.rightMargin = px(6);
            r.addView(d, dl);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(px(40), px(40));
            bl.leftMargin = px(4);
            r.addView(smallBtn("↑", i > 0, new View.OnClickListener() { @Override public void onClick(View v) {
                if (autoItem == flowItem) stopAll();
                String x = flow.remove(idx); flow.add(idx - 1, x); saveFlow(); renderBody(); } }), bl);
            r.addView(smallBtn("↓", i < flow.size() - 1, new View.OnClickListener() { @Override public void onClick(View v) {
                if (autoItem == flowItem) stopAll();
                String x = flow.remove(idx); flow.add(idx + 1, x); saveFlow(); renderBody(); } }), new LinearLayout.LayoutParams(bl));
            r.addView(smallBtn("✕", true, new View.OnClickListener() { @Override public void onClick(View v) {
                if (autoItem == flowItem) stopAll();
                flow.remove(idx); saveFlow(); renderBody(); } }), new LinearLayout.LayoutParams(bl));
            card.addView(r, lp(-1, -2, 6));
        }
        LinearLayout btns = row();
        Button add = button("➕ Ekle", STAGE, INK);
        add.setTypeface(Typeface.DEFAULT_BOLD);
        add.setBackground(ripple(STAGE, 18, 0, 0));
        add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showAddAct(); } });
        btns.addView(add, new LinearLayout.LayoutParams(0, px(52), 1));
        Button go = button("", TEAL, Color.WHITE);
        go.setTypeface(Typeface.DEFAULT_BOLD);
        go.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        go.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (autoItem == flowItem) stopAll(); else startFlow();
        } });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, px(52), 1.6f);
        gl.leftMargin = px(8);
        btns.addView(go, gl);
        flowBtn = go;
        updateFlowBtn();
        card.addView(btns, lp(-1, -2, 12));
        return card;
    }

    void showAddAct() {
        final String[] labels = new String[acts.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = acts.get(i).n + "  ·  " + mmss(acts.get(i).est);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Akışa ekle")
            .setItems(labels, new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int which) {
                if (flow.size() >= 30) { toast("Akış en fazla 30 etkinlik olabilir."); return; }
                if (autoItem == flowItem) stopAll();
                flow.add(acts.get(which).id);
                saveFlow();
                renderBody();
            } })
            .setNegativeButton("Kapat", null)
            .show();
    }

    boolean micGranted() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** "Pokapu dinlesin" anahtarı. Açılınca bir kere mikrofon izni ister. */
    void setListen(boolean on) {
        if (on && !micGranted()) {
            if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        listenOn = on;
        prefs.edit().putBoolean("listen", on).apply();
        renderBody();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != REQ_MIC) return;
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (!ok) toast("Mikrofon izni verilmedi. Pokapu her sorudan sonra birkaç saniye bekleyecek.");
        listenOn = ok;
        prefs.edit().putBoolean("listen", ok).apply();
        renderBody();
    }

    /** "Yusuf seçsin" anahtarı: kapalıyken hikayelerin yolunu Pokapu seçer, oyunlar kendiliğinden akar. */
    void setChoose(boolean on) {
        chooseOn = on;
        prefs.edit().putBoolean("secim", on).apply();
        for (Act a : acts) a.est = est(a.steps);
        renderBody();
    }

    boolean choiceHere() {
        ArrayList<String> gs = tabGroups();
        String grp = curGroup(gs);
        if (curTab == flowTab && G_FLOW.equals(grp)) return true;
        for (Section s : sections) if (visible(s, grp)) for (Clip c : s.items) if (hasChoice(c.auto)) return true;
        return false;
    }

    /** Program anahtarları: “Pokapu dinlesin” ve (seçimli içerik varsa) yanında “Yusuf seçsin”. */
    View listenCard() {
        LinearLayout r = row();
        r.setGravity(Gravity.FILL_VERTICAL);
        r.addView(toggle("👂 Pokapu dinlesin", listenOn, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) {
                setListen(c);
                if (listenOn == c) toast(c ? "Pokapu, Yusuf'un cevabı bitince devam eder." : "Pokapu sorudan sonra birkaç saniye bekler.");
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        if (!choiceHere()) return r;
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        l.leftMargin = px(6);
        r.addView(toggle("🙋 Yusuf seçsin", chooseOn, new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) {
                setChoose(c);
                toast(autoItem != null && hasChoice(rawSteps) ? "Bir sonraki başlatışta geçerli olacak."
                        : c ? "Seçim yerinde ekranda seçenekler açılır." : "Seçimleri Pokapu kendisi yapar.");
            }
        }), l);
        return r;
    }

    View toggle(String label, boolean on, CompoundButton.OnCheckedChangeListener l) {
        LinearLayout r = row();
        r.setBackground(round(on ? STAGE : CARD, 18, on ? 2 : 1, on ? TEAL : LINE));
        r.setPadding(px(10), px(2), px(4), px(2));
        r.setMinimumHeight(px(46));
        r.addView(text(label, 13, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        final Switch sw = new Switch(this);
        sw.setChecked(on);
        sw.setContentDescription(label);
        sw.setOnCheckedChangeListener(l);
        r.addView(sw);
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sw.toggle(); } });
        return r;
    }

    File clipFile(String f) {
        File df = new File(new File(getFilesDir(), "pokapu"), f + ".ogg");
        return df.exists() ? df : null;
    }

    boolean inAssets(String f) {
        try { getAssets().openFd("pokapu/" + f + ".ogg").close(); return true; } catch (Exception e) { return false; }
    }

    void play(Clip c) { play(c, 0); }

    void play(final Clip c, final long startMs) {
        final String f = c.f;
        if (!f.matches(Updater.NAME_RE)) return;
        curClip = c;
        paused = false;
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) toast("Telefonun medya sesi kapalı. Ses açma tuşuna basın.");
        else if (volume == 0) toast("Pokapu'nun sesi kapalı. Üstteki 🔇 düğmesinden açın.");
        subtitle.setTextColor(INK);
        if (!c.keepSub) subtitle.setText("“" + (c.t != null && c.t.length() > 0 ? c.t : c.n) + "”");
        File cached = clipFile(f);
        boolean asset = cached == null && inAssets(f);
        boolean stale = !staleOk.contains(f) && (cached != null ? !fresh(f, cached) : asset && !assetFresh(f));
        if (stale) cached = null;
        final File df = cached;
        if (df == null && (!asset || stale)) {
            final boolean haveOld = clipFile(f) != null || asset;
            player.stop();
            waitingKey = f;
            highlight();
            subtitle.setText("Pokapu'nun sesi indiriliyor…");
            Updater.fetchClip(f, new Updater.Result<byte[]>() {
                public void ok(byte[] b) {
                    if (saveClip(f, b) && f.equals(waitingKey)) { waitingKey = null; play(c, startMs); }
                }
                public void fail(String m) {
                    if (!f.equals(waitingKey)) return;
                    waitingKey = null;
                    if (haveOld) { staleOk.add(f); play(c, startMs); return; }   // yenisi inmedi: eldekini çal
                    cancelAuto();
                    showControls();
                    highlight();
                    subtitle.setTextColor(RED);
                    subtitle.setText("Ses indirilemedi: " + m);
                }
            });
            return;
        }
        waitingKey = null;
        // Bluetooth hoparlör uykudaysa ilk hece kesilmesin; art arda çalan seslerde gerekmez
        boolean recent = bg.playing() != null || (lastAudioEnd > 0 && SystemClock.uptimeMillis() - lastAudioEnd < 2500);
        player.leadMs = btLead && bluetoothOut() && !recent ? 450 : 0;
        clipLeadMs = player.leadMs;
        String cacheKey = df != null ? f + "@" + df.lastModified() : f + "@app";
        playId = player.play(f, cacheKey, new PokapuPlayer.Source() {
            @Override public void open(MediaExtractor ex) throws Exception {
                if (df != null) ex.setDataSource(df.getAbsolutePath());
                else {
                    AssetFileDescriptor fd = getAssets().openFd("pokapu/" + f + ".ogg");
                    try { ex.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); }
                    finally { fd.close(); }
                }
            }
        }, startMs);
    }

    boolean saveClip(String f, byte[] b) {
        try {
            File dir = new File(getFilesDir(), "pokapu");
            dir.mkdirs();
            File tmp = new File(dir, f + ".tmp");
            FileOutputStream os = new FileOutputStream(tmp);
            try { os.write(b); } finally { os.close(); }
            new File(dir, f + ".h").delete();
            if (!tmp.renameTo(new File(dir, f + ".ogg"))) return false;
            writeText(new File(dir, f + ".h"), hash(b));
            return true;
        } catch (Exception e) { return false; }
    }

    /* ---------- parmak izi: aynı adla güncellenen sesler yeniden indirilir ---------- */

    static String hash(byte[] b) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < 6; i++) h.append(String.format("%02x", d[i] & 0xff));
            return h.toString();
        } catch (Exception e) { return ""; }
    }

    static void writeText(File f, String t) {
        try { FileOutputStream os = new FileOutputStream(f); try { os.write(t.getBytes("UTF-8")); } finally { os.close(); } }
        catch (Exception ignored) {}
    }

    /** İndirilmiş dosya içerikteki parmak iziyle aynı mı? (iz yoksa eski içerik: geçerli sayılır) */
    boolean fresh(String f, File df) {
        String want;
        synchronized (hashes) { want = hashes.get(f); }
        if (want == null) return true;
        File hf = new File(df.getParentFile(), f + ".h");
        String have = null;
        try { if (hf.exists()) have = new String(readStream(new FileInputStream(hf)), "UTF-8").trim(); } catch (Exception ignored) {}
        if (have == null || have.length() == 0) {
            try { have = hash(readStream(new FileInputStream(df))); writeText(hf, have); } catch (Exception e) { return true; }
        }
        return want.equals(have);
    }

    final HashMap<String, String> assetHashes = new HashMap<String, String>();

    boolean assetFresh(String f) {
        String want;
        synchronized (hashes) { want = hashes.get(f); }
        if (want == null) return true;
        String have;
        synchronized (assetHashes) { have = assetHashes.get(f); }
        if (have == null) {
            try { have = hash(readStream(getAssets().open("pokapu/" + f + ".ogg"))); } catch (Exception e) { return true; }
            synchronized (assetHashes) { assetHashes.put(f, have); }
        }
        return want.equals(have);
    }

    @Override public void onPlaying(String key) {
        playingKey = key;
        scheduleBg();
        showControls();
        face.setTalking(true);
        highlight();
    }

    /** Sıradaki adım bekleme sesiyse, cümlenin sonuna doğru yumuşakça başlatır. */
    void scheduleBg() {
        if (bgLead != null) { autoH.removeCallbacks(bgLead); bgLead = null; }
        if (autoItem == null || autoClipKey == null || autoSteps == null || autoIdx >= autoSteps.length) return;
        Step nx = autoSteps[autoIdx];
        long len = player.durationMs();
        if (nx.f != null || nx.sleep || nx.bg == null || nx.bg.length() == 0 || len < 0) return;
        final String name = nx.bg;
        final int g = autoGen;
        bgLead = new Runnable() { @Override public void run() {
            if (g == autoGen && autoItem != null) startBg(name, false, 400);
        } };
        autoH.postDelayed(bgLead, Math.max(0, clipLeadMs + len - player.positionMs() - 350));
    }

    @Override public void onLevel(float level) { face.setLevel(level); }

    @Override public void onEnd(String key, int id, boolean completed) {
        lastAudioEnd = SystemClock.uptimeMillis();
        boolean next = false;
        // completed değilse yerini başka bir ses aldı (sarma) ya da durduruldu: programı burada bitirme
        if (completed && id == playId && autoItem != null && key.equals(autoClipKey)) {
            autoClipKey = null;
            next = true;
        }
        if (key.equals(playingKey)) {
            playingKey = null;
            face.setTalking(false);
        }
        showControls();
        highlight();
        if (next) {
            final int g = autoGen;
            autoH.postDelayed(new Runnable() { @Override public void run() { runStep(g); } }, 200);
        }
    }

    @Override public void onError(String key, String message) {
        cancelAuto();
        if (key.equals(playingKey)) playingKey = null;
        showControls();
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
            texts.clear();
            altMap.clear();
            ArrayList<Section> list = new ArrayList<Section>();
            JSONArray secs = o.getJSONArray("sections");
            for (int i = 0; i < secs.length(); i++) list.add(section(secs.getJSONObject(i)));
            JSONObject d = o.optJSONObject("dock");
            ArrayList<Tab> tl = new ArrayList<Tab>();
            JSONArray ta = o.optJSONArray("tabs");
            if (ta != null) for (int i = 0; i < ta.length(); i++) {
                JSONObject x = ta.getJSONObject(i);
                Tab t = new Tab();
                t.h = x.getString("h");
                t.e = x.optString("e", "");
                t.c = parseColor(x.optString("c", "#FFFFFF"));
                tl.add(t);
            }
            ArrayList<Section> ml = new ArrayList<Section>();
            JSONArray ma = o.optJSONArray("more");
            if (ma != null) for (int i = 0; i < ma.length(); i++) ml.add(section(ma.getJSONObject(i)));
            durs.clear();
            JSONObject du = o.optJSONObject("dur");
            if (du != null) { JSONArray names = du.names(); if (names != null) for (int i = 0; i < names.length(); i++) durs.put(names.getString(i), du.getDouble(names.getString(i))); }
            JSONObject al = o.optJSONObject("alt");
            if (al != null && al.names() != null) for (int i = 0; i < al.names().length(); i++) {
                String k = al.names().getString(i);
                JSONArray v = al.getJSONArray(k);
                String[] r = new String[v.length()];
                for (int q = 0; q < r.length; q++) r[q] = v.getString(q);
                altMap.put(k, r);
            }
            JSONArray tx = o.optJSONArray("texts");
            if (tx != null) for (int i = 0; i < tx.length(); i++) { JSONObject x = tx.getJSONObject(i); texts.put(x.getString("f"), x.getString("t")); }
            acts.clear();
            JSONArray ac = o.optJSONArray("acts");
            if (ac != null) for (int i = 0; i < ac.length(); i++) {
                JSONObject x = ac.getJSONObject(i);
                Act a = new Act();
                a.id = x.getString("id");
                a.n = x.getString("n");
                a.steps = steps(x.getJSONArray("auto"));
                a.est = est(a.steps);
                acts.add(a);
            }
            HashMap<String, String> hs = new HashMap<String, String>();
            JSONObject ho = o.optJSONObject("h");
            if (ho != null) { JSONArray names = ho.names(); if (names != null) for (int i = 0; i < names.length(); i++) hs.put(names.getString(i), ho.getString(names.getString(i))); }
            synchronized (hashes) { hashes.clear(); hashes.putAll(hs); }
            SleepCfg sc = null;
            JSONObject uo = o.optJSONObject("uyku");
            if (uo != null) {
                JSONArray ss = uo.getJSONArray("sesler"), mm = uo.optJSONArray("dk");
                sc = new SleepCfg();
                sc.names = new String[ss.length()]; sc.files = new String[ss.length()];
                for (int i = 0; i < ss.length(); i++) { sc.names[i] = ss.getJSONObject(i).getString("n"); sc.files[i] = ss.getJSONObject(i).getString("f"); }
                if (mm == null) sc.mins = new int[]{15, 30, 45};
                else { sc.mins = new int[mm.length()]; for (int i = 0; i < mm.length(); i++) sc.mins[i] = mm.getInt(i); }
                sc.intro = uo.has("giris") ? uo.getString("giris") : null;
                sc.story = uo.has("masal") ? uo.getString("masal") : null;
                if (sc.names.length == 0 || sc.mins.length == 0) sc = null;
            }
            sleepCfg = sc;
            flowTab = o.optInt("flowTab", -1);
            ownClip = o.has("own") ? o.getString("own") : null;
            faceClip = o.has("face") ? o.getString("face") : null;
            loadFlow(o.optJSONArray("flow"));
            sections.clear();
            sections.addAll(list);
            tabs.clear();
            tabs.addAll(tl);
            String last = prefs.getString("sekme", null);   // sekmeler değişse de aynı sekmede kal
            for (int i = 0; i < tl.size(); i++) if (tl.get(i).h.equals(last)) curTab = i;
            more.clear();
            more.addAll(ml);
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
        s.tab = o.optInt("tab", -1);
        s.next = o.optString("next", "Sıradaki soru");
        s.cols = o.optInt("cols", 0);
        s.items = clips(o.getJSONArray("items"));
        String g = o.optString("g", "");
        s.g = g.length() > 0 ? g : null;
        JSONArray hd = o.optJSONArray("head"), ft = o.optJSONArray("foot");
        s.head = hd != null && hd.length() > 0 ? clips(hd) : null;
        s.foot = ft != null && ft.length() > 0 ? clips(ft) : null;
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
            c.c = x.has("c") ? parseColor(x.getString("c")) : 0;
            JSONArray th = x.optJSONArray("then");
            if (th != null) c.then = clips(th);
            JSONArray au = x.optJSONArray("auto");
            if (au != null) c.auto = steps(au);
            if (c.t.length() > 0 && !texts.containsKey(c.f)) texts.put(c.f, c.t);
            JSONArray al = x.optJSONArray("alt");
            if (al != null && al.length() > 0) {
                c.alt = new String[al.length()];
                for (int k = 0; k < al.length(); k++) c.alt[k] = al.getString(k);
                if (!altMap.containsKey(c.f)) altMap.put(c.f, c.alt);
            }
            r[i] = c;
        }
        return r;
    }

    /** "ad" → ses çal, sayı → cevap beklemesi (dinleme açıksa dinler), {"p": sn} → düz bekleme. */
    Step[] steps(JSONArray a) throws Exception {
        Step[] r = new Step[a.length()];
        for (int i = 0; i < r.length; i++) {
            Object o = a.get(i);
            Step st = new Step();
            if (o instanceof String) st.f = (String) o;
            else if (o instanceof Number) { st.sec = ((Number) o).floatValue(); st.answer = true; }
            else if (o instanceof JSONObject) {
                JSONObject j = (JSONObject) o;
                if (j.has("bg")) st.bg = j.getString("bg");
                if (j.has("o")) {              // seçim
                    JSONArray op = j.getJSONArray("o");
                    st.opts = new String[op.length()];
                    st.of = new Step[op.length()][];
                    for (int k = 0; k < st.opts.length; k++) { st.opts[k] = op.getJSONObject(k).getString("n"); st.of[k] = steps(op.getJSONObject(k).getJSONArray("a")); }
                    if (j.has("off")) st.off = steps(j.getJSONArray("off"));
                    st.f = j.has("q") ? j.getString("q") : null;
                    st.id = j.optString("id", null);
                    st.ask = j.optString("ask", null);
                    st.sec = (float) j.optDouble("w", 0);
                    st.limit = (float) j.optDouble("t", 25);
                } else if (j.has("a")) {       // önceki seçime göre ya da rastgele
                    JSONArray ar = j.getJSONArray("a");
                    st.of = new Step[ar.length()][];
                    for (int k = 0; k < st.of.length; k++) st.of[k] = steps(ar.getJSONArray(k));
                    if (j.has("by")) st.by = j.getString("by"); else st.rnd = j.getInt("rnd");
                } else st.sec = (float) j.getDouble("p");
            }
            else throw new Exception("geçersiz adım");
            r[i] = st;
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

    /** Telefonda olmayan ya da değişmiş sesleri sırayla indirir; artık kullanılmayanları siler. */
    boolean prefetching = false;

    void prefetch() {
        if (prefetching) return;
        final java.util.LinkedHashSet<String> need = new java.util.LinkedHashSet<String>();
        ArrayList<Section> all = new ArrayList<Section>(sections);
        if (dock != null) all.add(dock);
        all.addAll(more);
        for (Section s : all) {
            if (s.head != null) for (Clip c : s.head) need.add(c.f);
            if (s.foot != null) for (Clip c : s.foot) need.add(c.f);
        }
        for (Section s : all) for (Clip c : s.items) {
            need.add(c.f);
            if (c.then != null) for (Clip t : c.then) { need.add(t.f); if (t.auto != null) addSteps(need, t.auto); }
            if (c.auto != null) addSteps(need, c.auto);
        }
        for (Act a : acts) addSteps(need, a.steps);
        for (String[] v : altMap.values()) java.util.Collections.addAll(need, v);
        if (ownClip != null) need.add(ownClip);
        if (faceClip != null) need.add(faceClip);
        if (sleepCfg != null) {
            if (sleepCfg.intro != null) need.add(sleepCfg.intro);
            for (String f : sleepCfg.files) need.add(f);
        }
        if (need.isEmpty()) return;
        prefetching = true;
        new Thread(new Runnable() { @Override public void run() {
            final ArrayList<String> get = new ArrayList<String>();
            for (String f : need) {
                if (!f.matches(Updater.NAME_RE)) continue;
                File df = clipFile(f);
                if (df != null ? !fresh(f, df) : (!inAssets(f) || !assetFresh(f))) get.add(f);
            }
            // içerikte artık geçmeyen indirilmiş sesleri sil (yer açılır)
            try {
                File[] fs = new File(getFilesDir(), "pokapu").listFiles();
                if (fs != null && need.size() > 20) for (File x : fs) {
                    String n = x.getName();
                    String base = n.endsWith(".ogg") ? n.substring(0, n.length() - 4) : n.endsWith(".h") ? n.substring(0, n.length() - 2) : null;
                    if (base != null && !need.contains(base)) x.delete();
                }
            } catch (Exception ignored) {}
            tickH.post(new Runnable() { @Override public void run() {
                dlTotal = get.size(); dlDone = 0; dlFail = 0;
                if (dlTotal > 0 && curTab == flowTab) renderBody();
                updateDl();
                prefetchNext(get, 0);
            } });
        } }, "pokapu-onindir").start();
    }

    static void addSteps(java.util.Set<String> need, Step[] steps) {
        for (Step st : steps) {
            if (st.f != null) need.add(st.f);
            if (st.bg != null && st.bg.length() > 0) need.add(st.bg);
            if (st.of != null) for (Step[] x : st.of) addSteps(need, x);
            if (st.off != null) addSteps(need, st.off);
        }
    }

    void prefetchNext(final List<String> get, final int i) {
        if (i >= get.size()) { prefetching = false; updateDl(); return; }
        final String f = get.get(i);
        Updater.fetchClip(f, new Updater.Result<byte[]>() {
            public void ok(byte[] b) { saveClip(f, b); dlDone++; updateDl(); prefetchNext(get, i + 1); }
            public void fail(String m) { dlFail++; updateDl(); prefetchNext(get, i + 1); }
        });
    }

    int dlTotal, dlDone, dlFail;
    TextView dlLine, dlInfo;

    /** Seslerin telefona inme durumu. */
    String dlText() {
        if (prefetching && dlTotal > 0) return "⬇ Yeni sesler iniyor: " + (dlDone + dlFail) + " / " + dlTotal;
        if (prefetching) return "Sesler denetleniyor…";
        if (dlFail > 0) return "⚠ " + dlFail + " ses inemedi. İnternete bağlanıp uygulamayı yeniden açın.";
        return "✓ Bütün sesler telefonda hazır";
    }

    void updateDl() {
        String t = dlText();
        if (dlInfo != null) dlInfo.setText(t);
        if (dlLine != null) {
            if (prefetching) dlLine.setText(t);
            else { dlLine.setText(t); final TextView l = dlLine; tickH.postDelayed(new Runnable() { @Override public void run() { l.setVisibility(View.GONE); } }, dlFail > 0 ? 8000 : 3000); }
        }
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
            btChip.setText("🔵 " + n);
            btChip.setBackground(ripple(0xFFDDF4FF, 18, 1, 0xFF9BD3F5));
        } else {
            btChip.setText(screenW() / getResources().getDisplayMetrics().scaledDensity < 340 ? "📱" : "📱 Telefon");   // dar ekranda yalnız simge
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

        final CheckBox ls = check("Pokapu dinlesin (kendiliğinden akan oyunlarda)", listenOn);
        ls.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { setListen(c); if (c && !micGranted()) b.setChecked(false); }
        });
        box.addView(ls, lp(-1, -2, 12));
        TextView lsInfo = text("Yusuf'un cevap verip susmasını bekler. Mikrofon yalnızca bekleme anında açılır; ses kaydedilmez, gönderilmez.", 13, SOFT, false);
        lsInfo.setPadding(px(32), 0, 0, 0);
        box.addView(lsInfo);

        Button bt = button("Bluetooth ayarlarını aç", STAGE, INK);
        bt.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openBtSettings(); } });
        box.addView(bt, lp(-1, px(48), 14));

        Button upd = button("Güncellemeleri denetle", STAGE, INK);
        upd.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { checkUpdates(true); } });
        box.addView(upd, lp(-1, px(48), 8));

        settingsInfo = text("Sürüm " + myVersionName() + " · içerik " + contentVersion, 14, SOFT, false);
        box.addView(settingsInfo, lp(-1, -2, 10));
        dlInfo = text("", 14, SOFT, false);
        box.addView(dlInfo, lp(-1, -2, 4));
        updateDl();
        TextView about = text("Pokapu'nun sesi: Fish Audio “Çocuk Sesi”. Yeni cümleler internetten kendiliğinden gelir.", 13, SOFT, false);
        box.addView(about, lp(-1, -2, 6));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Ayarlar")
            .setView(sv)
            .setPositiveButton("Tamam", null)
            .setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface d) { settingsInfo = null; dlInfo = null; } })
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
