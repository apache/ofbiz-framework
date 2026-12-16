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
package org.apache.ofbiz.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public final class SecuredUelTest {

    @Test
    public void containsElInterpolationDetectsMarkers() {
        assertTrue(SecuredUel.containsElInterpolation("${sys:getProperty('ofbiz.home')}"));
        assertTrue(SecuredUel.containsElInterpolation("prefix #{deferred} suffix"));
        assertTrue(SecuredUel.containsElInterpolation("a ${ b"));
    }

    @Test
    public void containsElInterpolationAcceptsSafeStrings() {
        assertFalse(SecuredUel.containsElInterpolation(null));
        assertFalse(SecuredUel.containsElInterpolation(""));
        assertFalse(SecuredUel.containsElInterpolation("plain value"));
        assertFalse(SecuredUel.containsElInterpolation("$ alone or } alone or { alone"));
        assertFalse(SecuredUel.containsElInterpolation("x eq 'zz' ? '' : 'no marker here'"));
    }

    @Test
    public void isSafeVariableNameAcceptsSimpleIdentifiers() {
        assertTrue(SecuredUel.isSafeVariableName("titleLabel"));
        assertTrue(SecuredUel.isSafeVariableName("pkIdName"));
        assertTrue(SecuredUel.isSafeVariableName("attr_1"));
        assertTrue(SecuredUel.isSafeVariableName("A9_"));
        assertTrue(SecuredUel.isSafeVariableName("_"));
    }

    @Test
    public void isSafeVariableNameRejectsUnsafeNames() {
        assertFalse(SecuredUel.isSafeVariableName(null));
        assertFalse(SecuredUel.isSafeVariableName(""));
        // a plain identifier like uiLabelMap is syntactically safe (no traversal possible)...
        assertTrue(SecuredUel.isSafeVariableName("uiLabelMap"));
        // ...but no property traversal or EL syntax is allowed in a name
        assertFalse(SecuredUel.isSafeVariableName("uiLabelMap.x"));
        // no EL syntax, no spaces, no punctuation
        assertFalse(SecuredUel.isSafeVariableName("a${b}"));
        assertFalse(SecuredUel.isSafeVariableName("my attr"));
        assertFalse(SecuredUel.isSafeVariableName("x;y"));
        assertFalse(SecuredUel.isSafeVariableName("-x"));
        assertFalse(SecuredUel.isSafeVariableName("a.b"));
    }
}
