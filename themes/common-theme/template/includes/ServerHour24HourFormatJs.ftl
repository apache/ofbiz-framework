<#--
Licensed to the Apache Software Foundation (ASF) under one
or more contributor license agreements.  See the NOTICE file
distributed with this work for additional information
regarding copyright ownership.  The ASF licenses this file
to you under the Apache License, Version 2.0 (the
"License"); you may not use this file except in compliance
with the License.  You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing,
software distributed under the License is distributed on an
"AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
KIND, either express or implied.  See the License for the
specific language governing permissions and limitations
under the License.
-->
<script type="text/javascript">
    jQuery(document).ready(() => {
        let formatter;
        let offset;
        const options = {year: 'numeric', month: '2-digit', day: '2-digit',
            hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23'};

        // Server wall-clock time, "yyyy-MM-dd HH:mm:ss", in the server time zone (Intl, no library needed)
        const showClock = () => {
            if (formatter) {
                jQuery("#${clockField}").text("${uiLabelMap.CommonServerHour}: " + formatter.format(new Date(Date.now() + offset)));
            }
        };

        waitSpinnerShow();
        jQuery.when(fetchServiceResult("getServerTimestampAsLong"), fetchServiceResult("getServerTimeZone"))
            .done((timestampAnswer, zoneAnswer) => {
                offset = timestampAnswer[0].serverTimestamp - Date.now();
                try {
                    formatter = new Intl.DateTimeFormat('sv-SE', Object.assign({timeZone: zoneAnswer[0].serverTimeZone}, options));
                } catch (e) {
                    // time zone id unknown to the browser: fall back on the browser time zone
                    formatter = new Intl.DateTimeFormat('sv-SE', options);
                }
                showClock();
            })
            .always(() => waitSpinnerHide());
        window.setInterval(showClock, 1000);
    })
</script>