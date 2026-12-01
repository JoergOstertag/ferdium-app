/*
 * Ferdium-Rezept-Laufzeit für Android-WebView.
 *
 * Ferdium-Rezepte (webview.js) erwarten eine Electron-Umgebung:
 *   module.exports = (Ferdium, settings) => { Ferdium.loop(...); Ferdium.setBadge(...) }
 * plus require('path') / require('electron') und __dirname.
 * Dieses Skript stellt genau diese Schnittstelle nach und leitet alles an die
 * native Brücke `FerdiumNative` (@JavascriptInterface) weiter.
 *
 * Die doppelt unterstrichenen Platzhalter weiter unten ersetzt WebviewShim.kt
 * (Namen bewusst nicht hier im Kommentar, sonst würden sie mitersetzt).
 * Läuft so früh wie möglich (document-start), nur im Hauptframe, nur einmal.
 */
(function () {
  'use strict';
  if (window.top !== window) return;
  if (window.__ferdiumShimLoaded) return;
  window.__ferdiumShimLoaded = true;

  var B = window[__BRIDGE__];
  if (!B) { console.warn('[Ferdium] native Brücke fehlt'); return; }

  var SETTINGS = __SETTINGS__;
  var DIRNAME = 'recipe:';

  /* ---------- Hilfen ---------- */

  // Exakt wie ferdium-app src/jsUtils.ts safeParseInt: Number.parseInt(text, 10),
  // NaN → 0, negativ → 0. Bewusst KEIN Entfernen von Nicht-Ziffern vorher:
  // aus „2 von 10“ würde sonst 210 und aus „1.5“ 15 – die Rezepte sind auf das
  // Desktop-Verhalten (führende Zahl, Rest ignoriert) geschrieben.
  function safeParseInt(text) {
    if (text === undefined || text === null) return 0;
    var n = parseInt(String(text), 10);
    return isNaN(n) || n < 0 ? 0 : n;
  }

  // 'recipe:/service.css' bzw. 'recipe:service.css' → 'service.css'
  function toRelative(file) {
    var f = String(file || '');
    if (f.indexOf(DIRNAME) === 0) f = f.substring(DIRNAME.length);
    return f.replace(/^\/+/, '');
  }

  // Minimales Node-'path'-Modul – Rezepte nutzen praktisch nur join().
  var pathModule = {
    sep: '/',
    join: function () {
      var parts = Array.prototype.slice.call(arguments).map(String);
      return parts.join('/').replace(/\/{2,}/g, '/');
    },
    resolve: function () { return pathModule.join.apply(null, arguments); },
    basename: function (p) { return String(p).split('/').pop(); },
    dirname: function (p) { var a = String(p).split('/'); a.pop(); return a.join('/'); },
    extname: function (p) { var m = /\.[^./]*$/.exec(String(p)); return m ? m[0] : ''; },
  };

  var noop = function () {};
  var ipcStub = {
    on: noop, once: noop, send: noop, sendToHost: noop, removeListener: noop,
    invoke: function () { return Promise.resolve(); },
  };

  function ferdiumRequire(name) {
    if (name === 'path' || name === 'node:path') return pathModule;
    if (name === 'electron') return { ipcRenderer: ipcStub, shell: { openExternal: function (u) { B.openExternal(String(u)); } } };
    return {};
  }

  /* ---------- CSS-Injektion ---------- */

  // Gibt ein Handle zurück, mit dem removeCss() das Stylesheet wieder entfernt
  // (gebraucht für darkmode.css beim Umschalten).
  function addCss(css) {
    if (!css) return null;
    // Bevorzugt konstruierbare Stylesheets: funktionieren auch bei strenger CSP.
    try {
      if (window.CSSStyleSheet && document.adoptedStyleSheets !== undefined) {
        var sheet = new CSSStyleSheet();
        sheet.replaceSync(css);
        document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sheet]);
        return { sheet: sheet };
      }
    } catch (e) { /* Fallback unten */ }
    var style = document.createElement('style');
    style.textContent = css;
    (document.head || document.documentElement).appendChild(style);
    return { style: style };
  }

  function removeCss(handle) {
    if (!handle) return;
    if (handle.sheet) {
      document.adoptedStyleSheets = document.adoptedStyleSheets.filter(function (s) { return s !== handle.sheet; });
    } else if (handle.style && handle.style.parentNode) {
      handle.style.parentNode.removeChild(handle.style);
    }
  }

  function whenDom(fn) {
    if (document.documentElement) fn();
    else document.addEventListener('DOMContentLoaded', fn, { once: true });
  }

  /* ---------- Benachrichtigungen ---------- */

  var notifyTransform = null;

  function nativeNotify(title, options) {
    var data = { title: title, options: options || {} };
    if (typeof notifyTransform === 'function') {
      try { var r = notifyTransform(data); if (r) data = r; } catch (e) { console.error('[Ferdium] onNotify', e); }
    }
    var o = data.options || {};
    B.showNotification(String(data.title || ''), String(o.body || ''), String(o.tag || ''));
  }

  function FerdiumNotification(title, options) {
    nativeNotify(title, options);
    this.title = title;
    this.body = (options || {}).body;
    this.tag = (options || {}).tag;
    this.onclick = null; this.onclose = null; this.onerror = null; this.onshow = null;
  }
  FerdiumNotification.prototype.close = noop;
  FerdiumNotification.prototype.addEventListener = noop;
  FerdiumNotification.prototype.removeEventListener = noop;
  FerdiumNotification.permission = 'granted';
  FerdiumNotification.requestPermission = function (cb) {
    if (typeof cb === 'function') cb('granted');
    return Promise.resolve('granted');
  };
  try {
    Object.defineProperty(window, 'Notification', { value: FerdiumNotification, writable: true, configurable: true });
  } catch (e) { window.Notification = FerdiumNotification; }

  // Service-Worker-Benachrichtigungen (z. B. WhatsApp) ebenfalls abfangen.
  if (window.ServiceWorkerRegistration && ServiceWorkerRegistration.prototype) {
    ServiceWorkerRegistration.prototype.showNotification = function (t, o) {
      nativeNotify(t, o);
      return Promise.resolve();
    };
  }

  /* ---------- Dateinamen für blob:/data:-Downloads ---------- */

  // Die Android-WebView meldet bei blob:-Downloads keinen Dateinamen. Den
  // liefert das download-Attribut des Links; wir merken ihn je URL, die native
  // Seite liest ihn beim Speichern aus (Downloads.inPageFetchScript).
  var downloadNames = {};
  var downloadNameCount = 0;
  function rememberDownload(a) {
    try {
      if (!a || !a.hasAttribute || !a.hasAttribute('download')) return;
      var href = a.href;
      if (!href) return;
      if (++downloadNameCount > 50) { downloadNames = {}; downloadNameCount = 1; } // begrenzen
      downloadNames[href] = String(a.getAttribute('download') || '');
      window.__ferdiumDownloadNames = downloadNames;
    } catch (e) { /* nie die Seite stören */ }
  }
  window.__ferdiumDownloadNames = downloadNames;
  // Echte Klicks (bubbeln zum Dokument) …
  document.addEventListener('click', function (e) {
    var t = e.target;
    while (t && t.tagName !== 'A') t = t.parentElement;
    rememberDownload(t);
  }, true);
  // … und per Skript ausgelöste a.click() auf Links, die nie ins DOM kommen (z. B. WhatsApp).
  if (window.HTMLAnchorElement && HTMLAnchorElement.prototype) {
    var origClick = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function () {
      rememberDownload(this);
      return origClick.apply(this, arguments);
    };
  }

  /* ---------- Ferdium-API (RecipeWebview) ---------- */

  /* ---------- Dark Mode (wie ferdium-app src/webview/recipe.ts) ---------- */

  // Reihenfolge am Desktop: eigener Handler des Rezepts → darkmode.css des
  // Rezepts → universeller Dark Mode. Den „universellen“ übernimmt hier das
  // algorithmische Abdunkeln der WebView (native Seite, B.setAlgorithmicDarkening).
  var darkHandler = null;
  var darkCssHandle = null;
  var darkActive = false;
  try { darkActive = B.isDarkMode() === true; } catch (e) { /* ältere Brücke */ }

  function injectDarkModeStyle() {
    if (darkCssHandle) return;
    whenDom(function () {
      if (darkCssHandle) return;
      darkCssHandle = addCss(B.readRecipeFile('darkmode.css'));
    });
  }
  function removeDarkModeStyle() { removeCss(darkCssHandle); darkCssHandle = null; }

  // Gleiche Form wie handlerConfig am Desktop. enable/disableDarkMode steuern
  // dort Dark Reader; hier das algorithmische Abdunkeln.
  var darkConfig = {
    injectDarkModeStyle: injectDarkModeStyle,
    removeDarkModeStyle: removeDarkModeStyle,
    isDarkModeStyleInjected: function () { return !!darkCssHandle; },
    enableDarkMode: function () { B.setAlgorithmicDarkening(true); },
    disableDarkMode: function () { B.setAlgorithmicDarkening(false); },
  };

  function applyDarkMode(on) {
    darkActive = !!on;
    if (typeof darkHandler === 'function') {
      try { darkHandler(darkActive, darkConfig); } catch (e) { console.error('[Ferdium] darkMode', e); }
    } else if (darkActive) {
      injectDarkModeStyle(); // leer, wenn das Rezept keine darkmode.css hat
    } else {
      removeDarkModeStyle();
    }
  }

  // Vom Wrapper nach dem Start des Rezepts (Handler ist dann registriert) …
  window.__ferdiumApplyDarkMode = function () { applyDarkMode(darkActive); };
  // … und von der nativen Seite beim Umschalten des System-Nachtmodus.
  window.__ferdiumSetDark = function (on) { applyDarkMode(on); };

  var loopFn = null;
  var lastBadge = '';
  var lastTitle = null;

  var Ferdium = {
    loop: function (fn) { loopFn = fn; },
    setBadge: function (direct, indirect) {
      var d = safeParseInt(direct), i = safeParseInt(indirect);
      var key = d + '/' + i;
      if (key === lastBadge) return; // Brücke nur bei Änderung bemühen
      lastBadge = key;
      B.setBadge(String(d), String(i));
    },
    setDialogTitle: function (title) {
      var t = title == null ? '' : String(title);
      if (t === lastTitle) return;
      lastTitle = t;
      B.setDialogTitle(t);
    },
    safeParseInt: safeParseInt,
    isImage: function (link) {
      if (!link) return false;
      if (link.dataset && link.dataset.role !== undefined) return link.dataset.role === 'img';
      var url = (link.getAttribute && link.getAttribute('href')) || '';
      return /\.(jpg|jpeg|png|webp|avif|gif|svg)($|\?|:)/.test(url.split(/[#?]/)[0]);
    },
    injectCSS: function () {
      var files = Array.prototype.slice.call(arguments);
      whenDom(function () {
        files.forEach(function (f) { addCss(B.readRecipeFile(toRelative(f))); });
      });
    },
    // Native Seite führt den Code per evaluateJavascript aus (umgeht Inline-Script-CSP).
    injectJSUnsafe: function () {
      Array.prototype.slice.call(arguments).forEach(function (f) { B.evalRecipeFile(toRelative(f)); });
    },
    // Nur merken; aufgerufen wird der Handler nach dem Rezeptstart bzw. beim
    // Umschalten (applyDarkMode) – wie am Desktop, dort mit dem vollen Config-Objekt.
    handleDarkMode: function (handler) {
      if (typeof handler === 'function') darkHandler = handler;
    },
    onNotify: function (fn) { if (typeof fn === 'function') notifyTransform = fn; },
    initialize: function (fn) { if (typeof fn === 'function') fn(); },
    clearStorageData: function () { B.clearStorage(); },
    releaseServiceWorkers: function () {
      if (navigator.serviceWorker && navigator.serviceWorker.getRegistrations) {
        navigator.serviceWorker.getRegistrations().then(function (regs) { regs.forEach(function (r) { r.unregister(); }); });
      }
    },
    setAvatarImage: noop,
    openNewWindow: function (url) { B.openExternal(String(url)); },
    toggleToTalk: noop,
    get ipcRenderer() { return ipcStub; },
  };

  // Einige Rezepte (z. B. Telegram) rufen window.onload(...) direkt auf und
  // würden im normalen Browser mit TypeError abbrechen, bevor ihre Klick-Handler
  // registriert sind. Ein No-op-Handler macht den Aufruf harmlos.
  if (typeof window.onload !== 'function') window.onload = noop;

  window.Ferdium = Ferdium;
  window.__ferdiumRequire = ferdiumRequire;
  window.__ferdiumDirname = DIRNAME;
  window.__ferdiumSettings = SETTINGS;
  window.__ferdiumSafeParseInt = safeParseInt;

  // Ferdium pollt die Rezepte etwa sekündlich; wir tun dasselbe.
  setInterval(function () {
    if (typeof loopFn === 'function') {
      try { loopFn(); } catch (e) { /* Fehler einzelner Durchläufe nicht eskalieren */ }
    }
  }, 1000);
})();
