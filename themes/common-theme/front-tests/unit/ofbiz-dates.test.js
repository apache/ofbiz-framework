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
 * OfbizDates: the date fields show the date in the format of the language of the page and post the OFBiz format.
 * The layouts come from Intl; a few languages are pinned here so that a change of the browser or of its data is noticed.
 */
import { describe, it, expect, beforeAll } from 'vitest';
import { loadOfbizUtil } from './load-ofbiz-util.js';

beforeAll(async () => {
    await loadOfbizUtil();
});

const DATE_TIME = '2024-03-15 10:30:00';
const AFTERNOON = '2024-03-15 15:04:05';

describe('the display of a date and a time', () => {
    // [language, pattern, 10:30:00, 15:04:05]
    const layouts = [
        ['fr', 'dd/MM/yyyy HH:mm:ss', '15/03/2024 10:30:00', '15/03/2024 15:04:05'],
        ['de', 'dd.MM.yyyy, HH:mm:ss', '15.03.2024, 10:30:00', '15.03.2024, 15:04:05'],
        ['en-GB', 'dd/MM/yyyy, HH:mm:ss', '15/03/2024, 10:30:00', '15/03/2024, 15:04:05'],
        ['en-US', 'MM/dd/yyyy, hh:mm:ss a', '03/15/2024, 10:30:00 AM', '03/15/2024, 03:04:05 PM'],
        ['ja', 'yyyy/MM/dd HH:mm:ss', '2024/03/15 10:30:00', '2024/03/15 15:04:05'],
    ];
    it.each(layouts)('%s: %s', (lang, pattern, morning, afternoon) => {
        const format = OfbizDates.formatFor(lang, true);
        expect(format.pattern).toBe(pattern);
        expect(format.display(DATE_TIME)).toBe(morning);
        expect(format.display(AFTERNOON)).toBe(afternoon);
    });

    it('drops the milliseconds of the value of the server', () => {
        expect(OfbizDates.formatFor('fr', true).display('2024-03-15 10:30:00.000')).toBe('15/03/2024 10:30:00');
    });

    it('shows noon and midnight as 12 in a language that has a 12 hour clock', () => {
        const format = OfbizDates.formatFor('en-US', true);
        expect(format.display('2024-03-15 00:15:00')).toBe('03/15/2024, 12:15:00 AM');
        expect(format.display('2024-03-15 12:15:00')).toBe('03/15/2024, 12:15:00 PM');
    });

    it('the date only has no time', () => {
        expect(OfbizDates.formatFor('fr', false).display('2024-03-15')).toBe('15/03/2024');
        expect(OfbizDates.formatFor('en-US', false).display('2024-03-15')).toBe('03/15/2024');
        expect(OfbizDates.formatFor('ja', false).pattern).toBe('yyyy/MM/dd');
    });

    it('gives nothing for a value that is not in the OFBiz format', () => {
        expect(OfbizDates.formatFor('fr', true).display('15/03/2024')).toBeNull();
        expect(OfbizDates.formatFor('fr', true).display('')).toBeNull();
    });

    it('always uses the Gregorian calendar and the Latin digits', () => {
        expect(OfbizDates.formatFor('th', false).display('2024-03-15')).toMatch(/^15[/.]03[/.]2024$/);
        expect(OfbizDates.formatFor('ar', false).display('2024-03-15')).toMatch(/^[0-9/.\- ]+$/);
    });

    it('gives null for a language that Intl does not know, the caller shows the OFBiz format', () => {
        expect(OfbizDates.formatFor('not a language', true)).toBeNull();
    });
});

describe('the reading of what the user typed', () => {
    it.each([
        ['fr', '15/03/2024 10:30:00', DATE_TIME],
        ['fr', ' 15/03/2024   10:30:00 ', DATE_TIME],
        ['de', '15.03.2024, 10:30:00', DATE_TIME],
        ['de', '15.03.2024 10:30:00', DATE_TIME],
        ['en-US', '03/15/2024, 10:30:00 AM', DATE_TIME],
        ['en-US', '03/15/2024, 03:04:05 PM', AFTERNOON],
        ['en-US', '3/15/2024, 3:04:05 pm', AFTERNOON],
        ['en-US', '03/15/2024, 12:00:00 AM', '2024-03-15 00:00:00'],
        ['en-US', '03/15/2024, 12:00:00 PM', '2024-03-15 12:00:00'],
        ['ja', '2024/03/15 15:04:05', AFTERNOON],
    ])('%s: "%s"', (lang, text, ofbiz) => {
        expect(OfbizDates.formatFor(lang, true).parse(text)).toBe(ofbiz);
    });

    it('accepts the narrow no-break space that the browsers put before AM and PM', () => {
        expect(OfbizDates.formatFor('en-US', true).parse('03/15/2024, 10:30:00 AM')).toBe(DATE_TIME);
    });

    it('accepts the OFBiz format too, and drops the milliseconds', () => {
        expect(OfbizDates.formatFor('fr', true).parse('2024-03-15 10:30:00.000')).toBe(DATE_TIME);
        expect(OfbizDates.formatFor('fr', false).parse('2024-03-15')).toBe('2024-03-15');
    });

    it('the date only', () => {
        expect(OfbizDates.formatFor('fr', false).parse('15/03/2024')).toBe('2024-03-15');
        expect(OfbizDates.formatFor('en-US', false).parse('03/15/2024')).toBe('2024-03-15');
    });

    it.each([
        ['fr', '32/03/2024 10:30:00'],
        ['fr', '15/13/2024 10:30:00'],
        ['fr', '29/02/2023 10:30:00'],
        ['fr', '31/04/2024 10:30:00'],
        ['fr', '15/03/2024 24:00:00'],
        ['fr', '15/03/2024 10:60:00'],
        ['fr', '15/03/2024 10:30:60'],
        ['fr', '15/03/2024'],
        ['fr', 'tomorrow'],
        ['fr', ''],
        ['en-US', '03/15/2024, 13:00:00 PM'],
        ['en-US', '03/15/2024, 10:30:00 XM'],
        ['en-US', '15/03/2024, 10:30:00 AM'],
    ])('%s: "%s" is not a date', (lang, text) => {
        expect(OfbizDates.formatFor(lang, true).parse(text)).toBeNull();
    });

    it('knows the leap years', () => {
        expect(OfbizDates.formatFor('fr', false).parse('29/02/2024')).toBe('2024-02-29');
        expect(OfbizDates.formatFor('fr', false).parse('29/02/2023')).toBeNull();
        expect(OfbizDates.formatFor('fr', false).parse('29/02/2100')).toBeNull();
        expect(OfbizDates.formatFor('fr', false).parse('29/02/2000')).toBe('2000-02-29');
    });

    it('does not depend on the time zone of the browser: the hours of a summer time change are kept', () => {
        expect(OfbizDates.formatFor('fr', true).parse('31/03/2024 02:30:00')).toBe('2024-03-31 02:30:00');
        expect(OfbizDates.formatFor('fr', true).display('2024-03-31 02:30:00')).toBe('31/03/2024 02:30:00');
    });
});

describe('what is shown can be read back', () => {
    const languages = ['en-US', 'en-GB', 'fr', 'de', 'es', 'it', 'pt-BR', 'nl', 'ja', 'ko', 'zh-CN', 'zh-TW', 'ru', 'pl', 'tr', 'ar', 'he', 'th', 'hi', 'sv', 'hu'];
    const values = ['2024-03-15 00:00:00', '2024-03-15 00:30:07', '2024-03-15 10:30:00', '2024-03-15 12:00:00', '2024-03-15 13:45:56', '2024-12-31 23:59:59', '2024-02-29 09:08:07'];
    it.each(languages)('%s', (lang) => {
        const format = OfbizDates.formatFor(lang, true);
        expect(format, lang).not.toBeNull();
        values.forEach((value) => {
            const shown = format.display(value);
            expect(format.parse(shown), `${lang}: ${shown}`).toBe(value);
        });
        const dateOnly = OfbizDates.formatFor(lang, false);
        expect(dateOnly.parse(dateOnly.display('2024-03-15'))).toBe('2024-03-15');
    });
});

describe('the options of a format', () => {
    it('seconds: false shows hours and minutes only and reads them back', () => {
        const format = OfbizDates.formatFor('fr', true, { seconds: false });
        expect(format.pattern).toBe('dd/MM/yyyy HH:mm');
        expect(format.display('2024-03-15 10:30:45')).toBe('15/03/2024 10:30');
        expect(format.parse('15/03/2024 10:30')).toBe('2024-03-15 10:30:00');
        expect(OfbizDates.formatFor('en-US', true, { seconds: false }).display('2024-03-15 15:04:05')).toBe('03/15/2024, 03:04 PM');
    });

    it('loose (a search field) takes a date alone as well as a date and a time', () => {
        const format = OfbizDates.formatFor('fr', true, { loose: true });
        expect(format.parse('15/03/2024')).toBe('2024-03-15');
        expect(format.parse('15/03/2024 10:30:00')).toBe('2024-03-15 10:30:00');
        expect(format.parse('31/04/2024')).toBeNull();
        expect(format.display('2024-03-15')).toBe('15/03/2024');
        expect(format.display('2024-03-15 10:30:00')).toBe('15/03/2024 10:30:00');
        expect(format.pattern).toBe('dd/MM/yyyy HH:mm:ss');
    });

    it('is not loose by default: a date and a time are required', () => {
        expect(OfbizDates.formatFor('fr', true).parse('15/03/2024')).toBeNull();
    });
});
