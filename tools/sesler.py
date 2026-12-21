"""Robot Ses hayvan ve taşıt seslerini sıfırdan sentezler (kayıt kullanmaz).

Kaynak-süzgeç yöntemi: harmonikler toplanır, her harmoniğin gücü o andaki
formant (ağız/gırtlak rezonansı) eğrisine göre ayarlanır; gerekirse gürültü eklenir.
Çıktı: 22050 Hz, mono, 16 bit WAV.  Kullanım: python3 tools/sesler.py <çıktı klasörü>
"""
import sys, os, wave
import numpy as np
from scipy.signal import butter, sosfilt

SR = 22050
rng = np.random.default_rng(7)


def t_axis(dur):
    return np.arange(int(dur * SR)) / SR


def curve(points, dur):
    """[(zaman_oranı, değer), ...] noktalarından yumuşak eğri."""
    t = t_axis(dur) / dur
    xs, ys = zip(*points)
    return np.interp(t, xs, ys)


def env(dur, a=0.02, r=0.08, shape=None):
    n = int(dur * SR)
    e = np.ones(n)
    na, nr = max(1, int(a * SR)), max(1, int(r * SR))
    e[:na] = np.linspace(0, 1, na)
    e[-nr:] *= np.linspace(1, 0, nr)
    if shape is not None:
        e *= curve(shape, dur)
    return e


def voice(dur, f0, formants, vib=(0, 0), jitter=0.0, bright=1.0, maxh=60):
    """f0: Hz dizisi; formants: [(F_dizisi_veya_sayı, bant_genişliği, kazanç), ...]"""
    n = int(dur * SR)
    t = t_axis(dur)
    f = np.asarray(f0, float) * (1 + vib[1] * np.sin(2 * np.pi * vib[0] * t))
    if jitter:
        f = f * (1 + jitter * np.convolve(rng.standard_normal(n), np.ones(200) / 200, 'same'))
    ph = 2 * np.pi * np.cumsum(f) / SR
    out = np.zeros(n)
    for k in range(1, maxh + 1):
        fk = f * k
        ok = fk < SR / 2 - 500
        if not ok.any():
            break
        g = np.zeros(n)
        for F, bw, gain in formants:
            F = np.broadcast_to(np.asarray(F, float), (n,))
            g += gain / (1 + ((fk - F) / bw) ** 2)
        out += ok * g * np.sin(k * ph) / (k ** (0.5 / bright))
    return out


def noise(dur, lo, hi, order=4):
    x = rng.standard_normal(int(dur * SR))
    sos = butter(order, [lo, hi], btype='band', fs=SR, output='sos')
    return sosfilt(sos, x)


def lowpass(x, f):
    return sosfilt(butter(4, f, btype='low', fs=SR, output='sos'), x)


def sil(d):
    return np.zeros(int(d * SR))


def cat(*parts):
    return np.concatenate(parts)


def norm(x, peak=0.9):
    m = np.max(np.abs(x))
    return x * (peak / m) if m > 0 else x


# ---------------------------------------------------------------- hayvanlar

def kedi():
    d = 0.95
    f0 = curve([(0, 520), (0.25, 780), (0.55, 720), (1, 430)], d)
    F1 = curve([(0, 350), (0.35, 900), (0.7, 750), (1, 400)], d)
    F2 = curve([(0, 2300), (0.35, 1500), (0.7, 1200), (1, 900)], d)
    x = voice(d, f0, [(F1, 120, 1), (F2, 180, 0.6), (3200, 300, 0.25)], vib=(6, 0.015), jitter=0.01)
    return x * env(d, 0.05, 0.25, [(0, 0.5), (0.3, 1), (0.8, 0.8), (1, 0.3)])


def bark():
    d = 0.17
    f0 = curve([(0, 520), (0.3, 470), (1, 300)], d)
    x = voice(d, f0, [(800, 180, 1), (1500, 250, 0.7), (2800, 400, 0.3)], jitter=0.04, bright=1.5)
    x = norm(x) + 0.35 * norm(noise(d, 400, 3500))
    return x * env(d, 0.004, 0.09, [(0, 1), (0.25, 1), (1, 0.2)])


def kopek():
    return cat(bark(), sil(0.16), bark() * 0.9, sil(0.05))


def inek():
    d = 1.7
    f0 = curve([(0, 105), (0.2, 135), (0.7, 125), (1, 95)], d)
    F1 = curve([(0, 300), (0.3, 650), (1, 450)], d)
    x = voice(d, f0, [(F1, 90, 1), (900, 120, 0.6), (2400, 300, 0.15)], vib=(4, 0.01), jitter=0.01, maxh=80)
    x = lowpass(norm(x), 1400) + 0.03 * norm(noise(d, 200, 1500))
    return x * env(d, 0.12, 0.35, [(0, 0.6), (0.25, 1), (0.8, 0.9), (1, 0.4)])


def koyun():
    d = 1.1
    f0 = curve([(0, 260), (0.3, 300), (1, 240)], d)
    x = voice(d, f0, [(550, 110, 1), (1850, 200, 0.6), (2700, 300, 0.25)], vib=(7.5, 0.06), jitter=0.02)
    trem = 0.55 + 0.45 * np.sin(2 * np.pi * 7.5 * t_axis(d))
    return x * trem * env(d, 0.06, 0.3)


def keci():
    d = 0.9
    f0 = curve([(0, 330), (0.4, 380), (1, 300)], d)
    x = voice(d, f0, [(600, 120, 1), (2000, 220, 0.7)], vib=(11, 0.08), jitter=0.04)
    trem = 0.5 + 0.5 * np.sin(2 * np.pi * 11 * t_axis(d))
    return x * trem * env(d, 0.03, 0.25)


def quack():
    d = 0.2
    f0 = curve([(0, 330), (1, 260)], d)
    x = voice(d, f0, [(1000, 150, 1), (1600, 200, 1), (2600, 300, 0.5)], jitter=0.05, bright=2)
    x = norm(np.tanh(3 * norm(x)))
    return x * env(d, 0.01, 0.08)


def ordek():
    return cat(quack(), sil(0.1), quack(), sil(0.1), quack() * 0.85, sil(0.05))


def civciv():
    parts = []
    for i in range(4):
        d = 0.09
        f = curve([(0, 3200), (0.5, 4300), (1, 3600)], d)
        parts += [np.sin(2 * np.pi * np.cumsum(f) / SR) * env(d, 0.01, 0.04), sil(0.12 + 0.03 * i)]
    return cat(*parts)


def kus():
    parts = []
    for i in range(6):
        d = 0.07 + 0.02 * (i % 2)
        f = curve([(0, 2800 + 300 * (i % 3)), (1, 5000 - 200 * i)], d)
        f = f * (1 + 0.05 * np.sin(2 * np.pi * 60 * t_axis(d)))
        parts += [np.sin(2 * np.pi * np.cumsum(f) / SR) * env(d, 0.005, 0.03), sil(0.05)]
    return cat(*parts, sil(0.1))


def horoz():
    d = 1.6
    f0 = curve([(0, 450), (0.12, 600), (0.2, 520), (0.35, 700), (0.75, 680), (1, 480)], d)
    F1 = curve([(0, 450), (0.3, 800), (1, 600)], d)
    x = voice(d, f0, [(F1, 150, 1), (1600, 250, 0.7), (2900, 300, 0.4)], vib=(9, 0.02), jitter=0.03, bright=1.6)
    x = norm(np.tanh(2 * norm(x)))
    return x * env(d, 0.03, 0.3, [(0, 0.6), (0.12, 0.9), (0.2, 0.4), (0.3, 1), (0.85, 0.9), (1, 0.4)])


def baykus():
    def hoo(d, f):
        fr = curve([(0, f * 1.05), (1, f * 0.92)], d)
        x = np.sin(2 * np.pi * np.cumsum(fr) / SR) + 0.15 * np.sin(4 * np.pi * np.cumsum(fr) / SR)
        return x * env(d, 0.06, 0.15)
    return cat(hoo(0.32, 420), sil(0.2), hoo(0.55, 400), sil(0.1))


def kurbaga():
    d = 0.35
    t = t_axis(d)
    f0 = curve([(0, 180), (1, 140)], d)
    x = voice(d, f0, [(500, 150, 1), (1300, 250, 0.6)], bright=2)
    pulses = (np.sin(2 * np.pi * 28 * t) > 0.2).astype(float)
    y = x * pulses * env(d, 0.01, 0.1)
    return cat(y, sil(0.18), y * 0.9, sil(0.05))


def ari():
    d = 1.6
    f0 = curve([(0, 210), (0.5, 240), (1, 220)], d)
    x = voice(d, f0, [(700, 400, 1), (2500, 800, 0.5)], vib=(5, 0.03), bright=3, maxh=40)
    return x * env(d, 0.15, 0.3, [(0, 0.5), (0.4, 1), (0.7, 0.7), (1, 0.9)])


def at():
    d = 1.4
    f0 = curve([(0, 900), (0.25, 1100), (0.6, 800), (1, 500)], d)
    vr = curve([(0, 0.02), (0.4, 0.09), (1, 0.12)], d)
    t = t_axis(d)
    f = f0 * (1 + vr * np.sin(2 * np.pi * 12 * t))
    x = voice(d, f, [(1200, 250, 1), (2400, 350, 0.6)], jitter=0.02, bright=1.3, maxh=15)
    snort = norm(noise(0.35, 300, 1500)) * env(0.35, 0.01, 0.2) * 0.5
    return cat(x * env(d, 0.04, 0.4), sil(0.15), snort)


def aslan():
    d = 1.6
    f0 = curve([(0, 90), (0.3, 140), (1, 70)], d)
    x = voice(d, f0, [(400, 150, 1), (900, 200, 0.6)], jitter=0.06, bright=2, maxh=100)
    t = t_axis(d)
    growl = 0.7 + 0.3 * np.sin(2 * np.pi * 28 * t)
    y = norm(x) * growl + 0.4 * norm(noise(d, 150, 1200))
    return lowpass(np.tanh(1.5 * norm(y)), 1800) * env(d, 0.15, 0.6, [(0, 0.4), (0.3, 1), (1, 0.5)])


def domuz():
    def oink():
        d = 0.22
        f0 = curve([(0, 170), (0.4, 210), (1, 150)], d)
        x = voice(d, f0, [(350, 120, 1), (1000, 180, 0.5), (2200, 300, 0.3)], jitter=0.08, bright=2)
        return np.tanh(2 * norm(x)) * env(d, 0.01, 0.08)
    return cat(oink(), sil(0.12), oink() * 0.9, sil(0.05))


def fil():
    d = 1.3
    f0 = curve([(0, 380), (0.2, 520), (0.7, 560), (1, 430)], d)
    x = voice(d, f0, [(800, 250, 1), (1600, 300, 0.9), (3000, 500, 0.5)], vib=(7, 0.03), jitter=0.02, bright=3)
    x = np.tanh(3 * norm(x))
    return x * env(d, 0.08, 0.3, [(0, 0.5), (0.2, 1), (1, 0.7)])


def yilan():
    d = 1.4
    return norm(noise(d, 3500, 9000)) * env(d, 0.15, 0.4, [(0, 0.6), (0.5, 1), (1, 0.8)])


def fare():
    parts = []
    for i in range(3):
        d = 0.1
        f = curve([(0, 3500), (0.5, 4200), (1, 3800)], d)
        parts += [np.sin(2 * np.pi * np.cumsum(f) / SR) * env(d, 0.01, 0.05), sil(0.09)]
    return cat(*parts)


# ---------------------------------------------------------------- taşıtlar ve eğlenceli sesler

def tone(d, f, wave_='sine'):
    ph = 2 * np.pi * np.cumsum(np.broadcast_to(np.asarray(f, float), (int(d * SR),))) / SR
    if wave_ == 'square':
        return np.tanh(4 * np.sin(ph))
    return np.sin(ph)


def tren():
    d = 1.4
    x = 0.6 * tone(d, 587) + 0.5 * tone(d, 740) + 0.3 * tone(d, 880) + 0.15 * norm(noise(d, 500, 3000))
    whistle = x * env(d, 0.06, 0.3, [(0, 0.8), (0.45, 1), (0.5, 0.5), (0.55, 1), (1, 1)])
    chug = []
    for i in range(6):
        b = norm(noise(0.12, 200, 2000)) * env(0.12, 0.005, 0.1) * (1 if i % 2 == 0 else 0.6)
        chug += [b, sil(0.1)]
    return cat(whistle, sil(0.1), *chug)


def araba():
    def honk(d):
        return (tone(d, 415, 'square') + tone(d, 523, 'square')) * env(d, 0.01, 0.05)
    return cat(honk(0.25), sil(0.12), honk(0.45))


def itfaiye():
    d = 2.2
    t = t_axis(d)
    f = 900 + 350 * np.sign(np.sin(2 * np.pi * 1.6 * t))
    f = np.convolve(f, np.ones(300) / 300, 'same')
    return (tone(d, f, 'square') * 0.7 + tone(d, f * 2) * 0.2) * env(d, 0.03, 0.15)


def ucak():
    d = 2.2
    x = norm(noise(d, 200, 1500)) * 0.7 + norm(noise(d, 2000, 6000)) * 0.3
    hum = tone(d, curve([(0, 180), (1, 150)], d)) * 0.3
    return (x + hum) * env(d, 0.6, 0.8, [(0, 0.2), (0.5, 1), (1, 0.3)])


def saat():
    parts = []
    for i in range(6):
        d = 0.03
        f = 2500 if i % 2 == 0 else 1900
        parts += [tone(d, f) * env(d, 0.001, 0.025) + 0.3 * norm(noise(d, 2000, 6000)) * env(d, 0.001, 0.02), sil(0.32)]
    return cat(*parts)


def zil():
    d = 1.6
    t = t_axis(d)
    x = sum(a * np.sin(2 * np.pi * f * t) * np.exp(-t * dec)
            for f, a, dec in [(880, 1, 2.5), (1760, 0.5, 3.5), (2640, 0.3, 5), (2217, 0.2, 4)])
    return x * env(d, 0.002, 0.1)


def boing():
    d = 0.7
    t = t_axis(d)
    f = 180 + 220 * np.exp(-t * 6) * (1 + 0.5 * np.sin(2 * np.pi * 14 * t))
    return tone(d, f) * np.exp(-t * 3.5) * env(d, 0.003, 0.1)


def alkis():
    d = 2.0
    n = int(d * SR)
    x = np.zeros(n)
    for _ in range(140):
        s = int(rng.uniform(0, d - 0.03) * SR)
        c = norm(noise(0.025, 800, 6000)) * env(0.025, 0.001, 0.02) * rng.uniform(0.3, 1)
        x[s:s + len(c)] += c
    return x * env(d, 0.15, 0.5)


def robot():
    parts = []
    for f in [880, 660, 990, 520, 1320]:
        parts += [tone(0.09, f, 'square') * 0.6 * env(0.09, 0.003, 0.02), sil(0.04)]
    d = 0.5
    f = curve([(0, 300), (1, 900)], d) * (1 + 0.1 * np.sin(2 * np.pi * 30 * t_axis(d)))
    return cat(*parts, tone(d, f, 'square') * 0.5 * env(d, 0.01, 0.1))


SOUNDS = {
    'kedi': kedi, 'kopek': kopek, 'inek': inek, 'koyun': koyun, 'keci': keci, 'ordek': ordek,
    'civciv': civciv, 'kus': kus, 'horoz': horoz, 'baykus': baykus, 'kurbaga': kurbaga, 'ari': ari,
    'at': at, 'aslan': aslan, 'domuz': domuz, 'fil': fil, 'yilan': yilan, 'fare': fare,
    'tren': tren, 'araba': araba, 'itfaiye': itfaiye, 'ucak': ucak, 'saat': saat, 'zil': zil,
    'boing': boing, 'alkis': alkis, 'robot': robot,
}


def write(path, x):
    x = norm(x, 0.89)
    x = np.concatenate([np.zeros(int(0.02 * SR)), x, np.zeros(int(0.05 * SR))])
    pcm = (np.clip(x, -1, 1) * 32767).astype('<i2')
    with wave.open(path, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(pcm.tobytes())


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'sounds'
    os.makedirs(out, exist_ok=True)
    for name, fn in SOUNDS.items():
        write(os.path.join(out, name + '.wav'), fn())
        print(name)
