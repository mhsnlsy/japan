// Japonya Ekranı: her yer için birkaç özgür lisanslı fotoğrafı ve atfını Wikimedia Commons'tan bulur, indirir.
// Kaynak: ekran/data/yerler.json ("wiki" = İngilizce Vikipedi madde adı; isteğe bağlı "ara" = Commons araması,
//         "kategori" = Commons kategorisi; yoksa Wikidata'daki Commons kategorisi kullanılır).
// Elle seçim: ekran/data/foto-secim.json  { "id": ["File:ilk.jpg", "File:ikinci.jpg"] }  (önce bunlar gelir)
// Elle ret:   ekran/data/foto-ret.json    ["File:istenmeyen.jpg", ...]                    (hiç seçilmez)
// Çıktı:
//   ekran/build-foto/<ad>.jpg               yeni indirilen ham resimler; ekran/build-foto/yeni.txt listesi
//   ekran/app/src/main/assets/yerler.json   uygulamanın okuduğu liste (metin + fotoğraflar ve atıfları)
// Daha önce indirilmiş (assets/foto'da duran) fotoğraflar yeniden indirilmez.
// Kullanım (depo kökünden): node ekran/scripts/fotograflari_bul.mjs
import { readFileSync, writeFileSync, mkdirSync, existsSync } from "node:fs";
import { createHash } from "node:crypto";

const ROOT = "ekran";
const ASSETS = ROOT + "/app/src/main/assets";
const places = JSON.parse(readFileSync(ROOT + "/data/yerler.json", "utf8"));
const PINNED = JSON.parse(readFileSync(ROOT + "/data/foto-secim.json", "utf8"));
const REJECT = new Set(existsSync(ROOT + "/data/foto-ret.json") ? JSON.parse(readFileSync(ROOT + "/data/foto-ret.json", "utf8")) : []);
const PER_PLACE = 4;      // her yer için hedeflenen fotoğraf sayısı
const MIN_PER_PLACE = 3;  // bunun altı uyarı
const WIDTH = 1600;
const UA = "japonya-ekrani/1.1 (https://github.com/mhsnlsy/japan)";
const RAW = ROOT + "/build-foto";
// Aday modu (ekran/data/aday-modu dosyası varsa): her yer için en iyi adayların küçük resimlerini indirir,
// elle seçmek için. Uygulamanın listesine dokunmaz.
const ADAY = existsSync(ROOT + "/data/aday-modu");
// Aday modunda dosyada yer kimlikleri yazılıysa yalnız onlar işlenir
const ADAY_IDS = ADAY ? readFileSync(ROOT + "/data/aday-modu", "utf8").split(/\s+/).filter(Boolean) : [];
const adaylar = {};
mkdirSync(RAW, { recursive: true });
mkdirSync(ASSETS + "/foto", { recursive: true });

// Önceki çalıştırmadan kalan fotoğraflar: Commons adı -> dosya
const existing = {};
try {
  for (const e of JSON.parse(readFileSync(ASSETS + "/yerler.json", "utf8")))
    for (const f of e.fotolar || []) if (existsSync(ASSETS + "/" + f.dosya)) existing[f.commons] = f;
} catch { /* ilk çalıştırma */ }

const sleep = ms => new Promise(r => setTimeout(r, ms));
async function api(host, params) {
  const url = new URL("https://" + host + "/w/api.php");
  for (const [k, v] of Object.entries({ format: "json", formatversion: "2", ...params })) url.searchParams.set(k, v);
  for (let attempt = 1; attempt <= 6; attempt++) {
    const response = await fetch(url, { headers: { "User-Agent": UA } });
    if (response.ok) {
      const doc = await response.json();
      if (!doc.error) return doc;
    }
    await sleep(attempt * 2500);
  }
  throw new Error("API hatası: " + url);
}

const stripHtml = s => String(s || "").replace(/<[^>]*>/g, " ").replace(/&amp;/g, "&").replace(/&quot;/g, '"')
  .replace(/&#0?39;/g, "'").replace(/&nbsp;/g, " ").replace(/\s+/g, " ").trim();
// Fotoğraf olmayanları ve yeri göstermeyen ayrıntıları ele.
const BAD = /plan|map|karte|drawing|diagram|logo|seal|emblem|coat of arms|layout|svg|ukiyo|woodblock|print|model|interior|inside|ticket|signboard|sign board|menu|omikuji|stamp|goshuin|souvenir|mascot|poster|brochure|leaflet|screenshot|museum|exhibit|close-?up|detail|food|ramen|sushi|selfie|cosplay|wedding|portrait/i;
// Eski fotoğraf, baskı ve kartpostallar (dosya adında)
const OLD = /LCCN|MET DP|Hokusai|Hiroshige|ukiyo|from the series|woodcut|engraving|postcard|herinneringen|\bRP-P-|Mask request|Alcohol spray|\b1[89]\d\d\b|Meiji era|Taisho|Showa|Shōwa|NDL|Kusakabe|Beato|Ogawa Kazumasa|Tamamura/i;
// Eski fotoğraf işaretleri (açıklamada; yapım yılları geçebildiği için yıl aranmaz)
const OLD_DESC = /hand-colou?red|albumen|postcard|lantern slide|glass plate|stereograph|Meiji era|Taishō era|Taisho era|Kusakabe|Beato|Ogawa Kazumasa|Tamamura/i;
const QUALITY = { "Category:Featured pictures on Wikimedia Commons": 100, "Category:Quality images": 60, "Category:Valued images sorted by promotion date": 40 };

const nameFor = (id, title) => "foto/" + id + "-" + createHash("sha1").update(title).digest("hex").slice(0, 8) + ".jpg";

async function search(query, limit = 30) {
  const doc = await api("commons.wikimedia.org", { action: "query", list: "search", srnamespace: "6", srlimit: String(limit), srsearch: query + " filetype:bitmap" });
  return (doc.query.search || []).map(h => h.title).filter(t => /\.jpe?g$/i.test(t) && !BAD.test(t) && !OLD.test(t));
}

async function categoryFiles(cat) {
  const doc = await api("commons.wikimedia.org", { action: "query", list: "categorymembers", cmtitle: cat, cmtype: "file", cmlimit: "500", cmsort: "timestamp", cmdir: "desc" });
  return (doc.query.categorymembers || []).map(m => m.title).filter(t => /\.jpe?g$/i.test(t) && !BAD.test(t) && !OLD.test(t));
}

// Commons dosya bilgileri (50'lik gruplar halinde)
const infoCache = {};
async function infos(titles) {
  const need = [...new Set(titles)].filter(t => !(t in infoCache));
  for (let i = 0; i < need.length; i += 50) {
    const batch = need.slice(i, i + 50);
    const doc = await api("commons.wikimedia.org", {
      action: "query", prop: "imageinfo|categories", iiprop: "url|size|extmetadata", iiurlwidth: String(WIDTH),
      clcategories: Object.keys(QUALITY).join("|"), cllimit: "max", titles: batch.join("|"),
    });
    const norm = {};
    for (const n of doc.query.normalized || []) norm[n.to] = n.from;
    for (const page of doc.query.pages || []) {
      const info = page.imageinfo && page.imageinfo[0];
      const key = norm[page.title] || page.title;
      if (!info) { infoCache[key] = null; continue; }
      const meta = info.extmetadata || {};
      const license = stripHtml(meta.LicenseShortName && meta.LicenseShortName.value);
      const nonFree = String(meta.NonFree && meta.NonFree.value || "").toLowerCase() === "true";
      const free = !nonFree && /^(cc[ -]|public domain|pd|attribution|gfdl|cc0|fal|free art|no restrictions)/i.test(license);
      const when = stripHtml(meta.DateTimeOriginal && meta.DateTimeOriginal.value);
      const year = Number((when.match(/\b(1[89]\d\d|20\d\d)\b/) || [])[1] || 0);
      let quality = 0;
      for (const c of page.categories || []) quality = Math.max(quality, QUALITY[c.title] || 0);
      infoCache[key] = {
        title: page.title, w: info.width, h: info.height, url: info.thumburl || info.url, page: info.descriptionurl,
        license, free, year, quality,
        author: stripHtml(meta.Artist && meta.Artist.value).slice(0, 100) || "Bilinmiyor",
        desc: stripHtml(meta.ImageDescription && meta.ImageDescription.value).slice(0, 400),
      };
    }
  }
  return titles.map(t => infoCache[t]).filter(Boolean);
}

const usable = (i, strict) => i && i.free && !REJECT.has(i.title) && i.w >= (strict ? 1600 : 1200) && i.h >= (strict ? 1000 : 800)
  && !(i.year && i.year < 1990) && !OLD_DESC.test(i.desc);

// Ana fotoğraf (sabitlenmemişse): önce istenen arama, sonra Vikipedi ana görseli, Wikidata P18 ya da arama
async function mainCandidate(p, page, qid) {
  if (p.ara && p.ara_once) { const s = await search(p.ara); if (s[0]) return s[0]; }
  if (page && page.pageimage && /\.jpe?g$/i.test(page.pageimage) && !BAD.test(page.pageimage)) return "File:" + page.pageimage;
  if (qid) {
    const wd = await api("www.wikidata.org", { action: "wbgetclaims", entity: qid, property: "P18" });
    const c = wd.claims && wd.claims.P18 && wd.claims.P18[0];
    const name = c && c.mainsnak.datavalue && c.mainsnak.datavalue.value;
    if (name && /\.jpe?g$/i.test(name)) return "File:" + name;
  }
  const s = await search(p.ara || p.wiki); return s[0] || null;
}

// Vikipedi sayfaları ve Wikidata öğeleri
const pages = {};
for (let i = 0; i < places.length; i += 40) {
  const batch = places.slice(i, i + 40);
  const doc = await api("en.wikipedia.org", { action: "query", prop: "pageimages|pageprops", piprop: "name", ppprop: "wikibase_item", redirects: "1", titles: batch.map(p => p.wiki).join("|") });
  const map = {};
  for (const r of [...(doc.query.normalized || []), ...(doc.query.redirects || [])]) map[r.from] = r.to;
  for (const p of batch) {
    let t = p.wiki; for (let k = 0; k < 3 && map[t]; k++) t = map[t];
    pages[p.id] = (doc.query.pages || []).find(pg => pg.title === t && !pg.missing) || null;
  }
}

const problems = [];
const out = [];
const toDownload = [];
for (const p of places) {
  if (ADAY && ADAY_IDS.length && !ADAY_IDS.includes(p.id)) continue;
  const page = pages[p.id];
  const qid = page && page.pageprops && page.pageprops.wikibase_item;
  if (!page) problems.push(p.id + ": Vikipedi maddesi yok (" + p.wiki + ")");

  const ordered = (PINNED[p.id] || []).filter(t => !REJECT.has(t));
  if (!ordered.length) { const m = await mainCandidate(p, page, qid); if (m && !REJECT.has(m)) ordered.push(m); }

  // Ek adaylar: Commons kategorisi (en güvenilir) ve arama
  let cat = p.kategori || null;
  if (!cat && p.kategori_ara) {
    const cs = await api("commons.wikimedia.org", { action: "query", list: "search", srnamespace: "14", srlimit: "8", srsearch: p.kategori_ara });
    const names = (cs.query.search || []).map(h => h.title);
    console.log(p.id + " kategori adayları: " + names.join(" | "));
    if (names[0]) cat = names[0];
  }
  if (!cat && qid) {
    const wd = await api("www.wikidata.org", { action: "wbgetclaims", entity: qid, property: "P373" });
    const c = wd.claims && wd.claims.P373 && wd.claims.P373[0];
    const v = c && c.mainsnak.datavalue && c.mainsnak.datavalue.value;
    if (v) cat = "Category:" + v;
  }
  const fromCat = cat ? await categoryFiles(cat) : [];
  const fromSearch = await search(p.ara || p.wiki, ADAY ? 50 : 30);
  for (const q of p.ara_ek || []) for (const t of await search(q, ADAY ? 40 : 20)) if (!fromSearch.includes(t)) fromSearch.push(t);
  const candInfo = await infos([...ordered, ...fromCat, ...fromSearch]);
  const byTitle = Object.fromEntries(candInfo.map(i => [i.title, i]));
  const catSet = new Set(fromCat), searchRank = Object.fromEntries(fromSearch.map((t, k) => [t, k]));

  if (ADAY) {
    const cscore = i => i.quality * 1.5 + (i.title in searchRank ? Math.max(0, 25 - searchRank[i.title] / 2) : 0) + (catSet.has(i.title) ? 8 : 0)
      + (i.w / i.h >= 1.3 && i.w / i.h <= 2.2 ? 10 : i.w / i.h < 1 ? -20 : 0) + Math.min(i.w * i.h / 1e7, 3) * 3;
    const pool = candInfo.filter(i => usable(i, false)).sort((a, b) => cscore(b) - cscore(a));
    const list = [...new Set([...ordered, ...pool.map(i => i.title)])].slice(0, 20);
    adaylar[p.id] = list;
    console.log(p.id + ": kategori " + fromCat.length + ", arama " + fromSearch.length + ", uygun " + pool.length + " (" + (cat || "-") + ")");
    mkdirSync(RAW + "/aday/" + p.id, { recursive: true });
    for (let k = 0; k < list.length; k++) {
      const u = "https://commons.wikimedia.org/wiki/Special:FilePath/" + encodeURIComponent(list[k].replace(/^File:/, "")) + "?width=330";
      for (let attempt = 1; attempt <= 5; attempt++) {
        const r = await fetch(u, { headers: { "User-Agent": UA } });
        if (r.ok) { writeFileSync(RAW + "/aday/" + p.id + "/" + String(k).padStart(2, "0") + ".jpg", Buffer.from(await r.arrayBuffer())); break; }
        await sleep(attempt * 3000);
      }
      await sleep(150);
    }
    console.log(p.id + ": " + list.length + " aday");
    continue;
  }

  const picked = [];
  const authors = new Set();
  for (const t of ordered) {
    const i = byTitle[t] || (await infos([t]))[0];
    if (i && i.free && !REJECT.has(i.title)) { picked.push(i); authors.add(i.author); }
    else problems.push(p.id + ": sabit fotoğraf kullanılamadı (" + t + ")");
  }
  const score = i => i.quality + Math.min(i.w * i.h / 1e7, 3) * 6 + (catSet.has(i.title) ? 12 : 0)
    + (i.title in searchRank ? Math.max(0, 10 - searchRank[i.title] / 2) : 0)
    + (i.w / i.h >= 1.3 && i.w / i.h <= 2.2 ? 10 : i.w / i.h < 1 ? -15 : 0);
  const pinnedEnough = (PINNED[p.id] || []).length >= MIN_PER_PLACE;
  for (const strict of (pinnedEnough ? [] : [true, false])) {
    const pool = candInfo.filter(i => usable(i, strict) && !picked.some(x => x.title === i.title)).sort((a, b) => score(b) - score(a));
    for (const i of pool) {
      if (picked.length >= PER_PLACE) break;
      if (authors.has(i.author) && i.author !== "Bilinmiyor") continue; // aynı kişinin birbirine benzeyen çekimlerini ele
      picked.push(i); authors.add(i.author);
    }
  }
  if (picked.length < MIN_PER_PLACE) problems.push(p.id + ": yalnız " + picked.length + " fotoğraf bulundu (kategori: " + (cat || "yok") + ")");

  const fotolar = [];
  for (const i of picked) {
    const old = existing[i.title];
    const dosya = old ? old.dosya : nameFor(p.id, i.title);
    if (!old) toDownload.push({ id: p.id, url: i.url, dosya });
    fotolar.push({ dosya, commons: i.title, sayfa: i.page, yazar: i.author, lisans: i.license });
  }
  out.push({ id: p.id, ad: p.ad, ja: p.ja, yer: p.yer, yil: p.yil, metin: p.metin, fotolar });
  console.log(p.id + " (" + (cat || "kategori yok") + "): " + fotolar.map(f => f.commons.replace(/^File:/, "")).join(" | "));
}

if (ADAY) {
  writeFileSync(RAW + "/aday/adaylar.json", JSON.stringify(adaylar, null, 1) + "\n");
  for (const p of problems) console.log("UYARI " + p);
  process.exit(0);
}

// İndirme (Wikimedia'yı yormadan, tek tek)
const done = [];
for (const d of toDownload) {
  const target = RAW + "/" + d.dosya.replace(/^foto\//, "");
  let ok = existsSync(target);
  for (let attempt = 1; attempt <= 6 && !ok; attempt++) {
    const r = await fetch(d.url, { headers: { "User-Agent": UA } });
    if (r.ok) { writeFileSync(target, Buffer.from(await r.arrayBuffer())); ok = true; }
    else await sleep(attempt * 4000);
  }
  await sleep(400);
  if (ok) done.push(d.dosya);
  else {
    problems.push(d.id + ": indirilemedi (" + d.url + ")");
    const e = out.find(x => x.id === d.id); e.fotolar = e.fotolar.filter(f => f.dosya !== d.dosya);
  }
}

writeFileSync(RAW + "/yeni.txt", done.join("\n") + (done.length ? "\n" : ""));
writeFileSync(ASSETS + "/yerler.json", JSON.stringify(out, null, 1) + "\n");
const total = out.reduce((n, e) => n + e.fotolar.length, 0);
console.log("Yer: " + out.length + ", fotoğraf: " + total + ", yeni indirilen: " + done.length);
for (const p of problems) console.log("UYARI " + p);
