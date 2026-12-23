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
 * The registry of the initialisers of the widgets (OfbizUI): registration, isolation of a failing initialiser,
 * override by a theme, re-initialisation after an injection of HTML.
 */
import { describe, it, expect, beforeAll, beforeEach, afterEach, vi } from 'vitest';
import { loadOfbizUtil } from './load-ofbiz-util.js';

beforeAll(async () => {
    await loadOfbizUtil();
});

const added = [];
function register(name, definition) {
    added.push(name);
    OfbizUI.register(name, definition);
}

beforeEach(() => {
    document.body.innerHTML = '';
});

afterEach(() => {
    added.splice(0).forEach((name) => OfbizUI.unregister(name));
    vi.restoreAllMocks();
});

describe('the initialisers of the widgets of the common theme', () => {
    it('are registered: first in the order in which they ran before the registry existed, then the ones that replace the scripts of the macros', () => {
        expect(OfbizUI.names()).toEqual([
            'select-all-initial', 'mask', 'combobox', 'other-field', 'visual-editor', 'ajax-autocompleter',
            'inplace-editor', 'lookup', 'focus-field', 'date-time-picker', 'collapsible-fieldgroup',
            'auto-update', 'ajax-submit-form', 'date-range-picker',
        ]);
    });
});

describe('OfbizUI.init', () => {
    it('calls the initialiser for every matching element below the root, with the element as `this` and as argument', () => {
        document.body.innerHTML = '<div id="root"><span class="probe" id="a"></span><p><span class="probe" id="b"></span></p></div><span class="probe" id="outside"></span>';
        const seen = [];
        register('probe', { selector: '.probe', init: function (el) { seen.push([this.id, el.id]); } });
        OfbizUI.init('#root');
        expect(seen).toEqual([['a', 'a'], ['b', 'b']]);
    });

    it('does not initialise the root itself, only what is below it (as bindObservers always did)', () => {
        document.body.innerHTML = '<div id="root" class="probe"></div>';
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        OfbizUI.init('#root');
        expect(init).not.toHaveBeenCalled();
    });

    it('accepts a selector, an element or a jQuery object, and defaults to the body', () => {
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        const forms = [() => '#root', () => document.getElementById('root'), () => jQuery('#root'), () => undefined];
        forms.forEach((form) => {
            // a fresh element each time: an element is initialised once
            document.body.innerHTML = '<div id="root"><i class="probe"></i></div>';
            OfbizUI.init(form());
        });
        expect(init).toHaveBeenCalledTimes(4);
    });

    it('runs the `run` initialisers once per call', () => {
        const run = vi.fn();
        register('once', { run });
        document.body.innerHTML = '<div id="root"><b></b><b></b></div>';
        OfbizUI.init('#root');
        expect(run).toHaveBeenCalledTimes(1);
    });

    it('isolates a failing initialiser: it is reported and the other initialisers and elements still run', () => {
        const error = vi.spyOn(console, 'error').mockImplementation(() => {});
        document.body.innerHTML = '<div id="root"><i class="boom"></i><i class="boom"></i><i class="fine"></i></div>';
        const fine = vi.fn();
        const afterBoom = vi.fn();
        register('boom', { selector: '.boom', init() { throw new Error('broken widget'); } });
        register('fine', { selector: '.fine', init: fine });
        register('after-boom', { selector: '.boom', init: afterBoom });
        OfbizUI.init('#root');
        expect(fine).toHaveBeenCalledTimes(1);
        expect(afterBoom).toHaveBeenCalledTimes(2);
        expect(error).toHaveBeenCalledTimes(2);
        expect(error.mock.calls[0][0]).toContain('"boom"');
    });

    it('isolates a failing `run` initialiser', () => {
        const error = vi.spyOn(console, 'error').mockImplementation(() => {});
        const after = vi.fn();
        register('failing-run', { run() { throw new Error('nope'); } });
        register('after-run', { run: after });
        OfbizUI.init(document.body);
        expect(after).toHaveBeenCalledTimes(1);
        expect(error).toHaveBeenCalledTimes(1);
    });
});

describe('override and unregister', () => {
    it('override replaces an initialiser and keeps its place in the order', () => {
        document.body.innerHTML = '<div id="root"><i class="probe"></i></div>';
        const first = vi.fn();
        const second = vi.fn();
        register('probe', { selector: '.probe', init: first });
        register('probe-after', { selector: '.probe', init() {} });
        OfbizUI.override('probe', { selector: '.probe', init: second });
        OfbizUI.init('#root');
        expect(first).not.toHaveBeenCalled();
        expect(second).toHaveBeenCalledTimes(1);
        const names = OfbizUI.names();
        expect(names.indexOf('probe')).toBeLessThan(names.indexOf('probe-after'));
        expect(names.filter((n) => n === 'probe')).toHaveLength(1);
    });

    it('a theme can replace the date picker initialiser of the common theme', () => {
        const original = OfbizUI.names().indexOf('date-time-picker');
        const replacement = vi.fn();
        document.body.innerHTML = '<div id="root"><input class="date-time-picker"></div>';
        OfbizUI.override('date-time-picker', { selector: '.date-time-picker', init: replacement });
        OfbizUI.init('#root');
        expect(replacement).toHaveBeenCalledTimes(1);
        expect(OfbizUI.names().indexOf('date-time-picker')).toBe(original);
    });

    it('unregister removes an initialiser', () => {
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        OfbizUI.unregister('probe');
        document.body.innerHTML = '<i class="probe"></i>';
        OfbizUI.init();
        expect(init).not.toHaveBeenCalled();
    });
});

describe('re-initialisation after an injection of HTML', () => {
    it('bindObservers (historical name) is OfbizUI.init', () => {
        document.body.innerHTML = '<div id="root"><i class="probe"></i></div>';
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        bindObservers('#root');
        expect(init).toHaveBeenCalledTimes(1);
    });

    it('the event ofbiz:content-loaded initialises the part of the page it comes from', () => {
        document.body.innerHTML = '<div id="area"><i class="probe"></i></div><div id="other"><i class="probe"></i></div>';
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        document.getElementById('area').dispatchEvent(new CustomEvent('ofbiz:content-loaded', { bubbles: true }));
        expect(init).toHaveBeenCalledTimes(1);
        expect(init.mock.contexts[0].parentElement.id).toBe('area');
    });
});

describe('setLookDescription and the options of a theme', () => {
    const lookup = '<div class="field-lookup"><input id="partyId" type="text"></div>';
    const original = () => OfbizUI.options.formatLookupDescription;
    let saved;

    beforeEach(() => {
        saved = original();
    });
    afterEach(() => {
        OfbizUI.options.formatLookupDescription = saved;
    });

    it('shows the description as it is, in a span with the class tooltip, next to the field', () => {
        document.body.innerHTML = lookup;
        setLookDescription('partyId', 'Some Company [DemoParty]', '', '', true);
        expect(document.querySelector('.field-lookup span.tooltip#partyId_lookupDescription').innerHTML).toBe('Some Company');
    });

    it('updates the description element that already exists', () => {
        document.body.innerHTML = lookup;
        setLookDescription('partyId', 'First [1]', '', '', true);
        setLookDescription('partyId', 'Second [2]', '', '', true);
        expect(document.querySelectorAll('#partyId_lookupDescription')).toHaveLength(1);
        expect(document.getElementById('partyId_lookupDescription').innerHTML).toBe('Second');
    });

    it('a theme formats the description with OfbizUI.options.formatLookupDescription (helveticus: in a paragraph)', () => {
        OfbizUI.options.formatLookupDescription = (description) => '<p>' + description + '</p>';
        document.body.innerHTML = lookup;
        setLookDescription('partyId', 'Some Company [DemoParty]', '', '', true);
        expect(document.getElementById('partyId_lookupDescription').innerHTML).toBe('<p>Some Company</p>');
        setLookDescription('partyId', 'Other [X]', '', '', true);
        expect(document.getElementById('partyId_lookupDescription').innerHTML).toBe('<p>Other</p>');
    });

    it('does nothing without a field id or a description, and outside a lookup', () => {
        document.body.innerHTML = '<input id="plain">';
        setLookDescription('', 'x [1]', '', '', true);
        setLookDescription('plain', '', '', '', true);
        setLookDescription('plain', 'x [1]', '', '', true);
        expect(document.querySelector('.tooltip')).toBeNull();
    });
});

describe('an element is initialised once', () => {
    it('init can be called again on an area that was already initialised', () => {
        document.body.innerHTML = '<div id="root"><i class="probe"></i></div>';
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        OfbizUI.init('#root');
        OfbizUI.init('#root');
        OfbizUI.init();
        expect(init).toHaveBeenCalledTimes(1);
    });

    it('a new element of an area that was initialised is initialised, the old ones are not', () => {
        document.body.innerHTML = '<div id="root"><i class="probe" id="a"></i></div>';
        const seen = [];
        register('probe', { selector: '.probe', init(el) { seen.push(el.id); } });
        OfbizUI.init('#root');
        document.getElementById('root').insertAdjacentHTML('beforeend', '<i class="probe" id="b"></i>');
        OfbizUI.init('#root');
        expect(seen).toEqual(['a', 'b']);
    });

    it('two initialisers each run once for the same element', () => {
        document.body.innerHTML = '<div id="root"><i class="probe"></i></div>';
        const first = vi.fn();
        const second = vi.fn();
        register('probe-one', { selector: '.probe', init: first });
        register('probe-two', { selector: '.probe', init: second });
        OfbizUI.init('#root');
        OfbizUI.init('#root');
        expect(first).toHaveBeenCalledTimes(1);
        expect(second).toHaveBeenCalledTimes(1);
    });
});

describe('OfbizUI.observe: HTML that something else puts in the page', () => {
    const tick = () => new Promise((resolve) => setTimeout(resolve, 0));

    it('initialises the added elements, including an added element that matches itself, once', async () => {
        document.body.innerHTML = '<div id="area"></div>';
        const seen = [];
        register('probe', { selector: '.probe', init(el) { seen.push(el.id); } });
        OfbizUI.observe(document.body);
        document.getElementById('area').insertAdjacentHTML('beforeend', '<i class="probe" id="self"></i><p><i class="probe" id="inner"></i></p>');
        await tick();
        expect(seen.sort()).toEqual(['inner', 'self']);
        document.getElementById('area').insertAdjacentHTML('beforeend', '<b></b>');
        await tick();
        expect(seen).toHaveLength(2);
    });

    it('does not run the initialisers of what is already initialised, and ignores removed nodes', async () => {
        document.body.innerHTML = '<div id="area"><i class="probe" id="old"></i></div>';
        const init = vi.fn();
        register('probe', { selector: '.probe', init });
        OfbizUI.init();
        OfbizUI.observe(document.body);
        const gone = document.createElement('i');
        gone.className = 'probe';
        document.getElementById('area').appendChild(gone);
        gone.remove();
        await tick();
        expect(init).toHaveBeenCalledTimes(1);
    });
});
