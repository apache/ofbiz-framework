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
 * The date-range-picker (daterangepicker, drawn with moment): the initialiser of the fields that the macro
 * renderDateRangePicker writes with data-date-range-picker and the options as data attributes.
 *
 * The values are kept as text in the OFBiz format, which the server reads in the time zone of the session, and shown in
 * the format of the language of the session (OfbizDates.js). moment only draws the calendar: it does not convert the
 * values, so an hour that does not exist in the time zone of the browser is not moved.
 */
OfbizUI.register('date-range-picker', {
    selector: '[data-date-range-picker]',
    init: function () {
        const visibleInput = jQuery(this);
        const data = this.dataset;
        const flag = (name) => data[name] === 'true';
        const id = data.fieldId;
        const name = data.fieldName;
        const timePicker = flag('timePicker');
        const timePickerSeconds = flag('timePickerSeconds');
        const singleDatePicker = flag('singleDatePicker');
        const outputFormat = 'YYYY-MM-DD' + ((timePicker || !singleDatePicker) ? ' HH:mm:ss' : '');
        const display = OfbizDates.formatFor(document.documentElement.lang, timePicker, { seconds: timePickerSeconds });
        const ofbizFormat = /^\d{4}-\d{2}-\d{2}( \d{2}:\d{2}:\d{2}(\.\d{1,3})?)?$/;
        const start = data.start;
        const end = data.end;
        const hiddenInputs = singleDatePicker ? jQuery('[name="' + name + '"]') : jQuery('#' + id + '_fld0_value, #' + id + '_fld1_value');

        moment.locale(data.locale);
        const options = {
            alwaysShowCalendars: flag('alwaysShowCalendars'),
            autoUpdateInput: false,
            autoApply: flag('autoApply'),
            endDate: end ? moment(end) : undefined,
            linkedCalendars: flag('linkedCalendars'),
            locale: { weekLabel: 'S' },
            showCustomRangeLabel: false,
            showDropdowns: flag('showDropdowns'),
            showIsoWeekNumbers: flag('showIsoWeekNumbers'),
            showWeekNumbers: flag('showWeekNumbers'),
            singleDatePicker,
            startDate: start ? moment(start) : undefined,
            timePicker,
            timePicker24Hour: flag('timePicker24Hour'),
            timePickerSeconds
        };
        ['applyButtonClasses', 'buttonClasses', 'cancelButtonClasses', 'drops', 'opens'].forEach((option) => {
            if (data[option]) {
                options[option] = data[option];
            }
        });
        if (data.applyLabel) {
            options.locale.applyLabel = data.applyLabel;
        }
        if (data.cancelLabel) {
            options.locale.cancelLabel = data.cancelLabel;
        }
        if (data.maxSpan) {
            options.maxSpan = { days: Number(data.maxSpan) };
        }
        ['maxYear', 'minYear', 'timePickerIncrement'].forEach((option) => {
            if (data[option]) {
                options[option] = Number(data[option]);
            }
        });
        if (flag('showRanges') && !singleDatePicker) {
            const around = (unit, shift) => [moment().add(shift, unit).startOf(unit), moment().add(shift, unit).endOf(unit)];
            options.ranges = {
                [data.rangeThisWeekLabel]: around('week', 0),
                [data.rangeLastWeekLabel]: around('week', -1),
                [data.rangeNextWeekLabel]: around('week', 1),
                [data.rangeThisMonthLabel]: around('month', 0),
                [data.rangeLastMonthLabel]: around('month', -1),
                [data.rangeNextMonthLabel]: around('month', 1)
            };
        }
        visibleInput.daterangepicker(options);

        const picker = visibleInput.data('daterangepicker');
        const show = (value) => (value && display ? display.display(value) : null) || value || '';

        // what a user typed or pasted -> the OFBiz format, or null when it is not a date
        const parseText = (text, endOfRange) => {
            const typed = text.trim();
            const value = display ? display.parse(typed) : (ofbizFormat.test(typed) ? typed : null);
            if (value === null) {
                return null;
            }
            if (value.length === 10 && !singleDatePicker) {
                // a range without time goes from the start of its first day to the end of its last day
                return value + (endOfRange ? ' 23:59:59' : ' 00:00:00');
            }
            return singleDatePicker && !timePicker ? value.substring(0, 10) : value;
        };

        const setValues = (startValue, endValue) => {
            if (singleDatePicker) {
                visibleInput.val(show(startValue));
                hiddenInputs.val(startValue).trigger('change');
            } else {
                visibleInput.val(show(startValue) + ' ➜ ' + show(endValue)).trigger('change');
                jQuery('#' + id + '_fld0_value').val(startValue).trigger('change');
                jQuery('#' + id + '_fld1_value').val(endValue).trigger('change');
            }
        };

        const clearValues = () => {
            visibleInput.val('');
            hiddenInputs.val('');
        };

        // the text of the visible input is read again: the dates it shows, or the last valid ones
        const readText = (text) => {
            if (text.trim() === '') {
                clearValues();
                return;
            }
            const halves = singleDatePicker ? [text] : text.split('➜');
            const first = halves.length === (singleDatePicker ? 1 : 2) ? parseText(halves[0], false) : null;
            const last = singleDatePicker ? first : (first === null ? null : parseText(halves[1], true));
            if (first === null || last === null) {
                const current = singleDatePicker ? [hiddenInputs.val()] : [jQuery('#' + id + '_fld0_value').val(), jQuery('#' + id + '_fld1_value').val()];
                visibleInput.val(current[0] ? current.map(show).join(' ➜ ') : '');
                return;
            }
            setValues(first, last);
            picker.setStartDate(moment(first));
            picker.setEndDate(moment(last));
        };

        const firstValue = start ? parseText(start, false) : null;
        const lastValue = singleDatePicker ? firstValue : (end ? parseText(end, true) : null);
        if (firstValue !== null && lastValue !== null) {
            setValues(firstValue, lastValue);
        }
        visibleInput.on('apply.daterangepicker', (event, applied) => {
            setValues(applied.startDate.format(outputFormat), applied.endDate.format(outputFormat));
        });
        jQuery('#' + id + '_clear').on('click', (event) => {
            event.preventDefault();
            clearValues();
        });
        visibleInput.on('paste', (event) => {
            event.preventDefault();
            readText((event.originalEvent || event).clipboardData.getData('text/plain'));
        });
        visibleInput.on('change', (event) => {
            if (!event.isTrigger) {
                readText(visibleInput.val());
            }
        });
    }
});
