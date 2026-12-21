#!/usr/bin/env python3
"""Robot Ses şarkı üreticisi.

Ezgiler ya telif süresi çoktan dolmuş geleneksel ezgilerdir ya da bu proje için
yazılmıştır. Türkçe sözlerin hepsi bu proje için yazılmıştır.

Ses: eSpeak NG (tr) her heceyi ayrı söyler; WORLD vokoderi (pyworld) heceyi
notanın süresine uzatır ve perdesini notaya getirir. Altına basit bir eşlik
(müzik kutusu + bas + akor) eklenir. Çıktı: 22050 Hz, mono, 16 bit WAV.

Kullanım: python3 tools/sarkilar.py ÇIKIŞ_KLASÖRÜ [şarkı_adı ...]
Gerekenler: espeak-ng, numpy, scipy, pyworld
"""
import json, os, subprocess, sys, tempfile
import numpy as np
import pyworld as pw
import scipy.io.wavfile as wavfile
from scipy.signal import butter, lfilter

SR = 22050
FP = 5.0  # WORLD çerçeve aralığı (ms)
VOICE = "tr+f3"
HERE = os.path.dirname(os.path.abspath(__file__))
SOUNDS = os.path.join(HERE, "..", "sounds")

NOTE = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}


def midi(n):
    """'C4', 'F#4', 'Bb3' -> MIDI numarası."""
    k = NOTE[n[0]]
    i = 1
    if n[i] == "#": k += 1; i += 1
    elif n[i] == "b": k -= 1; i += 1
    return 12 * (int(n[i:]) + 1) + k


def hz(m):
    return 440.0 * 2 ** ((m - 69) / 12.0)


# ---------------------------------------------------------------- hece sesi

_cache = {}


def syllable(text):
    """eSpeak ile tek heceyi söyletir, WORLD parametrelerini döndürür."""
    if text in _cache:
        return _cache[text]
    with tempfile.NamedTemporaryFile(suffix=".wav") as f:
        subprocess.run(["espeak-ng", "-v", VOICE, "-s", "130", "-w", f.name, text], check=True)
        sr, x = wavfile.read(f.name)
    assert sr == SR
    x = x.astype(np.float64) / 32768.0
    # baştaki ve sondaki sessizliği kes
    env = np.convolve(np.abs(x), np.ones(110) / 110, mode="same")
    on = np.where(env > env.max() * 0.04)[0]
    x = x[max(0, on[0] - 60): on[-1] + 60]
    f0, t = pw.harvest(x, SR, f0_floor=70, f0_ceil=600, frame_period=FP)
    sp = pw.cheaptrick(x, f0, t, SR)
    ap = pw.d4c(x, f0, t, SR)
    _cache[text] = (f0, sp, ap)
    return _cache[text]


def sing(text, freq, dur, prev_freq=None):
    """Heceyi freq perdesinde, yaklaşık dur saniye sürecek biçimde söyler.
    (ses, ünlüye kadar geçen süre) döndürür."""
    f0, sp, ap = syllable(text)
    n = len(f0)
    v = np.where(f0 > 0)[0]
    if len(v) == 0:  # tamamen ötümsüz (ör. "şşş")
        v = np.arange(n)
    v0, v1 = v[0], v[-1]
    onset = v0  # ünsüz başlangıcı, çerçeve
    tgt = max(int(dur * 1000 / FP), 8)  # ünlü başından itibaren hedef çerçeve
    tail = n - v0
    edge = 8  # ünlünün başında ve sonunda değişmeden kalan çerçeve
    a, b = v0 + edge, v1 - edge
    if tail < tgt and b > a:
        # ünlünün ortasını uzat
        mid = b - a
        new_mid = mid + (tgt - tail)
        idx = np.concatenate([
            np.arange(0, a),
            a + np.linspace(0, mid, new_mid, endpoint=False),
            np.arange(b, n),
        ])
    else:
        # olduğundan kısa olmalı: ünlü ve sonrasını sıkıştır
        idx = np.concatenate([np.arange(0, v0), v0 + np.linspace(0, tail - 1, max(tgt, 6))])
    i0 = np.floor(idx).astype(int)
    i1 = np.minimum(i0 + 1, n - 1)
    w = (idx - i0)[:, None]
    lsp = np.log(np.maximum(sp, 1e-12))
    nsp = np.exp(lsp[i0] * (1 - w) + lsp[i1] * w)
    nap = ap[i0] * (1 - w) + ap[i1] * w
    voiced = f0[np.round(idx).astype(int).clip(0, n - 1)] > 0
    m = len(idx)
    tt = (np.arange(m) - onset) * FP / 1000.0
    nf = np.full(m, freq)
    # notalar arası kayma
    if prev_freq:
        g = np.clip(tt / 0.05, 0, 1)
        nf = prev_freq * (freq / prev_freq) ** g
    # uzun notalarda hafif titreşim (vibrato)
    if dur > 0.55:
        depth = 0.012 * np.clip((tt - 0.3) / 0.3, 0, 1)
        nf = nf * (1 + depth * np.sin(2 * np.pi * 5.2 * tt))
    nf = np.where(voiced, nf, 0.0)
    nap = np.where(voiced[:, None], nap, np.maximum(nap, 0.999))
    y = pw.synthesize(np.ascontiguousarray(nf), np.ascontiguousarray(nsp), np.ascontiguousarray(nap), SR, FP)
    # yumuşak bitiş
    fade = min(len(y), int(0.03 * SR))
    y[-fade:] *= np.linspace(1, 0, fade)
    vv = y[int(onset * FP / 1000 * SR):]
    rms = np.sqrt(np.mean(vv ** 2)) if len(vv) else 1
    y = y / max(rms, 1e-4) * 0.11
    return y, onset * FP / 1000.0


# ---------------------------------------------------------------- eşlik

CHORDS = {
    "C": "C3 E3 G3", "F": "F2 A3 C4", "G": "G2 B3 D4", "G7": "G2 B3 F4", "Am": "A2 C4 E4",
    "Dm": "D3 F3 A3", "Em": "E3 G3 B3", "D": "D3 F#3 A3", "D7": "D3 F#3 C4", "A7": "A2 C#4 G4", "E7": "E3 G#3 D4",
}


def tone(f, dur, kind="box", amp=0.1):
    t = np.arange(int(dur * SR)) / SR
    if kind == "box":  # müzik kutusu / zil
        y = np.sin(2 * np.pi * f * t) + 0.35 * np.sin(2 * np.pi * 2 * f * t) * np.exp(-t * 6) \
            + 0.15 * np.sin(2 * np.pi * 3.01 * f * t) * np.exp(-t * 9)
        env = np.exp(-t * 3.2)
    elif kind == "bass":
        y = np.sin(2 * np.pi * f * t) + 0.25 * np.sin(2 * np.pi * 2 * f * t)
        env = np.exp(-t * 2.5)
    else:  # akor teli
        y = sum(np.sin(2 * np.pi * f * k * t) / k ** 1.5 for k in (1, 2, 3, 4))
        env = np.exp(-t * 4.0)
    att = np.clip(t / 0.006, 0, 1)
    return y * env * att * amp


def add(buf, y, at):
    i = int(at * SR)
    if i >= len(buf):
        return
    if i < 0:
        y = y[-i:]; i = 0
    j = min(len(buf), i + len(y))
    buf[i:j] += y[: j - i]


# ---------------------------------------------------------------- şarkı

def render(song):
    bpm = song["bpm"]
    beat = 60.0 / bpm
    meter = song.get("meter", 4)
    tr = song.get("transpose", 0)
    events = []  # (zaman, tür, veri)
    t = song.get("intro", 2) * meter * beat  # girişte eşlik çalar
    t0 = t
    lyric_lines = []
    for ln in song["lines"]:
        if "sfx" in ln:
            events.append((t, "sfx", ln["sfx"]))
            t += ln["beats"] * beat
            continue
        syl = ln["l"].replace("-", " ").split()
        notes = ln["n"].split()
        durs = [float(d) for d in ln["d"].split()]
        assert len(notes) == len(durs), (ln, len(notes), len(durs))
        assert len(syl) == sum(1 for n in notes if n != "R"), (ln["l"], len(syl), len([n for n in notes if n != "R"]))
        k = 0
        for n, d in zip(notes, durs):
            if n != "R":
                events.append((t, "syl", (syl[k], midi(n) + tr, d * beat)))
                k += 1
            t += d * beat
        lyric_lines.append(ln["l"].replace("-", ""))
    end = t
    total = end + 2.2 * beat + 1.0
    voice = np.zeros(int(total * SR) + SR)
    music = np.zeros_like(voice)
    prev = None
    prev_end = -1
    for at, kind, data in events:
        if kind == "syl":
            s, m, d = data
            f = hz(m)
            y, on = sing(s, f, d * 0.96, prev if abs(at - prev_end) < 0.05 else None)
            add(voice, y, at - min(on, 0.14))
            add(music, tone(hz(m + 12), min(d, 1.2), "box", 0.022), at)
            prev, prev_end = f, at + d
        else:
            snd = os.path.join(SOUNDS, data + ".wav")
            sr, x = wavfile.read(snd)
            assert sr == SR
            x = x.astype(np.float64) / 32768.0
            x = x / (np.abs(x).max() + 1e-9) * 0.45
            add(voice, x, at)
            prev = None
    # akorlar: ölçü başında bas, diğer vuruşlarda akor; "F,C" = yarım ölçü F, yarım C
    body = song["chords"].split()
    bar = meter * beat
    nbars = int(round((end - t0) / bar + 0.49))
    assert len(body) == nbars, (song["title"], len(body), nbars)
    chords = [body[0]] * song.get("intro", 2) + body
    pulse = 3 if meter == 6 else 1  # 6/8'de vuruş = üç sekizlik
    for i, c in enumerate(chords):
        parts = c.split(",")
        for h, part in enumerate(parts):
            at = t0 - song.get("intro", 2) * bar + i * bar + h * bar / len(parts)
            notes = [hz(midi(n) + tr) for n in CHORDS[part].split()]
            bass = notes[0] / (2 if notes[0] > 120 else 1)
            span = meter // len(parts)
            for b in range(0, span, pulse):
                if b == 0 or (meter == 4 and b == 2 and len(parts) == 1):
                    add(music, tone(bass, bar / len(parts), "bass", 0.07 if b == 0 else 0.045), at + b * beat)
                else:
                    for f in notes[1:]:
                        add(music, tone(f, beat * pulse, "pluck", 0.022), at + b * beat)
    # son akor
    last = [hz(midi(n) + tr) for n in CHORDS[chords[-1].split(",")[-1]].split()]
    for f in last:
        add(music, tone(f, 2.5, "pluck", 0.03), end)
    # karıştır
    bb, aa = butter(2, 90 / (SR / 2), "high")
    voice = lfilter(bb, aa, voice)
    mix = voice + music
    mix = mix[: int((end + 2.0) * SR)]
    fade = int(0.8 * SR)
    mix[-fade:] *= np.linspace(1, 0, fade)
    mix = mix / (np.abs(mix).max() + 1e-9) * 0.89
    return mix, lyric_lines


def L(l, n, d):
    return {"l": l, "n": n, "d": d}


SONGS = {}

# 1) Ezgi: "Ah! vous dirai-je, maman" (18. yy Fransız halk ezgisi, kamu malı)
q7 = "1 1 1 1 1 1 2"
SONGS["sarki_yildiz"] = dict(
    title="Gökteki Yıldız", bpm=100, transpose=2, intro=1,
    chords="C F,C F,C G,C C,F C,G C,F C,G C F,C F,C G,C",
    lines=[
        L("Gök-te bir mi-nik yıl-dız", "C4 C4 G4 G4 A4 A4 G4", q7),
        L("Pı-rıl pı-rıl par-lı-yor", "F4 F4 E4 E4 D4 D4 C4", q7),
        L("Ay-la bir-lik-te gü-ler", "G4 G4 F4 F4 E4 E4 D4", q7),
        L("Bi-ze tat-lı göz kır-par", "G4 G4 F4 F4 E4 E4 D4", q7),
        L("Gök-te bir mi-nik yıl-dız", "C4 C4 G4 G4 A4 A4 G4", q7),
        L("Pı-rıl pı-rıl par-lı-yor", "F4 F4 E4 E4 D4 D4 C4", q7),
    ])

# 2) Ezgi: "Frère Jacques" (geleneksel Fransız ezgisi, kamu malı)
FJ = [
    ("C4 D4 E4 C4", "1 1 1 1"), ("E4 F4 G4", "1 1 2"),
    ("G4 A4 G4 F4 E4 C4", "0.5 0.5 0.5 0.5 1 1"), ("C4 G3 C4", "1 1 2"),
]
SONGS["sarki_robot"] = dict(
    title="Robot Amca", bpm=108, transpose=2, intro=1,
    chords="C " * 16,
    lines=[
        L("Ro-bot am-ca", *FJ[0]), L("Ro-bot am-ca", *FJ[0]),
        L("Kalk ar-tık", *FJ[1]), L("Kalk ar-tık", *FJ[1]),
        L("Bip bip bip bop bop bop", *FJ[2]), L("Bip bip bip bop bop bop", *FJ[2]),
        L("Ding dang dong", *FJ[3]), L("Ding dang dong", *FJ[3]),
        L("Ro-bot am-ca", *FJ[0]), L("Ro-bot am-ca", *FJ[0]),
        L("Dans e-de-lim", *FJ[0]), L("Dans e-de-lim", *FJ[0]),
        L("Bip bip bip bop bop bop", *FJ[2]), L("Bip bip bip bop bop bop", *FJ[2]),
        L("Ding dang dong", *FJ[3]), L("Ding dang dong", *FJ[3]),
    ])

# 3) Ezgi: "Old MacDonald Had a Farm" (geleneksel, kamu malı) + gerçek hayvan sesleri
OM1 = ("G4 G4 G4 D4 E4 E4 D4", "1 1 1 1 1 1 2")
OM2 = ("B4 B4 A4 A4 G4", "1 1 1 1 4")
OM3 = ("D4 G4 G4 G4 D4 E4 E4 D4", "1 1 1 1 1 1 1 1")
OM4 = ("G4 G4 G4 G4 G4 G4 G4 G4", "0.5 0.5 1 0.5 0.5 1 2 2")


def farm(animal, sound, sfx, word):
    return [
        L("Çift-li-ği-miz pek gü-zel", *OM1), L("İ a i a o", *OM2),
        L("O-ra-da bir " + animal + " var", *OM3), L("İ a i a o", *OM2),
        {"sfx": sfx, "beats": 4},
        L(sound, *OM4),
        L("Çift-li-ği-miz pek gü-zel", *OM1), L("İ a i a o", *OM2),
    ]


SONGS["sarki_ciftlik"] = dict(
    title="Çiftlik Şarkısı", bpm=120, transpose=-2, intro=1,
    chords="G C,G D7 G G C,G D7 G G G G G C,G D7 G " * 3,
    lines=farm("i-ne-ği", "Bu-ra-da mö o-ra-da mö", "inek_g", "mö")
    + farm("ke-di-si", "Mi-yav mi-yav mi-yav mi-yav", "kedi_g", "miyav")
    + farm("kö-pe-ği", "Bu-ra-da hav o-ra-da hav", "kopek_g", "hav"),
)

# 4) Ezgi: "Mary Had a Little Lamb" (19. yy Amerikan ezgisi, kamu malı)
M1 = ("E4 D4 C4 D4 E4 E4 E4", "1 1 1 1 1 1 2")
M2 = ("D4 D4 D4 E4 G4 G4", "1 1 2 1 1 2")
M3 = ("E4 D4 C4 D4 E4 E4 E4 E4", "1 1 1 1 1 1 1 1")
M4 = ("D4 D4 E4 D4 C4", "1 1 1 1 4")
SONGS["sarki_kuzu"] = dict(
    title="Minik Kuzu", bpm=104, transpose=2, intro=1,
    chords="C C G C C C G C " * 3,
    lines=[
        L("Mi-nik ku-zu ko-şu-yor", *M1), L("Ko-şu-yor me me der", *M2),
        L("Ye-şil çi-men-de ko-şu-yor", *M3), L("Me me me me der", *M4),
        L("Mi-nik ku-zu a-cık-tı", *M1), L("A-cık-tı ot yi-yor", *M2),
        L("Ham hum ham hum ot-la-rı yer", *M3), L("Me me me me der", *M4),
        L("Mi-nik ku-zu yo-rul-du", *M1), L("Yo-rul-du u-yu-yor", *M2),
        L("An-ne-si-ne sa-rı-lı-yor", *M3), L("İ-yi ge-ce-ler", *M4),
    ])

# 5) Ezgi: "Row, Row, Row Your Boat" (1852, kamu malı) — 6/8, vuruş = sekizlik
R1 = ("C4 C4 C4 D4 E4", "3 3 2 1 3")
R2 = ("E4 D4 E4 F4 G4", "2 1 2 1 6")
R3 = ("C5 C5 C5 G4 G4 G4 E4 E4 E4 C4 C4 C4", "1 1 1 1 1 1 1 1 1 1 1 1")
R4 = ("G4 F4 E4 D4 C4", "2 1 2 1 6")
SONGS["sarki_kurek"] = dict(
    title="Kürek Çek", bpm=200, meter=6, transpose=2, intro=1,
    chords="C C C C C C G C " * 2,
    lines=[
        L("Çek çek kü-re-ği", *R1), L("Ma-vi de-niz-de", *R2),
        L("Şap şap şap şap şap şap şıp şıp şıp şıp şıp şıp", *R3), L("Ne gü-zel bir gün", *R4),
        L("Bak bak ba-lık-lar", *R1), L("Su-da yü-zü-yor", *R2),
        L("Blup blup blup blup blup blup blup blup blup blup blup blup", *R3), L("Bi-ze el sal-lar", *R4),
    ])

# 6) Ezgi: Brahms, "Wiegenlied" op. 49 no. 4 (1868, kamu malı) — ninni
SONGS["sarki_ninni"] = dict(
    title="Ninni", bpm=84, meter=3, transpose=0, intro=1,
    chords="C C C G7 G7 G7 G7 C C F C G7 C F C G7,C",
    lines=[
        L("Ni-ni ni", "E4 E4 G4", "0.5 0.5 2"),
        L("Ni-ni ni", "E4 E4 G4", "0.5 0.5 2"),
        L("Yat-ta-cı-ğın sı-cak-cık", "E4 G4 C5 B4 A4 A4 G4", "0.5 0.5 1 1 1 1 1"),
        L("Yas-tı-ğın yu-mu-şa-cık", "D4 E4 F4 D4 D4 E4 F4", "0.5 0.5 2 0.5 0.5 0.5 1.5"),
        L("Ka-pa gö-zü-nü ar-tık", "D4 F4 B4 A4 G4 B4 C5", "0.5 0.5 1 1 0.5 0.5 2"),
        L("Ay de-de gü-lü-yor", "C4 C4 C5 A4 F4 G4", "0.5 0.5 2 0.5 0.5 2"),
        L("Yıl-dız-lar par-lı-yor", "E4 C4 F4 G4 A4 G4", "0.5 0.5 2 0.5 0.5 2"),
        L("Ni-ni ni-ni ni-ni", "C4 C4 C5 A4 F4 G4", "0.5 0.5 2 0.5 0.5 2"),
        L("Gü-zel rü-ya-lar gör", "E4 C4 F4 E4 D4 C4", "0.5 0.5 2 0.5 0.5 2"),
    ])

# 7) Bu proje için yazılmış ezgi — diş fırçalama
D7 = "1 1 1 1 1 1 2"
SONGS["sarki_dis"] = dict(
    title="Diş Fırçalama", bpm=112, transpose=2, intro=1,
    chords="C C G G,C C,F C,F G G,C C C G G,C",
    lines=[
        L("Fır-ça fır-ça diş-le-rim", "C4 C4 E4 E4 G4 G4 E4", D7),
        L("Pı-rıl pı-rıl ol-sun-lar", "F4 F4 D4 D4 B3 B3 C4", D7),
        L("Yu-ka-rı-dan a-şa-ğı", "E4 E4 F4 F4 G4 G4 A4", D7),
        L("Sa-ğa so-la fırç fırç fırç", "G4 F4 E4 D4 E4 D4 C4", D7),
        L("Şır şır şır çal-ka-la-rım", "C4 C4 E4 E4 G4 G4 E4", D7),
        L("Bem-be-yaz ol-du diş-ler", "G4 F4 E4 D4 E4 D4 C4", D7),
    ])

# 8) Bu proje için yazılmış ezgi — robot dansı
B1 = ("C4 E4 G4 G4 E4 C4", "1 1 1 1 1 3")
B2 = ("D4 F4 A4 A4 F4 D4", "1 1 1 1 1 3")
B3 = ("E4 G4 C5 C5 B4 A4", "1 1 1 1 1 3")
B4 = ("G4 C5 G4 C5 G4 C4 R", "0.5 0.5 0.5 0.5 1 1 4")


def dance(a, b):
    return [L(a, *B1), L(b, *B2), L("Ro-bot gi-bi dans et", *B3), L("Bip bop bip bop bip bop", *B4)]


SONGS["sarki_dans"] = dict(
    title="Robot Dansı", bpm=116, transpose=0, intro=1,
    chords="C C Dm Dm C Am G C " * 4,
    lines=dance("Ba-şı-mı sal-la-rım", "Sal-la sal-la sal-la")
    + dance("El-le-rim şap şap şap", "Çır-pa çır-pa çır-pa")
    + dance("A-yak-la-rım tap tap", "Te-pin te-pin te-pin")
    + dance("Dö-ne-rim dö-ne-rim", "Fır fır fır fır fır fır"),
)


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    only = set(sys.argv[2:])
    meta = []
    for key, song in SONGS.items():
        if only and key not in only:
            continue
        y, lines = render(song)
        pcm = (np.clip(y, -1, 1) * 32767).astype(np.int16)
        wavfile.write(os.path.join(out, key + ".wav"), SR, pcm)
        meta.append({"n": song["title"], "f": key, "lyr": "\n".join(lines), "sec": round(len(y) / SR, 1)})
        print(key, round(len(y) / SR, 1), "sn", os.path.getsize(os.path.join(out, key + ".wav")) // 1024, "KB", file=sys.stderr)
    print(json.dumps(meta, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
