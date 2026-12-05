// Content script (monde isolé) : injecte page() dans le monde de la page au document-start,
// avant les scripts du site. Le site n'a pas de CSP, un <script> inline suffit.

// Partie DS : l'écran du haut ne montre que la moitié haute de #screen (256×384), en 4:3 centré.
// html.lcd-ds est posé par page() ; html.lcd-ui (bouton ☰ ou touche Retour) rend l'interface du site.
const CSS = `
html.lcd-ds:not(.lcd-ui), html.lcd-ds:not(.lcd-ui) body { background: #000 !important; overflow: hidden !important; }
/* Un ancêtre avec container-type/contain/transform deviendrait le bloc conteneur du position: fixed. */
html.lcd-ds:not(.lcd-ui) :has(#screen-wrap) {
  container-type: normal !important; contain: none !important; transform: none !important; filter: none !important;
}
html.lcd-ds:not(.lcd-ui) #screen-wrap {
  position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important;
  max-width: none !important; max-height: none !important; margin: 0 !important; padding: 0 !important;
  transform: none !important; z-index: 2147483000 !important; background: #000 !important; overflow: hidden !important;
}
html.lcd-ds:not(.lcd-ui) #screen {
  position: absolute !important; top: 0 !important; left: 50% !important;
  height: 200vh !important; width: calc(200vh * 256 / 384) !important;
  max-width: none !important; max-height: none !important; margin: 0 !important; aspect-ratio: auto !important;
  transform: translateX(-50%) !important; image-rendering: pixelated !important;
}
html.lcd-ds:not(.lcd-ui) #pad { display: none !important; }
#lcd-ui-btn { display: none; }
html.lcd-ds #lcd-ui-btn {
  display: block; position: fixed; top: 12px; left: 12px; z-index: 2147483647;
  width: 56px; height: 56px; border: 0; border-radius: 12px; padding: 0;
  background: rgba(255, 255, 255, 0.12); color: #fff; font-size: 28px; line-height: 56px;
}`;

function page(CSS, BRIDGE_URL) {
  if (window.__lcd) return;
  window.__lcd = true;

  // Sélecteurs et constantes du site, centralisés ici (le site peut changer).
  const SITE = {
    screenId: 'screen',
    dsWidth: 256,
    dsHeight: 384, // deux écrans 256×192 empilés (screen-split=50, screen-arrange=stacked)
    storage: { 'screen-split': '50', 'screen-arrange': 'stacked', controlsSource: 'keyboard' },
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
    const mine = type === '2d' && this.id === SITE.screenId;
    if (mine) opts = Object.assign({}, opts, { willReadFrequently: true });
    const ctx = origGetContext.call(this, type, opts);
    if (mine && ctx && !ctx.__lcd) {
      ctx.__lcd = true;
      for (const n of ['drawImage', 'putImageData']) {
        const orig = ctx[n];
        ctx[n] = function (...a) { dirty = drawn = true; return orig.apply(this, a); };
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
    b.textContent = '☰';
    b.onclick = () => document.documentElement.classList.toggle('lcd-ui');
    document.body.appendChild(b);
  };
  document.addEventListener('DOMContentLoaded', addButton);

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
    if (d === 'ui') { document.documentElement.classList.toggle('lcd-ui'); return; }
    if (d.startsWith('t:')) {
      const [type, x, y] = d.slice(2).split(',');
      touch(type, +x, +y);
      return;
    }
    if (d.startsWith('e:')) { // build debug uniquement (filtré côté app)
      try { console.log('lcd eval:', String((0, eval)(d.slice(2)))); } catch (err) { console.log('lcd eval error:', String(err)); }
    }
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
    const m = !c || !drawn ? 'none' : isDs ? 'ds' : 'other';
    if (m !== mode && ws) {
      mode = m;
      document.documentElement.classList.toggle('lcd-ds', isDs);
      if (isDs) addButton();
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
