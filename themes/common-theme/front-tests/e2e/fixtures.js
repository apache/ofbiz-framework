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

import { test as base, expect } from '@playwright/test';

/*
 * Fixtures shared by the front-end tests:
 *  - `theme`        option set by the project (see playwright.config.js)
 *  - `page`         a page already logged in as the test user, with the project's visual theme selected,
 *                   and with console / network diagnostics being collected
 *  - `diagnostics`  what the page logged and which requests failed or were redundant
 */

const USER = process.env.OFBIZ_USER || 'admin';
const PASS = process.env.OFBIZ_PASS || 'ofbiz';

// Messages that are not about the front-end code under test.
const IGNORED_CONSOLE = [
    /favicon/i,
    /Download the React DevTools/i,
];

function normalize(text) {
    return text.replace(/https?:\/\/[^\s)]+/g, '<url>').replace(/\d{6,}/g, '<n>').trim();
}

export const test = base.extend({
    theme: ['HELVETICUS_EMERALD', { option: true }],

    diagnostics: async ({}, use) => {
        await use({ console: [], pageErrors: [], failedRequests: [], badResponses: [], resources: [], cspViolations: 0 });
    },

    page: async ({ page, theme, diagnostics, baseURL }, use) => {
        diagnostics.theme = theme;
        page.on('console', (msg) => {
            // The server sends Content-Security-Policy-Report-Only: default-src 'self'. Every inline script, inline
            // handler, inline style and external font is reported: the number is a measure of how far the front is
            // from an enforceable CSP.
            if (/Content Security Policy/.test(msg.text())) diagnostics.cspViolations += 1;
            const type = msg.type();
            if (type !== 'error' && type !== 'warning') return;
            const text = msg.text();
            if (IGNORED_CONSOLE.some((re) => re.test(text))) return;
            diagnostics.console.push({ type, text: normalize(text), location: msg.location().url });
        });
        page.on('pageerror', (err) => diagnostics.pageErrors.push(String(err)));
        page.on('requestfailed', (req) => {
            // aborted navigations (a click that leaves the page) are not failures
            if (req.failure()?.errorText === 'net::ERR_ABORTED') return;
            diagnostics.failedRequests.push(`${req.method()} ${req.url()} ${req.failure()?.errorText}`);
        });
        page.on('response', (res) => {
            const url = res.url();
            const type = res.request().resourceType();
            if (res.status() >= 400) diagnostics.badResponses.push(`${res.status()} ${res.request().method()} ${url}`);
            if (type === 'script' || type === 'stylesheet') {
                diagnostics.resources.push({ type, url, status: res.status() });
            }
        });

        // log in through the form endpoint (cookies are shared with the page), then select the theme
        const api = page.context().request;
        await api.get('/webtools/control/main');
        const login = await api.post('/webtools/control/login', { form: { USERNAME: USER, PASSWORD: PASS } });
        expect(login.ok(), 'login request').toBeTruthy();
        const sel = await api.post('/webtools/control/selectTheme', {
            form: { userPrefGroupTypeId: 'GLOBAL_PREFERENCES', userPrefTypeId: 'VISUAL_THEME', userPrefValue: theme },
        });
        expect(sel.ok(), `selectTheme ${theme}`).toBeTruthy();
        // The tests read English texts and server time: the language and the time zone of this session are set here, whatever
        // the user login (a shared one, `admin`) was left with by somebody who uses the application while the tests run.
        const zone = await api.get('/webtools/control/getServerTimeZone');
        const serverTimeZone = JSON.parse((await zone.text()).replace(/^\/\//, '')).serverTimeZone;
        await api.post('/webtools/control/setSessionLocale', { form: { newLocale: 'en_US' } });
        await api.post('/webtools/control/setSessionTimeZone', { form: { tzId: serverTimeZone } });
        await use(page);
    },
});

export { expect };

/*
 * Problems that exist TODAY and are tolerated until they are fixed. The list can only shrink: when a listed problem no
 * longer occurs, `expectCleanDiagnostics(..., { checkStale: true })` fails and asks to remove the entry.
 * Each entry says where the fix is planned (see the front-end revamp plan).
 */
export const KNOWN_ISSUES = [
    {
        id: 'flatgrey-information-png-404',
        what: 'the flatgrey stylesheet references /flatgrey/images/information.png (notification icon), which does not exist',
        fix: 'phase 3.1 (notifications)',
        themes: ['FLAT_GREY'],
        // only requested when a notification is displayed, so it is not required to occur in the smoke test
        optional: true,
        matches: { response: /\/flatgrey\/images\/information\.png$/ },
    },
];

const appliesTo = (issue, theme) => !issue.themes || issue.themes.includes(theme);
const isKnown = (issue, kind, value, theme) => appliesTo(issue, theme) && issue.matches[kind] && issue.matches[kind].test(value);

/** Fails the test when the page logged errors, uncaught exceptions, failed requests or 4xx/5xx answers. */
export function expectCleanDiagnostics(diagnostics, { allowConsole = [], checkStale = false } = {}) {
    const seen = new Set();
    const unknown = (kind, values) => values.filter((v) => {
        const issue = KNOWN_ISSUES.find((i) => isKnown(i, kind, v, diagnostics.theme));
        if (issue) seen.add(issue.id);
        return !issue;
    });
    // a failed resource also logs "Failed to load resource" in the console, without the URL: covered by the response check
    const errors = diagnostics.console
        .filter((m) => m.type === 'error' && !/Failed to load resource/.test(m.text) && !allowConsole.some((re) => re.test(m.text)))
        .map((m) => m.text);
    const resourceErrors = diagnostics.console.filter((m) => m.type === 'error' && /Failed to load resource/.test(m.text));
    const bad = unknown('response', diagnostics.badResponses.map((r) => r.replace(/^\d+ \w+ /, '')));
    const badRaw = diagnostics.badResponses.filter((r) => bad.includes(r.replace(/^\d+ \w+ /, '')));

    expect.soft(diagnostics.pageErrors, 'uncaught page errors').toEqual([]);
    expect.soft(errors, 'console errors').toEqual([]);
    expect.soft(diagnostics.failedRequests, 'failed requests').toEqual([]);
    expect.soft(badRaw, '4xx/5xx responses (not in KNOWN_ISSUES)').toEqual([]);
    expect.soft(resourceErrors.length, 'resource errors logged in the console vs. known/reported ones')
        .toBeLessThanOrEqual(diagnostics.badResponses.length + diagnostics.failedRequests.length);
    if (checkStale) {
        const stale = KNOWN_ISSUES.filter((i) => appliesTo(i, diagnostics.theme) && !i.optional && !seen.has(i.id)).map((i) => i.id);
        expect.soft(stale, 'KNOWN_ISSUES that no longer occur: remove them from fixtures.js').toEqual([]);
    }
}
