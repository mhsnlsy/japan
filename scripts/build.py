#!/usr/bin/env python3
"""Durak metinlerini (content/stops/*.md) site verisine çevirir.

Çıktı: site/data/stops.json
Her durak için: başlık bilgileri, ekranda gösterilecek bölümler ve
seslendirilecek düz metin (spoken) ile bu metnin özeti (hash).
"""
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "content" / "stops"
OUT = ROOT / "site" / "data" / "stops.json"

SPOKEN_HEADINGS = {
    "Tarih": "Biraz tarih.",
    "Bugün": "Bugün burası.",
    "Yakından bakış": "Biraz daha yakından bakalım.",
    "Pratik": "Pratik bilgiler.",
}


def parse(path: Path) -> dict:
    raw = path.read_text(encoding="utf-8")
    m = re.match(r"^---\n(.*?)\n---\n(.*)$", raw, re.S)
    if not m:
        raise ValueError(f"Ön bilgi bloğu bulunamadı: {path.name}")
    meta = {}
    for line in m.group(1).splitlines():
        if ":" in line:
            k, v = line.split(":", 1)
            meta[k.strip()] = v.strip()
    body = m.group(2).strip()

    sources = []
    if "\n## Kaynaklar" in "\n" + body:
        body, src = re.split(r"(?m)^## Kaynaklar\s*$", body, maxsplit=1)
        for title, url in re.findall(r"\[([^\]]+)\]\((https?://[^)\s]+)\)", src):
            sources.append({"title": title, "url": url})
        body = body.strip()

    sections = []
    current = None
    for block in re.split(r"\n\s*\n", body):
        block = block.strip()
        if not block:
            continue
        if block.startswith("## "):
            current = {"heading": block[3:].strip(), "paragraphs": []}
            sections.append(current)
        else:
            if current is None:
                current = {"heading": "", "paragraphs": []}
                sections.append(current)
            current["paragraphs"].append(" ".join(block.split()))

    spoken_parts = [f"{meta['title']}. {meta.get('subtitle', '')}."]
    for s in sections:
        if s["heading"]:
            spoken_parts.append(SPOKEN_HEADINGS.get(s["heading"], s["heading"] + "."))
        spoken_parts.extend(s["paragraphs"])
    spoken = "\n\n".join(spoken_parts)

    return {
        "id": meta["id"],
        "day": int(meta["day"]),
        "city": meta["city"],
        "title": meta["title"],
        "subtitle": meta.get("subtitle", ""),
        "lat": float(meta["lat"]),
        "lng": float(meta["lng"]),
        "sections": sections,
        "sources": sources,
        "spoken": spoken,
        "hash": hashlib.sha256(spoken.encode("utf-8")).hexdigest()[:16],
        "words": len(spoken.split()),
    }


def main():
    stops = [parse(p) for p in sorted(SRC.glob("*.md"))]
    ids = [s["id"] for s in stops]
    if len(ids) != len(set(ids)):
        raise SystemExit("Aynı kimliğe sahip iki durak var.")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(stops, ensure_ascii=False, indent=1), encoding="utf-8")
    total = sum(len(s["spoken"]) for s in stops)
    print(f"{len(stops)} durak, toplam {total} karakter -> {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
