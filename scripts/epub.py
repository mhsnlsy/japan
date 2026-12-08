#!/usr/bin/env python3
"""Durak metinlerinden okunabilir bir EPUB 3 kitabı üretir.

Girdi : site/data/stops.json (önce scripts/build.py çalıştırılmalı),
        content/epub/kapak.jpg, content/epub/fonts/*.ttf
Çıktı : site/japonya-rehberi.epub
Yalnızca Python standart kütüphanesi kullanılır.
"""
import datetime
import html
import json
import re
import uuid
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "site" / "data" / "stops.json"
EPUB_DIR = ROOT / "content" / "epub"
OUT = ROOT / "site" / "japonya-rehberi.epub"

TITLE = "Japonya"
SUBTITLE = "Yedi günlük bir rehberin defteri"
CREATOR = "Japonya Sesli Rehber"
BOOK_ID = "urn:uuid:" + str(uuid.uuid5(uuid.NAMESPACE_URL, "https://mhsnlsy.github.io/japan/"))

DAY_TITLES = {
    1: "Tokyo'ya ilk adım",
    2: "Edo'dan Tokyo'ya",
    3: "Fuji ve Hakone",
    4: "Shinkansen ve Kyoto",
    5: "Arashiyama, Nara ve Osaka",
    6: "Kobe ve Osaka'nın eski yüzü",
    7: "Osaka'ya veda",
}
SECTION_CLASS = {"Tarih": "tarih", "Bugün": "bugun", "Yakından bakış": "yakindan", "Pratik": "pratik"}


def typo(text: str) -> str:
    """Düz tırnakları kitap tırnaklarına çevirir ve HTML için kaçışlar."""
    t = text
    t = re.sub(r"(\w)'(\w)", "\\1\u2019\\2", t)          # kesme işareti
    t = re.sub(r'(^|[\s(\[—–-])"', "\\1\u201c", t)        # açılış
    t = t.replace('"', "\u201d")                           # kapanış
    t = re.sub(r"(^|[\s(])'", "\\1\u2018", t)
    t = t.replace("'", "\u2019")
    t = t.replace(" - ", " \u2013 ")
    return html.escape(t, quote=False)


def page(title: str, body: str, epub_type: str = "") -> str:
    et = f' epub:type="{epub_type}"' if epub_type else ""
    return f"""<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="tr" lang="tr">
<head>
<meta charset="utf-8"/>
<title>{html.escape(title)}</title>
<link rel="stylesheet" type="text/css" href="../css/kitap.css"/>
</head>
<body{et}>
{body}
</body>
</html>
"""


CSS = """
@font-face { font-family: "Crimson"; font-weight: normal; font-style: normal; src: url(../fonts/CrimsonText-Regular.ttf); }
@font-face { font-family: "Crimson"; font-weight: normal; font-style: italic; src: url(../fonts/CrimsonText-Italic.ttf); }
@font-face { font-family: "Crimson"; font-weight: 600; font-style: normal; src: url(../fonts/CrimsonText-SemiBold.ttf); }
@font-face { font-family: "Crimson"; font-weight: bold; font-style: normal; src: url(../fonts/CrimsonText-Bold.ttf); }

html { font-family: "Crimson", Georgia, serif; }
body { margin: 0 5%; line-height: 1.5; text-align: justify; -webkit-hyphens: auto; hyphens: auto; }
p { margin: 0; text-indent: 1.4em; orphans: 2; widows: 2; }
h2 + p, .lead + p, p.first, .kutu p { text-indent: 0; }
a { color: #8f2a22; text-decoration: none; }

.kicker { font-variant: small-caps; letter-spacing: 0.08em; color: #8f2a22; text-align: center; text-indent: 0; margin-top: 2.2em; font-size: 0.95em; }
h1 { font-weight: 600; font-size: 1.9em; line-height: 1.15; text-align: center; margin: 0.25em 0 0.2em; -webkit-hyphens: none; hyphens: none; }
.alt { font-style: italic; text-align: center; text-indent: 0; color: #4a423c; margin-bottom: 0.6em; }
.sus { text-align: center; text-indent: 0; color: #b33a2e; margin: 0.6em 0 1.4em; letter-spacing: 0.4em; }

h2 { font-weight: 600; font-size: 1.15em; margin: 1.6em 0 0.5em; letter-spacing: 0.03em; page-break-after: avoid; -webkit-hyphens: none; hyphens: none; }
h2::before { content: ""; }
section.tarih > p:first-of-type::first-letter { font-size: 2.6em; float: left; line-height: 0.9; margin: 0.06em 0.08em 0 0; color: #8f2a22; font-weight: 600; }

section.yakindan { margin-top: 1.4em; }
section.yakindan h2 { color: #8f2a22; }

section.pratik { margin: 1.6em 0 0.6em; padding: 0.7em 1em 0.8em; border: 1px solid #c9b9a6; border-left: 4px solid #8f2a22; background-color: #f7f1e6; page-break-inside: auto; }
section.pratik h2 { margin-top: 0.2em; font-variant: small-caps; letter-spacing: 0.08em; }
section.pratik p { text-indent: 0; margin-bottom: 0.5em; text-align: left; }

section.kaynaklar { margin-top: 1.4em; font-size: 0.82em; line-height: 1.35; color: #4a423c; }
section.kaynaklar h2 { font-size: 1em; font-variant: small-caps; letter-spacing: 0.08em; margin-top: 0.8em; }
section.kaynaklar ol { margin: 0; padding-left: 1.6em; text-align: left; }
section.kaynaklar li { margin-bottom: 0.25em; }

/* gün sayfaları */
.gun { text-align: center; padding-top: 18%; }
.gun .no { font-size: 4em; font-weight: 600; color: #8f2a22; text-indent: 0; text-align: center; line-height: 1; }
.gun .etiket { font-variant: small-caps; letter-spacing: 0.15em; text-indent: 0; text-align: center; }
.gun h1 { margin-top: 0.4em; }
.gun ol { list-style: none; padding: 0; margin: 1.6em auto 0; text-align: center; }
.gun li { margin: 0.35em 0; }
.gun .sehir { font-style: italic; color: #6d625a; font-size: 0.9em; }

/* ön sayfalar */
.baslik { text-align: center; padding-top: 22%; }
.baslik .jp { font-size: 2.4em; letter-spacing: 0.3em; color: #8f2a22; text-indent: 0; text-align: center; }
.baslik h1 { font-size: 3em; letter-spacing: 0.12em; }
.baslik p { text-indent: 0; text-align: center; }
.kunye { margin-top: 30%; font-size: 0.8em; color: #6d625a; }
.kutu { margin: 1em 0; padding: 0.6em 1em; border-left: 3px solid #8f2a22; background-color: #f7f1e6; }
table.program { border-collapse: collapse; width: 100%; margin: 1em 0; font-size: 0.92em; }
table.program td { border-bottom: 1px solid #ddd0bf; padding: 0.35em 0.4em; vertical-align: top; text-align: left; }
table.program td.g { font-weight: 600; color: #8f2a22; white-space: nowrap; }
.kaynakca li { margin-bottom: 0.3em; font-size: 0.85em; text-align: left; }
.kapak { margin: 0; padding: 0; text-align: center; }
.kapak img { max-width: 100%; max-height: 100%; }
nav ol { list-style: none; padding-left: 1em; }
nav > ol { padding-left: 0; }
nav li { margin: 0.25em 0; }
"""


def stop_page(s: dict, n: int) -> str:
    parts = [
        f'<p class="kicker">{s["day"]}. Gün · {typo(s["city"])}</p>',
        f'<h1>{typo(s["title"])}</h1>',
        f'<p class="alt">{typo(s["subtitle"])}</p>' if s.get("subtitle") else "",
        '<p class="sus">· · ·</p>',
    ]
    for sec in s["sections"]:
        cls = SECTION_CLASS.get(sec["heading"], "")
        paras = "\n".join(f"<p>{typo(p)}</p>" for p in sec["paragraphs"])
        head = f"<h2>{typo(sec['heading'])}</h2>" if sec["heading"] else ""
        parts.append(f'<section class="{cls}">\n{head}\n{paras}\n</section>')
    if s.get("sources"):
        items = "\n".join(
            f'<li><a href="{html.escape(x["url"])}">{typo(x["title"])}</a></li>' for x in s["sources"]
        )
        parts.append(f'<section class="kaynaklar">\n<h2>Kaynaklar</h2>\n<ol>\n{items}\n</ol>\n</section>')
    return page(f'{n}. {s["title"]}', "\n".join(p for p in parts if p), "bodymatter chapter")


def main():
    stops = json.loads(DATA.read_text(encoding="utf-8"))
    days = {}
    for s in stops:
        days.setdefault(s["day"], []).append(s)

    files = {}   # path -> content
    spine = []   # (id, href)
    toc = []     # (title, href, children)

    # kapak
    files["OEBPS/text/kapak.xhtml"] = page("Kapak", '<div class="kapak"><img src="../img/kapak.jpg" alt="Japonya: Yedi günlük bir rehberin defteri"/></div>', "cover")
    spine.append(("kapak", "text/kapak.xhtml"))

    # başlık sayfası
    today = datetime.date.today()
    files["OEBPS/text/baslik.xhtml"] = page(TITLE, f"""<div class="baslik">
<p class="jp">日本</p>
<h1>JAPONYA</h1>
<p class="alt">{typo(SUBTITLE)}</p>
<p>Tokyo · Fuji · Hakone · Kyoto · Nara · Kobe · Osaka</p>
<p class="kunye">{len(stops)} durak · {len(days)} gün<br/>Metinler gerçek kaynaklardan derlenmiştir; her bölümün sonunda kaynakları bulunur.<br/>Sürüm: {today.strftime('%d.%m.%Y')} · mhsnlsy.github.io/japan</p>
</div>""", "titlepage")
    spine.append(("baslik", "text/baslik.xhtml"))

    # okuma notu ve program
    rows = "\n".join(
        f'<tr><td class="g">{d}. Gün</td><td><b>{typo(DAY_TITLES.get(d, ""))}</b><br/>'
        + " · ".join(typo(x["title"]) for x in days[d]) + "</td></tr>"
        for d in sorted(days)
    )
    files["OEBPS/text/onsoz.xhtml"] = page("Bu kitap nasıl okunur", f"""<h1>Bu kitap nasıl okunur</h1>
<p class="sus">· · ·</p>
<p class="first">Bu kitap, Japonya turunda anlatılmak üzere hazırlanmış {len(stops)} duraklık bir rehberin metinlerini bir araya getirir. Metinler yüksek sesle anlatılmak için yazıldı; bu yüzden cümleler kısa, dil konuşmaya yakındır. Kitap, gezinin sırasını izler: Her gün ayrı bir bölümdür, her durak o günün içinde bir alt bölümdür.</p>
<p>Her durak dört katmandan oluşur:</p>
<div class="kutu">
<p><b>Tarih</b> – Yerin hikâyesi: kim kurdu, neler yaşandı, adını nereden aldı.</p>
<p><b>Bugün</b> – Yerin bugünkü yüzü ve güncel gelişmeler.</p>
<p><b>Yakından bakış</b> – Az bilinen bir ayrıntı, bir yan hikâye ya da yakındaki bir köşe.</p>
<p><b>Pratik</b> – Grup için uygulamalı bilgiler: buluşma noktaları, görgü kuralları, alışveriş ve yemek önerileri.</p>
</div>
<p>Her durağın sonunda, metindeki bilgilerin dayandığı kaynakların listesi vardır. Kitabın sonunda bütün kaynaklar tek bir listede de toplanmıştır.</p>
<h2>Program</h2>
<table class="program">
{rows}
</table>""", "preface")
    spine.append(("onsoz", "text/onsoz.xhtml"))
    toc.append(("Bu kitap nasıl okunur", "text/onsoz.xhtml", []))

    n = 0
    for d in sorted(days):
        gid = f"gun{d}"
        cities = []
        for s in days[d]:
            for c in re.split(r"\s*→\s*", s["city"]):
                if c and c not in cities:
                    cities.append(c)
        items = "\n".join(
            f'<li><a href="durak-{s["id"]}.xhtml">{typo(s["title"])}</a></li>'
            for s in days[d]
        )
        files[f"OEBPS/text/{gid}.xhtml"] = page(f"{d}. Gün", f"""<div class="gun">
<p class="etiket">Gün</p>
<p class="no">{d}</p>
<h1>{typo(DAY_TITLES.get(d, ""))}</h1>
<p class="alt">{" · ".join(typo(c) for c in cities)}</p>
<ol>
{items}
</ol>
</div>""", "part")
        spine.append((gid, f"text/{gid}.xhtml"))
        children = []
        for s in days[d]:
            n += 1
            href = f"text/durak-{s['id']}.xhtml"
            files["OEBPS/" + href] = stop_page(s, n)
            sid = "d" + s["id"].replace("-", "_")
            spine.append((sid, href))
            children.append((s["title"], href, []))
        toc.append((f"{d}. Gün · {DAY_TITLES.get(d, '')}", f"text/{gid}.xhtml", children))

    # kaynakça
    seen = {}
    for s in stops:
        for x in s.get("sources", []):
            u = x["url"].rstrip("/")
            seen.setdefault(u, (x["title"], x["url"]))
    allsrc = sorted(seen.values(), key=lambda t: t[0].lower())
    items = "\n".join(f'<li><a href="{html.escape(u)}">{typo(t)}</a></li>' for t, u in allsrc)
    files["OEBPS/text/kaynakca.xhtml"] = page("Kaynakça", f"""<h1>Kaynakça</h1>
<p class="sus">· · ·</p>
<p class="first">Kitapta kullanılan {len(allsrc)} kaynak, alfabetik sırayla.</p>
<ol class="kaynakca">
{items}
</ol>""", "backmatter bibliography")
    spine.append(("kaynakca", "text/kaynakca.xhtml"))
    toc.append(("Kaynakça", "text/kaynakca.xhtml", []))

    # içindekiler (nav)
    def nav_ol(entries):
        out = []
        for t, h, ch in entries:
            sub = f"\n<ol>\n{nav_ol(ch)}\n</ol>" if ch else ""
            out.append(f'<li><a href="{h.replace("text/", "")}">{typo(t)}</a>{sub}</li>')
        return "\n".join(out)

    files["OEBPS/text/icindekiler.xhtml"] = page("İçindekiler", f"""<nav epub:type="toc" id="toc">
<h1>İçindekiler</h1>
<ol>
{nav_ol(toc)}
</ol>
</nav>
<nav epub:type="landmarks" id="landmarks" hidden="hidden">
<ol>
<li><a epub:type="cover" href="kapak.xhtml">Kapak</a></li>
<li><a epub:type="toc" href="icindekiler.xhtml">İçindekiler</a></li>
<li><a epub:type="bodymatter" href="gun1.xhtml">Metin</a></li>
</ol>
</nav>""")
    spine.insert(2, ("icindekiler", "text/icindekiler.xhtml"))

    # NCX (eski okuyucular için)
    counter = [0]

    def ncx_points(entries):
        out = []
        for t, h, ch in entries:
            counter[0] += 1
            i = counter[0]
            out.append(
                f'<navPoint id="np{i}" playOrder="{i}"><navLabel><text>{html.escape(t)}</text></navLabel>'
                f'<content src="{h}"/>{ncx_points(ch)}</navPoint>'
            )
        return "".join(out)

    files["OEBPS/toc.ncx"] = f"""<?xml version="1.0" encoding="utf-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1" xml:lang="tr">
<head><meta name="dtb:uid" content="{BOOK_ID}"/><meta name="dtb:depth" content="2"/>
<meta name="dtb:totalPageCount" content="0"/><meta name="dtb:maxPageNumber" content="0"/></head>
<docTitle><text>{TITLE}</text></docTitle>
<navMap>{ncx_points(toc)}</navMap>
</ncx>
"""

    files["OEBPS/css/kitap.css"] = CSS

    # manifest
    modified = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    man = [
        '<item id="nav" href="text/icindekiler.xhtml" media-type="application/xhtml+xml" properties="nav"/>',
        '<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>',
        '<item id="css" href="css/kitap.css" media-type="text/css"/>',
        '<item id="kapakimg" href="img/kapak.jpg" media-type="image/jpeg" properties="cover-image"/>',
    ]
    binaries = {"OEBPS/img/kapak.jpg": (EPUB_DIR / "kapak.jpg").read_bytes()}
    for i, fp in enumerate(sorted((EPUB_DIR / "fonts").glob("*.ttf"))):
        binaries[f"OEBPS/fonts/{fp.name}"] = fp.read_bytes()
        man.append(f'<item id="font{i}" href="fonts/{fp.name}" media-type="font/ttf"/>')
    for sid, href in spine:
        if sid == "icindekiler":
            continue
        man.append(f'<item id="{sid}" href="{href}" media-type="application/xhtml+xml"/>')
    itemrefs = "\n".join(
        '<itemref idref="%s"/>' % ("nav" if sid == "icindekiler" else sid) for sid, _ in spine
    )
    files["OEBPS/content.opf"] = f"""<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid" xml:lang="tr">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="bookid">{BOOK_ID}</dc:identifier>
<dc:title>{TITLE}: {SUBTITLE}</dc:title>
<dc:creator>{CREATOR}</dc:creator>
<dc:language>tr</dc:language>
<dc:subject>Japonya</dc:subject>
<dc:subject>Gezi rehberi</dc:subject>
<dc:description>Tokyo, Fuji, Hakone, Kyoto, Nara, Kobe ve Osaka'da {len(stops)} durak için tarih, bugün, yakından bakış ve pratik bilgiler.</dc:description>
<dc:date>{today.isoformat()}</dc:date>
<meta property="dcterms:modified">{modified}</meta>
<meta name="cover" content="kapakimg"/>
</metadata>
<manifest>
{chr(10).join(man)}
</manifest>
<spine toc="ncx">
{itemrefs}
</spine>
</package>
"""

    files["META-INF/container.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>
"""

    OUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUT, "w") as z:
        z.writestr(zipfile.ZipInfo("mimetype"), "application/epub+zip", compress_type=zipfile.ZIP_STORED)
        for path, content in files.items():
            z.writestr(path, content.encode("utf-8"), compress_type=zipfile.ZIP_DEFLATED)
        for path, data in binaries.items():
            z.writestr(path, data, compress_type=zipfile.ZIP_DEFLATED)
    print(f"EPUB: {OUT.relative_to(ROOT)} ({OUT.stat().st_size // 1024} KB, {len(stops)} durak)")


if __name__ == "__main__":
    main()
