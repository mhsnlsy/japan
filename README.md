# Japonya Sesli Rehber

Tokyo, Fuji çevresi, Kyoto, Nara, Kobe ve Osaka'daki 32 durak için Türkçe sesli tur rehberi. Her durakta üç bölüm var: **Tarih**, **Bugün** ve **Pratik**. Site telefonda açılır; metni okuyabilir ya da sesli dinleyebilirsiniz.

## Nasıl çalışır

- Metinler `content/stops/` klasöründe, her durak ayrı bir Markdown dosyası.
- `main` dalına her gönderimde GitHub Actions:
  1. `scripts/build.py` ile metinlerden `site/data/stops.json` dosyasını üretir,
  2. `scripts/tts.py` ile yalnızca **değişen** durakları seslendirir ve MP3'leri depoya kaydeder,
  3. `site/` klasörünü GitHub Pages'te yayınlar.

## Seslendirme

**Şu an kapalı.** Açmak için **Settings → Secrets and variables → Actions → Variables** altına `SESLENDIRME` adında, değeri `acik` olan bir değişken ekleyin ve iş akışını yeniden çalıştırın.


| Sağlayıcı | Gerekli ayar | Not |
| --- | --- | --- |
| ElevenLabs | `ELEVENLABS_API_KEY` (Secret) | En doğal Türkçe. 32 durak ≈ 65 bin karakter. |
| OpenAI | `OPENAI_API_KEY` (Secret) | Çok ucuz, biraz daha mekanik. |
| Ücretsiz yedek | — | Microsoft Edge Türkçe sesi (`tr-TR-AhmetNeural`). Anahtar yoksa kullanılır. |

Anahtarı eklemek için: **Settings → Secrets and variables → Actions → New repository secret**. Sonra **Actions → Seslendir ve yayınla → Run workflow** ile çalıştırın; ücretsiz sesle üretilmiş duraklar otomatik olarak premium sesle yenilenir.

İsteğe bağlı değişkenler (**Variables** sekmesi): `ELEVENLABS_VOICE_ID`, `ELEVENLABS_MODEL`, `OPENAI_VOICE`, `EDGE_VOICE` (`tr-TR-EmelNeural` kadın sesi).

## Metni düzeltmek

`content/stops/` içindeki dosyayı GitHub'da düzenleyip kaydetmeniz yeterli. Yalnızca o durağın sesi yeniden üretilir.

## Kitap (EPUB)

`python scripts/epub.py` bütün durakları günlere bölünmüş bir EPUB kitabına çevirir (`site/japonya-rehberi.epub`). Yayın iş akışı kitabı her güncellemede yeniden üretir; sitedeki "Kitap olarak indir" bağlantısı bu dosyayı indirir. Kapak `scripts/kapak.py` ile bir kez üretilmiştir (Pillow gerekir).
