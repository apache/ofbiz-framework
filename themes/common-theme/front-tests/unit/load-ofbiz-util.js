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
 * Loads the *real* OfbizUtil.js the way a browser does: jQuery, jQuery UI and DOMPurify first, then the script itself,
 * evaluated in the global scope so that its top-level functions become globals (window.ajaxUpdateAreas...).
 * The libraries come from the common-theme node_modules (run `./gradlew npmInstall` first), so the tests exercise
 * exactly what the theme serves.
 */
import { createRequire } from 'node:module';
import { readFileSync, existsSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
export const THEME_JS = resolve(HERE, '..', '..', 'webapp', 'common-theme', 'js');
const require = createRequire(resolve(THEME_JS, 'package.json'));

let loaded = false;

export async function loadOfbizUtil() {
    if (loaded) return globalThis;
    if (!existsSync(resolve(THEME_JS, 'node_modules', 'jquery'))) {
        throw new Error('common-theme node_modules missing: run ./gradlew npmInstall first');
    }
    const jQuery = require('jquery');
    globalThis.jQuery = globalThis.$ = window.jQuery = window.$ = jQuery;
    require('jquery-ui-dist/jquery-ui.js');
    const createDOMPurify = require('dompurify');
    globalThis.DOMPurify = window.DOMPurify = createDOMPurify.sanitize ? createDOMPurify : createDOMPurify(window);

    // Indirect eval: global scope, so `function foo() {}` and `var bar` become properties of globalThis.
    // OfbizDates.js is loaded before OfbizUtil.js, as Theme.xml does.
    (0, eval)(readFileSync(resolve(THEME_JS, 'util', 'OfbizDates.js'), 'utf8'));
    (0, eval)(readFileSync(resolve(THEME_JS, 'util', 'OfbizUtil.js'), 'utf8'));
    // Let the jQuery ready handlers registered by OfbizUtil.js run: ours is queued after theirs, so when it fires
    // initializeEvents() / bindObservers("body") have run.
    await new Promise((resolve) => jQuery(resolve));
    loaded = true;
    return globalThis;
}
