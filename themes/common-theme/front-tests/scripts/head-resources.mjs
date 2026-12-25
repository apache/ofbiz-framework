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
 * Records, for a set of pages and visual themes, the ordered list of the scripts and style sheets of the <head>
 * (as sent by the server, no browser involved). Used to compare the head before / after a refactoring of the
 * templates that render it.
 *
 *   node scripts/head-resources.mjs <output.json>          (OFBIZ_URL, OFBIZ_USER, OFBIZ_PASS as for the e2e tests)
 *   node scripts/head-resources.mjs --diff <a.json> <b.json>
 */
import { writeFileSync, readFileSync } from 'node:fs';
import { request } from '@playwright/test';

const THEMES = (process.env.OFBIZ_THEMES || 'FLAT_GREY,BLUELIGHT,HELVETICUS_EMERALD,TOMAHAWK,RAINBOWSTONE_SAPHIR').split(',');
const PAGES = {
    gallery: '/webtools/control/WebtoolsWidgetGallery',
    main: '/webtools/control/main',
    lookup: '/partymgr/control/LookupPartyName',
    lookupPerson: '/partymgr/control/LookupPerson',
    findParty: '/partymgr/control/findparty',
    login: '/partymgr/control/login', // anonymous
};

if (process.argv[2] === '--diff') {
    const a = JSON.parse(readFileSync(process.argv[3], 'utf8'));
    const b = JSON.parse(readFileSync(process.argv[4], 'utf8'));
    let diffs = 0;
    for (const key of Object.keys({ ...a, ...b })) {
        const x = a[key] || [], y = b[key] || [];
        if (JSON.stringify(x) === JSON.stringify(y)) continue;
        diffs += 1;
        console.log(`\n### ${key}`);
        for (const r of x) if (!y.includes(r)) console.log(`  - ${r}`);
        for (const r of y) if (!x.includes(r)) console.log(`  + ${r}`);
        const common = x.filter((r) => y.includes(r));
        if (JSON.stringify(common) !== JSON.stringify(y.filter((r) => x.includes(r)))) console.log('  (the order of the common resources changed)');
    }
    console.log(diffs ? `\n${diffs} page(s) differ` : 'identical');
    process.exit(0);
}

const out = {};
const base = process.env.OFBIZ_URL || 'https://localhost:8443';
const ctx = await request.newContext({ baseURL: base, ignoreHTTPSErrors: true });
const anonymous = await request.newContext({ baseURL: base, ignoreHTTPSErrors: true });
for (const app of ['webtools', 'partymgr']) {
    await ctx.get(`/${app}/control/main`);
    await ctx.post(`/${app}/control/login`, { form: { USERNAME: process.env.OFBIZ_USER || 'admin', PASSWORD: process.env.OFBIZ_PASS || 'ofbiz' } });
}
for (const theme of THEMES) {
    // the session of every web application has its own visual theme
    for (const app of ['webtools', 'partymgr']) {
        await ctx.post(`/${app}/control/selectTheme`, { form: { userPrefGroupTypeId: 'GLOBAL_PREFERENCES', userPrefTypeId: 'VISUAL_THEME', userPrefValue: theme } });
    }
    for (const [name, path] of Object.entries(PAGES)) {
        const res = await (name === 'login' ? anonymous : ctx).get(path);
        const html = await res.text();
        const head = html;
        const list = [];
        const re = /<script[^>]*\ssrc="([^"]+)"|<link[^>]*rel="stylesheet[^"]*"[^>]*href="([^"]+)"|<link[^>]*href="([^"]+)"[^>]*rel="stylesheet[^"]*"/g;
        let m;
        while ((m = re.exec(head))) {
            const url = (m[1] || m[2] || m[3]).replace(/&#x([0-9a-f]+);/gi, (_, h) => String.fromCharCode(parseInt(h, 16))).replace(/\?.*$/, '');
            list.push(`${m[1] ? 'js ' : 'css'} ${url}`);
        }
        out[`${theme} ${name} (${res.status()})`] = list;
    }
}
writeFileSync(process.argv[2], JSON.stringify(out, null, 1));
console.log(`wrote ${process.argv[2]}: ${Object.keys(out).length} pages`);
await ctx.dispose();
await anonymous.dispose();
