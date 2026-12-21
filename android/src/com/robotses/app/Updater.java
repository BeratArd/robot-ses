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
 *  - content.json : sohbet cümleleri ve hikayeler (APK kurmadan güncellenir)
 *  - update.json  : en yeni APK sürümü, adresi ve SHA-256 özeti
 * Yalnızca aşağıdaki HTTPS adreslerinden indirilir.
 */
public final class Updater {

    public static final String BASE = "https://raw.githubusercontent.com/BeratArd/robot-ses/main/";
    static final String ALLOWED_PREFIX = "https://raw.githubusercontent.com/BeratArd/robot-ses/";
    static final int MAX_JSON = 512 * 1024, MAX_APK = 30 * 1024 * 1024;

    public interface Result<T> { void ok(T value); void fail(String message); }

    public static final class Release {
        public int code; public String name, url, sha256, notes;
    }

    private static final Handler main = new Handler(Looper.getMainLooper());

    /** İçerik dosyasını indirir; geçerli değilse hata verir. */
    public static void fetchContent(final Result<String> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                byte[] b = get(BASE + "content.json?t=" + System.currentTimeMillis(), MAX_JSON, null);
                final String js = new String(b, "UTF-8");
                validateContent(js);
                post(r, js, null);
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

    /** İçeriğin biçimini ve boyutlarını denetler. */
    public static int validateContent(String js) throws Exception {
        JSONObject o = new JSONObject(js);
        int ver = o.getInt("version");
        JSONArray t = o.getJSONArray("talk");
        JSONArray s = o.getJSONArray("stories");
        if (t.length() > 60 || s.length() > 200) throw new Exception("içerik çok büyük");
        for (int i = 0; i < t.length(); i++) {
            JSONObject g = t.getJSONObject(i);
            str(g.getString("h"), 60);
            JSONArray it = g.getJSONArray("items");
            if (it.length() > 150) throw new Exception("içerik çok büyük");
            for (int j = 0; j < it.length(); j++) str(it.getString(j), 400);
        }
        for (int i = 0; i < s.length(); i++) {
            JSONObject x = s.getJSONObject(i);
            str(x.getString("t"), 80);
            str(x.optString("d", ""), 120);
            JSONArray l = x.getJSONArray("s");
            if (l.length() == 0 || l.length() > 300) throw new Exception("hikaye boyutu geçersiz");
            for (int j = 0; j < l.length(); j++) str(l.getString(j), 600);
        }
        JSONArray snd = o.optJSONArray("sounds");
        if (snd != null) {
            if (snd.length() > 20) throw new Exception("içerik çok büyük");
            for (int i = 0; i < snd.length(); i++) {
                JSONObject g = snd.getJSONObject(i);
                str(g.getString("h"), 60);
                JSONArray it = g.getJSONArray("items");
                if (it.length() > 100) throw new Exception("içerik çok büyük");
                for (int j = 0; j < it.length(); j++) {
                    JSONObject x = it.getJSONObject(j);
                    str(x.getString("n"), 30);
                    str(x.getString("say"), 200);
                    if (!x.getString("f").matches("[a-z0-9_]{1,30}")) throw new Exception("geçersiz ses adı");
                    if (!x.optString("c", "#FFFFFF").matches("#[0-9A-Fa-f]{6}")) throw new Exception("geçersiz renk");
                }
            }
        }
        JSONArray sg = o.optJSONArray("songs");
        if (sg != null) {
            if (sg.length() > 60) throw new Exception("içerik çok büyük");
            for (int i = 0; i < sg.length(); i++) {
                JSONObject x = sg.getJSONObject(i);
                str(x.getString("n"), 40);
                str(x.optString("lyr", ""), 4000);
                if (!x.getString("f").matches("[a-z0-9_]{1,30}")) throw new Exception("geçersiz şarkı adı");
                if (!x.optString("c", "#FFFFFF").matches("#[0-9A-Fa-f]{6}")) throw new Exception("geçersiz renk");
            }
        }
        JSONArray si = o.optJSONArray("songIntro");
        if (si != null) {
            if (si.length() > 30) throw new Exception("içerik çok büyük");
            for (int i = 0; i < si.length(); i++) str(si.getString(i), 200);
        }
        return ver;
    }

    /** Depodaki songs/AD.ogg dosyasını indirir ve OGG olduğunu denetler. */
    public static void fetchSong(final String name, final Result<byte[]> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                if (!name.matches("[a-z0-9_]{1,30}")) throw new Exception("geçersiz şarkı adı");
                byte[] b = get(BASE + "songs/" + name + ".ogg", 4 * 1024 * 1024, null);
                if (b.length < 64 || b[0] != 'O' || b[1] != 'g' || b[2] != 'g' || b[3] != 'S') throw new Exception("şarkı dosyası bozuk");
                post(r, b, null);
            } catch (Throwable t) { post(r, null, msg(t)); }
        } }).start();
    }

    /** Depodaki sounds/AD.wav dosyasını indirir ve WAV olduğunu denetler. */
    public static void fetchSound(final String name, final Result<byte[]> r) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                if (!name.matches("[a-z0-9_]{1,30}")) throw new Exception("geçersiz ses adı");
                byte[] b = get(BASE + "sounds/" + name + ".wav", 2 * 1024 * 1024, null);
                if (b.length < 44 || b[0] != 'R' || b[1] != 'I' || b[2] != 'F' || b[3] != 'F'
                        || b[8] != 'W' || b[9] != 'A' || b[10] != 'V' || b[11] != 'E') throw new Exception("ses dosyası bozuk");
                post(r, b, null);
            } catch (Throwable t) { post(r, null, msg(t)); }
        } }).start();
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
