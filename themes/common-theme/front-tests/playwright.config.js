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

import { defineConfig } from '@playwright/test';

/*
 * Front-end e2e against a running OFBiz (default https://localhost:8443, admin/ofbiz, demo data loaded).
 *
 *   OFBIZ_URL     base URL of the server                      (default https://localhost:8443)
 *   OFBIZ_USER    login                                       (default admin)
 *   OFBIZ_PASS    password                                    (default ofbiz)
 *   OFBIZ_VIDEO   set (to 1) to record a video of every test, in e2e-results/<test>/video.webm
 *   OFBIZ_SLOWMO  milliseconds to wait between two actions (250 makes a video easy to follow), default 0
 *   OFBIZ_THEMES  comma separated visual theme ids to run     (default HELVETICUS_EMERALD)
 *                 e.g. FLAT_GREY,BLUELIGHT,HELVETICUS_EMERALD,TOMAHAWK,RAINBOWSTONE_SAPHIR
 *                 COMMON is the bare base theme (no stylesheet of its own): fine for the smoke test, but
 *                 modals and popups are not usable there, so the interaction tests are not meant for it.
 *
 * The visual theme is a user preference: tests run one theme after the other (workers: 1) and set the preference
 * of the test user before each project.
 */
const themes = (process.env.OFBIZ_THEMES || 'HELVETICUS_EMERALD').split(',').map((t) => t.trim()).filter(Boolean);

export default defineConfig({
    testDir: 'e2e',
    workers: 1,
    fullyParallel: false,
    timeout: 60_000,
    expect: { timeout: 10_000 },
    reporter: [['list'], ['html', { open: 'never', outputFolder: 'e2e-report' }]],
    outputDir: 'e2e-results',
    use: {
        baseURL: process.env.OFBIZ_URL || 'https://localhost:8443',
        ignoreHTTPSErrors: true,
        actionTimeout: 15_000,
        navigationTimeout: 30_000,
        trace: 'retain-on-failure',
        screenshot: 'only-on-failure',
        video: process.env.OFBIZ_VIDEO ? { mode: 'on', size: { width: 1280, height: 900 } } : 'off',
        launchOptions: { slowMo: Number(process.env.OFBIZ_SLOWMO || 0) },
        viewport: { width: 1400, height: 1000 },
        locale: 'en-US',
    },
    projects: themes.map((theme) => ({
        name: theme,
        use: { theme },
        // visual snapshots are stored per theme
        snapshotPathTemplate: '{testDir}/__screenshots__/{projectName}/{testFilePath}/{arg}{ext}',
    })),
});
