#!/usr/bin/env python3
"""icerik.json'u (uygulama 3.8+) yayına hazırlar. pokapu.json 3.7 ve öncesi içindir, değiştirilmez.

  python3 tools/icerik.py            # denetle ve düzelt
  python3 tools/icerik.py --surum    # ayrıca sürüm numarasını bir artır

Yaptıkları:
  - içerikte geçen bütün sesleri bulur (düğmeler, cevaplar, programlar, etkinlikler,
    bekleme sesleri, uyku modu) ve pokapu/ klasöründe olduklarını denetler;
  - "dur" (süre) ve "h" (parmak izi) alanlarını yeniden yazar. Uygulama 3.5+ parmak izi
    değişen sesi, adı aynı kalsa da yeniden indirir;
  - kullanılmayan metinleri atar, Otomatik sekmesindeki "· N dk" etiketlerini günceller;
  - android/assets/pokapu.json kopyasını yazar;
  - --temizle ile kullanılmayan sesleri pokapu/ ve android/assets/pokapu/ klasörlerinden siler.
"""
import json, os, re, sys, hashlib, subprocess

KOK = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
POK = os.path.join(KOK, "pokapu")
NAME_RE = re.compile(r"^[a-z0-9_]{1,40}$")


def sure(ad):
    r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0",
                        os.path.join(POK, ad + ".ogg")], capture_output=True, text=True)
    return round(float(r.stdout), 2)


def iz(ad):
    return hashlib.sha256(open(os.path.join(POK, ad + ".ogg"), "rb").read()).hexdigest()[:12]


def main():
    yol = os.path.join(KOK, "icerik.json")
    d = json.load(open(yol, encoding="utf-8"))
    kullanilan, metin = set(), {}

    def adimlar(st):
        for x in st:
            if isinstance(x, str): kullanilan.add(x)
            elif isinstance(x, dict):
                if x.get("bg"): kullanilan.add(x["bg"])
                if x.get("q"): kullanilan.add(x["q"])
                for o in x.get("o", []): adimlar(o["a"])
                for a in x.get("a", []): adimlar(a)
                adimlar(x.get("off", []))

    def dugme(c):
        kullanilan.add(c["f"])
        if c.get("t"): metin.setdefault(c["f"], c["t"])
        kullanilan.update(c.get("alt", []))
        for t in c.get("then", []): dugme(t)
        adimlar(c.get("auto", []))

    gruplar = d["sections"] + d.get("more", []) + ([d["dock"]] if d.get("dock") else [])
    for s in gruplar:
        for c in s["items"] + s.get("head", []) + s.get("foot", []): dugme(c)
    for a in d.get("acts", []): adimlar(a["auto"])
    for k in ("own", "face"):
        if d.get(k): kullanilan.add(d[k])
    for f, v in d.get("alt", {}).items():   # başka söyleyişler
        if f not in kullanilan: raise SystemExit(f"söyleyişi eklenen ses içerikte yok: {f}")
        kullanilan.update(v)
    u = d.get("uyku")
    if u:
        kullanilan.update(x["f"] for x in u["sesler"])
        if u.get("giris"): kullanilan.add(u["giris"])
        if u.get("masal") and not any(a["id"] == u["masal"] for a in d["acts"]):
            raise SystemExit(f"uyku masalı etkinliklerde yok: {u['masal']}")

    eksik = sorted(x for x in kullanilan if not os.path.exists(os.path.join(POK, x + ".ogg")))
    if eksik: raise SystemExit("pokapu/ klasöründe olmayan sesler: " + ", ".join(eksik))
    kotu = sorted(x for x in kullanilan if not NAME_RE.match(x))
    if kotu: raise SystemExit("geçersiz ses adları: " + ", ".join(kotu))

    d["dur"] = {x: sure(x) for x in sorted(kullanilan)}
    d["h"] = {x: iz(x) for x in sorted(kullanilan)}
    eski = {x["f"]: x["t"] for x in d.get("texts", [])}
    d["texts"] = [{"f": f, "t": t} for f, t in eski.items() if f in kullanilan]

    def tahmin(st):   # uygulamadaki est() ile aynı: seçimlerde yolların ortalaması
        t = 0
        for x in st:
            if isinstance(x, str): t += d["dur"][x] + 0.25
            elif not isinstance(x, dict): t += x
            elif "o" in x: t += (d["dur"][x["q"]] + 0.25 if x.get("q") else 0) + 6 + sum(tahmin(o["a"]) for o in x["o"]) / len(x["o"])
            elif "a" in x:
                ort = sum(map(tahmin, x["a"])) / len(x["a"]); t += ort * (min(x["rnd"], len(x["a"])) if "rnd" in x else 1)
            else: t += x["p"]
        return t

    oto = next((i for i, t in enumerate(d["tabs"]) if t["h"] == "Otomatik"), None)
    for s in d["sections"]:
        if s.get("tab") == oto:
            for c in s["items"]:
                if c.get("auto"):
                    c["n"] = re.sub(r" · \d+ dk$", "", c["n"]) + f" · {max(1, round(tahmin(c['auto']) / 60))} dk"
    if "--surum" in sys.argv: d["version"] += 1

    # sıkı yazılır: programlar uzun, girintili hali 3 kat büyük olur (uygulama en çok 2 MB okur)
    js = json.dumps(d, ensure_ascii=False, separators=(",", ":")) + "\n"
    if len(js.encode()) > 1_500_000: raise SystemExit("içerik çok büyük")
    open(yol, "w", encoding="utf-8").write(js)
    open(os.path.join(KOK, "android", "assets", "pokapu.json"), "w", encoding="utf-8").write(js)
    kullanilan |= set(json.load(open(os.path.join(KOK, "pokapu.json"), encoding="utf-8"))["dur"])   # eski sürümlerin sesleri
    kullanilmayan = sorted(f[:-4] for f in os.listdir(POK) if f.endswith(".ogg") and f[:-4] not in kullanilan)
    print(f"sürüm {d['version']} · {len(kullanilan)} ses · {len(js.encode()) // 1024} KB")
    for a in d.get("acts", []):
        t = tahmin(a["auto"]); print(f"  {a['n']:<30} {int(t // 60)}:{int(t % 60):02d}")
    if kullanilmayan and "--temizle" in sys.argv:
        for x in kullanilmayan:
            for k in (POK, os.path.join(KOK, "android", "assets", "pokapu")):
                if os.path.exists(os.path.join(k, x + ".ogg")): os.remove(os.path.join(k, x + ".ogg"))
        print(f"{len(kullanilmayan)} kullanılmayan ses silindi")
    elif kullanilmayan: print("pokapu/ içinde kullanılmayan dosyalar:", ", ".join(kullanilmayan))
    ek = sorted(f[:-4] for f in os.listdir(os.path.join(KOK, "android", "assets", "pokapu"))
                if f.endswith(".ogg") and f[:-4] not in d["dur"])
    if ek and "--temizle" in sys.argv:
        for x in ek: os.remove(os.path.join(KOK, "android", "assets", "pokapu", x + ".ogg"))
        print(f"uygulama içinden {len(ek)} kullanılmayan ses silindi")


if __name__ == "__main__":
    main()
