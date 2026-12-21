package com.robotses.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.Editable;
import android.text.Html;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Random;

public final class MainActivity extends Activity implements RobotSpeaker.Listener {

    /* renkler */
    static final int ORANGE = 0xFFFF5A1F, PANEL = 0xFFFBF7F2, INK = 0xFF17120F, SOFT = 0xFF6B625B,
            KEY = 0xFFFFFFFF, LINE = 0xFFE3DBD2, BLUE = 0xFF1F4DFF, YELLOW = 0xFFFFD23F, RED = 0xFFE4002B;

    static final String[][] DEFAULT_BOARDS = {
        {"Genel", "Merhaba, ben bir robotum.", "Evet.", "Hayır.", "Teşekkür ederim.", "Lütfen bekleyin.",
            "Nasılsın?", "Anlaşıldı.", "Güle güle."},
        {"Robot", "Sistem başlatılıyor.", "Görev tamamlandı.", "Hata! Hata! Hata!", "Bilgi işleniyor, lütfen bekleyin.",
            "Pil seviyesi düşük.", "Kimlik doğrulandı. Hoş geldiniz.", "Uyarı! Yetkisiz giriş tespit edildi.",
            "Kendini imha sekansı başlatıldı. Üç, iki, bir…"},
        {"Eğlence", "Bip bop bip.", "İnsanlar çok ilginç.", "Kahve seviyesi kritik!", "Gülme modülü etkinleştirildi. Ha ha ha.",
            "Bugün dünyayı ele geçirmeyeceğim, söz.", "Yemek saati geldi.", "Dans modu açılıyor.", "Şaka algılandı."}
    };

    /* durum */
    final ArrayList<String> boardNames = new ArrayList<String>();
    final ArrayList<ArrayList<String>> boards = new ArrayList<ArrayList<String>>();
    final ArrayList<String> history = new ArrayList<String>();
    int board = 0;
    final RobotSpeaker.Settings S = new RobotSpeaker.Settings();

    /* ses türü: 0 robot, 1 ince ses, 2 normal */
    static final String[] MODES = {"Robot", "İnce ses", "Normal", "Yaratık"};
    static final String[] MODE_HI = {"Bip bop. Ben robot sesiyim.", "Merhaba {ad}! Ben ince sesim.", "Merhaba {ad}! Ben normal sesim.", "Bibu lalo! Merhaba {ad}! Ben minik yaratığım, hihihi!"};
    int forceMode = -1;
    final ArrayList<String> talkVoice = new ArrayList<String>();
    int mode = 0, cols = 3, tab = 0;
    float incePitch = 1.7f;
    String childName = "";

    /* hazır içerik (assets/content.json) */
    final ArrayList<String> talkHeads = new ArrayList<String>();
    final ArrayList<String[]> talkItems = new ArrayList<String[]>();
    final ArrayList<String> stTitles = new ArrayList<String>(), stDescs = new ArrayList<String>();
    final ArrayList<String[]> stLines = new ArrayList<String[]>();

    /* hikaye oynatıcı */
    int story = -1, idx = 0, contentVersion = 0;

    /* sesler (hayvanlar, taşıtlar): her öğe {ad, dosya, söylenecek, renk} */
    final ArrayList<String> sndHeads = new ArrayList<String>();
    final ArrayList<Boolean> sndQuiz = new ArrayList<Boolean>();
    final ArrayList<String[][]> sndItems = new ArrayList<String[][]>();
    final HashMap<String, RobotFx.Pcm> sndCache = new HashMap<String, RobotFx.Pcm>();
    final ArrayList<Runnable> chain = new ArrayList<Runnable>();

    /* şarkılar: her öğe {ad, dosya, renk, sözler} */
    final ArrayList<String[]> songs = new ArrayList<String[]>();
    final ArrayList<String> songIntro = new ArrayList<String>();
    LinearLayout songBox;
    TextView songNow, songLyr;
    Button songStop;
    android.media.MediaPlayer mp;
    int songIdx = -1;
    boolean songIntroOn = true, songNext = false;
    final Runnable mouth = new Runnable() {
        float ph = 0;
        @Override public void run() {
            if (mp == null) return;
            ph += 0.9f + rnd.nextFloat() * 0.8f;
            face.setLevel(0.25f + 0.55f * Math.abs((float) Math.sin(ph)));
            face.postDelayed(this, 90);
        }
    };
    final Random rnd = new Random();
    String[] quizItem;
    boolean sayName = true, btLead = true, keepScreen = true, autoNext = false;
    LinearLayout soundBox;
    Button quizAnswer;
    Updater.Release pending;
    LinearLayout updBanner;
    TextView updText, updInfo;
    Button updBtn;
    boolean storyOn = false, fin = false;

    RobotSpeaker speaker;
    SharedPreferences prefs;
    float dp;

    /* görünümler */
    RobotFaceView face;
    TextView said, bannerText;
    LinearLayout banner, padGrid, historyRow, fxRow, boardRow, settingsBox;
    LinearLayout modeRow, tabRow, talkBox, storyBox, mineBox, storyGrid, player, prog, colsRow;
    View progFill, progRest;
    TextView fxHeading, stTitleV, stLineV;
    HorizontalScrollView fxScroll;
    Button stPlay;
    HorizontalScrollView historyScroll;
    Button bannerBtn, speakBtn, settingsToggle;
    EditText input;
    Spinner voiceSpin;
    final List<String> voiceIds = new ArrayList<String>();
    boolean voiceSpinReady = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("robotses", MODE_PRIVATE);
        loadContent();
        load();
        getWindow().setStatusBarColor(ORANGE);
        getWindow().setNavigationBarColor(ORANGE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        setContentView(build());
        applyKeepScreen();
        renderAll();
        speaker = new RobotSpeaker(this, this);
        checkUpdates(false);
    }

    @Override protected void onDestroy() {
        stopSong();
        if (speaker != null) speaker.shutdown();
        super.onDestroy();
    }

    @Override protected void onPause() {
        save();
        super.onPause();
    }

    /* ================= arayüz ================= */

    int px(float v) { return Math.round(v * dp); }

    View build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(ORANGE);
        sv.setFillViewport(true);
        LinearLayout root = col();
        root.setPadding(px(16), px(18), px(16), px(28));
        sv.addView(root);

        TextView title = text("Robot Ses", 32, Color.WHITE, true);
        root.addView(title);
        TextView sub = text("Yaz ya da bir düğmeye dokun, robot okusun.", 15, 0xFFFFE9DF, false);
        sub.setPadding(0, 0, 0, px(14));
        root.addView(sub);

        updBanner = col();
        updBanner.setBackground(round(YELLOW, 18, 0, 0));
        updBanner.setPadding(px(14), px(12), px(14), px(12));
        updText = text("", 15, INK, false);
        updBanner.addView(updText);
        updBtn = button("Güncelle", INK, Color.WHITE);
        updBtn.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, px(46));
        ul.topMargin = px(8);
        updBanner.addView(updBtn, ul);
        updBanner.setVisibility(View.GONE);
        root.addView(updBanner, lp(-1, -2, 0));
        ((LinearLayout.LayoutParams) updBanner.getLayoutParams()).bottomMargin = px(12);
        updBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startUpdate(); } });

        LinearLayout card = col();
        card.setBackground(round(PANEL, 28, 0, 0));
        card.setPadding(px(16), px(14), px(16), px(18));
        card.setElevation(px(6));
        root.addView(card, new LinearLayout.LayoutParams(-1, -2));

        face = new RobotFaceView(this);
        card.addView(face);
        said = text("Ses motoru açılıyor…", 15, SOFT, false);
        said.setGravity(Gravity.CENTER);
        said.setPadding(px(4), px(8), px(4), px(4));
        card.addView(said, new LinearLayout.LayoutParams(-1, -2));

        // uyarı şeridi
        banner = col();
        banner.setBackground(round(YELLOW, 14, 0, 0));
        banner.setPadding(px(14), px(12), px(14), px(12));
        bannerText = text("", 15, INK, false);
        banner.addView(bannerText);
        bannerBtn = button("Türkçe sesi indir", INK, Color.WHITE);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, px(46));
        bl.topMargin = px(8);
        banner.addView(bannerBtn, bl);
        banner.setVisibility(View.GONE);
        card.addView(banner, lp(-1, -2, 10));

        // metin girişi
        input = new EditText(this);
        input.setId(View.generateViewId());
        input.setHint("Okunacak cümleyi yazın…");
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        input.setTextColor(INK);
        input.setHintTextColor(0xFF9A918A);
        input.setMinLines(2);
        input.setMaxLines(6);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setBackground(round(KEY, 16, 2, LINE));
        input.setPadding(px(14), px(12), px(14), px(12));
        card.addView(input, lp(-1, -2, 12));

        historyScroll = new HorizontalScrollView(this);
        historyScroll.setHorizontalScrollBarEnabled(false);
        historyRow = row();
        historyScroll.addView(historyRow);
        card.addView(historyScroll, lp(-1, -2, 8));

        LinearLayout act = row();
        speakBtn = button("KONUŞ", BLUE, Color.WHITE);
        speakBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        speakBtn.setTypeface(Typeface.DEFAULT_BOLD);
        act.addView(speakBtn, new LinearLayout.LayoutParams(0, px(56), 1));
        Button stop = button("Sustur", INK, Color.WHITE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, px(56));
        sl.leftMargin = px(8);
        act.addView(stop, sl);
        Button add = button("+ Düğme", KEY, INK);
        add.setBackground(ripple(KEY, 14, 2, LINE));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, px(56));
        al.leftMargin = px(8);
        act.addView(add, al);
        card.addView(act, lp(-1, -2, 10));

        // ses türü
        card.addView(heading("Ses"), lp(-1, -2, 18));
        modeRow = row();
        card.addView(modeRow, lp(-1, -2, 8));
        fxHeading = label("Robot türü");
        card.addView(fxHeading, lp(-1, -2, 12));
        fxScroll = new HorizontalScrollView(this);
        fxScroll.setHorizontalScrollBarEnabled(false);
        fxRow = row();
        fxScroll.addView(fxRow);
        card.addView(fxScroll, lp(-1, -2, 6));

        // sekmeler
        tabRow = row();
        tabRow.setBackground(round(LINE, 18, 0, 0));
        tabRow.setPadding(px(4), px(4), px(4), px(4));
        card.addView(tabRow, lp(-1, -2, 20));

        talkBox = col();
        card.addView(talkBox, lp(-1, -2, 4));

        storyBox = col();
        buildPlayer(storyBox);
        CheckBox next = check("Hikaye bitince sıradakine geç", autoNext);
        next.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { autoNext = c; save(); }
        });
        storyBox.addView(next, lp(-1, px(46), 4));
        storyGrid = col();
        storyBox.addView(storyGrid, lp(-1, -2, 4));
        TextView stTip = text("Hikayeler cümle cümle okunur; okunan cümle üstte büyük yazıyla görünür.", 14, SOFT, false);
        storyBox.addView(stTip, lp(-1, -2, 10));
        card.addView(storyBox, lp(-1, -2, 8));

        songBox = col();
        card.addView(songBox, lp(-1, -2, 8));

        soundBox = col();
        card.addView(soundBox, lp(-1, -2, 8));

        mineBox = col();
        HorizontalScrollView bs = new HorizontalScrollView(this);
        bs.setHorizontalScrollBarEnabled(false);
        boardRow = row();
        bs.addView(boardRow);
        mineBox.addView(bs, lp(-1, -2, 4));
        padGrid = col();
        mineBox.addView(padGrid, lp(-1, -2, 10));
        TextView tip = text("Düğmeye dokununca okur. Uzun basınca düzenleme, silme, taşıma ve paylaşma seçenekleri açılır.", 14, SOFT, false);
        mineBox.addView(tip, lp(-1, -2, 10));
        card.addView(mineBox, lp(-1, -2, 8));

        // ayarlar
        settingsToggle = button("Ayarlar  ▾", KEY, INK);
        settingsToggle.setBackground(ripple(KEY, 14, 2, LINE));
        settingsToggle.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        settingsToggle.setPadding(px(16), 0, px(16), 0);
        card.addView(settingsToggle, lp(-1, px(52), 20));
        settingsBox = col();
        settingsBox.setVisibility(View.GONE);
        card.addView(settingsBox, lp(-1, -2, 6));
        buildSettings(settingsBox);

        TextView foot = text("Ses, telefonun Türkçe ses motoruyla üretilip uygulamanın içinde robot efektinden geçirilir. İnternet yalnızca güncellemeler için kullanılır.", 13, 0xFFFFE9DF, false);
        foot.setPadding(px(4), px(14), px(4), 0);
        root.addView(foot);

        /* olaylar */
        speakBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { speakInput(); } });
        stop.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { storyOn = false; chain.clear(); speaker.stop(); stopSong(); renderPlayer(); } });
        add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            String t = input.getText().toString().trim();
            if (t.length() > 0) { boards.get(board).add(t); input.setText(""); tab = 4; save(); renderTabs(); renderPads(); toast("Düğme eklendi: " + t); }
            else editDialog("Yeni düğme", "", -1);
        } });
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (id == EditorInfo.IME_ACTION_DONE) { speakInput(); return true; }
                return false;
            }
        });
        settingsToggle.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            boolean show = settingsBox.getVisibility() != View.VISIBLE;
            settingsBox.setVisibility(show ? View.VISIBLE : View.GONE);
            settingsToggle.setText(show ? "Ayarlar  ▴" : "Ayarlar  ▾");
        } });
        return sv;
    }

    void buildSettings(LinearLayout box) {
        box.addView(label("Bir satırdaki düğme sayısı"), lp(-1, -2, 10));
        colsRow = row();
        box.addView(colsRow, lp(-1, -2, 6));
        renderCols();

        box.addView(label("Çocuğun adı (isteğe bağlı)"), lp(-1, -2, 16));
        TextView nameTip = text("Sohbet cümlelerinde “dostum” yerine söylenir. Yalnızca bu telefonda saklanır.", 13, SOFT, false);
        box.addView(nameTip, lp(-1, -2, 2));
        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setText(childName);
        name.setHint("Örneğin: Kaan");
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        name.setTextColor(INK);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(30)});
        name.setBackground(round(KEY, 12, 2, LINE));
        name.setPadding(px(12), 0, px(12), 0);
        box.addView(name, lp(-1, px(50), 6));
        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable e) { childName = e.toString().trim(); save(); renderTalk(); }
        });

        CheckBox bt = check("Bluetooth hoparlörde konuşmanın başı kesilmesin", btLead);
        bt.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { btLead = c; save(); }
        });
        box.addView(bt, lp(-1, -2, 12));
        TextView btTip = text("Bluetooth hoparlör bağlıyken her konuşmadan önce çok kısa bir sessizlik eklenir; hoparlör uyanırken ilk hece kaybolmaz.", 13, SOFT, false);
        box.addView(btTip, lp(-1, -2, 2));
        CheckBox ks = check("Uygulama açıkken ekran kapanmasın", keepScreen);
        ks.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { keepScreen = c; save(); applyKeepScreen(); }
        });
        box.addView(ks, lp(-1, -2, 8));

        slider(box, "İnce ses tonu", 120, 250, Math.round(incePitch * 100), new Slide() {
            public String set(int v, boolean user) { incePitch = v / 100f; if (user && mode == 1) warmLater(); return v < 160 ? "biraz ince" : v < 205 ? "ince" : "çok ince"; }
        });

        box.addView(label("Ses (telefondaki Türkçe sesler)"), lp(-1, -2, 10));
        voiceSpin = new Spinner(this);
        voiceSpin.setBackground(round(KEY, 12, 2, LINE));
        voiceSpin.setPadding(px(8), 0, px(8), 0);
        box.addView(voiceSpin, lp(-1, px(52), 6));
        voiceSpin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int pos, long id) {
                if (!voiceSpinReady || pos >= voiceIds.size()) return;
                String nv = voiceIds.get(pos);
                if (!nv.equals(S.voice)) { S.voice = nv; save(); warmBoard(); }
            }
            @Override public void onNothingSelected(AdapterView<?> a) {}
        });

        slider(box, "Konuşma hızı", 0, 150, Math.round((S.rate - 0.5f) * 100), new Slide() {
            public String set(int v, boolean user) { S.rate = 0.5f + v / 100f; if (user) warmLater(); return String.format(Locale.US, "%.2f×", S.rate); }
        });
        slider(box, "Robot ses tonu (düşük = kalın)", 0, 150, Math.round((S.pitch - 0.5f) * 100), new Slide() {
            public String set(int v, boolean user) { S.pitch = 0.5f + v / 100f; if (user) warmLater(); return S.pitch < 0.8f ? "kalın" : S.pitch < 1.2f ? "orta" : "ince"; }
        });
        slider(box, "Robot efekti gücü", 0, 100, Math.round(S.amount * 100), new Slide() {
            public String set(int v, boolean user) { S.amount = v / 100f; return v == 0 ? "kapalı" : "%" + v; }
        });
        slider(box, "Robot perdesi", 0, 100, Math.round(S.tone * 100), new Slide() {
            public String set(int v, boolean user) { S.tone = v / 100f; return v < 34 ? "derin" : v < 67 ? "orta" : "tiz"; }
        });

        CheckBox beep = check("Konuşmadan önce “bip-bop” sesi", S.beep);
        beep.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { S.beep = c; save(); }
        });
        box.addView(beep, lp(-1, px(48), 10));
        CheckBox echo = check("Uzay yankısı", S.echo);
        echo.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { S.echo = c; save(); }
        });
        box.addView(echo, lp(-1, px(48), 0));

        LinearLayout r1 = row();
        Button test = button("Sesi dene", BLUE, Color.WHITE);
        r1.addView(test, new LinearLayout.LayoutParams(0, px(50), 1));
        Button share = button("Kaydet / paylaş", KEY, INK);
        share.setBackground(ripple(KEY, 14, 2, LINE));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, px(50), 1);
        sp.leftMargin = px(8);
        r1.addView(share, sp);
        box.addView(r1, lp(-1, -2, 14));

        Button dl = button("Türkçe ses paketini indir", KEY, INK);
        dl.setBackground(ripple(KEY, 14, 2, LINE));
        box.addView(dl, lp(-1, px(50), 8));
        Button ttsSet = button("Telefonun ses motoru ayarları", KEY, INK);
        ttsSet.setBackground(ripple(KEY, 14, 2, LINE));
        box.addView(ttsSet, lp(-1, px(50), 8));
        box.addView(label("Güncelleme"), lp(-1, -2, 18));
        updInfo = text("Sürüm " + myVersionName() + ", içerik " + contentVersion + ".", 14, SOFT, false);
        box.addView(updInfo, lp(-1, -2, 4));
        Button chk = button("Güncellemeleri denetle", KEY, INK);
        chk.setBackground(ripple(KEY, 14, 2, LINE));
        box.addView(chk, lp(-1, px(50), 8));
        chk.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { checkUpdates(true); } });

        Button reset = button("Örnek düğmelere dön", KEY, RED);
        reset.setBackground(ripple(KEY, 14, 2, LINE));
        box.addView(reset, lp(-1, px(50), 8));

        test.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            say(mode == 0 ? "Bip bop. Ben bir robotum. Türkçe konuşabiliyorum: çğıöşü. Ses testi tamam." : fill("Merhaba {ad}! Sesim nasıl, beğendin mi?"));
        } });
        share.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            String t = input.getText().toString().trim();
            if (t.length() == 0) { toast("Önce kutuya bir cümle yazın, ya da bir düğmeye uzun basıp “Paylaş”ı seçin."); return; }
            saveAudio(t);
        } });
        dl.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { installVoiceData(); } });
        ttsSet.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openTtsSettings(); } });
        reset.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Örnek düğmelere dön")
                .setMessage("“Düğmelerim” bölümündeki tüm sayfalar ve düğmeler silinip örnekler geri yüklenecek. Emin misiniz?")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Evet, sıfırla", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { defaults(); board = 0; save(); renderBoards(); renderPads(); warmBoard(); }
                }).show();
        } });
    }

    interface Slide { String set(int v, boolean user); }

    void slider(LinearLayout box, String name, final int min, int max, int value, final Slide s) {
        LinearLayout r = row();
        TextView l = label(name);
        r.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        final TextView val = text("", 15, SOFT, false);
        r.addView(val);
        box.addView(r, lp(-1, -2, 14));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, value - min)));
        sb.setProgressTintList(ColorStateList.valueOf(BLUE));
        sb.setThumbTintList(ColorStateList.valueOf(BLUE));
        sb.setPadding(px(12), px(10), px(12), px(10));
        val.setText(s.set(sb.getProgress() + min, false));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { val.setText(s.set(p + min, user)); }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) { save(); }
        });
        box.addView(sb, lp(-1, px(44), 0));
    }

    void renderAll() { renderMode(); renderFx(); renderTabs(); renderTalk(); renderStories(); renderPlayer(); renderSongs(); renderSounds(); renderBoards(); renderPads(); renderHistory(); }

    void renderMode() {
        modeRow.removeAllViews();
        for (int i = 0; i < MODES.length; i++) {
            final int k = i;
            Button b = chip(MODES[i], i == mode);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(48), 1);
            if (i > 0) l.leftMargin = px(8);
            b.setLayoutParams(l);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                mode = k; save(); renderMode(); warmBoard();
                say(fill(MODE_HI[k]));
            } });
            modeRow.addView(b);
        }
        fxHeading.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        fxScroll.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        face.setPink(mode == 1 || mode == 3);
    }

    void renderCols() {
        colsRow.removeAllViews();
        for (int n = 2; n <= 5; n++) {
            final int k = n;
            Button b = chip(String.valueOf(n), n == cols);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(46), 1);
            if (n > 2) l.leftMargin = px(8);
            b.setLayoutParams(l);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                cols = k; save(); renderCols(); renderTalk(); renderPads();
            } });
            colsRow.addView(b);
        }
    }

    static final String[] TABS = {"Sohbet", "Hikaye", "Şarkı", "Sesler", "Benim"};

    void renderTabs() {
        tabRow.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            boolean on = i == tab;
            Button b = button(TABS[i], on ? KEY : LINE, INK);
            b.setBackground(ripple(on ? KEY : LINE, 14, 0, 0));
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setPadding(px(2), 0, px(2), 0);
            b.setSingleLine(true);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { tab = k; save(); renderTabs(); } });
            tabRow.addView(b, new LinearLayout.LayoutParams(0, px(46), 1));
        }
        talkBox.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        storyBox.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        songBox.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        soundBox.setVisibility(tab == 3 ? View.VISIBLE : View.GONE);
        mineBox.setVisibility(tab == 4 ? View.VISIBLE : View.GONE);
    }

    String fill(String t) { return t.replace("{ad}", childName.length() > 0 ? childName : "dostum"); }

    interface PadAction { void tap(int i); void hold(int i); }

    /** Düğmeleri seçilen sütun sayısına göre satırlara dizer. */
    void grid(LinearLayout box, List<String> items, final PadAction act) { grid(box, items, null, act); }

    void grid(LinearLayout box, List<String> items, int[] colors, final PadAction act) {
        int sp = cols <= 2 ? 17 : cols == 3 ? 15 : cols == 4 ? 14 : 13;
        int minH = cols <= 2 ? 76 : cols == 3 ? 68 : cols == 4 ? 62 : 58;
        int pad = cols <= 2 ? 14 : cols == 3 ? 10 : 7;
        int gap = cols >= 4 ? 6 : 8;
        LinearLayout r = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) { r = row(); r.setGravity(Gravity.FILL_VERTICAL); box.addView(r, lp(-1, -2, i == 0 ? 0 : gap)); }
            final int k = i;
            Button b = button(items.get(i), KEY, INK);
            int bg = colors != null && i < colors.length ? colors[i] : KEY;
            b.setBackground(ripple(bg, cols >= 4 ? 12 : 16, 2, LINE));
            b.setElevation(px(2));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            if (colors != null) { b.setTypeface(Typeface.DEFAULT_BOLD); b.setGravity(Gravity.CENTER); }
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setPadding(px(pad), px(8), px(pad), px(8));
            b.setMinHeight(px(minH));
            b.setMinimumHeight(px(minH));
            b.setMinWidth(0); b.setMinimumWidth(0);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                act.tap(k);
            } });
            b.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { act.hold(k); return true; } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % cols != 0) l.leftMargin = px(gap);
            r.addView(b, l);
        }
        int rest = items.size() % cols;
        if (rest != 0 && r != null) for (int j = rest; j < cols; j++) {
            View sp2 = new View(this);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, 1, 1);
            l.leftMargin = px(gap);
            r.addView(sp2, l);
        }
    }

    void renderTalk() {
        talkBox.removeAllViews();
        for (int g = 0; g < talkHeads.size(); g++) {
            TextView h = text(talkHeads.get(g), 17, SOFT, true);
            talkBox.addView(h, lp(-1, -2, g == 0 ? 6 : 16));
            final ArrayList<String> l = new ArrayList<String>();
            for (String t : talkItems.get(g)) l.add(fill(t));
            final boolean creature = "yaratik".equals(g < talkVoice.size() ? talkVoice.get(g) : "");
            if (creature) {
                Button rnd2 = button("Yaratık dilinde rastgele konuş", BLUE, Color.WHITE);
                rnd2.setTypeface(Typeface.DEFAULT_BOLD);
                talkBox.addView(rnd2, lp(-1, px(50), 8));
                rnd2.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sayAs(3, gibberish()); } });
            }
            LinearLayout gb = col();
            talkBox.addView(gb, lp(-1, -2, 8));
            grid(gb, l, new PadAction() {
                public void tap(int i) { if (creature) sayAs(3, l.get(i)); else say(l.get(i)); }
                public void hold(final int i) {
                    new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Light_Dialog_Alert)
                        .setTitle(l.get(i))
                        .setItems(new String[]{"Düğmelerime ekle", "Kutuya al"}, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                if (w == 0) { boards.get(board).add(l.get(i)); save(); renderPads(); toast("“" + boardNames.get(board) + "” sayfasına eklendi."); }
                                else { input.setText(l.get(i)); input.setSelection(l.get(i).length()); }
                            }
                        }).show();
                }
            });
        }
    }

    /* ================= hikayeler ================= */

    void buildPlayer(LinearLayout box) {
        player = col();
        player.setBackground(round(KEY, 20, 2, BLUE));
        player.setPadding(px(14), px(12), px(14), px(14));
        stTitleV = text("", 20, INK, true);
        player.addView(stTitleV);
        prog = row();
        prog.setBackground(round(LINE, 4, 0, 0));
        progFill = new View(this);
        progFill.setBackground(round(BLUE, 4, 0, 0));
        progRest = new View(this);
        prog.addView(progFill, new LinearLayout.LayoutParams(0, -1, 0));
        prog.addView(progRest, new LinearLayout.LayoutParams(0, -1, 1));
        player.addView(prog, lp(-1, px(8), 8));
        stLineV = text("", 21, INK, false);
        stLineV.setMinLines(2);
        stLineV.setLineSpacing(0, 1.15f);
        player.addView(stLineV, lp(-1, -2, 10));
        LinearLayout r = row();
        stPlay = button("Oku", BLUE, Color.WHITE);
        stPlay.setTypeface(Typeface.DEFAULT_BOLD);
        r.addView(stPlay, new LinearLayout.LayoutParams(0, px(50), 1.4f));
        String[] names = {"Geri", "İleri", "Baştan"};
        Button[] bs = new Button[3];
        for (int i = 0; i < 3; i++) {
            bs[i] = button(names[i], KEY, INK);
            bs[i].setBackground(ripple(KEY, 14, 2, LINE));
            bs[i].setPadding(px(4), 0, px(4), 0);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(50), 1);
            l.leftMargin = px(6);
            r.addView(bs[i], l);
        }
        player.addView(r, lp(-1, -2, 12));
        player.setVisibility(View.GONE);
        box.addView(player, lp(-1, -2, 6));

        stPlay.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            if (story < 0) return;
            if (storyOn) { storyOn = false; speaker.stop(); renderPlayer(); return; }
            if (fin) { idx = 0; fin = false; }
            storyOn = true; speakLine();
        } });
        bs[0].setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { jump(idx - 1); } });
        bs[1].setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { jump(idx + 1); } });
        bs[2].setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { jump(0); storyOn = true; speakLine(); } });
    }

    void jump(int to) {
        if (story < 0) return;
        boolean was = storyOn;
        storyOn = false; speaker.stop();
        fin = false;
        idx = Math.max(0, Math.min(stLines.get(story).length - 1, to));
        renderPlayer();
        if (was) { storyOn = true; speakLine(); }
    }

    void renderStories() {
        storyGrid.removeAllViews();
        LinearLayout r = null;
        for (int i = 0; i < stTitles.size(); i++) {
            if (i % 2 == 0) { r = row(); r.setGravity(Gravity.FILL_VERTICAL); storyGrid.addView(r, lp(-1, -2, i == 0 ? 6 : 8)); }
            final int k = i;
            boolean on = i == story;
            Button b = button("", KEY, INK);
            b.setText(Html.fromHtml("<b><big>" + TextUtils.htmlEncode(stTitles.get(i)) + "</big></b><br><font color='#6B625B'>"
                    + TextUtils.htmlEncode(stDescs.get(i)) + " · " + stLines.get(i).length + " cümle</font>"));
            b.setBackground(ripple(KEY, 16, 2, on ? BLUE : LINE));
            b.setElevation(px(2));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setGravity(Gravity.TOP | Gravity.START);
            b.setPadding(px(12), px(10), px(12), px(10));
            b.setMinHeight(px(84)); b.setMinimumHeight(px(84));
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openStory(k); } });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i % 2 == 1) l.leftMargin = px(8);
            r.addView(b, l);
        }
        if (stTitles.size() % 2 == 1 && r != null) {
            View sp = new View(this);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, 1, 1);
            l.leftMargin = px(8);
            r.addView(sp, l);
        }
    }

    void renderPlayer() {
        if (story < 0) { player.setVisibility(View.GONE); return; }
        String[] ls = stLines.get(story);
        player.setVisibility(View.VISIBLE);
        stTitleV.setText(stTitles.get(story));
        stLineV.setText(ls[Math.min(idx, ls.length - 1)]);
        float done = fin ? ls.length : idx;
        ((LinearLayout.LayoutParams) progFill.getLayoutParams()).weight = done;
        ((LinearLayout.LayoutParams) progRest.getLayoutParams()).weight = ls.length - done;
        prog.requestLayout();
        stPlay.setText(storyOn ? "Duraklat" : fin ? "Tekrar oku" : "Oku");
    }

    void openStory(int i) {
        storyOn = false; speaker.stop();
        story = i; idx = 0; fin = false;
        renderStories();
        storyOn = true;
        speakLine();
        player.post(new Runnable() { @Override public void run() {
            ScrollView s2 = findScroll(player);
            if (s2 == null) return;
            int y = 0;
            View v = player;
            while (v != null && v != s2) { y += v.getTop(); v = v.getParent() instanceof View ? (View) v.getParent() : null; }
            s2.smoothScrollTo(0, Math.max(0, y - px(12)));
        } });
    }

    ScrollView findScroll(View v) {
        android.view.ViewParent p = v.getParent();
        while (p != null && !(p instanceof ScrollView)) p = p.getParent();
        return (ScrollView) p;
    }

    void speakLine() {
        if (story < 0) return;
        stopSong();
        String[] ls = stLines.get(story);
        renderPlayer();
        said.setText(stTitles.get(story));
        said.setTextColor(INK);
        chain.clear();
        lead();
        speaker.speak(ls[idx], eff(idx == 0));
        if (idx + 1 < ls.length) speaker.warm(ls[idx + 1], eff(false));
    }

    @Override public void onDone() {
        if (!chain.isEmpty()) {
            final Runnable r = chain.remove(0);
            player.postDelayed(r, 250);
            return;
        }
        if (!storyOn || story < 0) return;
        String[] ls = stLines.get(story);
        if (idx < ls.length - 1) {
            idx++;
            renderPlayer();
            player.postDelayed(new Runnable() { @Override public void run() { if (storyOn) speakLine(); } }, 350);
        } else {
            storyOn = false; fin = true;
            renderPlayer();
            said.setText("Hikaye bitti. Bir tane daha?");
            if (autoNext && story + 1 < stTitles.size()) {
                final int nx = story + 1;
                player.postDelayed(new Runnable() { @Override public void run() { if (!storyOn && fin && autoNext) openStory(nx); } }, 2000);
            }
        }
    }

    /** Seçilen ses türüne göre konuşma ayarları. */
    RobotSpeaker.Settings eff(boolean beepOk) {
        RobotSpeaker.Settings e = new RobotSpeaker.Settings();
        e.voice = S.voice; e.rate = S.rate; e.pitch = S.pitch; e.amount = S.amount; e.tone = S.tone;
        e.fx = S.fx; e.beep = S.beep && beepOk; e.echo = S.echo;
        int m = forceMode >= 0 ? forceMode : mode;
        if (m == 1) { e.fx = RobotFx.NONE; e.pitch = incePitch; e.beep = false; e.echo = false; }
        else if (m == 2) { e.fx = RobotFx.NONE; e.pitch = 1.0f; e.beep = false; e.echo = false; }
        else if (m == 3) {
            e.fx = RobotFx.NONE; e.beep = false; e.echo = false;
            e.pitch = Math.min(2.0f, incePitch + 0.15f);
            e.shift = 1.3f;
            e.rate = Math.max(0.45f, S.rate * 1.05f / 1.3f);
        }
        return e;
    }

    void loadContent() {
        String asset = null, saved = null;
        try { asset = new String(readStream(getAssets().open("content.json")), "UTF-8"); } catch (Exception ignored) {}
        try {
            File f = new File(getFilesDir(), "content.json");
            if (f.exists()) saved = new String(readStream(new java.io.FileInputStream(f)), "UTF-8");
        } catch (Exception ignored) {}
        int av = -1, sv = -1;
        try { if (asset != null) av = Updater.validateContent(asset); } catch (Exception ignored) {}
        try { if (saved != null) sv = Updater.validateContent(saved); } catch (Exception ignored) {}
        if (!(sv > av && parseContent(saved))) parseContent(asset);
    }

    static byte[] readStream(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        } finally { in.close(); }
    }

    boolean parseContent(String js) {
        talkHeads.clear(); talkItems.clear(); talkVoice.clear(); stTitles.clear(); stDescs.clear(); stLines.clear();
        sndHeads.clear(); sndQuiz.clear(); sndItems.clear(); songs.clear(); songIntro.clear();
        if (js == null) return false;
        try {
            JSONObject o = new JSONObject(js);
            contentVersion = o.optInt("version", 0);
            JSONArray t = o.getJSONArray("talk");
            for (int i = 0; i < t.length(); i++) {
                JSONObject g = t.getJSONObject(i);
                talkHeads.add(g.getString("h"));
                talkVoice.add(g.optString("voice", ""));
                JSONArray it = g.getJSONArray("items");
                String[] a = new String[it.length()];
                for (int j = 0; j < a.length; j++) a[j] = it.getString(j);
                talkItems.add(a);
            }
            JSONArray st = o.getJSONArray("stories");
            for (int i = 0; i < st.length(); i++) {
                JSONObject x = st.getJSONObject(i);
                stTitles.add(x.getString("t"));
                stDescs.add(x.optString("d", ""));
                JSONArray ls = x.getJSONArray("s");
                String[] a = new String[ls.length()];
                for (int j = 0; j < a.length; j++) a[j] = ls.getString(j);
                stLines.add(a);
            }
            JSONArray sn = o.optJSONArray("sounds");
            if (sn != null) for (int i = 0; i < sn.length(); i++) {
                JSONObject g = sn.getJSONObject(i);
                JSONArray it = g.getJSONArray("items");
                String[][] a = new String[it.length()][];
                for (int j = 0; j < a.length; j++) {
                    JSONObject x = it.getJSONObject(j);
                    a[j] = new String[]{x.getString("n"), x.getString("f"), x.getString("say"), x.optString("c", "#FFFFFF")};
                }
                sndHeads.add(g.getString("h"));
                sndQuiz.add(g.optBoolean("quiz", false));
                sndItems.add(a);
            }
            JSONArray sg = o.optJSONArray("songs");
            if (sg != null) for (int i = 0; i < sg.length(); i++) {
                JSONObject x = sg.getJSONObject(i);
                songs.add(new String[]{x.getString("n"), x.getString("f"), x.optString("c", "#FFFFFF"), x.optString("lyr", "")});
            }
            JSONArray si = o.optJSONArray("songIntro");
            if (si != null) for (int i = 0; i < si.length(); i++) songIntro.add(si.getString(i));
            return true;
        } catch (Exception e) {
            talkHeads.clear(); talkItems.clear(); stTitles.clear(); stDescs.clear(); stLines.clear();
            return false;
        }
    }

    /* ================= şarkılar ================= */

    void renderSongs() {
        songBox.removeAllViews();
        LinearLayout top = row();
        songNow = text(songIdx >= 0 && mp != null ? "♪ " + songs.get(songIdx)[0] : "Bir şarkı seç, robot söylesin!", 17, INK, true);
        top.addView(songNow, new LinearLayout.LayoutParams(0, -2, 1));
        songStop = button("Dur", RED, Color.WHITE);
        songStop.setTypeface(Typeface.DEFAULT_BOLD);
        songStop.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { chain.clear(); speaker.stop(); stopSong(); renderSongs(); } });
        top.addView(songStop, new LinearLayout.LayoutParams(px(90), px(48)));
        top.setGravity(Gravity.CENTER_VERTICAL);
        songBox.addView(top, lp(-1, -2, 4));
        boolean on = mp != null || (songIdx >= 0 && !chain.isEmpty());
        songStop.setEnabled(on);
        songStop.setAlpha(on ? 1f : 0.4f);

        CheckBox in = check(fill("Önce “Hadi {ad}, şarkı söyleyelim!” desin"), songIntroOn);
        in.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { songIntroOn = c; save(); }
        });
        songBox.addView(in, lp(-1, px(46), 4));
        CheckBox nx = check("Şarkı bitince sıradakini söylesin", songNext);
        nx.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { songNext = c; save(); }
        });
        songBox.addView(nx, lp(-1, px(46), 0));

        ArrayList<String> names = new ArrayList<String>();
        int[] colors = new int[songs.size()];
        for (int i = 0; i < songs.size(); i++) {
            names.add("♪ " + songs.get(i)[0]);
            try { colors[i] = Color.parseColor(songs.get(i)[2]); } catch (Exception e) { colors[i] = KEY; }
        }
        LinearLayout gb = col();
        songBox.addView(gb, lp(-1, -2, 10));
        grid(gb, names, colors, new PadAction() {
            public void tap(int i) { startSong(i, songIntroOn); }
            public void hold(int i) { startSong(i, false); }
        });
        if (songs.isEmpty()) songBox.addView(text("Şarkılar yükleniyor…", 15, SOFT, false), lp(-1, -2, 10));

        songLyr = text(songIdx >= 0 && songIdx < songs.size() ? songs.get(songIdx)[3] : "", 18, INK, false);
        songLyr.setLineSpacing(0, 1.25f);
        songLyr.setBackground(round(LINE, 16, 0, 0));
        songLyr.setPadding(px(14), px(12), px(14), px(12));
        songLyr.setVisibility(songLyr.getText().length() > 0 ? View.VISIBLE : View.GONE);
        songBox.addView(songLyr, lp(-1, -2, 12));
        TextView tip = text("Dokununca robot önce seni çağırır, sonra şarkıyı söyler. Uzun basınca hemen başlar. Ezgiler halk ezgisi ya da bu uygulama için yazıldı; sözler bu uygulamaya özel.", 14, SOFT, false);
        songBox.addView(tip, lp(-1, -2, 12));
    }

    void startSong(final int i, boolean intro) {
        if (i < 0 || i >= songs.size()) return;
        storyOn = false; renderPlayer();
        stopSong();
        speaker.stop();
        chain.clear();
        songIdx = i;
        final String[] sg = songs.get(i);
        if (intro) {
            String hi = songIntro.isEmpty() ? "Hadi {ad}, hadi şarkı söyleyelim!" : songIntro.get(rnd.nextInt(songIntro.size()));
            chain.add(new Runnable() { @Override public void run() { if (songIdx == i) playSong(i); } });
            speakPlain(fill(hi) + " " + sg[0] + " şarkısı geliyor!");
        } else playSong(i);
        renderSongs();
    }

    /** Şarkı dosyası: önce indirilmiş olan, sonra uygulamanın içindeki. */
    File songFile(String f) {
        if (!f.matches("[a-z0-9_]{1,30}")) return null;
        File df = new File(new File(getFilesDir(), "songs"), f + ".ogg");
        return df.exists() ? df : null;
    }

    boolean songInAssets(String f) {
        try { getAssets().openFd("songs/" + f + ".ogg").close(); return true; } catch (Exception e) { return false; }
    }

    boolean saveSong(String f, byte[] b) {
        try {
            File dir = new File(getFilesDir(), "songs");
            dir.mkdirs();
            File tmp = new File(dir, f + ".tmp");
            FileOutputStream os = new FileOutputStream(tmp);
            try { os.write(b); } finally { os.close(); }
            return tmp.renameTo(new File(dir, f + ".ogg"));
        } catch (Exception e) { return false; }
    }

    void prefetchSongs(final int i) {
        if (i >= songs.size()) return;
        final String f = songs.get(i)[1];
        if (songFile(f) != null || songInAssets(f)) { prefetchSongs(i + 1); return; }
        Updater.fetchSong(f, new Updater.Result<byte[]>() {
            public void ok(byte[] b) { saveSong(f, b); prefetchSongs(i + 1); }
            public void fail(String m) { prefetchSongs(i + 1); }
        });
    }

    void playSong(final int i) {
        final String[] sg = songs.get(i);
        stopSong();
        songIdx = i;
        File df = songFile(sg[1]);
        if (df == null && !songInAssets(sg[1])) {
            said.setText("“" + sg[0] + "” indiriliyor…");
            said.setTextColor(INK);
            Updater.fetchSong(sg[1], new Updater.Result<byte[]>() {
                public void ok(byte[] b) { if (songIdx == i && saveSong(sg[1], b)) playSong(i); }
                public void fail(String m) { if (songIdx == i) { said.setText("Şarkı indirilemedi: " + m); said.setTextColor(RED); } }
            });
            return;
        }
        android.media.MediaPlayer p = new android.media.MediaPlayer();
        try {
            if (df != null) p.setDataSource(df.getAbsolutePath());
            else {
                android.content.res.AssetFileDescriptor fd = getAssets().openFd("songs/" + sg[1] + ".ogg");
                try { p.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); } finally { fd.close(); }
            }
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            p.prepare();
        } catch (Exception e) {
            p.release();
            if (df != null) df.delete();
            said.setText("Şarkı açılamadı.");
            said.setTextColor(RED);
            return;
        }
        p.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
            @Override public void onCompletion(android.media.MediaPlayer m) {
                stopSong();
                if (songNext && i + 1 < songs.size()) {
                    face.postDelayed(new Runnable() { @Override public void run() { if (mp == null && songIdx == i) startSong(i + 1, false); } }, 1500);
                }
            }
        });
        mp = p;
        said.setText("♪ " + sg[0] + " ♪");
        said.setTextColor(INK);
        face.setTalking(true);
        p.start();
        face.post(mouth);
        renderSongs();
    }

    void stopSong() {
        if (mp == null) return;
        android.media.MediaPlayer p = mp;
        mp = null;
        face.removeCallbacks(mouth);
        try { p.stop(); } catch (Exception ignored) {}
        p.release();
        face.setTalking(false);
        if (songBox != null) renderSongs();
    }

    /* ================= sesler ================= */

    void renderSounds() {
        soundBox.removeAllViews();
        CheckBox sn = check("Sesten sonra robot adını söylesin", sayName);
        sn.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) { sayName = c; save(); }
        });
        soundBox.addView(sn, lp(-1, px(46), 4));

        LinearLayout q = row();
        Button quiz = button("Bilmece: Bu hangi hayvan?", BLUE, Color.WHITE);
        quiz.setTypeface(Typeface.DEFAULT_BOLD);
        q.addView(quiz, new LinearLayout.LayoutParams(0, px(52), 1.6f));
        quizAnswer = button("Cevap", KEY, INK);
        quizAnswer.setBackground(ripple(KEY, 14, 2, LINE));
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(0, px(52), 1);
        ql.leftMargin = px(8);
        q.addView(quizAnswer, ql);
        quizAnswer.setEnabled(quizItem != null);
        quizAnswer.setAlpha(quizItem != null ? 1f : 0.4f);
        soundBox.addView(q, lp(-1, -2, 6));
        quiz.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { quiz(); } });
        quizAnswer.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { answer(); } });

        for (int g = 0; g < sndHeads.size(); g++) {
            TextView h = text(sndHeads.get(g), 17, SOFT, true);
            soundBox.addView(h, lp(-1, -2, 16));
            final String[][] it = sndItems.get(g);
            ArrayList<String> names = new ArrayList<String>();
            int[] colors = new int[it.length];
            for (int i = 0; i < it.length; i++) {
                names.add(it[i][0]);
                try { colors[i] = Color.parseColor(it[i][3]); } catch (Exception e) { colors[i] = KEY; }
            }
            LinearLayout gb = col();
            soundBox.addView(gb, lp(-1, -2, 8));
            grid(gb, names, colors, new PadAction() {
                public void tap(int i) { playAnimal(it[i], sayName ? it[i][2] : null); }
                public void hold(int i) { speakPlain(it[i][2]); }
            });
        }
        if (sndHeads.isEmpty()) soundBox.addView(text("Sesler yükleniyor…", 15, SOFT, false), lp(-1, -2, 10));
        TextView tip = text("Dokununca sesi çıkar. Uzun basınca robot yalnızca adını söyler.", 14, SOFT, false);
        soundBox.addView(tip, lp(-1, -2, 12));
    }

    /** Ses dosyasını bulur: önce indirilmiş olan, sonra uygulamanın içindeki. */
    RobotFx.Pcm sound(String f) {
        if (!f.matches("[a-z0-9_]{1,30}")) return null;
        RobotFx.Pcm p = sndCache.get(f);
        if (p != null) return p;
        byte[] b = null;
        try {
            File df = new File(new File(getFilesDir(), "sounds"), f + ".wav");
            if (df.exists()) b = readStream(new java.io.FileInputStream(df));
        } catch (Exception ignored) {}
        if (b == null) try { b = readStream(getAssets().open("sounds/" + f + ".wav")); } catch (Exception ignored) {}
        if (b == null) return null;
        try { p = RobotFx.readWav(b); } catch (Exception e) { return null; }
        if (p == null || p.data.length == 0) return null;
        sndCache.put(f, p);
        return p;
    }

    boolean saveSound(String f, byte[] b) {
        try {
            File dir = new File(getFilesDir(), "sounds");
            dir.mkdirs();
            FileOutputStream os = new FileOutputStream(new File(dir, f + ".wav"));
            try { os.write(b); } finally { os.close(); }
            sndCache.remove(f);
            return true;
        } catch (Exception e) { return false; }
    }

    /** Yeni içerikte olup telefonda bulunmayan sesleri sırayla indirir. */
    void prefetchSounds(final int g, final int i) {
        if (g >= sndItems.size()) return;
        if (i >= sndItems.get(g).length) { prefetchSounds(g + 1, 0); return; }
        final String f = sndItems.get(g)[i][1];
        if (sound(f) != null) { prefetchSounds(g, i + 1); return; }
        Updater.fetchSound(f, new Updater.Result<byte[]>() {
            public void ok(byte[] b) { saveSound(f, b); prefetchSounds(g, i + 1); }
            public void fail(String m) { prefetchSounds(g, i + 1); }
        });
    }

    void playAnimal(final String[] it, final String after) {
        storyOn = false; renderPlayer();
        stopSong();
        chain.clear();
        final RobotFx.Pcm p = sound(it[1]);
        said.setText(it[0]);
        said.setTextColor(INK);
        if (p == null) {
            said.setText(it[0] + " sesi indiriliyor…");
            Updater.fetchSound(it[1], new Updater.Result<byte[]>() {
                public void ok(byte[] b) { if (saveSound(it[1], b) && sound(it[1]) != null) playAnimal(it, after); }
                public void fail(String m) { speakPlain(it[2]); }
            });
            return;
        }
        if (after != null) chain.add(new Runnable() { @Override public void run() { speakPlain(after); } });
        lead();
        speaker.playPcm(p.data, p.sr);
    }

    /** Bip sesi olmadan konuşur; sıradaki adımları silmez. */
    void speakPlain(String t) {
        said.setText("“" + t + "”");
        said.setTextColor(INK);
        lead();
        speaker.speak(t, eff(false));
    }

    void quiz() {
        ArrayList<String[]> pool = new ArrayList<String[]>();
        for (int g = 0; g < sndItems.size(); g++) if (sndQuiz.get(g)) for (String[] it : sndItems.get(g)) pool.add(it);
        if (pool.isEmpty()) return;
        String[] pick = pool.get(rnd.nextInt(pool.size()));
        if (pool.size() > 1 && quizItem != null) while (pick[1].equals(quizItem[1])) pick = pool.get(rnd.nextInt(pool.size()));
        quizItem = pick;
        quizAnswer.setEnabled(true);
        quizAnswer.setAlpha(1f);
        storyOn = false; renderPlayer();
        stopSong();
        chain.clear();
        final String[] it = pick;
        chain.add(new Runnable() { @Override public void run() { playAnimal(it, null); said.setText("Bu hangi hayvan?"); } });
        speakPlain(fill("Dinle bakalım {ad}! Bu hangi hayvan?"));
    }

    void answer() {
        if (quizItem == null) return;
        String name = quizItem[0].toLowerCase(new Locale("tr", "TR"));
        playAnimal(quizItem, "Bu bir " + name + "! " + quizItem[2] + " Bildin mi?");
    }

    /** Bluetooth hoparlör bağlıysa konuşmanın başına kısa sessizlik ekler. */
    void lead() { if (speaker != null) speaker.leadMs = btLead && bluetoothOut() ? 450 : 0; }

    boolean bluetoothOut() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            if (Build.VERSION.SDK_INT >= 23) {
                for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                    if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true;
                return false;
            }
            return am.isBluetoothA2dpOn();
        } catch (Exception e) { return false; }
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

    void checkUpdates(final boolean manual) {
        if (manual) updInfo.setText("Denetleniyor…");
        Updater.fetchContent(new Updater.Result<String>() {
            public void ok(String js) {
                try {
                    int v = Updater.validateContent(js);
                    if (v > contentVersion) {
                        FileOutputStream os = new FileOutputStream(new File(getFilesDir(), "content.json"));
                        try { os.write(js.getBytes("UTF-8")); } finally { os.close(); }
                        if (!storyOn && parseContent(js)) {
                            story = -1; idx = 0; fin = false;
                            renderTalk(); renderStories(); renderPlayer(); renderSongs(); renderSounds();
                            prefetchSounds(0, 0); prefetchSongs(0);
                            toast("Yeni sohbet cümleleri ve hikayeler geldi.");
                        }
                    }
                } catch (Exception ignored) {}
                checkRelease(manual);
            }
            public void fail(String m) { if (manual) updInfo.setText("Denetlenemedi: " + m); }
        });
    }

    void checkRelease(final boolean manual) {
        Updater.fetchRelease(new Updater.Result<Updater.Release>() {
            public void ok(Updater.Release r) {
                if (r.code > myVersionCode()) {
                    pending = r;
                    updText.setText("Yeni sürüm hazır: " + r.name + (r.notes.length() > 0 ? "\n" + r.notes : ""));
                    updBanner.setVisibility(View.VISIBLE);
                    updInfo.setText("Yeni sürüm " + r.name + " bulundu. Yukarıdaki “Güncelle”ye basın.");
                } else {
                    pending = null;
                    updBanner.setVisibility(View.GONE);
                    updInfo.setText("Uygulama güncel. Sürüm " + myVersionName() + ", içerik " + contentVersion + ".");
                }
            }
            public void fail(String m) { if (manual) updInfo.setText("Denetlenemedi: " + m); }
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
                .setMessage("Android, Robot Ses'in kendi güncellemesini kurabilmesi için izin istiyor. Açılan ekranda “Bu kaynaktan izin ver”i açın, sonra geri dönüp yine “Güncelle”ye basın.")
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

    void renderFx() {
        fxRow.removeAllViews();
        for (int i = 1; i < RobotFx.NAMES.length; i++) fxRow.addView(fxChip(i));
        fxRow.addView(fxChip(0));
    }

    View fxChip(final int i) {
        boolean on = S.fx == i;
        Button b = chip(RobotFx.NAMES[i], on);
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            S.fx = i; save(); renderFx();
            String t = input.getText().toString().trim();
            say(t.length() > 0 ? t : "Bu ses: " + RobotFx.NAMES[i] + ".");
        } });
        return b;
    }

    void renderBoards() {
        boardRow.removeAllViews();
        for (int i = 0; i < boardNames.size(); i++) {
            final int k = i;
            Button b = chip(boardNames.get(i) + "  " + boards.get(i).size(), i == board);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { board = k; save(); renderBoards(); renderPads(); warmBoard(); } });
            b.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { boardMenu(k); return true; } });
            boardRow.addView(b);
        }
        Button add = chip("+ Sayfa", false);
        add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { boardDialog(-1); } });
        boardRow.addView(add);
    }

    void renderPads() {
        padGrid.removeAllViews();
        final ArrayList<String> pads = boards.get(board);
        grid(padGrid, pads, new PadAction() {
            public void tap(int i) { say(pads.get(i)); }
            public void hold(int i) { padMenu(i); }
        });
        if (pads.isEmpty()) {
            TextView e = text("Bu sayfada düğme yok. Kutuya bir cümle yazıp “+ Düğme”ye basın.", 15, SOFT, false);
            e.setPadding(px(4), px(10), px(4), px(10));
            padGrid.addView(e);
        }
        renderBoardsCount();
    }

    void renderBoardsCount() {
        for (int i = 0; i < boardRow.getChildCount() - 1 && i < boardNames.size(); i++)
            ((Button) boardRow.getChildAt(i)).setText(boardNames.get(i) + "  " + boards.get(i).size());
    }

    void renderHistory() {
        historyRow.removeAllViews();
        historyScroll.setVisibility(history.isEmpty() ? View.GONE : View.VISIBLE);
        for (final String h : history) {
            Button b = chip("↺ " + (h.length() > 28 ? h.substring(0, 27) + "…" : h), false);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { say(h); } });
            b.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) {
                input.setText(h); input.setSelection(h.length()); return true; } });
            historyRow.addView(b);
        }
    }

    /* ================= menüler ================= */

    void padMenu(final int k) {
        final ArrayList<String> pads = boards.get(board);
        final String t = pads.get(k);
        String[] items = {"Düzenle", "Kutuya al", "Yukarı taşı", "Aşağı taşı", "Başka sayfaya taşı", "Ses dosyası olarak kaydet / paylaş", "Sil"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle(t)
            .setItems(items, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    switch (w) {
                        case 0: editDialog("Düğmeyi düzenle", t, k); break;
                        case 1: input.setText(t); input.setSelection(t.length()); break;
                        case 2: if (k > 0) { pads.remove(k); pads.add(k - 1, t); } break;
                        case 3: if (k < pads.size() - 1) { pads.remove(k); pads.add(k + 1, t); } break;
                        case 4: moveDialog(k); break;
                        case 5: saveAudio(t); break;
                        case 6: pads.remove(k); toast("Silindi"); break;
                    }
                    save(); renderPads();
                }
            }).show();
    }

    void moveDialog(final int k) {
        final ArrayList<Integer> idx = new ArrayList<Integer>();
        ArrayList<String> names = new ArrayList<String>();
        for (int i = 0; i < boardNames.size(); i++) if (i != board) { idx.add(i); names.add(boardNames.get(i)); }
        if (idx.isEmpty()) { toast("Önce “+ Sayfa” ile yeni bir sayfa ekleyin."); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("Hangi sayfaya?")
            .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    String t = boards.get(board).remove(k);
                    boards.get(idx.get(w)).add(t);
                    save(); renderPads();
                }
            }).show();
    }

    void editDialog(String title, String text, final int k) {
        final EditText e = new EditText(this);
        e.setText(text);
        e.setSelection(text.length());
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout w = col();
        w.setPadding(px(20), px(8), px(20), 0);
        w.addView(e);
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle(title)
            .setView(w)
            .setNegativeButton("Vazgeç", null)
            .setNeutralButton("Dinle", null)
            .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface di, int wh) {
                    String t = e.getText().toString().trim();
                    if (t.length() == 0) return;
                    if (k < 0) boards.get(board).add(t); else boards.get(board).set(k, t);
                    save(); renderPads(); speaker.warm(t, eff(true));
                }
            }).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface di) {
                ((AlertDialog) di).getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { say(e.getText().toString()); }
                });
            }
        });
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
    }

    void boardMenu(final int k) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle(boardNames.get(k))
            .setItems(new String[]{"Yeniden adlandır", "Sayfayı sil"}, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    if (w == 0) boardDialog(k);
                    else {
                        if (boardNames.size() <= 1) { toast("Son sayfa silinemez."); return; }
                        boardNames.remove(k); boards.remove(k);
                        if (board >= boardNames.size()) board = boardNames.size() - 1;
                        save(); renderBoards(); renderPads();
                    }
                }
            }).show();
    }

    void boardDialog(final int k) {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(k >= 0 ? boardNames.get(k) : "");
        e.setHint("Sayfa adı");
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        LinearLayout w = col();
        w.setPadding(px(20), px(8), px(20), 0);
        w.addView(e);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle(k >= 0 ? "Sayfayı yeniden adlandır" : "Yeni sayfa")
            .setView(w)
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int wh) {
                    String t = e.getText().toString().trim();
                    if (t.length() == 0) return;
                    if (k >= 0) boardNames.set(k, t);
                    else { boardNames.add(t); boards.add(new ArrayList<String>()); board = boardNames.size() - 1; }
                    save(); renderBoards(); renderPads();
                }
            }).show();
    }

    /* ================= konuşma ================= */

    void speakInput() {
        String t = input.getText().toString().trim();
        if (t.length() == 0) { toast("Önce bir cümle yazın."); return; }
        history.remove(t);
        history.add(0, t);
        while (history.size() > 15) history.remove(history.size() - 1);
        save();
        renderHistory();
        say(t);
    }

    void say(String t) {
        t = t.trim();
        if (t.length() == 0) return;
        said.setText("“" + t + "”");
        said.setTextColor(INK);
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) toast("Medya sesi kapalı. Ses tuşuyla açın.");
        int st = speaker.state();
        if (st == RobotSpeaker.ST_LOADING) { toast("Ses motoru hâlâ açılıyor, bir saniye…"); }
        if (storyOn) { storyOn = false; renderPlayer(); }
        stopSong();
        chain.clear();
        lead();
        speaker.speak(t, eff(true));
    }

    /** Bir cümleyi seçili sesten bağımsız olarak verilen ses türüyle söyler. */
    void sayAs(int m, String t) {
        forceMode = m;
        try { say(t); } finally { forceMode = -1; }
    }

    static final String[] SYL = {"bi", "bu", "la", "lo", "pa", "pam", "ba", "ti", "ki", "mu", "po", "ya", "be", "lu", "ni", "ko", "ta", "ri", "mi", "pu", "zu", "gu"};
    static final String[] JOY = {" Hihihi!", " Yupii!", " Uuuh!", " Hihi!", ""};

    /** Minik yaratığın uydurma dilinde rastgele bir söz. */
    String gibberish() {
        StringBuilder b = new StringBuilder();
        int words = 3 + rnd.nextInt(3);
        for (int w = 0; w < words; w++) {
            int sy = 1 + rnd.nextInt(2);
            String word = "";
            for (int k = 0; k < sy; k++) word += SYL[rnd.nextInt(SYL.length)];
            if (rnd.nextInt(4) == 0) word = word + word.substring(Math.max(0, word.length() - 2));
            if (w == 0) word = word.substring(0, 1).toUpperCase(new Locale("tr", "TR")) + word.substring(1);
            b.append(word).append(w == words - 1 ? "!" : rnd.nextInt(3) == 0 ? ", " : " ");
        }
        b.append(JOY[rnd.nextInt(JOY.length)]);
        return b.toString();
    }

    void saveAudio(String t) {
        toast("Ses dosyası hazırlanıyor…");
        speaker.save(t, eff(true));
    }

    boolean warmPending = false;
    void warmLater() {
        if (warmPending) return;
        warmPending = true;
        padGrid.postDelayed(new Runnable() { @Override public void run() { warmPending = false; save(); warmBoard(); } }, 1200);
    }

    void warmBoard() {
        if (speaker == null) return;
        ArrayList<String> pads = boards.get(board);
        RobotSpeaker.Settings e = eff(true);
        if (tab == 0 && !talkItems.isEmpty()) for (String t : talkItems.get(0)) speaker.warm(fill(t), e);
        for (int i = 0; i < pads.size() && i < 12; i++) speaker.warm(pads.get(i), e);
    }

    /* ================= RobotSpeaker.Listener ================= */

    @Override public void onState(int state, String message) {
        if (state == RobotSpeaker.ST_READY) {
            banner.setVisibility(View.GONE);
            said.setText("Hazır. Bir düğmeye dokunun.");
            fillVoices();
            warmBoard();
        } else if (state == RobotSpeaker.ST_LOADING) {
            said.setText(message);
        } else {
            fillVoices();
            banner.setVisibility(View.VISIBLE);
            bannerText.setText(message);
            said.setText(state == RobotSpeaker.ST_NO_DATA ? "Deneyebilirsiniz; ses gelmezse paketi indirin." : "Ses motoru hazır değil.");
            if (state == RobotSpeaker.ST_NO_TURKISH && !speaker.hasGoogle() || state == RobotSpeaker.ST_FAIL) {
                bannerBtn.setText("Google ses motorunu yükle");
                bannerBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openStore(RobotSpeaker.GOOGLE_TTS); } });
            } else {
                bannerBtn.setText("Türkçe ses paketini indir");
                bannerBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { installVoiceData(); } });
            }
            if (state == RobotSpeaker.ST_NO_DATA) warmBoard();
        }
    }

    void fillVoices() {
        voiceSpinReady = false;
        voiceIds.clear();
        ArrayList<String> labels = new ArrayList<String>();
        voiceIds.add("");
        labels.add("Otomatik (en iyi Türkçe ses)");
        int n = 0, sel = 0;
        for (Voice v : speaker.voices()) {
            n++;
            boolean net = v.isNetworkConnectionRequired();
            boolean missing = v.getFeatures() != null && v.getFeatures().contains("notInstalled");
            String g = v.getName().toLowerCase(Locale.US);
            String kind = g.contains("female") ? "kadın" : g.contains("male") ? "erkek" : "";
            labels.add("Türkçe ses " + n + (kind.length() > 0 ? " (" + kind + ")" : "") + (net ? " · internet" : " · telefonda") + (missing ? " · indirilmemiş" : ""));
            voiceIds.add(v.getName());
            if (v.getName().equals(S.voice)) sel = n;
        }
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        voiceSpin.setAdapter(ad);
        voiceSpin.setSelection(sel);
        voiceSpin.post(new Runnable() { @Override public void run() { voiceSpinReady = true; } });
    }

    @Override public void onPlaying(boolean playing) { face.setTalking(playing); }

    @Override public void onBusy(boolean busy) { face.setBusy(busy); }

    @Override public void onLevel(float level) { face.setLevel(level); }

    @Override public void onError(String message) {
        face.setBusy(false);
        if (storyOn) { storyOn = false; renderPlayer(); }
        said.setText(message);
        said.setTextColor(RED);
    }

    @Override public void onSaved(byte[] wav, String text) {
        try {
            String name = "robot-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".wav";
            Uri uri;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav");
                cv.put("relative_path", Environment.DIRECTORY_MUSIC + "/RobotSes");
                cv.put(MediaStore.MediaColumns.TITLE, text.length() > 60 ? text.substring(0, 60) : text);
                ContentResolver cr = getContentResolver();
                uri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new Exception("kayıt yeri açılamadı");
                OutputStream os = cr.openOutputStream(uri);
                try { os.write(wav); } finally { os.close(); }
                toast("Kaydedildi: Müzik / RobotSes / " + name);
            } else {
                File dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
                if (dir == null) dir = getFilesDir();
                dir.mkdirs();
                File f = new File(dir, name);
                FileOutputStream os = new FileOutputStream(f);
                try { os.write(wav); } finally { os.close(); }
                StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
                uri = Uri.fromFile(f);
                toast("Kaydedildi: " + f.getAbsolutePath());
            }
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("audio/x-wav");
            s.putExtra(Intent.EXTRA_STREAM, uri);
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, "Robot sesini paylaş"));
        } catch (Exception e) {
            toast("Kaydedilemedi: " + e.getMessage());
        }
    }

    /* ================= dış ekranlar ================= */

    void installVoiceData() {
        try {
            Intent i = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
            if (speaker.hasGoogle()) i.setPackage(RobotSpeaker.GOOGLE_TTS);
            startActivity(i);
            toast("Listeden Türkçe'yi seçip indirin, sonra uygulamaya geri dönün.");
        } catch (Exception e) { openTtsSettings(); }
    }

    void openTtsSettings() {
        try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
        catch (Exception e) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    void openStore(String pkg) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg))); }
        catch (Exception e) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg))); } catch (Exception ignored) {}
        }
    }

    /* ================= kayıt ================= */

    void defaults() {
        boardNames.clear(); boards.clear();
        for (String[] b : DEFAULT_BOARDS) {
            boardNames.add(b[0]);
            ArrayList<String> l = new ArrayList<String>();
            for (int i = 1; i < b.length; i++) l.add(b[i]);
            boards.add(l);
        }
    }

    void load() {
        try {
            String js = prefs.getString("state", null);
            if (js == null) { defaults(); return; }
            JSONObject o = new JSONObject(js);
            JSONArray bs = o.getJSONArray("boards");
            for (int i = 0; i < bs.length(); i++) {
                JSONObject b = bs.getJSONObject(i);
                boardNames.add(b.getString("name"));
                ArrayList<String> l = new ArrayList<String>();
                JSONArray p = b.getJSONArray("pads");
                for (int j = 0; j < p.length(); j++) l.add(p.getString(j));
                boards.add(l);
            }
            if (boardNames.isEmpty()) defaults();
            board = Math.max(0, Math.min(boardNames.size() - 1, o.optInt("board", 0)));
            JSONArray h = o.optJSONArray("history");
            if (h != null) for (int i = 0; i < h.length(); i++) history.add(h.getString(i));
            S.voice = o.optString("voice", "");
            S.rate = clampF((float) o.optDouble("rate", S.rate), 0.5f, 2f, S.rate);
            S.pitch = clampF((float) o.optDouble("pitch", S.pitch), 0.5f, 2f, S.pitch);
            S.amount = clampF((float) o.optDouble("amount", S.amount), 0f, 1f, S.amount);
            S.tone = clampF((float) o.optDouble("tone", S.tone), 0f, 1f, S.tone);
            S.fx = Math.max(0, Math.min(RobotFx.NAMES.length - 1, o.optInt("fx", S.fx)));
            S.beep = o.optBoolean("beep", S.beep);
            S.echo = o.optBoolean("echo", S.echo);
            mode = Math.max(0, Math.min(3, o.optInt("mode", 0)));
            cols = Math.max(2, Math.min(5, o.optInt("cols", 3)));
            if (o.has("tab5")) tab = Math.max(0, Math.min(4, o.optInt("tab5", 0)));
            else { int t4 = Math.max(0, Math.min(3, o.optInt("tab4", 0))); tab = t4 >= 2 ? t4 + 1 : t4; }
            songIntroOn = o.optBoolean("songIntro", songIntroOn);
            songNext = o.optBoolean("songNext", songNext);
            sayName = o.optBoolean("sayName", sayName);
            btLead = o.optBoolean("btLead", btLead);
            keepScreen = o.optBoolean("keepScreen", keepScreen);
            autoNext = o.optBoolean("autoNext", autoNext);
            incePitch = Math.max(1.2f, Math.min(2.5f, (float) o.optDouble("incePitch", incePitch)));
            childName = o.optString("name", "");
            if (childName.length() > 30) childName = childName.substring(0, 30);
        } catch (Exception e) {
            boardNames.clear(); boards.clear(); defaults();
        }
    }

    static float clampF(float v, float lo, float hi, float def) { return Float.isNaN(v) ? def : Math.max(lo, Math.min(hi, v)); }

    void save() {
        try {
            JSONObject o = new JSONObject();
            JSONArray bs = new JSONArray();
            for (int i = 0; i < boardNames.size(); i++) {
                JSONObject b = new JSONObject();
                b.put("name", boardNames.get(i));
                JSONArray p = new JSONArray();
                for (String s : boards.get(i)) p.put(s);
                b.put("pads", p);
                bs.put(b);
            }
            o.put("boards", bs);
            o.put("board", board);
            JSONArray h = new JSONArray();
            for (String s : history) h.put(s);
            o.put("history", h);
            o.put("voice", S.voice); o.put("rate", S.rate); o.put("pitch", S.pitch);
            o.put("amount", S.amount); o.put("tone", S.tone); o.put("fx", S.fx);
            o.put("beep", S.beep); o.put("echo", S.echo);
            o.put("mode", mode); o.put("cols", cols); o.put("tab5", tab); o.put("songIntro", songIntroOn); o.put("songNext", songNext); o.put("sayName", sayName); o.put("btLead", btLead); o.put("keepScreen", keepScreen); o.put("autoNext", autoNext); o.put("incePitch", incePitch); o.put("name", childName);
            prefs.edit().putString("state", o.toString()).apply();
        } catch (Exception ignored) {}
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
        if (bold) t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        return t;
    }

    TextView heading(String s) { TextView t = text(s, 21, INK, true); return t; }

    TextView label(String s) { TextView t = text(s, 15, INK, false); t.setTypeface(Typeface.DEFAULT_BOLD); return t; }

    CheckBox check(String s, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        c.setTextColor(INK);
        c.setChecked(on);
        c.setButtonTintList(ColorStateList.valueOf(BLUE));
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
        return new RippleDrawable(ColorStateList.valueOf(0x331F4DFF), round(color, radiusDp, strokeDp, strokeColor), null);
    }

    Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setBackground(ripple(bg, 14, 0, 0));
        b.setPadding(px(16), 0, px(16), 0);
        b.setStateListAnimator(null);
        return b;
    }

    Button chip(String s, boolean on) {
        Button b = button(s, on ? INK : KEY, on ? Color.WHITE : INK);
        b.setBackground(ripple(on ? INK : KEY, 22, on ? 0 : 2, LINE));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, px(44));
        l.rightMargin = px(8);
        b.setLayoutParams(l);
        return b;
    }

}
