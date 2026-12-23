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

//Define global variable to store last auto-completer request object (jqXHR).
var LAST_AUTOCOMP_REF = null;

//default ajax request timeout in milliseconds
var AJAX_REQUEST_TIMEOUT = 5000;

// Search param : id of a link to be clicked right away
var SP_CLICK_ON = 'clickOn';

// Leave the unselected rows of a multi-row form out of its submission. The handlers of a form that posts
// _useRowSubmit=Y skip every row whose _rowSubmit_o_N is not set, so only the selected rows need to be sent,
// which keeps long lists under the server's request parameter limit. Nothing is removed when no row is selected.
document.addEventListener('formdata', function (event) {
    var formData = event.formData;
    if (formData.get('_useRowSubmit') !== 'Y') {
        return;
    }
    var selectedRows = new Set();
    formData.forEach(function (value, name) {
        var match = /^_rowSubmit_o_(\d+)$/.exec(name);
        if (match && value === 'Y') {
            selectedRows.add(match[1]);
        }
    });
    if (selectedRows.size === 0) {
        return;
    }
    Array.from(formData.keys()).forEach(function (name) {
        var match = /_o_(\d+)(?:_c_\w+)?$/.exec(name);
        if (match && !selectedRows.has(match[1])) {
            formData.delete(name);
        }
    });
}, true);

// Add observers on DOM ready.
$(document).ready(function () {
    // add CSRF token to jQuery AJAX calls to the same domain
    jQuery.ajaxPrefilter(function (options, _, jqXHR) {
        var token;
        if (!options.crossDomain) {
            token = jQuery("meta[name='csrf-token']").attr("content")
            if (token) {
                return jqXHR.setRequestHeader("X-CSRF-Token", token);
            }
        }
    });
    //initializing UI combobox dropdown by overriding its methods.
    ajaxAutoCompleteDropDown();
    //initializing events listener
    initializeEvents();
    // bindObservers will add observer on passed html section when DOM is ready.
    bindObservers("body");
    // and the widgets of the HTML that is added to the page afterwards (ajax of the applications...)
    OfbizUI.observe();

    let count = 1;

    function initNamedBorders() {
        // clickable link in named border to open source file
        var selectList = jQuery(".info-cursor-none[data-source]");
        // console.log("length="+selectList.length);
        selectList.each(function () {
            const $this = $(this);
            $this.removeClass("info-cursor-none");
            let sourceLocaton = $this.data("source");
            let target = $this.data("target");
            $this.addClass("info-cursor").click(function () {
                jQuery.ajax({
                    url: target,
                    type: "POST",
                    data: { sourceLocation: sourceLocaton },
                    success: function (data) {
                        alert("Server has opened \n" + sourceLocaton);
                    }
                });
            });
            setTimeout(function () {
                $this.fadeOut(1000, function () {
                    // fadeout info-overlay labels
                    $this.off();
                    var container = $this.closest(".info-container");
                    container.contents().unwrap();
                    $this.remove();
                });
            }, (200 * ++count) + 5000);

        });

    }

    initNamedBorders();
    jQuery(document).ajaxSuccess(function () {
        initNamedBorders();
    });

    // if clickOn search parameter is present, click on a#SP_CLICK_ON
    const currentUrl = new URL(window.location.href);
    const openModal = currentUrl.searchParams.get(SP_CLICK_ON);
    const modalLink = jQuery(`#${ openModal }`);
    if (openModal && modalLink.length) {
        modalLink.first().click();
    }
});

/* initializeEvents function contains the code of adding events at the loading of the page */
function initializeEvents() {

    // Adding observer for checkboxes for select all action.
    $("body").on("click", "[type=checkbox]", function () {
        var action_checkbox = jQuery(this),
            parent_action = action_checkbox.is(".selectAll") ? action_checkbox : getFormFields(getForm(action_checkbox)).filter(".selectAll");
        if (parent_action.length !== 0) {
            addSelectAllObserver(action_checkbox);
        }
    });

    $("body").on("click", "[data-dialog-url]", function () {
        var element = jQuery(this);
        var openIn = element.data("open-in");
        if (openIn && openIn !== "layered-modal") {
            // only layered-modal links open here (e.g. layered-drawer is handled by drawer.js);
            // links without data-open-in (screen macro) keep opening a modal
            return;
        }
        var url = element.data("dialog-url");
        var title = element.data("dialog-title");
        var width = element.data("dialog-width");
        var height = element.data("dialog-height");
        var params = element.data("dialog-params");
        var dialogContainer = jQuery('<div/>');
        dialogContainer.dialog({
            autoOpen: false,
            title: title,
            height: height,
            width: width,
            modal: true,
            closeOnEscape: true,
            close: function () {
                dialogContainer.dialog('destroy');
            },
            open: function () {
                jQuery.ajax({
                    url: url,
                    type: "POST",
                    data: params,
                    success: function (data) {
                        dialogContainer.html(data);
                        bindObservers(dialogContainer);
                    },
                    error: (xhr) => {
                        // unauthorized user, reload page with the link id so we can reopen the modal
                        if (xhr.status === 401) {
                            const url = new URL(window.location.href);
                            url.searchParams.append(SP_CLICK_ON, element.attr('id'));
                            window.location.replace(url.toString());
                        } else {
                            // display some feedback in the modal body
                            dialogContainer.text(`An unexpected server error occurred (status : ${ xhr.status }).`);
                        }
                    }
                });
            }
        });
        dialogContainer.dialog("open");
        dialogContainer.on("closeCurrentModalAfterAjaxSubmitFormUpdateAreasInSuccess", function () {
            dialogContainer.dialog("destroy");
        });
    });

    $("body").on("click", "[data-confirm-message]", function (e) {
        var element = jQuery(this);
        var confirmMessage = element.data("confirm-message");
        if (!confirm(confirmMessage)) {
            e.preventDefault();
        }
    });

}

/* OfbizUI: the registry of the initialisers of the widgets.
   An initialiser enhances the elements of a part of the page that match a selector (date pickers, lookups, masks,
   rich text...). OfbizUI.init(root) runs all of them on `root` (a selector, an element or a jQuery object): at page load,
   and after every injection of HTML (ajax areas, modal, drawer...), also on the event "ofbiz:content-loaded".
   Every initialiser is isolated: one that throws is reported in the console, the others still run.
   An element is initialised once by a given initialiser: init can be called on an area that was already initialised.

   OfbizUI.register(name, { selector, init }) : init is called for each element found below `root`, `this` is the element
   OfbizUI.register(name, { run })            : run(root) is called once by every init(root)
   OfbizUI.override(name, definition)         : replaces an initialiser (a theme, a plugin), same signature as register
   OfbizUI.unregister(name)                   : removes an initialiser
   OfbizUI.observe()                          : also initialise the HTML that is added to the page by something else
   OfbizUI.names()                            : the names of the initialisers, in the order they run
*/
// window.OfbizUI is called by the themes, the plugins and the tests: a global declared with var, not a const
var OfbizUI = (function () {
    const initialisers = [];

    function indexOf(name) {
        for (let i = 0; i < initialisers.length; i++) {
            if (initialisers[i].name === name) {
                return i;
            }
        }
        return -1;
    }

    function report(name, error) {
        if (window.console && console.error) {
            console.error('OfbizUI: the initialiser "' + name + '" failed', error);
        }
    }

    function register(name, definition) {
        const entry = { name: name, selector: definition.selector, init: definition.init, run: definition.run };
        const index = indexOf(name);
        if (index >= 0) {
            initialisers[index] = entry;
        } else {
            initialisers.push(entry);
        }
    }

    function unregister(name) {
        const index = indexOf(name);
        if (index >= 0) {
            initialisers.splice(index, 1);
        }
    }

    // the names of the initialisers that already ran for an element: an element is initialised once, whoever asks
    // (the page load, an ajax update, the modal, the observer of the DOM) and however many times
    const done = new WeakMap();

    // init(root): the widgets below root; init(root, { includeRoot: true }): root itself too
    function init(root, settings) {
        const includeRoot = !!(settings && settings.includeRoot);
        const $root = jQuery(root || 'body');
        initialisers.slice().forEach((entry) => {
            try {
                if (entry.run) {
                    entry.run($root);
                }
                if (entry.selector && entry.init) {
                    const found = includeRoot ? $root.find(entry.selector).addBack(entry.selector) : $root.find(entry.selector);
                    found.each(function () {
                        const ran = done.get(this) || new Set();
                        if (ran.has(entry.name)) {
                            return;
                        }
                        ran.add(entry.name);
                        done.set(this, ran);
                        try {
                            entry.init.call(this, this);
                        } catch (error) {
                            report(entry.name, error);
                        }
                    });
                }
            } catch (error) {
                report(entry.name, error);
            }
        });
    }

    // The widgets of the HTML that something else than the helpers of this file puts in the page (an application's own
    // ajax call, a script) are initialised too: the added nodes are collected and initialised together, in a microtask.
    let observer = null;
    function observe(target) {
        if (observer || !window.MutationObserver) {
            return;
        }
        const added = new Set();
        let scheduled = false;
        observer = new MutationObserver((mutations) => {
            mutations.forEach((mutation) => mutation.addedNodes.forEach((node) => {
                if (node.nodeType === 1) {
                    added.add(node);
                }
            }));
            if (added.size && !scheduled) {
                scheduled = true;
                Promise.resolve().then(() => {
                    scheduled = false;
                    const nodes = Array.from(added);
                    added.clear();
                    nodes.filter((node) => node.isConnected).forEach((node) => init(node, { includeRoot: true }));
                });
            }
        });
        observer.observe(target || document.body, { childList: true, subtree: true });
    }

    // what a theme can set (after OfbizUtil.js, for instance in its own script of VT_FTR_JAVASCRIPT) to adapt the widgets
    const options = {
        // the HTML of the description that a lookup shows next to its field, from the text of the description
        formatLookupDescription: (description) => description
    };

    return {
        options: options,
        register: register,
        override: register,
        unregister: unregister,
        init: init,
        observe: observe,
        names: () => initialisers.map((entry) => entry.name)
    };
}());

// an area that was filled by something else than the helpers of this file can ask for its widgets to be initialised:
//   element.dispatchEvent(new CustomEvent('ofbiz:content-loaded', { bubbles: true }));
document.addEventListener('ofbiz:content-loaded', (event) => {
    OfbizUI.init(event.target);
});

// If parent checkbox is already checked on DOM ready then check its child checkboxes also.
OfbizUI.register('select-all-initial', {
    run: function () {
        if (jQuery(".selectAll").is(":checked")) {
            jQuery(".selectAll").removeAttr("checked").trigger("click");
        }
    }
});

OfbizUI.register('mask', {
    selector: "[data-mask]",
    init: function () {
        const element = jQuery(this);
        element.inputmask(element.data('mask'));
    }
});
OfbizUI.register('combobox', {
    selector: '.autoCompleteDropDown',
    init: function () {
        jQuery(this).combobox();
    }
});
OfbizUI.register('other-field', {
    selector: '[data-other-field-name]',
    init: function () {
        const element = jQuery(this);
        const otherFieldName = element.data("other-field-name");
        const otherFieldValue = element.data("other-field-value");
        const otherFieldSize = element.data("other-field-size");
        let disabled = true;
        if (other_choice(this))
            disabled = false;
        const $input = jQuery("<input>", { type: "text", name: otherFieldName })
            .attr("size", otherFieldSize)
            .val(otherFieldValue)
            .on("focus", (e) => {
                check_choice(element);
            })
            .css('visibility', 'hidden');
        $input.prop("disabled", disabled);
        $input.insertAfter(element.closest(".ui-widget"));
        element.on("change", (e) => {
            process_choice(element[0], $input);
        })
    }
});
OfbizUI.register('visual-editor', {
    selector: ".visual-editor",
    init: function () {
        const element = $(this);
        const lang = element.data('language');
        const toolbarAttr = element.data('toolbar');
        const providedBtns = toolbarAttr ? JSON.parse(toolbarAttr.replace(/'/g, '"')) : undefined;
        const defaultBtns = [
            ['undo', 'redo'], ['formatting'], ['strong', 'em', 'del'], ['superscript', 'subscript'], ['link'],
            ['justifyLeft', 'justifyCenter', 'justifyRight', 'justifyFull'], ['unorderedList', 'orderedList'],
            ['horizontalRule'], ['removeformat'], ['indent', 'outdent'], ['fullscreen']
        ];
        element.trumbowyg({
            lang,
            btns: providedBtns ?? defaultBtns,
            semantic: false,
            tagsToRemove: ['script', 'link'],
            svgPath: '/common/js/node_modules/trumbowyg/dist/ui/icons.svg',
            resetCss: true,
            linkTargets: ['_blank']
        });
    }
});
OfbizUI.register('ajax-autocompleter', {
    selector: ".ajaxAutoCompleter",
    init: function () {
        const element = jQuery(this);
        const ajaxUrl = element.data("ajax-url");
        const showDescription = element.data("show-description");
        const defaultMinLength = element.data("default-minlength");
        const defaultDelay = element.data("default-delay");
        ajaxAutoCompleter(ajaxUrl, showDescription, defaultMinLength, defaultDelay);
    }
});
OfbizUI.register('inplace-editor', {
    selector: "[data-inplace-editor-url]",
    init: function () {
        const element = jQuery(this);
        const id = element.attr("id");
        const url = element.data("inplace-editor-url");
        const params = element.data("inplace-editor-params");
        ajaxInPlaceEditDisplayField(id, url, (new Function("return " + params + ";")()));
    }
});

OfbizUI.register('lookup', {
    selector: "[data-lookup-presentation]",
    init: function () {
        const element = jQuery(this);
        const form = getForm(this);
        const formName = form.attr("name");
        if (!formName) {
            console.log("Developer: For lookups to work you must provide a form name!");
            return;
        }
        const presentation = element.data("lookup-presentation");
        const ajaxEnabled = element.data("lookup-ajax-enabled");
        const ajaxUrl = element.data("lookup-ajax-url");
        const showDescription = element.data("lookup-show-description");

        const defaultMinLength = element.data("lookup-default-minlength");
        const defaultDelay = element.data("lookup-default-delay");
        const descriptionFieldName = element.data("lookup-description-field");

        if (presentation && presentation === "window" && descriptionFieldName) {
            const descriptionField = form.find("input[name=" + descriptionFieldName + "]").get(0);
            const fieldFormname = element.data("lookup-field-formname");
            const lookupArgs = element.data("lookup-args");
            const args = [];
            if (lookupArgs) {
                jQuery.each(lookupArgs.split(', '), (index, value) => {
                    const argValue = form.find("input[name=" + value + "]").get(0).value;
                    args.push(argValue);
                });
            }

            const argList = [this, descriptionField, fieldFormname, presentation].concat(args);
            const $a = jQuery("<a/>").on("click", () => {
                call_fieldlookup3.apply(null, argList);
            });
            element.parent().append($a);

        } else if (presentation && presentation === "window") {
            const fieldFormname = element.data("lookup-field-formname");
            const lookupArgs = element.data("lookup-args");
            const args = [];
            if (lookupArgs) {
                jQuery.each(lookupArgs.split(', '), (index, value) => {
                    const argValue = form.find("input[name=" + value + "]").get(0).value;
                    args.push(argValue);
                });
            }

            const argList = [this, fieldFormname, presentation].concat(args);
            const $a = jQuery("<a/>").on("click", () => {
                call_fieldlookup2.apply(null, argList);
            });
            element.parent(".field-lookup").append($a);
        } else {
            const lookupOptionalTarget = element.data("lookup-optional-target");
            let dialogOptionalTarget;
            if (lookupOptionalTarget)
                dialogOptionalTarget = form.find("input[name=" + element.data("lookup-optional-target") + "]").get(0);
            const lookupArgs = element.data("lookup-args");
            const args = [];
            if (lookupArgs) {
                jQuery.each(lookupArgs.split(', '), (index, value) => {
                    const argElement = form.find("input[name=" + value + "]").get(0);
                    args.push(argElement);
                });
            }

            const options = {
                requestUrl: element.data("lookup-request-url"),
                inputFieldId: this.id,
                dialogTarget: this,
                dialogOptionalTarget: dialogOptionalTarget,
                formName: formName,
                width: element.data("lookup-width"),
                height: element.data("lookup-height"),
                position: element.data("lookup-position"),
                modal: element.data("lookup-modal"),
                ajaxUrl: ajaxUrl,
                showDescription: showDescription,
                presentation: presentation,
                defaultMinLength: defaultMinLength,
                defaultDelay: defaultDelay,
                args: args
            };
            new Lookup(options).init();
        }
        element.siblings(".clearField").on("click", () => {
            element.val("");
            jQuery('#' + element.attr('id') + '_lookupDescription').html('');
        });

        if (ajaxEnabled && presentation && presentation == "window") {
            ajaxAutoCompleter(ajaxUrl, showDescription, defaultMinLength, defaultDelay);
        }
    }
});
OfbizUI.register('focus-field', {
    selector: "[data-focus-field]",
    init: function () {
        const element = jQuery(this);
        const focusField = element.data("focus-field");
        element.find("[name=" + focusField + "]").focus();
    }
});
OfbizUI.register('date-time-picker', {
    selector: ".date-time-picker",
    init: function () {
        initDateTimePicker(this);
    }
});
OfbizUI.register('collapsible-fieldgroup', {
    selector: '.fieldgroup  li.collapsed, .fieldgroup  li.expanded',
    init: function (_) {
        const el = jQuery(this);
        el.on('click', (_) => {
            toggleCollapsiblePanel(el, el.data('collapsible-area-id'), el.data('expand-tooltip'), el.data('collapse-tooltip'));
        });
    }
});

// A container that refreshes itself (auto-update-target in the container widget), see renderContainerBegin.
OfbizUI.register('auto-update', {
    selector: '[data-auto-update-target]',
    init: function () {
        ajaxUpdateAreaPeriodic(this.id, this.dataset.autoUpdateTarget, '', this.dataset.autoUpdateInterval);
    }
});

// The button of a form that is submitted by ajax (submit widget with a container), see renderSubmitField: the form is
// submitted in the background and Enter, outside a textarea, clicks the button.
OfbizUI.register('ajax-submit-form', {
    selector: 'input[data-ajax-form]',
    init: function () {
        const button = jQuery(this);
        const data = this.dataset;
        jQuery("form[name='" + data.ajaxForm + "']")
            .submit(function (event) {
                event.preventDefault();
                event.stopPropagation();
                if (jQuery(this).valid() && (!data.confirmation || confirm(data.confirmation))) {
                    ajaxSubmitFormUpdateAreas(data.ajaxForm, data.ajaxUrl, data.closeOnSubmit);
                }
            })
            .keypress((event) => {
                if (event.which === 13 && !jQuery(event.target).is('textarea')) {
                    event.preventDefault();
                    button.click();
                }
            });
    }
});

/*
 * The date-range-picker (daterangepicker, drawn with moment, loaded by Theme.xml): the initialiser of the fields that the macro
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

/* bindObservers: historical name of OfbizUI.init, kept for the code that calls it (modal, drawer, applications).
   bindObservers("sectionSelector") initialises the widgets of a section that was updated by ajax.
   sectionSelector can be Id, Class and Element name.
*/
function bindObservers(bind_element) {
    OfbizUI.init(bind_element);
}

/* Date and date-time fields: the value that is posted is in the hidden input (name), in the OFBiz format that the server
   reads in the time zone of the user: "yyyy-MM-dd HH:mm:ss[.SSS]" or "yyyy-MM-dd" (shortdate). The visible input
   (name_i18n) shows the date in the format of the OFBiz locale of the session, which is the lang of the page (see
   OfbizDates.js); a search field has no visible input of its own, one is added next to it: "15/03/2024 10:30:00" in French. The two are kept in sync both ways, a text that is not a real date
   is not posted and the field goes back to its last valid value. No Date object is involved, so the browser language
   and time zone play no part (see front-tests/e2e/dates-locale-timezone.spec.js). When the browser cannot provide the
   format of the language, the OFBiz format is shown. The language of the calendar comes from the files that
   HeadResources.ftl loads for the language of the user. */
function initDateTimePicker(self) {
    const element = jQuery(self);
    if (element.data("ofbizDateInitialised")) {
        return;
    }
    element.data("ofbizDateInitialised", true);
    const id = element.attr("id");
    let element_i18n = jQuery("#" + id + "_i18n");
    const shortDate = element.data("shortdate");
    // a search field (date-find) is a single text input, the one that is posted: it becomes the hidden input and gets a
    // visible twin, which takes a date as well as a date and a time
    const search = element_i18n.length === 0 && element.is("input[type=text]");
    const ofbizFormat = shortDate || search ? /^\d{4}-\d{2}-\d{2}( \d{2}:\d{2}:\d{2}(\.\d{1,3})?)?$/ : /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}(\.\d{1,3})?$/;
    const format = OfbizDates.formatFor(document.documentElement.lang, !shortDate, { loose: search });
    if (search && format) {
        element_i18n = jQuery("<input type='text'/>").attr("id", id + "_i18n")
            .attr("class", (element.attr("class") || "").replace("date-time-picker", "").trim())
            .attr("size", element.attr("size")).attr("tabindex", element.attr("tabindex"))
            .prop("disabled", element.prop("disabled"));
        element.before(element_i18n).attr("type", "hidden");
    }

    // shows the value of the hidden input in the visible one
    const show = () => {
        const value = element.val();
        element_i18n.val(value === "" || !format ? value : (format.display(value) || value));
    };
    if (format) {
        element_i18n.attr("title", format.pattern);
        show();
    }
    element.change(show);
    element_i18n.change(() => {
        const text = jQuery.trim(element_i18n.val());
        if (text === "") {
            element.val("");
            return;
        }
        const value = format ? format.parse(text) : (ofbizFormat.test(text) ? text : null);
        if (value !== null) {
            element.val(value);
        }
        show(); // the date in the format of the language, or back to the last valid value
    });

    if (shortDate) {
        element.datepicker({
            showWeek: true,
            showOn: 'button',
            buttonImage: '',
            buttonText: '',
            buttonImageOnly: false,
            dateFormat: 'yy-mm-dd'
        });
    } else if (jQuery.fn.datetimepicker) {
        element.datetimepicker({
            showSecond: true,
            // showMillisec: true,
            timeFormat: 'HH:mm:ss',
            stepHour: 1,
            stepMinute: 1,
            stepSecond: 1,
            showOn: 'button',
            buttonImage: '',
            buttonText: '',
            buttonImageOnly: false,
            dateFormat: 'yy-mm-dd'
        });
    }
}

/* SelectAll: This utility can be used when we need to use parent and child box combination over any page. Here is the list of tasks it will do:
   1. Check/ Uncheck child checkboxes when parent checkbox checked.
   2. Check/ Uncheck parent checkbox when child checkboxes checked.
*/

// addSelectAllObserver: This function will add observers to checkboxes which belongs to select all functionality.
function addSelectAllObserver(action_checkbox) {
    var form_fields = getFormFields(getForm(action_checkbox));
        all_child = form_fields.filter(":checkbox:not(:disabled):not(.selectAll)"),
        select_child = all_child.filter(".selectAllChild").length > 0 ? all_child.filter(".selectAllChild") : all_child,
        parent_checkbox = form_fields.filter(".selectAll"),
        is_parent = action_checkbox.is(".selectAll");

    if (is_parent) {
        // Check/ Uncheck child checkboxes when parent checked.
        jQuery(select_child).attr("checked", function () {
            return parent_checkbox.is(":checked");
        });
    } else {
        // Check/ Uncheck parent checkbox when child checkboxes checked.
        if (select_child.length > 0) {
            var all_checked = true;

            select_child.each(function () {
                if (all_checked) {
                    all_checked = all_checked && jQuery(this).is(":checked");
                }
            });

            // Below code is for checking or unchecking the parent checkbox if all its dependent child checkbox is checked.
            if (all_checked) {
                parent_checkbox.attr("checked", "checked");
            } else {
                parent_checkbox.removeAttr("checked");
            }
        }
    }
}

// getFormFields: This utility function return all form fields (inside and outside form)
function getFormFields(element) {
    const id = jQuery(element).attr('id');
    if (id === undefined) {
        return jQuery(element).find(':input');
    } else {
        return jQuery.merge(jQuery(element).find(':input'), jQuery(':input[form=' + id + ']'));
    }
}

// getForm: This utility function return form of the field.
function getForm(element) {
    const formId = jQuery(element).attr('form');
    // Get closest form if no form id specified else get the form using id.
    if (!formId) {
        return jQuery(element).closest('form');
    } else {
        return jQuery('#' + formId);
    }
}

function removeSelectedDefault() {
    removeSelected("selectAllForm");
}

function removeSelected(formName) {
    var cform = document[formName];
    cform.removeSelected.value = true;
    cform.submit();
}

// highlight the selected row(s)

function highlightRow(e, rowId) {
    var currentClassName = document.getElementById(rowId).className;
    if (e.checked) {
        if (currentClassName == '') {
            document.getElementById(rowId).className = 'selected';
        } else if (currentClassName == 'alternate-row') {
            document.getElementById(rowId).className = 'alternate-rowSelected';
        }
    } else {
        if (currentClassName == 'selected') {
            document.getElementById(rowId).className = '';
        } else if (currentClassName == 'alternate-rowSelected') {
            document.getElementById(rowId).className = 'alternate-row';
        }
    }
}

function highlightAllRows(e, halfRowId, formName) {
    var cform = document[formName];
    var len = cform.elements.length;
    for (var i = 0; i < len; i++) {
        var element = cform.elements[i];
        if (element.name.substring(0, 10) == "_rowSubmit") {
            highlightRow(e, halfRowId + element.name.substring(13));
        }
    }
}

// popup windows functions

function popUp(url, name, height, width) {
    popupWindow = window.open(url, name, 'location=no,scrollbars,width=' + width + ',height=' + height);
}

function popUpSmall(url, name) {
    popUp(url, name, '300', '450');
}

// Post a form from a pop up using the parent window
function doPostViaParent(formName) {
    var theForm = document[formName];
    var newForm = theForm.cloneNode(true);
    var hiddenDiv = document.createElement('div');
    hiddenDiv.style.visibility = 'hidden';
    hiddenDiv.appendChild(newForm);
    window.opener.document.body.appendChild(hiddenDiv);
    newForm.submit();
    window.opener.focus();
}

// From a child window, navigate the parent window to the supplied url
function doGetViaParent(url) {
    window.opener.location = url;
    window.opener.focus();
}

// hidden div functions

function getStyleObject(objectId) {
    if (document.getElementById && document.getElementById(objectId)) {
        return document.getElementById(objectId).style;
    } else if (document.all && document.all(objectId)) {
        return document.all(objectId).style;
    } else if (document.layers && document.layers[objectId]) {
        return document.layers[objectId];
    } else {
        return false;
    }
}

function changeObjectVisibility(objectId, newVisibility) {
    var styleObject = getStyleObject(objectId);
    if (styleObject) {
        styleObject.visibility = newVisibility;
        return true;
    } else {
        return false;
    }
}

// To use this in a link use a URL like this: javascript:confirmActionLink('You want to delete this example?', 'deleteExample?exampleId=${exampleId}')
function confirmActionLink(msg, newLocation) {
    if (msg == null) {
        msg = "Are you sure you want to do this?";
    }
    var agree = confirm(msg);
    if (agree) {
        if (newLocation != null) location.replace(newLocation);
    }
}

// To use this in a link use a URL like this: javascript:confirmActionFormLink('You want to update this example?', 'updateExample')
function confirmActionFormLink(msg, formName) {
    if (msg == null) {
        msg = "Are you sure you want to do this?";
    }
    var agree = confirm(msg);
    if (agree) {
        if (formName != null) document.forms[formName].submit();
    }
}

function serializeFormFromParameters(targetParams) {
    const beginName = targetParams.indexOf("_FORM_NAME_=");
    targetParams = targetParams.replace("_FORM_NAME_=", "");
    const endName = targetParams.indexOf("_AS_PARAM_");
    const formName = targetParams.substring(beginName, endName);
    var $form = $("form[name='" + formName + "']");

    return targetParams.replace(formName + "_AS_PARAM_", $form.serialize())
}

// ===== Ajax Functions - based on jQuery.js ===== //

/** Update an area (HTML container element).
 * @param areaId The id of the HTML container to update
 * @param target The URL to call to update the HTML container
 * @param targetParams The URL parameters
 */

function ajaxUpdateArea(areaId, target, targetParams) {
    if (targetParams.indexOf("_FORM_NAME_") !== -1) {
        targetParams = serializeFormFromParameters(targetParams)
    }

    if (areaId == "window") {
        targetUrl = target + "?" + targetParams.replace('?', '');
        window.location.assign(targetUrl);
        return;
    }
    waitSpinnerShow(areaId);
    setTimeout(function () {
        jQuery.ajax({
            url: target,
            type: "POST",
            data: targetParams,
            success: function (data) {
                updateArea(areaId, data)
                waitSpinnerHide(areaId);
            },
            error: function (data) {
                waitSpinnerHide(areaId)
            }
        });
    }, 0);
}

function updateArea(areaId, data) {
    // If the area is indicate as embedded why replace the area instead inject into
    if (/^embedded/.test(areaId)) {
        jQuery("#" + areaId).replaceWith(data);
    } else {
        jQuery("#" + areaId).html(data);
    }
}

/** Update multiple areas (HTML container elements).
 * @param areaCsvString The area CSV string. The CSV string is a flat array in the
 * form of: areaId, target, target parameters [, areaId, target, target parameters...].
 */
function ajaxUpdateAreas(areaCsvString) {
    /*split all parameters separate by comma, the regExp manage areaId,target,param1=a&param2={b,c,d}&param3=e as three parameters*/
    var regExpArea = /,(?=(?:[^{}]*{[^{}]*})*[^{}]*$)/g;
    var areaArray = areaCsvString.split(regExpArea);
    var numAreas = parseInt(areaArray.length / 3);
    for (var i = 0; i < numAreas * 3; i = i + 3) {
        var areaId = areaArray[i];
        var target = areaArray[i + 1];
        var targetParams = areaArray[i + 2];
        // Remove the ? and the anchor flag from the parameters
        // not nice but works
        targetParams = targetParams.replace('#', '');
        targetParams = targetParams.replace('?', '');
        ajaxUpdateArea(areaId, target, targetParams);
    }
}

/** Update an area (HTML container element) periodically.
 * @param areaId The id of the HTML container to update
 * @param target The URL to call to update the HTML container
 * @param targetParams The URL parameters
 * @param interval The update interval, in seconds.
 */
function ajaxUpdateAreaPeriodic(areaId, target, targetParams, interval) {
    return window.setInterval(function () {
        jQuery.ajax({
            url: target,
            type: "POST",
            data: targetParams,
            success: function (data) {
                jQuery("#" + areaId).html(data);
                waitSpinnerHide();
            },
            error: function () {
                waitSpinnerHide();
            }
        });
    }, interval * 1000);
}

/** Submit request, update multiple areas (HTML container elements).
 * @param target The URL to call to update the HTML container
 * @param targetParams The URL parameters
 * @param areaCsvString The area CSV string. The CSV string is a flat array in the
 * form of: areaId, target, target parameters [, areaId, target, target parameters...].
 */
function ajaxSubmitRequestUpdateAreas(target, targetParams, areaCsvString) {
    const updateFunction = function () {
        ajaxUpdateAreas(areaCsvString);
    };
    jQuery.ajax({
        url: target,
        type: "POST",
        data: targetParams,
        success: updateFunction
    });
}

/** Submit form, update an area (HTML container element).
 * @param form The form element
 * @param areaId The id of the HTML container to update
 * @param submitUrl The URL to call to update the HTML container
 */
function submitFormInBackground(form, areaId, submitUrl) {
    submitFormDisableSubmits(form);
    const updateFunction = function () {
        jQuery("#" + areaId).load(submitUrl);
    };
    jQuery.ajax({
        url: jQuery(form).attr("action"),
        data: jQuery(form).serialize(),
        success: updateFunction
    });
}

function containsErrorMessages(data) {
    return data._ERROR_MESSAGE_LIST_ !== undefined || data._ERROR_MESSAGE_ !== undefined
}

function displayErrorMessages(data) {
    if (!jQuery('#content-messages').length) {
        //add this div just after app-navigation
        if (jQuery('#content-main-section')) {
            jQuery('#content-main-section').before('<div id="content-messages" onclick="hideErrorContainer()"></div>');
        }
    }
    jQuery('#content-messages').addClass('errorMessage');
    if (data._ERROR_MESSAGE_LIST_ !== undefined && data._ERROR_MESSAGE_ !== undefined) {
        jQuery('#content-messages').html(data._ERROR_MESSAGE_LIST_ + " " + data._ERROR_MESSAGE_);
    } else if (data._ERROR_MESSAGE_LIST_ !== undefined) {
        jQuery('#content-messages').html(data._ERROR_MESSAGE_LIST_);
    } else {
        jQuery('#content-messages').html(data._ERROR_MESSAGE_);
    }
    showjGrowl();
}

function containsEventMessage(data) {
    return data._EVENT_MESSAGE_LIST_ !== undefined || data._EVENT_MESSAGE_ !== undefined
}

function displayEventMessage(data) {
    if (!jQuery('#content-messages').length) {
        //add this div just after app-navigation
        if (jQuery('#content-main-section')) {
            jQuery('#content-main-section').before('<div id="content-messages" onclick="hideErrorContainer()"></div>');
        }
    }
    jQuery('#content-messages').addClass('eventMessage');
    if (data._EVENT_MESSAGE_LIST_ !== undefined && data._EVENT_MESSAGE_ !== undefined) {
        jQuery('#content-messages').html(data._EVENT_MESSAGE_LIST_ + " " + data._EVENT_MESSAGE_);
    } else if (data._EVENT_MESSAGE_LIST_ != undefined) {
        jQuery('#content-messages').html(data._EVENT_MESSAGE_LIST_);
    } else {
        jQuery('#content-messages').html(data._EVENT_MESSAGE_);
    }
    showjGrowl();
}

function clearErrorMessages() {
    if (jQuery('#content-messages').length) {
        jQuery('#content-messages').html('');
        jQuery('#content-messages').removeClass('errorMessage').fadeIn('fast');
    }
    if (jQuery('#jGrowl').length) {
        jQuery('[class$=errorMessageJGrowl]').hide();
    }
}

function errorRetrievingResponseFromServer(xhr, status, exception) {
    if (exception != 'abort') {
        var errorMessage = '<p> No response from Apache OFBiz</p>';
        if (status !== undefined) {
            errorMessage += '<p> (state: ' + status + ')</p>';
        }
        displayErrorMessages({ _ERROR_MESSAGE_: errorMessage });
    }
}

/** Submit form, update multiple areas (HTML container elements).
 * @param formName The form name
 * @param areaCsvString The area CSV string. The CSV string is a flat array in the
 * form of: areaId, target, target parameters [, areaId, target, target parameters...].
 */
function ajaxSubmitFormUpdateAreas(formName, areaCsvString, close) {
    waitSpinnerShow();

    var $form = jQuery("form[name='" + formName + "']");
    hideErrorContainer = function () {
        clearErrorMessages()
    }
    const updateFunction = function (data, status, response) {
        if (response.getResponseHeader("content-type").indexOf("application/json") === -1) {
            var areaId = areaCsvString.substring(0, areaCsvString.indexOf(','));
            if (areaId === "") {
                areaId = $form[0].target
            }
            updateArea(areaId, data)
            var bindObserversArea = "#" + areaId
            if (/^embedded/.test(areaId)) {
                const newContentId = $(data).filter('.embeddedScreen').attr('id');
                bindObserversArea = "#" + newContentId;
            }
            bindObservers(bindObserversArea);
        } else {
            if (containsErrorMessages(data)) {
                displayErrorMessages(data)
            } else {
                clearErrorMessages()
                if (containsEventMessage(data)) {
                    displayEventMessage(data)
                }
                while (areaCsvString.indexOf("_JS_EVENT_RESULT_") !== -1) {
                    temp = areaCsvString;
                    areaCsvString = temp.substring(0, areaCsvString.indexOf("_JS_EVENT_RESULT_"))
                    endString = temp.substring(temp.indexOf("_JS_EVENT_RESULT_") + 17)
                    variableName = endString.substring(0, endString.indexOf("_"))
                    areaCsvString += data[variableName] + endString.substring(endString.indexOf("_") + 1)
                }
                ajaxUpdateAreas(areaCsvString);
                if (close === undefined || close == 'true') {
                    $form.trigger('closeCurrentModalAfterAjaxSubmitFormUpdateAreasInSuccess');
                }
            }
        }
    }
    var data = null,
        processData = true,
        enctype = $form.attr("enctype"),
        contentType = "application/x-www-form-urlencoded; charset=UTF-8";
    if (enctype && enctype.indexOf("multipart") !== -1) {
        data = new FormData($form[0]);
        contentType = false;
        processData = false;
    } else {
        data = $form.serialize();
    }

    jQuery.ajax({
        type: "POST",
        contentType: contentType,
        url: $form.attr("action"),
        data: data,
        processData: processData,
        success: function (data, status, response) {
            updateFunction(data, status, response);
            waitSpinnerHide();
        },
        error: function (xhr, status, exception) {
            errorRetrievingResponseFromServer(xhr, status, exception)
            waitSpinnerHide();
        }
    });
}

/** Enable auto-completion for text elements, with a possible span of tooltip class showing description.
 * @param areaCsvString The area CSV string. The CSV string is a flat array in the
 * form of: areaId, target, target parameters [, areaId, target, target parameters...].
 */

function ajaxAutoCompleter(areaCsvString, showDescription, defaultMinLength, defaultDelay, formName) {
    ajaxAutoCompleter(areaCsvString, showDescription, defaultMinLength, defaultDelay, formName, null);
}

function ajaxAutoCompleter(areaCsvString, showDescription, defaultMinLength, defaultDelay, formName, args) {
    var areaArray = areaCsvString.replace(/&amp;/g, '&').split(",");
    var numAreas = parseInt(areaArray.length / 3);

    for (var i = 0; i < numAreas * 3; i = i + 3) {
        var initUrl = areaArray[i + 1];
        if (initUrl.indexOf("?") > -1)
            var url = initUrl + "&" + areaArray[i + 2];
        else
            var url = initUrl + "?" + areaArray[i + 2];
        var div = areaArray[i];
        if (!div) {
            continue;
        }
        // create a separated div where the result JSON Opbject will be placed
        if ((jQuery("#" + div + "_auto")).length < 1) {
            jQuery("<div id='" + div + "_auto'></div>").insertBefore("#" + areaArray[i]);
        }

        jQuery("#" + div).autocomplete({
            minLength: defaultMinLength,
            delay: defaultDelay,
            source: function (request, response) {
                var queryArgs = { "term": request.term };
                if (typeof args == "object" && Array.isArray(args)) {
                    for (var i = 0; i < args.length; i++) {
                        queryArgs["parm" + i] = DOMPurify.sanitize(jQuery(args[i]).val())
                    }
                }
                jQuery.ajax({
                    url: url,
                    type: "post",
                    data: queryArgs,
                    beforeSend: function (jqXHR, settings) {
                        //If LAST_AUTOCOMP_REF is not null means an existing ajax auto-completer request is in progress, so need to abort them to prevent inconsistent behavior of autocompleter
                        if (LAST_AUTOCOMP_REF != null && LAST_AUTOCOMP_REF.readyState != 4) {
                            var oldRef = LAST_AUTOCOMP_REF;
                            oldRef.abort();
                            //Here we are aborting the LAST_AUTOCOMP_REF so need to call the response method so that auto-completer pending request count handle in proper way
                            response([]);
                        }
                        LAST_AUTOCOMP_REF = jqXHR;
                    },
                    success: function (data) {
                        // reset the autocomp field
                        autocomp = undefined;

                        jQuery("#" + div + "_auto").html(data);

                        if (typeof autocomp != 'undefined') {
                            jQuery.each(autocomp, function (index, item) {
                                item.label = DOMPurify.sanitize(jQuery("<div>").html(item.label).text());
                            })
                            // autocomp is the JSON Object which will be used for the autocomplete box
                            response(autocomp);
                        }
                    },
                    error: function (xhr, reason, exception) {
                        if (exception != 'abort') {
                            alert("An error occurred while communicating with the server:\n\n\nreason=" + reason + "\n\nexception=" + exception);
                        }
                    }
                });
            },
            select: function (event, ui) {
                // search returned something
                if (ui.item.id !== '') {
                    $(`#${ areaArray[0] }`).val(ui.item.value);
                    if (showDescription && (ui.item.value != undefined && ui.item.value != '')) {
                        setLookDescription(areaArray[0], ui.item.label, areaArray[2], formName, showDescription);
                    }
                } else {
                    // empty the search input
                    $(`#${ areaArray[0] }`).val('');
                    // cancel the selection (do not copy "no result found" in the search field)
                    event.preventDefault();
                }
            }
        });

        if (showDescription) {
            var lookupDescriptionLoader = new lookupDescriptionLoaded(areaArray[i], areaArray[i + 1], areaArray[i + 2], formName);
            lookupDescriptionLoader.update();
            jQuery("#" + areaArray[i]).on('change lookup:changed', function () {
                lookupDescriptionLoader.update();
            });
        }
    }
}

function setLookDescription(textFieldId, description, params, formName, showDescription) {
    if (!textFieldId) {
        return;
    }
    if (description) {
        let start = description.lastIndexOf(' [');
        if (start != -1) {
            description = description.substring(0, start);

            // This sets a (possibly hidden) dependent field if a description-field-name is provided
            let dependentField = params.substring(params.indexOf("searchValueFieldName"));
            dependentField = jQuery("#" + formName + "_" + dependentField.substring(dependentField.indexOf("=") + 1));
            const dependentFieldValue = description.substring(0, description.lastIndexOf(' '));
            if (dependentField.length) {
                dependentField.val(dependentFieldValue);
                dependentField.trigger("change"); // let the 'hidden' field know its been changed
            }
        }
        const lookupWrapperEl = jQuery("#" + textFieldId).closest('.field-lookup');
        if (lookupWrapperEl.length) {
            if (start == -1 && showDescription) {
                start = description.indexOf(' ');
                if (start != -1 && description.indexOf('<script type="text/javascript">') == -1) {
                    description = description.substring(start);
                }
            }
            let tooltipElement = jQuery("#" + textFieldId + '_lookupDescription');
            if (!tooltipElement.length) {
                tooltipElement = jQuery("<span id='" + textFieldId + "_lookupDescription' class='tooltip'></span>");
            }
            tooltipElement.html(OfbizUI.options.formatLookupDescription(description));
            lookupWrapperEl.append(tooltipElement);
        }
    }
}

/** Enable auto-completion for drop-down elements.*/

function ajaxAutoCompleteDropDown() {
    jQuery.widget("ui.combobox", {
        _create: function () {
            var self = this;
            var select = this.element.hide(),
                selected = select.children(":selected"),
                value = selected.val() ? selected.text() : "";
            var input = jQuery("<input>")
                .insertAfter(select)
                .val(value)
                .autocomplete({
                    delay: 0,
                    minLength: 0,
                    source: function (request, response) {
                        var matcher = new RegExp(jQuery.ui.autocomplete.escapeRegex(request.term), "i");
                        response(select.children("option").map(function () {
                            var text = jQuery(this).text();
                            if (this.value && (!request.term || matcher.test(text)))
                                return {
                                    label: text.replace(
                                        new RegExp(
                                            "(?![^&;]+;)(?!<[^<>]*)(" +
                                            jQuery.ui.autocomplete.escapeRegex(request.term) +
                                            ")(?![^<>]*>)(?![^&;]+;)", "gi"
                                        ), "<b>$1</b>"),
                                    value: text,
                                    option: this
                                };
                        }));
                    },
                    select: function (event, ui) {
                        ui.item.option.selected = true;
                        //select.val( ui.item.option.value );
                        self._trigger("selected", event, {
                            item: ui.item.option
                        });
                    },
                    change: function (event, ui) {
                        var element = jQuery(this);
                        if (element.data('other-field-name') != undefined) {
                            var otherField = (element.form()).find("input[name=" + element.data('other-field-name') + "]");
                            if (otherField != undefined) {
                                process_choice(element, jQuery(otherField));
                            }
                        }
                        if (!ui.item) {
                            var matcher = new RegExp("^" + jQuery.ui.autocomplete.escapeRegex(jQuery(this).val()) + "$", "i"),
                                valid = false;
                            select.children("option").each(function () {
                                if (this.value.match(matcher)) {
                                    this.selected = valid = true;
                                    return false;
                                }
                            });
                            if (!valid) {
                                // remove invalid value, as it didn't match anything
                                jQuery(this).val("");
                                select.val("");
                                return false;
                            }
                        }
                    }
                })
            //.addClass( "ui-widget ui-widget-content ui-corner-left" );

            input.data("ui-autocomplete")._renderItem = function (ul, item) {
                return jQuery("<li></li>")
                    .data("item.autocomplete", item)
                    .append("<a>" + item.label + "</a>")
                    .appendTo(ul);
            };

            jQuery("<a>&nbsp;</a>")
                .attr("tabIndex", -1)
                .attr("title", "Show All Items")
                .insertAfter(input)
                .button({
                    icons: {
                        primary: "ui-icon-triangle-1-s"
                    },
                    text: false
                })
                .removeClass("ui-corner-all")
                .addClass("ui-corner-right ui-button-icon")
                .click(function () {
                    // close if already visible
                    if (input.autocomplete("widget").is(":visible")) {
                        input.autocomplete("close");
                        return;
                    }

                    // pass empty string as value to search for, displaying all results
                    input.autocomplete("search", "");
                    input.focus();
                });
        }
    });

}


/** Toggle area visibility on/off.
 * @param link The <a> element calling this function
 * @param areaId The id of the HTML container to toggle
 * @param expandTxt Localized 'Expand' text
 * @param collapseTxt Localized 'Collapse' text
 */
function toggleCollapsiblePanel(link, areaId, expandTxt, collapseTxt) {
    var container = jQuery("#" + areaId);
    var liElement = jQuery(link).is("li") ? jQuery(link) : jQuery(link).parents('li:first');
    if (liElement) {
        if (container.is(':visible')) {
            liElement.removeClass('expanded');
            liElement.addClass('collapsed');
            link.title = expandTxt;
        } else {
            liElement.removeClass('collapsed');
            liElement.addClass('expanded');
            link.title = collapseTxt;
        }
    }
    container.animate({ opacity: 'toggle', height: 'toggle' }, "slow");
}

/** Toggle screenlet visibility on/off.
 * @param link The <a> element calling this function
 * @param areaId The id of the HTML container to toggle
 * @param expandTxt Localized 'Expand' text
 * @param collapseTxt Localized 'Collapse' text
 */
function toggleScreenlet(link, areaId, saveCollapsed, expandTxt, collapseTxt) {
    toggleCollapsiblePanel(link, areaId, expandTxt, collapseTxt);
    var screenlet = jQuery(link).parents('div:eq(1)').attr('id');
    var title = jQuery(link).attr('title');
    if (title == expandTxt) {
        var currentParam = screenlet + "_collapsed=false";
        var newParam = screenlet + "_collapsed=true";
        if (saveCollapsed == 'true') {
            setUserLayoutPreferences('GLOBAL_PREFERENCES', screenlet + "_collapsed", 'true');
        }
    } else {
        var currentParam = screenlet + "_collapsed=true";
        var newParam = screenlet + "_collapsed=false";
        if (saveCollapsed == 'true') {
            setUserLayoutPreferences('GLOBAL_PREFERENCES', screenlet + "_collapsed", 'false');
        }
    }
    var paginationMenus = jQuery('div.nav-pager');
    jQuery.each(paginationMenus, function (index, menu) {
        if (menu) {
            var childElements = jQuery(menu).find('a');
            for (var i = 0; i < childElements.length; i++) {
                if (childElements[i].href.indexOf("http") == 0) {
                    childElements[i].href = replaceQueryParam(childElements[i].href, currentParam, newParam);
                }
            }
            childElements = jQuery(menu).find('select');
            for (i = 0; i < childElements.length; i++) {
                //FIXME: Not able to understand the purpose of below line, as href is not valid attribute of select element.
                //if (childElements[i].href.indexOf("location.href") >= 0) {
                if (childElements[i].value.indexOf("location.href") >= 0) {
                    jQuery(childElements[i]).attr("onchange", replaceQueryParam(jQuery(childElements[i]).attr("onchange"), currentParam, newParam));
                }
            }
        }
    });
}

/** In Place Editor for display elements
 * @param element The id of the display field
 * @param url The request to be called to update the display field
 * @param options Options to be passed to Ajax.InPlaceEditor
 * https://cwiki.apache.org/confluence/display/OFBIZ/Enhancing+Display+Widget+to+use+Ajax.InPlaceEditor
 */

function ajaxInPlaceEditDisplayField(element, url, options) {
    if (!element) {
        return;
    }
    var jElement = jQuery("#" + element);
    jElement.mouseover(function () {
        jQuery(this).css('background-color', 'rgb(255, 255, 153)');
    });

    jElement.mouseout(function () {
        jQuery(this).css('background-color', 'transparent');
    });

    jElement.editable(function (value, settings) {
        // removes all line breaks from the value param, because the parseJSON Function can't work with line breaks
        value = value.replace(/\n/g, " ");
        value = value.replace(/\"/g, "&quot;");

        var resultField = JSON.parse('{"' + settings.name + '":"' + value + '"}');
        // merge both parameter objects together
        jQuery.extend(settings.submitdata, resultField);
        jQuery.ajax({
            type: settings.method,
            url: url,
            data: settings.submitdata,
            success: function (data) {
                // adding the new value to the field and make the modified field 'blink' a little bit to show the user that somethink have changed
                jElement.text(value).fadeOut(500).fadeIn(500).fadeOut(500).fadeIn(500).css('background-color', 'transparent');
            }
        });
    }, options);
}

// ===== End of Ajax Functions ===== //

function replaceQueryParam(queryString, currentParam, newParam) {
    var result = queryString.replace(currentParam, newParam);
    if (result.indexOf(newParam) < 0) {
        if (result.indexOf("?") < 0) {
            result = result + "?" + newParam;
        } else if (result.endsWith("#")) {
            result = result.replace("#", "&" + newParam + "#");
        } else if (result.endsWith(";")) {
            result = result.replace(";", " + '&" + newParam + "';");
        } else {
            result = result + "&" + newParam;
        }
    }
    return result;
}

function submitFormDisableSubmits(form) {
    for (var i = 0; i < form.length; i++) {
        var formel = form.elements[i];
        if (formel.type == "submit") {
            submitFormDisableButton(formel);
            var formName = form.name;
            var formelName = formel.name;
            var timeoutString = "submitFormEnableButtonByName('" + formName + "', '" + formelName + "')";
            var t = setTimeout(timeoutString, 1500);
        }
    }
}

function showjGrowl(showAllLabel, collapseLabel, hideAllLabel, jGrowlPosition, jGrowlWidth, jGrowlHeight, jGrowlSpeed) {
    var contentMessages = jQuery("#content-messages");
    if (contentMessages.length) {
        jQuery("#content-messages").hide();
        var errMessage = jQuery("#content-messages").html();
        var classEvent = "";
        var classList = jQuery("#content-messages").attr('class').split(/\s+/);
        var stickyValue = false;
        jQuery(classList).each(function (index) {
            var localClass = classList[index];
            if (localClass === "eventMessage" || localClass === "errorMessage") {
                classEvent = localClass + "JGrowl";
            }
        });
        if (classEvent === "errorMessageJGrowl") {
            stickyValue = true;
        }

        if (errMessage == null || errMessage === "" || errMessage === undefined) {
            // No Error Message Information is set, Error Msg Box can't be created
            return;
        }
        showjGrowlMessage(errMessage, classEvent, stickyValue, showAllLabel, collapseLabel, hideAllLabel, jGrowlPosition, jGrowlWidth, jGrowlHeight, jGrowlSpeed);
        contentMessages.remove();
    }
}

function showjGrowlMessage(errMessage, classEvent, stickyValue, showAllLabel, collapseLabel, hideAllLabel, jGrowlPosition, jGrowlWidth, jGrowlHeight, jGrowlSpeed) {
    if (!showAllLabel || !collapseLabel || !hideAllLabel) {
        // the labels that the caller did not give are read from the server, the message is shown when they are known
        getJSONuiLabels(["CommonHideAllNotifications", "CommonShowAll", "CommonCollapse"], (result) => {
            const labels = result.responseJSON || [];
            displayjGrowlMessage(errMessage, classEvent, stickyValue, showAllLabel || labels[2] || '', collapseLabel || labels[1] || '',
                hideAllLabel || labels[0] || '', jGrowlPosition, jGrowlWidth, jGrowlHeight, jGrowlSpeed);
        });
        return;
    }
    displayjGrowlMessage(errMessage, classEvent, stickyValue, showAllLabel, collapseLabel, hideAllLabel, jGrowlPosition, jGrowlWidth, jGrowlHeight, jGrowlSpeed);
}

function displayjGrowlMessage(errMessage, classEvent, stickyValue, showAllLabel, collapseLabel, hideAllLabel, jGrowlPosition, jGrowlWidth, jGrowlHeight, jGrowlSpeed) {
    $.jGrowl.defaults.closerTemplate = '<div class="closeAllJGrowl">' + hideAllLabel + '</div>';
    if (jGrowlPosition !== null && jGrowlPosition !== undefined) $.jGrowl.defaults.position = jGrowlPosition;
    $.jGrowl(errMessage, {
        theme: classEvent, sticky: stickyValue,
        beforeOpen: function (e, m, o) {
            if (jGrowlWidth !== null && jGrowlWidth !== undefined) $(e).width(jGrowlWidth + 'px');
            if (jGrowlHeight !== null && jGrowlHeight !== undefined) $(e).height(jGrowlHeight + 'px');
        },
        afterOpen: function (e, m) {
            jQuery(".jGrowl-message").readmore({
                moreLink: '<a href="#" style="display: block; width: auto; padding: 0px;text-align: right; margin-top: 10px; color: #ffffff; font-size: 0.8em">' + showAllLabel + '</a>',
                lessLink: '<a href="#" style="display: block; width: auto; padding: 0px;text-align: right; margin-top: 10px; color: #ffffff; font-size: 0.8em">' + collapseLabel + '</a>',

                collapsedHeight: 75
            });
        },
        speed: jGrowlSpeed
    });
}


// prevents doubleposts for <submit> inputs of type "button" or "image"
function submitFormDisableButton(button) {
    if (button.form.action != null && button.form.action.length) {
        button.disabled = true;
    }
    button.className = button.className + " disabled";
    button.value = button.value + "*";
}

function submitFormEnableButtonByName(formName, buttonName) {
    var form = document[formName];
    var button = form.elements[buttonName];
    submitFormEnableButton(button);
}

function submitFormEnableButton(button) {
    button.disabled = false;
    button.className = button.className.substring(0, button.className.length - " disabled".length);
    button.value = button.value.substring(0, button.value.length - 1);
}

/**
 * Expands or collapses all groups of one portlet
 *
 * @param bool <code>true</code> to expand, <code>false</code> otherwise
 * @param portalPortletId The id of the portlet
 */
function expandAllP(bool, portalPortletId) {
    jQuery('#scrlt_' + portalPortletId + ' .fieldgroup').each(function () {
        var titleBar = jQuery(this).children('.fieldgroup-title-bar'), body = jQuery(this).children('.fieldgroup-body');
        if (titleBar.children().length > 0 && body.is(':visible') != bool) {
            toggleCollapsiblePanel(titleBar.find('a'), body.attr('id'), 'expand', 'collapse');
        }
    });
}

/**
 * Expands or collapses all groups of the page
 *
 * @param bool <code>true</code> to expand, <code>false</code> otherwise
 */
function expandAll(bool) {
    jQuery('.fieldgroup').each(function () {
        var titleBar = jQuery(this).children('.fieldgroup-title-bar'), body = jQuery(this).children('.fieldgroup-body');
        if (titleBar.children().length > 0 && body.is(':visible') != bool) {
            toggleCollapsiblePanel(titleBar.find('li.collapsed, li.expanded'), body.attr('id'), 'expand', 'collapse');
        }
    });
}

//calls ajax request for storing user layout preferences
function setUserLayoutPreferences(userPrefGroupTypeId, userPrefTypeId, userPrefValue) {
    jQuery.ajax({
        url: 'ajaxSetUserPreference',
        type: "POST",
        data: ({
            userPrefGroupTypeId: userPrefGroupTypeId,
            userPrefTypeId: userPrefTypeId,
            userPrefValue: userPrefValue
        }),
        success: function (data) {
        }
    });
}

/**
 * if an id is present, return the area attendee the wait-spinner
 * else use generic wait-spinner area
 * @param id
 * @returns {string}
 */
function resolveWaitSpinnerId(id) {
    if (id === undefined) {
        return 'wait-spinner';
    }
    return id + '-wait-spinner';
}

function waitSpinnerShow(id) {
    jSpinner = jQuery("#" + resolveWaitSpinnerId(id));
    if (!jSpinner.length) return

    bdy = document.body;
    lookupLeft = (bdy.offsetWidth / 2) - (jSpinner.width() / 2);
    scrollOffY = jQuery(window).scrollTop();
    winHeight = jQuery(window).height();
    lookupTop = (scrollOffY + winHeight / 2) - (jSpinner.height() / 2);

    jSpinner.removeClass("hidden");
    jSpinner.css("display", "block");
    jSpinner.css("left", lookupLeft + "px");
    jSpinner.css("top", lookupTop + "px");
    jSpinner.show();
}

function waitSpinnerHide(id) {
    jQuery("#" + resolveWaitSpinnerId(id)).hide()
}

/**
 * Reads the requiered uiLabels from the uiLabelXml Files
 * @param requiredLabels JSON Object {resource : [label1, label2 ...], resource2 : [label1, label2, ...]}
 * @return JSON Object
 */
function getJSONuiLabels(requiredLabels, callback) {
    var requiredLabelsStr = JSON.stringify(requiredLabels)

    if (requiredLabels != null && requiredLabels != "") {
        jQuery.ajax({
            url: "/common-js/control/getUiLabels",
            type: "POST",
            data: { "requiredLabels": requiredLabelsStr, "widgetVerbose": false },
            complete: function (data) {
                callback(data);
            }
        });
    }
}

/**
 * DEPRECATED, it never worked: the request getJSONuiLabel does not exist (the server answers with an error), so it
 * returned no label, and it blocked the page. Use getJSONuiLabels(["Label1", ...], callback).
 * @returns undefined
 */
function getJSONuiLabel(uiResource, errUiLabel) {
    console.warn('getJSONuiLabel is deprecated and does not return any label, use getJSONuiLabels(["Label"], callback)');
}

/**
 * Opens an alert box. This function is for a direct call from the ftl files where you can directly resolve your labels
 * @param errBoxTitle String - Can be empty
 * @param errMessage String - Required - i18n Error Message
 */
function showErrorAlert(errBoxTitle, errMessage) {
    if (errMessage == null || errMessage == "" || errMessage == undefined) {
        // No Error Message Information is set, Error Msg Box can't be created
        return;
    }

    var errMsgBox = jQuery("#contentarea").after(jQuery("<div id='errorAlertBox'>" + errMessage + "</div>"));

    if (errMsgBox.length) {
        errMsgBox.dialog({
            modal: true,
            title: errBoxTitle,
            buttons: {
                Ok: function () {
                    errMsgBox.remove();
                    jQuery(this).dialog("close");
                }
            }
        });
    }
}

/**
 * Submit the pagination request
 * @param obj The DOM object of pagination anchor or select element
 * @param url The pagination URL
 */
function submitPagination(obj, url) {
    if (obj.getAttribute("data-lookupajax") == "true" && typeof window.lookupPaginationAjaxRequest == "function") {
        lookupPaginationAjaxRequest(url, (obj.tagName == "SELECT" ? "select" : "link"));
        return false;
    }
    if (url.length > 2000) {
        var request = url.substring(0, url.indexOf("?"));
        var params = url.substring(url.indexOf("?") + 1, url.length);
        var paramsArray = params.split("&");
        var form = document.createElement("form");
        form.setAttribute("method", "post");
        form.setAttribute("action", request);
        for (var i = 0; i < paramsArray.length; i++) {
            var param = paramsArray[i];
            if (param != "" && param.indexOf("=") > 0) {
                var keyValue = param.split("=");
                var hiddenField = document.createElement("input");
                hiddenField.setAttribute("type", "hidden");
                hiddenField.setAttribute("name", keyValue[0]);
                hiddenField.setAttribute("value", keyValue[1]);
                form.appendChild(hiddenField);
            }
        }
        document.body.appendChild(form);
        form.submit();
        return false;
    } else {
        if (obj.tagName == "SELECT" || obj.tagName == "INPUT") {
            location.href = url;
            return false;
        } else {
            obj.href = url;
            return true;
        }
    }
}

/* The JSON Web Token of the user, as a promise of a string. */
function loadJWT() {
    return jQuery.ajax({
        url: "/common-js/control/loadJWT",
        type: "POST",
        dataType: "text"
    }).fail((xhr, textStatus, errorThrown) => {
        alert('Failure, errorThrown: ' + errorThrown);
    });
}

function sendJWT(targetUrl) {
    loadJWT().done((jwtToken) => {
        if (jwtToken != null && jwtToken != "") {
            jQuery.ajax({
                url: targetUrl,
                type: 'POST',
                xhrFields: { withCredentials: true },
                headers: { "Authorization": "Bearer " + jwtToken },
                success: () => {
                    window.location.assign(targetUrl);
                }
            });
        }
    });
}

/**
 * Load an array of external javascript and/or css files asynchronously.
 * Run success function after the external files are loaded.
 * @param urls array of js / css links
 * @param onSuccessFn function to run when the files are loaded successfully
 * @param onErrorFn optional function to run when any of the files are not loaded correctly
 */
var importLibrary = function () {
    var importLibraryFiles = new Map();
    return function (urls, onSuccessFn, onErrorFn) {
        function cachedScript(url, options) {
            // Allow user to set any option except for following
            options = $.extend(options || {}, {
                crossDomain: isLocalEnviron(), // when true, file is shown under browser's sources folder
                dataType: "script",
                cache: true,
                url: url
            });

            // Use $.ajax() since it is more flexible than $.getScript
            // Return the jqXHR object so we can chain callbacks
            return jQuery.ajax(options);
        };

        jQuery.when.apply(jQuery,
            jQuery.map(urls, function (url) {
                if (!url) {
                    return null;
                }
                if (!importLibraryFiles.has(url)) {
                    var deferObj = (url.endsWith(".css") ?
                        jQuery.get(url, function (css) {
                            var folder = url.substring(0, url.lastIndexOf("/"))
                            var parentFolder = folder.substring(0, folder.lastIndexOf("/"))
                            // convert any relative path
                            var updatedCss = css.replace(/\.\.\/(images|css|js)+/g, parentFolder + "/$1");
                            jQuery("<style>" + updatedCss + "</style>").appendTo("head");
                        }) :
                        cachedScript(url));
                    importLibraryFiles.set(url, deferObj);
                    return deferObj;
                } else {
                    return importLibraryFiles.get(url);
                }
            })
        ).then(onSuccessFn).catch(onErrorFn || function (err) {
            console.error('Error:\n' + err + '\n\nFile(s): \n' + urls.join('\n'))
        });
    }
}();

/**
 * Is browser accessing local server?
 * @returns {boolean}
 */
function isLocalEnviron() {
    return ["localhost", "127.0.0.1"].includes(window.location.hostname);
}
