/*
 * Liest einen blob:/data:-Download in der Seite aus und gibt ihn Base64-kodiert
 * an die native Brücke (saveDownload). Die doppelt unterstrichenen Platzhalter
 * setzt Downloads.kt JSON-kodiert ein (URL zuletzt, da Seitendaten).
 */
(function (u, n, B, max) {
  var bridge = window[B];
  if (!bridge) return;
  var names = window.__ferdiumDownloadNames || {};
  var name = names[u] || '';
  function done(data, type, err) { bridge.saveDownload(n, data, type || '', name, err); }
  fetch(u).then(function (r) { return r.blob(); }).then(function (blob) {
    if (blob.size > max) { done('', blob.type, 'too_large'); return; }
    var fr = new FileReader();
    fr.onload = function () {
      var s = String(fr.result || '');
      done(s.substring(s.indexOf(',') + 1), blob.type, '');
    };
    fr.onerror = function () { done('', blob.type, 'read_error'); };
    fr.readAsDataURL(blob);
  }).catch(function () { done('', '', 'fetch_error'); });
})(__URL__, __NONCE__, __BRIDGE__, __MAX__);
