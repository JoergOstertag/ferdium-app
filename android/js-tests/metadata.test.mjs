// Prüft die F-Droid-/fastlane-Metadaten (TODO 13) auf die Grenzen, die
// F-Droid beim Einlesen erzwingt – sonst fällt das erst beim Einreichen auf.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', 'fastlane', 'metadata', 'android');
const read = (...p) => readFileSync(join(root, ...p), 'utf8').trim();

test('jede Sprache hat alle Pflichtdateien in den erlaubten Längen', () => {
  const langs = readdirSync(root);
  assert.ok(langs.includes('de-DE') && langs.includes('en-US'));
  for (const l of langs) {
    const title = read(l, 'title.txt');
    const short = read(l, 'short_description.txt');
    const full = read(l, 'full_description.txt');
    assert.ok(title.length > 0 && title.length <= 50, `${l}: title ${title.length}`);
    assert.ok(short.length > 0 && short.length <= 80, `${l}: short ${short.length}`);
    assert.ok(full.length > 0 && full.length <= 4000, `${l}: full ${full.length}`);
    assert.ok(!short.endsWith('.'), `${l}: Kurzbeschreibung ohne Schlusspunkt (F-Droid-Stil)`);
  }
});

test('Changelog für den versionCode aus build.gradle.kts', () => {
  const gradle = readFileSync(join(root, '..', '..', '..', 'app', 'build.gradle.kts'), 'utf8');
  const code = /\?: (\d+)\s*$/m.exec(gradle.split('\n').find(l => l.includes('versionCode =')))[1];
  for (const l of readdirSync(root)) {
    const f = join(root, l, 'changelogs', `${code}.txt`);
    assert.ok(existsSync(f), `${l}: changelogs/${code}.txt fehlt`);
    assert.ok(readFileSync(f, 'utf8').trim().length <= 500, `${l}: Changelog zu lang`);
  }
});
