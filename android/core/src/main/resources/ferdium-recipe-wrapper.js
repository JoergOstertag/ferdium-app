(function () {
  // Führt ein Ferdium-Rezept (webview.js) wie ein Node-Modul aus.
  // Mehrfachausführung (z. B. erneutes onPageFinished) wird verhindert.
  if (window.top !== window || window.__ferdiumRecipeLoaded || !window.Ferdium) return;
  window.__ferdiumRecipeLoaded = true;
  var module = { exports: {} };
  var exports = module.exports;
  var require = window.__ferdiumRequire;
  var __dirname = window.__ferdiumDirname;
  try {
/*__RECIPE_CODE__*/
    ;
    var __fn = module.exports && (typeof module.exports === 'function' ? module.exports : module.exports.default);
    if (typeof __fn === 'function') __fn(window.Ferdium, window.__ferdiumSettings);
    // Erst jetzt ist ein handleDarkMode-Handler registriert → Dark Mode anwenden.
    if (typeof window.__ferdiumApplyDarkMode === 'function') window.__ferdiumApplyDarkMode();
  } catch (e) {
    console.error('[Ferdium] Rezeptfehler', e);
  }
})();
