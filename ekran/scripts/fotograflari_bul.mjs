// Japonya Ekranı: her yer için özgür lisanslı fotoğrafı ve atfını Wikimedia Commons'tan bulur, indirir.
// Kaynak: ekran/data/yerler.json ("wiki" = İngilizce Vikipedi madde adı; isteğe bağlı "ara" = Commons araması).
// Elle seçim: ekran/data/foto-secim.json  { "id": "File:....jpg" }
// Çıktı:
//   ekran/build-foto/<id>.jpg          ham indirilen resimler (iş akışı küçültüp assets/foto'ya yazar)
//   ekran/app/src/main/assets/yerler.json  uygulamanın okuduğu liste (metin + fotoğraf atfı)
// Kullanım (depo kökünden): node ekran/scripts/fotograflari_bul.mjs
import { readFileSync, writeFileSync, mkdirSync, existsSync } from "node:fs";

const ROOT = "ekran";
const places = JSON.parse(readFileSync(ROOT + "/data/yerler.json", "utf8"));
const OVERRIDES = JSON.parse(readFileSync(ROOT + "/data/foto-secim.json", "utf8"));
const UA = "japonya-ekrani/1.0 (https://github.com/mhsnlsy/japan)";
const WIDTH = 1920;
const RAW = ROOT + "/build-foto";
mkdirSync(RAW, { recursive: true });
mkdirSync(ROOT + "/app/src/main/assets/foto", { recursive: true });

async function api(host, params) {
  const url = new URL("https://" + host + "/w/api.php");
  for (const [k, v] of Object.entries({ format: "json", formatversion: "2", ...params })) url.searchParams.set(k, v);
  for (let attempt = 1; attempt <= 4; attempt++) {
    const response = await fetch(url, { headers: { "User-Agent": UA } });
    if (response.ok) return response.json();
    await new Promise(r => setTimeout(r, attempt * 2000));
  }
  throw new Error("API hatası: " + url);
}

const stripHtml = s => String(s || "").replace(/<[^>]*>/g, " ").replace(/&amp;/g, "&").replace(/&quot;/g, '"')
  .replace(/&#0?39;/g, "'").replace(/&nbsp;/g, " ").replace(/\s+/g, " ").trim();
const BAD = /plan|map|karte|drawing|diagram|logo|seal|emblem|coat|layout|svg|ukiyo|woodblock|print|model|interior/i;

async function search(query) {
  const doc = await api("commons.wikimedia.org", { action: "query", list: "search", srnamespace: "6", srlimit: "20", srsearch: query + " filetype:bitmap" });
  // Aramada eski baskı ve gravürleri de ele: yalnız fotoğraf isteniyor.
  const OLD = /LCCN|MET DP|Hokusai|Hiroshige|ukiyo|from the series|woodcut|engraving|postcard|herinneringen|\bRP-P-|Mask request|Alcohol spray/i;
  return (doc.query.search || []).map(h => h.title).filter(t => /\.jpe?g$/i.test(t) && !BAD.test(t) && !OLD.test(t));
}

const problems = [];
const chosen = {};

// 1) Elle seçilenler, 2) önce arama istenenler, 3) Vikipedi ana görseli, 4) Wikidata P18, 5) Commons araması.
for (const p of places) if (OVERRIDES[p.id]) chosen[p.id] = OVERRIDES[p.id];
for (const p of places.filter(p => !chosen[p.id] && p.ara && p.ara_once)) {
  const hits = await search(p.ara);
  console.log(p.id + " adayları: " + hits.slice(0, 8).join(" | "));
  if (hits[0]) { chosen[p.id] = hits[0]; problems.push(p.id + ": aramadan seçildi (" + hits[0] + ")"); }
}

const want = places.filter(p => !chosen[p.id]);
for (let i = 0; i < want.length; i += 40) {
  const batch = want.slice(i, i + 40);
  const doc = await api("en.wikipedia.org", { action: "query", prop: "pageimages|pageprops", piprop: "name", ppprop: "wikibase_item", redirects: "1", titles: batch.map(p => p.wiki).join("|") });
  const map = {};
  for (const r of [...(doc.query.normalized || []), ...(doc.query.redirects || [])]) map[r.from] = r.to;
  for (const p of batch) {
    let t = p.wiki; for (let k = 0; k < 3 && map[t]; k++) t = map[t];
    const page = (doc.query.pages || []).find(pg => pg.title === t);
    if (!page || page.missing) { problems.push(p.id + ": Vikipedi maddesi yok (" + p.wiki + ")"); continue; }
    if (page.pageimage && /\.jpe?g$/i.test(page.pageimage) && !BAD.test(page.pageimage)) { chosen[p.id] = "File:" + page.pageimage; continue; }
    const qid = page.pageprops && page.pageprops.wikibase_item;
    if (qid) {
      const wd = await api("www.wikidata.org", { action: "wbgetclaims", entity: qid, property: "P18" });
      const claim = wd.claims && wd.claims.P18 && wd.claims.P18[0];
      const name = claim && claim.mainsnak && claim.mainsnak.datavalue && claim.mainsnak.datavalue.value;
      if (name && /\.jpe?g$/i.test(name)) { chosen[p.id] = "File:" + name; continue; }
    }
  }
}
for (const p of places.filter(p => !chosen[p.id])) {
  const hits = await search(p.ara || p.wiki);
  console.log(p.id + " adayları: " + hits.slice(0, 8).join(" | "));
  if (hits[0]) { chosen[p.id] = hits[0]; problems.push(p.id + ": aramadan seçildi (" + hits[0] + ")"); }
}

const out = [];
for (const p of places) {
  const file = chosen[p.id];
  const entry = { id: p.id, ad: p.ad, ja: p.ja, yer: p.yer, yil: p.yil, metin: p.metin, foto: null };
  if (!file) { problems.push(p.id + ": fotoğraf bulunamadı"); out.push(entry); continue; }
  const doc = await api("commons.wikimedia.org", { action: "query", prop: "imageinfo", iiprop: "url|size|extmetadata", iiurlwidth: String(WIDTH), titles: file });
  const page = doc.query.pages && doc.query.pages[0];
  const info = page && page.imageinfo && page.imageinfo[0];
  if (!info) { problems.push(p.id + ": Commons'ta yok (" + file + ")"); out.push(entry); continue; }
  const meta = info.extmetadata || {};
  const license = stripHtml(meta.LicenseShortName && meta.LicenseShortName.value);
  const nonFree = String(meta.NonFree && meta.NonFree.value || "").toLowerCase() === "true";
  const free = !nonFree && /^(cc[ -]|public domain|pd|attribution|gfdl|cc0|fal|free art|no restrictions)/i.test(license);
  if (!free) { problems.push(p.id + ": lisans uygun değil (" + license + ", " + file + ")"); out.push(entry); continue; }
  const url = info.thumburl || info.url;
  const target = RAW + "/" + p.id + ".jpg";
  if (!existsSync(target)) {
    let ok = false;
    for (let attempt = 1; attempt <= 4 && !ok; attempt++) {
      const r = await fetch(url, { headers: { "User-Agent": UA } });
      if (r.ok) { writeFileSync(target, Buffer.from(await r.arrayBuffer())); ok = true; }
      else await new Promise(res => setTimeout(res, attempt * 3000));
    }
    if (!ok) { problems.push(p.id + ": indirilemedi (" + url + ")"); out.push(entry); continue; }
  }
  entry.foto = {
    dosya: "foto/" + p.id + ".jpg",
    commons: page.title,
    sayfa: info.descriptionurl,
    yazar: stripHtml(meta.Artist && meta.Artist.value).slice(0, 100) || "Bilinmiyor",
    lisans: license,
  };
  out.push(entry);
}

writeFileSync(ROOT + "/app/src/main/assets/yerler.json", JSON.stringify(out, null, 1) + "\n");
console.log("Fotoğrafı olan yer: " + out.filter(e => e.foto).length + "/" + places.length);
for (const p of problems) console.log("UYARI " + p);
