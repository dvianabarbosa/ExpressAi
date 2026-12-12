#!/usr/bin/env node
// Content gate: runs locally and inside the docs image build (no API calls).
// v1 required translated set: home + settings/contacts in es and pt-br
// (the smoke assertions depend on them). Full trilingual coverage of every
// English page is reported as a warning until the launch checklist tightens
// this gate; contract violations and missing required pages always fail.
import { readdirSync, readFileSync, existsSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';

const ROOT = new URL('..', import.meta.url).pathname;
const DOCS = join(ROOT, 'src/content/docs');
const LANGS = ['es', 'pt-br'];
const REQUIRED = ['index.mdx', 'settings/contacts.md'];

const failures = [];
const warnings = [];

function walk(dir) {
  const out = [];
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry);
    if (statSync(full).isDirectory()) out.push(...walk(full));
    else if (/\.(md|mdx)$/.test(entry)) out.push(full);
  }
  return out;
}

function frontmatter(path) {
  const raw = readFileSync(path, 'utf8');
  const match = raw.match(/^---\n([\s\S]*?)\n---\n?/);
  if (!match) return { error: 'missing frontmatter' };
  const data = {};
  for (const line of match[1].split('\n')) {
    if (!line.trim() || line.trim().startsWith('#')) continue;
    const idx = line.indexOf(':');
    if (idx === -1) return { error: `bad frontmatter line: ${line}` };
    data[line.slice(0, idx).trim()] = line.slice(idx + 1).trim();
  }
  return { data };
}

const english = new Set(
  walk(DOCS)
    .filter((p) => !/\/es\//.test(p) && !/\/pt-br\//.test(p))
    .map((p) => relative(DOCS, p)),
);

if (!english.size) {
  failures.push('no English source pages found');
}

// Orphans: translated pages without an English source.
for (const lang of LANGS) {
  const dir = join(DOCS, lang);
  if (!existsSync(dir)) {
    failures.push(`missing language directory: src/content/docs/${lang}/`);
    continue;
  }
  for (const full of walk(dir)) {
    const rel = relative(join(DOCS, lang), full);
    if (!english.has(rel)) failures.push(`orphan ${lang} page without English source: ${rel}`);
    const { data, error } = frontmatter(full);
    if (error) {
      failures.push(`${lang}/${rel}: ${error}`);
      continue;
    }
    if (!data.title) failures.push(`${lang}/${rel}: missing title`);
    if (!data.description) failures.push(`${lang}/${rel}: missing description`);
    if (!['generated', 'manual'].includes(data.translation))
      failures.push(`${lang}/${rel}: translation must be 'generated' or 'manual'`);
    if (data.source_hash && !/^[0-9a-f]{64}$/.test(data.source_hash))
      failures.push(`${lang}/${rel}: source_hash must be a full SHA-256 hex string`);
  }
}

// Required translated set.
for (const lang of LANGS) {
  for (const rel of REQUIRED) {
    if (!english.has(rel)) {
      failures.push(`English source missing for required page: ${rel}`);
      continue;
    }
    if (!existsSync(join(DOCS, lang, rel)))
      failures.push(`missing required ${lang} page: ${rel}`);
  }
}

// Coverage warning (non-blocking until launch).
for (const lang of LANGS) {
  const missing = [...english].filter((rel) => !existsSync(join(DOCS, lang, rel)));
  if (missing.length) warnings.push(`${lang}: ${missing.length} English page(s) without translation (fallback serves English)`);
}

for (const w of warnings) console.warn(`translate:check warning: ${w}`);
if (failures.length) {
  for (const f of failures) console.error(`translate:check: ${f}`);
  process.exit(1);
}
console.log('translate:check ok');
