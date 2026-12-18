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
package org.apache.ofbiz.security;

import java.util.List;
import java.util.regex.Pattern;

import org.apache.ofbiz.base.util.UtilValidate;

/**
 * Detects Unified Expression Language interpolation markers (immediate <code>${</code> and deferred
 * <code>#{</code>) in strings, to block server-side expression injection when user-controlled data is
 * later used in an EL context (screen widgets, portlet attributes, etc.).
 */
public class SecuredUel {
    private static final List<String> EL_INTERPOLATION = List.of("${", "#{");
    private static final Pattern SAFE_VARIABLE_NAME = Pattern.compile("[A-Za-z0-9_]+");

    /**
     * Analyzes if stringToCheck contains an EL interpolation marker.
     * @param stringToCheck the string to check, may be {@code null}
     * @return true if an EL interpolation marker is detected
     */
    public static boolean containsElInterpolation(String stringToCheck) {
        return UtilValidate.isNotEmpty(stringToCheck)
                && EL_INTERPOLATION.stream().anyMatch(stringToCheck::contains);
    }

    /**
     * Checks that a name is safe to use as a context variable (e.g. a portlet attribute copied into the
     * screen context): simple identifier only, so it cannot shadow sensitive context variables like
     * {@code uiLabelMap} or contain EL syntax.
     * @param name the variable name to check, may be {@code null}
     * @return true if the name is a simple identifier made of letters, digits and underscores
     */
    public static boolean isSafeVariableName(String name) {
        return UtilValidate.isNotEmpty(name) && SAFE_VARIABLE_NAME.matcher(name).matches();
    }
}
