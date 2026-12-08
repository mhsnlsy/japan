(() => {
  "use strict";

  const DAY_NAMES = {
    1: "Tokyo: Ginza ve Akihabara",
    2: "Tokyo: Asakusa, Harajuku, Shibuya",
    3: "Fuji çevresi ve Tokyo",
    4: "Kyoto",
    5: "Arashiyama, Nara ve Osaka",
    6: "Kobe ve Osaka",
    7: "Osaka",
  };
  const SPEEDS = [1, 1.15, 1.3, 0.9];

  const app = document.getElementById("app");
  const audio = document.getElementById("audio");
  const player = document.getElementById("player");
  const playerTitle = document.getElementById("player-title");
  const playerKicker = document.getElementById("player-kicker");
  const speedBtn = document.getElementById("speed");
  const autoNext = document.getElementById("autonext");

  let stops = [];
  let manifest = {};
  let currentId = null;

  const store = {
    get(k, d) { try { const v = localStorage.getItem(k); return v === null ? d : JSON.parse(v); } catch { return d; } },
    set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch { /* yok say */ } },
  };

  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const num = (s) => String(stops.indexOf(s) + 1);
  const minutes = (s) => Math.max(1, Math.round(s.words / 115));
  const hasAudio = (s) => Boolean(manifest[s.id]);
  const audioUrl = (s) => `audio/${s.id}.mp3?v=${(manifest[s.id] || {}).hash || s.hash}`;

  function renderHome() {
    document.title = "Japonya Sesli Rehber";
    const byDay = {};
    stops.forEach((s) => (byDay[s.day] = byDay[s.day] || []).push(s));
    const days = Object.keys(byDay).map(Number).sort((a, b) => a - b);
    const ready = stops.filter(hasAudio).length;

    app.innerHTML = `
      <section class="intro">
        <h1>Yedi günde Japonya</h1>
        <p>${stops.length} durak, her biri tarih, bugünkü hayat ve pratik bilgilerle. Bir durağa dokunun ve okuyun${ready ? " ya da dinleyin" : ""}.</p>
        <p><a class="ebook" href="japonya-rehberi.epub" download>Kitap olarak indir (EPUB)</a></p>
        ${ready > 0 && ready < stops.length ? `<p class="notice">${ready} / ${stops.length} durağın sesi hazır. Diğerleri hazırlanıyor.</p>` : ""}
      </section>
      <nav class="days" aria-label="Günler">
        ${days.map((d) => `<button class="day-tab" type="button" data-day="${d}" aria-pressed="false">${d}. Gün</button>`).join("")}
      </nav>
      ${days.map((d) => `
        <section class="day-block" id="gun-${d}">
          <div class="day-head"><h2>${d}. Gün</h2><span>${esc(DAY_NAMES[d] || "")}</span></div>
          ${byDay[d].map((s) => `
            <a class="stop${s.id === currentId && !audio.paused ? " playing" : ""}" href="#/durak/${s.id}" data-id="${s.id}">
              <span class="stop-num">${num(s)}</span>
              <span>
                <span class="stop-title">${esc(s.title)}</span>
                <span class="stop-sub">${esc(s.city)} · ${esc(s.subtitle)}</span>
              </span>
              <span class="stop-meta">${hasAudio(s) ? `${minutes(s)} dk ▶` : ""}</span>
            </a>`).join("")}
        </section>`).join("")}
    `;

    app.querySelectorAll(".day-tab").forEach((b) =>
      b.addEventListener("click", () => {
        document.getElementById(`gun-${b.dataset.day}`).scrollIntoView({ behavior: "smooth", block: "start" });
      })
    );
    const obs = new IntersectionObserver((entries) => {
      entries.forEach((e) => {
        if (e.isIntersecting) {
          const d = e.target.id.split("-")[1];
          app.querySelectorAll(".day-tab").forEach((b) => b.setAttribute("aria-pressed", String(b.dataset.day === d)));
        }
      });
    }, { rootMargin: "-130px 0px -60% 0px" });
    app.querySelectorAll(".day-block").forEach((el) => obs.observe(el));

    const y = store.get("homeScroll", 0);
    requestAnimationFrame(() => window.scrollTo(0, y));
  }

  function renderStop(id) {
    const s = stops.find((x) => x.id === id);
    if (!s) return renderHome();
    const i = stops.indexOf(s);
    const prev = stops[i - 1];
    const next = stops[i + 1];
    document.title = `${s.title} · Japonya Sesli Rehber`;
    const maps = `https://www.google.com/maps/search/?api=1&query=${s.lat},${s.lng}`;

    app.innerHTML = `
      <article class="detail">
        <a class="back" href="#/">← Tüm duraklar</a>
        <div class="kicker">${s.day}. Gün · ${esc(s.city)} · Durak ${num(s)}</div>
        <h1>${esc(s.title)}</h1>
        <p class="subtitle">${esc(s.subtitle)}</p>
        <div class="actions">
          ${hasAudio(s) ? `<button class="btn" type="button" id="play">▶ Dinle · ${minutes(s)} dk</button>` : ""}
          <a class="btn ghost" href="${maps}" target="_blank" rel="noopener">Haritada aç</a>
        </div>
        ${s.sections.map((sec) => `
          <section class="section ${sec.heading === "Pratik" ? "pratik" : ""}">
            ${sec.heading ? `<h2>${esc(sec.heading)}</h2>` : ""}
            ${sec.paragraphs.map((p) => `<p>${esc(p)}</p>`).join("")}
          </section>`).join("")}
        ${s.sources && s.sources.length ? `
          <section class="section sources">
            <h2>Kaynaklar</h2>
            <ul>${s.sources.map((x) => `<li><a href="${esc(x.url)}" target="_blank" rel="noopener">${esc(x.title)}</a></li>`).join("")}</ul>
          </section>` : ""}
        <nav class="pager">
          ${prev ? `<a href="#/durak/${prev.id}"><span>← Önceki</span>${esc(prev.title)}</a>` : "<span></span>"}
          ${next ? `<a class="next" href="#/durak/${next.id}"><span>Sonraki →</span>${esc(next.title)}</a>` : "<span></span>"}
        </nav>
      </article>`;
    window.scrollTo(0, 0);
    const btn = document.getElementById("play");
    if (btn && hasAudio(s)) btn.addEventListener("click", () => play(s, true));
  }

  function play(s, start) {
    if (!hasAudio(s)) return;
    if (currentId !== s.id) {
      currentId = s.id;
      audio.src = audioUrl(s);
      const saved = store.get(`pos:${s.id}`, 0);
      if (saved > 5) audio.addEventListener("loadedmetadata", () => { audio.currentTime = saved; }, { once: true });
    }
    player.hidden = false;
    playerKicker.textContent = `${s.day}. Gün · ${num(s)}`;
    playerTitle.textContent = s.title;
    playerTitle.href = `#/durak/${s.id}`;
    audio.playbackRate = store.get("speed", 1);
    store.set("last", s.id);
    if (start) audio.play().catch(() => {});
  }

  function route() {
    if (location.hash.startsWith("#/") === false || location.hash === "#/") {
      renderHome();
    }
    const m = location.hash.match(/^#\/durak\/([\w-]+)/);
    if (m) renderStop(m[1]);
    app.focus({ preventScroll: true });
  }

  window.addEventListener("scroll", () => {
    if (!location.hash.startsWith("#/durak/")) store.set("homeScroll", window.scrollY);
  }, { passive: true });

  audio.addEventListener("timeupdate", () => {
    if (currentId) store.set(`pos:${currentId}`, Math.floor(audio.currentTime));
  });
  audio.addEventListener("ended", () => {
    store.set(`pos:${currentId}`, 0);
    if (!autoNext.checked) return;
    const i = stops.findIndex((x) => x.id === currentId);
    const next = stops.slice(i + 1).find(hasAudio);
    if (next) { location.hash = `#/durak/${next.id}`; play(next, true); }
  });

  speedBtn.addEventListener("click", () => {
    const cur = store.get("speed", 1);
    const nxt = SPEEDS[(SPEEDS.indexOf(cur) + 1) % SPEEDS.length];
    store.set("speed", nxt);
    audio.playbackRate = nxt;
    speedBtn.textContent = `${String(nxt).replace(".", ",")}×`;
  });
  autoNext.checked = store.get("autonext", false);
  autoNext.addEventListener("change", () => store.set("autonext", autoNext.checked));
  speedBtn.textContent = `${String(store.get("speed", 1)).replace(".", ",")}×`;

  Promise.all([
    fetch("data/stops.json").then((r) => r.json()),
    fetch("audio/manifest.json").then((r) => (r.ok ? r.json() : {})).catch(() => ({})),
  ]).then(([s, m]) => {
    stops = s;
    manifest = m;
    const last = stops.find((x) => x.id === store.get("last", null));
    if (last && hasAudio(last)) play(last, false);
    window.addEventListener("hashchange", route);
    route();
  }).catch(() => {
    app.innerHTML = `<p class="notice">Rehber yüklenemedi. Sayfayı yenileyin.</p>`;
  });
})();
