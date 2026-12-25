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

import { writeFileSync, mkdirSync } from 'node:fs';
import { test, expect, expectCleanDiagnostics } from './fixtures.js';
import { GALLERY_PATH } from './selectors.js';

test.describe('widget gallery: smoke', () => {
    test('loads without console errors, uncaught exceptions, failed requests or 4xx/5xx', async ({ page, diagnostics }, testInfo) => {
        await page.goto(GALLERY_PATH);
        await expect(page.locator('#gallery-dates')).toBeVisible();
        await page.waitForLoadState('networkidle');

        // Progress metrics: how many scripts / stylesheets a page needs, and the same resource loaded twice.
        const scripts = diagnostics.resources.filter((r) => r.type === 'script');
        const styles = diagnostics.resources.filter((r) => r.type === 'stylesheet');
        const urls = diagnostics.resources.map((r) => r.url);
        const duplicates = urls.filter((u, i) => urls.indexOf(u) !== i);
        const warnings = diagnostics.console.filter((m) => m.type === 'warning').map((m) => m.text);
        const metrics = {
            theme: testInfo.project.name,
            scripts: scripts.length,
            stylesheets: styles.length,
            duplicateResources: duplicates,
            cspViolations: diagnostics.cspViolations,
            consoleWarnings: warnings,
            consoleErrors: diagnostics.console.filter((m) => m.type === 'error').map((m) => m.text),
        };
        mkdirSync('e2e-results', { recursive: true });
        writeFileSync(`e2e-results/metrics-${testInfo.project.name}.json`, JSON.stringify(metrics, null, 2));
        await testInfo.attach('front-metrics', { body: JSON.stringify(metrics, null, 2), contentType: 'application/json' });
        console.log(`[${testInfo.project.name}] ${scripts.length} scripts, ${styles.length} stylesheets, ` +
            `${duplicates.length} duplicated, ${warnings.length} console warnings, ${diagnostics.cspViolations} CSP violations`);

        expectCleanDiagnostics(diagnostics, { checkStale: true });
    });
});
