# Japonya Ekranı

Telefonu masa üstünde dijital çerçeveye çeviren Android uygulaması. Japonya'dan 50 önemli yer, fotoğrafı ve kısa bilgisiyle ekranda durur ve belirli aralıklarla (varsayılan 10 dakika) bir sonrakine geçer. Köşede saat, Tokyo saati ve İstanbul hava durumu (istanbulunhavasi.com, Balkon istasyonu ve ECMWF) görünür.

**İndir:** https://github.com/mhsnlsy/japan/releases/download/ekran-latest/Japonya-Ekrani.apk

## Kullanım

- **Yatay ve dikey:** telefon çevrilince ekran da döner. Ayarlardan hep yatay ya da hep dikey seçilebilir.
- **Dokun:** önceki / sonraki / ayarlar düğmeleri görünür, birkaç saniye sonra kaybolur.
- **Sağa / sola kaydır:** önceki / sonraki yer.
- **Çift dokun:** yazıları gizle, yalnız fotoğraf.
- **Uzun bas:** ayarlar (değişim aralığı, karışık sıra, gece karartması, hava durumu, ekran yönü).
- **Gece (23:00–07:00):** fotoğraf ve parlaklık kısılır, yalnız saat kalır.
- Ekran uygulama açıkken kapanmaz. Aynı piksellerin yanmaması için yazılar birkaç dakikada bir hafifçe kayar.

## Yapı

```
ekran/
  data/yerler.json          yerlerin metinleri (Türkçe) ve Vikipedi madde adları  <- içerik burada
  data/foto-secim.json      bir yer için fotoğrafı elle seçmek: { "id": "File:....jpg" }
  scripts/fotograflari_bul.mjs  Commons'tan özgür lisanslı fotoğraf ve atıf bulur
  app/src/main/assets/      uygulamanın içindeki liste ve fotoğraflar (otomatik üretilir)
  app/src/main/kotlin/...   uygulama kodu (bağımlılıksız Kotlin)
```

## Yeni yer eklemek ya da metni değiştirmek

1. `main` dışındaki bir dalda `ekran/data/yerler.json` dosyasına yeni bir kayıt ekle (`id`, `ad`, `ja`, `yer`, `yil`, `metin`, `wiki`).
2. "Japonya Ekranı fotoğrafları" iş akışı fotoğrafı bulur, küçültür ve dala kaydeder.
3. Dal `main`e birleşince "Japonya Ekranı APK" iş akışı yeni APK'yı derler ve yukarıdaki indirme bağlantısını günceller. Yeni sürüm eskisinin üstüne kurulur, ayarlar korunur.

Fotoğraflar Wikimedia Commons'tan, özgür lisanslıdır; çeken kişi ve lisans ekranın sağ altında yazar.
