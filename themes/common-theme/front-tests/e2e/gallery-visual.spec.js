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
import { GALLERY_PATH, modal, drawer, toast } from './selectors.js';

/*
 * Visual non-regression of the widgets, per theme (the project name is the theme).
 *
 *   npm run e2e:baseline   take (or refresh) the reference screenshots, from the code you consider correct (trunk)
 *   npm run e2e            compare against them
 *
 * Reference images are NOT committed (they are large and depend on the browser build and fonts): take them on trunk,
 * on the machine that will run the comparison, before starting a change. In CI the baseline is taken from the base
 * branch in the same job.
 * Only the screenlets of the gallery are captured (not the page chrome, which shows the time), plus the interactive
 * states that depend the most on the jQuery UI stylesheet: calendar, modal, drawer, notification.
 */

const SHOT = { animations: 'disabled', caret: 'hide', maxDiffPixelRatio: 0.01 };

test.beforeEach(async ({ page }) => {
    await page.goto(GALLERY_PATH);
    await expect(page.locator('#gallery-dates')).toBeVisible();
    await page.waitForLoadState('networkidle');
    // fonts must be settled, and nothing focused (focus rings differ)
    await page.evaluate(() => document.fonts.ready);
    await page.evaluate(() => document.activeElement && document.activeElement.blur());
});

for (const id of ['gallery-dates', 'gallery-inputs', 'gallery-selects', 'gallery-groups', 'gallery-multi', 'gallery-inplace',
    'gallery-screenlet-collapsible', 'gallery-ajax']) {
    test(`section ${id}`, async ({ page }) => {
        await expect(page.locator(`#${id}`)).toHaveScreenshot(`${id}.png`, SHOT);
    });
}

test('state: calendar open', async ({ page }) => {
    await page.locator('input[name="dateField"]').locator('xpath=following-sibling::button[contains(@class,"ui-datepicker-trigger")]').click();
    await expect(page.locator('#ui-datepicker-div')).toBeVisible();
    await expect(page.locator('#ui-datepicker-div')).toHaveScreenshot('calendar.png', SHOT);
});

test('state: modal open', async ({ page }) => {
    await page.getByRole('link', { name: 'Open modal' }).click();
    await expect(modal(page)).toBeVisible();
    await page.waitForLoadState('networkidle');
    await expect(modal(page)).toHaveScreenshot('modal.png', SHOT);
});

test('state: drawer open', async ({ page }) => {
    await page.getByRole('link', { name: 'Open drawer' }).click();
    await expect(drawer(page)).toBeVisible();
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(400); // slide-in transition
    await expect(drawer(page)).toHaveScreenshot('drawer.png', SHOT);
});

test('state: error notification', async ({ page }) => {
    await page.goto(`${GALLERY_PATH}?galleryMessages=error`);
    await expect(toast(page).filter({ hasText: 'Gallery: error message on page load' })).toBeVisible();
    await expect(toast(page).filter({ hasText: 'Gallery: error message on page load' })).toHaveScreenshot('toast-error.png', SHOT);
});
