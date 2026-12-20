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
import { GALLERY_PATH, pickDay, dateTextInput } from './selectors.js';

/*
 * Dates: what the widgets post and how the framework reads it, whatever the settings of the browser (language, time
 * zone) and the settings of the OFBiz session (locale, time zone of the user).
 *
 * Contract that is pinned here, and that any date widget (jQuery UI picker today, native inputs tomorrow) must keep:
 *   1. a date-time field posts a WALL-CLOCK STRING in the OFBiz format ("yyyy-MM-dd HH:mm:ss[.SSS]", "yyyy-MM-dd",
 *      "HH:mm:ss"), never a UTC instant, and never anything that depends on the browser time zone or language;
 *   2. the server turns that string into an instant with the time zone and the locale of the SESSION (the user's
 *      preferences), the browser settings play no part;
 *   3. the server does not understand "2024-03-15T10:30" (what <input type="datetime-local"> produces) nor localized
 *      strings ("15/03/2024"): a native widget has to be converted to the OFBiz format before posting.
 *
 * What the server makes of the posted text is displayed by the gallery request WebtoolsWidgetGalleryDateEcho, which
 * uses the framework's own converters (the ones of the services and of the widget engine).
 *
 * The dates do not depend on the visual theme: the tests run for the first theme of OFBIZ_THEMES only.
 *
 * Side effect: the locale and the time zone of the test user are changed (the framework stores them in the user
 * login, there is no way to set them for the session only). They are put back to English and the time zone of the
 * server at the end of every test, and before the first one.
 */

const FIRST_THEME = (process.env.OFBIZ_THEMES || 'HELVETICUS_EMERALD').split(',')[0].trim();
const ECHO = '/webtools/control/WebtoolsWidgetGalleryDateEcho';

const SESSIONS_AND_BROWSERS = [
    { name: 'session en_US/UTC, browser en-US/UTC',
      session: { locale: 'en_US', timeZone: 'UTC', month: /march/i }, browser: { locale: 'en-US', timezoneId: 'UTC' } },
    { name: 'session fr/Paris, browser fr-FR/Paris',
      session: { locale: 'fr', timeZone: 'Europe/Paris', month: /mars/i }, browser: { locale: 'fr-FR', timezoneId: 'Europe/Paris' } },
    { name: 'session fr/Paris, browser en-US/Los_Angeles',
      session: { locale: 'fr', timeZone: 'Europe/Paris', month: /mars/i }, browser: { locale: 'en-US', timezoneId: 'America/Los_Angeles' } },
    { name: 'session de/New_York, browser ja-JP/Tokyo',
      session: { locale: 'de', timeZone: 'America/New_York', month: /märz/i }, browser: { locale: 'ja-JP', timezoneId: 'Asia/Tokyo' } },
    { name: 'session en_GB/Kolkata (UTC+5:30), browser en-US/Auckland',
      session: { locale: 'en_GB', timeZone: 'Asia/Kolkata', month: /march/i }, browser: { locale: 'en-US', timezoneId: 'Pacific/Auckland' } },
    { name: 'session en_US/Tokyo, browser en-US/Paris',
      session: { locale: 'en_US', timeZone: 'Asia/Tokyo', month: /march/i }, browser: { locale: 'en-US', timezoneId: 'Europe/Paris' } },
];

/** Offset (ms, local - UTC) of a time zone at a given instant. */
function offsetAt(instant, timeZone) {
    const parts = Object.fromEntries(new Intl.DateTimeFormat('en-US', {
        timeZone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
    }).formatToParts(new Date(instant)).map((p) => [p.type, p.value]));
    const local = Date.UTC(+parts.year, +parts.month - 1, +parts.day, +parts.hour, +parts.minute, +parts.second);
    return local - Math.floor(instant / 1000) * 1000;
}

/** The instant (ms) of a wall-clock "yyyy-MM-dd HH:mm:ss" in a time zone (not meant for the hours that do not exist). */
function wallClockToEpoch(text, timeZone) {
    const [, y, mo, d, h, mi, s] = text.match(/^(\d{4})-(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d)/);
    const asUtc = Date.UTC(+y, +mo - 1, +d, +h, +mi, +s);
    let epoch = asUtc - offsetAt(asUtc, timeZone);
    epoch = asUtc - offsetAt(epoch, timeZone);
    return epoch;
}

const unescapeHtml = (html) => html.replace(/&#x([0-9a-f]+);/gi, (_, hex) => String.fromCharCode(parseInt(hex, 16)));

/*
 * Puts the user's preferences in place for the session of the page. The preferences are stored in the user login: they
 * are always put back to what the other tests expect (English, time zone of the server), not to "what they were", so
 * that a run that was interrupted cannot leave the next one with another language.
 */
async function resetSession(page) {
    const api = page.context().request;
    const answer = await api.get('/webtools/control/getServerTimeZone');
    const serverTimeZone = JSON.parse((await answer.text()).replace(/^\/\//, '')).serverTimeZone;
    await api.post('/webtools/control/setSessionLocale', { form: { newLocale: 'en_US' } });
    await api.post('/webtools/control/setSessionTimeZone', { form: { tzId: serverTimeZone } });
}

async function setSession(page, { locale, timeZone }) {
    const api = page.context().request;
    await api.post('/webtools/control/setSessionLocale', { form: { newLocale: locale } });
    await api.post('/webtools/control/setSessionTimeZone', { form: { tzId: timeZone } });
}

const restoreSession = resetSession;

/** What the server understands of the given fields; `ok` is false when a conversion failed (the page is then an error page). */
async function readEcho(page, fields) {
    const res = await page.context().request.post(ECHO, { form: fields });
    const html = unescapeHtml(await res.text());
    const text = (id) => (html.match(new RegExp(`id="${id}"[^>]*>\\s*(?:<[^>]+>)*([^<]*)`)) || [])[1];
    const epoch = text('echo-ts-epoch');
    return {
        ok: epoch !== undefined,
        locale: text('echo-locale'),
        timeZone: text('echo-timezone'),
        epoch: epoch === undefined || epoch === '' ? null : Number(epoch.replace(/\D/g, '')),
        date: text('echo-date'),
        time: text('echo-time'),
    };
}

function postedFields(request) {
    return Object.fromEntries(new URLSearchParams(request.postData()));
}

async function submitDatesForm(page) {
    const req = page.waitForRequest((r) => r.method() === 'POST' && new URL(r.url()).pathname.endsWith('/WebtoolsWidgetGallery'));
    await page.locator('#WidgetGalleryDates_submitButton').click();
    return postedFields(await req);
}

test.beforeEach(async ({ theme }) => {
    test.skip(theme !== FIRST_THEME, 'dates do not depend on the visual theme');
});
test.afterEach(async ({ page }) => {
    await restoreSession(page);
});

for (const combo of SESSIONS_AND_BROWSERS) {
    test.describe(combo.name, () => {
        test.use(combo.browser);

        test.beforeEach(async ({ page }) => {
            await setSession(page, combo.session);
            await page.goto(GALLERY_PATH);
            await expect(page.locator('#gallery-dates')).toBeVisible();
            await page.waitForLoadState('networkidle');
        });

        test('the browser really has the settings of the scenario', async ({ page }) => {
            const seen = await page.evaluate(() => ({ tz: Intl.DateTimeFormat().resolvedOptions().timeZone, lang: navigator.language }));
            expect(seen.tz).toBe(combo.browser.timezoneId);
            expect(seen.lang).toBe(combo.browser.locale);
            const server = await readEcho(page, {});
            expect(server.locale).toBe(combo.session.locale);
            expect(server.timeZone).toBe(combo.session.timeZone);
        });

        test('the posted text is the same wall clock whatever the browser and the session', async ({ page }) => {
            const posted = await submitDatesForm(page);
            expect(posted.tsField).toMatch(/^2024-03-15 10:30:00(\.000)?$/);
            expect(posted.dateField).toBe('2024-03-15');
            expect(posted.timeField).toBe('10:30:00');
            expect(posted.ddField_c_date).toBe('2024-03-15');
            expect(posted.ddField_c_hour).toBe('10');
        });

        test('the server reads what is posted in the time zone of the session, not the one of the browser', async ({ page }) => {
            const posted = await submitDatesForm(page);
            const echo = await readEcho(page, { tsField: posted.tsField, dateField: posted.dateField, timeField: posted.timeField });
            expect(echo.ok, 'the server understands what the widgets post').toBe(true);
            expect(echo.epoch).toBe(wallClockToEpoch('2024-03-15 10:30:00', combo.session.timeZone));
            expect(echo.date).toBe('2024-03-15');
            expect(echo.time).toBe('10:30:00');
        });

        test('a day picked in the calendar posts that day, and the calendar speaks the language of the session', async ({ page }) => {
            await pickDay(page, 'dateField', 20);
            await expect(page.locator('input[name="dateField"]')).toHaveValue('2024-03-20');
            // the pick closed the calendar: open it again to read its title (before the post, which reloads the page)
            await page.locator('input[name="dateField"]').locator('xpath=following-sibling::button[contains(@class,"ui-datepicker-trigger")]').click();
            await expect(page.locator('#ui-datepicker-div .ui-datepicker-title')).toHaveText(combo.session.month);
            await page.keyboard.press('Escape');
            const posted = await submitDatesForm(page);
            expect(posted.dateField).toBe('2024-03-20');
        });

        // CURRENT BEHAVIOUR: the display format of the date-range-picker is hard-coded (DD/MM/YYYY), whatever the locale.
        test('date-range-picker: hard-coded display format, OFBiz format posted', async ({ page }) => {
            await expect(dateTextInput(page, 'drpSingle')).toHaveValue('15/03/2024');
            const posted = await submitDatesForm(page);
            expect(posted.drpSingle).toBe('2024-03-15');
        });

        // CURRENT BEHAVIOUR: the localized display (datejs) has never worked since the move to NPM, the visible text is a
        // copy of the posted one in every locale, while its tooltip (rendered by the server) announces a localized format.
        test('visible text of a date field (current: the OFBiz format, in every locale)', async ({ page }) => {
            await expect(dateTextInput(page, 'tsField')).toHaveValue(/^2024-03-15 10:30:00(\.000)?$/);
            await expect(dateTextInput(page, 'dateField')).toHaveValue('2024-03-15');
        });
    });
}

test.describe('what the server accepts and does with the hours of the time zone changes', () => {
    test.beforeEach(async ({ page }) => {
        await setSession(page, { locale: 'fr', timeZone: 'Europe/Paris' });
        await page.goto(GALLERY_PATH);
        await expect(page.locator('#gallery-dates')).toBeVisible();
    });

    test('the OFBiz formats are understood, with and without milliseconds', async ({ page }) => {
        for (const ts of ['2024-03-15 10:30:00', '2024-03-15 10:30:00.000']) {
            const echo = await readEcho(page, { tsField: ts, dateField: '2024-03-15', timeField: '10:30:00' });
            expect(echo.epoch, ts).toBe(wallClockToEpoch('2024-03-15 10:30:00', 'Europe/Paris'));
        }
    });

    // The server is lenient: an hour that does not exist is moved forward, a repeated hour is read as the second one
    // (winter time). Nothing the front can do about it, but it must not change by accident.
    test('time change: the missing hour is moved forward, the repeated hour is read as winter time', async ({ page }) => {
        const missing = await readEcho(page, { tsField: '2024-03-31 02:30:00', dateField: '2024-03-31', timeField: '02:30:00' });
        expect(missing.epoch).toBe(wallClockToEpoch('2024-03-31 03:30:00', 'Europe/Paris'));
        const repeated = await readEcho(page, { tsField: '2024-10-27 02:30:00', dateField: '2024-10-27', timeField: '02:30:00' });
        expect(repeated.epoch).toBe(Date.UTC(2024, 9, 27, 1, 30, 0)); // 02:30 CET (UTC+1), the second of the two 02:30
    });

    // A native <input type="datetime-local"> posts "2024-03-15T10:30": the server does not read it. Whoever replaces the
    // pickers by native inputs has to convert to the OFBiz format before the post (or to extend the server).
    test('the datetime-local format and the localized formats are NOT understood by the server', async ({ page }) => {
        for (const ts of ['2024-03-15T10:30', '2024-03-15T10:30:00', '15/03/2024 10:30:00']) {
            const echo = await readEcho(page, { tsField: ts, dateField: '2024-03-15', timeField: '10:30:00' });
            expect(echo.ok, ts).toBe(false);
        }
        const echoDate = await readEcho(page, { tsField: '2024-03-15 10:30:00', dateField: '15/03/2024', timeField: '10:30:00' });
        expect(echoDate.ok).toBe(false);
    });

    // The visible text field is wired to the value that is posted (it was not: what a user typed was lost silently).
    test('a date typed in the visible text field is what gets posted, and the server reads it', async ({ page }) => {
        const visible = dateTextInput(page, 'tsField');
        await visible.fill('2024-05-02 14:45:00');
        await visible.blur();
        const posted = await submitDatesForm(page);
        expect(posted.tsField).toBe('2024-05-02 14:45:00');
        const echo = await readEcho(page, { tsField: posted.tsField, dateField: posted.dateField, timeField: posted.timeField });
        expect(echo.epoch).toBe(wallClockToEpoch('2024-05-02 14:45:00', 'Europe/Paris'));
    });

    test('a text that is not in the OFBiz format is not posted: the field goes back to its last valid value', async ({ page }) => {
        const visible = dateTextInput(page, 'dateField');
        await visible.fill('15/03/2024');
        await visible.blur();
        await expect(visible).toHaveValue('2024-03-15');
        const posted = await submitDatesForm(page);
        expect(posted.dateField).toBe('2024-03-15');
    });

    test('an emptied date field posts an empty value', async ({ page }) => {
        const visible = dateTextInput(page, 'dateField');
        await visible.fill('');
        await visible.blur();
        const posted = await submitDatesForm(page);
        expect(posted.dateField).toBe('');
    });
});

/*
 * The date-range-picker goes through moment, i.e. through a Date of the BROWSER time zone. An hour that does not exist
 * in the time zone of the browser (summer time change) is therefore moved forward by the browser before the post,
 * whatever the time zone of the user: the wall clock the user typed is not what gets posted.
 */
async function pasteInto(page, name, text) {
    await page.locator(`input[name="${name}_i18n"]`).evaluate((el, value) => {
        const data = new DataTransfer();
        data.setData('text/plain', value);
        el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
    }, text);
}

for (const [label, browser, mustKeep] of [
    ['browser in UTC (no summer time)', { locale: 'en-US', timezoneId: 'UTC' }, true],
    ['browser in Europe/Paris', { locale: 'fr-FR', timezoneId: 'Europe/Paris' }, false],
]) {
    test.describe(`date-range-picker with an hour that does not exist in the browser time zone: ${label}`, () => {
        test.use(browser);

        test(mustKeep ? 'the wall clock typed is the one posted' : 'the wall clock typed is the one posted (KNOWN DEFECT)', async ({ page }) => {
            test.fail(!mustKeep, 'moment moves 02:30 to 03:30 on 2024-03-31 in the browser time zone');
            await setSession(page, { locale: 'en_US', timeZone: 'UTC' });
            await page.goto(GALLERY_PATH);
            await expect(page.locator('#gallery-dates')).toBeVisible();
            await page.waitForLoadState('networkidle');
            await pasteInto(page, 'drpSingleTime', '31/03/2024 02:30:00');
            const posted = await submitDatesForm(page);
            expect(posted.drpSingleTime).toBe('2024-03-31 02:30:00');
        });
    });
}
