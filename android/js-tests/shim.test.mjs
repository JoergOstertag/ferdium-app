// Tests für die JavaScript-Laufzeit (ferdium-shim.js + ferdium-recipe-wrapper.js).
// Ausführen: node --test js-tests/   (Node 18+; keine npm-Abhängigkeiten)
//
// Die Seite wird mit einem kleinen Fake-DOM in einer vm-Sandbox simuliert.
// Zusätzlich werden echte Rezepte aus ferdium-recipes (fixtures/, MIT-Lizenz)
// geladen, um sicherzustellen, dass sie mit unserem Shim fehlerfrei starten.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import vm from 'node:vm';

const RES = new URL('../core/src/main/resources/', import.meta.url);
const shimTemplate = readFileSync(new URL('ferdium-shim.js', RES), 'utf8');
const wrapper = readFileSync(new URL('ferdium-recipe-wrapper.js', RES), 'utf8');
const downloadTemplate = readFileSync(new URL('ferdium-download.js', RES), 'utf8');

/** Wie Downloads.inPageFetchScript (gleiche Platzhalter, URL zuletzt). */
function buildDownloadScript(url, nonce, max = 25 * 1024 * 1024) {
  return downloadTemplate
    .replace('__BRIDGE__', () => JSON.stringify('FerdiumNative'))
    .replace('__MAX__', () => String(max))
    .replace('__NONCE__', () => JSON.stringify(nonce))
    .replace('__URL__', () => JSON.stringify(url));
}

/** Baut den Shim wie WebviewShim.kt (gleiche Platzhalter). */
// Ersetzungen per Funktion: Ein String als Ersatz würde `$&`, `$'` usw. als
// Muster deuten und Rezeptcode/Namen mit `$` verfälschen. Reihenfolge wie in
// WebviewShim.kt: Settings (Nutzerdaten) zuletzt.
// Der Dark Mode steckt nicht mehr im Skript, sondern kommt über die Brücke
// (isDarkMode) – siehe createPage({ dark }).
function buildShim(settings = { id: 's1', name: 'Test' }) {
  return shimTemplate
    .replace('__BRIDGE__', () => JSON.stringify('FerdiumNative'))
    .replace('__SETTINGS__', () => JSON.stringify(settings));
}

/** Wie WebviewShim.wrapRecipe (wörtliche Ersetzung). */
function wrap(code) {
  return wrapper.replace('/*__RECIPE_CODE__*/', () => code);
}

/** Simulierte Seite mit aufzeichnender nativer Brücke. */
function createPage(recipeFiles = {}, { dark = false } = {}) {
  const calls = { badge: [], title: [], notify: [], css: [], evalFiles: [], external: [], cleared: 0, saved: [], algorithmic: [] };
  const docListeners = {};
  const intervals = [];
  const sheets = [];
  const elementStub = () => ({
    textContent: '', innerText: '', dataset: {}, children: [], style: {},
    appendChild(c) { this.children.push(c); return c; },
    getAttribute() { return null; }, setAttribute() {},
    querySelector() { return null; }, querySelectorAll() { return []; },
    addEventListener() {}, removeEventListener() {},
  });
  const head = elementStub();
  const documentElement = elementStub();
  const document = {
    head, documentElement, body: elementStub(), title: '',
    adoptedStyleSheets: [],
    createElement: () => elementStub(),
    querySelector: () => null,
    querySelectorAll: () => [],
    getElementById: () => null,
    getElementsByClassName: () => [],
    addEventListener(type, fn) { (docListeners[type] = docListeners[type] || []).push(fn); },
  };
  class CSSStyleSheet { replaceSync(css) { this.css = css; sheets.push(css); } }
  const bridge = {
    setBadge: (d, i) => calls.badge.push([d, i]),
    setDialogTitle: t => calls.title.push(t),
    showNotification: (t, b, tag) => calls.notify.push({ t, b, tag }),
    readRecipeFile: rel => { calls.css.push(rel); return recipeFiles[rel] ?? ''; },
    evalRecipeFile: rel => calls.evalFiles.push(rel),
    openExternal: u => calls.external.push(u),
    clearStorage: () => { calls.cleared++; },
    saveDownload: (nonce, data, type, name, err) => calls.saved.push({ nonce, data, type, name, err }),
    isDarkMode: () => dark,
    setAlgorithmicDarkening: on => calls.algorithmic.push(on),
  };
  // Minimaler Link: nur was der Shim braucht (href, download-Attribut, click()).
  class HTMLAnchorElement {
    constructor(href, download) { this.tagName = 'A'; this.href = href; this.attrs = download === undefined ? {} : { download }; this.clicked = 0; }
    hasAttribute(n) { return n in this.attrs; }
    getAttribute(n) { return n in this.attrs ? this.attrs[n] : null; }
    click() { this.clicked++; }
  }
  // fetch/FileReader für das Download-Skript: Blobs aus einer Tabelle.
  const blobs = {};
  const fetch = url => (url in blobs ? Promise.resolve({ blob: () => Promise.resolve(blobs[url]) }) : Promise.reject(new Error('404')));
  class FileReader {
    readAsDataURL(b) {
      Promise.resolve().then(() => {
        if (b.fail) { this.onerror(); return; }
        this.result = `data:${b.type};base64,` + Buffer.from(b.content).toString('base64');
        this.onload();
      });
    }
  }
  class ServiceWorkerRegistration {}
  const window = {
    FerdiumNative: bridge, document, CSSStyleSheet, ServiceWorkerRegistration, HTMLAnchorElement, fetch, FileReader,
    navigator: { serviceWorker: { getRegistrations: () => Promise.resolve([]) } },
    location: { href: 'https://example.org/', hostname: 'example.org' },
    console, Promise, setTimeout: () => 0, clearTimeout() {},
    setInterval: fn => { intervals.push(fn); return intervals.length; }, clearInterval() {},
    indexedDB: { databases: () => Promise.resolve([]), open: () => ({}) },
    MutationObserver: class { observe() {} disconnect() {} },
    localStorage: { getItem: () => null, setItem() {} },
    addEventListener() {},
  };
  window.window = window;
  window.top = window;
  window.self = window;
  const ctx = vm.createContext(window);
  return {
    ctx, calls, sheets, blobs, HTMLAnchorElement,
    clickDocument: target => (docListeners.click || []).forEach(fn => fn({ target })),
    run: code => vm.runInContext(code, ctx),
    tick: () => intervals.forEach(fn => fn()),
  };
}

test('Shim stellt Ferdium-API bereit und meldet Badges nur bei Änderung', () => {
  const p = createPage();
  p.run(buildShim());
  p.run(wrap(`
    module.exports = Ferdium => { let n = 0; Ferdium.loop(() => { Ferdium.setBadge('3', n++ > 0 ? 1 : 0); }); };
  `));
  p.tick(); p.tick(); p.tick();
  assert.deepEqual(p.calls.badge, [['3', '0'], ['3', '1']]);
});

test('safeParseInt verhält sich wie Ferdium', () => {
  const p = createPage();
  p.run(buildShim());
  const f = p.run('Ferdium.safeParseInt');
  assert.equal(f(undefined), 0);
  assert.equal(f('12 neue'), 12);
  assert.equal(f('abc'), 0);
  assert.equal(f(-4), 0);
  // Wie Number.parseInt in ferdium-app: führende Zahl, Rest ignoriert.
  assert.equal(f('2 von 10'), 2); // vorher 210
  assert.equal(f('1.5'), 1); // vorher 15
  assert.equal(f('(3)'), 0); // Desktop liefert hier ebenfalls 0
  assert.equal(f(7), 7);
});

test('Rezeptcode mit $-Mustern bleibt unverändert', () => {
  const p = createPage();
  p.run(buildShim({ id: 's', name: "$& $' $`" }));
  p.run(wrap("module.exports = Ferdium => { window.__x = '$&' + \"$'\"; };"));
  assert.equal(p.run('window.__x'), "$&$'");
  assert.equal(p.run('window.__ferdiumSettings.name'), "$& $' $`");
});

test('Notification und ServiceWorker-Benachrichtigungen gehen an die Brücke, onNotify transformiert', async () => {
  const p = createPage();
  p.run(buildShim());
  p.run(`Ferdium.onNotify(n => { n.title = '[X] ' + n.title; return n; });`);
  p.run(`new Notification('Hallo', { body: 'Welt', tag: 't1' });`);
  await p.run(`ServiceWorkerRegistration.prototype.showNotification('SW', { body: 'b' })`);
  assert.deepEqual(p.calls.notify, [{ t: '[X] Hallo', b: 'Welt', tag: 't1' }, { t: '[X] SW', b: 'b', tag: '' }]);
  assert.equal(p.run('Notification.permission'), 'granted');
});

test('injectCSS löst __dirname-Pfade auf und nutzt adoptedStyleSheets', () => {
  const p = createPage({ 'service.css': 'body{color:red}' });
  p.run(buildShim());
  p.run(wrap(`
    const _path = require('path');
    module.exports = Ferdium => { Ferdium.injectCSS(_path.join(__dirname, 'service.css')); Ferdium.injectJSUnsafe(_path.join(__dirname, 'x.js')); };
  `));
  assert.deepEqual(p.calls.css, ['service.css']);
  assert.deepEqual(p.sheets, ['body{color:red}']);
  assert.deepEqual(p.calls.evalFiles, ['x.js']);
});

test('Wrapper läuft nur einmal und fängt Rezeptfehler ab', () => {
  const p = createPage();
  p.run(buildShim());
  const bad = wrap(`throw new Error('kaputt');`);
  const origError = console.error; console.error = () => {};
  try { p.run(bad); p.run(bad); } finally { console.error = origError; }
  assert.equal(p.run('window.__ferdiumRecipeLoaded'), true);
});

test('Shim läuft nicht in iframes', () => {
  const p = createPage();
  p.run('window.top = {};');
  p.run(buildShim());
  assert.equal(p.run('typeof window.Ferdium'), 'undefined');
});

test('Settings werden sicher eingebettet (kein Ausbruch aus dem String)', () => {
  const p = createPage();
  p.run(buildShim({ id: 'x', name: '"; window.pwned = 1; "' }));
  assert.equal(p.run('typeof window.pwned'), 'undefined');
  assert.equal(p.run('window.__ferdiumSettings.name'), '"; window.pwned = 1; "');
});

test('Shim merkt Dateinamen aus <a download> – Klick und a.click() ohne DOM', () => {
  const p = createPage();
  p.run(buildShim());
  // 1. echter Klick auf ein Kind-Element eines Download-Links
  const link = new p.HTMLAnchorElement('blob:https://web.whatsapp.com/1', 'Foto.jpg');
  p.clickDocument({ tagName: 'SPAN', parentElement: link });
  // 2. per Skript erzeugter Link, der nie ins DOM kommt (WhatsApp)
  const a = p.run(`(function(){ var a = new HTMLAnchorElement('blob:https://web.whatsapp.com/2', 'Doku.pdf'); a.click(); return a; })()`);
  assert.equal(a.clicked, 1, 'Original-click() muss weiterhin laufen');
  // 3. Link ohne download-Attribut wird ignoriert
  p.run(`new HTMLAnchorElement('https://x.de/seite').click()`);
  assert.deepEqual(JSON.parse(p.run('JSON.stringify(window.__ferdiumDownloadNames)')), {
    'blob:https://web.whatsapp.com/1': 'Foto.jpg',
    'blob:https://web.whatsapp.com/2': 'Doku.pdf',
  });
});

test('Download-Skript liest blob aus und meldet Base64, Typ und gemerkten Namen', async () => {
  const p = createPage();
  p.run(buildShim());
  p.blobs['blob:x/1'] = { size: 5, type: 'text/plain', content: 'hallo' };
  p.run(`new HTMLAnchorElement('blob:x/1', 'gruss.txt').click()`);
  p.run(buildDownloadScript('blob:x/1', 'n1'));
  await new Promise(r => setImmediate(r));
  assert.deepEqual(p.calls.saved, [{ nonce: 'n1', data: Buffer.from('hallo').toString('base64'), type: 'text/plain', name: 'gruss.txt', err: '' }]);
});

test('Download-Skript meldet Fehler: zu groß, nicht lesbar, nicht abrufbar', async () => {
  const p = createPage();
  p.run(buildShim());
  p.blobs['blob:gross'] = { size: 100, type: 'video/mp4', content: 'x' };
  p.blobs['blob:kaputt'] = { size: 1, type: 'image/png', content: 'x', fail: true };
  p.run(buildDownloadScript('blob:gross', 'a', 10));
  p.run(buildDownloadScript('blob:kaputt', 'b'));
  p.run(buildDownloadScript('blob:weg', 'c'));
  await new Promise(r => setImmediate(r));
  const errs = Object.fromEntries(p.calls.saved.map(s => [s.nonce, s.err]));
  assert.deepEqual(errs, { a: 'too_large', b: 'read_error', c: 'fetch_error' });
});

test('Dark Mode: darkmode.css ohne Handler, live umschaltbar', () => {
  const p = createPage({ 'darkmode.css': 'body{background:#000}' }, { dark: true });
  p.run(buildShim());
  p.run(wrap('module.exports = Ferdium => {};'));
  assert.deepEqual(p.run('document.adoptedStyleSheets.map(s => s.css)'), ['body{background:#000}']);
  p.run('window.__ferdiumSetDark(false)');
  assert.deepEqual(p.run('document.adoptedStyleSheets.length'), 0, 'darkmode.css muss wieder entfernt werden');
  p.run('window.__ferdiumSetDark(true)');
  assert.equal(p.run('document.adoptedStyleSheets.length'), 1);
});

test('Dark Mode hell: keine darkmode.css', () => {
  const p = createPage({ 'darkmode.css': 'body{background:#000}' }, { dark: false });
  p.run(buildShim());
  p.run(wrap('module.exports = Ferdium => {};'));
  assert.equal(p.run('document.adoptedStyleSheets.length'), 0);
  assert.deepEqual(p.calls.css, []);
});

test('Dark Mode: Rezept-Handler bekommt das volle Config-Objekt wie am Desktop', () => {
  // Vorher: handler(true, {}) → config.injectDarkModeStyle war undefined (TypeError).
  const p = createPage({ 'darkmode.css': 'x{}' }, { dark: true });
  p.run(buildShim());
  const origError = console.error; const errors = []; console.error = (...a) => errors.push(a);
  try {
    p.run(wrap(`module.exports = Ferdium => {
      Ferdium.handleDarkMode((on, config) => {
        window.__calls = (window.__calls || []).concat([on]);
        if (on) { config.injectDarkModeStyle(); config.enableDarkMode(); }
        else { config.removeDarkModeStyle(); config.disableDarkMode(); }
        window.__injected = config.isDarkModeStyleInjected();
      });
    };`));
    p.run('window.__ferdiumSetDark(false)');
  } finally { console.error = origError; }
  assert.deepEqual(errors, []);
  assert.deepEqual(JSON.parse(p.run('JSON.stringify(window.__calls)')), [true, false]);
  assert.equal(p.run('window.__injected'), false);
  assert.deepEqual(p.calls.algorithmic, [true, false]);
});

// Echte Rezepte: müssen ohne Exception initialisieren und einen Loop registrieren.
const fixturesDir = new URL('./fixtures/', import.meta.url);
for (const file of readdirSync(fixturesDir).filter(f => f.endsWith('.webview.js'))) {
  test(`echtes Rezept startet: ${file}`, () => {
    const p = createPage();
    p.run(buildShim({ id: 'r', name: file }));
    const errors = [];
    const origError = console.error; console.error = (...a) => errors.push(a);
    try {
      p.run(wrap(readFileSync(new URL(file, fixturesDir), 'utf8')));
      p.tick(); // ein Poll-Durchlauf mit leerem DOM darf nicht eskalieren
    } finally { console.error = origError; }
    assert.deepEqual(errors.filter(e => String(e[0]).includes('Rezeptfehler')), []);
  });
}
