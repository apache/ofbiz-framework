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

import { test, expect, expectCleanDiagnostics } from './fixtures.js';

/*
 * Real pages of the framework (outside the widget gallery) that rely on a front-end feature the gallery does not
 * cover. Each test names the feature it protects.
 */

// A browser in another time zone than the server's: a clock computed from the browser time zone would be caught.
test.use({ timezoneId: 'Pacific/Auckland' });

test.describe('webtools pages', () => {
    test('FindJob: the server clock shows the server time, in the server time zone, and ticks', async ({ page, diagnostics }) => {
        const api = page.context().request;
        // OFBiz prefixes its JSON answers with "//" (JSON hijacking protection)
        const json = async (uri) => JSON.parse((await (await api.get(uri)).text()).replace(/^\/\//, ''));
        const zone = (await json('/webtools/control/getServerTimeZone')).serverTimeZone;
        const before = (await json('/webtools/control/getServerTimestampAsLong')).serverTimestamp;

        await page.goto('/webtools/control/FindJob');
        const clock = page.locator('#FindJobs_clock_title');
        const format = /^Server Hour: (\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})$/;
        await expect(clock).toHaveText(format, { timeout: 10_000 });

        // the displayed time is the server's wall-clock time (a few seconds of tolerance for the page load)
        const shown = (await clock.innerText()).match(format)[1];
        const wallClock = (ms) => new Intl.DateTimeFormat('sv-SE', {
            timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
        }).format(new Date(ms));
        const asUtc = (text) => Date.parse(`${text.replace(' ', 'T')}Z`);
        expect(Math.abs(asUtc(shown) - asUtc(wallClock(before + 5_000)))).toBeLessThan(15_000);

        // and it ticks
        await expect.poll(() => clock.innerText(), { timeout: 10_000 }).not.toBe(`Server Hour: ${shown}`);
        expectCleanDiagnostics(diagnostics);
    });
});
