#!/usr/bin/env python3
"""Pokapu hikaye karıştırıcısı.

Bir hikaye dosyasını (hikayeler/*.txt) okur; Pokapu'nun seslerini, ortam seslerini ve
efektleri kelimesi kelimesine zamanlayıp her bölümü tek bir .ogg dosyasına karıştırır,
sonra pokapu.json'daki etkinliği ve "Hikayeler" düğmesini günceller.

  python3 tools/hikaye.py hikayeler/uzay.txt            # karıştır + pokapu.json'u güncelle
  python3 tools/hikaye.py hikayeler/uzay.txt --onizle o.mp3   # ayrıca dinlemelik tek dosya

Hikaye dosyası biçimi: hikayeler/BENIOKU.md
"""
import sys, os, re, json, subprocess, difflib, argparse, urllib.request
import numpy as np, soundfile as sf

KOK = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
POK = os.path.join(KOK, "pokapu")
EFK = os.path.join(KOK, "efektler")
SES = os.path.join(KOK, "hikayeler", "ses")       # yeni hikayelerin ham (efektsiz) Pokapu sesleri
ZMN = os.path.join(KOK, "hikayeler", "zaman")     # kelime zamanları önbelleği
SR = 44100
AYRINTI = bool(os.environ.get("AYRINTI"))
NAME_RE = re.compile(r"^[a-z0-9_]{1,40}$")

# seviyeler (dB): kütüphane efektleri -18 LUFS, ortamlar -22 LUFS, Pokapu -16 LUFS
FX_GAIN, FX_DUCK = -1.0, 7.0          # efekt; Pokapu konuşurken 7 dB kısılır
AMB_GAIN, AMB_DUCK = -9.0, 6.0        # ortam; konuşurken 6 dB daha kısık
PRE_ROLL = 0.8                         # ortam sesi bölümün başında sesten önce açılır
FADE_OUT = 1.2                         # cevap beklemesinden önce ortam yavaşça kısılır
BEKLE_DB = 5.0                         # cevap beklenirken ortam bu kadar daha kısık sürer (uygulama 3.5+)

def bekleme_adi(ad, vol):
    """Cevap beklemesinde uygulamanın döndürdüğü ortam sesinin adı (ör. bg_orman, bg_dere_60)."""
    return "bg_" + ad[4:] + ("" if abs(vol - 1) < 1e-6 else f"_{int(round(vol * 100))}")

def bekleme_sesi(ad, vol):
    """Döngüye uygun ortam parçası, bekleme seviyesinde."""
    return efekt(ad) * vol * db(AMB_GAIN - BEKLE_DB)

# ---------------------------------------------------------------- dosya okuma

def oku(yol):
    bas, govde = {}, []
    satirlar = open(yol, encoding="utf-8").read().splitlines()
    i = 0
    while i < len(satirlar) and satirlar[i].strip():
        k, _, v = satirlar[i].partition(":")
        bas[k.strip()] = v.strip(); i += 1
    for no, s in enumerate(satirlar[i:], i + 1):
        s = s.strip()
        if not s or s.startswith("#"): continue
        if s.startswith("[") and s.endswith("]"):
            k, _, v = s[1:-1].partition(":")
            if k.strip() != "ortam": raise SystemExit(f"{no}. satır: bilinmeyen komut {s}")
            p = v.split()
            govde.append(("ortam", None if p[0] == "yok" else p[0], yuzde(p[1:])))
        elif s[0] in "?~":
            govde.append(("bekle" if s[0] == "?" else "dur", float(s[1:].strip().replace(",", "."))))
        elif s.startswith(">"):
            govde.append(("soz", None, s[1:].strip(), no))
        else:
            m = re.match(r"^([a-z0-9_]+):\s*(.*)$", s)
            if not m: raise SystemExit(f"{no}. satır anlaşılmadı: {s}")
            govde.append(("soz", m.group(1), m.group(2), no))
    for k in ("id", "baslik"):
        if k not in bas: raise SystemExit(f"başlıkta '{k}:' eksik")
    return bas, govde

def yuzde(p):
    for x in p:
        if x.startswith("%"): return float(x[1:]) / 100
    return 1.0

def parcala(metin):
    """Metni kelimelere ve {işaret}lere ayırır. İşaret, kendisinden sonraki kelimeye bağlanır."""
    kel, isr = [], []
    for m in re.finditer(r"\{([^}]*)\}|(\S+)", metin):
        if m.group(1) is not None:
            p = m.group(1).split()
            d = dict(ad=p[0], k=len(kel), kay=0.0, vol=1.0, ekle=False, sure=None, hedef=None)
            for x in p[1:]:
                if x == ">": d["ekle"] = True
                elif x.startswith("%"): d["vol"] = float(x[1:]) / 100
                elif x.endswith("s") and re.match(r"^\d+(\.\d+)?s$", x): d["sure"] = float(x[:-1])
                elif re.match(r"^[+-]\d+(\.\d+)?$", x): d["kay"] = float(x)
                elif d["ad"] == "ortam": d["hedef"] = None if x == "yok" else x
                else: raise SystemExit(f"anlaşılmayan seçenek: {{{m.group(1)}}}")
            isr.append(d)
        else:
            kel.append(m.group(2))
    temiz = " ".join(kel)
    return temiz, kel, isr

# ---------------------------------------------------------------- ses yardımcıları

def yukle(yol):
    if yol.endswith(".wav"):
        y, sr = sf.read(yol, dtype="float32", always_2d=True); y = y.mean(1)
        if sr == SR: return y
    r = subprocess.run(["ffmpeg", "-v", "error", "-i", yol, "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"],
                       capture_output=True, check=True)
    return np.frombuffer(r.stdout, dtype=np.float32).copy()

KUTUP = {}
_BILGI = None
def efekt(ad):
    """Kütüphane sesi; seviyesi standarda (efekt -18, ortam -22 LUFS) çekilmiş olarak."""
    global _BILGI
    if _BILGI is None:
        _BILGI = json.load(open(os.path.join(EFK, "kutuphane.json"), encoding="utf-8"))
    if ad not in KUTUP:
        p = os.path.join(EFK, ad + ".ogg")
        if not os.path.exists(p): raise SystemExit(f"efekt yok: {ad} (efektler/BENIOKU.md listesine bakın)")
        y = yukle(p)
        b = _BILGI.get(ad, {})
        hedef = -22.0 if ad.startswith("amb_") else -18.0
        if "lufs" in b: y = y * db(min(12.0, hedef - b["lufs"]))   # sivri sesler kısık kaydedildi; tepe sonda sınırlanır
        KUTUP[ad] = y
    return KUTUP[ad]

def db(x): return 10 ** (x / 20)

def zarf(y, hop=441):
    """Konuşma zarfı (0..1): kısma için yumuşatılmış etkinlik eğrisi, örnek başına."""
    n = len(y) // hop + 1
    yy = np.pad(y, (0, n * hop - len(y)))
    e = 20 * np.log10(np.sqrt((yy.reshape(n, hop) ** 2).mean(1)) + 1e-9)
    a = np.clip((e + 42) / 12, 0, 1)
    out = np.zeros(n); g = 0.0
    up, down = 1 - np.exp(-1 / 6), 1 - np.exp(-1 / 35)      # ~60 ms açılış, ~350 ms bırakış
    for i in range(n):
        g += (a[i] - g) * (up if a[i] > g else down)
        out[i] = g
    # kısma konuşmadan biraz önce başlasın (efekt sesin üstüne binmesin)
    out = np.maximum(out, np.concatenate([out[5:], np.zeros(5)]))
    return np.interp(np.arange(len(y)), np.arange(n) * hop, out)

def yaz_ogg(y, yol):
    tmp = yol + ".wav"
    sf.write(tmp, y.astype(np.float32), SR)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", tmp, "-af",
                    "alimiter=limit=0.89:attack=3:release=80:level=false", "-ac", "1", "-ar", str(SR),
                    "-c:a", "libvorbis", "-q:a", "4", yol], check=True)
    os.remove(tmp)

def sure(yol):
    return float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", yol],
                                capture_output=True, text=True).stdout)

# ---------------------------------------------------------------- Pokapu sesi (Fish Audio)

FISH_SES = "3667e614ccf44cfdb6bbc7c19f514a9e"   # "Çocuk Sesi"

def seslendir(metin, yol):
    """Yeni cümleyi Fish Audio ile seslendirir (anahtar ortamın ağ vekili tarafından eklenir)."""
    istek = urllib.request.Request("https://api.fish.audio/v1/tts", method="POST",
        data=json.dumps({"text": metin, "reference_id": FISH_SES, "format": "mp3"}).encode(),
        headers={"Authorization": "Bearer proxy-injected", "Content-Type": "application/json", "model": "s3-pro-free"})
    ham = urllib.request.urlopen(istek, timeout=300).read()
    open(yol + ".mp3", "wb").write(ham)
    kirp = ("silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.03,areverse,"
            "silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.12,areverse")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", yol + ".mp3", "-af", kirp + ",loudnorm=I=-16:TP=-1.5:LRA=11",
                    "-ac", "1", "-ar", str(SR), "-c:a", "libvorbis", "-q:a", "5", yol], check=True)
    os.remove(yol + ".mp3")

# ---------------------------------------------------------------- kelime zamanları

def normal(w):
    w = w.replace("İ", "i").replace("I", "ı").lower()
    w = re.sub(r"[^a-zçğıöşü0-9]", "", w)
    return re.sub(r"(.)\1+", r"\1", w)     # "kalkııış" -> "kalkış"

_WM = None
def zamanlar(ad, yol, kel):
    """Her kelimenin (başlangıç, bitiş) saniyesi. Whisper ile bulunur, önbelleğe yazılır."""
    os.makedirs(ZMN, exist_ok=True)
    onb = os.path.join(ZMN, ad + ".json")
    imza = f"{os.path.getsize(yol)}"
    if os.path.exists(onb):
        d = json.load(open(onb, encoding="utf-8"))
        if d.get("imza") == imza: wz = d["k"]
        else: wz = None
    else: wz = None
    if wz is None:
        global _WM
        from faster_whisper import WhisperModel
        if _WM is None: _WM = WhisperModel("small", device="cpu", compute_type="int8")
        y16 = subprocess.run(["ffmpeg", "-v", "error", "-i", yol, "-f", "f32le", "-ac", "1", "-ar", "16000", "-"],
                             capture_output=True, check=True).stdout
        seg, _ = _WM.transcribe(np.frombuffer(y16, dtype=np.float32), language="tr", word_timestamps=True)
        wz = [[w.word.strip(), round(w.start, 3), round(w.end, 3)] for s in seg for w in s.words]
        json.dump({"imza": imza, "k": wz}, open(onb, "w", encoding="utf-8"), ensure_ascii=False)
    a = [normal(w) for w in kel]
    b = [normal(w[0]) for w in wz]
    es = {}
    for blk in difflib.SequenceMatcher(None, a, b, autojunk=False).get_matching_blocks():
        for j in range(blk.size): es[blk.a + j] = blk.b + j
    # eşleşmeyenleri komşulardan ara değerle doldur
    T = [None] * len(kel)
    for i, j in es.items(): T[i] = (wz[j][1], wz[j][2])
    dur = sure(yol)
    for i in range(len(kel)):
        if T[i] is None:
            l = next((k for k in range(i - 1, -1, -1) if T[k]), None)
            r = next((k for k in range(i + 1, len(kel)) if T[k]), None)
            t0 = T[l][1] if l is not None else 0.0
            t1 = T[r][0] if r is not None else dur
            span = (r if r is not None else len(kel)) - (l if l is not None else -1)
            pos = i - (l if l is not None else -1)
            s = t0 + (t1 - t0) * (pos - 0.5) / span
            T[i] = (s, s + 0.2)
    return T

# ---------------------------------------------------------------- karıştırma

class Ortam:
    """Bölümler arasında kaldığı yerden süren, kesintisiz dönen ortam sesi."""
    def __init__(self): self.ad, self.vol, self.konum = None, 1.0, {}
    def parca(self, ad, n):
        y = efekt(ad); k = self.konum.get(ad, 0)
        idx = (k + np.arange(n)) % len(y)
        self.konum[ad] = (k + n) % len(y)
        return y[idx]

def karistir(soz, kel, isr, T, onceki_ortam, ortam, son_bekleme, ilk):
    """Bir bölümü karıştırır. Döner: (ses, bitişteki ortam)."""
    ses = soz
    # 1) araya giren efektler (">"): ses o noktada bölünür, efekt bitince devam eder
    kesik = []
    for d in isr:
        if d["ad"] != "ortam" and d["ekle"]:
            k = d["k"]
            t = 0.0 if k == 0 else (T[k - 1][1] + T[k][0]) / 2 if k < len(T) else len(ses) / SR
            uz = (d["sure"] or len(efekt(d["ad"])) / SR) * 0.9 + 0.12
            kesik.append((t, uz, d))
    kesik.sort(key=lambda x: x[0])
    def harita(t, dahil=True):   # özgün zaman -> çıktı zamanı
        return t + sum(u for (s, u, _) in kesik if (s < t or (dahil and s <= t)))
    bas = PRE_ROLL if (onceki_ortam != ortam.ad and ortam.ad) or (ilk and ortam.ad) else 0.0
    if any(d["ad"] != "ortam" and d["k"] == 0 and not d["ekle"] and d["kay"] < 0 for d in isr):
        bas = max(bas, max(-d["kay"] for d in isr if d["k"] == 0 and d["kay"] < 0))
    toplam_ek = sum(u for (_, u, _) in kesik)
    olaylar = []   # (başlangıç sn, efekt dizisi, sesle çakışabilir mi)
    for d in isr:
        if d["ad"] == "ortam": continue
        k = d["k"]
        if d["ekle"]:
            t0 = next(s for (s, u, dd) in kesik if dd is d)
            t = bas + harita(t0, dahil=False) + d["kay"]
        else:
            t = bas + harita(T[k][0] if k < len(T) else len(ses) / SR + 0.15) + d["kay"]
        y = efekt(d["ad"]) if d["ad"].startswith("fx_") else None
        if d["ad"].startswith("amb_"):
            y = efekt(d["ad"]); n = int((d["sure"] or 3) * SR); y = y[:n].copy()
            f = int(0.5 * SR); y[:f] *= np.linspace(0, 1, f); y[-f:] *= np.linspace(1, 0, f)
            y = y * db(AMB_GAIN + 4 - FX_GAIN)
        elif d["sure"]:
            n = int(d["sure"] * SR); y = y[:n].copy(); f = min(int(0.4 * SR), n // 3); y[-f:] *= np.linspace(1, 0, f)
        olaylar.append((max(0.0, t), y * d["vol"], not d["ekle"]))
        if AYRINTI:
            print(f"     {d['ad']:<16} {t:6.2f} sn  ← {kel[k] if k < len(kel) else '(cümle sonu)'}"
                  f"{'  [araya]' if d['ekle'] else ''}  sürer {len(y) / SR:.1f} sn")
    son = bas + len(ses) / SR + toplam_ek
    for t, y, _ in olaylar: son = max(son, t + len(y) / SR)
    son += 0.15
    kuyruk = 0.0
    if son_bekleme is None or son_bekleme[0] in ("bekle", "son"):
        kuyruk = FADE_OUT if ortam.ad else 0.0
    elif son_bekleme[0] == "dur":
        kuyruk = min(son_bekleme[1], 6.0) if ortam.ad else 0.0
    N = int((son + kuyruk) * SR)
    v = np.zeros(N, dtype=np.float64)
    # sesi parça parça yerleştir
    noktalar = [0.0] + [s for (s, _, _) in kesik] + [len(ses) / SR]
    for a, b in zip(noktalar[:-1], noktalar[1:]):
        i0 = int(round((bas + harita(a)) * SR)); p = ses[int(a * SR):int(b * SR)]
        v[i0:i0 + len(p)] += p[:max(0, N - i0)]
    duck = zarf(v)
    fx = np.zeros(N)
    for t, y, cakis in olaylar:
        i0 = int(t * SR); p = y[:max(0, N - i0)]
        g = db(FX_GAIN) * (db(-FX_DUCK * duck[i0:i0 + len(p)]) if cakis else 1.0)
        fx[i0:i0 + len(p)] += p * g
    # ortam: bölüm içi geçişler ({ortam ...}) dahil
    amb = np.zeros(N)
    gecis = [(0.0, ortam.ad, ortam.vol)]
    for d in isr:
        if d["ad"] == "ortam":
            k = d["k"]; t = bas + harita(T[k][0] if k < len(T) else len(ses) / SR) + d["kay"]
            gecis.append((t, d["hedef"], d["vol"]))
    X = int(1.5 * SR)
    for gi, (t, ad, vol) in enumerate(gecis):
        if not ad: continue
        i0 = int(t * SR); i1 = int(gecis[gi + 1][0] * SR) + X if gi + 1 < len(gecis) else N
        i1 = min(N, i1)
        if i1 <= i0: continue
        p = ortam.parca(ad, i1 - i0) * vol
        z = np.ones(i1 - i0)
        fi = int((PRE_ROLL if gi == 0 and bas > 0 else (0.3 if gi == 0 else 1.5)) * SR)
        fi = min(fi, len(z)); z[:fi] *= np.sin(np.linspace(0, np.pi / 2, fi)) ** 2
        if gi + 1 < len(gecis):
            fo = min(X, len(z)); z[-fo:] *= np.cos(np.linspace(0, np.pi / 2, fo)) ** 2
        amb[i0:i1] += p * z
    son_ad, son_vol = gecis[-1][1], gecis[-1][2]
    bekleme = None
    if kuyruk and son_bekleme and son_bekleme[0] == "bekle" and son_ad:
        # ortam susmaz: bekleme seviyesine iner; uygulama bekleme boyunca aynı sesi döndürür
        bekleme = bekleme_adi(son_ad, son_vol)
        f = int(FADE_OUT * SR); s0 = int(0.3 * SR)
        r = np.ones(f); r[:f - s0] = np.linspace(1, db(-BEKLE_DB), f - s0); r[f - s0:] = db(-BEKLE_DB) * np.linspace(1, 0, s0) ** 0.5
        amb[-f:] *= r
    elif kuyruk and (son_bekleme is None or son_bekleme[0] in ("bekle", "son")):
        f = int(FADE_OUT * SR); amb[-f:] *= np.cos(np.linspace(0, np.pi / 2, f)) ** 2
    elif son_bekleme and son_bekleme[0] == "dur" and son_ad:
        f = int(0.3 * SR); amb[-f:] *= np.linspace(1, 0, f)
    amb *= db(AMB_GAIN) * db(-AMB_DUCK * duck)
    ortam.ad, ortam.vol = son_ad, son_vol
    return v + fx + amb, kuyruk if (son_bekleme and son_bekleme[0] == "dur") else 0.0, bekleme

# ---------------------------------------------------------------- ana akış

def derle(on, govde, ortam=None, adlar=None, ilk=True, devam=None):
    """Doğrusal bir parçayı seslendirip karıştırır. Döner: (adımlar, metinler, süreler, önizleme).
    adlar: çıktıların adları (yoksa {on}_01, _02 …); devam: parçadan sonra ne geliyor (ör. ("bekle", 4))."""
    os.makedirs(SES, exist_ok=True)
    ortam = ortam or Ortam(); onceki = None
    adimlar, metinler, sureler, onizleme = [], [], {}, []
    soz_no = 0
    yazilan = set()
    ilk_parca = ilk
    for i, g in enumerate(govde):
        if g[0] == "ortam":
            ortam.ad, ortam.vol = g[1], g[2]; continue
        if g[0] != "soz":
            if soz_no == 0:   # parça beklemeyle başlıyor
                adimlar.append(g[1] if g[0] == "bekle" else {"p": g[1]}); onizleme.append(np.zeros(int(g[1] * SR)))
            continue
        soz_no += 1
        cikti = adlar[soz_no - 1] if adlar else f"{on}_{soz_no:02d}"
        _, ses_ad, metin, satir = g
        temiz, kel, isr = parcala(metin)
        if ses_ad is None:
            ses_ad = cikti + "_s" if adlar else f"{on}_s{soz_no:02d}"
            yol = os.path.join(SES, ses_ad + ".ogg")
            imza = os.path.join(SES, ses_ad + ".txt")
            if not os.path.exists(yol) or open(imza, encoding="utf-8").read() != temiz:
                print("seslendiriliyor:", temiz[:60], flush=True)
                seslendir(temiz, yol)
                open(imza, "w", encoding="utf-8").write(temiz)
        else:
            yol = os.path.join(POK, ses_ad + ".ogg")
            if not os.path.exists(yol): yol = os.path.join(SES, ses_ad + ".ogg")
        T = zamanlar(ses_ad, yol, kel)
        # sonraki adım (ortam komutlarını atlayarak)
        sonraki = None
        for h in govde[i + 1:]:
            if h[0] in ("bekle", "dur"): sonraki = h; break
            if h[0] == "soz": break
        if sonraki is None and not any(h[0] == "soz" for h in govde[i + 1:]): sonraki = devam or ("son", 0)
        ilk = ilk_parca and soz_no == 1
        y, emilen, bekleme = karistir(yukle(yol), kel, isr, T, onceki, ortam, sonraki, ilk)
        onceki = None if (sonraki and sonraki[0] == "bekle") else ortam.ad   # beklemede ortam susar, sonra yeniden açılır
        if not NAME_RE.match(cikti): raise SystemExit(f"ad çok uzun: {cikti}")
        yaz_ogg(y, os.path.join(POK, cikti + ".ogg"))
        sureler[cikti] = round(sure(os.path.join(POK, cikti + ".ogg")), 2)
        adimlar.append(cikti); metinler.append({"f": cikti, "t": temiz})
        onizleme.append(y)
        if sonraki and sonraki[0] in ("bekle", "dur"):
            kalan = round(sonraki[1] - emilen, 2)
            if sonraki[0] == "bekle":
                if bekleme:
                    if bekleme not in yazilan:
                        yaz_ogg(bekleme_sesi(ortam.ad, ortam.vol), os.path.join(POK, bekleme + ".ogg")); yazilan.add(bekleme)
                    adimlar.append({"p": 0, "bg": bekleme})
                    n = int(sonraki[1] * SR); b = ortam.parca(ortam.ad, n) * ortam.vol * db(AMB_GAIN - BEKLE_DB)
                    f = int(0.3 * SR); b[:f] *= np.linspace(0, 1, f); b[-f:] *= np.linspace(1, 0, f)
                    onizleme.append(b)
                else: onizleme.append(np.zeros(int(sonraki[1] * SR)))
                adimlar.append(sonraki[1])
            elif kalan > 0.05:
                adimlar.append({"p": kalan}); onizleme.append(np.zeros(int(kalan * SR)))
        print(f"{cikti}  {sureler[cikti]:5.1f} sn  {temiz[:50]}", flush=True)
    return adimlar, metinler, sureler, onizleme

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("dosya")
    ap.add_argument("--onizle", help="dinlemek için tek parça mp3 (beklemeler sessizlik olarak)")
    ap.add_argument("--json", default=os.path.join(KOK, "pokapu.json"))
    ap.add_argument("--sadece-ses", action="store_true", help="pokapu.json'a dokunma")
    a = ap.parse_args()
    bas, govde = oku(a.dosya)
    hid = bas["id"]; on = bas.get("onek", "hk_" + hid)
    adimlar, metinler, sureler, onizleme = derle(on, govde)
    toplam = sum(sureler[x] + 0.25 if isinstance(x, str) else (x["p"] if isinstance(x, dict) else x) for x in adimlar)
    print(f"toplam ≈ {int(toplam // 60)}:{int(toplam % 60):02d}")
    if a.onizle:
        tmp = a.onizle + ".wav"; sf.write(tmp, np.concatenate(onizleme).astype(np.float32), SR)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", tmp, "-b:a", "128k", a.onizle], check=True); os.remove(tmp)
    if a.sadece_ses: return
    # ---- pokapu.json
    d = json.load(open(a.json, encoding="utf-8"))
    d.setdefault("dur", {}).update(sureler)
    tx = [x for x in d.get("texts", []) if not x["f"].startswith(on + "_")]
    d["texts"] = tx + metinler
    baslik = bas["baslik"]; etiket = f"{baslik} · {max(1, round(toplam / 60))} dk"
    acts = d.setdefault("acts", [])
    act = next((x for x in acts if x["id"] == hid), None)
    if act is None:
        act = {"id": hid}; i = max([j for j, x in enumerate(acts) if x["id"] in ("uzay", "tavsan", "isilti")] + [len(acts) - 1])
        acts.insert(i + 1, act)
    act.update(n=baslik, auto=adimlar)
    oto = next(i for i, t in enumerate(d["tabs"]) if t["h"] == "Otomatik")
    sec = next(s for s in d["sections"] if s.get("tab") == oto and s["h"] == "Hikayeler")
    it = next((x for x in sec["items"] if x["n"].startswith(baslik)), None)
    if it is None: it = {}; sec["items"].append(it)
    it.update(n=etiket, f=adimlar[0], t="", auto=adimlar)
    open(a.json, "w", encoding="utf-8").write(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
    print("pokapu.json güncellendi (sürüm numarasını yayından önce artırmayı unutmayın)")

if __name__ == "__main__":
    main()
