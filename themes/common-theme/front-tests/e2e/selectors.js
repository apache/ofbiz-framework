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
 * Everything that depends on WHICH implementation renders a widget lives here, so that replacing a library
 * (jGrowl -> Awesome Notifications, jQuery UI dialog -> <dialog>, jQuery UI datepicker -> native date...) means
 * changing one line in this file and keeping the behaviour tests untouched.
 *
 * Each helper takes the Playwright `page`; the values below describe the CURRENT (legacy) implementation.
 */

export const GALLERY_PATH = '/webtools/control/WebtoolsWidgetGallery';

/** A notification (event / error message). */
export const toast = (page) => page.locator('.jGrowl-notification');

/** The modal dialog opened by `data-dialog-url` links and by lookups. */
export const modal = (page) => page.locator('.ui-dialog:visible');

/** The right-hand drawer (drawer.js). */
export const drawer = (page) => page.locator('#app-drawer.is-open');

/** True once a date field has been enhanced by the date picker library. */
export async function isDatePickerInitialized(page, hiddenInputName) {
    return page.locator(`input[name="${hiddenInputName}"]`).first().evaluate((el) => el.classList.contains('hasDatepicker'));
}

/** The visible text input of a date-time field. */
export const dateTextInput = (page, name) => page.locator(`input[name="${name}_i18n"]`);

/** The lookup trigger of a lookup field (it is appended next to the input by the lookup initialiser). */
export const lookupTrigger = (page, fieldId) => page.locator(`#${fieldId}`).locator('xpath=following-sibling::a[1]');

/**
 * Picks a day in the date picker of a date-time field, from the UI, and returns once the field reflects it.
 * Legacy implementation: the jQuery UI calendar opened by the button next to the (hidden) value input.
 * @param {string} name   name of the hidden value input (e.g. "dateField")
 * @param {number} day    day of the month to click in the month being shown
 */
export async function pickDay(page, name, day) {
    const hidden = page.locator(`input[name="${name}"]`).first();
    await hidden.locator('xpath=following-sibling::button[contains(@class,"ui-datepicker-trigger")][1]').click();
    await page.locator('#ui-datepicker-div').getByRole('link', { name: String(day), exact: true }).click();
}

/** The lookup button of a lookup field (opens the lookup dialog / window). */
export const lookupButton = (page, fieldName) =>
    page.locator(`input[name="${fieldName}"]`).locator('xpath=following-sibling::a[1]');

/** Autocomplete suggestions list (jQuery UI autocomplete). */
export const suggestions = (page) => page.locator('ul.ui-autocomplete:visible li');

/** The collapsible-panel toggle of a field group / screenlet. */
export const fieldGroupToggle = (page, groupId) => page.locator(`#${groupId} li[data-collapsible-area-id]`);
export const screenletToggle = (page, screenletId) => page.locator(`#${screenletId} .screenlet-title-bar li:not(.h3) a`);
