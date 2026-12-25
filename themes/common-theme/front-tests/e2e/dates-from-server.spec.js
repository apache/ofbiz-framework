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

import { test, expect } from './fixtures.js';
import { wallClockToEpoch, wallClockOf, serverTimeZone, setSession, resetSession } from './date-helpers.js';

/*
 * Dates in the other direction: the server gives a date widget a VALUE OF A TYPE (what a form gets from the entity engine:
 * a Timestamp, a java.sql.Date, a java.sql.Time), and the widget shows it. The page WebtoolsWidgetGalleryDateRender
 * builds these values from an instant (epoch), a date and a time, as a JDBC driver does.
 *
 * What the user reads must be the wall clock of the instant in the time zone of the SESSION (not of the JVM of the server,
 * not of the browser), in the format of the language of the session. The expectations are computed with Intl, which
 * shares no code with OFBiz.
 *
 * KNOWN DEFECTS of OFBiz (server side, not of the front-end): a Date or a Time is converted through the time zone of the
 * session when it is rendered, like an instant, although it has no time zone. A date field then shows another day, and a
 * time field another hour, to a user whose time zone is not the one of the JVM. See the tests marked test.fail.
 *
 * Like the other tests of the dates, these run for the first theme only and change the language and the time zone of the
 * test user (put back after every test).
 */

const FIRST_THEME = (process.env.OFBIZ_THEMES || 'HELVETICUS_EMERALD').split(',')[0].trim();
const PAGE = '/webtools/control/WebtoolsWidgetGalleryDateRender';

const SESSIONS = [
    { locale: 'en_US', timeZone: 'UTC' },
    { locale: 'fr', timeZone: 'Europe/Paris' },
    { locale: 'de', timeZone: 'America/New_York' },
    { locale: 'en_GB', timeZone: 'Asia/Kolkata' },
    { locale: 'en_US', timeZone: 'Asia/Tokyo' },
    { locale: 'en_US', timeZone: 'Pacific/Auckland' },
];

const INSTANTS = [
    ['an ordinary instant', Date.UTC(2024, 2, 15, 9, 30, 0)],
    ['just before the summer time change of Europe', Date.UTC(2024, 2, 31, 0, 30, 0)],
    ['just after the summer time change of Europe', Date.UTC(2024, 2, 31, 1, 30, 0)],
    ['the first 02:30 of the winter time change of Europe', Date.UTC(2024, 9, 27, 0, 30, 0)],
    ['the second 02:30 of the winter time change of Europe', Date.UTC(2024, 9, 27, 1, 30, 0)],
    ['the last minutes of the year in UTC', Date.UTC(2024, 11, 31, 23, 30, 0)],
];

async function open(page, { epoch = Date.UTC(2024, 2, 15, 9, 30, 0), date = '2024-03-15', time = '10:30:00' } = {}) {
    await page.goto(`${PAGE}?epoch=${epoch}&date=${date}&time=${time}`);
    await expect(page.locator('#gallery-date-render')).toBeVisible();
    await page.waitForLoadState('networkidle');
}

const hidden = (page, name) => page.locator(`input[name="${name}"]`);

test.beforeEach(async ({ theme }) => {
    test.skip(theme !== FIRST_THEME, 'dates do not depend on the visual theme');
});
test.afterEach(async ({ page }) => {
    await resetSession(page);
});

// the language and the time zone of the browser are other ones than all the sessions
test.use({ locale: 'ja-JP', timezoneId: 'Pacific/Honolulu' });

for (const session of SESSIONS) {
    test.describe(`session ${session.locale} / ${session.timeZone}`, () => {
        test.beforeEach(async ({ page }) => {
            await setSession(page, session);
        });

        for (const [label, epoch] of INSTANTS) {
            test(`a Timestamp is shown as the wall clock of the session: ${label}`, async ({ page }) => {
                await open(page, { epoch });
                const expected = wallClockOf(epoch, session.timeZone);
                await expect(hidden(page, 'tsField')).toHaveValue(`${expected}.000`);
                // what is shown reads back as the same wall clock
                const shown = await page.locator('input[name="tsField_i18n"]').inputValue();
                const read = await page.evaluate((text) => OfbizDates.formatFor(document.documentElement.lang, true).parse(text), shown);
                expect(read, `"${shown}" read back`).toBe(expected);
            });
        }

        // PINS what OFBiz does today: the Date and the Time go through the time zone of the session like an instant
        test('a Date and a Time are converted from the time zone of the JVM to the one of the session (current behaviour)', async ({ page }) => {
            await open(page);
            const jvm = await serverTimeZone(page);
            const day = wallClockOf(wallClockToEpoch('2024-03-15 00:00:00', jvm), session.timeZone);
            const time = wallClockOf(wallClockToEpoch('1970-01-01 10:30:00', jvm), session.timeZone);
            await expect(hidden(page, 'dateField')).toHaveValue(day.substring(0, 10));
            await expect(hidden(page, 'timeField')).toHaveValue(time.substring(11));
        });
    });
}

test.describe('what a user should see (known defects of OFBiz, see the header)', () => {
    // A session far behind every time zone: the midnight of the JVM is the day before there.
    test('a date field shows the date that was stored, whatever the time zone of the session', async ({ page }) => {
        test.fail(true, 'a java.sql.Date is rendered through the time zone of the session: the day before for a user behind the JVM');
        await setSession(page, { locale: 'en_US', timeZone: 'Etc/GMT+12' });
        await open(page);
        await expect(hidden(page, 'dateField')).toHaveValue('2024-03-15');
    });

    test('a time field shows the time that was stored, whatever the time zone of the session', async ({ page }) => {
        test.fail(true, 'a java.sql.Time is rendered through the time zone of the session: another hour for a user in another zone');
        await setSession(page, { locale: 'en_US', timeZone: 'Etc/GMT-14' });
        await open(page);
        await expect(hidden(page, 'timeField')).toHaveValue('10:30:00');
    });

    // Nothing the front-end can do: after the autumn change two instants have the same wall clock in Paris, and what the
    // server reads back is always the second one (winter time).
    test('two instants show the same text in the repeated hour: saving the first one moves it to the second', async ({ page }) => {
        await setSession(page, { locale: 'fr', timeZone: 'Europe/Paris' });
        const first = Date.UTC(2024, 9, 27, 0, 30, 0);
        const second = Date.UTC(2024, 9, 27, 1, 30, 0);
        await open(page, { epoch: first });
        const textOfFirst = await hidden(page, 'tsField').inputValue();
        await open(page, { epoch: second });
        expect(await hidden(page, 'tsField').inputValue()).toBe(textOfFirst);
        // reading the text back (as the server does when the form is saved) gives the second instant, not the first one
        expect(wallClockToEpoch(textOfFirst.substring(0, 19), 'Europe/Paris')).toBe(second);
    });
});
