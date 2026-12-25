#!/usr/bin/env node
/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

/*
 * Front "ratchet": counts the legacy front-end patterns that the front-end revamp wants to get rid of, in the
 * framework and, when they are checked out next to it, in applications/ and plugins/.
 *
 *   node scripts/ratchet.mjs            print the report
 *   node scripts/ratchet.mjs --check    fail (exit 1) when a counter is above ratchet-baseline.json
 *   node scripts/ratchet.mjs --update   rewrite ratchet-baseline.json (only allowed to lower counters, see --force)
 *   --roots=framework,applications      restrict the repositories looked at (default: all the ones checked out).
 *                                       The framework CI job only has the framework.
 *
 * A counter may only go down. When it goes down, run --update to lock the progress in.
 * No dependency: plain Node.js (>= 20).
 */

import { readdirSync, readFileSync, statSync, writeFileSync, existsSync } from 'node:fs';
import { join, relative, resolve, dirname, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const FRAMEWORK_ROOT = resolve(HERE, '..', '..', '..', '..');
const BASELINE_FILE = resolve(HERE, '..', 'ratchet-baseline.json');

const ROOTS = {
    framework: FRAMEWORK_ROOT,
    applications: join(FRAMEWORK_ROOT, 'applications'),
    plugins: join(FRAMEWORK_ROOT, 'plugins'),
};

// Directories never scanned (build output, dependencies, VCS).
const SKIP_DIRS = new Set(['node_modules', 'build', '.git', '.gradle', 'runtime', '.idea', 'docs', 'dist']);
// Vendored / generated files: not our code, tracked separately (see "vendoredBytes").
const VENDORED = [
    /\.min\.js$/, /\.min\.css$/, /package-lock\.json$/,
    /[\\/]js[\\/]plugins[\\/](OpenLayers|imagemanagement|date)/,
    /[\\/]js[\\/]i18n[\\/]/,
    /[\\/]ecommerce[\\/]js[\\/](bootstrap|bsgdprcookies)[\\/]/,
    /less\.min\.js$/,
];
const isVendored = (p) => VENDORED.some((re) => re.test(p));
// Files that are not production code: the tests themselves, and the widget gallery, which exists precisely to show
// the legacy patterns (javascript: links, hard-coded combobox.js...) that the tests exercise.
const IGNORED = [
    /(^|[\\/])front-tests[\\/]/,
    /webtools[\\/]widget[\\/]WidgetGallery(Forms|Screens)\.xml$/,
    /webtools[\\/]src[\\/]main[\\/]groovy[\\/].*WidgetGalleryEvents\.groovy$/,
];
const isIgnored = (p) => IGNORED.some((re) => re.test(p));

const EXT_GROUPS = {
    ftl: ['.ftl'],
    js: ['.js', '.mjs'],
    xml: ['.xml'],
    java: ['.java'],
    groovy: ['.groovy'],
};

const ON_HANDLER = /\bon(click|dblclick|change|input|keyup|keydown|keypress|blur|focus|submit|reset|load|mouseover|mouseout|mouseenter|mouseleave)\s*=/gi;

/*
 * Each metric: files = extension groups scanned, re = pattern counted (every match counts),
 * skip = optional extra predicate on the relative path, info = reported but never fails.
 */
const METRICS = [
    {
        id: 'importLibrary',
        desc: 'importLibrary() calls (asynchronous library loading)',
        files: ['ftl', 'js', 'java', 'groovy', 'xml'],
        re: /\bimportLibrary\s*\(/g,
    },
    {
        id: 'hardcodedLibPath',
        desc: 'hard-coded /common/js/... or node_modules paths outside Theme.xml',
        files: ['ftl', 'js', 'java', 'groovy', 'xml'],
        re: /\/common\/js\/|[\/"']node_modules\/[a-z@]/g,
        // JsLanguageFilesMapping.java is generated from the datejs/jquery-ui locale files and dies with them: it is
        // reported by its own metric (generatedLangMapping) instead of drowning this one.
        skip: (rel) => /(^|[\\/])Theme\.xml$/.test(rel) || /\.xsd$/.test(rel) || /package\.json$/.test(rel)
            || /JsLanguageFilesMapping\.java$/.test(rel),
    },
    {
        id: 'generatedLangMapping',
        desc: 'locale file paths in the generated JsLanguageFilesMapping.java (datejs/jquery-ui/validation/select2 i18n)',
        files: ['java'],
        re: /localeFiles\.put\(/g,
        skip: (rel) => !/JsLanguageFilesMapping\.java$/.test(rel),
    },
    {
        id: 'layoutSettingsJavaScripts',
        desc: 'layoutSettings.javaScripts / styleSheets set from screen XML or Groovy',
        files: ['xml', 'groovy'],
        re: /layoutSettings\.(javaScripts|styleSheets)\b/g,
    },
    {
        id: 'scriptTagInFtl',
        desc: '<script> tags in FTL templates',
        files: ['ftl'],
        re: /<script\b/gi,
    },
    {
        id: 'scriptTagInMacros',
        desc: '<script> tags in the macro libraries of the themes (rule: a macro writes HTML and data attributes, the behaviour is an OfbizUI initialiser)',
        files: ['ftl'],
        re: /<script\b/gi,
        skip: (rel) => !/template[\\/]macro[\\/]/.test(rel),
    },
    {
        id: 'inlineHandlerInFtl',
        desc: 'inline event handlers (onclick=, onchange=...) and javascript: URLs in FTL',
        files: ['ftl'],
        re: [ON_HANDLER, /javascript:/g],
    },
    {
        id: 'javascriptInXml',
        desc: 'javascript: targets/actions in XML (widgets, controllers)',
        files: ['xml'],
        re: /javascript:/g,
        skip: (rel) => /\.xsd$/.test(rel) || /UiLabels\.xml$/.test(rel),
    },
    {
        id: 'javaGeneratedJs',
        desc: 'JavaScript emitted from Java (onclick/javascript:/<script> in string literals)',
        files: ['java'],
        re: /["'][^"'\n]*(\bonclick=|\bonsubmit=|javascript:|<script)/g,
        skip: (rel) => /[\\/]src[\\/]test[\\/]/.test(rel),
    },
    {
        id: 'jqueryUiWidgetCalls',
        desc: 'jQuery UI widget calls (.dialog, .tooltip, .datepicker, .autocomplete, .sortable, .combobox...)',
        files: ['ftl', 'js'],
        re: /\.(dialog|tooltip|datepicker|datetimepicker|autocomplete|sortable|draggable|droppable|resizable|accordion|combobox|progressbar|slider|spinner|selectmenu)\(/g,
    },
    {
        id: 'jqueryValidationCalls',
        desc: 'jquery-validation calls (.validate(), .valid())',
        files: ['ftl', 'js'],
        re: /\.(validate|valid)\(\s*[^)]*\)/g,
    },
    {
        id: 'legacyBrowserSniffing',
        desc: 'jQuery.browser / $.browser',
        files: ['ftl', 'js'],
        re: /(jQuery|\$)\.browser\b/g,
    },
    {
        id: 'synchronousXhr',
        desc: 'synchronous XHR (async: false)',
        files: ['ftl', 'js'],
        re: /\basync\s*:\s*false\b/g,
    },
    {
        id: 'dynamicCodeEval',
        desc: 'new Function(...) / eval(...)',
        files: ['ftl', 'js', 'java'],
        re: /\bnew\s+Function\s*\(|\beval\s*\(/g,
        skip: (rel) => /[\\/]src[\\/]test[\\/]/.test(rel) || /\.java$/.test(rel) && !/MacroFormRenderer|RenderableFtl/.test(rel),
    },
];

// applications/ and plugins/ are nested in the framework checkout: they are scanned as their own root.
const NESTED_ROOTS = new Set([ROOTS.applications, ROOTS.plugins]);

function* walk(dir) {
    if (NESTED_ROOTS.has(dir)) return;
    let entries;
    try {
        entries = readdirSync(dir, { withFileTypes: true });
    } catch {
        return;
    }
    for (const e of entries) {
        if (e.isDirectory()) {
            if (SKIP_DIRS.has(e.name)) continue;
            yield* walk(join(dir, e.name));
        } else if (e.isFile()) {
            yield join(dir, e.name);
        }
    }
}

const extToGroup = new Map();
for (const [g, exts] of Object.entries(EXT_GROUPS)) exts.forEach((x) => extToGroup.set(x, g));

function countMatches(text, res) {
    let n = 0;
    for (const re of Array.isArray(res) ? res : [res]) {
        re.lastIndex = 0;
        n += (text.match(re) || []).length;
    }
    return n;
}

function scanRoot(root, name) {
    NESTED_ROOTS.delete(root);
    const restore = () => { NESTED_ROOTS.add(ROOTS.applications); NESTED_ROOTS.add(ROOTS.plugins); };
    const counts = Object.fromEntries(METRICS.map((m) => [m.id, 0]));
    const details = Object.fromEntries(METRICS.map((m) => [m.id, new Map()]));
    let vendoredBytes = 0;
    for (const file of walk(root)) {
        const rel = relative(root, file);
        if (isIgnored(rel)) continue;
        const dot = file.lastIndexOf('.');
        const ext = dot >= 0 ? file.slice(dot) : '';
        if (isVendored(rel)) {
            if (ext === '.js' || ext === '.css') vendoredBytes += statSync(file).size;
            continue;
        }
        const group = extToGroup.get(ext);
        if (!group) continue;
        const wanted = METRICS.filter((m) => m.files.includes(group) && !(m.skip && m.skip(rel)));
        if (wanted.length === 0) continue;
        const text = readFileSync(file, 'utf8');
        for (const m of wanted) {
            const n = countMatches(text, m.re);
            if (n > 0) {
                counts[m.id] += n;
                details[m.id].set(rel.split(sep).join('/'), n);
            }
        }
    }
    counts.vendoredBytes = vendoredBytes;
    restore();
    return { counts, details };
}

const rootsArg = process.argv.slice(2).find((a) => a.startsWith('--roots='));
const wantedRoots = rootsArg ? new Set(rootsArg.slice('--roots='.length).split(',')) : null;

function collect() {
    const result = {};
    for (const [name, root] of Object.entries(ROOTS)) {
        if (wantedRoots && !wantedRoots.has(name)) continue;
        if (!existsSync(root) || (name !== 'framework' && readdirSync(root).length === 0)) continue;
        result[name] = scanRoot(root, name);
    }
    return result;
}

const args = new Set(process.argv.slice(2));
const verbose = args.has('--details');
const current = collect();

const ids = [...METRICS.map((m) => m.id), 'vendoredBytes'];
const descOf = Object.fromEntries(METRICS.map((m) => [m.id, m.desc]));
descOf.vendoredBytes = 'vendored JS/CSS kept in the repository (bytes, not installed through NPM)';

function printReport() {
    const roots = Object.keys(current);
    const pad = (s, n) => String(s).padEnd(n);
    console.log(pad('metric', 28) + roots.map((r) => pad(r, 14)).join('') + 'description');
    for (const id of ids) {
        console.log(pad(id, 28) + roots.map((r) => pad(current[r].counts[id], 14)).join('') + descOf[id]);
    }
    if (verbose) {
        for (const m of METRICS) {
            for (const r of roots) {
                const list = [...current[r].details[m.id].entries()].sort((a, b) => b[1] - a[1]).slice(0, 15);
                if (list.length === 0) continue;
                console.log(`\n[${m.id}] ${r} (top ${list.length})`);
                list.forEach(([f, n]) => console.log(`  ${pad(n, 5)} ${f}`));
            }
        }
    }
}

function snapshot() {
    return Object.fromEntries(Object.entries(current).map(([r, v]) => [r, v.counts]));
}

if (args.has('--update')) {
    const next = snapshot();
    if (existsSync(BASELINE_FILE) && !args.has('--force')) {
        const base = JSON.parse(readFileSync(BASELINE_FILE, 'utf8'));
        const up = [];
        for (const [r, counts] of Object.entries(next)) {
            for (const [id, n] of Object.entries(counts)) {
                if (base[r] && base[r][id] !== undefined && n > base[r][id]) up.push(`${r}.${id}: ${base[r][id]} -> ${n}`);
            }
        }
        if (up.length > 0) {
            console.error('Refusing to raise counters (use --force to override):\n  ' + up.join('\n  '));
            process.exit(1);
        }
    }
    writeFileSync(BASELINE_FILE, JSON.stringify(next, null, 2) + '\n');
    console.log(`Baseline written to ${relative(process.cwd(), BASELINE_FILE)}`);
    printReport();
} else if (args.has('--check')) {
    if (!existsSync(BASELINE_FILE)) {
        console.error('No ratchet-baseline.json: run with --update first.');
        process.exit(2);
    }
    const base = JSON.parse(readFileSync(BASELINE_FILE, 'utf8'));
    const worse = [];
    const better = [];
    for (const [r, v] of Object.entries(current)) {
        if (!base[r]) continue; // repository not in the baseline (e.g. plugins not checked out when it was taken)
        for (const id of ids) {
            const was = base[r][id];
            const now = v.counts[id];
            if (was === undefined) continue;
            if (now > was) worse.push(`${r}.${id}: ${was} -> ${now}  (${descOf[id]})`);
            else if (now < was) better.push(`${r}.${id}: ${was} -> ${now}`);
        }
    }
    printReport();
    if (better.length > 0) {
        console.log('\nImproved (run --update to lock it in):\n  ' + better.join('\n  '));
    }
    if (worse.length > 0) {
        console.error('\nRatchet FAILED, these counters went up:\n  ' + worse.join('\n  '));
        console.error('\nRe-run with --details to see where.');
        process.exit(1);
    }
    console.log('\nRatchet OK.');
} else {
    printReport();
}
