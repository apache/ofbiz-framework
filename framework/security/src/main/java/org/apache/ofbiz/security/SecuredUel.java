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

import java.util.regex.Pattern;

import org.apache.ofbiz.base.util.UtilValidate;

/**
 * Validates user-controlled strings before they are used in an EL or template context
 * (screen widgets, portlet attributes, etc.), to block server-side expression injection.
 */
public class SecuredUel {
    private static final Pattern SAFE_VARIABLE_NAME = Pattern.compile("[A-Za-z0-9_]+");
    private static final Pattern SAFE_ATTRIBUTE_VALUE = Pattern.compile("[A-Za-z0-9_{}\\[\\],:.'()+* -]+");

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

    /**
     * Checks that an attribute value contains only safe characters: alphanumeric plus
     * {@code _ - { } [ ] , : . ' ( ) + *} and space. This whitelist prevents breaking out of a
     * FreeMarker string literal (no double quote, backslash, dollar or hash) and blocks EL
     * interpolation markers, so the value is inert when concatenated into a macro call by
     * MacroScreenRenderer.
     * @param value the attribute value to check, may be {@code null}
     * @return true if the value contains only whitelisted characters
     */
    public static boolean isSafeAttributeValue(String value) {
        return UtilValidate.isNotEmpty(value) && SAFE_ATTRIBUTE_VALUE.matcher(value).matches();
    }
}
