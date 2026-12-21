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

## Gerçek ses kayıtları

`sounds/*_g.wav` dosyaları [ESC-50](https://github.com/karolpiczak/ESC-50) veri setindeki **CC0 (kamu malı)** lisanslı Freesound kayıtlarından kesilip temizlenmiştir. Diğer sesler `tools/sesler.py` ile sentezlenir.

| Dosya | Kaynak | Kaydeden |
|---|---|---|
| alkis_g.wav | [Clap.mp3](http://www.freesound.org/people/therabidfrog/sounds/76408/) | therabidfrog |
| araba_g.wav | [car-horn.wav](http://www.freesound.org/people/krissyeliot/sounds/125520/) | krissyeliot |
| can_g.wav | [sorana bells_sette_casa.wav](http://www.freesound.org/people/dADDoiT/sounds/56926/) | dADDoiT |
| helikopter_g.wav | [Small Helicopter Takes Off](http://www.freesound.org/people/senorstudy/sounds/172649/) | senorstudy |
| horoz_g.wav | [Rooster and chicks.mp3](http://www.freesound.org/people/Barbamiz/sounds/116135/) | Barbamiz |
| inek_g.wav | [Cow mooing in south of France (Limousin)](http://www.freesound.org/people/felix.blume/sounds/163727/) | felix.blume |
| itfaiye_g.wav | [police2.wav](http://www.freesound.org/people/guitarguy1985/sounds/70938/) | guitarguy1985 |
| kapi_g.wav | [Door Open and Close - Close Mic.wav](http://www.freesound.org/people/E-Audio/sounds/118624/) | E-Audio |
| karga_g.wav | [crow.wav](http://www.freesound.org/people/nigelcoop/sounds/75162/) | nigelcoop |
| kedi_g.wav | [cat meow II](http://www.freesound.org/people/tuberatanka/sounds/110010/) | tuberatanka |
| kopek_g.wav | [Dog Bark 4.wav](http://www.freesound.org/people/esperri/sounds/118964/) | esperri |
| koyun_g.wav | [A herd of sheep are bleating, some dogs are barking and the horses are neighing... in a field in patagonia (Tierra del Fuego, Argentina).](http://www.freesound.org/people/felix.blume/sounds/140199/) | felix.blume |
| kurbaga_g.wav | [file0306_pond_frog_bird_3.wav](http://www.freesound.org/people/maphill/sounds/187201/) | maphill |
| kus_g.wav | [Song thrush (pevchiy drozd)](http://www.freesound.org/people/urupin/sounds/122616/) | urupin |
| saat_g.wav | [clock_tick_close.wav](http://www.freesound.org/people/life_interconnected/sounds/62849/) | life_interconnected |
| tavuk_g.wav | [Polish hen cackling.wav](http://www.freesound.org/people/eksaa/sounds/232495/) | eksaa |
| ucak_g.wav | [VHCL_S_Airplane_Prop_001.wav](http://www.freesound.org/people/conleec/sounds/193767/) | conleec |

## Şarkılar

`songs/*.ogg` dosyaları `tools/sarkilar.py` ile üretilir (eSpeak NG + WORLD vokoderi + basit eşlik).
Bütün Türkçe sözler bu proje için yazılmıştır. Ezgiler:

| Şarkı | Ezgi |
|---|---|
| Gökteki Yıldız | "Ah! vous dirai-je, maman" (18. yy halk ezgisi, kamu malı) |
| Robot Amca | "Frère Jacques" (geleneksel, kamu malı) |
| Çiftlik Şarkısı | "Old MacDonald Had a Farm" (geleneksel, kamu malı) + ESC-50 CC0 hayvan sesleri |
| Minik Kuzu | "Mary Had a Little Lamb" (19. yy, kamu malı) |
| Kürek Çek | "Row, Row, Row Your Boat" (1852, kamu malı) |
| Ninni | Brahms, Wiegenlied op. 49/4 (1868, kamu malı) |
| Diş Fırçalama | Bu proje için yazıldı |
| Robot Dansı | Bu proje için yazıldı |

Yeniden üretmek için: `python3 tools/sarkilar.py ÇIKIŞ` ve ardından `oggenc -q 3`.
