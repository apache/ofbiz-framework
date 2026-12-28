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
package org.apache.ofbiz.base.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UtilValidateTests {

    @Test
    public void testUrlValidations() throws Exception {
        assertFalse(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol(""));
        assertFalse(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol("non-url-string"));
        assertFalse(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol("component://foo/bar"));
        assertTrue(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol(" component://foo/bar"));
        assertTrue(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol("http://foo/bar"));
        assertTrue(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol("https://foo/bar"));
        assertFalse(UtilValidate.isUrlInStringAndDoesNotStartByComponentProtocol("component://foo/bar?param=http://moo/far"));

        assertTrue(UtilValidate.isUrlInString(""));
        assertFalse(UtilValidate.isUrlInString("non-url-string"));
        assertTrue(UtilValidate.isUrlInString("component://foo/bar"));
        assertTrue(UtilValidate.isUrlInString(" component://foo/bar"));
        assertTrue(UtilValidate.isUrlInString("http://foo/bar"));
        assertTrue(UtilValidate.isUrlInString("https://foo/bar"));
        assertTrue(UtilValidate.isUrlInString("component://foo/bar?param=http://moo/far"));
    }

    @Test
    public void testSafeIdValidation() {
        // empty is ok by convention (DEFAULT_EMPTY_OK): services auto-generate missing sequence ids
        assertTrue(UtilValidate.isSafeId(null));
        assertTrue(UtilValidate.isSafeId(""));
        assertTrue(UtilValidate.isSafeId("00001"));
        assertTrue(UtilValidate.isSafeId("ACC_MAIN"));
        assertTrue(UtilValidate.isSafeId("_NA_"));
        assertTrue(UtilValidate.isSafeId("FinAccountPortalPage"));
        assertTrue(UtilValidate.isSafeId("my-page"));
        assertTrue(UtilValidate.isSafeId("my page: 1"));
        assertTrue(UtilValidate.isSafeId("2026-12-28 15:32:21"));
        // double quote: breaks out of FreeMarker string literals and HTML/JavaScript strings
        assertFalse(UtilValidate.isSafeId("A\"+(8*125)?c+\"B"));
        assertFalse(UtilValidate.isSafeId("x\"onblur=\"alert(1)"));
        assertFalse(UtilValidate.isSafeId("\";alert(1);//"));
        // braces: FreeMarker interpolation markers
        assertFalse(UtilValidate.isSafeId("A${7*7}B"));
        // backslash: escape character
        assertFalse(UtilValidate.isSafeId("a\\b"));
        // angle brackets and ampersand: HTML injection
        assertFalse(UtilValidate.isSafeId("<script>"));
        assertFalse(UtilValidate.isSafeId("a&b"));
        // single quote, semicolon, slash and dot are not valid in an identifier
        assertFalse(UtilValidate.isSafeId("it's"));
        assertFalse(UtilValidate.isSafeId("a;b"));
        assertFalse(UtilValidate.isSafeId("component://path"));
        assertFalse(UtilValidate.isSafeId("a.b"));
    }
}
