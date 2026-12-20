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
 * Characterization tests for OfbizUtil.js: they pin the behaviour of the pure / DOM-only helpers as it is TODAY, so
 * that the refactoring (registry, native widgets, Awesome Notifications...) can prove it did not change it.
 * When a test fails after a deliberate behaviour change, update the expectation in the same commit and say why.
 */
import { describe, it, expect, beforeAll, beforeEach, vi } from 'vitest';
import { loadOfbizUtil } from './load-ofbiz-util.js';

beforeAll(async () => {
    await loadOfbizUtil();
});

beforeEach(() => {
    document.body.innerHTML = '';
});

describe('replaceQueryParam', () => {
    it('replaces the current parameter when present', () => {
        expect(replaceQueryParam('/x?a=1&screenlet_collapsed=false', 'screenlet_collapsed=false', 'screenlet_collapsed=true'))
            .toBe('/x?a=1&screenlet_collapsed=true');
    });
    it('appends with ? when the URL has no query string', () => {
        expect(replaceQueryParam('/x', 'p=1', 'p=2')).toBe('/x?p=2');
    });
    it('appends with & when the URL already has a query string', () => {
        expect(replaceQueryParam('/x?a=1', 'p=1', 'p=2')).toBe('/x?a=1&p=2');
    });
    it('inserts before a trailing #', () => {
        expect(replaceQueryParam('/x?a=1#', 'p=1', 'p=2')).toBe('/x?a=1&p=2#');
    });
});

describe('ajaxUpdateAreas', () => {
    let calls;
    beforeEach(() => {
        calls = [];
        globalThis.ajaxUpdateArea = vi.fn((...args) => calls.push(args));
    });

    it('splits the CSV into (areaId, target, params) triplets', () => {
        ajaxUpdateAreas('a1,t1,p=1&q=2,a2,t2,r=3');
        expect(calls).toEqual([['a1', 't1', 'p=1&q=2'], ['a2', 't2', 'r=3']]);
    });
    it('does not split on commas inside {...}', () => {
        ajaxUpdateAreas('a1,t1,p={b,c,d}&q=e');
        expect(calls).toEqual([['a1', 't1', 'p={b,c,d}&q=e']]);
    });
    it('strips ? and # from the parameters', () => {
        ajaxUpdateAreas('a1,t1,?p=1#');
        expect(calls).toEqual([['a1', 't1', 'p=1']]);
    });
    it('ignores a trailing incomplete triplet', () => {
        ajaxUpdateAreas('a1,t1,p=1,a2,t2');
        expect(calls).toEqual([['a1', 't1', 'p=1']]);
    });
});

describe('serializeFormFromParameters', () => {
    it('replaces the _FORM_NAME_ marker with the serialized form', () => {
        document.body.innerHTML = '<form name="f1"><input name="x" value="1"/><input name="y" value="a b"/></form>';
        const out = serializeFormFromParameters('_FORM_NAME_=f1_AS_PARAM_&extra=z');
        // jQuery 4 serializes a space as %20 (jQuery 3 used +): pinned on purpose
        expect(out).toBe('x=1&y=a%20b&extra=z');
    });
});

describe('wait spinner ids', () => {
    it('uses the generic spinner without an id', () => {
        expect(resolveWaitSpinnerId(undefined)).toBe('wait-spinner');
    });
    it('uses a per-area spinner with an id', () => {
        expect(resolveWaitSpinnerId('area1')).toBe('area1-wait-spinner');
    });
});

describe('message detection', () => {
    it('detects error messages', () => {
        expect(containsErrorMessages({ _ERROR_MESSAGE_: 'x' })).toBe(true);
        expect(containsErrorMessages({ _ERROR_MESSAGE_LIST_: ['x'] })).toBe(true);
        expect(containsErrorMessages({})).toBe(false);
    });
    it('detects event messages', () => {
        expect(containsEventMessage({ _EVENT_MESSAGE_: 'x' })).toBe(true);
        expect(containsEventMessage({ _EVENT_MESSAGE_LIST_: ['x'] })).toBe(true);
        expect(containsEventMessage({})).toBe(false);
    });
});

describe('displayErrorMessages / displayEventMessage (what the toast layer receives)', () => {
    beforeEach(() => {
        document.body.innerHTML = '<div id="content-main-section"></div>';
        globalThis.showjGrowl = vi.fn();
    });

    it('creates #content-messages before the main section and flags it as an error', () => {
        displayErrorMessages({ _ERROR_MESSAGE_: 'boom' });
        const box = document.getElementById('content-messages');
        expect(box).not.toBeNull();
        expect(box.nextElementSibling.id).toBe('content-main-section');
        expect(box.classList.contains('errorMessage')).toBe(true);
        expect(box.innerHTML).toBe('boom');
        expect(showjGrowl).toHaveBeenCalledTimes(1);
    });
    it('concatenates the list and the single message with a space', () => {
        displayErrorMessages({ _ERROR_MESSAGE_LIST_: 'L', _ERROR_MESSAGE_: 'M' });
        expect(document.getElementById('content-messages').innerHTML).toBe('L M');
    });
    it('flags event messages with eventMessage', () => {
        displayEventMessage({ _EVENT_MESSAGE_: 'done' });
        const box = document.getElementById('content-messages');
        expect(box.classList.contains('eventMessage')).toBe(true);
        expect(box.innerHTML).toBe('done');
        expect(showjGrowl).toHaveBeenCalledTimes(1);
    });
});

describe('getForm / getFormFields', () => {
    it('finds the closest form', () => {
        document.body.innerHTML = '<form id="f"><div><input id="i"/></div></form>';
        expect(getForm(document.getElementById('i')).attr('id')).toBe('f');
    });
    it('resolves the form attribute', () => {
        document.body.innerHTML = '<form id="f"></form><input id="i" form="f"/>';
        expect(getForm(document.getElementById('i')).attr('id')).toBe('f');
    });
    it('returns the fields inside the form and those outside bound by form="id"', () => {
        document.body.innerHTML = '<form id="f"><input id="in"/></form><input id="out" form="f"/><input id="other"/>';
        const ids = getFormFields(document.getElementById('f')).map((_, e) => e.id).get().sort();
        expect(ids).toEqual(['in', 'out']);
    });
});

describe('highlightRow', () => {
    beforeEach(() => {
        document.body.innerHTML = '<table><tr id="r1" class=""><td></td></tr><tr id="r2" class="alternate-row"></tr></table>';
    });
    it('selects / unselects a plain row', () => {
        highlightRow({ checked: true }, 'r1');
        expect(document.getElementById('r1').className).toBe('selected');
        highlightRow({ checked: false }, 'r1');
        expect(document.getElementById('r1').className).toBe('');
    });
    it('selects / unselects an alternate row', () => {
        highlightRow({ checked: true }, 'r2');
        expect(document.getElementById('r2').className).toBe('alternate-rowSelected');
        highlightRow({ checked: false }, 'r2');
        expect(document.getElementById('r2').className).toBe('alternate-row');
    });
});

describe('setLookDescription', () => {
    beforeEach(() => {
        document.body.innerHTML = '<div class="field-lookup"><input id="f1"/></div>';
    });
    it('does nothing without a text field id or a description', () => {
        setLookDescription('', 'x', '', 'form', true);
        setLookDescription('f1', '', '', 'form', true);
        expect(document.querySelector('.tooltip')).toBeNull();
    });
    it('creates the tooltip span after the input, stripping the " [id]" suffix', () => {
        setLookDescription('f1', 'Some name [10000]', 'searchValueFieldName=x', 'form', true);
        const tip = document.getElementById('f1_lookupDescription');
        expect(tip).not.toBeNull();
        expect(tip.className).toBe('tooltip');
        expect(tip.innerHTML).toBe('Some name');
    });
    it('reuses an existing tooltip element', () => {
        setLookDescription('f1', 'A [1]', 'searchValueFieldName=x', 'form', true);
        setLookDescription('f1', 'B [2]', 'searchValueFieldName=x', 'form', true);
        expect(document.querySelectorAll('#f1_lookupDescription').length).toBe(1);
        expect(document.getElementById('f1_lookupDescription').innerHTML).toBe('B');
    });
});

describe('submitPagination', () => {
    it('lets an anchor navigate to the pagination URL', () => {
        const a = { tagName: 'A', getAttribute: () => null, href: '' };
        expect(submitPagination(a, '/list?VIEW_INDEX=2')).toBe(true);
        expect(a.href).toBe('/list?VIEW_INDEX=2');
    });
    it('turns a very long URL into a POST form', () => {
        const submit = vi.spyOn(HTMLFormElement.prototype, 'submit').mockImplementation(() => {});
        const long = '/list?' + Array.from({ length: 400 }, (_, i) => `p${i}=value${i}`).join('&');
        expect(long.length).toBeGreaterThan(2000);
        const result = submitPagination({ tagName: 'A', getAttribute: () => null }, long);
        expect(result).toBe(false);
        expect(submit).toHaveBeenCalledTimes(1);
        const form = document.body.querySelector('form');
        expect(form.getAttribute('method')).toBe('post');
        expect(form.getAttribute('action')).toBe('/list');
        expect(form.querySelectorAll('input[type=hidden]').length).toBe(400);
        submit.mockRestore();
    });
});

describe('confirm links (data-confirm-message)', () => {
    it('prevents the default action when the user cancels', () => {
        document.body.innerHTML = '<a id="l" href="#x" data-confirm-message="Sure?">go</a>';
        globalThis.confirm = vi.fn(() => false);
        const ev = $.Event('click');
        $('#l').trigger(ev);
        expect(confirm).toHaveBeenCalledWith('Sure?');
        expect(ev.isDefaultPrevented()).toBe(true);
    });
    it('lets the action through when the user confirms', () => {
        document.body.innerHTML = '<a id="l" href="#x" data-confirm-message="Sure?">go</a>';
        globalThis.confirm = vi.fn(() => true);
        const ev = $.Event('click');
        $('#l').trigger(ev);
        expect(ev.isDefaultPrevented()).toBe(false);
    });
});

describe('row submission (formdata filter)', () => {
    function submittedNames(entries) {
        const fd = new FormData();
        entries.forEach(([k, v]) => fd.append(k, v));
        const ev = new Event('formdata');
        ev.formData = fd;
        document.dispatchEvent(ev);
        return [...fd.keys()];
    }
    it('leaves a normal form untouched', () => {
        expect(submittedNames([['a_o_0', '1'], ['a_o_1', '2']])).toEqual(['a_o_0', 'a_o_1']);
    });
    it('drops the rows that are not selected when _useRowSubmit=Y', () => {
        const names = submittedNames([
            ['_useRowSubmit', 'Y'], ['_rowSubmit_o_1', 'Y'],
            ['qty_o_0', '5'], ['qty_o_1', '6'], ['qty_o_2', '7'],
            ['global', 'keep'],
        ]);
        expect(names.sort()).toEqual(['_rowSubmit_o_1', '_useRowSubmit', 'global', 'qty_o_1'].sort());
    });
    it('keeps everything when no row is selected', () => {
        const names = submittedNames([['_useRowSubmit', 'Y'], ['qty_o_0', '5'], ['qty_o_1', '6']]);
        expect(names.sort()).toEqual(['_useRowSubmit', 'qty_o_0', 'qty_o_1']);
    });
});

describe('other-field dropdown helpers (combobox.js protocol)', () => {
    it('is exposed as globals after OfbizUtil.js loads (public API check)', () => {
        // The public surface the applications / plugins rely on (see the panorama, §7.2 and §9.4).
        const api = [
            'ajaxUpdateArea', 'ajaxUpdateAreas', 'ajaxSubmitFormUpdateAreas', 'showErrorAlert', 'highlightRow',
            'highlightAllRows', 'popUp', 'doGetViaParent', 'doPostViaParent', 'changeObjectVisibility',
            'removeSelected', 'expandAll', 'submitFormDisableSubmits', 'toggleScreenlet', 'toggleCollapsiblePanel',
            'getJSONuiLabels', 'getJSONuiLabel', 'importLibrary', 'initDateTimePicker', 'bindObservers',
            'submitPagination', 'setLookDescription', 'confirmActionLink', 'confirmActionFormLink',
            'setUserLayoutPreferences', 'waitSpinnerShow', 'waitSpinnerHide', 'sendJWT',
        ];
        const missing = api.filter((name) => typeof globalThis[name] !== 'function');
        expect(missing).toEqual([]);
    });
});
