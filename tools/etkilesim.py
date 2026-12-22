#!/usr/bin/env python3
"""Seçmeli hikayeleri, seçmeli oyunları ve Günlük sekmesini icerik.json'a yazar.

Önce tools/secmeli.py ile sesler üretilmiş olmalı (hikayeler/derlenen/*.json).
icerik.json uygulama 3.8+ içindir; pokapu.json 3.7 ve öncesi için olduğu gibi kalır.
İkinci kez çalıştırmak güvenlidir: her şey pokapu.json'dan baştan kurulur.

  python3 tools/etkilesim.py && python3 tools/icerik.py [--surum]

Program adımları: "ses" · sayı (cevap beklemesi) · {"p": sn, "bg": ortam}
  {"q": soru sesi, "ask": pencere başlığı, "o": [{"n": düğme, "a": adımlar}], "id", "bg", "t": en çok sn}
      seçim; "off" varsa seçim kapalıyken "w" sn beklenip o adımlar çalar, yoksa yolu Pokapu seçer
  {"by": id, "a": [adımlar, …]}    önceki seçime göre
  {"rnd": n, "a": [adımlar, …]}    rastgele n tanesi, rastgele sırayla
"""
import json, os, copy

KOK = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def oku(p): return json.load(open(os.path.join(KOK, p), encoding="utf-8"))
d = oku("pokapu.json")
try: d["version"] = oku("icerik.json")["version"]
except FileNotFoundError: d["version"] += 1
DER = {k: oku(f"hikayeler/derlenen/{k}.json") for k in ("parti", "hazine", "yardim", "bul", "bilmece", "teker", "gun", "sec")}
M = {x["f"]: x["t"] for x in d["texts"]}
for x in DER.values(): M.update({m["f"]: m["t"] for m in x["metin"]})
YES, NO, SARI, MAVI, MOR = "#B9F3C9", "#FFD1D1", "#FFF1A8", "#CFE8FF", "#DCDCFF"
def b(n, f, c=None, **k):
    r = {"n": n, "f": f, "t": M.get(f, "")}
    if c: r["c"] = c
    r.update(k); return r
def sec(h): return next(s for s in d["sections"] if s["h"] == h)
def sil(h): d["sections"] = [s for s in d["sections"] if s["h"] != h]
def act(i): return next(a for a in d["acts"] if a["id"] == i)

# ---------------------------------------------------------------- Merhaba: toparlama
s = sec("Sabah")["items"]; aksam = next(x for x in s if "akşamlar" in x["n"]); s.remove(aksam)
sec("Hoş geldin")["items"].append(aksam)
sil("Tanışma"); d["face"] = "pk_tanitim"

# ---------------------------------------------------------------- oyunlar: seçim penceresi
BIL = "Yusuf ne dedi?"
def tahmin(soru, bildi, ipucu, cevap, w, sonra=()):
    """Bilmece/tahmin sorusu. Seçim kapalıyken: w sn bekler, cevabı söyler."""
    son = list(sonra)
    tekrar = {"ask": BIL, "t": 20, "w": w, "o": [{"n": "✅ Bildi", "a": bildi + son}, {"n": "🗣️ Cevabı söyle", "a": cevap + son}], "off": cevap + son}
    return [{"q": soru, "ask": BIL, "t": 20, "w": w, "off": cevap + son, "o": [
        {"n": "✅ Bildi", "a": bildi + son}, {"n": "❌ Yanlış dedi", "a": ["hk_oyun_13"] + ipucu + [tekrar]},
        {"n": "💡 İpucu", "a": ipucu + [tekrar]}, {"n": "🗣️ Cevabı söyle", "a": cevap + son}]}, {"p": 0.4}]

H = {}
for x in sec("Hangi hayvan?")["items"]:
    k = x["f"][5:-5]; t = {y["n"].split(" ", 1)[1]: y["f"] for y in x["then"]}
    H[k] = tahmin(x["f"], [t["Bildi"]], [t["İpucu"]], [t["Cevabı söyle"]], 3, [t["Gerçek ses"], 2])
S = []
for x in sec("Bu ses ne?")["items"]:
    t = {y["n"].split(" ", 1)[1]: y["f"] for y in x["then"]}; dinle = [t["Bir daha dinle"]]
    S.append(tahmin(x["f"], ["pk_tepki7", t["Cevap"]], dinle, [t["Cevap"]], 4))
    S[-1][0]["o"][2]["n"] = "🔊 Bir daha dinle"
def hareket(f, ovgu):
    return [{"q": f, "ask": "Yusuf yaptı mı?", "t": 12, "w": 0, "off": [{"p": 0.4}, ovgu], "o": [
        {"n": "👏 Yaptı", "a": [ovgu]}, {"n": "🔁 Bir daha!", "a": [f, {"p": 1}, ovgu]}, {"n": "😂 Çok komikti", "a": ["pk_tepki3"]}]}, {"p": 0.6}]
hr = act("hareket")["auto"]; hs = [x for x in hr if isinstance(x, str)]
HAR = [hareket(hs[i], hs[i + 1]) for i in range(1, 19, 2)]     # 9 hareket; heykel sonda
HAR_SON = hr[hr.index(hs[19]):]
BUL = ["kirmizi", "mavi", "sari", "yesil", "yuvarlak", "yumusak", "teker", "minik", "kitap", "ayak"]
def bul(k):
    f = f"hk_bul_{k}"; ok = [f + "_ok", 1.5]
    def pen(q, ar):
        o = [{"n": "✅ Buldu!", "a": ok}]
        if ar: o.append({"n": "🔍 Daha arıyor", "a": [pen(ar[0], ar[1:])]})
        o.append({"n": "🤷 Başka bir şey olsun", "a": ["hk_bul_gec"]})
        return {"q": q, "ask": "Yusuf buldu mu?", "t": 60, "w": 15, "bg": "bg_kus_sabah_60", "o": o, "off": ok}
    return [pen(f, ["hk_bul_araniyor", "hk_bul_araniyor2"]), {"p": 0.5}]
BLM = ["gunes", "balik", "muz", "semsiye", "araba", "firca", "kardan", "top"]
def blm(k): f = f"hk_bilmece_{k}"; return tahmin(f, ["pk_tepki7", f + "_c"], [f + "_ip"], [f + "_c"], 5)
TEK = [("🍊 Portakalı soydum", "portakal"), ("🪽 Leylek leylek", "leylek"), ("📦 Kutu kutu pense", "kutu"),
       ("👉 O piti piti", "piti"), ("🐦 Uç kuşum uç", "kus"), ("💧 Tıp tıp tıp", "tip")]
TEK[1] = ("🐦 Leylek leylek", "leylek"); TEK[4] = ("🌄 Bir iki üç", "kus")
def tek(k): f = f"hk_teker_{k}"; return [f, {"p": 0.8}, "hk_teker_birlikte", f, {"p": 0.5}]

act("hayvan")["auto"] = ["hk_oyun_14", {"p": 0.4}, {"rnd": 8, "a": list(H.values())}, "hk_oyun_15"]
act("sesne")["auto"] = ["hk_sesne_01", {"p": 0.6}, {"rnd": 8, "a": S}, "hk_sesne_26"]
act("hareket")["auto"] = [hs[0], 3, {"rnd": 7, "a": HAR}] + HAR_SON
P_BUL = ["hk_bul_basla", {"p": 1}, {"rnd": 5, "a": [bul(k) for k in BUL]}, "hk_bul_bitti"]
P_BLM = ["hk_bilmece_basla", {"p": 0.6}, {"rnd": 5, "a": [blm(k) for k in BLM]}, "hk_bilmece_bitti"]
P_TEK = ["hk_teker_basla", {"p": 0.5}, {"rnd": 4, "a": [tek(k) for _, k in TEK]}, "hk_teker_bitti"]
OYN = [{"q": "hk_sec_oyun", "id": "oyun", "ask": "Ne oynayalım?", "t": 25, "o": [
           {"n": "🦁 Hayvanları bilelim", "a": ["hk_sec_hayvan", {"p": 0.5}, {"rnd": 4, "a": list(H.values())}]},
           {"n": "🤸 Hareket edelim", "a": ["hk_sec_hareket", {"p": 1}, {"rnd": 4, "a": HAR}]},
           {"n": "🔎 Bul getir", "a": ["hk_sec_bul", {"p": 0.5}, {"rnd": 3, "a": [bul(k) for k in BUL]}]}]},
       {"q": "hk_sec_daha", "id": "daha", "ask": "Şimdi ne yapalım?", "t": 25, "o": [
           {"n": "❓ Bilmece", "a": ["hk_sec_bilmece", {"p": 0.5}, {"rnd": 3, "a": [blm(k) for k in BLM]}]},
           {"n": "🎵 Tekerleme", "a": ["hk_sec_tekerleme", {"p": 0.5}, {"rnd": 2, "a": [tek(k) for _, k in TEK]}]},
           {"n": "🧘 Dinlenelim", "a": ["hk_sec_dinlen", 3, "hk_hareket_22"]}]},
       "hk_sec_son"]
d["own"] = "hk_sec_ben1"
d["alt"]["hk_sec_ben1"] = ["hk_sec_ben2", "hk_sec_ben3", "hk_sec_ben4"]
d["alt"]["hk_teker_birlikte"] = ["hk_teker_birlikte2"]

# ---------------------------------------------------------------- Oyun sekmesi: yeni oyunlar
d["sections"].insert(d["sections"].index(sec("Sayı sayalım")) + 1,
    {"h": "Bul getir", "c": "#FFE9A8", "tab": 3, "g": "🔎 Bul getir", "seq": True, "next": "Sıradaki görev", "cols": 2,
     "head": [b("🎬 Oyunu başlat", "hk_bul_basla")], "foot": [b("🏁 Oyun bitti", "hk_bul_bitti")],
     "items": [b(n, f"hk_bul_{k}", ask="Yusuf buldu mu?", then=[
         b("✅ Buldu!", f"hk_bul_{k}_ok", YES), b("🔍 Daha arıyor", "hk_bul_araniyor", SARI), b("🤷 Başka bir şey", "hk_bul_gec", MAVI)])
         for n, k in zip(["🔴 Kırmızı", "🔵 Mavi", "🟡 Sarı", "🟢 Yeşil", "⚽ Yuvarlak", "🧸 Yumuşak", "🚗 Tekerlekli", "🐜 Minik", "📖 Kitap", "👟 Ayakkabı"], BUL)]})
d["alt"]["hk_bul_araniyor"] = ["hk_bul_araniyor2"]
i = d["sections"].index(sec("Bul getir")) + 1
d["sections"][i:i] = [
    {"h": "Bilmeceler", "c": "#E3E0FF", "tab": 3, "g": "🎵 Söz oyunları", "cols": 4,
     "items": [b(n, f"hk_bilmece_{k}", ask=BIL, then=[
         b("✅ Bildi", "pk_tepki7", YES, auto=["pk_tepki7", f"hk_bilmece_{k}_c"]), b("❌ Yanlış dedi", "hk_oyun_13", NO),
         b("💡 İpucu", f"hk_bilmece_{k}_ip", SARI), b("🗣️ Cevabı söyle", f"hk_bilmece_{k}_c", MAVI)])
         for n, k in zip(["☀️ Güneş", "🐟 Balık", "🍌 Muz", "☂️ Şemsiye", "🚗 Araba", "🦷 Fırça", "⛄ Kardan adam", "⚽ Top"], BLM)]},
    {"h": "Tekerlemeler", "c": "#C9F0D8", "tab": 3, "g": "🎵 Söz oyunları", "cols": 2,
     "items": [b(n, f"hk_teker_{k}", ask="Sonra:", then=[
         b("🔁 Birlikte söyleyelim", "hk_teker_birlikte", YES, auto=["hk_teker_birlikte", f"hk_teker_{k}", 1, "pk_tepki7"]),
         b("👂 Sen söyle Yusuf", "hk_teker_birlikte2", SARI)]) for n, k in TEK]}]
d["alt"].pop("hk_teker_birlikte")

# ---------------------------------------------------------------- Günlük
eski = {x["f"]: x for x in sec("Günlük işler")["items"]}
g = lambda k: f"hk_gun_{k}"
def birlikte(k, n, ara, bas=None):
    r = []
    for i in range(1, n + 1): r += [g(f"{k}_b{i}"), ara]
    return r + [g(f"{k}_ok")]
BIRL = {"dis": birlikte("dis", 5, {"p": 4}), "el": birlikte("el", 4, {"p": 4}), "giyin": birlikte("giyin", 4, {"p": 8}),
        "oyuncak": birlikte("oyuncak", 3, {"p": 10}), "banyo": birlikte("banyo", 3, {"p": 8}), "uyku": birlikte("uyku", 3, {"p": 5})}
def is_(n, k, f):
    then = []
    if k in BIRL: then.append(b("🤝 Birlikte yapalım", g(f"{k}_b1"), YES, auto=BIRL[k]))
    then += [b("🙅 İstemiyor", g(f"{k}_yok"), SARI), b("🎉 Bitti!", g(f"{k}_ok"), MAVI)]
    if k == "uyku": then += [b("🥱 Uykum geldi", "hk_gunluk_07", MOR)]
    return b(n, f, ask="Sonra:", then=then)
def yeni(n, k): d["alt"][g(k)] = [g(k + "_2")]; return is_(n, k, g(k))
sil("Günlük işler")
i = d["sections"].index(sec("Hangi hayvan?"))
d["sections"][i:i] = [
    {"h": "Temizlik", "c": "#BDE0FE", "tab": 2, "g": "🧼 Temizlik", "cols": 2, "items": [
        is_("🦷 Diş fırçalama", "dis", "hk_gunluk_01"), is_("🧼 El yıkama", "el", "hk_gunluk_02"), yeni("🚽 Tuvalet", "tuvalet"), yeni("🛁 Banyo", "banyo")]},
    {"h": "Sofra", "c": "#FFD6A8", "tab": 2, "g": "🍽️ Sofra", "cols": 2, "items": [is_("🍽️ Yemek vakti", "yemek", "hk_gunluk_03"), yeni("💧 Su içelim", "su")]},
    {"h": "Hazırlanma", "c": "#C9F0D8", "tab": 2, "g": "👕 Hazırlanma", "cols": 3, "items": [
        is_("👕 Giyinme", "giyin", "hk_gunluk_05"), yeni("🌳 Dışarı çıkalım", "disari"), yeni("🚗 Arabada", "araba")]},
    {"h": "Evde", "c": "#E3E0FF", "tab": 2, "g": "🏡 Evde", "cols": 3, "items": [
        is_("🧸 Oyuncak toplama", "oyuncak", "hk_gunluk_04"), yeni("🫶 Paylaşma", "paylas"), is_("🛏️ Uyku vakti", "uyku", "hk_gunluk_06")]}]
sec("Evde")["items"][1]["n"] = "💞 Paylaşma"

# ---------------------------------------------------------------- Otomatik
OTO = d["flowTab"]
hik = sec("Hikayeler")
def oge(n, auto): 
    ilk = auto[0] if isinstance(auto[0], str) else auto[0]["q"]
    return {"n": n, "f": ilk, "t": "", "auto": auto}
SM = [(DER[k]["baslik"], k) for k in ("parti", "hazine", "yardim")]
d["sections"].insert(d["sections"].index(hik), {"h": "Seçmeli hikayeler", "c": "#FFD9E8", "tab": OTO, "g": hik["g"], "cols": 3,
    "items": [oge(n, DER[k]["auto"]) for n, k in SM]})
hik["h"] = "Dinleme hikayeleri"; hik["cols"] = 3
sil("Selamlaşma programları"); sil("Kendiliğinden akan oyunlar")
A = {a["id"]: a for a in d["acts"]}
def yeni_act(i, n, auto, once):
    a = {"id": i, "n": n, "auto": auto}; d["acts"].insert(d["acts"].index(A[once]), a); A[i] = a
yeni_act("oyunsec", "🎡 Ne oynayalım?", OYN, "hayvan")
yeni_act("bul", "🔎 Bul getir", P_BUL, "sesne"); yeni_act("bilmece", "❓ Bilmeceler", P_BLM, "sesne"); yeni_act("tekerleme", "🎵 Tekerlemeler", P_TEK, "sesne")
for n, k in SM: yeni_act(k, n, DER[k]["auto"], "uzay")
A["sayma"]["n"] = "🔢 Sayı sayalım"
d["sections"].append({"h": "Programlar", "c": "#FFE8A3", "tab": OTO, "g": "🎲 Programlar", "cols": 3,
    "items": [oge(A[i]["n"], A[i]["auto"]) for i in ("oyunsec", "hayvan", "bul", "bilmece", "tekerleme", "hareket", "sesne", "sayma", "sabah", "okuldonus", "okul")]})
d["texts"] = [{"f": f, "t": t} for f, t in M.items()]
open(os.path.join(KOK, "icerik.json"), "w", encoding="utf-8").write(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
print("icerik.json", len(d["sections"]), "bölüm,", len(d["acts"]), "etkinlik")
