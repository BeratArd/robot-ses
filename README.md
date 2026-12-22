# Pokapu

Bluetooth hoparlörlü robot kafası için Android uygulaması. Robotun adı **Pokapu**; Yusuf'la
selamlaşır, okulda neler yaptığını sorar, anlattıklarına tepki verir. Ebeveyn telefondan düğmeye
basar, Pokapu hoparlörden konuşur ve ekrandaki yüzün ağzı sesle birlikte oynar.

Uygulamada telefonun ses motoru kullanılmaz: bütün cümleler önceden hazırlanmış ses dosyalarıdır.

## Ekran

Üstte Pokapu'nun yüzü, altında altı sekme, en altta hep görünen tepki şeridi vardır.

| Sekme | İçerik |
|---|---|
| 👋 Merhaba | Tanışma, Günaydın (Evet / Hayır cevabına göre iki ayrı karşılık), Hoş geldin, Nasılsın? |
| 🏫 Okul | 11 soru (“Sıradaki soru” düğmesi sırayla ilerler) ve bitiş cümleleri |
| 🤗 Üzgün | Teselli cümleleri |
| 🪥 Günlük | Diş fırçalama, el yıkama, yemek, oyuncak toplama, giyinme, uyku vakti |
| 🎲 Oyun | Hayvan tahmin: Pokapu bir hayvanı taklit eder, Yusuf tahmin eder (Bildi / Yanlış / İpucu / Cevap). “Sıra sende”: Yusuf taklit eder, Pokapu tahmin eder. |
| ✨ Otomatik | 🧩 Akışım: etkinlikleri seçip sıralayın, toplam ve kalan süre görünür. Kendiliğinden akan programlar: Oyun saati, Okul sohbeti, Hayvan oyunu, Sayma ve üç hikaye (Uzaya yolculuk, Kayıp yavru tavşan, Uykucu yıldız Işıltı). “👂 Pokapu dinlesin” açıksa mikrofonla Yusuf'un cevap verip susmasını bekler (yalnızca ses yüksekliğine bakar; kaydetmez, göndermez), kapalıysa süreyle bekler. |

Tepki şeridi: “Sonra ne oldu?”, “Puku puku!”, “Aferin!” … ve “➕ Daha fazla” paneli
(kısa cevaplar, nezaket sözleri, vedalaşma).

## Dosyalar

| Dosya | Ne işe yarar |
|---|---|
| `pokapu.json` | Sekmeler, bölümler, düğme adları ve hangi düğmenin hangi sesi çaldığı. `version` artırılınca uygulama yeni listeyi APK kurmadan alır. |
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

`pokapu/sfx_*.ogg` dosyalarının bir kısmı (roket, parıltı, sihir, zıplama, kutlama, doğru/yanlış, başla, emniyet kemeri,
müzik kutusu) bu proje için sıfırdan sentezlenmiştir. Doğal sesler, [ESC-50](https://github.com/karolpiczak/ESC-50)
veri setinde **CC0 (kamu malı)** olarak işaretli Freesound kayıtlarından kesilip temizlenmiştir:

| Dosya | Kaynak | Kaydeden |
|---|---|---|
| `sfx_gercek_kopek.ogg` | [Dog Bark 4.wav](http://www.freesound.org/people/esperri/sounds/118964/) | esperri |
| `sfx_gercek_kedi.ogg` | [Cat meow](http://www.freesound.org/people/philsapphire/sounds/256452/) | philsapphire |
| `sfx_gercek_inek.ogg` | [Cow mooing in south of France (Limousin)](http://www.freesound.org/people/felix.blume/sounds/163727/) | felix.blume |
| `sfx_gercek_horoz.ogg` | [rooster cock-a-doodle-doo](http://www.freesound.org/people/videog/sounds/149189/) | videog |
| `sfx_kuslar.ogg` | [Song thrush (pevchiy drozd)](http://www.freesound.org/people/urupin/sounds/122616/) | urupin |
| `sfx_alkis.ogg` | [Clap_ses2.wav](http://www.freesound.org/people/freesound/sounds/25293/) | freesound |
| `sfx_cirkir.ogg` | [CricketFX.wav](http://www.freesound.org/people/Mark_Ian/sounds/162786/) | Mark_Ian |
| `sfx_ruzgar.ogg` | [111224_04 wind.WAV](http://www.freesound.org/people/toiletrolltube/sounds/179496/) | toiletrolltube |

## Derleme

`android/build.sh` (aapt, javac, dalvik-exchange, zipalign, apksigner). İmza anahtarı depoda **yoktur**;
`KEYSTORE=/yol/robotses.keystore ./android/build.sh` ile verilir.
