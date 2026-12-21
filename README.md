# Robot Ses

Telefonun Türkçe ses motoruyla konuşan, robot / ince / normal ses seçenekli Android uygulaması.
Küçük çocuklarla konuşmak için sohbet düğmeleri ve cümle cümle okunan kısa hikayeler içerir.

## Güncellemeler nasıl çalışır

Uygulama açılınca bu depodan iki dosyaya bakar:

| Dosya | Ne işe yarar |
|---|---|
| `content.json` | Sohbet cümleleri ve hikayeler. `version` sayısı artırılınca uygulama yeni içeriği APK kurmadan alır. |
| `update.json` | En yeni APK'nın sürüm numarası, adresi ve SHA-256 özeti. `versionCode` telefondakinden büyükse uygulamada “Güncelle” düğmesi çıkar. |
| `apk/RobotSes.apk` | En yeni APK. |

Uygulama yalnızca `raw.githubusercontent.com/BeratArd/robot-ses/` altından indirir, APK'nın özetini denetler.
Android ayrıca yeni APK'nın aynı anahtarla imzalandığını denetler; başka anahtarla imzalanmış bir dosya kurulmaz.

## Derleme

`android/build.sh` (aapt, javac, dalvik-exchange, zipalign, apksigner). İmza anahtarı depoda **yoktur**;
`KEYSTORE=/yol/robotses.keystore ./android/build.sh` ile verilir.

## Sesler

`sounds/` klasöründeki hayvan ve taşıt sesleri kayıt değildir; `tools/sesler.py` ile sıfırdan sentezlenir
(`python3 tools/sesler.py sounds`). `content.json` içindeki `sounds` listesine yeni bir öğe eklenip
`sounds/AD.wav` dosyası konunca uygulama yeni sesi APK kurmadan indirir.
