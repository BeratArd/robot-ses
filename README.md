# Pokapu

Bluetooth hoparlörlü robot kafası için Android uygulaması. Robotun adı **Pokapu**; Yusuf'la
selamlaşır, okulda neler yaptığını sorar, anlattıklarına tepki verir. Ebeveyn telefondan düğmeye
basar, Pokapu hoparlörden konuşur ve ekrandaki yüzün ağzı sesle birlikte oynar.

Uygulamada telefonun ses motoru kullanılmaz: bütün cümleler önceden hazırlanmış ses dosyalarıdır.

## Bölümler

| Bölüm | İçerik |
|---|---|
| Tanışma | Pokapu kendini tanıtır (bir kerelik). |
| Selamlaşma | Günaydın (Evet / Hayır cevabına göre iki ayrı karşılık), Hoş geldin, Nasılsın? |
| Okul sohbeti | 11 soru; “Sıradaki soru” düğmesi sırayla ilerler. |
| Üzüldüyse | Teselli cümleleri. |
| Bitiş | Teşekkür ve kapanış. |
| Tepkiler | Alttaki sabit şerit: “Sonra ne oldu?”, “Puku puku!”, “Aferin!” … |

## Dosyalar

| Dosya | Ne işe yarar |
|---|---|
| `pokapu.json` | Bölümler, düğme adları ve hangi düğmenin hangi sesi çaldığı. `version` artırılınca uygulama yeni listeyi APK kurmadan alır. |
| `pokapu/*.ogg` | Pokapu'nun sesleri (mono, 44,1 kHz Ogg Vorbis). Uygulamada olmayan bir ses ilk basışta buradan indirilir. |
| `update.json` | En yeni APK'nın sürümü, adresi ve SHA-256 özeti. |
| `apk/RobotSes.apk` | En yeni APK. |
| `content.json` | Yalnızca eski 2.x sürümleri içindir: onlar güncellemeye bakmadan önce bu dosyayı okur. Yeni uygulama kullanmaz. |

Uygulama yalnızca `raw.githubusercontent.com/BeratArd/robot-ses/` altından indirir, yönlendirmeleri izlemez,
APK'nın özetini denetler. Android ayrıca yeni APK'nın aynı anahtarla imzalandığını denetler.

## Ses

Pokapu'nun sesi [Fish Audio](https://fish.audio) üzerindeki topluluk sesi **“Çocuk Sesi”** ile üretilmiştir.
Ücretsiz katmanla üretildiği için yalnızca kişisel, ticari olmayan kullanım içindir.

## Derleme

`android/build.sh` (aapt, javac, dalvik-exchange, zipalign, apksigner). İmza anahtarı depoda **yoktur**;
`KEYSTORE=/yol/robotses.keystore ./android/build.sh` ile verilir.
