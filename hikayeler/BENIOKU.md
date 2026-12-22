# Pokapu hikayeleri: efektli hikaye nasıl yazılır?

Her hikaye bu klasörde tek bir `.txt` dosyasıdır. `tools/hikaye.py` dosyayı okur ve şunları yapar:

1. Yeni cümleleri Fish Audio ile Pokapu'nun sesiyle seslendirir.
2. Whisper ile her kelimenin hangi saniyede söylendiğini bulur.
3. Ortam seslerini ve efektleri tam yerlerine koyar. Pokapu konuşurken bunlar kendiliğinden kısılır.
4. Her bölümü tek bir dosya olarak `pokapu/` klasörüne yazar.
5. `pokapu.json` dosyasında etkinliği ve "Hikayeler" düğmesini günceller.

```
python3 tools/hikaye.py hikayeler/uzay.txt --onizle /tmp/uzay.mp3
```

## Dosya biçimi

```
id: orman2
baslik: 🦔 Kirpi Diken

[ortam: amb_orman]
> Poka poka puuu! Bugün ormanda {fx_ayak_yaprak 2s} yürüyoruz.
? 4
> Bir kapı gördük. {fx_kapi_vurma >} Tık tık! Kim var orada?
~ 1.5
[ortam: yok]
```

| Satır | Anlamı |
|---|---|
| `id:` / `baslik:` | Kısa ad (küçük harf, Türkçe karakter yok) ve uygulamadaki düğme adı (başına bir emoji). |
| `> metin` | Yeni bir Pokapu cümlesi. İlk çalıştırmada seslendirilir; metin değişirse yeniden seslendirilir. |
| `pk_m1_03: metin` | Hazır bir ses dosyasını kullan (eski hikayeler için). |
| `? 4` | Soru: 4 saniye Yusuf'un cevabını bekle. "Pokapu dinlesin" açıksa dinler; ortam sesi bu sırada susar. |
| `~ 1.5` | Düz bekleme: ortam sesi bu süre boyunca çalmaya devam eder. |
| `[ortam: amb_orman %70]` | Sonraki cümlelerin altında çalacak ortam sesi; `%70` daha kısık demektir. `[ortam: yok]` kapatır. |

### Cümle içindeki efektler `{...}`

Efekt, yazıldığı yerden sonra gelen kelimenin söylendiği anda başlar. Cümlenin sonundaysa cümle bitince başlar.

| Yazım | Anlamı |
|---|---|
| `{fx_boing} Hop!` | "Hop" denirken boing sesi gelir. |
| `{fx_roket -0.2}` | 0,2 saniye erken başlar (`+0.3` geç başlar). |
| `{fx_kus %50}` | Yarı seviyede çalar. |
| `{fx_ayak_yaprak 2s}` | Efektin sadece ilk 2 saniyesi, yumuşak bitişle çalar. |
| `{fx_kapi_vurma >}` | Pokapu durur, efekt çalar, sonra Pokapu devam eder. Taklit sesleri ("Tık tık!", "Vak vak!") efektten sonra gelsin diye kullanılır. |
| `{ortam amb_dere}` | Cümlenin ortasında ortam sesini değiştirir (1,5 saniyelik geçişle). |
| `{amb_ruzgar 3s}` | Bir ortam sesinden kısa bir parça, efekt olarak. |

## Ses kuralları (3 yaş için)

- Korkutucu ses yok: gök gürültüsü, patlama, sert kükreme, siren, çığlık.
- Efekt anlatılanı desteklesin. Her cümleye koymayın; çoğu bölümde bir ya da iki efekt yeterli.
- Pokapu "Vak vak!" gibi bir taklit yapıyorsa gerçek sesi `>` ile önce çalın. Yoksa ikisi üst üste biner.
- Uyku hikayelerinde efektler `%40–60` seviyesinde olsun; ortam olarak `amb_gece` kullanın.
- Soru (`?`) sırasında ortam sesi susar. Böylece Yusuf sıranın kendisinde olduğunu anlar, mikrofon da ortam sesini Yusuf'un sesi sanmaz.

## Efekt kütüphanesi

Bütün efektler `efektler/` klasöründedir. Listesi, kaynakları ve süreleri `efektler/kutuphane.json` dosyasındadır, tablosu da `efektler/BENIOKU.md` dosyasında. Hepsi Freesound'dan seçilmiş **CC0 (kamu malı)** kayıtlardır. Seçilirken bir ses-tanıma modeliyle (CLAP) içerik doğrulandı, gürültü ve bant genişliği ölçüldü. Sonra en iyi bölüm kesildi, temizlendi ve seviyesi eşitlendi.

Yeni bir efekt gerekirse kütüphaneye eklenir, adı `fx_...` (tek efekt) ya da `amb_...` (ortam) olur.
