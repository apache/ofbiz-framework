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
 * Helpers of the tests of the dates: time zones computed with Intl (an implementation that has nothing in common with the
 * code under test), and the language and time zone of the user of the tests.
 */

/** Offset (ms, local - UTC) of a time zone at a given instant. */
export function offsetAt(instant, timeZone) {
    const parts = Object.fromEntries(new Intl.DateTimeFormat('en-US', {
        timeZone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
    }).formatToParts(new Date(instant)).map((p) => [p.type, p.value]));
    const local = Date.UTC(+parts.year, +parts.month - 1, +parts.day, +parts.hour, +parts.minute, +parts.second);
    return local - Math.floor(instant / 1000) * 1000;
}

/** The instant (ms) of a wall-clock "yyyy-MM-dd HH:mm:ss" in a time zone (not meant for the hours that do not exist). */
export function wallClockToEpoch(text, timeZone) {
    const [, y, mo, d, h, mi, s] = text.match(/^(\d{4})-(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d)/);
    const asUtc = Date.UTC(+y, +mo - 1, +d, +h, +mi, +s);
    let epoch = asUtc - offsetAt(asUtc, timeZone);
    epoch = asUtc - offsetAt(epoch, timeZone);
    return epoch;
}

/** The wall clock "yyyy-MM-dd HH:mm:ss" of an instant (ms) in a time zone. */
export function wallClockOf(instant, timeZone) {
    const parts = Object.fromEntries(new Intl.DateTimeFormat('en-US', {
        timeZone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
    }).formatToParts(new Date(instant)).map((p) => [p.type, p.value]));
    return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}:${parts.second}`;
}

/** The time zone of the server (the default time zone of its JVM). */
export async function serverTimeZone(page) {
    const answer = await page.context().request.get('/webtools/control/getServerTimeZone');
    return JSON.parse((await answer.text()).replace(/^\/\//, '')).serverTimeZone;
}

/*
 * Puts the user's preferences in place for the session of the page. The preferences are stored in the user login: they
 * are always put back to what the other tests expect (English, time zone of the server), not to "what they were", so
 * that a run that was interrupted cannot leave the next one with another language.
 */
export async function resetSession(page) {
    const api = page.context().request;
    await api.post('/webtools/control/setSessionLocale', { form: { newLocale: 'en_US' } });
    await api.post('/webtools/control/setSessionTimeZone', { form: { tzId: await serverTimeZone(page) } });
}

export async function setSession(page, { locale, timeZone }) {
    const api = page.context().request;
    await api.post('/webtools/control/setSessionLocale', { form: { newLocale: locale } });
    await api.post('/webtools/control/setSessionTimeZone', { form: { tzId: timeZone } });
}


