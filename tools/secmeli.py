#!/usr/bin/env python3
"""Seçmeli hikayeleri ve cümle kutularını seslendirir (tur: secmeli / kutu).

  python3 tools/secmeli.py hikayeler/parti.txt [...]     # sesleri üretir, hikayeler/derlenen/ID.json yazar
  python3 tools/etkilesim.py                             # hepsini icerik.json'a işler

Seçmeli hikaye biçimi (düz satırlar hikayeler/BENIOKU.md'deki gibi):
  ?? ad: Soru cümlesi        seçim başlar; "ad" sonraki "<< ad" bölümlerinde kullanılır
  - 🎈 Balon                 seçenek (ekrandaki düğme yazısı); altındaki satırlar o yol
  = Hadi atla gidelim!       yolun geçiş cümlesi: seçim kapalıyken soru sorulmaz, hikaye bununla sürer
  ..                         yollar burada birleşir
  << ad                      önceki seçime göre değişen bölüm: seçeneklerle aynı sırada "-" satırları
Kutu biçimi: her satır "ad: cümle" → pokapu/hk_ID_ad.ogg
"""
import sys, os, re, json, copy
import numpy as np, soundfile as sf, subprocess
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hikaye as H

GECIS = -1     # geçiş cümlesinin satır numarası; sesi ..0 adını alır, ötekiler ..1'den başlar
DER = os.path.join(H.KOK, "hikayeler", "derlenen")

def satirlar(yol):
    bas, govde, b = {}, [], True
    for no, s in enumerate(open(yol, encoding="utf-8").read().splitlines(), 1):
        s = s.strip()
        if b:
            if not s: b = False; continue
            k, _, v = s.partition(":"); bas[k.strip()] = v.strip(); continue
        if s and not s.startswith("#"): govde.append((no, s))
    return bas, govde

def duz(no, s):
    """Tek satırı hikaye.py'nin gövde biçimine çevirir."""
    if s.startswith("["):
        p = s[1:-1].partition(":")[2].split()
        return ("ortam", None if p[0] == "yok" else p[0], H.yuzde(p[1:]))
    if s[0] in "?~": return ("bekle" if s[0] == "?" else "dur", float(s[1:]))
    if s.startswith(">"): return ("soz", None, s[1:].strip(), no)
    raise SystemExit(f"{no}. satır anlaşılmadı: {s}")

def agac(govde):
    """[('duz', [...]) | ('sec', ad, soru, [(etiket, [...])]) | ('gore', ad, [[...]])]"""
    r, i, d = [], 0, []
    while i < len(govde):
        no, s = govde[i]
        if s.startswith("??") or s.startswith("<<"):
            if d: r.append(("duz", d)); d = []
            sec = s.startswith("??"); ad, _, soru = s[2:].partition(":"); yollar = []
            i += 1
            while govde[i][1] != "..":
                n2, t = govde[i]
                if t.startswith("-"): yollar.append((t[1:].strip(), []))
                elif t.startswith("="): yollar[-1][1].append(("soz", None, t[1:].strip(), GECIS))
                else: yollar[-1][1].append(duz(n2, t))
                i += 1
            r.append(("sec", ad.strip(), soru.strip(), yollar) if sec else ("gore", ad.strip(), [y for _, y in yollar]))
        else: d.append(duz(no, s))
        i += 1
    if d: r.append(("duz", d))
    return r

def hikaye(bas, govde):
    hid = bas["id"]; ortam = H.Ortam(); metin, sure, ses = [], {}, {}
    say = [0]
    def parca(g, ek, ort, ilk=False, devam=None):
        n = sum(1 for x in g if x[0] == "soz")
        bas = 0 if any(x[0] == "soz" and x[3] == GECIS for x in g) else 1
        adlar = [f"hk_{hid}_{ek}{k + bas}" for k in range(n)]
        a, m, s, o = H.derle(None, g, ort, adlar, ilk, devam)
        metin.extend(m); sure.update(s)
        return a, o
    auto, on = [], []      # on: ilk yolun dinlemelik hali
    kac = {}
    for k, p in enumerate(agac(govde)):
        if p[0] == "duz":
            a, o = parca(p[1], f"{k}_", ortam, k == 0); auto += a; on += o
        elif p[0] == "sec":
            _, ad, soru, yollar = p; kac[ad] = len(yollar)
            a, o = parca([("soz", None, soru, 0)], f"{k}s", ortam, False, ("bekle", 4.0)); on += o + [np.zeros(H.SR)]
            st = {"q": a[0], "id": ad, "o": []}
            bg = next((x["bg"] for x in a if isinstance(x, dict) and x.get("bg")), None)
            if bg: st["bg"] = bg
            for j, (et, g) in enumerate(yollar):
                a, o = parca(g, f"{k}{'abcdef'[j]}", copy.deepcopy(ortam)); st["o"].append({"n": et, "a": a})
                if j == 0: on += o
            auto.append(st)
        else:
            _, ad, yollar = p
            if kac.get(ad) != len(yollar): raise SystemExit(f"'<< {ad}' seçenek sayısı uymuyor")
            y = []
            for j, g in enumerate(yollar):
                a, o = parca(g, f"{k}{'abcdef'[j]}", copy.deepcopy(ortam)); y.append(a)
                if j == 0: on += o
            auto.append({"by": ad, "a": y})
    return auto, metin, on

def main():
    os.makedirs(DER, exist_ok=True)
    for yol in sys.argv[1:]:
        bas, g = satirlar(yol)
        if bas["tur"] == "secmeli":
            auto, metin, on = hikaye(bas, g)
            tmp = os.path.join(os.environ.get("TMPDIR", "/tmp"), bas["id"] + "_onizle.wav")
            sf.write(tmp, np.concatenate(on).astype(np.float32), H.SR)
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", tmp, "-b:a", "128k", tmp[:-4] + ".mp3"], check=True); os.remove(tmp)
        else:
            auto, metin = None, []
            for no, s in g:
                ad, _, t = s.partition(":")
                a, m, _, _ = H.derle(None, [("soz", None, t.strip(), no)], None, [f"hk_{bas['id']}_{ad.strip()}"])
                metin += m
        json.dump({"id": bas["id"], "baslik": bas["baslik"], "auto": auto, "metin": metin},
                  open(os.path.join(DER, bas["id"] + ".json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        print("tamam", bas["id"], len(metin), "ses", flush=True)

if __name__ == "__main__": main()
