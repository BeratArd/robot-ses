package com.robotses.app;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Güncellemeler GitHub deposundan gelir:
 *  - icerik.json      : Pokapu'nun düğmeleri ve cümleleri (APK kurmadan güncellenir)
 *  - pokapu/AD.ogg    : Pokapu'nun ses dosyaları
 *  - update.json      : en yeni APK sürümü, adresi ve SHA-256 özeti
 * Yalnızca aşağıdaki HTTPS adreslerinden indirilir; yönlendirmeler izlenmez.
 */
public final class Updater {

    public static final String BASE = "https://raw.githubusercontent.com/BeratArd/robot-ses/main/";
    static final String ALLOWED_PREFIX = "https://raw.githubusercontent.com/BeratArd/robot-ses/";
    static final int MAX_JSON = 2 * 1024 * 1024, MAX_APK = 30 * 1024 * 1024, MAX_CLIP = 3 * 1024 * 1024;
    static final String NAME_RE = "[a-z0-9_]{1,40}";

    public interface Result<T> { void ok(T value); void fail(String message); }

    public static final class Release {
        public int code; public String name, url, sha256, notes;
    }

    private static final Handler main = new Handler(Looper.getMainLooper());

    /** İçerik dosyasını indirir; geçerli değilse hata verir. */
    public static void fetchContent(final Result<String> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                byte[] b = get(BASE + "icerik.json?t=" + System.currentTimeMillis(), MAX_JSON, null);
                final String js = new String(b, "UTF-8");
                validate(js);
                post(r, js, null);
            } catch (Throwable t) { post(r, null, msg(t)); }
        } }).start();
    }

    /** Depodaki pokapu/AD.ogg dosyasını indirir ve OGG olduğunu denetler. */
    public static void fetchClip(final String name, final Result<byte[]> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                if (!name.matches(NAME_RE)) throw new Exception("geçersiz ses adı");
                byte[] b = get(BASE + "pokapu/" + name + ".ogg", MAX_CLIP, null);
                if (b.length < 64 || b[0] != 'O' || b[1] != 'g' || b[2] != 'g' || b[3] != 'S') throw new Exception("ses dosyası bozuk");
                post(r, b, null);
            } catch (Throwable t) { post(r, null, msg(t)); }
        } }).start();
    }

    /** Sürüm bilgisini indirir. */
    public static void fetchRelease(final Result<Release> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                JSONObject o = new JSONObject(new String(get(BASE + "update.json?t=" + System.currentTimeMillis(), MAX_JSON, null), "UTF-8"));
                Release x = new Release();
                x.code = o.getInt("versionCode");
                x.name = o.optString("versionName", String.valueOf(x.code));
                x.url = o.getString("apk");
                x.sha256 = o.getString("sha256").toLowerCase();
                x.notes = o.optString("notes", "");
                if (x.name.length() > 20) x.name = x.name.substring(0, 20);
                if (x.notes.length() > 400) x.notes = x.notes.substring(0, 400);
                if (!x.url.startsWith(ALLOWED_PREFIX)) throw new Exception("izin verilmeyen adres");
                if (!x.sha256.matches("[0-9a-f]{64}")) throw new Exception("geçersiz özet");
                post(r, x, null);
            } catch (Throwable t) { post(r, null, msg(t)); }
        } }).start();
    }

    /** APK'yı indirir, SHA-256 özetini denetler ve dosyaya yazar. */
    public static void downloadApk(final Release x, final File out, final Result<File> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] b = get(x.url, MAX_APK, md);
                StringBuilder h = new StringBuilder();
                for (byte v : md.digest()) h.append(String.format("%02x", v & 0xff));
                if (!h.toString().equals(x.sha256)) throw new Exception("indirilen dosya doğrulanamadı");
                FileOutputStream os = new FileOutputStream(out);
                try { os.write(b); } finally { os.close(); }
                post(r, out, null);
            } catch (Throwable t) { post(r, null, msg(t)); }
        } }).start();
    }

    /** İçeriğin biçimini ve boyutlarını denetler; sürüm numarasını döndürür. */
    public static int validate(String js) throws Exception {
        JSONObject o = new JSONObject(js);
        int ver = o.getInt("version");
        JSONArray tabs = o.optJSONArray("tabs");
        int nTabs = tabs == null ? 0 : tabs.length();
        if (nTabs > 6) throw new Exception("çok fazla sekme");
        for (int i = 0; i < nTabs; i++) {
            JSONObject t = tabs.getJSONObject(i);
            str(t.getString("h"), 20);
            str(t.optString("e", ""), 8);
            color(t);
        }
        JSONArray secs = o.getJSONArray("sections");
        if (secs.length() > 30) throw new Exception("içerik çok büyük");
        for (int i = 0; i < secs.length(); i++) {
            JSONObject s = secs.getJSONObject(i);
            str(s.getString("h"), 40);
            color(s);
            str(s.optString("next", ""), 30);
            int cols = s.optInt("cols", 0);
            if (cols < 0 || cols > 4) throw new Exception("geçersiz sütun sayısı");
            if (s.has("tab")) {
                int t = s.getInt("tab");
                if (t < 0 || t >= nTabs) throw new Exception("geçersiz sekme");
            }
            items(s.getJSONArray("items"), true);
            str(s.optString("g", ""), 24);
            for (String k : new String[]{"head", "foot"}) {
                JSONArray hf = s.optJSONArray(k);
                if (hf != null && hf.length() > 0) {
                    if (hf.length() > 4) throw new Exception("çok fazla düğme");
                    items(hf, false);
                }
            }
        }
        JSONArray more = o.optJSONArray("more");
        if (more != null) {
            if (more.length() > 6) throw new Exception("çok fazla tepki grubu");
            for (int i = 0; i < more.length(); i++) {
                JSONObject g = more.getJSONObject(i);
                str(g.getString("h"), 40);
                color(g);
                JSONArray it = g.getJSONArray("items");
                if (it.length() > 24) throw new Exception("çok fazla tepki düğmesi");
                items(it, false);
            }
        }
        JSONObject dur = o.optJSONObject("dur");
        if (dur != null) {
            JSONArray names = dur.names();
            if (names != null) {
                if (names.length() > 2000) throw new Exception("içerik çok büyük");
                for (int i = 0; i < names.length(); i++) {
                    if (!names.getString(i).matches(NAME_RE)) throw new Exception("geçersiz ses adı");
                    double d = dur.getDouble(names.getString(i));
                    if (d < 0 || d > 600) throw new Exception("geçersiz süre");
                }
            }
        }
        JSONObject hs = o.optJSONObject("h");
        if (hs != null) {
            JSONArray names = hs.names();
            if (names != null) {
                if (names.length() > 2000) throw new Exception("içerik çok büyük");
                for (int i = 0; i < names.length(); i++) {
                    if (!names.getString(i).matches(NAME_RE)) throw new Exception("geçersiz ses adı");
                    if (!hs.getString(names.getString(i)).matches("[0-9a-f]{12}")) throw new Exception("geçersiz parmak izi");
                }
            }
        }
        JSONObject alt = o.optJSONObject("alt");
        if (alt != null && alt.names() != null) {
            JSONArray names = alt.names();
            if (names.length() > 300) throw new Exception("içerik çok büyük");
            for (int i = 0; i < names.length(); i++) {
                JSONArray v = alt.getJSONArray(names.getString(i));
                if (v.length() == 0 || v.length() > 8) throw new Exception("çok fazla söyleyiş");
                for (int k = 0; k < v.length(); k++) if (!v.getString(k).matches(NAME_RE)) throw new Exception("geçersiz ses adı");
            }
        }
        JSONObject uy = o.optJSONObject("uyku");
        if (uy != null) {
            JSONArray ss = uy.getJSONArray("sesler");
            if (ss.length() == 0 || ss.length() > 5) throw new Exception("geçersiz uyku sesleri");
            for (int i = 0; i < ss.length(); i++) {
                JSONObject x = ss.getJSONObject(i);
                str(x.getString("n"), 20);
                if (!x.getString("f").matches(NAME_RE)) throw new Exception("geçersiz ses adı");
            }
            JSONArray mm = uy.optJSONArray("dk");
            if (mm != null) {
                if (mm.length() == 0 || mm.length() > 5) throw new Exception("geçersiz uyku süresi");
                for (int i = 0; i < mm.length(); i++) { int m = mm.getInt(i); if (m < 1 || m > 120) throw new Exception("geçersiz uyku süresi"); }
            }
            if (uy.has("giris") && !uy.getString("giris").matches(NAME_RE)) throw new Exception("geçersiz ses adı");
            if (uy.has("masal") && !uy.getString("masal").matches(NAME_RE)) throw new Exception("geçersiz etkinlik");
        }
        JSONArray tx = o.optJSONArray("texts");
        if (tx != null) {
            if (tx.length() > 2000) throw new Exception("içerik çok büyük");
            for (int i = 0; i < tx.length(); i++) {
                JSONObject x = tx.getJSONObject(i);
                if (!x.getString("f").matches(NAME_RE)) throw new Exception("geçersiz ses adı");
                str(x.getString("t"), 1200);
            }
        }
        JSONArray ac = o.optJSONArray("acts");
        if (ac != null) {
            if (ac.length() > 40) throw new Exception("çok fazla etkinlik");
            for (int i = 0; i < ac.length(); i++) {
                JSONObject x = ac.getJSONObject(i);
                if (!x.getString("id").matches(NAME_RE)) throw new Exception("geçersiz etkinlik");
                str(x.getString("n"), 40);
                auto(x.getJSONArray("auto"));
            }
        }
        clip(o, "own");
        clip(o, "face");
        JSONArray fl = o.optJSONArray("flow");
        if (fl != null && fl.length() > 30) throw new Exception("akış çok uzun");
        int ft = o.optInt("flowTab", -1);
        if (ft < -1 || ft >= Math.max(nTabs, 0)) throw new Exception("geçersiz sekme");
        JSONObject dock = o.optJSONObject("dock");
        if (dock != null) {
            str(dock.optString("h", ""), 40);
            color(dock);
            JSONArray it = dock.getJSONArray("items");
            if (it.length() > 12) throw new Exception("çok fazla tepki düğmesi");
            items(it, false);
        }
        return ver;
    }

    private static void items(JSONArray it, boolean allowThen) throws Exception {
        if (it.length() == 0 || it.length() > 60) throw new Exception("düğme sayısı geçersiz");
        for (int j = 0; j < it.length(); j++) {
            JSONObject x = it.getJSONObject(j);
            str(x.getString("n"), 40);
            str(x.optString("t", ""), 1200);
            str(x.optString("ask", ""), 60);
            if (!x.getString("f").matches(NAME_RE)) throw new Exception("geçersiz ses adı");
            JSONArray al = x.optJSONArray("alt");
            if (al != null) {
                if (al.length() > 6) throw new Exception("çok fazla söyleyiş");
                for (int k = 0; k < al.length(); k++) if (!al.getString(k).matches(NAME_RE)) throw new Exception("geçersiz ses adı");
            }
            JSONArray au = x.optJSONArray("auto");
            if (au != null) {
                if (!allowThen) throw new Exception("geçersiz program");
                auto(au);
            }
            JSONArray th = x.optJSONArray("then");
            if (th != null) {
                if (!allowThen || th.length() > 6) throw new Exception("geçersiz cevap düğmeleri");
                for (int k = 0; k < th.length(); k++) {
                    JSONObject y = th.getJSONObject(k);
                    str(y.getString("n"), 40);
                    str(y.optString("t", ""), 1200);
                    color(y);
                    if (y.has("then")) throw new Exception("iç içe cevap olamaz");
                    if (!y.getString("f").matches(NAME_RE)) throw new Exception("geçersiz ses adı");
                    if (y.has("auto")) auto(y.getJSONArray("auto"));
                }
            }
        }
    }

    private static void auto(JSONArray au) throws Exception { if (au.length() == 0) throw new Exception("geçersiz program"); auto(au, 0); }

    private static void clip(JSONObject j, String k) throws Exception {
        if (j.has(k) && !j.getString(k).matches(NAME_RE)) throw new Exception("geçersiz ses adı");
    }

    /** Program: ses, bekleme, seçim (o), önceki seçime göre bölüm (by) ya da rastgele bölüm (rnd). */
    private static void auto(JSONArray au, int depth) throws Exception {
        if (au.length() > 800 || depth > 6) throw new Exception("geçersiz program");
        for (int k = 0; k < au.length(); k++) {
            Object st = au.get(k);
            double sec = -1;
            if (st instanceof String) { if (!((String) st).matches(NAME_RE)) throw new Exception("geçersiz ses adı"); continue; }
            if (st instanceof Number) sec = ((Number) st).doubleValue();
            else if (st instanceof JSONObject) {
                JSONObject j = (JSONObject) st;
                if (j.has("bg") && j.getString("bg").length() > 0) clip(j, "bg");
                if (j.has("o")) {
                    JSONArray op = j.getJSONArray("o");
                    if (op.length() < 2 || op.length() > 6) throw new Exception("geçersiz seçim");
                    for (int i = 0; i < op.length(); i++) { str(op.getJSONObject(i).getString("n"), 40); auto(op.getJSONObject(i).getJSONArray("a"), depth + 1); }
                    if (j.has("off")) auto(j.getJSONArray("off"), depth + 1);
                    clip(j, "q");
                    str(j.optString("id", ""), 20);
                    str(j.optString("ask", ""), 60);
                    double t = j.optDouble("t", 25);
                    if (t < 5 || t > 120) throw new Exception("geçersiz bekleme");
                    sec = j.optDouble("w", 0);
                } else if (j.has("a")) {
                    JSONArray ar = j.getJSONArray("a");
                    if (ar.length() == 0 || ar.length() > 40) throw new Exception("geçersiz bölüm");
                    for (int i = 0; i < ar.length(); i++) auto(ar.getJSONArray(i), depth + 1);
                    if (!j.has("by") && j.getInt("rnd") < 1) throw new Exception("geçersiz bölüm");
                    continue;
                } else sec = j.getDouble("p");
            }
            if (sec < 0 || sec > 30) throw new Exception("geçersiz bekleme");
        }
    }

    private static void color(JSONObject s) throws Exception {
        if (!s.optString("c", "#FFFFFF").matches("#[0-9A-Fa-f]{6}")) throw new Exception("geçersiz renk");
    }

    private static void str(String v, int max) throws Exception {
        if (v.length() > max) throw new Exception("metin çok uzun");
    }

    private static byte[] get(String u, int max, MessageDigest md) throws Exception {
        if (!u.startsWith(ALLOWED_PREFIX)) throw new Exception("izin verilmeyen adres");
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setUseCaches(false);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("sunucu yanıtı " + code);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > max) throw new Exception("dosya çok büyük");
                bo.write(buf, 0, n);
                if (md != null) md.update(buf, 0, n);
            }
            in.close();
            return bo.toByteArray();
        } finally { c.disconnect(); }
    }

    private static String msg(Throwable t) {
        if (t instanceof java.net.UnknownHostException || t instanceof java.net.SocketTimeoutException
                || t instanceof java.net.ConnectException) return "İnternet bağlantısı yok.";
        String m = t.getMessage();
        return m == null ? t.getClass().getSimpleName() : m;
    }

    private static <T> void post(final Result<T> r, final T v, final String err) {
        main.post(new Runnable() { @Override public void run() { if (err == null) r.ok(v); else r.fail(err); } });
    }

    private Updater() {}
}
