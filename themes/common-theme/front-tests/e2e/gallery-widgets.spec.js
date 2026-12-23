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
import {
    GALLERY_PATH, toast, modal, drawer, isDatePickerInitialized, pickDay, lookupButton, suggestions, dateTextInput,
    fieldGroupToggle, screenletToggle,
} from './selectors.js';

/*
 * Behaviour of every widget of the gallery. These tests describe WHAT a user can do, not which library does it:
 * everything implementation specific lives in selectors.js. Known deviations of the current code are written down
 * as such (test.fail / comments) so that fixing them is noticed.
 */

test.beforeEach(async ({ page }) => {
    await page.goto(GALLERY_PATH);
    await expect(page.locator('#gallery-dates')).toBeVisible();
    await page.waitForLoadState('networkidle');
});

function postedForm(page, urlPart) {
    // exact request name: the periodically refreshed container also POSTs to WebtoolsWidgetGalleryTick
    return page.waitForRequest((req) => req.method() === 'POST' && new URL(req.url()).pathname.endsWith(`/${urlPart}`));
}

test.describe('dates', () => {
    test('default values reach the server in the format OFBiz expects', async ({ page }) => {
        const req = postedForm(page, 'WebtoolsWidgetGallery');
        await page.locator('#WidgetGalleryDates_submitButton').click();
        const params = new URLSearchParams((await req).postData());
        expect(params.get('tsField')).toMatch(/^2024-03-15 10:30:00(\.\d+)?$/);
        expect(params.get('tsField_c_compositeType')).toBe('Timestamp');
        expect(params.get('dateField')).toBe('2024-03-15');
        expect(params.get('timeField')).toBe('10:30:00');
        expect(params.get('ddField_c_date')).toBe('2024-03-15');
        expect(params.get('ddField_c_hour')).toBe('10');
        expect(params.get('drpSingle')).toBe('2024-03-15');
    });

    test('a date picked in the calendar is what gets submitted', async ({ page }) => {
        await pickDay(page, 'dateField', 20);
        await expect(page.locator('input[name="dateField"]')).toHaveValue('2024-03-20');
        const req = postedForm(page, 'WebtoolsWidgetGallery');
        await page.locator('#WidgetGalleryDates_submitButton').click();
        expect(new URLSearchParams((await req).postData()).get('dateField')).toBe('2024-03-20');
    });

    // A search field is one text input in the markup: the page gives it a visible twin (id + _i18n) that shows the date in
    // the language of the session, and posts the OFBiz format. These tests run with an English session (en_US).
    test('date-find: both operator selects and values are submitted, the date is typed in the language of the session', async ({ page }) => {
        const visible = page.locator('input[id$="dfDateField_fld0_value_i18n"]');
        await visible.fill('03/10/2024');
        await visible.blur();
        const req = postedForm(page, 'WebtoolsWidgetGallery');
        await page.locator('#WidgetGalleryDates_submitButton').click();
        const params = new URLSearchParams((await req).postData());
        expect(params.get('dfDateField_fld0_value')).toBe('2024-03-10');
        expect(params.get('dfDateField_fld0_op')).toBeTruthy();
        expect(params.get('dfDateField_fld1_op')).toBeTruthy();
        expect(params.has('dfDateField_fld0_value_i18n')).toBe(false); // the twin has no name: it is not posted
    });

    test('date-find: a date picked in the calendar is shown in the language of the session and posted in the OFBiz format', async ({ page }) => {
        // the field is empty: the calendar opens on the current month
        const now = new Date();
        const month = String(now.getMonth() + 1).padStart(2, '0');
        await pickDay(page, 'dfDateField_fld0_value', 10);
        await expect(page.locator('input[id$="dfDateField_fld0_value_i18n"]')).toHaveValue(`${month}/10/${now.getFullYear()}`);
        await expect(page.locator('input[name="dfDateField_fld0_value"]')).toHaveValue(`${now.getFullYear()}-${month}-10`);
    });

    test('date-find on a date and time takes a date alone as well as a date and a time', async ({ page }) => {
        const visible = page.locator('input[id$="dfField_fld0_value_i18n"]');
        const hidden = page.locator('input[name="dfField_fld0_value"]');
        await visible.fill('03/10/2024');
        await visible.blur();
        await expect(hidden).toHaveValue('2024-03-10');
        await expect(visible).toHaveValue('03/10/2024');
        await visible.fill('03/10/2024, 02:30:00 PM');
        await visible.blur();
        await expect(hidden).toHaveValue('2024-03-10 14:30:00');
        await expect(visible).toHaveValue('03/10/2024, 02:30:00 PM');
        await visible.fill('13/45/2024');
        await visible.blur();
        await expect(hidden).toHaveValue('2024-03-10 14:30:00'); // not a date: back to the last valid value
        await expect(visible).toHaveValue('03/10/2024, 02:30:00 PM');
    });

    test('date-range-picker (single): value and visible text are in sync', async ({ page }) => {
        await expect(page.locator('input[name="drpSingle_i18n"]')).toHaveValue('03/15/2024'); // the language of the session
        await expect(page.locator('input[name="drpSingle"]')).toHaveValue('2024-03-15');
    });

    test('every date-time field is enhanced by the date picker', async ({ page }) => {
        for (const name of ['tsField', 'dateField', 'ddField_c_date']) {
            expect(await isDatePickerInitialized(page, name), `${name} date picker`).toBe(true);
        }
    });

    // KNOWN DEVIATION: <date-time type="time"> renders a hidden input only: there is nothing a user can use.
    test('date-time type=time has a visible control', async ({ page }) => {
        test.fail(true, 'type="time" renders a hidden field without any control (legacy behaviour)');
        await expect(page.locator('input[name="timeField"]')).toBeVisible();
    });
});

test.describe('notifications', () => {
    test('an error message rendered with the page is shown as a notification', async ({ page }) => {
        await page.goto(`${GALLERY_PATH}?galleryMessages=error`);
        await expect(toast(page).filter({ hasText: 'Gallery: error message on page load' })).toBeVisible();
    });

    test('an event message rendered with the page is shown as a notification', async ({ page }) => {
        await page.goto(`${GALLERY_PATH}?galleryMessages=event`);
        await expect(toast(page).filter({ hasText: 'Gallery: event message on page load' })).toBeVisible();
    });

    // KNOWN DEVIATION: Messages.ftl renders two elements with the same id "content-messages" when both messages
    // exist; showjGrowl() only handles the first one.
    test('an event message and an error message rendered together are both shown', async ({ page }) => {
        test.fail(true, 'duplicate #content-messages: only one of the two messages is displayed (legacy behaviour)');
        await page.goto(`${GALLERY_PATH}?galleryMessages=both`);
        await expect(toast(page).filter({ hasText: 'Gallery: error message on page load' })).toBeVisible();
        await expect(toast(page).filter({ hasText: 'Gallery: event message on page load' })).toBeVisible();
    });

    test('ajax form success: the event message is shown and the area is refreshed', async ({ page, diagnostics }) => {
        const areaRefresh = page.waitForRequest((r) => r.url().includes('WebtoolsWidgetGalleryArea'));
        await page.locator('#galleryAjaxOk').click();
        await expect(toast(page).filter({ hasText: 'Gallery: ajax success message' })).toBeVisible();
        await areaRefresh;
        expectCleanDiagnostics(diagnostics);
    });

    test('ajax form error: the error message is shown', async ({ page }) => {
        await page.locator('#galleryAjaxError').click();
        await expect(toast(page).filter({ hasText: 'Returning Error' })).toBeVisible();
    });
});

test.describe('ajax areas: widgets are initialised after a DOM update', () => {
    test('ajaxUpdateArea re-initialises the date picker of the new content', async ({ page }) => {
        const refreshed = page.waitForResponse((r) => r.url().includes('WebtoolsWidgetGalleryArea'));
        await page.locator('#galleryRefreshLink').locator('xpath=../a | ../..//a').first().click();
        await refreshed;
        await expect.poll(() => isDatePickerInitialized(page, 'areaTimestamp')).toBe(true);
    });

    test('ajaxSubmitFormUpdateAreas re-initialises the date picker of the new content', async ({ page }) => {
        await page.locator('#galleryAjaxOk').click();
        await expect(toast(page).filter({ hasText: 'Gallery: ajax success message' })).toBeVisible();
        await expect.poll(() => isDatePickerInitialized(page, 'areaTimestamp')).toBe(true);
    });
});

test.describe('HTML that the page itself did not load through the helpers', () => {
    // an application that fills an area with its own ajax call, or a script: the widgets are initialised all the same
    test('a date field added to the page gets its date picker', async ({ page }) => {
        await page.evaluate(() => {
            const area = document.createElement('div');
            area.id = 'observed-area';
            area.innerHTML = '<span class="view-calendar"><input type="text" name="obsDate_i18n" id="obsDate_i18n" value="2024-03-15">'
                + '<input type="hidden" name="obsDate" id="obsDate" class="date-time-picker" data-shortdate="true" value="2024-03-15"></span>';
            document.querySelector('#gallery-ajax-area').appendChild(area);
        });
        await expect.poll(() => isDatePickerInitialized(page, 'obsDate')).toBe(true);
        await expect(dateTextInput(page, 'obsDate')).toHaveValue('03/15/2024'); // shown in the language of the session
    });
});

test.describe('modal and drawer', () => {
    test('the modal link opens a dialog whose widgets are initialised, Escape closes it', async ({ page }) => {
        await page.getByRole('link', { name: 'Open modal' }).click();
        await expect(modal(page)).toBeVisible();
        await expect(modal(page).locator('input[name="areaTimestamp_i18n"]')).toBeVisible();
        await expect.poll(() => modal(page).locator('input[name="areaTimestamp"]').evaluate((el) => el.classList.contains('hasDatepicker'))).toBe(true);
        await page.keyboard.press('Escape');
        await expect(modal(page)).toHaveCount(0);
    });

    test('the drawer link opens the side drawer with the content', async ({ page }) => {
        await page.getByRole('link', { name: 'Open drawer' }).click();
        await expect(drawer(page)).toBeVisible();
        await expect(drawer(page).locator('input[name="areaTimestamp_i18n"]')).toBeVisible();
        await expect.poll(() => drawer(page).locator('input[name="areaTimestamp"]').evaluate((el) => el.classList.contains('hasDatepicker'))).toBe(true);
    });

    test('Escape closes the drawer', async ({ page }) => {
        await page.getByRole('link', { name: 'Open drawer' }).click();
        await expect(drawer(page)).toBeVisible();
        await page.keyboard.press('Escape');
        await expect(drawer(page)).toHaveCount(0);
    });
});

test.describe('periodic refresh', () => {
    test('a container with auto-update is refreshed periodically', async ({ page }) => {
        const area = page.locator('#gallery-periodic-area');
        await expect(area).toContainText('Gallery: refreshed at', { timeout: 10_000 });
        const first = await area.innerText();
        await expect.poll(() => area.innerText(), { timeout: 10_000 }).not.toBe(first);
    });
});

test.describe('theme options', () => {
    // helveticus used to replace setLookDescription by a copy of it that adds a paragraph: it is an option of OfbizUI now
    test('the description of a lookup is shown in a paragraph in helveticus only', async ({ page, theme }) => {
        const formatted = await page.evaluate(() => OfbizUI.options.formatLookupDescription('Some Company'));
        expect(formatted).toBe(theme === 'HELVETICUS_EMERALD' ? '<p>Some Company</p>' : 'Some Company');
    });
});

test.describe('lookups and autocompletion', () => {
    test('lookup (layer): search in the dialog and pick a result', async ({ page }) => {
        await lookupButton(page, 'userLoginId').click();
        await expect(modal(page)).toBeVisible();
        await modal(page).locator('input[type=text]').first().fill('admin');
        await modal(page).getByRole('button', { name: 'Find' }).click();
        await modal(page).getByRole('link', { name: 'admin', exact: true }).first().click();
        await expect(page.locator('form[name="WidgetGallerySelects"] input[name="userLoginId"]')).toHaveValue('admin');
        await expect(modal(page)).toHaveCount(0);
    });

    test('lookup (window): the popup returns the picked value', async ({ page, context }) => {
        const popupPromise = context.waitForEvent('page');
        await lookupButton(page, 'lookupWindow').click();
        const popup = await popupPromise;
        await popup.waitForLoadState('domcontentloaded');
        await popup.locator('input[type=text]').first().fill('admin');
        await popup.getByRole('button', { name: 'Find' }).click();
        await popup.getByRole('link', { name: 'admin', exact: true }).first().click();
        await expect(page.locator('input[name="lookupWindow"]')).toHaveValue('admin');
    });

    // The ajax autocompleter of a lookup (data-lookup-ajax-enabled) cannot be exercised here: LookupUserLogin does not
    // map the `term` parameter, it answers "No Records Found" to any search. It is covered by the applications smoke
    // tests (party lookup), see the plan.

    test('drop-down with auto-complete filters the options and selects one', async ({ page }) => {
        const input = page.locator('#WidgetGallerySelects_dropDownAuto').locator('xpath=following-sibling::input[1]');
        await input.fill(''); // the combobox starts with the label of the selected option
        await input.pressSequentially('Ger', { delay: 50 });
        await suggestions(page).filter({ hasText: 'Germany' }).first().click();
        await expect(page.locator('#WidgetGallerySelects_dropDownAuto')).toHaveValue('DE');
    });

    test('drop-down with an "other" choice reveals a text input', async ({ page }) => {
        const other = page.locator('input[name="dropDownOther_OTHER"]');
        await expect(other).not.toBeVisible();
        await page.locator('#WidgetGallerySelects_dropDownOther').selectOption('_OTHER_');
        await expect(other).toBeVisible();
        await expect(other).toBeEnabled();
    });

    test('multiple select is enhanced and several values can be picked', async ({ page }) => {
        await expect(page.locator('.select2-container').first()).toBeVisible();
        await page.locator('.select2-container').first().click();
        await page.getByRole('option', { name: 'Red' }).click();
        await page.locator('.select2-container').first().click();
        await page.getByRole('option', { name: 'Blue' }).click();
        const values = await page.locator('#WidgetGallerySelects_multiSelect').evaluate((el) => [...el.selectedOptions].map((o) => o.value));
        expect(values.sort()).toEqual(['BLUE', 'RED']);
    });
});

test.describe('text inputs', () => {
    test('mask formats what is typed', async ({ page }) => {
        const input = page.locator('input[name="maskField"]');
        await expect(input).toHaveValue('(555) 123-4567');
        await input.fill('');
        await input.pressSequentially('9876543210', { delay: 20 });
        await expect(input).toHaveValue('(987) 654-3210');
    });

    test('pattern is enforced by the browser', async ({ page }) => {
        const input = page.locator('input[name="patternField"]');
        await input.fill('abc');
        expect(await input.evaluate((el) => el.validity.patternMismatch)).toBe(true);
        await input.fill('XYZ99');
        expect(await input.evaluate((el) => el.validity.valid)).toBe(true);
    });

    test('rich text editor is shown with its content and writes back to the textarea', async ({ page }) => {
        const editor = page.locator('.trumbowyg-editor').first();
        await expect(editor).toContainText('Gallery rich text');
        await editor.click();
        await editor.pressSequentially(' more', { delay: 20 });
        await page.locator('input[name="requiredField"]').click(); // blur
        await expect(page.locator('textarea[name="richText"]')).toHaveValue(/more/);
    });
});

test.describe('collapsible panels, confirmation, multi rows, in-place editing', () => {
    test('field group collapses and expands', async ({ page }) => {
        const body = page.locator('#gallery-group_body');
        await expect(body).toBeVisible();
        await fieldGroupToggle(page, 'gallery-group').click();
        await expect(body).toBeHidden();
        await fieldGroupToggle(page, 'gallery-group').click();
        await expect(body).toBeVisible();
    });

    test('screenlet collapses and expands', async ({ page }) => {
        const body = page.locator('#gallery-screenlet-collapsible_col');
        await expect(body).toBeVisible();
        await screenletToggle(page, 'gallery-screenlet-collapsible').click();
        await expect(body).toBeHidden();
        await screenletToggle(page, 'gallery-screenlet-collapsible').click();
        await expect(body).toBeVisible();
    });

    test('a link with a confirmation message does nothing when the user cancels', async ({ page }) => {
        let asked = null;
        page.once('dialog', async (d) => { asked = d.message(); await d.dismiss(); });
        const before = page.url();
        await page.locator('a[data-confirm-message]').click();
        expect(asked).toBe('Gallery: are you sure?');
        expect(page.url()).toBe(before);
    });

    test('multi form: select all checks every row, row submit only sends the selected rows', async ({ page }) => {
        await page.locator('#WidgetGalleryMulti input.selectAll').check();
        for (const i of [0, 1, 2]) await expect(page.locator(`#WidgetGalleryMulti__rowSubmit_o_${i}`)).toBeChecked();
        await page.locator('#WidgetGalleryMulti input.selectAll').uncheck();
        for (const i of [0, 1, 2]) await expect(page.locator(`#WidgetGalleryMulti__rowSubmit_o_${i}`)).not.toBeChecked();

        await page.locator('#WidgetGalleryMulti__rowSubmit_o_1').check();
        const req = postedForm(page, 'WebtoolsWidgetGallery');
        await page.locator('#WidgetGalleryMulti_submitButton').click();
        const params = new URLSearchParams((await req).postData());
        expect(params.get('_rowSubmit_o_1')).toBe('Y');
        expect(params.has('quantity_o_1')).toBe(true);
        expect(params.has('quantity_o_0')).toBe(false);
        expect(params.has('quantity_o_2')).toBe(false);
    });

    test('in-place editor: click, edit, confirm sends the new value', async ({ page }) => {
        await page.locator('#cc_galleryInPlace').click();
        const field = page.locator('.inplaceeditor-form textarea, .inplaceeditor-form input[type=text]').first();
        await expect(field).toBeVisible();
        await field.fill('New gallery value');
        const req = postedForm(page, 'WebtoolsWidgetGalleryEcho');
        await page.locator('.inplaceeditor-form').getByRole('button', { name: 'OK' }).click();
        expect(new URLSearchParams((await req).postData()).get('inPlaceName')).toBe('New gallery value');
        await expect(page.locator('#cc_galleryInPlace')).toContainText('New gallery value');
    });
});
