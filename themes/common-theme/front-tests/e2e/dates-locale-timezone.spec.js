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
import { GALLERY_PATH, pickDay, dateTextInput, toast } from './selectors.js';
import { wallClockToEpoch, setSession, resetSession } from './date-helpers.js';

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

// What the date fields show for 2024-03-15 10:30:00 (and for the 20th of March once picked in the calendar): the format of
// the OFBiz locale of the SESSION, whatever the language of the browser.
const US = { timestamp: '03/15/2024, 10:30:00 AM', date: '03/15/2024', picked: '03/20/2024', typed: '05/02/2024, 02:45:00 PM', typedOfbiz: '2024-05-02 14:45:00' };
const FR = { timestamp: '15/03/2024 10:30:00', date: '15/03/2024', picked: '20/03/2024', typed: '02/05/2024 14:45:00', typedOfbiz: '2024-05-02 14:45:00' };
const DE = { timestamp: '15.03.2024, 10:30:00', date: '15.03.2024', picked: '20.03.2024', typed: '02.05.2024, 14:45:00', typedOfbiz: '2024-05-02 14:45:00' };
const GB = { timestamp: '15/03/2024, 10:30:00', date: '15/03/2024', picked: '20/03/2024', typed: '02/05/2024, 14:45:00', typedOfbiz: '2024-05-02 14:45:00' };

const SESSIONS_AND_BROWSERS = [
    { name: 'session en_US/UTC, browser en-US/UTC',
      session: { locale: 'en_US', timeZone: 'UTC', month: /march/i, shown: US }, browser: { locale: 'en-US', timezoneId: 'UTC' } },
    { name: 'session fr/Paris, browser fr-FR/Paris',
      session: { locale: 'fr', timeZone: 'Europe/Paris', month: /mars/i, shown: FR }, browser: { locale: 'fr-FR', timezoneId: 'Europe/Paris' } },
    { name: 'session fr/Paris, browser en-US/Los_Angeles',
      session: { locale: 'fr', timeZone: 'Europe/Paris', month: /mars/i, shown: FR }, browser: { locale: 'en-US', timezoneId: 'America/Los_Angeles' } },
    { name: 'session de/New_York, browser ja-JP/Tokyo',
      session: { locale: 'de', timeZone: 'America/New_York', month: /märz/i, shown: DE }, browser: { locale: 'ja-JP', timezoneId: 'Asia/Tokyo' } },
    { name: 'session en_GB/Kolkata (UTC+5:30), browser en-US/Auckland',
      session: { locale: 'en_GB', timeZone: 'Asia/Kolkata', month: /march/i, shown: GB }, browser: { locale: 'en-US', timezoneId: 'Pacific/Auckland' } },
    { name: 'session en_US/Tokyo, browser en-US/Paris',
      session: { locale: 'en_US', timeZone: 'Asia/Tokyo', month: /march/i, shown: US }, browser: { locale: 'en-US', timezoneId: 'Europe/Paris' } },
];

const unescapeHtml = (html) => html.replace(/&#x([0-9a-f]+);/gi, (_, hex) => String.fromCharCode(parseInt(hex, 16)));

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
            await expect(dateTextInput(page, 'dateField')).toHaveValue(combo.session.shown.picked);
            // the pick closed the calendar: open it again to read its title (before the post, which reloads the page)
            await page.locator('input[name="dateField"]').locator('xpath=following-sibling::button[contains(@class,"ui-datepicker-trigger")]').click();
            await expect(page.locator('#ui-datepicker-div .ui-datepicker-title')).toHaveText(combo.session.month);
            await page.keyboard.press('Escape');
            const posted = await submitDatesForm(page);
            expect(posted.dateField).toBe('2024-03-20');
        });

        // The date-range-picker shows the date in the language of the session too (its format used to be DD/MM/YYYY in every language).
        test('date-range-picker: shown in the language of the session, OFBiz format posted', async ({ page }) => {
            await expect(dateTextInput(page, 'drpSingle')).toHaveValue(combo.session.shown.date);
            const posted = await submitDatesForm(page);
            expect(posted.drpSingle).toBe('2024-03-15');
        });

        // The visible text is in the format of the OFBiz locale of the session, not of the language of the browser.
        // (datejs, which was meant to do that, has not been loaded since the move to npm: the OFBiz format was shown.)
        test('the visible text of a date field is in the language of the session, whatever the language of the browser', async ({ page }) => {
            await expect(dateTextInput(page, 'tsField')).toHaveValue(combo.session.shown.timestamp);
            await expect(dateTextInput(page, 'dateField')).toHaveValue(combo.session.shown.date);
            await expect(page.locator('input[name="tsField"]')).toHaveValue(/^2024-03-15 10:30:00(\.000)?$/);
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
    test('a date typed in the format of the language is what gets posted, and the server reads it', async ({ page }) => {
        const visible = dateTextInput(page, 'tsField');
        await visible.fill(FR.typed);
        await visible.blur();
        await expect(visible).toHaveValue(FR.typed);
        const posted = await submitDatesForm(page);
        expect(posted.tsField).toBe(FR.typedOfbiz);
        const echo = await readEcho(page, { tsField: posted.tsField, dateField: posted.dateField, timeField: posted.timeField });
        expect(echo.epoch).toBe(wallClockToEpoch(FR.typedOfbiz, 'Europe/Paris'));
    });

    test('the OFBiz format typed is accepted and shown in the format of the language', async ({ page }) => {
        const visible = dateTextInput(page, 'dateField');
        await visible.fill('2024-05-02');
        await visible.blur();
        await expect(visible).toHaveValue('02/05/2024');
        expect((await submitDatesForm(page)).dateField).toBe('2024-05-02');
    });

    test('a text that is not a real date is not posted: the field goes back to its last valid value', async ({ page }) => {
        const visible = dateTextInput(page, 'dateField');
        for (const text of ['31/04/2024', '99/99/2024', 'tomorrow', '03/15/2024']) {
            await visible.fill(text);
            await visible.blur();
            await expect(visible, text).toHaveValue(FR.date);
        }
        expect((await submitDatesForm(page)).dateField).toBe('2024-03-15');
    });

    test('an emptied date field posts an empty value', async ({ page }) => {
        const visible = dateTextInput(page, 'dateField');
        await visible.fill('');
        await visible.blur();
        const posted = await submitDatesForm(page);
        expect(posted.dateField).toBe('');
    });

    test('a search field (date-find) is typed in the language of the session and posts the OFBiz format', async ({ page }) => {
        const dateOnly = page.locator('input[id$="dfDateField_fld0_value_i18n"]');
        await dateOnly.fill('10/03/2024');
        await dateOnly.blur();
        const timestamp = page.locator('input[id$="dfField_fld0_value_i18n"]');
        await timestamp.fill('10/03/2024 14:30:00');
        await timestamp.blur();
        const posted = await submitDatesForm(page);
        expect(posted.dfDateField_fld0_value).toBe('2024-03-10');
        expect(posted.dfField_fld0_value).toBe('2024-03-10 14:30:00');
        const echo = await readEcho(page, { tsField: posted.dfField_fld0_value, dateField: posted.dfDateField_fld0_value, timeField: '10:30:00' });
        expect(echo.epoch).toBe(wallClockToEpoch('2024-03-10 14:30:00', 'Europe/Paris'));
    });

    test('the hours of a summer time change are not moved by the browser (the server moves them, see above)', async ({ page }) => {
        const visible = dateTextInput(page, 'tsField');
        await visible.fill('31/03/2024 02:30:00');
        await visible.blur();
        await expect(visible).toHaveValue('31/03/2024 02:30:00');
        expect((await submitDatesForm(page)).tsField).toBe('2024-03-31 02:30:00');
    });
});

/*
 * The date-range-picker draws its calendar with moment, i.e. with a Date of the BROWSER time zone, but the values it
 * posts are texts that it does not convert: an hour that does not exist in the time zone of the browser (summer time
 * change) typed or pasted in the field is posted as it was typed. (It used to be moved forward by moment.)
 */
// The calendar of the date-range-picker opens when its field gets the focus and covers the page: a click elsewhere closes it.
async function closeCalendar(page) {
    await page.locator('#gallery-dates h1, body').first().click({ position: { x: 2, y: 2 } });
}

async function pasteInto(page, name, text) {
    await page.locator(`input[name="${name}_i18n"]`).evaluate((el, value) => {
        const data = new DataTransfer();
        data.setData('text/plain', value);
        el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
    }, text);
}

for (const [label, browser] of [
    ['browser in UTC (no summer time)', { locale: 'en-US', timezoneId: 'UTC' }],
    ['browser in Europe/Paris', { locale: 'fr-FR', timezoneId: 'Europe/Paris' }],
]) {
    test.describe(`date-range-picker with an hour that does not exist in the browser time zone: ${label}`, () => {
        test.use(browser);

        test.beforeEach(async ({ page }) => {
            await setSession(page, { locale: 'fr', timeZone: 'Europe/Paris' });
            await page.goto(GALLERY_PATH);
            await expect(page.locator('#gallery-dates')).toBeVisible();
            await page.waitForLoadState('networkidle');
        });

        test('the wall clock pasted is the one posted', async ({ page }) => {
            await pasteInto(page, 'drpSingleTime', '31/03/2024 02:30:00');
            await expect(dateTextInput(page, 'drpSingleTime')).toHaveValue('31/03/2024 02:30:00');
            expect((await submitDatesForm(page)).drpSingleTime).toBe('2024-03-31 02:30:00');
        });

        test('the wall clock typed is the one posted', async ({ page }) => {
            const visible = dateTextInput(page, 'drpSingleTime');
            await visible.fill('31/03/2024 02:30:00');
            await visible.blur();
            await closeCalendar(page);
            expect((await submitDatesForm(page)).drpSingleTime).toBe('2024-03-31 02:30:00');
        });

        test('a text that is not a date is not posted, an emptied field posts nothing', async ({ page }) => {
            const visible = dateTextInput(page, 'drpSingleTime');
            await visible.fill('31/03/2024 02:30:00');
            await visible.blur();
            await visible.fill('99/99/2024');
            await visible.blur();
            await expect(visible).toHaveValue('31/03/2024 02:30:00');
            await visible.fill('');
            await visible.blur();
            await closeCalendar(page);
            expect((await submitDatesForm(page)).drpSingleTime).toBe('');
        });
    });
}

test.describe('the check of the from date and the thru date compares the OFBiz values, not the texts that are shown', () => {
    test.beforeEach(async ({ page }) => {
        await setSession(page, { locale: 'fr', timeZone: 'Europe/Paris' });
        await page.goto(GALLERY_PATH);
        await expect(page.locator('#gallery-dates')).toBeVisible();
        await page.waitForLoadState('networkidle');
    });

    // The visible inputs hold "20/12/2024" and "05/01/2025": as texts the first is after the second, as dates it is not.
    async function check(page, from, fromShown, thru, thruShown) {
        await page.evaluate(([fromValue, fromText, thruValue, thruText]) => {
            const form = document.createElement('form');
            form.innerHTML = `<input type="text" name="fromDate_i18n" value="${fromText}"><input type="hidden" name="fromDate" value="${fromValue}">`
                + `<input type="text" name="thruDate_i18n" value="${thruText}"><input type="hidden" name="thruDate" value="${thruValue}">`;
            document.body.appendChild(form);
            window.labelObject = { CommonFromDateThruDateCheck: 'The from date is after the thru date' };
            window.checkDate();
        }, [from, fromShown, thru, thruShown]);
    }

    test('a from date before the thru date is accepted, whatever the order of the texts', async ({ page }) => {
        await check(page, '2024-12-20 00:00:00', '20/12/2024 00:00:00', '2025-01-05 00:00:00', '05/01/2025 00:00:00');
        await page.waitForTimeout(1500);
        await expect(toast(page).filter({ hasText: 'The from date is after the thru date' })).toHaveCount(0);
    });

    test('a from date after the thru date is reported, whatever the order of the texts', async ({ page }) => {
        await check(page, '2025-01-05 00:00:00', '05/01/2025 00:00:00', '2024-12-20 00:00:00', '20/12/2024 00:00:00');
        await expect(toast(page).filter({ hasText: 'The from date is after the thru date' })).toBeVisible();
    });
});
