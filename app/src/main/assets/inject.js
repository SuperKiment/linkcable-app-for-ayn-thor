// Injecté au document-start sur https://linkcable.app (voir MainActivity).
// window.__LCD_CSS est défini juste avant ce script par le code natif.
(() => {
  if (window.__lcd) return;
  window.__lcd = true;

  // Sélecteurs et constantes du site, centralisés ici (le site peut changer).
  const SITE = {
    screenId: 'screen',
    dsWidth: 256,
    dsHeight: 384, // deux écrans de 256×192 empilés (screen-split=50, screen-arrange=stacked)
    storage: { 'screen-split': '50', 'screen-arrange': 'stacked', controlsSource: 'keyboard' },
  };

  // 1. Option de découpe : écrite avant le chargement des scripts du site.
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

  // 3b. Polyfill minimal de l'API popover (WebView système du Thor = Chromium 109, popover arrive en 114).
  const popoverPolyfill = !('showPopover' in HTMLElement.prototype);
  if (popoverPolyfill) {
    const OPEN = 'lcd-pop-open';
    const P = HTMLElement.prototype;
    const opened = new Set();
    const fire = (el, type, newState, oldState) => {
      const ev = new Event(type, { cancelable: type === 'beforetoggle' });
      ev.newState = newState;
      ev.oldState = oldState;
      return el.dispatchEvent(ev);
    };
    const isAuto = (el) => el.getAttribute('popover') !== 'manual';
    P.showPopover = function () {
      if (this.classList.contains(OPEN)) return;
      if (!fire(this, 'beforetoggle', 'open', 'closed')) return;
      if (isAuto(this)) for (const o of [...opened]) if (isAuto(o) && !o.contains(this)) o.hidePopover();
      this.classList.add(OPEN);
      opened.add(this);
      fire(this, 'toggle', 'open', 'closed');
    };
    P.hidePopover = function () {
      if (!this.classList.contains(OPEN)) return;
      fire(this, 'beforetoggle', 'closed', 'open');
      this.classList.remove(OPEN);
      opened.delete(this);
      fire(this, 'toggle', 'closed', 'open');
    };
    P.togglePopover = function (force) {
      const want = force === undefined ? !this.classList.contains(OPEN) : !!force;
      want ? this.showPopover() : this.hidePopover();
      return want;
    };
    Object.defineProperty(P, 'popover', {
      configurable: true,
      get() { return this.getAttribute('popover'); },
      set(v) { v == null ? this.removeAttribute('popover') : this.setAttribute('popover', v); },
    });
    const fixSel = (s) => typeof s === 'string' ? s.replaceAll(':popover-open', '.' + OPEN) : s;
    for (const [proto, names] of [[Element.prototype, ['matches', 'closest', 'querySelector', 'querySelectorAll']],
                                  [Document.prototype, ['querySelector', 'querySelectorAll']],
                                  [DocumentFragment.prototype, ['querySelector', 'querySelectorAll']]]) {
      for (const n of names) {
        const orig = proto[n];
        proto[n] = function (s) { return orig.call(this, fixSel(s)); };
      }
    }
    // Fermeture au clic extérieur et sur Échap, comme les popovers "auto".
    document.addEventListener('pointerdown', (e) => {
      for (const o of [...opened]) if (isAuto(o) && !o.contains(e.target)) o.hidePopover();
    }, true);
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') for (const o of [...opened]) if (isAuto(o)) o.hidePopover();
    }, true);
  }
  const POPOVER_CSS = `
    [popover]:not(.lcd-pop-open) { display: none !important; }
    [popover].lcd-pop-open { position: fixed; inset: 0; margin: auto; width: fit-content; height: fit-content;
      max-width: 100vw; max-height: 100vh; overflow: auto; z-index: 2147483600; }`;

  // 4. CSS + bouton d'accès à l'interface du site.
  const whenDom = (fn) => document.documentElement ? fn() : document.addEventListener('readystatechange', fn, { once: true });
  whenDom(() => {
    const style = document.createElement('style');
    style.textContent = (window.__LCD_CSS || '') + (popoverPolyfill ? POPOVER_CSS : '');
    document.documentElement.appendChild(style);
  });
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

  // 5. Canal avec le code natif.
  let port = null;
  let arrayBuffers = false;
  let mode = null;
  let last = null;

  const send = (m) => { try { port && port.postMessage(m); } catch { port = null; } };

  window.addEventListener('message', (e) => {
    if (typeof e.data !== 'string' || !e.data.startsWith('lcd-init:') || !e.ports || !e.ports[0]) return;
    e.stopImmediatePropagation();
    port = e.ports[0];
    arrayBuffers = e.data === 'lcd-init:ab';
    port.onmessage = onNative;
    mode = null;
    last = null;
    dirty = true;
  }, true);

  function onNative(e) {
    const d = e.data;
    if (typeof d !== 'string') return;
    if (d === 'ui') { document.documentElement.classList.toggle('lcd-ui'); return; }
    if (d.startsWith('t:')) {
      const [type, x, y] = d.slice(2).split(',');
      touch(type, +x, +y);
    }
  }

  // Tactile de l'écran du bas : (x, y) en pixels de l'écran DS du bas (0..255, 0..191).
  function touch(type, x, y) {
    const c = document.getElementById(SITE.screenId);
    if (!c) return;
    const r = c.getBoundingClientRect();
    const half = c.height / 2;
    const clientX = r.left + (x + 0.5) * r.width / c.width;
    const clientY = r.top + (half + y + 0.5) * r.height / c.height;
    c.dispatchEvent(new PointerEvent(type, {
      clientX, clientY, pointerId: 7, pointerType: 'touch', isPrimary: true,
      bubbles: true, cancelable: true, composed: true,
      button: 0, buttons: type === 'pointerup' ? 0 : 1,
      pressure: type === 'pointerup' ? 0 : 0.5,
    }));
  }

  // 6. Capture de la moitié basse, seulement quand le site a dessiné et que l'image a changé.
  let lastSlowSend = 0;
  function loop(now) {
    requestAnimationFrame(loop);
    const c = document.getElementById(SITE.screenId);
    const isDs = !!c && drawn && c.width === SITE.dsWidth && c.height === SITE.dsHeight;
    const m = !c || !drawn ? 'none' : isDs ? 'ds' : 'other';
    if (m !== mode) {
      mode = m;
      document.documentElement.classList.toggle('lcd-ds', isDs);
      if (isDs) addButton();
      send('mode:' + m);
      last = null;
      dirty = true;
    }
    if (!isDs || !port || !dirty) return;
    // Repli chaîne (base64) : limité à 30 fps.
    if (!arrayBuffers && now - lastSlowSend < 33) return;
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
    if (arrayBuffers) {
      const buf = new ArrayBuffer(4 + data.length);
      const v = new DataView(buf);
      v.setUint16(0, w, true);
      v.setUint16(2, h, true);
      new Uint8Array(buf, 4).set(data);
      send(buf);
    } else {
      lastSlowSend = now;
      let s = '';
      for (let i = 0; i < data.length; i += 0x8000) s += String.fromCharCode.apply(null, data.subarray(i, i + 0x8000));
      send('f:' + w + ',' + h + ',' + btoa(s));
    }
  }
  requestAnimationFrame(loop);
})();
