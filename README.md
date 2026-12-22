# Pokapu

Bluetooth hoparlörlü robot kafası için Android uygulaması. Robotun adı **Pokapu**; Yusuf'la
selamlaşır, okulda neler yaptığını sorar, anlattıklarına tepki verir. Ebeveyn telefondan düğmeye
basar, Pokapu hoparlörden konuşur ve ekrandaki yüzün ağzı sesle birlikte oynar.

Uygulamada telefonun ses motoru kullanılmaz: bütün cümleler önceden hazırlanmış ses dosyalarıdır.

## Ekran

En üstte “Pokapu” yazısının yanında 🔊 ses ayarı (telefonun ses seviyesinden bağımsız, hatırlanır), altında Pokapu'nun yüzü ve beş sekme vardır. Bir şey çalarken yüzün altında sarma çubuğu çıkar: ⏪ / ⏩ (programda 10, kısa cümlede 3 saniye), kaydırılabilir çubuk, kalan süre ve Dur. En alttaki tepki şeridi Otomatik dışındaki sekmelerde görünür.

| Sekme | İçerik |
|---|---|
| 👋 Merhaba | Üstteki seçiciyle beş bölüm: ☀️ Sabah (Günaydın, rüya, kahvaltı, iyi akşamlar) · 🏠 Hoş geldin (her basışta başka bir cümle; ardından beşlik, sarılma, “Okul nasıldı?”) · 💛 Duygular (Nasılsın? → Mutlu / Üzgün / Kızgın / Yorgun / Bir yerim acıyor; altında teselli cümleleri) · ✋ Selam oyunu (beşlik, yumruk, el sallama, robot selamı, sarılma) · 👋 Tanışma |
| 🏫 Okul | 11 soru (“Sıradaki soru” düğmesi sırayla ilerler) ve bitiş cümleleri |
| 🧼 Günlük | Diş fırçalama, el yıkama, yemek, oyuncak toplama, giyinme, uyku vakti |
| 🎲 Oyun | Üstteki seçiciyle: 🦁 Hayvanlar · 👂 Sesler · 🤸 Hareket · 🔢 Sayılar; her oyunun Başlat / Bitti düğmeleri kendi kartında. Hayvan tahmin: Pokapu bir hayvanı taklit eder, Yusuf tahmin eder (Bildi / Yanlış / İpucu / Cevap / Gerçek ses). “Sıra sende”: Yusuf taklit eder, Pokapu tahmin eder. “Bu ses ne?”: 12 gerçek ses (tren, uçak, kapı zili…), Yusuf tahmin eder. “Pokapu diyor ki”: 10 hareket (zıpla, dön, uçak ol, heykel ol…), her biri kendi sesiyle. |
| ✨ Otomatik | Üstteki seçiciyle: 🧩 Akışım · 📚 Hikayeler · 🎲 Oyunlar · ☀️ Selamlaşma · 🌙 Uyku. Yeni sesler inerken kaç tanesinin indiği görünür (Ayarlar'da da). 🧩 Akışım: etkinlikleri seçip sıralayın, toplam ve kalan süre görünür. Kendiliğinden akan programlar: ☀️ Sabah selamı, 🏠 Okul dönüşü, Oyun saati, Okul sohbeti, Hayvan oyunu, Sayma, Bu ses ne?, Pokapu diyor ki ve altı efektli hikaye (Uzaya yolculuk, Kayıp yavru tavşan, Uykucu yıldız Işıltı, Pokapu denizin altında, Çiftlikte bir gün, Yağmurlu gün); cevap beklenirken sahnenin ortam sesi kısık sürer. 🌙 Uyku modu: yağmur, deniz, gece ya da müzik kutusu ninnisi 15/30/45 dakika çalar, sonunda yavaşça kapanır; istenirse önce Işıltı masalı (ekran kararır, ses telefon uyusa da sürer). “👂 Pokapu dinlesin” açıksa mikrofonla Yusuf'un cevap verip susmasını bekler (yalnızca ses yüksekliğine bakar; kaydetmez, göndermez), kapalıysa süreyle bekler. |

Tepki şeridi: “Sonra ne oldu?”, “Puku puku!”, “Aferin!” … ve “➕ Daha fazla” paneli
(kısa cevaplar, nezaket sözleri, vedalaşma).

## Dosyalar

| Dosya | Ne işe yarar |
|---|---|
| `pokapu.json` | Sekmeler, bölümler, düğme adları ve hangi düğmenin hangi sesi çaldığı. `version` artırılınca uygulama yeni listeyi APK kurmadan alır. |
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
