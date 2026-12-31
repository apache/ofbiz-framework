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

    @Test
    public void isSafePortletAttributeValueAcceptsWhitelistedCharacters() {
        assertTrue(SecuredUel.isSafeAttributeValue("plainvalue"));
        assertTrue(SecuredUel.isSafeAttributeValue("A1000B"));
        assertTrue(SecuredUel.isSafeAttributeValue("true"));
        assertTrue(SecuredUel.isSafeAttributeValue("10000"));
        assertTrue(SecuredUel.isSafeAttributeValue("org.apache.ofbiz.common"));
        assertTrue(SecuredUel.isSafeAttributeValue("key:value,other"));
        assertTrue(SecuredUel.isSafeAttributeValue("{bracket}[list]"));
        assertTrue(SecuredUel.isSafeAttributeValue("a{b}c[d]e,f:g.h"));
        assertTrue(SecuredUel.isSafeAttributeValue("my_value"));
        assertTrue(SecuredUel.isSafeAttributeValue("my-value"));
        assertTrue(SecuredUel.isSafeAttributeValue("DemoEmployee"));
        assertTrue(SecuredUel.isSafeAttributeValue("_"));
        assertTrue(SecuredUel.isSafeAttributeValue("-"));
        assertTrue(SecuredUel.isSafeAttributeValue("it's"));
        assertTrue(SecuredUel.isSafeAttributeValue("(8*125)"));
        assertTrue(SecuredUel.isSafeAttributeValue("a+b"));
        assertTrue(SecuredUel.isSafeAttributeValue("my value"));
        assertTrue(SecuredUel.isSafeAttributeValue("hello world (test) + more * stuff"));
    }

    @Test
    public void isSafePortletAttributeValueRejectsUnsafeCharacters() {
        assertFalse(SecuredUel.isSafeAttributeValue(null));
        assertFalse(SecuredUel.isSafeAttributeValue(""));
        // double quote: breaks out of the FreeMarker string literal (the reported attack vector)
        assertFalse(SecuredUel.isSafeAttributeValue("A\"+(8*125)?c+\"B"));
        assertFalse(SecuredUel.isSafeAttributeValue("x\">"));
        // dollar and hash: EL interpolation markers
        assertFalse(SecuredUel.isSafeAttributeValue("A${7*7}B"));
        assertFalse(SecuredUel.isSafeAttributeValue("A#{7*7}B"));
        assertFalse(SecuredUel.isSafeAttributeValue("$alone"));
        assertFalse(SecuredUel.isSafeAttributeValue("#alone"));
        // backslash: escape character
        assertFalse(SecuredUel.isSafeAttributeValue("a\\b"));
        // angle brackets: FreeMarker directives
        assertFalse(SecuredUel.isSafeAttributeValue("<#assign>"));
        // slash: path separator, still blocked
        assertFalse(SecuredUel.isSafeAttributeValue("component://path"));
        // semicolon, equals, ampersand, question mark, exclamation
        assertFalse(SecuredUel.isSafeAttributeValue("a;b"));
        assertFalse(SecuredUel.isSafeAttributeValue("a=b"));
        assertFalse(SecuredUel.isSafeAttributeValue("a&b"));
        assertFalse(SecuredUel.isSafeAttributeValue("a?b"));
        assertFalse(SecuredUel.isSafeAttributeValue("a!b"));
        // the full PoC payload from the security report
        assertFalse(SecuredUel.isSafeAttributeValue(
                "x\"+Static[\"org.apache.ofbiz.base.util.string.FlexibleStringExpander\"].expandString("));
    }
}
