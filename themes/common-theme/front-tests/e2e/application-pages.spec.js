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
 * Real pages of the applications that use a heavy library which is not part of the widget gallery (jstree, ...). Each
 * test names the library and the template that loads it, so that moving the library from the template to the screen
 * (or to the theme) can be done with a test that proves the page still works.
 *
 * The session of every web application is separate: the page fixture logged in webtools, these tests log in the
 * application they visit.
 */

async function openApplicationPage(page, application, path) {
    const api = page.context().request;
    await api.get(`/${application}/control/main`);
    const login = await api.post(`/${application}/control/login`, { form: { USERNAME: process.env.OFBIZ_USER || 'admin', PASSWORD: process.env.OFBIZ_PASS || 'ofbiz' } });
    expect(login.ok(), `login in ${application}`).toBeTruthy();
    await page.goto(`/${application}/control/${path}`);
    await page.waitForLoadState('networkidle');
}

test.describe('jstree', () => {
    test('catalog: the category tree of the main page (product/template/category/CategoryTree.ftl)', async ({ page, diagnostics }) => {
        await openApplicationPage(page, 'catalog', 'main');
        await expect(page.locator('.jstree-node').first()).toBeVisible();
        expect(await page.locator('.jstree-node').count()).toBeGreaterThan(1);
        expectCleanDiagnostics(diagnostics);
    });

    test('catalog: the product store group tree (product/template/store/ProductStoreGroupTree.ftl)', async ({ page, diagnostics }) => {
        await openApplicationPage(page, 'catalog', 'EditProductStoreGroup');
        await expect(page.locator('.jstree-node').first()).toBeVisible();
        expectCleanDiagnostics(diagnostics);
    });

    test('human resources: the category tree of the main page (humanres/template/category/CategoryTree.ftl)', async ({ page, diagnostics }) => {
        await openApplicationPage(page, 'humanres', 'main');
        await expect(page.locator('.jstree-node').first()).toBeVisible();
        expectCleanDiagnostics(diagnostics);
    });

    test('content: the navigation tree (content/template/content/ContentNav.ftl)', async ({ page, diagnostics }) => {
        await openApplicationPage(page, 'content', 'navigateContent');
        await expect(page.locator('.jstree-node').first()).toBeVisible();
        expectCleanDiagnostics(diagnostics);
    });

    // NOT COVERED: content/template/website/WebSiteCMSNav.ftl (a web site with a CMS root is needed, none in the demo data)

    // KNOWN DEFECT (exists before the migration of the template): the storefront does not work with the jQuery of the
    // common theme: "Bootstrap's JavaScript requires at least jQuery v1.9.1 but less than v4.0.0", then a TypeError
    // (reading 'indexOf'). The tree is not rendered. To be fixed with the ecommerce theme (plan, section 9).
    test.fail('e-commerce: the category tree of the side panel (ecommerce/template/catalog/ProductCategories.ftl)', async ({ page }) => {
        await page.goto('/ecommerce/control/main');
        await page.waitForLoadState('networkidle');
        await expect(page.locator('.jstree-node').first()).toBeVisible();
    });
});

test.describe('portal pages', () => {
    // the columns of a portal page are sortable (drag and drop of the portlets): myportal.js makes them with jQuery UI
    test('webtools: the columns of a portal page are sortable (common-theme myportal.js, HtmlScreenMacroLibrary.ftl)', async ({ page, diagnostics }) => {
        await openApplicationPage(page, 'webtools', 'showPortalPage?portalPageId=ACC_MAIN');
        const columns = page.locator('td[id^="portalColumn_"]');
        expect(await columns.count()).toBeGreaterThan(0);
        for (let i = 0; i < await columns.count(); i++) {
            await expect(columns.nth(i)).toHaveClass(/ui-sortable/);
        }
        expectCleanDiagnostics(diagnostics);
    });
});

