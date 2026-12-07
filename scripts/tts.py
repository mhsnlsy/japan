#!/usr/bin/env python3
"""Durak metinlerini Türkçe seslendirir.

Sağlayıcı sırası (ilk bulunan kullanılır):
  1. ELEVENLABS_API_KEY  -> ElevenLabs eleven_multilingual_v2 (premium)
  2. OPENAI_API_KEY      -> OpenAI gpt-4o-mini-tts (premium)
  3. hiçbiri             -> edge-tts tr-TR (ücretsiz yedek ses)

Yalnızca metni değişen ya da daha düşük kaliteli sağlayıcıyla üretilmiş
duraklar yeniden seslendirilir; böylece premium kredi boşa harcanmaz.
Durum site/audio/manifest.json içinde tutulur.
"""
import asyncio
import json
import os
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "site" / "data" / "stops.json"
AUDIO = ROOT / "site" / "audio"
MANIFEST = AUDIO / "manifest.json"

RANK = {"edge": 1, "openai": 2, "elevenlabs": 3}


def pick_provider():
    if os.environ.get("ELEVENLABS_API_KEY"):
        return "elevenlabs"
    if os.environ.get("OPENAI_API_KEY"):
        return "openai"
    return "edge"


def chunks(text, limit):
    """Paragraf sınırlarında, limit karakteri aşmayan parçalar."""
    out, cur = [], ""
    for para in text.split("\n\n"):
        if cur and len(cur) + len(para) + 2 > limit:
            out.append(cur)
            cur = para
        else:
            cur = f"{cur}\n\n{para}" if cur else para
    if cur:
        out.append(cur)
    return out


def post(url, headers, payload):
    req = urllib.request.Request(url, data=json.dumps(payload).encode(), headers=headers, method="POST")
    with urllib.request.urlopen(req, timeout=300) as r:
        return r.read()


def tts_elevenlabs(text):
    key = os.environ["ELEVENLABS_API_KEY"]
    voice = os.environ.get("ELEVENLABS_VOICE_ID") or "pNInz6obpgDQGcFmaJgB"
    model = os.environ.get("ELEVENLABS_MODEL") or "eleven_multilingual_v2"
    audio = b""
    for part in chunks(text, 4500):
        audio += post(
            f"https://api.elevenlabs.io/v1/text-to-speech/{voice}?output_format=mp3_44100_128",
            {"xi-api-key": key, "Content-Type": "application/json", "Accept": "audio/mpeg"},
            {
                "text": part,
                "model_id": model,
                **({"language_code": "tr"} if ("turbo" in model or "flash" in model) else {}),
                "voice_settings": {"stability": 0.5, "similarity_boost": 0.75, "style": 0.2},
            },
        )
    return audio


def tts_openai(text):
    key = os.environ["OPENAI_API_KEY"]
    voice = os.environ.get("OPENAI_VOICE") or "onyx"
    audio = b""
    for part in chunks(text, 3800):
        audio += post(
            "https://api.openai.com/v1/audio/speech",
            {"Authorization": f"Bearer {key}", "Content-Type": "application/json"},
            {
                "model": os.environ.get("OPENAI_TTS_MODEL") or "gpt-4o-mini-tts",
                "voice": voice,
                "input": part,
                "response_format": "mp3",
                "instructions": "Türkçe konuşan, sıcak ve akıcı bir tur rehberi gibi, doğal bir tempoyla anlat.",
            },
        )
    return audio


def tts_edge(text, path):
    import edge_tts

    voice = os.environ.get("EDGE_VOICE") or "tr-TR-AhmetNeural"

    async def run():
        await edge_tts.Communicate(text, voice, rate="-5%").save(str(path))

    asyncio.run(run())


def main():
    stops = json.loads(DATA.read_text(encoding="utf-8"))
    AUDIO.mkdir(parents=True, exist_ok=True)
    manifest = json.loads(MANIFEST.read_text()) if MANIFEST.exists() else {}
    provider = pick_provider()
    only = set(sys.argv[1:])
    print(f"Sağlayıcı: {provider}")

    done, failed = 0, []
    for s in stops:
        if only and s["id"] not in only:
            continue
        path = AUDIO / f"{s['id']}.mp3"
        prev = manifest.get(s["id"], {})
        fresh = (
            path.exists()
            and prev.get("hash") == s["hash"]
            and RANK.get(prev.get("provider"), 0) >= RANK[provider]
        )
        if fresh:
            continue
        print(f"  seslendiriliyor: {s['id']} ({len(s['spoken'])} karakter)")
        try:
            if provider == "elevenlabs":
                path.write_bytes(tts_elevenlabs(s["spoken"]))
            elif provider == "openai":
                path.write_bytes(tts_openai(s["spoken"]))
            else:
                tts_edge(s["spoken"], path)
        except Exception as e:  # bir durak hata verirse diğerlerine devam et
            print(f"  HATA {s['id']}: {e}")
            failed.append(s["id"])
            continue
        manifest[s["id"]] = {"hash": s["hash"], "provider": provider, "bytes": path.stat().st_size}
        MANIFEST.write_text(json.dumps(manifest, indent=1, sort_keys=True))
        done += 1

    print(f"{done} durak seslendirildi, {len(failed)} hata.")
    if failed:
        print("Hatalı duraklar: " + ", ".join(failed))
        sys.exit(1)


if __name__ == "__main__":
    main()
