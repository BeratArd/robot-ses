# Pokapu

Bluetooth hoparlörlü robot kafası için Android uygulaması. Robotun adı **Pokapu**; Yusuf'la
selamlaşır, okulda neler yaptığını sorar, anlattıklarına tepki verir. Ebeveyn telefondan düğmeye
basar, Pokapu hoparlörden konuşur ve ekrandaki yüzün ağzı sesle birlikte oynar.

Uygulamada telefonun ses motoru kullanılmaz: bütün cümleler önceden hazırlanmış ses dosyalarıdır.

## Ekran

En üstte “Pokapu” yazısının yanında 🔊 ses ayarı (telefonun ses seviyesinden bağımsız, hatırlanır), altında Pokapu'nun yüzü ve beş sekme vardır. Bir şey çalarken yüzün altında sarma çubuğu çıkar: ⏪ / ⏩ (programda 10, kısa cümlede 3 saniye), kaydırılabilir çubuk, kalan süre, ⏸ duraklat / sürdür ve ■ dur. Pokapu'nun kafasına dokununca kendini tanıtır. En alttaki tepki şeridi Otomatik dışındaki sekmelerde görünür.

| Sekme | İçerik |
|---|---|
| 👋 Merhaba | Üstteki seçiciyle dört bölüm: ☀️ Sabah (Günaydın, rüya, kahvaltı) · 🏠 Hoş geldin (her basışta başka bir cümle; ardından beşlik, sarılma, “Okul nasıldı?”; İyi akşamlar) · 💛 Duygular (Nasılsın? → Mutlu / Üzgün / Kızgın / Yorgun / Bir yerim acıyor; altında teselli cümleleri) · ✋ Selam oyunu (beşlik, yumruk, el sallama, robot selamı, sarılma) |
| 🏫 Okul | 11 soru (“Sıradaki soru” düğmesi sırayla ilerler) ve bitiş cümleleri |
| 🧼 Günlük | 🧼 Temizlik (diş, el, tuvalet, banyo) · 🍽️ Sofra (yemek, su) · 👕 Hazırlanma (giyinme, dışarı, araba) · 🏡 Evde (oyuncak toplama, paylaşma, uyku). Her işin altında 🙅 İstemiyor (ikna) ve 🎉 Bitti (övgü); altısında 🤝 Birlikte yapalım: adım adım yol gösteren kısa program. |
| 🎲 Oyun | Üstteki seçiciyle: 🦁 Hayvanlar · 👂 Sesler · 🤸 Hareket · 🔢 Sayılar · 🔎 Bul getir (10 görev) · 🎵 Söz oyunları (8 bilmece, 6 tekerleme); her oyunun Başlat / Bitti düğmeleri kendi kartında. Hayvan tahmin: Pokapu bir hayvanı taklit eder, Yusuf tahmin eder (Bildi / Yanlış / İpucu / Cevap / Gerçek ses). “Sıra sende”: Yusuf taklit eder, Pokapu tahmin eder. “Bu ses ne?”: 12 gerçek ses (tren, uçak, kapı zili…), Yusuf tahmin eder. “Pokapu diyor ki”: 10 hareket (zıpla, dön, uçak ol, heykel ol…), her biri kendi sesiyle. |
| ✨ Otomatik | 🧩 Akışım (etkinlikleri seçip sıralayın; toplam ve kalan süre görünür) · 📚 Hikayeler (3 seçmeli, 6 dinleme) · 🎲 Programlar (Ne oynayalım?, oyunlar, sabah selamı, okul dönüşü, okul sohbeti) · 🌙 Uyku (yağmur, deniz, gece ya da ninni; 15/30/45 dk, sonunda yavaşça kapanır). “👂 Pokapu dinlesin” açıksa mikrofonla Yusuf'un susmasını bekler (kaydetmez, göndermez), kapalıysa süreyle bekler. |

Tepki şeridi: “Sonra ne oldu?”, “Puku puku!”, “Aferin!” … ve “➕ Daha fazla” paneli
(kısa cevaplar, nezaket sözleri, vedalaşma).

## Seçimler

“🙋 Yusuf seçsin” açıkken hikaye ve oyunlarda seçim yerine gelince ekranda seçenekler açılır; Yusuf söyler, ebeveyn basar.
Hikayede seçilmezse soru bir kez yinelenir, sonra Pokapu kendisi seçer; oyunda cevabı söyleyip sürer. Anahtar kapalıyken
hikaye soru sormadan, düz bir hikaye gibi akar (“Hadi atla gidelim!”) ve yolu her seferinde değişir; oyunlar da kendiliğinden akar. Geri sarılınca seçim yeniden sorulur.
Seçmeli hikayelerin her birinde üç yerde üçer seçenek vardır (27 yol); önceki seçimler hikayenin sonunu da değiştirir.

## Dosyalar

| Dosya | Ne işe yarar |
|---|---|
| `icerik.json` | Uygulama 3.8 ve sonrası: sekmeler, bölümler, düğmeler, programlar. `version` artırılınca uygulama yeni listeyi APK kurmadan alır. `tools/etkilesim.py` kurar, `tools/icerik.py` denetler. |
| `pokapu.json` | 3.7 ve öncesi aynı işi bu dosyayla yapar. `tools/etkilesim.py` de temel olarak bunu okur. |
| `hikayeler/*.txt` | Metinler. Seçmeli hikayeler (`tur: secmeli`) ve oyun cümleleri (`tur: kutu`) `tools/secmeli.py` ile seslendirilir. |
| `hikayeler/cesit*.txt` | Sık kullanılan cümlelerin başka söyleyişleri. `tools/hikaye.py` seslendirir, `tools/cesit.py` `pokapu.json` içindeki `alt` listesine yazar; uygulama her seferinde bir öncekinden farklı birini seçer. |
| `pokapu/*.ogg` | Pokapu'nun sesleri (mono, 44,1 kHz Ogg Vorbis). Uygulamada olmayan bir ses ilk basışta buradan indirilir. |
| `update.json` | En yeni APK'nın sürümü, adresi ve SHA-256 özeti. |
| `apk/RobotSes.apk` | En yeni APK. |
| `content.json` | Yalnızca eski 2.x sürümleri içindir: onlar güncellemeye bakmadan önce bu dosyayı okur. Yeni uygulama kullanmaz. |

Uygulama yalnızca `raw.githubusercontent.com/BeratArd/robot-ses/` altından indirir, yönlendirmeleri izlemez,
APK'nın özetini denetler. Android ayrıca yeni APK'nın aynı anahtarla imzalandığını denetler.

## Ses

Pokapu'nun sesi [Fish Audio](https://fish.audio) üzerindeki topluluk sesi **“Çocuk Sesi”** ile üretilmiştir.
Ücretsiz katmanla üretildiği için yalnızca kişisel, ticari olmayan kullanım içindir.

## Ses efektleri

Bütün efektler ve ortam sesleri [Freesound](https://freesound.org)'daki **CC0 (kamu malı)** gerçek kayıtlardan seçilip
temizlenmiştir (78 efekt). Liste, kaynak bağlantıları ve kaydedenler: [`efektler/BENIOKU.md`](efektler/BENIOKU.md).
Oyunda çalınan gerçek hayvan sesleri `pokapu/fx_*.ogg`, efektli hikaye ve oyun sesleri `pokapu/hk_*.ogg` dosyalarıdır.

## Efektli hikaye yazmak

Hikayeler `hikayeler/*.txt` dosyalarında, efekt işaretleriyle yazılır ve `tools/hikaye.py` ile seslendirilip
karıştırılır (efektler kelimelere oturtulur, ortam sesi konuşma altında kısılır). Ayrıntılar:
[`hikayeler/BENIOKU.md`](hikayeler/BENIOKU.md).

## Derleme

`android/build.sh` (aapt, javac, dalvik-exchange, zipalign, apksigner). İmza anahtarı depoda **yoktur**;
`KEYSTORE=/yol/robotses.keystore ./android/build.sh` ile verilir.
