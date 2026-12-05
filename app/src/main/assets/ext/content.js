// Content script (monde isolé) : injecte page() dans le monde de la page au document-start,
// avant les scripts du site. Le site n'a pas de CSP, un <script> inline suffit.

// Partie DS : l'écran du haut ne montre que la moitié haute de #screen (256×384), en 4:3 centré.
// html.lcd-ds est posé par page() ; html.lcd-ui (bouton ☰ ou touche Retour) rend l'interface du site.
const CSS = `
/* --lcd-game : largeur de la zone de jeu, à gauche ; le reste est la colonne de panneaux. */
html.lcd-ds:not(.lcd-ui) { --lcd-game: calc(var(--lcd-vh, 100vh) * 4 / 3); --lcd-game-h: var(--lcd-vh, 100vh); }
/* GBA 3:2, colonne d'au moins 274 px (largeur native des colonnes du site). */
html.lcd-gba:not(.lcd-ui) { --lcd-game: min(calc(100vw - 274px), calc(var(--lcd-vh, 100vh) * 3 / 2)); --lcd-game-h: calc(var(--lcd-game) * 2 / 3); }
html.lcd-game:not(.lcd-ui), html.lcd-game:not(.lcd-ui) body { background: #000 !important; overflow: hidden !important; }
/* Un ancêtre avec container-type/contain/transform deviendrait le bloc conteneur du position: fixed. */
html.lcd-game:not(.lcd-ui) :has(#screen-wrap) {
  container-type: normal !important; contain: none !important; transform: none !important; filter: none !important;
}
html.lcd-game:not(.lcd-ui) body > header { display: none !important; }
/* Jeu à gauche. DS : 4:3 pleine hauteur, seule la moitié haute de #screen (écran DS du haut) est visible. */
html.lcd-game:not(.lcd-ui) #screen-wrap {
  position: fixed !important; left: 0 !important; top: 0 !important; right: auto !important; bottom: auto !important;
  width: var(--lcd-game) !important; height: var(--lcd-game-h) !important;
  max-width: none !important; max-height: none !important; margin: 0 !important; padding: 0 !important;
  transform: none !important; z-index: 2147483000 !important; background: #000 !important; overflow: hidden !important;
}
html.lcd-game:not(.lcd-ui) #screen {
  position: absolute !important; top: 0 !important; left: 0 !important;
  width: 100% !important; height: 100% !important;
  max-width: none !important; max-height: none !important; margin: 0 !important; aspect-ratio: auto !important;
  transform: none !important; image-rendering: pixelated !important;
}
html.lcd-ds:not(.lcd-ui) #screen { height: 200% !important; }
html.lcd-gba:not(.lcd-ui) #screen-wrap { top: calc((var(--lcd-vh, 100vh) - var(--lcd-game-h)) / 2) !important; }
/* Panneaux du site (joueurs, équipe, sauvages, chat…) en une colonne à droite du jeu. */
html.lcd-game:not(.lcd-ui) main {
  position: fixed !important; top: 0 !important; bottom: 0 !important; right: 0 !important;
  left: var(--lcd-game) !important; width: auto !important; height: auto !important;
  display: flex !important; flex-direction: column !important; gap: 8px !important;
  justify-content: flex-start !important; align-items: stretch !important;
  margin: 0 !important; padding: 44px 6px 24px !important; overflow-y: auto !important; overscroll-behavior: contain;
}
/* Les deux colonnes du site fusionnent : leurs sections deviennent des éléments de main, triés par importance. */
html.lcd-game:not(.lcd-ui) main > aside { display: contents !important; }
html.lcd-game:not(.lcd-ui) main > aside > * {
  margin: 0 !important; width: auto !important; max-width: none !important; flex: none !important;
  order: 50; contain: none !important; container-type: normal !important;
}
html.lcd-game:not(.lcd-ui) #players-section { order: 1 !important; }
html.lcd-game:not(.lcd-ui) #wild-section { order: 2 !important; }
html.lcd-game:not(.lcd-ui) #party-section { order: 3 !important; }
html.lcd-game:not(.lcd-ui) #soul-link-section { order: 4 !important; }
html.lcd-game:not(.lcd-ui) #chat-section { order: 5 !important; }
html.lcd-game:not(.lcd-ui) #invite-section { order: 90 !important; }
html.lcd-game:not(.lcd-ui) #support-section { order: 99 !important; }
html.lcd-game:not(.lcd-ui) #center { display: contents !important; }
html.lcd-game:not(.lcd-ui) #pad { display: none !important; }
/* Vitesse du jeu figée à ×1 (choix utilisateur) : liste masquée partout. */
#speed-field { display: none !important; }
#lcd-ui-btn { display: none; }
/* Mode DS : barre fine en tête de colonne. Interface du site affichée : petit bouton en haut à gauche pour revenir. */
html.lcd-game #lcd-ui-btn {
  display: block; position: fixed; top: 6px; left: 6px; z-index: 2147483647;
  height: 32px; padding: 0 12px; border: 0; border-radius: 8px;
  background: rgba(255, 255, 255, 0.14); color: #fff; font: 600 14px/32px system-ui, sans-serif;
}
html.lcd-game:not(.lcd-ui) #lcd-ui-btn {
  left: var(--lcd-game); right: 0; top: 0; height: 40px; border-radius: 0; padding: 0 12px;
  text-align: left; background: #16171b; border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}`;

function page(CSS, BRIDGE_URL) {
  if (window.__lcd) return;
  window.__lcd = true;

  // Sélecteurs et constantes du site, centralisés ici (le site peut changer).
  const SITE = {
    screenId: 'screen',
    dsWidth: 256,
    dsHeight: 384, // deux écrans 256×192 empilés (screen-split=50, screen-arrange=stacked)
    gbaWidth: 240,
    gbaHeight: 160,
    storage: { 'screen-split': '50', 'screen-arrange': 'stacked', controlsSource: 'keyboard', speed: '1' },
  };

  // 1. Option de découpe, écrite avant le chargement des scripts du site.
  try {
    for (const [k, v] of Object.entries(SITE.storage)) localStorage.setItem(k, v);
  } catch {}

  // 2. willReadFrequently sur #screen + repérage des dessins du site.
  let dirty = true;
  let drawn = false; // le site a dessiné au moins une frame (jeu lancé)
  const origGetContext = HTMLCanvasElement.prototype.getContext;
  HTMLCanvasElement.prototype.getContext = function (type, opts) {
    if (type === 'webgl2' && this.id === SITE.screenId) { // GBA : on note seulement que le jeu dessine
      const gl = origGetContext.call(this, type, opts);
      if (gl && !gl.__lcd) {
        gl.__lcd = true;
        for (const n of ['drawArrays', 'drawElements']) {
          const orig = gl[n];
          gl[n] = function (...a) { drawn = true; return orig.apply(this, a); };
        }
      }
      return gl;
    }
    const mine = type === '2d' && this.id === SITE.screenId;
    if (mine) opts = Object.assign({}, opts, { willReadFrequently: true });
    const ctx = origGetContext.call(this, type, opts);
    if (mine && ctx && !ctx.__lcd) {
      ctx.__lcd = true;
      for (const n of ['drawImage', 'putImageData']) {
        const orig = ctx[n];
        ctx[n] = function (...a) { dirty = drawn = true; window.__lcdDraws = (window.__lcdDraws || 0) + 1; return orig.apply(this, a); };
      }
    }
    return ctx;
  };

  // 3. Les événements synthétiques n'ont pas de pointeur actif : setPointerCapture lèverait une exception
  //    et interromprait le gestionnaire du site.
  const origCapture = Element.prototype.setPointerCapture;
  Element.prototype.setPointerCapture = function (id) {
    try { return origCapture.call(this, id); } catch {}
  };

  // 4. CSS + bouton d'accès à l'interface du site.
  const style = document.createElement('style');
  style.textContent = CSS;
  document.documentElement.appendChild(style);
  const addButton = () => {
    if (document.getElementById('lcd-ui-btn') || !document.body) return;
    const b = document.createElement('button');
    b.id = 'lcd-ui-btn';
    b.type = 'button';
    b.textContent = '☰  Menu du site';
    b.onclick = () => document.documentElement.classList.toggle('lcd-ui');
    document.body.appendChild(b);
  };
  document.addEventListener('DOMContentLoaded', addButton);
  // Hauteur figée hors saisie : l'ouverture du clavier (et de la barre système) ne rétrécit pas le jeu.
  const typing = () => /^(INPUT|TEXTAREA)$/.test(document.activeElement?.tagName) || document.activeElement?.isContentEditable;
  const fixHeight = () => { if (!typing()) document.documentElement.style.setProperty('--lcd-vh', innerHeight + 'px'); };
  addEventListener('resize', fixHeight);
  fixHeight();
  // Le clavier virtuel passe par-dessus la page au lieu de la redimensionner (le jeu ne bouge pas).
  document.addEventListener('DOMContentLoaded', () => {
    let meta = document.querySelector('meta[name="viewport"]');
    if (!meta) {
      meta = document.createElement('meta');
      meta.name = 'viewport';
      meta.content = 'width=device-width, initial-scale=1';
      document.head.appendChild(meta);
    }
    if (!/interactive-widget/.test(meta.content)) meta.content += ', interactive-widget=overlays-content';
  });

  // 5. Pont WebSocket avec l'app (frames binaires vers l'app, tactile et commandes en texte vers la page).
  let ws = null;
  let mode = null;
  let last = null;
  const connect = () => {
    const s = new WebSocket(BRIDGE_URL);
    s.binaryType = 'arraybuffer';
    s.onopen = () => { ws = s; mode = null; last = null; dirty = true; };
    s.onmessage = (e) => onNative(e.data);
    s.onclose = () => { if (ws === s) ws = null; setTimeout(connect, 1000); };
  };
  connect();
  const send = (m) => { if (ws && ws.readyState === 1) ws.send(m); };

  function onNative(d) {
    if (typeof d !== 'string') return;
    if (d === 'ui') {
      // Retour ferme d'abord la fenêtre ouverte (réglages, échange…), sinon bascule l'interface du site.
      const dialogs = [...document.querySelectorAll('dialog[open]')];
      const popover = [...document.querySelectorAll(':popover-open')].pop();
      if (popover) { popover.hidePopover(); return; }
      const dialog = dialogs.pop();
      if (dialog) {
        if (dialog.requestClose) dialog.requestClose(); else dialog.close();
        return;
      }
      document.documentElement.classList.toggle('lcd-ui');
      return;
    }
    if (d === 'panel:next' || d === 'panel:prev') { jumpPanel(d === 'panel:next' ? 1 : -1); return; }
    if (d === 'chat') {
      const sec = document.getElementById('chat-section');
      const details = sec?.querySelector('details');
      if (details) details.open = true;
      sec?.scrollIntoView({ block: 'start', behavior: 'smooth' });
      sec?.querySelector('input, textarea')?.focus();
      return;
    }
    if (d.startsWith('scroll:')) {
      const m = document.querySelector('main');
      if (m) m.scrollBy(0, +d.slice(7));
      return;
    }
    if (d.startsWith('t:')) {
      const [type, x, y] = d.slice(2).split(',');
      touch(type, +x, +y);
      return;
    }
    if (d.startsWith('e:')) { // build debug uniquement (filtré côté app)
      Promise.resolve().then(() => (0, eval)(d.slice(2)))
        .then((r) => console.log('lcd eval:', String(r)), (err) => console.log('lcd eval error:', String(err)));
    }
  }

  // Panneaux visibles de la colonne, dans l'ordre d'affichage (CSS order).
  function jumpPanel(dir) {
    const main = document.querySelector('main');
    if (!main) return;
    const top = main.getBoundingClientRect().top + 44; // sous la barre « Menu du site »
    const panels = [...main.querySelectorAll(':scope > aside > section, :scope > aside > a')]
      .filter((e) => e.offsetParent)
      .map((e) => ({ e, y: e.getBoundingClientRect().top - top }))
      .sort((a, b) => a.y - b.y);
    const target = dir > 0 ? panels.find((p) => p.y > 4) : panels.reverse().find((p) => p.y < -4);
    if (target) main.scrollBy({ top: target.y, behavior: 'smooth' });
  }

  // Tactile de l'écran du bas : (x, y) en pixels de l'écran DS du bas (0..255, 0..191).
  function touch(type, x, y) {
    const c = document.getElementById(SITE.screenId);
    if (!c) return;
    const r = c.getBoundingClientRect();
    const clientX = r.left + (x + 0.5) * r.width / c.width;
    const clientY = r.top + (c.height / 2 + y + 0.5) * r.height / c.height;
    c.dispatchEvent(new PointerEvent(type, {
      clientX, clientY, pointerId: 7, pointerType: 'touch', isPrimary: true,
      bubbles: true, cancelable: true, composed: true,
      button: 0, buttons: type === 'pointerup' ? 0 : 1, pressure: type === 'pointerup' ? 0 : 0.5,
    }));
  }

  // 6. Capture de la moitié basse, seulement quand le site a dessiné et que l'image a changé.
  function loop() {
    requestAnimationFrame(loop);
    const c = document.getElementById(SITE.screenId);
    const isDs = !!c && drawn && c.width === SITE.dsWidth && c.height === SITE.dsHeight;
    const isGba = !!c && drawn && c.width === SITE.gbaWidth && c.height === SITE.gbaHeight;
    const m = !c || !drawn ? 'none' : isDs ? 'ds' : isGba ? 'gba' : 'other';
    if (m !== mode && ws) {
      mode = m;
      const cl = document.documentElement.classList;
      cl.toggle('lcd-ds', isDs);
      cl.toggle('lcd-gba', isGba);
      cl.toggle('lcd-game', isDs || isGba);
      if (isDs || isGba) addButton();
      send('mode:' + m);
      last = null;
      dirty = true;
    }
    if (!isDs || !ws || !dirty || ws.bufferedAmount > 1 << 20) return;
    dirty = false;
    const w = c.width, h = c.height >> 1;
    const data = c.getContext('2d').getImageData(0, h, w, h).data;
    const words = new Uint32Array(data.buffer);
    if (last && last.length === words.length) {
      let same = true;
      for (let i = 0; i < words.length; i++) if (words[i] !== last[i]) { same = false; break; }
      if (same) return;
    }
    last = words.slice();
    const buf = new ArrayBuffer(4 + data.length);
    const v = new DataView(buf);
    v.setUint16(0, w, true);
    v.setUint16(2, h, true);
    new Uint8Array(buf, 4).set(data);
    send(buf);
  }
  requestAnimationFrame(loop);
}

const script = document.createElement('script');
script.textContent = `(${page})(${JSON.stringify(CSS)}, "ws://127.0.0.1:47821/");`;
(document.head || document.documentElement).appendChild(script);
script.remove();
