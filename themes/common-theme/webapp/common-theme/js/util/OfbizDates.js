/*******************************************************************************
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
 *******************************************************************************/

/*
 * Dates in the language of the user.
 *
 * A date field posts the OFBiz format ("yyyy-MM-dd" or "yyyy-MM-dd HH:mm:ss"), which the server reads in the time zone of
 * the session, and shows the date in the format of the OFBiz locale of the session (the lang of the page, not the
 * language of the browser): "15/03/2024 10:30:00" in French, "03/15/2024, 10:30:00 AM" in English (United States).
 *
 * The conversion between the two works on the parts of the text, never through a Date object: the browser time zone and
 * the summer time changes play no part, an hour is never moved. The layout of a language comes from Intl
 * (formatToParts), with the Gregorian calendar and the Latin digits.
 *
 *   const format = OfbizDates.formatFor('fr', true);   // true: date and time, false: date only; null: not supported
 *                                                       // third argument: { seconds: false, loose: true }
 *   format.pattern                                      // "dd/MM/yyyy HH:mm:ss", for the tooltip
 *   format.display('2024-03-15 10:30:00.000')           // "15/03/2024 10:30:00"
 *   format.parse('15/03/2024 10:30:00')                 // "2024-03-15 10:30:00", or null when it is not a valid date
 */

// a global (window.OfbizDates): the date widgets and the tests call it, so it is declared with var and not with const
var OfbizDates = (function () {
    // the OFBiz format, typed or posted: milliseconds are accepted and dropped
    const OFBIZ_FORMAT = /^(\d{4})-(\d{2})-(\d{2})(?: (\d{2}):(\d{2}):(\d{2})(?:\.\d{1,3})?)?$/;
    // all the fields are different in this instant: 22 November 2001, 13:45:56 UTC
    const SAMPLE = Date.UTC(2001, 10, 22, 13, 45, 56);
    const KNOWN_PARTS = ['year', 'month', 'day', 'hour', 'minute', 'second', 'dayPeriod', 'literal'];
    // marks that the languages written from right to left add around the numbers, and the narrow no-break spaces
    const BIDI_MARKS = /[‎‏؜]/g;
    const SPACES = /[  ]/g;

    const pad2 = (number) => String(number).padStart(2, '0');
    const isLeapYear = (year) => (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
    const daysInMonth = (year, month) => [31, isLeapYear(year) ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][month - 1];
    const escapeRegExp = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const normaliseDayPeriod = (text) => text.replace(/[\s.  ]/g, '').toLowerCase();

    // the OFBiz format of a date (and of a time when there are hours), once validated; null when it is not a real date
    function toOfbiz(year, month, day, hour, minute, second, withTime) {
        if (month < 1 || month > 12 || day < 1 || day > daysInMonth(year, month)) {
            return null;
        }
        if (!withTime) {
            return year + '-' + pad2(month) + '-' + pad2(day);
        }
        if (hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return year + '-' + pad2(month) + '-' + pad2(day) + ' ' + pad2(hour) + ':' + pad2(minute) + ':' + pad2(second);
    }

    function buildFormat(lang, withTime, withSeconds) {
        const tag = (lang || 'en') + '-u-ca-gregory-nu-latn';
        const options = { timeZone: 'UTC', year: 'numeric', month: '2-digit', day: '2-digit' };
        if (withTime) {
            Object.assign(options, { hour: '2-digit', minute: '2-digit' });
            if (withSeconds) {
                options.second = '2-digit';
            }
        }
        let formatter;
        try {
            formatter = new Intl.DateTimeFormat(tag, options);
        } catch (error) {
            return null; // a language that Intl does not know
        }
        const parts = formatter.formatToParts(SAMPLE).map((part) => ({
            type: part.type,
            value: part.value.replace(BIDI_MARKS, '').replace(SPACES, ' ')
        }));
        if (parts.some((part) => !KNOWN_PARTS.includes(part.type))) {
            return null; // a layout that cannot be read back (an era...)
        }

        const hasDayPeriod = parts.some((part) => part.type === 'dayPeriod');
        const hourCycle = withTime ? formatter.resolvedOptions().hourCycle : null;
        let periods = null;
        if (hasDayPeriod) {
            const timeOnly = { timeZone: 'UTC', hour: '2-digit', minute: '2-digit' };
            const periodAt = (hour) => new Intl.DateTimeFormat(tag, timeOnly).formatToParts(Date.UTC(2001, 10, 22, hour, 0, 0))
                .find((part) => part.type === 'dayPeriod').value.replace(BIDI_MARKS, '').replace(SPACES, ' ');
            periods = { am: periodAt(1), pm: periodAt(13) };
        }

        const symbols = { year: 'yyyy', month: 'MM', day: 'dd', hour: hasDayPeriod ? 'hh' : 'HH', minute: 'mm', second: 'ss', dayPeriod: 'a' };
        const pattern = parts.map((part) => (part.type === 'literal' ? part.value : symbols[part.type])).join('');

        const fields = []; // the type of each group of the expression, in order
        const source = parts.map((part) => {
            switch (part.type) {
                case 'year':
                    fields.push('year');
                    return '(\\d{4})';
                case 'dayPeriod':
                    fields.push('dayPeriod');
                    return '(.+?)';
                case 'literal':
                    // a comma between the date and the time is optional, spaces are loose
                    return part.value.trim() === '' ? '\\s*' : escapeRegExp(part.value).replace(/,/g, ',?').replace(/\s+/g, '\\s*');
                default:
                    fields.push(part.type);
                    return '(\\d{1,2})';
            }
        }).join('');
        const expression = new RegExp('^\\s*' + source + '\\s*$');

        function display(value) {
            const match = OFBIZ_FORMAT.exec(value || '');
            if (!match) {
                return null;
            }
            const hour = match[4] === undefined ? 0 : Number(match[4]);
            const shown = {
                year: match[1], month: match[2], day: match[3],
                hour: pad2(hasDayPeriod ? (hourCycle === 'h11' ? hour % 12 : hour % 12 || 12) : hour),
                minute: match[5] === undefined ? '00' : match[5],
                second: match[6] === undefined ? '00' : match[6],
                dayPeriod: periods ? (hour < 12 ? periods.am : periods.pm) : ''
            };
            return parts.map((part) => (part.type === 'literal' ? part.value : shown[part.type])).join('');
        }

        function parse(text) {
            const typed = (text || '').trim();
            const ofbiz = OFBIZ_FORMAT.exec(typed); // the OFBiz format is accepted too
            if (ofbiz) {
                const hour = ofbiz[4] === undefined ? 0 : Number(ofbiz[4]);
                return toOfbiz(Number(ofbiz[1]), Number(ofbiz[2]), Number(ofbiz[3]), hour, Number(ofbiz[5] || 0), Number(ofbiz[6] || 0), withTime);
            }
            const match = expression.exec(typed);
            if (!match) {
                return null;
            }
            const found = {};
            fields.forEach((type, index) => {
                found[type] = match[index + 1];
            });
            let hour = withTime ? Number(found.hour) : 0;
            if (withTime && hasDayPeriod) {
                const period = normaliseDayPeriod(found.dayPeriod);
                const isPm = period === normaliseDayPeriod(periods.pm);
                if ((!isPm && period !== normaliseDayPeriod(periods.am)) || hour > 12) {
                    return null;
                }
                hour = (hour % 12) + (isPm ? 12 : 0);
            }
            return toOfbiz(Number(found.year), Number(found.month), Number(found.day), hour, Number(found.minute || 0), Number(found.second || 0), withTime);
        }

        return { pattern: pattern, display: display, parse: parse };
    }

    const formats = new Map();

    function cached(lang, withTime, withSeconds) {
        const key = (lang || '') + '|' + withTime + '|' + withSeconds;
        if (!formats.has(key)) {
            formats.set(key, buildFormat(lang, withTime, withSeconds));
        }
        return formats.get(key);
    }

    /**
     * The format of the dates in the given language (the lang of the page), or null when the browser cannot provide it:
     * the caller then shows and reads the OFBiz format.
     * @param lang a language tag: "fr", "en-US", "zh-TW"
     * @param withTime true for a date and a time, false for a date
     * @param options seconds: false for hours and minutes only (default: true);
     *               loose: true for a search field, which takes a date as well as a date and a time (default: false)
     */
    function formatFor(lang, withTime, options) {
        const settings = Object.assign({ seconds: true, loose: false }, options);
        const full = cached(lang, !!withTime, !!settings.seconds);
        if (!full || !withTime || !settings.loose) {
            return full;
        }
        const dateOnly = cached(lang, false, false);
        const hasTime = (value) => /^\d{4}-\d{2}-\d{2} \d/.test(value || '');
        return {
            pattern: full.pattern,
            display: (value) => (hasTime(value) ? full.display(value) : dateOnly.display(value)),
            parse: (text) => full.parse(text) || dateOnly.parse(text)
        };
    }

    return { formatFor: formatFor };
}());
