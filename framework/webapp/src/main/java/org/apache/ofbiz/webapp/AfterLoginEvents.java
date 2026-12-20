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
 *******************************************************************************/
package org.apache.ofbiz.webapp;

import java.sql.Timestamp;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilDateTime;
import org.apache.ofbiz.base.util.UtilHttp;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.EntityListIterator;
import org.apache.ofbiz.entity.util.EntityQuery;

public class AfterLoginEvents {

    private static final String MODULE = AfterLoginEvents.class.getName();

    public static String showLastVisit(HttpServletRequest request, HttpServletResponse response) {

        boolean show = UtilProperties.getPropertyAsBoolean("security", "afterlogin.lastvisit.show", false);
        if (!show) {
            return "success";
        }

        // guard against re-popup while moving to other web application when tomcat SSO is enabled
        if (!"login".equals(request.getAttribute("thisRequestUri"))) {
            return "success";
        }

        HttpSession session = request.getSession();
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        GenericValue userLogin = (GenericValue) session.getAttribute("userLogin");

        String userLoginId = (String) userLogin.get("userLoginId");

        try (EntityListIterator eli = EntityQuery.use(delegator)
                .from("Visit")
                .where("userLoginId", userLoginId)
                .orderBy("-fromDate")
                .cursorScrollInsensitive()
                .maxRows(2)
                .queryIterator()) {
            if (eli != null) {
                GenericValue visit = null;
                int count = 0;
                while ((visit = eli.next()) != null) {
                    if (count == 1) {
                        Timestamp fromDate = visit.getTimestamp("fromDate");
                        Locale locale = UtilHttp.getLocale(request);
                        // the date is formatted here, in the locale and the time zone of the user: no script is needed
                        String lastVisit = UtilDateTime.timeStampToString(fromDate, UtilHttp.getTimeZone(request), locale);
                        String lastVisitedOn = UtilProperties.getMessage("SecurityUiLabels", "LastVisitOn", locale)
                                .replace("${jsLastVisit}", lastVisit);
                        request.setAttribute("_EVENT_MESSAGE_", lastVisitedOn);
                    }
                    count++;
                }
            }
        } catch (GenericEntityException e) {
            Debug.logError(e, MODULE);
            return "error";
        }
        return "success";
    }
}
