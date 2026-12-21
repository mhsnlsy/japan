# Japonya Ekranı

Telefonu masa üstünde dijital çerçeveye çeviren Android uygulaması. Japonya'dan 70 önemli yer kısa bilgisiyle ekranda durur ve belirli aralıklarla (varsayılan 5 dakika) bir sonrakine geçer. Yer ekrandayken arkada o yerin 3–4 fotoğrafı sırayla, yavaşça yakınlaşarak döner. Köşede saat, Tokyo saati ve İstanbul hava durumu (istanbulunhavasi.com, Balkon istasyonu ve ECMWF) görünür.

**İndir:** https://github.com/mhsnlsy/japan/releases/download/ekran-latest/Japonya-Ekrani.apk

## Kullanım

- **Yatay ve dikey:** telefon çevrilince ekran da döner. Ayarlardan hep yatay ya da hep dikey seçilebilir.
- **Dokun:** önceki / sonraki / ayarlar düğmeleri görünür, birkaç saniye sonra kaybolur.
- **Sağa / sola kaydır:** önceki / sonraki yer.
- **Çift dokun:** yazıları gizle, yalnız fotoğraf.
- **Uzun bas:** ayarlar (yer değişim aralığı, yazı boyutu, karışık sıra, gece karartması, hava durumu, ekran yönü).
- **Yazı boyutu:** Küçük, Orta, Büyük (varsayılan), Çok büyük, En büyük. Bilgi metni seçilen boyutta sığmazsa cümle sınırından sayfalara bölünür; sayfa fotoğrafla birlikte değişir (köşede 1/2 gibi).
- **Gece (23:00–07:00):** fotoğraf ve parlaklık kısılır, yalnız saat kalır.
- Ekran uygulama açıkken kapanmaz. Aynı piksellerin yanmaması için yazılar birkaç dakikada bir hafifçe kayar.

## Yapı

```
ekran/
  data/yerler.json          yerlerin metinleri (Türkçe) ve Vikipedi madde adları  <- içerik burada
  data/foto-secim.json      bir yerin fotoğraflarını elle seçmek (önce bunlar gelir): { "id": ["File:....jpg"] }
  data/foto-ret.json        hiç kullanılmayacak fotoğraflar: ["File:....jpg"]
  scripts/fotograflari_bul.mjs  her yer için Commons'tan 4 özgür lisanslı fotoğraf ve atıf bulur (Commons kategorisi + arama)
  app/src/main/assets/      uygulamanın içindeki liste ve fotoğraflar (otomatik üretilir)
  app/src/main/kotlin/...   uygulama kodu (bağımlılıksız Kotlin)
```

## Yeni yer eklemek ya da metni değiştirmek

1. `main` dışındaki bir dalda `ekran/data/yerler.json` dosyasına yeni bir kayıt ekle (`id`, `ad`, `ja`, `yer`, `yil`, `metin`, `wiki`).
2. "Japonya Ekranı fotoğrafları" iş akışı fotoğrafları bulur, küçültür ve dala kaydeder.
3. Dal `main`e birleşince "Japonya Ekranı APK" iş akışı yeni APK'yı derler ve yukarıdaki indirme bağlantısını günceller. Yeni sürüm eskisinin üstüne kurulur, ayarlar korunur.

Fotoğraflar Wikimedia Commons'tan, özgür lisanslıdır; çeken kişi ve lisans ekranın sağ altında yazar.


## AMOLED saat ekranı

- Tüm yerler ve fotoğraflar bir tam tur tamamlandığında, ayar açık ise siyah AMOLED bekleme ekranı açılır.
- Saat ekranı kontrol çubuğundaki **Saat** düğmesinden veya **Ayarlar → AMOLED saat ekranını şimdi aç** seçeneğinden istenen anda açılabilir.
- Saat ekranında İstanbul tarihi ve saati, Tokyo saati, mevcut istasyon sıcaklığı, hissedilen sıcaklık, nem ve mevcut günlük ECMWF minimum/maksimum özeti gösterilir.
- Ekrana dokunulduğunda fotoğraf çerçevesine dönülür. Döngü sonundaki otomatik geçiş **Ayarlar → Döngü sonunda AMOLED** seçeneğinden kapatılabilir.
- Tam siyah arka plan, düşük parlaklıklı rakamlar ve periyodik piksel kaydırma AMOLED ekranlar için tasarlanmıştır.
- Saat ekranının parlaklığı (varsayılan %30) **Ayarlar → AMOLED parlaklığı** seçeneğinden ya da saat ekranında ekrana **uzun basarak** %5–%100 arasında ayarlanır. Kaydırırken yeni parlaklık hemen görünür, **Kaydet** ile kalıcı olur.
