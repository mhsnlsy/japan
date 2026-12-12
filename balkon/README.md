# Balkon Sayacı

Karşı binadaki bir balkondan yapılan halı/örtü silkelemelerini telefonun kamerasıyla sayan Android uygulaması.

**İndir:** https://github.com/mhsnlsy/japan/releases/download/balkon-latest/Balkon-Sayaci.apk

## Nasıl çalışır

- Kamera yalnızca senin çizdiğin dikdörtgeni izler (korkuluğun üstü ve hemen dışı).
- Bölge küçük bir gri ızgaraya indirilir; her kare bir öncekiyle karşılaştırılır.
- Bölgenin belli bir kısmı aynı anda sertçe kıpırdarsa bu bir **vuruş**tur. Aralarında 2,5 saniyeden az boşluk olan vuruşlar tek **silkeleme** sayılır.
- En az 2 vuruş olmalı (tek seferlik kuş, ışık vb. sayılmaz). 60 saniyeden uzun süren sürekli hareket (rüzgârda uçuşan çamaşır) listeye "sayılmadı" diye yazılır.
- Ani ışık değişimi ve kamera sarsıntısı yok sayılır. Karanlıkta yakalanan olaylar "güven düşük" diye işaretlenir.
- **Görüntü ya da video kaydedilmez.** Yalnızca saat, süre ve vuruş sayısı telefonun içine yazılır. İnternet izni yoktur.

## Kullanım

1. Telefonu yatay olarak cama sabitle, şarja tak.
2. Yakınlaştırma çubuğuyla balkonu büyüt.
3. **Bölge çiz**: korkuluğun üstünü ve dışındaki boşluğu parmağınla çerçevele. Balkonun içini ve çamaşır ipini dışarıda bırakmak yanlış sayımı azaltır.
4. **Başlat**. Bölgenin altındaki çubuk anlık hareketi, beyaz çizgi eşiği gösterir.
5. **Hassasiyet**: silkeleme kaçıyorsa artır, boşuna sayıyorsa azalt.
6. **Ekranı karart**: ekran söner, sayım sürer. Dokununca açılır.
7. **Kayıtlar**: olay listesi. Bir satıra dokunmak o olayı sayıma ekler/çıkarır. **Paylaş (CSV)** ile listeyi gönderebilirsin.
